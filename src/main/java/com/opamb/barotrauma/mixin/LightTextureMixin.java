package com.opamb.barotrauma.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import com.opamb.barotrauma.client.DeepBrightnessDebug;
import com.opamb.barotrauma.client.FlashlightRenderer;
import com.opamb.barotrauma.client.VanillaLightingClient;
import com.opamb.barotrauma.client.psychosis.PsychosisClient;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 深海黑暗由光照决定。仅为手电合成保留一个不可见的材质底色。
 *
 * <p>F7（{@link VanillaLightingClient}）切到原版光照时，三项改动全部放行原版值，
 * 并把深海环境底光补回 0.1（引入灯光系统前的维度值）。</p>
 */
@Mixin(LightTexture.class)
public class LightTextureMixin {

    @Shadow @Final private NativeImage lightPixels;

    // Keep a neutral material sample of roughly 14/255 in a dark compartment.
    @Unique private static final float CABIN_AMBIENT_MIX = 0.074F;
    @Unique private boolean barotrauma$frameCustomLighting;
    @Unique private float barotrauma$frameMaterialFloor;

    @Inject(method = "updateLightTexture", at = @At("HEAD"))
    private void barotrauma$cacheFrameLighting(float partialTicks, CallbackInfo ci) {
        boolean custom = barotrauma$customLighting();
        this.barotrauma$frameCustomLighting = custom;
        if (!custom) {
            return;
        }
        // 0.75 × 0.006 × 255 向下取整为 1。合成时会把这个底色从暗处去掉。
        // 循环无关量在 16×16 像素循环外只算一次，避免每帧 256 次 VS2 逆矩阵求逆与水盒扫描。
        Minecraft mc = Minecraft.getInstance();
        float oceanFloor = FlashlightRenderer.retainsDarkMaterial() ? 0.006F : 0.0F;
        float materialFloor = Mth.lerp(FlashlightRenderer.cabinLight(mc, mc.gameRenderer.getMainCamera()),
                oceanFloor, CABIN_AMBIENT_MIX);
        this.barotrauma$frameMaterialFloor = Math.max(materialFloor, DeepBrightnessDebug.ambientMix());
    }

    /**
     * 精神错乱「假灯光电压跌落」：在最终光图上传前对 16×16 像素做轻微冷色压暗与镇流器频闪。
     * 仅客户端本地生效，不改服务端方块光、不占 PostChain，支持全维度（深海/试航/主世界）。
     */
    @Inject(method = "updateLightTexture",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;upload()V"))
    private void barotrauma$applyPsychosisBrownout(float partialTicks, CallbackInfo ci) {
        float dim = PsychosisClient.brownoutDimFactor();
        if (dim <= 0.001F || this.lightPixels == null) {
            return;
        }
        float keep = Math.max(0.08F, 1.0F - dim);
        float keepR = keep * 0.90F;
        float keepG = keep * 0.95F;
        float keepB = Math.min(1.0F, keep * 1.06F);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int abgr = this.lightPixels.getPixelRGBA(x, y);
                int a = (abgr >>> 24) & 0xFF;
                int b = Math.max(6, Math.min(255, Math.round(((abgr >>> 16) & 0xFF) * keepB)));
                int g = Math.max(5, Math.min(255, Math.round(((abgr >>> 8) & 0xFF) * keepG)));
                int r = Math.max(5, Math.min(255, Math.round((abgr & 0xFF) * keepR)));
                this.lightPixels.setPixelRGBA(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
    }

    @ModifyConstant(method = "updateLightTexture",
            constant = @Constant(floatValue = 0.04F, ordinal = 0))
    private float barotrauma$removeAmbientFloor(float original) {
        // 在夜视计算前保留一个小正数，避免 Minecraft 对绝对零光做倒数。
        return this.barotrauma$frameCustomLighting ? 0.0001F : original;
    }

    @ModifyConstant(method = "updateLightTexture",
            constant = @Constant(floatValue = 0.04F, ordinal = 1))
    private float barotrauma$keepMaterialSample(float original) {
        return this.barotrauma$frameCustomLighting ? this.barotrauma$frameMaterialFloor : original;
    }

    @Redirect(method = "updateLightTexture",
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Options;gamma()Lnet/minecraft/client/OptionInstance;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",
                    ordinal = 0))
    private Object barotrauma$fixedDeepGamma(OptionInstance<?> option) {
        return this.barotrauma$frameCustomLighting ? 0.0D : option.get();
    }

    /**
     * 原版模式把深海的环境底光还原成引入灯光系统前的 0.1。
     *
     * <p>维度 JSON 现在是 {@code ambient_light=0.0}，就算放行原版光图，没有方块光的
     * 舱室仍然是纯黑；0.1 才是这套光照改造之前的深海亮度（类似下界）。</p>
     */
    @Redirect(method = "getBrightness",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/dimension/DimensionType;ambientLight()F"))
    private static float barotrauma$vanillaAmbient(DimensionType type) {
        return VanillaLightingClient.isVanilla() && barotrauma$inDeepDimension()
                ? DeepBrightnessDebug.vanillaAmbient() : type.ambientLight();
    }

    @Unique
    private static boolean barotrauma$customLighting() {
        return !VanillaLightingClient.isVanilla() && barotrauma$inDeepDimension();
    }

    @Unique
    private static boolean barotrauma$inDeepDimension() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.level != null
                && ModDimensions.THE_DEEP.equals(minecraft.level.dimension());
    }
}
