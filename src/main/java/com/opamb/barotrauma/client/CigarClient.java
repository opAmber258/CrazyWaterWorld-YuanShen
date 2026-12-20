package com.opamb.barotrauma.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.client.psychosis.PsychosisClient;
import com.opamb.barotrauma.medical.CigarEffects;
import com.opamb.barotrauma.medical.CigarItem;
import com.opamb.barotrauma.network.CigarPacket;
import com.opamb.barotrauma.registry.ModParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class CigarClient {
    private static final float FIRST_PERSON_SCALE = 0.44f;
    private static final float GRIP_SHIFT = 2.0f / 16.0f * FIRST_PERSON_SCALE;

    // 雪茄模型直接继承 builtin/generated。空闲时补上原版 item/generated 的第一人称变换。
    private static final ItemTransform IDLE = new ItemTransform(new Vector3f(0, -90, 25),
            new Vector3f(1.13f, 3.2f, 1.13f).div(16), new Vector3f(0.68f));

    private record Exhale(Player player, InteractionHand hand, int held, int start, CigarEffects.Breath breath) {}
    private static final List<Exhale> EXHALES = new ArrayList<>();

    // 独立客户端时钟：收包与玩家 tick 顺序不固定，短吸的首帧不能漏掉。
    private static int clock;

    private CigarClient() {}

    public static void receive(CigarPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(packet.playerId()) instanceof Player player)) return;
        if (packet.ticks() == 0) {
            if (player == mc.player) {
                var config = PsychosisClient.config();
                config.setIntensity(CigarEffects.relieve(config.intensity()));
            }
            return;
        }
        EXHALES.add(new Exhale(player, packet.hand(), packet.ticks(), clock,
                CigarEffects.breath(packet.ticks())));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            EXHALES.clear();
            clock = 0;
            return;
        }
        if (mc.isPaused()) return;
        EXHALES.removeIf(e -> {
            Player p = e.player();
            if (p.level() != mc.level || p.isRemoved() || !p.isAlive()) return true;
            int age = clock - e.start();
            if (age >= 0 && age < e.breath().emissionTicks()) emit(mc, p, e.breath(), age);
            return age >= Math.max(40, e.breath().emissionTicks());
        });
        clock++;
    }

    private static void emit(Minecraft mc, Player p, CigarEffects.Breath breath, int age) {
        Vec3 look = p.getLookAngle().normalize();
        Vec3 mouth = p.getEyePosition().add(0, -0.11, 0);
        float power = breath.intensity();
        var random = p.getRandom();
        int count = breath.emitAt(age);
        for (int i = 0; i < count; i++) {
            // 球面随机方向叠加向前下方的呼气动量，长吐烟扩大扩散锥。
            double yaw = random.nextDouble() * Math.PI * 2;
            double y = random.nextDouble() * 2 - 1;
            double horizontal = Math.sqrt(1 - y * y);
            Vec3 scatter = new Vec3(Math.cos(yaw) * horizontal, y, Math.sin(yaw) * horizontal);
            Vec3 v = look.scale(0.043 + 0.17 * power).add(0, -0.016 - power * 0.07, 0)
                    .add(scatter.scale((0.065 + power * 0.40) * (0.5 + 0.5 * random.nextDouble())));
            var particle = mc.particleEngine.createParticle(ModParticles.CIGAR_SMOKE.get(),
                    mouth.x, mouth.y, mouth.z, v.x, v.y, v.z);
            if (particle instanceof CigarSmokeParticle puff) {
                double cosine = look.dot(v.normalize());
                puff.configure(power, breath.totalTicks() - age, CigarEffects.rangeScale(cosine));
            }
        }
    }

    private record Shake(float x, float y) {}

    private static boolean smoking(Player player, InteractionHand hand) {
        return player.isUsingItem() && player.getUsedItemHand() == hand
                && player.getUseItem().getItem() instanceof CigarItem;
    }

    private static Shake shake(Player player, InteractionHand hand, boolean using) {
        float partial = Minecraft.getInstance().getFrameTime();
        float time = player.tickCount + partial;
        float amplitude = using ? CigarEffects.tremor(player.getTicksUsingItem() + partial) : 0;
        if (!using) {
            for (int i = EXHALES.size() - 1; i >= 0; i--) {
                Exhale e = EXHALES.get(i);
                if (e.player() == player && e.hand() == hand) {
                    amplitude = CigarEffects.afterTremor(e.held(), clock - e.start() + partial);
                    break;
                }
            }
        }
        return new Shake(Mth.sin(time * 2.77f) * amplitude, Mth.sin(time * 3.47f + 1.2f) * amplitude);
    }

    /** 第三人称的物品层继承手臂变换，避免物品再叠一次颤抖。 */
    public static void poseArm(Player player, HumanoidModel<?> model) {
        Minecraft mc = Minecraft.getInstance();
        if (player == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) return;
        if (player.getMainHandItem().getItem() instanceof CigarItem) poseArm(player, model, InteractionHand.MAIN_HAND);
        if (player.getOffhandItem().getItem() instanceof CigarItem) poseArm(player, model, InteractionHand.OFF_HAND);
    }

    private static void poseArm(Player player, HumanoidModel<?> model, InteractionHand hand) {
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        ModelPart arm = right ? model.rightArm : model.leftArm;
        boolean using = smoking(player, hand);
        if (using) {
            arm.xRot = -1.87f + model.head.xRot;
            arm.yRot = model.head.yRot + (right ? -0.22f : 0.22f);
            arm.zRot = 0;
        }
        Shake shake = shake(player, hand, using);
        arm.xRot -= shake.y() * 0.055f;
        if (using) arm.yRot += shake.x() * 0.07f;
        else arm.zRot += shake.x() * 0.07f;
    }

    public static void poseItem(Player player, ItemDisplayContext view, boolean left, PoseStack pose,
                                MultiBufferSource buffer, int light) {
        boolean first = view.firstPerson();
        int side = left ? -1 : 1;
        InteractionHand hand = (player.getMainArm() == HumanoidArm.LEFT) == left
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        boolean using = smoking(player, hand);
        if (first) {
            if (using) {
                // 按 16×16 贴图的两个像素平移握点，手掌和雪茄一起移动。
                pose.translate(side * (-0.29 + GRIP_SHIFT), 0.365, 0.14);
            }
            Shake shake = shake(player, hand, using);
            pose.translate(shake.x() * 0.035, shake.y() * 0.027, 0);
            pose.mulPose(Axis.XP.rotationDegrees(shake.y() * 6));
            pose.mulPose(Axis.YP.rotationDegrees(shake.x() * 8));
            if (!using) {
                IDLE.apply(left, pose);
                return;
            }
            if (player instanceof LocalPlayer local && !local.isInvisible()) {
                drawGrip(local, pose, buffer, light, side);
            }
        }
        if (using) {
            // 右手向右侧移，燃烧端朝左前方，左手镜像。
            pose.mulPose(Axis.XP.rotationDegrees(first ? -7 : 18));
            pose.mulPose(Axis.YP.rotationDegrees(-90 + side * (first ? 34 : 30)));
            pose.mulPose(Axis.ZP.rotationDegrees(first ? -53 : -45));
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(-90));
        }
        float scale = first ? FIRST_PERSON_SCALE : 0.38f;
        pose.scale(scale, scale, scale);
    }

    /** 第一人称手掌和袖子与雪茄共用握持点和同一份颤抖变换。 */
    private static void drawGrip(LocalPlayer player, PoseStack pose, MultiBufferSource buffer,
                                 int light, int side) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player)
                instanceof PlayerRenderer renderer)) return;
        pose.pushPose();
        pose.translate(side * 0.065, -0.105, 0.055);
        pose.mulPose(Axis.ZP.rotationDegrees(side * 32));
        pose.mulPose(Axis.XP.rotationDegrees(-48));
        pose.scale(0.68f, 0.68f, 0.68f);
        pose.translate(side * 6.0 / 16, -10.0 / 16, 0);
        if (side > 0) renderer.renderRightHand(pose, buffer, light, player);
        else renderer.renderLeftHand(pose, buffer, light, player);
        pose.popPose();
    }
}
