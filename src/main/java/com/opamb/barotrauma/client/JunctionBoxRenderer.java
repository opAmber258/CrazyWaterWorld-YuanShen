package com.opamb.barotrauma.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 接线盒渲染器。资源：{@code geo/block/junction_box.geo.json}、
 * {@code textures/block/junction_box.png}。正面朝北，交由 GeckoLib 按 FACING 旋转。
 */
public class JunctionBoxRenderer extends GeoBlockRenderer<JunctionBoxBlockEntity> {

    public JunctionBoxRenderer() {
        super(new DefaultedBlockGeoModel<>(
                new ResourceLocation(BarotraumaMod.MOD_ID, "junction_box")) {
            @Override
            public RenderType getRenderType(JunctionBoxBlockEntity box, ResourceLocation texture) {
                return RenderType.entityCutoutNoCull(texture);
            }
        });
    }

    @Override
    public void renderRecursively(PoseStack poseStack, JunctionBoxBlockEntity box, GeoBone bone,
                                  RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                                  boolean isReRender, float partialTick, int packedLight, int packedOverlay,
                                  float red, float green, float blue, float alpha) {
        // The glass is the last child, after all depth-writing body geometry.
        if ("glass".equals(bone.getName()) && !isReRender) {
            renderType = RenderType.entityTranslucent(getTextureLocation(box));
            buffer = bufferSource.getBuffer(renderType);
        }
        super.renderRecursively(poseStack, box, bone, renderType, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedOverlay, red, green, blue, alpha);
    }
}
