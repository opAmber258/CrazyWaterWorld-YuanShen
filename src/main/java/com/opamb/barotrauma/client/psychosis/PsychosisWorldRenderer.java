package com.opamb.barotrauma.client.psychosis;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.ship.vs.VsClientTurret;
import com.opamb.barotrauma.ship.vs.VsSupport;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 不生成服务端实体的余光黑影；视野正视判定在 PsychosisClient tick 中完成。
 * 采用世界竖直 Y 轴的圆柱公告牌并支持物理船坐标变换，避免抬头/低头倾倒或开船掉队。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class PsychosisWorldRenderer {
    private static final BufferBuilder BUILDER = new BufferBuilder(4096);
    private static final MultiBufferSource.BufferSource BUFFERS = MultiBufferSource.immediate(BUILDER);
    private static final Vec3 WORLD_UP = new Vec3(0.0, 1.0, 0.0);

    private PsychosisWorldRenderer() {
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        var shadows = PsychosisClient.shadowViews();
        Minecraft mc = Minecraft.getInstance();
        if (shadows.isEmpty() || mc.level == null) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        Matrix4f matrix = event.getPoseStack().last().pose();
        VertexConsumer vertices = BUFFERS.getBuffer(RenderType.debugQuads());
        double seconds = System.nanoTime() / 1_000_000_000.0;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        try {
            for (PsychosisClient.ShadowView shadow : shadows) {
                Vec3 localCenter = Vec3.atCenterOf(shadow.anchor());
                Vec3 worldCenter = VsSupport.available()
                        ? VsClientTurret.toWorld(mc.level, shadow.anchor(), localCenter)
                        : localCenter;
                if (worldCenter.distanceToSqr(eye) > 20.0 * 20.0) {
                    continue;
                }
                Vec3 rel = worldCenter.subtract(eye);
                Vec3 horizToShadow = new Vec3(rel.x, 0.0, rel.z);
                Vec3 right = horizToShadow.lengthSqr() < 1.0E-5
                        ? new Vec3(camera.getLeftVector()).scale(-1.0D)
                        : new Vec3(-horizToShadow.z, 0.0, horizToShadow.x).normalize();
                drawShadow(vertices, matrix, rel, right, shadow, seconds);
            }
            BUFFERS.endBatch(RenderType.debugQuads());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void drawShadow(VertexConsumer vertices, Matrix4f matrix, Vec3 center,
                                   Vec3 right, PsychosisClient.ShadowView shadow, double seconds) {
        double phase = (shadow.seed() & 255) * 0.05;
        double sway = Math.sin(seconds * 1.4 + phase) * 0.035;
        float alpha = Math.max(0.0F, Math.min(0.46F, shadow.alpha() * 0.38F));
        // 多层柔和竖直暗影轮廓：外层薄雾光晕 + 细长剪影，保持低调不突兀。
        rectangle(vertices, matrix, center, right, -0.58 + sway, 0.05, 0.58 + sway, 1.88,
                0.012F, 0.014F, 0.024F, alpha * 0.16F);
        rectangle(vertices, matrix, center, right, -0.40 + sway * 0.7, 0.12, 0.40 + sway * 0.7, 1.78,
                0.010F, 0.012F, 0.022F, alpha * 0.32F);
        // 躯干与肩部
        rectangle(vertices, matrix, center, right, -0.30 + sway * 0.5, 0.52, 0.30 + sway * 0.5, 1.38,
                0.008F, 0.008F, 0.016F, alpha * 0.88F);
        // 头部剪影（略微收窄，更像潜水服轮廓）
        rectangle(vertices, matrix, center, right, -0.20 + sway * 0.4, 1.39, 0.20 + sway * 0.4, 1.79,
                0.006F, 0.006F, 0.012F, alpha * 0.95F);
        // 双腿立于甲板
        rectangle(vertices, matrix, center, right, -0.25, 0.0, -0.05, 0.55,
                0.008F, 0.008F, 0.015F, alpha * 0.80F);
        rectangle(vertices, matrix, center, right, 0.05, 0.0, 0.25, 0.55,
                0.008F, 0.008F, 0.015F, alpha * 0.80F);
        // 垂落双臂
        rectangle(vertices, matrix, center, right, -0.44 + sway * 0.6, 0.62, -0.29 + sway * 0.6, 1.32,
                0.009F, 0.008F, 0.018F, alpha * 0.68F);
        rectangle(vertices, matrix, center, right, 0.29 + sway * 0.6, 0.62, 0.44 + sway * 0.6, 1.32,
                0.009F, 0.008F, 0.018F, alpha * 0.68F);
    }

    private static void rectangle(VertexConsumer vertices, Matrix4f matrix, Vec3 center,
                                  Vec3 right, double left, double bottom,
                                  double rightEdge, double top,
                                  float red, float green, float blue, float alpha) {
        Vec3 a = offset(center, right, left, bottom);
        Vec3 b = offset(center, right, rightEdge, bottom);
        Vec3 c = offset(center, right, rightEdge, top);
        Vec3 d = offset(center, right, left, top);
        vertex(vertices, matrix, a, red, green, blue, alpha);
        vertex(vertices, matrix, b, red, green, blue, alpha);
        vertex(vertices, matrix, c, red, green, blue, alpha);
        vertex(vertices, matrix, d, red, green, blue, alpha);
    }

    private static Vec3 offset(Vec3 center, Vec3 right, double horizontal, double vertical) {
        // anchor 的中心在方块脚底上方 0.5 格，扣除使 y=0 恰好落在甲板表面。
        return center.add(right.scale(horizontal)).add(WORLD_UP.scale(vertical - 0.5));
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vec3 point,
                               float red, float green, float blue, float alpha) {
        vertices.vertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .color(red, green, blue, alpha).endVertex();
    }
}
