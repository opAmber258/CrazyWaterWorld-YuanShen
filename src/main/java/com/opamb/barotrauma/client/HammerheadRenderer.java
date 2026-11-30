package com.opamb.barotrauma.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.HammerheadBend;
import com.opamb.barotrauma.entity.HammerheadEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

final class HammerheadRenderer extends GeoEntityRenderer<HammerheadEntity> {
    HammerheadRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
    }

    @Override
    public int getPackedOverlay(HammerheadEntity mob, float u) {
        return mob.isDeadOrDying() ? OverlayTexture.NO_OVERLAY : super.getPackedOverlay(mob, u);
    }

    @Override
    public boolean shouldRender(HammerheadEntity mob, Frustum frustum, double x, double y, double z) {
        return super.shouldRender(mob, frustum, x, y, z)
                || mob.shouldRender(x, y, z) && frustum.isVisible(mob.getBoundingBox().inflate(13));
    }

    @Override
    protected void applyRotations(HammerheadEntity mob, PoseStack pose, float age, float yaw, float partialTick) {
        pose.translate(0, HammerheadEntity.BODY_HEIGHT / 2, 0);
        // The exported hammer face points along +Z. Rotate about the thorax, not the ground origin.
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, mob.yRotO, mob.getYRot())));
        pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partialTick, mob.xRotO, mob.getXRot())));
        if (mob.isDeadOrDying()) {
            pose.mulPose(Axis.ZP.rotationDegrees(mob.corpseRoll(partialTick)));
        }
        pose.translate(0, -HammerheadEntity.MODEL_AXIS_Y, 0);
    }

    private static final class Model extends GeoModel<HammerheadEntity> {
        private static final String[] CLAWS = {"pectoral_l", "pectoral_r", "ventral_l", "ventral_r"};
        private static final ResourceLocation GEO = new ResourceLocation(BarotraumaMod.MOD_ID, "geo/entity/hammerhead.geo.json");
        private static final ResourceLocation TEXTURE = new ResourceLocation(BarotraumaMod.MOD_ID, "textures/entity/hammerhead.png");
        private static final ResourceLocation ANIMATION = new ResourceLocation(BarotraumaMod.MOD_ID, "animations/entity/hammerhead.animation.json");

        @Override public ResourceLocation getModelResource(HammerheadEntity mob) { return GEO; }
        @Override public ResourceLocation getTextureResource(HammerheadEntity mob) { return TEXTURE; }
        @Override public ResourceLocation getAnimationResource(HammerheadEntity mob) { return ANIMATION; }

        @Override
        public void setCustomAnimations(HammerheadEntity mob, long instanceId, AnimationState<HammerheadEntity> state) {
            HammerheadBend bend = mob.bend(state.getPartialTick());
            var stroke = bend.stroke();
            getBone("Tail1").ifPresent(b -> b.setRotY(-stroke.first() * Mth.DEG_TO_RAD));
            getBone("Tail2").ifPresent(b -> b.setRotY(-bend.middleStroke() * Mth.DEG_TO_RAD));
            getBone("Tail3").ifPresent(b -> b.setRotY(-bend.lastStroke() * Mth.DEG_TO_RAD));
            steer("steer_hammer", bend.head());
            steer("steer_tail", bend.tail());
            steer("steer_tip", bend.tip());
            for (int i = 0; i < CLAWS.length; i++) {
                poseClaw(CLAWS[i], mob.clawAngles(i, false, state.getPartialTick()));
                poseClaw(CLAWS[i] + "_hook", mob.clawAngles(i, true, state.getPartialTick()));
            }
        }

        private void poseClaw(String boneName, HammerheadBend.Angles angles) {
            getBone(boneName).ifPresent(bone -> {
                bone.setRotX(angles.pitch() * Mth.DEG_TO_RAD);
                bone.setRotY(angles.yaw() * Mth.DEG_TO_RAD);
                bone.setRotZ(0);
            });
        }

        private void steer(String boneName, HammerheadBend.Angles angles) {
            getBone(boneName).ifPresent(bone -> {
                bone.setRotY(-angles.yaw() * Mth.DEG_TO_RAD);
                bone.setRotX(angles.pitch() * Mth.DEG_TO_RAD);
            });
        }
    }
}
