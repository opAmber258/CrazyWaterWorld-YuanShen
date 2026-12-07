package com.opamb.barotrauma.mixin;

import com.mojang.blaze3d.shaders.BlendMode;
import com.opamb.barotrauma.item.TwoHanded;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 去掉原版氧气泡条与心数血条。
 *
 * <p>本模组用空气海域 + 医疗服务系统的 OXYGEN_LOW 表达缺氧，原版那排气泡既不
 * 对应潜水服氧气瓶，也不对应缺氧病症（它只看玩家空气值）。缺氧反馈改由
 * {@code HypoxiaVignette} 的屏幕边框变黑承担。</p>
 *
 * <p>血条改由 {@code BaroHud} 在右下角按潜渊症布局重画（长方形活力条 + 残影动画），
 * 原版 10 颗心整段取消；饥饿/载具血量等其它 HUD 不受影响。</p>
 */
@Mixin(Gui.class)
public abstract class GuiMixin {
    @Unique
    private static final BlendMode barotrauma$opaqueBlend = new BlendMode();
    @Unique
    private static final BlendMode barotrauma$positionTexBlend =
            new BlendMode(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL14.GL_FUNC_ADD);

    @Inject(method = "renderVignette", at = @At("HEAD"))
    private void barotrauma$prepareVignetteBlend(GuiGraphics graphics, Entity camera, CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if (level == null || !ModDimensions.THE_DEEP.equals(level.dimension())) {
            return;
        }
        // Cache the blit's shader blend before vanilla chooses its multiplicative blend factors.
        barotrauma$opaqueBlend.apply();
        barotrauma$positionTexBlend.apply();
    }

    @Redirect(method = "renderPlayerHealth",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getAirSupply()I"))
    private int barotrauma$hideAirBubbles(Player player) {
        return player.getMaxAirSupply();
    }

    @Redirect(method = "renderPlayerHealth",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean barotrauma$neverEyeInWater(Player player, TagKey<Fluid> fluid) {
        return false;
    }

    /** 原版心数血条整段不画；活力条由 {@code BaroHud} 负责。 */
    @Inject(method = "renderHearts", at = @At("HEAD"), cancellable = true)
    private void barotrauma$hideVanillaHearts(GuiGraphics graphics, Player player,
                                              int x, int y, int height, int offset,
                                              float health, int lastHealth, int healthDiff,
                                              int absorption, boolean highlight, CallbackInfo ci) {
        ci.cancel();
    }

    @Redirect(method = "renderHotbar",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack barotrauma$vanillaOffhand(Player player) {
        ItemStack offhand = player.getOffhandItem();
        return TwoHanded.is(offhand) ? ItemStack.EMPTY : offhand;
    }

    @Redirect(method = "tick()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;getSelected()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack barotrauma$highlightCarriedItem(Inventory inventory) {
        ItemStack hands = TwoHanded.heldBy(inventory.player);
        return hands.isEmpty() ? inventory.getSelected() : hands;
    }

    /** The carry slot draws the selection while the hotbar is locked. */
    @Redirect(method = "renderHotbar",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"))
    private void barotrauma$hideHotbarSelectionWhenCarrying(GuiGraphics graphics, ResourceLocation location,
                                                            int x, int y, int u, int v,
                                                            int width, int height) {
        if (u == 0 && v == 22 && width == 24
                && Minecraft.getInstance().getCameraEntity() instanceof Player player
                && TwoHanded.is(player.getOffhandItem())) {
            return;
        }
        graphics.blit(location, x, y, u, v, width, height);
    }
}
