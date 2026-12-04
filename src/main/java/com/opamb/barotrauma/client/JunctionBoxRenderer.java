package com.opamb.barotrauma.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.JunctionBoxBlock;
import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.DefaultedBlockGeoModel;
import software.bernie.geckolib.renderer.GeoBlockRenderer;

/**
 * 接线盒渲染器。资源：{@code geo/block/junction_box.geo.json}、
 * {@code textures/block/junction_box.png}。正面朝北，交由 GeckoLib 按 FACING 旋转。
 *
 * <p>放置高度模式：lower=true 时整体下移半格（顶面对齐半砖线，模型向下探出
 * 11 像素）；lower=false 为默认（顶面对齐方块顶面，向下探出 3 像素）。</p>
 */
public class JunctionBoxRenderer extends GeoBlockRenderer<JunctionBoxBlockEntity> {

    public JunctionBoxRenderer() {
        super(new DefaultedBlockGeoModel<>(
                new ResourceLocation(BarotraumaMod.MOD_ID, "junction_box")));
    }

    /** lower 模式整体下移半格；Y 平移不受朝向旋转影响，放在 GeckoLib 变换外层。 */
    @Override
    public void preRender(PoseStack poseStack, JunctionBoxBlockEntity animatable, BakedGeoModel model,
                          MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                          float partialTick, int packedLight, int packedSkyLight, float red,
                          float green, float blue, float alpha) {
        if (animatable.getBlockState().getValue(JunctionBoxBlock.LOWER)) {
            poseStack.translate(0, -0.5D, 0);
        }
        super.preRender(poseStack, animatable, model, bufferSource, buffer, isReRender,
                partialTick, packedLight, packedSkyLight, red, green, blue, alpha);
    }
}
