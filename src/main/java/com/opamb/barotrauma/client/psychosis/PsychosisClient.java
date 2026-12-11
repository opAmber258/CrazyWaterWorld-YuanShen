package com.opamb.barotrauma.client.psychosis;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.client.ShipWaterRenderer;
import com.opamb.barotrauma.client.SonarScreen;
import com.opamb.barotrauma.client.TurretClient;
import com.opamb.barotrauma.network.ShipWaterStatePacket;
import com.opamb.barotrauma.psychosis.PeripheralShadowMath;
import com.opamb.barotrauma.psychosis.PsychosisChannel;
import com.opamb.barotrauma.psychosis.PsychosisConfig;
import com.opamb.barotrauma.psychosis.PsychosisDirector;
import com.opamb.barotrauma.psychosis.PsychosisEffectsMath;
import com.opamb.barotrauma.psychosis.PsychosisPreset;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.registry.ModSounds;
import com.opamb.barotrauma.ship.vs.VsClientTurret;
import com.opamb.barotrauma.ship.vs.VsSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** 本地精神病实验切片的唯一运行时入口；不持有世界、区块或服务端实体。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PsychosisClient {
    private static final PsychosisConfig CONFIG = new PsychosisConfig();
    private static final PsychosisDirector DIRECTOR = new PsychosisDirector(CONFIG);
    private static final Map<Integer, EffectData> EFFECTS = new LinkedHashMap<>();
    private static final String[] WHISPERS = {
            "psychosis.whisper.hatch",
            "psychosis.whisper.behind",
            "psychosis.whisper.listen",
            "psychosis.whisper.pump",
            "psychosis.whisper.not_alone"
    };
    /** 与 SonarScope.DEFAULT_GRADIENT 一致的青绿声纳色带，避免假回波因配色穿帮。 */
    private static final int[] SONAR_GRADIENT = {0x00000000, 0xFF0032A0, 0xFF0085A6, 0xFF029F1E, 0xFFFFFFFF};
    private static final double SONAR_PING_TICKS = 28.0;

    private static ResourceLocation lastDimension;
    private static PsychosisPreset activePreset = PsychosisPreset.CLEAR;

    private PsychosisClient() {
    }

    public static PsychosisConfig config() {
        return CONFIG;
    }

    public static PsychosisDirector director() {
        return DIRECTOR;
    }

    public static boolean trigger(PsychosisChannel channel) {
        if (!CONFIG.masterEnabled()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return false;
        }
        // 先验证并解析必要锚点，确认能绑定后再提交到导演器替换旧效果，避免绑定失败却误删已有幻觉。
        BlockPos preResolvedBreach = null;
        RoomSnapshot preResolvedFlood = null;
        if (channel == PsychosisChannel.PHANTOM_BREACH) {
            preResolvedBreach = findBreachAnchor(level, player);
            if (preResolvedBreach == null) {
                player.displayClientMessage(Component.translatable("psychosis.no_breach_surface"), true);
                return false;
            }
        } else if (channel == PsychosisChannel.PHANTOM_FLOOD) {
            preResolvedFlood = resolveFloodRoom(level, player, true);
            if (preResolvedFlood == null) {
                player.displayClientMessage(Component.translatable("psychosis.no_dry_room"), true);
                return false;
            }
        }

        var started = DIRECTOR.triggerManual(channel);
        if (started.isEmpty()) {
            return false;
        }
        ActiveEffectAccess.removeOldestDataIfNeeded();
        return bind(started.get(), true, preResolvedBreach, preResolvedFlood);
    }

    public static PsychosisPreset activePreset() {
        return activePreset;
    }

    public static void markCustomConfig() {
        activePreset = null;
    }

    public static void applyPreset(PsychosisPreset preset) {
        preset.apply(CONFIG);
        clearActive();
        activePreset = preset;
        if (preset != PsychosisPreset.CLEAR) {
            DIRECTOR.primeAfterPreset();
        }
    }

    public static void toggleMaster() {
        CONFIG.setMasterEnabled(!CONFIG.masterEnabled());
        if (!CONFIG.masterEnabled()) {
            clearActive();
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.displayClientMessage(Component.translatable(
                    CONFIG.masterEnabled() ? "psychosis.enabled" : "psychosis.muted"), true);
        }
    }

    public static void clearActive() {
        Minecraft mc = Minecraft.getInstance();
        for (EffectData data : EFFECTS.values()) {
            data.stopSounds(mc);
        }
        DIRECTOR.clearActive();
        EFFECTS.clear();
    }

    public static void cancel(int id) {
        DIRECTOR.cancel(id);
        EffectData removed = EFFECTS.remove(id);
        if (removed != null) {
            removed.stopSounds(Minecraft.getInstance());
        }
    }

    public static void clearAll() {
        clearActive();
        CONFIG.resetDefaults();
        activePreset = PsychosisPreset.CLEAR;
        lastDimension = null;
    }

    public static boolean hasActive(PsychosisChannel channel) {
        return DIRECTOR.active().stream().anyMatch(effect -> effect.channel() == channel);
    }

    /** 假电压跌落：返回 [0, 0.90] 光图压暗比例，供 LightTextureMixin 逐帧调制。 */
    public static float brownoutDimFactor() {
        var brownout = newest(PsychosisChannel.PHANTOM_BROWNOUT);
        if (brownout == null) {
            return 0.0F;
        }
        return PsychosisEffectsMath.brownoutDim(
                brownout.progress(),
                CONFIG.channel(PsychosisChannel.PHANTOM_BROWNOUT).brownoutDepth(),
                brownout.seed());
    }

    /** 假仪表读数：反应堆面板假温度漂移（°C），只改客户端显示。 */
    public static double phantomReactorTempOffset() {
        var telemetry = newest(PsychosisChannel.PHANTOM_TELEMETRY);
        if (telemetry == null) {
            return 0.0;
        }
        return PsychosisEffectsMath.phantomReactorTempOffset(
                telemetry.envelope(),
                CONFIG.channel(PsychosisChannel.PHANTOM_TELEMETRY).telemetrySeverity(),
                telemetry.seed(),
                System.nanoTime() / 1_000_000_000.0);
    }

    /** 假仪表读数：反应堆裂变速率假指针抖动，只改客户端显示。 */
    public static double phantomFissionOffset() {
        var telemetry = newest(PsychosisChannel.PHANTOM_TELEMETRY);
        if (telemetry == null) {
            return 0.0;
        }
        return PsychosisEffectsMath.phantomFissionOffset(
                telemetry.envelope(),
                CONFIG.channel(PsychosisChannel.PHANTOM_TELEMETRY).telemetrySeverity(),
                System.nanoTime() / 1_000_000_000.0);
    }

    /** 假仪表读数：声纳/导航终端假深度虚报（米），只改客户端显示。 */
    public static int phantomDepthOffsetMeters() {
        var telemetry = newest(PsychosisChannel.PHANTOM_TELEMETRY);
        if (telemetry == null) {
            return 0;
        }
        return PsychosisEffectsMath.phantomDepthOffsetMeters(
                telemetry.envelope(),
                CONFIG.channel(PsychosisChannel.PHANTOM_TELEMETRY).telemetrySeverity(),
                telemetry.seed());
    }

    /** 假仪表读数：BaroHud 假活力条跌落，不修改 ClientMedicalCache 或真实生命。 */
    public static float phantomVitalityDrop() {
        var telemetry = newest(PsychosisChannel.PHANTOM_TELEMETRY);
        if (telemetry == null) {
            return 0.0F;
        }
        return PsychosisEffectsMath.phantomVitalityDrop(
                telemetry.envelope(),
                CONFIG.channel(PsychosisChannel.PHANTOM_TELEMETRY).telemetrySeverity());
    }

    /** 假仪表读数：BaroHud 假状态图标 ID（无活跃假仪表时返回 null）。 */
    public static String phantomStatusId() {
        var telemetry = newest(PsychosisChannel.PHANTOM_TELEMETRY);
        if (telemetry == null || telemetry.envelope() < 0.25F) {
            return null;
        }
        return PsychosisEffectsMath.phantomStatusId(telemetry.seed());
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            clearAll();
            return;
        }
        if (!player.isCreative() && !player.hasPermissions(2)) {
            clearActive();
            return;
        }
        ResourceLocation dimension = mc.level.dimension().location();
        if (!dimension.equals(lastDimension)) {
            clearActive();
            lastDimension = dimension;
        }
        if (mc.isPaused()) {
            return;
        }

        List<PsychosisDirector.ActiveHallucination> started =
                DIRECTOR.tick(channel -> isContextEligible(mc, player, channel));
        Set<Integer> live = new HashSet<>();
        for (var effect : DIRECTOR.active()) {
            live.add(effect.id());
        }
        EFFECTS.entrySet().removeIf(entry -> {
            if (live.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().stopSounds(mc);
            return true;
        });
        for (var effect : started) {
            bind(effect, false, null, null);
        }
        for (var effect : DIRECTOR.active()) {
            tickEffect(mc, player, effect);
        }
    }

    private static boolean isContextEligible(Minecraft mc, LocalPlayer player, PsychosisChannel channel) {
        return switch (channel) {
            case PHANTOM_SONAR -> mc.screen instanceof SonarScreen;
            case PHANTOM_FLOOD -> mc.level != null
                    && ShipWaterRenderer.findDryRoomAt(mc.level, player.getEyePosition()) != null;
            case PHANTOM_BREACH -> mc.level != null && findBreachAnchor(mc.level, player) != null;
            default -> true;
        };
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearAll();
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (TurretClient.isActive()) {
            return;
        }
        var visual = newest(PsychosisChannel.VISUAL_AND_WHISPER);
        if (visual == null) {
            return;
        }
        double seconds = System.nanoTime() / 1_000_000_000.0;
        double configured = CONFIG.channel(PsychosisChannel.VISUAL_AND_WHISPER).parameter();
        float roll = (float) (Math.sin(seconds * 1.35) * 0.65 * visual.envelope()
                * (0.35 + configured * 0.65));
        event.setRoll(event.getRoll() + roll);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null || TurretClient.isActive()) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int width = mc.getWindow().getGuiScaledWidth();
        int height = mc.getWindow().getGuiScaledHeight();

        // 假警报：不画会穿帮的顶栏大红字横幅，改为近似应急红灯在舱内闪烁的极轻边缘微红脉动。
        var alarm = newest(PsychosisChannel.PHANTOM_ALARM);
        if (alarm != null) {
            float pulse = 0.25F + 0.75F * (float) Math.abs(Math.sin(System.nanoTime() / 260_000_000.0));
            int edgeAlpha = (int) (22 * pulse * alarm.envelope());
            int topColor = alpha(edgeAlpha, 175, 28, 22);
            int clear = alpha(0, 175, 28, 22);
            int band = Math.max(18, height / 10);
            graphics.fillGradient(0, 0, width, band, topColor, clear);
            graphics.fillGradient(0, height - band, width, height, clear, topColor);
        }

        var visual = newest(PsychosisChannel.VISUAL_AND_WHISPER);
        if (visual == null) {
            return;
        }
        float parameter = (float) CONFIG.channel(PsychosisChannel.VISUAL_AND_WHISPER).parameter();
        float strength = visual.envelope() * (0.35F + parameter * 0.65F);
        int edgeAlpha = Math.max(0, Math.min(40, (int) (34 * strength)));
        if (edgeAlpha > 1) {
            int dark = alpha(edgeAlpha, 4, 6, 14);
            int clear = alpha(0, 4, 6, 14);
            int vBand = Math.max(24, height / 6);
            graphics.fillGradient(0, 0, width, vBand, dark, clear);
            graphics.fillGradient(0, height - vBand, width, height, clear, dark);
            int hBand = Math.max(16, width / 16);
            int steps = 6;
            for (int i = 0; i < steps; i++) {
                float t = 1.0F - i / (float) steps;
                int a = (int) (edgeAlpha * 0.65F * t * t);
                if (a <= 0) {
                    continue;
                }
                int x0 = i * hBand / steps;
                int x1 = (i + 1) * hBand / steps;
                int sideColor = alpha(a, 4, 6, 14);
                graphics.fill(x0, 0, x1, height, sideColor);
                graphics.fill(width - x1, 0, width - x0, height, sideColor);
            }
        }
        if (visual.remainingTicks() < visual.totalTicks() - 20) {
            int index = Math.floorMod((int) visual.seed(), WHISPERS.length);
            int alpha = Math.min(225, (int) (210 * visual.envelope()));
            // 抬高至 ActionBar 上方，避免与原版提示条重叠。
            graphics.drawCenteredString(mc.font, Component.translatable(WHISPERS[index]),
                    width / 2, height - 92, alpha(alpha, 190, 169, 211));
        }
    }

    /**
     * 将虚拟水盒只追加到本帧的渲染输入；原始网络数组干湿判据完全不动。
     * 舱室快照已在触发瞬间按玩家当前位置核对并锁定，后续渲染只消费该快照，不再重新选舱或随玩家瞬移。
     */
    public static float[] withPhantomWater(long shipId, float[] realBoxes) {
        var flood = newest(PsychosisChannel.PHANTOM_FLOOD);
        if (flood == null) {
            return realBoxes;
        }
        EffectData data = EFFECTS.get(flood.id());
        if (data == null || data.floodRoom == null || data.floodRoom.shipId() != shipId) {
            return realBoxes;
        }
        RoomSnapshot room = data.floodRoom;

        float parameter = (float) CONFIG.channel(PsychosisChannel.PHANTOM_FLOOD).parameter();
        float rise = Math.min(1.0F, flood.progress() * 2.8F);
        float recede = Math.min(1.0F, flood.remainingTicks() / 35.0F);
        double ceilingHeight = Math.max(0.25, room.maxY() + 1.0 - room.minY() - 0.15);
        float maxHeight = (float) Math.min(ceilingHeight,
                CONFIG.channel(PsychosisChannel.PHANTOM_FLOOD).floodHeight());
        float surface = (float) (room.minY() + Math.max(0.08F, maxHeight * rise * recede));
        surface += (float) (Math.sin(flood.progress() * 22.0F) * 0.015F * parameter);

        float[] expanded = java.util.Arrays.copyOf(realBoxes, realBoxes.length + 7);
        int at = realBoxes.length;
        expanded[at] = (float) room.minX();
        expanded[at + 1] = (float) room.minY();
        expanded[at + 2] = (float) room.minZ();
        expanded[at + 3] = (float) room.maxX();
        expanded[at + 4] = (float) room.maxY();
        expanded[at + 5] = (float) room.maxZ();
        expanded[at + 6] = surface;
        return expanded;
    }

    private static RoomSnapshot resolveFloodRoom(ClientLevel level, LocalPlayer player, boolean manual) {
        ShipWaterRenderer.DryRoom dryRoom = ShipWaterRenderer.findDryRoomAt(level, player.getEyePosition());
        if (dryRoom != null) {
            return new RoomSnapshot(dryRoom.shipId(),
                    dryRoom.minX(), dryRoom.minY(), dryRoom.minZ(),
                    dryRoom.maxX(), dryRoom.maxY(), dryRoom.maxZ());
        }
        if (manual && ShipWaterRenderer.canUseEmptyFloodDemo(level, player.position())) {
            Vec3 pos = player.position();
            double minX = Math.floor(pos.x) - 1.0;
            double minZ = Math.floor(pos.z) - 1.0;
            double minY = Math.floor(pos.y);
            return new RoomSnapshot(ShipWaterStatePacket.empty().shipId(),
                    minX, minY, minZ,
                    minX + 2.0, minY + 2.0, minZ + 2.0);
        }
        return null;
    }

    /**
     * 声纳 UI 内的客户端回波，不进入 ClientSonarCache 或自动驾驶候选。
     * 采用与真实 SonarScope 相同的青绿渐变色带，并按声纳波前周期脉冲更新位置与衰减，避免匀速紫色圆环一眼穿帮。
     */
    public static void renderPhantomSonar(GuiGraphics graphics, int cx, int cy, int fieldRadius, double sonarTime) {
        for (var effect : DIRECTOR.active()) {
            if (effect.channel() != PsychosisChannel.PHANTOM_SONAR) {
                continue;
            }
            float progress = effect.progress();
            if (progress > 0.94F) {
                continue;
            }
            int count = CONFIG.channel(PsychosisChannel.PHANTOM_SONAR).sonarTargets();
            double pingIndex = Math.floor(sonarTime / SONAR_PING_TICKS);
            double waveFrac = (sonarTime % SONAR_PING_TICKS) / SONAR_PING_TICKS;
            int totalSteps = Math.max(2, (int) Math.round(effect.totalTicks() / SONAR_PING_TICKS));

            for (int target = 0; target < count; target++) {
                double baseAngle = ((effect.seed() >>> (target * 13)) & 1023) / 1024.0 * Math.PI * 2.0;
                // 位置只在每次声纳脉冲扫过时离散逼近，带轻微游动摆角。
                double stepProgress = Math.floor(progress * totalSteps) / (double) totalSteps;
                double contactFrac = Math.max(0.14, 0.86 - stepProgress * 0.70 - target * 0.06);
                double angle = baseAngle + Math.sin(pingIndex * 0.65 + target * 1.9) * 0.14;

                // 模拟声纳波前扫过目标时闪亮、之后随余晖自然衰减。
                double phaseSinceHit = waveFrac - contactFrac;
                if (phaseSinceHit < 0.0) {
                    phaseSinceHit += 1.0;
                }
                float pingFade = (float) Math.max(0.0, 1.0 - phaseSinceHit * 1.35);
                float strength = pingFade * effect.envelope();
                if (strength <= 0.04F) {
                    continue;
                }

                double radius = fieldRadius * contactFrac;
                int x = cx + (int) Math.round(Math.cos(angle) * radius);
                int y = cy + (int) Math.round(Math.sin(angle) * radius);
                int coreColor = sonarBlipColor(Math.min(1.0F, strength * 0.95F));
                int haloColor = sonarBlipColor(Math.min(0.75F, strength * 0.58F));

                // 有机非对称生物点云簇（核心亮点 + 沿切向散落的弱回波点）。
                graphics.fill(x - 1, y - 1, x + 2, y + 2, coreColor);
                for (int point = 0; point < 6; point++) {
                    long h = effect.seed() ^ (target * 31L) ^ (point * 131L) ^ ((long) pingIndex * 17L);
                    double spreadA = ((h & 255) / 255.0) * Math.PI * 2.0;
                    double dist = 2.0 + ((h >>> 8) & 3) * 1.3;
                    int px = x + (int) Math.round(Math.cos(spreadA) * dist);
                    int py = y + (int) Math.round(Math.sin(spreadA) * dist);
                    int dx = px - cx;
                    int dy = py - cy;
                    if (dx * dx + dy * dy >= (fieldRadius - 3) * (fieldRadius - 3)) {
                        continue;
                    }
                    int sz = point < 2 ? 2 : 1;
                    graphics.fill(px, py, px + sz, py + sz, point < 2 ? coreColor : haloColor);
                }
            }
        }
    }

    private static int sonarBlipColor(float strength) {
        float position = Math.max(0.0F, Math.min(1.0F, strength)) * (SONAR_GRADIENT.length - 1);
        int slot = Math.min((int) position, SONAR_GRADIENT.length - 2);
        int from = SONAR_GRADIENT[slot];
        int to = SONAR_GRADIENT[slot + 1];
        float blend = position - slot;
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = (from >>> shift) & 255;
            int b = (to >>> shift) & 255;
            result |= (int) (a + (b - a) * blend) << shift;
        }
        return result;
    }

    public static List<PhantomBreach> phantomBreaches() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return List.of();
        }
        List<PhantomBreach> out = new ArrayList<>(2);
        for (var effect : DIRECTOR.active()) {
            if (effect.channel() != PsychosisChannel.PHANTOM_BREACH) {
                continue;
            }
            EffectData data = EFFECTS.get(effect.id());
            if (data != null && data.anchor != null && isBreachSurface(level, data.anchor)) {
                out.add(new PhantomBreach(data.anchor,
                        4 + Math.min(5, (int) (effect.progress() * 6.0F))));
            }
        }
        return out;
    }

    static List<ShadowView> shadowViews() {
        List<ShadowView> out = new ArrayList<>(2);
        for (var effect : DIRECTOR.active()) {
            if (effect.channel() != PsychosisChannel.PERIPHERAL_SHADOW) {
                continue;
            }
            EffectData data = EFFECTS.get(effect.id());
            if (data != null && data.anchor != null) {
                out.add(new ShadowView(data.anchor, effect.envelope(), effect.seed()));
            }
        }
        return out;
    }

    private static boolean bind(PsychosisDirector.ActiveHallucination effect, boolean manual,
                                BlockPos preResolvedBreach, RoomSnapshot preResolvedFlood) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            DIRECTOR.cancel(effect.id());
            return false;
        }
        EffectData data = new EffectData(effect.seed());
        data.anchor = player.blockPosition();
        switch (effect.channel()) {
            case PHANTOM_AUDIO -> bindAudio(mc, player, effect, data);
            case PHANTOM_BROWNOUT -> play(mc, player.position(), SoundEvents.BEACON_DEACTIVATE,
                    SoundSource.BLOCKS, 0.24F, 0.56F + data.random.nextFloat() * 0.10F, data);
            case PHANTOM_TELEMETRY -> {
                if ("oxygenlow".equals(PsychosisEffectsMath.phantomStatusId(effect.seed()))
                        && mc.screen == null) {
                    play(mc, player.getEyePosition(), ModSounds.LOW_OXYGEN_BEEP.get(),
                            SoundSource.PLAYERS, 0.22F, 0.98F, data);
                }
            }
            case PHANTOM_FLOOD -> {
                data.floodRoom = preResolvedFlood != null
                        ? preResolvedFlood
                        : resolveFloodRoom(mc.level, player, manual);
                if (data.floodRoom == null) {
                    DIRECTOR.cancel(effect.id());
                }
            }
            case PHANTOM_ALARM -> bindAlarm(mc, player, data);
            case PHANTOM_FIRE_SMOKE -> data.anchor = findFireAnchor(mc.level, player);
            case PERIPHERAL_SHADOW -> {
                data.anchor = findShadowAnchor(mc.level, player, data.random, manual);
                if (data.anchor == null) {
                    DIRECTOR.cancel(effect.id());
                }
            }
            case PHANTOM_BREACH -> {
                data.anchor = preResolvedBreach != null
                        ? preResolvedBreach
                        : findBreachAnchor(mc.level, player);
                if (data.anchor == null) {
                    DIRECTOR.cancel(effect.id());
                    if (manual) {
                        player.displayClientMessage(Component.translatable("psychosis.no_breach_surface"), true);
                    }
                }
            }
            default -> {
            }
        }
        if (DIRECTOR.active().stream().anyMatch(active -> active.id() == effect.id())) {
            EFFECTS.put(effect.id(), data);
            return true;
        }
        data.stopSounds(mc);
        return false;
    }

    /** 10% 轻度阶段专用：仅播放微妙的舱门/铁梯/低氧/船壳金属呻吟与水压异响，不再混入反应堆熔毁警报。 */
    private static void bindAudio(Minecraft mc, LocalPlayer player,
                                  PsychosisDirector.ActiveHallucination effect, EffectData data) {
        Vec3 backward = horizontalLook(player).scale(-1.0);
        Vec3 side = new Vec3(-backward.z, 0.0, backward.x)
                .scale((data.random.nextDouble() - 0.5) * 6.0);
        Vec3 source = player.position().add(backward.scale(4.0 + data.random.nextDouble() * 5.5)).add(side);
        data.anchor = toShipAwareBlockPos(mc.level, source);
        int pick = Math.floorMod((int) effect.seed(), 5);
        SoundEvent sound;
        float volume;
        float pitch;
        switch (pick) {
            case 0 -> {
                sound = ModSounds.DOOR_TOGGLE.get();
                volume = 0.34F;
                pitch = 0.88F + data.random.nextFloat() * 0.22F;
            }
            case 1 -> {
                sound = ModSounds.LADDER_CLIMB.get();
                volume = 0.32F;
                pitch = 0.85F + data.random.nextFloat() * 0.25F;
            }
            case 2 -> {
                sound = ModSounds.LOW_OXYGEN_BEEP.get();
                volume = 0.26F;
                pitch = 0.94F + data.random.nextFloat() * 0.12F;
            }
            case 3 -> {
                // 低沉金属咯吱/敲壳回响
                sound = SoundEvents.IRON_TRAPDOOR_CLOSE;
                volume = 0.28F;
                pitch = 0.52F + data.random.nextFloat() * 0.16F;
            }
            default -> {
                // 远处深海水压微震
                sound = SoundEvents.AMBIENT_UNDERWATER_ENTER;
                volume = 0.24F;
                pitch = 0.56F + data.random.nextFloat() * 0.14F;
            }
        }
        play(mc, source, sound, SoundSource.BLOCKS, volume, pitch, data);
    }

    /** 35% 中度假警报：优先从附近真实反应堆方向响起，贴合潜艇真实空间感。 */
    private static void bindAlarm(Minecraft mc, LocalPlayer player, EffectData data) {
        BlockPos reactor = findReactorAnchor(mc.level, player);
        Vec3 source;
        if (reactor != null) {
            data.anchor = reactor;
            source = resolveWorldPos(mc.level, reactor);
        } else {
            Vec3 behind = horizontalLook(player).scale(-5.0);
            source = player.position().add(behind.x, -1.5, behind.z);
            data.anchor = toShipAwareBlockPos(mc.level, source);
        }
        play(mc, source, ModSounds.REACTOR_ALARM.get(), SoundSource.BLOCKS, 0.40F, 0.96F, data);
    }

    private static void tickEffect(Minecraft mc, LocalPlayer player,
                                   PsychosisDirector.ActiveHallucination effect) {
        EffectData data = EFFECTS.get(effect.id());
        if (data == null) {
            return;
        }
        data.sounds.removeIf(sound -> !mc.getSoundManager().isActive(sound));
        switch (effect.channel()) {
            case PHANTOM_FIRE_SMOKE -> tickFire(mc, player, effect, data);
            case PHANTOM_ALARM -> {
                if (effect.remainingTicks() == effect.totalTicks() / 2) {
                    Vec3 pos = resolveWorldPos(mc.level, data.anchor);
                    play(mc, pos, ModSounds.REACTOR_ALARM.get(), SoundSource.BLOCKS, 0.28F, 1.02F, data);
                }
            }
            case PERIPHERAL_SHADOW -> tickShadow(mc, player, effect, data);
            case PHANTOM_BREACH -> tickBreach(mc, effect, data);
            default -> {
            }
        }
    }

    private static void tickFire(Minecraft mc, LocalPlayer player,
                                 PsychosisDirector.ActiveHallucination effect, EffectData data) {
        Vec3 center = resolveWorldPos(mc.level, data.anchor);
        if (player.getEyePosition().distanceToSqr(center) < 3.24) {
            cancel(effect.id());
            return;
        }
        if (effect.remainingTicks() % 2 != 0) {
            return;
        }
        double density = CONFIG.channel(PsychosisChannel.PHANTOM_FIRE_SMOKE).parameter();
        int count = 1 + (int) Math.round(density * 2.0);
        for (int i = 0; i < count; i++) {
            double x = center.x + (data.random.nextDouble() - 0.5) * 0.7;
            double y = center.y + 0.1 + data.random.nextDouble() * 0.6;
            double z = center.z + (data.random.nextDouble() - 0.5) * 0.7;
            mc.level.addParticle(i % 3 == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                    x, y, z, 0.0, 0.025 + data.random.nextDouble() * 0.035, 0.0);
            if (i == 0 || data.random.nextFloat() < density * 0.45F) {
                mc.level.addParticle(data.random.nextBoolean() ? ParticleTypes.FLAME : ParticleTypes.ELECTRIC_SPARK,
                        x, y, z, 0.0, 0.04, 0.0);
            }
        }
    }

    private static void tickShadow(Minecraft mc, LocalPlayer player,
                                   PsychosisDirector.ActiveHallucination effect, EffectData data) {
        Vec3 worldFoot = resolveWorldPos(mc.level, data.anchor);
        Vec3 toShadow = worldFoot.add(0.0, 0.9, 0.0).subtract(player.getEyePosition());
        Vec3 look = player.getLookAngle();
        double angle = PeripheralShadowMath.angleBetween(look.x, look.y, look.z, toShadow.x, toShadow.y, toShadow.z);
        data.lookTicks = PeripheralShadowMath.advanceLookTicks(data.lookTicks, angle);
        int threshold = CONFIG.channel(PsychosisChannel.PERIPHERAL_SHADOW).shadowVanishTicks();
        if (data.lookTicks >= threshold) {
            for (int i = 0; i < 12; i++) {
                mc.level.addParticle(ParticleTypes.SMOKE,
                        worldFoot.x + (data.random.nextDouble() - 0.5) * 0.7,
                        worldFoot.y - 0.5 + data.random.nextDouble() * 1.8,
                        worldFoot.z + (data.random.nextDouble() - 0.5) * 0.7,
                        0.0, 0.025, 0.0);
            }
            cancel(effect.id());
        }
    }

    private static void tickBreach(Minecraft mc, PsychosisDirector.ActiveHallucination effect, EffectData data) {
        if (mc.level == null || data.anchor == null || !isBreachSurface(mc.level, data.anchor)) {
            cancel(effect.id());
            return;
        }
        if (effect.remainingTicks() % 4 != 0) {
            return;
        }
        Vec3 world = resolveWorldPos(mc.level, data.anchor);
        for (int i = 0; i < 2; i++) {
            mc.level.addParticle(i == 0 ? ParticleTypes.SPLASH : ParticleTypes.FALLING_WATER,
                    world.x + (data.random.nextDouble() - 0.5) * 0.7,
                    world.y + (data.random.nextDouble() - 0.5) * 0.7,
                    world.z + (data.random.nextDouble() - 0.5) * 0.7,
                    0.0, -0.15, 0.0);
        }
    }

    /**
     * 余光黑影选点：收紧至潜艇走廊真实的 3.5–8.0 格，要求 2 格可站立空气 + 实心脚底 + 视线无墙体遮挡；
     * 若玩家在移动中的 VS2 物理船上，自动换算为船坞局部坐标，确保黑影随船航行不掉队。
     */
    private static BlockPos findShadowAnchor(ClientLevel level, LocalPlayer player, Random random, boolean manual) {
        Vec3 forward = horizontalLook(player);
        Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
        Vec3 eye = player.getEyePosition();
        double baseDeg = CONFIG.channel(PsychosisChannel.PERIPHERAL_SHADOW).shadowOffsetDegrees();
        double firstSide = random.nextBoolean() ? 1.0 : -1.0;

        for (int attempt = 0; attempt < 12; attempt++) {
            double side = (attempt % 2 == 0) ? firstSide : -firstSide;
            double deg = PeripheralShadowMath.clampOffset(baseDeg + (random.nextDouble() - 0.5) * 14.0);
            double rad = Math.toRadians(deg);
            Vec3 dir = forward.scale(Math.cos(rad)).add(right.scale(Math.sin(rad) * side));
            double dist = 3.5 + random.nextDouble() * 4.5;
            Vec3 worldBase = player.position().add(dir.scale(dist));

            // 优先在 VS2 物理船船坞坐标系中验证站位与射线无遮挡。
            Vec3 shipLocal = VsSupport.available() ? VsClientTurret.worldToShip(level, worldBase) : null;
            if (shipLocal != null) {
                BlockPos shipCandidate = findStandableInLevel(level, shipLocal);
                if (shipCandidate != null) {
                    Vec3 worldCheck = resolveWorldPos(level, shipCandidate).add(0.0, 0.7, 0.0);
                    if (hasLineOfSight(level, player, eye, worldCheck)) {
                        return shipCandidate;
                    }
                }
                continue;
            }

            BlockPos candidate = findStandableInLevel(level, worldBase);
            if (candidate != null) {
                Vec3 chest = Vec3.atCenterOf(candidate).add(0.0, 0.7, 0.0);
                if (hasLineOfSight(level, player, eye, chest)) {
                    return candidate;
                }
            }
        }
        if (!manual) {
            return null;
        }
        // 手动测试兜底：贴近前方偏侧 3.5 格并做射线裁剪，确保不嵌进墙后。
        double rad = Math.toRadians(baseDeg);
        Vec3 dir = forward.scale(Math.cos(rad)).add(right.scale(Math.sin(rad) * firstSide));
        Vec3 target = eye.add(dir.scale(4.0));
        BlockHitResult hit = level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 safe = hit.getType() == HitResult.Type.MISS
                ? player.position().add(dir.scale(4.0))
                : hit.getLocation().subtract(dir.scale(0.8));
        return toShipAwareBlockPos(level, safe);
    }

    private static BlockPos findStandableInLevel(ClientLevel level, Vec3 base) {
        for (int dy = 1; dy >= -3; dy--) {
            BlockPos pos = BlockPos.containing(base.x, base.y + dy, base.z);
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                    && !level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty()) {
                return pos;
            }
        }
        return null;
    }

    private static boolean hasLineOfSight(ClientLevel level, LocalPlayer player, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS;
    }

    /** 假火与浓烟优先吸附到附近真实的电气/机器设备（兼容物理船），避免凭空浮在走廊正中央。 */
    private static BlockPos findFireAnchor(ClientLevel level, LocalPlayer player) {
        BlockPos machine = findNearbyMachine(level, player, 7, false);
        if (machine != null) {
            return machine;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 dir = horizontalLook(player);
        Vec3 end = eye.add(dir.scale(4.2));
        BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 safe = hit.getType() == HitResult.Type.MISS
                ? player.position().add(dir.scale(3.4)).add(0.0, 0.25, 0.0)
                : hit.getLocation().subtract(dir.scale(0.45));
        return toShipAwareBlockPos(level, safe);
    }

    private static BlockPos findReactorAnchor(ClientLevel level, LocalPlayer player) {
        return findNearbyMachine(level, player, 14, true);
    }

    private static BlockPos findNearbyMachine(ClientLevel level, LocalPlayer player, int radius, boolean reactorOnly) {
        BlockPos found = scanMachine(level, player.blockPosition(), radius, reactorOnly, new BlockPos.MutableBlockPos());
        if (found != null) {
            return found;
        }
        if (VsSupport.available()) {
            BlockPos[] result = new BlockPos[1];
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            VsClientTurret.nearbyYardCenters(level, player.position(), center -> {
                if (result[0] == null) {
                    result[0] = scanMachine(level, center, radius, reactorOnly, cursor);
                }
            });
            return result[0];
        }
        return null;
    }

    private static BlockPos scanMachine(ClientLevel level, BlockPos center, int radius,
                                        boolean reactorOnly, BlockPos.MutableBlockPos cursor) {
        BlockPos best = null;
        double bestDist = Double.POSITIVE_INFINITY;
        int yRange = Math.min(4, radius);
        for (int y = -yRange; y <= yRange; y++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    cursor.set(center.getX() + x, center.getY() + y, center.getZ() + z);
                    BlockState state = level.getBlockState(cursor);
                    boolean match = reactorOnly ? state.is(ModBlocks.REACTOR.get()) : isFireTargetMachine(state);
                    if (!match) {
                        continue;
                    }
                    double d2 = x * x + y * y + z * z;
                    if (!reactorOnly && d2 < 4.5) {
                        continue; // 避免直接刷在脚底导致 1 tick 内被靠近消散
                    }
                    if (d2 < bestDist) {
                        bestDist = d2;
                        best = cursor.immutable();
                    }
                }
            }
        }
        return best;
    }

    private static boolean isFireTargetMachine(BlockState state) {
        return state.is(ModBlocks.JUNCTION_BOX.get())
                || state.is(ModBlocks.REACTOR.get())
                || state.is(ModBlocks.BATTERY.get())
                || state.is(ModBlocks.SUPERCAPACITOR.get())
                || state.is(ModBlocks.ENGINE.get())
                || state.is(ModBlocks.FABRICATOR.get())
                || state.is(ModBlocks.DECONSTRUCTOR.get())
                || state.is(ModBlocks.OXYGEN_GENERATOR.get())
                || state.is(ModBlocks.DRAIN_PUMP.get())
                || state.is(ModBlocks.SMALL_PUMP.get())
                || state.is(ModBlocks.BALLAST_PUMP.get())
                || state.is(ModBlocks.VENT.get())
                || state.is(ModShipBlocks.SONAR.get())
                || state.is(ModShipBlocks.NAVIGATION_TERMINAL.get());
    }

    private static BlockPos findBreachAnchor(ClientLevel level, LocalPlayer player) {
        HitResult picked = player.pick(10.0, 0.0F, false);
        if (picked instanceof BlockHitResult hit && isBreachSurface(level, hit.getBlockPos())) {
            return hit.getBlockPos();
        }
        BlockPos[] nearby = findNearbySurface(level, player.blockPosition());
        if (nearby[0] != null) {
            return nearby[0];
        }
        if (VsSupport.available()) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            VsClientTurret.nearbyYardCenters(level, player.position(), center -> {
                if (nearby[0] != null) {
                    return;
                }
                nearby[0] = scanSurface(level, center, cursor);
            });
        }
        return nearby[0];
    }

    private static BlockPos[] findNearbySurface(ClientLevel level, BlockPos center) {
        BlockPos[] result = new BlockPos[1];
        result[0] = scanSurface(level, center, new BlockPos.MutableBlockPos());
        return result;
    }

    private static BlockPos scanSurface(ClientLevel level, BlockPos center, BlockPos.MutableBlockPos cursor) {
        for (int y = -2; y <= 2; y++) {
            for (int x = -4; x <= 4; x++) {
                for (int z = -4; z <= 4; z++) {
                    cursor.set(center.getX() + x, center.getY() + y, center.getZ() + z);
                    if (isBreachSurface(level, cursor)) {
                        return cursor.immutable();
                    }
                }
            }
        }
        return null;
    }

    private static boolean isBreachSurface(ClientLevel level, BlockPos pos) {
        return ModShipBlocks.isRepairableHull(level.getBlockState(pos));
    }

    private static BlockPos toShipAwareBlockPos(ClientLevel level, Vec3 worldPoint) {
        if (VsSupport.available()) {
            Vec3 local = VsClientTurret.worldToShip(level, worldPoint);
            if (local != null) {
                return BlockPos.containing(local);
            }
        }
        return BlockPos.containing(worldPoint);
    }

    private static Vec3 resolveWorldPos(ClientLevel level, BlockPos anchor) {
        Vec3 local = Vec3.atCenterOf(anchor);
        return VsSupport.available() ? VsClientTurret.toWorld(level, anchor, local) : local;
    }

    private static Vec3 horizontalLook(LocalPlayer player) {
        Vec3 look = player.getLookAngle();
        Vec3 horizontal = new Vec3(look.x, 0.0, look.z);
        return horizontal.lengthSqr() < 1.0E-5 ? new Vec3(0.0, 0.0, 1.0) : horizontal.normalize();
    }

    private static void play(Minecraft mc, Vec3 position, SoundEvent sound, SoundSource source,
                             float volume, float pitch, EffectData data) {
        if (mc.level != null) {
            SimpleSoundInstance instance = new SimpleSoundInstance(sound, source, volume, pitch,
                    net.minecraft.util.RandomSource.create(data.random.nextLong()),
                    position.x, position.y, position.z);
            data.sounds.add(instance);
            mc.getSoundManager().play(instance);
        }
    }

    private static PsychosisDirector.ActiveHallucination newest(PsychosisChannel channel) {
        PsychosisDirector.ActiveHallucination found = null;
        for (var effect : DIRECTOR.active()) {
            if (effect.channel() == channel) {
                found = effect;
            }
        }
        return found;
    }

    private static int alpha(int alpha, int red, int green, int blue) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (red << 16) | (green << 8) | blue;
    }

    private record RoomSnapshot(long shipId, double minX, double minY, double minZ,
                                double maxX, double maxY, double maxZ) {
    }

    private static final class EffectData {
        private final Random random;
        private final List<SoundInstance> sounds = new ArrayList<>(1);
        private BlockPos anchor;
        private RoomSnapshot floodRoom;
        private int lookTicks;

        private EffectData(long seed) {
            this.random = new Random(seed);
        }

        private void stopSounds(Minecraft mc) {
            for (SoundInstance sound : sounds) {
                mc.getSoundManager().stop(sound);
            }
            sounds.clear();
        }
    }

    /** 渲染线程只读的小值快照。 */
    record ShadowView(BlockPos anchor, float alpha, long seed) {
    }

    public record PhantomBreach(BlockPos pos, int stage) {
    }

    /** 绑定新效果前确保数据映射同样有界。 */
    private static final class ActiveEffectAccess {
        private static void removeOldestDataIfNeeded() {
            Set<Integer> live = new HashSet<>();
            for (var effect : DIRECTOR.active()) {
                live.add(effect.id());
            }
            Minecraft mc = Minecraft.getInstance();
            EFFECTS.entrySet().removeIf(entry -> {
                if (live.contains(entry.getKey())) {
                    return false;
                }
                entry.getValue().stopSounds(mc);
                return true;
            });
        }
    }
}
