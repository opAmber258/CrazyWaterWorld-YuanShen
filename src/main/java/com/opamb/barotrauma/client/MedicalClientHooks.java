package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.medical.MedicalItem;
import com.opamb.barotrauma.network.MedicalRequestPacket;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 医疗交互与倒地表现的客户端钩子（仅客户端注册，服务端永不加载本类）：
 * <ul>
 *   <li>Health：打开准星所指队友的健康面板；E 背包查看自己。</li>
 *   <li>MovementInputUpdateEvent：倒地时清空移动输入（不能移动）。</li>
 *   <li>ComputeCameraAngles：倒地时**视角完全锁定**——拖动鼠标无法转视角（用户指令：
 *       "视角固定"指的就是这个），锁定在倒地瞬间的朝向。</li>
 *   <li>PLAYER_HEALTH：倒地时血条换闪烁鲜红心；FOOD_BAR：饱食度栏整个隐藏（机制已移除）。</li>
 *   <li>VIGNETTE：倒地红色暗角（濒死视野）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class MedicalClientHooks {

    static final KeyMapping OPEN_HEALTH = new KeyMapping("key.barotrauma.health",
            KeyConflictContext.UNIVERSAL, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H,
            "key.categories.barotrauma");

    /** 1.20.1 的心数图集（Gui.GUI_ICONS_LOCATION 是 private，自定义同路径）。 */
    private static final ResourceLocation GUI_ICONS =
            new ResourceLocation("minecraft", "textures/gui/icons.png");

    /** 倒地瞬间锁定的视角（null = 未倒地）。 */
    private static float lockedYaw;
    private static float lockedPitch;
    private static boolean cameraLocked;
    /** 屏幕模糊着色器开关状态。 */
    private static boolean blurActive;

    private MedicalClientHooks() {
    }

    /** 退出登录：清空所有玩家快照并复位倒地模糊/锁定状态，避免残留 blur.json 与旧数据。 */
    @SubscribeEvent
    public static void onLoggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        ClientMedicalCache.clearAll();
        cameraLocked = false;
        if (blurActive) {
            blurActive = false;
            var minecraft = Minecraft.getInstance();
            if (minecraft.gameRenderer != null) {
                minecraft.execute(minecraft.gameRenderer::shutdownEffect);
            }
        }
    }

    /** 倒地时加载原版模糊着色器（真屏幕模糊，替代恶心扭曲）；恢复时清除。 */
    @SubscribeEvent
    public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.gameRenderer == null) {
            return;
        }
        var self = ClientMedicalCache.snapshot(minecraft.player.getUUID());
        boolean downed = self != null && self.downed();
        if (downed && !blurActive) {
            blurActive = true;
            minecraft.gameRenderer.loadEffect(new ResourceLocation("minecraft", "shaders/post/blur.json"));
        } else if (!downed && blurActive) {
            blurActive = false;
            minecraft.gameRenderer.shutdownEffect();
        }
        // 倒地姿态客户端强制（原版客户端每 tick 重算姿态会覆盖服务端设置）
        if (downed) {
            minecraft.player.setSwimming(true);
            minecraft.player.setPose(net.minecraft.world.entity.Pose.SWIMMING);
        }
    }

    /** 倒地时血条：取消原版心数，画**缓冲消耗的鲜红心**——倒地流失在血条上可见（用户指令 #7）。 */
    @SubscribeEvent
    public static void onHealthOverlayRender(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type()) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui) {
            return;
        }
        var self = ClientMedicalCache.snapshot(minecraft.player.getUUID());
        if (self == null || !self.downed()) {
            return;
        }
        event.setCanceled(true);
        GuiGraphics g = event.getGuiGraphics();
        int left = minecraft.getWindow().getGuiScaledWidth() / 2 - 91;
        int top = minecraft.getWindow().getGuiScaledHeight() - 39;
        // 缓冲消耗：raw ∈ (−100, 0] → 满血缓慢掉到空（倒地流失可视化）
        double buffered = (self.vitality() - com.opamb.barotrauma.medical.affliction.AfflictionContainer.MIN_VITALITY)
                / (0.0 - com.opamb.barotrauma.medical.affliction.AfflictionContainer.MIN_VITALITY);
        int filled = (int) Math.ceil(Math.max(0.0, Math.min(1.0, buffered)) * 10);
        boolean flashOn = (System.currentTimeMillis() / 400) % 2 == 0;
        for (int i = 0; i < 10; i++) {
            int hx = left + i * 8;
            g.blit(GUI_ICONS, hx, top, 16, 0, 9, 9);   // 空心容器
            boolean thisFilled = i < filled;
            if (flashOn && thisFilled) {
                g.blit(GUI_ICONS, hx, top, 52, 0, 9, 9);   // 鲜红心（闪烁=紧急，随流失减少）
            }
        }
        g.drawString(minecraft.font, Component.literal("⚠ 重伤倒地——等待队友救援"),
                left, top - 10, 0xFFFF5A5A);
    }

    /** E 键打开背包时替换为健康界面（背包左移 + 医疗面板右侧 + 全部交互）——用户指令 #3。 */
    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen
                && !(event.getNewScreen() instanceof MedicalInventoryScreen)) {
            var minecraft = Minecraft.getInstance();
            if (minecraft.player != null) {
                event.setNewScreen(new MedicalInventoryScreen(minecraft.player));
            }
        }
    }

    @SubscribeEvent
    public static void onRenderInventoryEffects(ScreenEvent.RenderInventoryMobEffects event) {
        if (event.getScreen() instanceof MedicalInventoryScreen inventory) {
            inventory.positionStatusEffects(event);
        }
    }

    @SubscribeEvent
    public static void onHealthKey(InputEvent.Key event) {
        if (event.getAction() == GLFW.GLFW_PRESS
                && OPEN_HEALTH.isActiveAndMatches(InputConstants.getKey(event.getKey(), event.getScanCode()))
                && !InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_KEY_F3)) {
            toggleHealth();
        }
    }

    @SubscribeEvent
    public static void onHealthMouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_PRESS
                && OPEN_HEALTH.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))
                && toggleHealth()) {
            event.setCanceled(true);
        }
    }

    private static boolean toggleHealth() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof MedicalInventoryScreen inventory && !inventory.viewingSelf()) {
            inventory.onClose();
            return true;
        }
        LocalPlayer player = worldHealthPlayer(minecraft);
        if (player == null) {
            return false;
        }
        if (isDowned(player)) {
            player.displayClientMessage(Component.literal("你已重伤倒地，等待队友救援"), true);
            return true;
        }
        Player patient = resolvePatient(player, minecraft.hitResult);
        if (patient == null) return false;
        minecraft.setScreen(new MedicalInventoryScreen(player, patient));
        return true;
    }

    @Nullable
    static Player focusedPatient(Minecraft minecraft) {
        LocalPlayer player = worldHealthPlayer(minecraft);
        if (player == null || isDowned(player)) return null;
        return resolvePatient(player, minecraft.hitResult);
    }

    private static LocalPlayer worldHealthPlayer(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !player.isAlive() || player.isSpectator()
                || minecraft.screen != null || minecraft.getOverlay() != null || minecraft.isPaused()
                || !minecraft.isWindowActive() || !minecraft.mouseHandler.isMouseGrabbed()
                || WorldLabelClient.active() || ShipyardClient.inShipyard() || TurretClient.isActive()) {
            return null;
        }
        return player;
    }

    private static boolean isDowned(LocalPlayer player) {
        var snapshot = ClientMedicalCache.snapshot(player.getUUID());
        return snapshot != null && snapshot.downed();
    }

    /** The HUD and health input both use Minecraft's current pick, including its reach and occlusion. */
    @Nullable
    private static Player resolvePatient(LocalPlayer player, HitResult hit) {
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof Player target
                && target != player && target.isAlive() && !target.isSpectator()
                && player.distanceToSqr(target) <= MedicalRequestPacket.MAX_DISTANCE_SQUARED) {
            return target;
        }
        return null;
    }

    /** Keep holding medicine from turning an accidental click into a melee hit. */
    @SubscribeEvent
    public static void onAttackWithMedicine(AttackEntityEvent event) {
        if (event.getEntity() instanceof LocalPlayer player && event.getTarget() instanceof Player
                && player.getMainHandItem().getItem() instanceof MedicalItem) {
            event.setCanceled(true);
        }
    }

    /** 倒地时无法移动（清空移动输入；视角由相机锁接手）。 */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        var self = ClientMedicalCache.snapshot(event.getEntity().getUUID());
        if (self == null || !self.downed()) {
            return;
        }
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    /**
     * 倒地时**视角完全锁定**：拖动鼠标无法转视角（用户指令的确切含义）。
     * 锁定在倒地瞬间的朝向；恢复后解除。
     */
    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        var self = ClientMedicalCache.snapshot(minecraft.player.getUUID());
        boolean downed = self != null && self.downed();
        if (downed) {
            if (!cameraLocked) {
                lockedYaw = minecraft.player.getYRot();
                lockedPitch = minecraft.player.getXRot();
                cameraLocked = true;
            }
            event.setYaw(lockedYaw);
            event.setPitch(lockedPitch);
        } else if (cameraLocked) {
            cameraLocked = false;
        }
    }

    /** 饱食度机制已移除：饱食度栏整个隐藏。 */
    @SubscribeEvent
    public static void onFoodBarRender(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.FOOD_LEVEL.type()) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.isCreative()) {
            return;
        }
        event.setCanceled(true);
    }

    /** 移除旧的重复 tick 处理（合并进上方 onClientTick）。 */

    /** 倒地时取消原版暗角（含低血量的红色脉冲）——用户指令：屏幕不要变红。 */
    @SubscribeEvent
    public static void onVignetteRender(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.VIGNETTE.type()) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        var self = ClientMedicalCache.snapshot(minecraft.player.getUUID());
        if (self != null && self.downed()) {
            event.setCanceled(true);
        }
    }

    /** 全部医疗物品清单（健康面板药品栏用）。 */
    public static java.util.List<net.minecraft.world.item.Item> allMedicalItems() {
        return java.util.List.of(
                com.opamb.barotrauma.medical.ModMedicalItems.BANDAGE.get(),
                com.opamb.barotrauma.medical.ModMedicalItems.ANTIBIOTIC_GLUE.get(),
                com.opamb.barotrauma.medical.ModMedicalItems.MORPHINE.get(),
                com.opamb.barotrauma.medical.ModMedicalItems.BLOOD_PACK.get(),
                com.opamb.barotrauma.medical.ModMedicalItems.SALINE.get(),
                com.opamb.barotrauma.medical.ModMedicalItems.NALOXONE.get());
    }

    /**
     * 倒地模型翻面（用户指令：保持游泳姿态，只把模型翻个面=肚皮朝上）。
     * 直接 Y 镜像会被渲染器自身的姿态旋转覆盖（上一版失败的根因）——
     * 正确做法：绕身体长轴的 180° 旋转做**共轭变换**（rotX(pitch)·rotZ(180)·rotX(−pitch)），
     * 使翻面在渲染器完成俯仰旋转之后仍然生效。
     */
    @SubscribeEvent
    public static void onRenderPlayerPre(net.minecraftforge.client.event.RenderPlayerEvent.Pre event) {
        var self = ClientMedicalCache.snapshot(event.getEntity().getUUID());
        if (self == null || !self.downed()) {
            return;
        }
        var stack = event.getPoseStack();
        stack.translate(0, 0.3, 0); // 外层整体抬升，避免翻面后陷入地面
        float pitch = event.getEntity().getXRot();
        stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(pitch));
        stack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(180.0F));
        stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-pitch));
    }
}
