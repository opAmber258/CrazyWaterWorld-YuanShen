package com.opamb.barotrauma.mixin;

import com.opamb.barotrauma.equipment.HandsSlot;
import com.opamb.barotrauma.equipment.CarriedCrateSlots;
import com.opamb.barotrauma.client.equipment.CarriedCratePanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 双手格画在原版面板外面（快捷栏左侧），但点击必须当成正常槽位点击。
 *
 * <p>原版 {@code AbstractContainerScreen.hasClickedOutside} 把面板外的点击算成
 * {@code -999}，{@code mouseClicked} 于是把点击类型定成 {@link ClickType#THROW}；
 * 而这个 THROW 仍然带着 {@code Slot} 对象，{@code slotClicked} 会用槽位下标覆盖
 * -999，服务端就真的把双手格里的东西丢到地上。这里对 {@link HandsSlot} 的格子
 * 返回"没有点在外面"，让它走正常的拾取/放置流程。</p>
 *
 * <p>注意 {@code InventoryScreen} 自己重写了 {@code hasClickedOutside}（带配方书
 * 判定），所以背包界面还要靠 {@code InventoryScreenMixin} 里同样的注入。</p>
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin extends Screen {

    protected AbstractContainerScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
            ordinal = 0))
    private void barotrauma$drawCrateAboveWidgets(GuiGraphics graphics, int x, int y, float partialTick, CallbackInfo ci) {
        if ((Object) this instanceof InventoryScreen screen && (Object) this instanceof CarriedCratePanel.Host host) {
            host.barotrauma$cratePanel().render(graphics, screen);
        }
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderSlotHighlight(Lnet/minecraft/client/gui/GuiGraphics;IIII)V",
            remap = false))
    private void barotrauma$renderLayeredHighlight(GuiGraphics graphics, int x, int y, int z, int color) {
        Slot slot = ((AbstractContainerScreen<?>) (Object) this).getSlotUnderMouse();
        if (slot instanceof CarriedCrateSlots.Cell) {
            AbstractContainerScreen.renderSlotHighlight(graphics, x, y, CarriedCratePanel.DEPTH + 1, color);
        } else if (slot != null && (Object) this instanceof InventoryScreen screen
                && (Object) this instanceof CarriedCratePanel.Host host) {
            host.barotrauma$cratePanel().drawBehind(graphics, screen, slot,
                    () -> AbstractContainerScreen.renderSlotHighlight(graphics, x, y, z, color));
        } else {
            AbstractContainerScreen.renderSlotHighlight(graphics, x, y, z, color);
        }
    }

    @Redirect(method = "mouseClicked", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(DDI)Z"))
    private boolean barotrauma$widgetsBehindCrate(Screen screen, double x, double y, int button) {
        if ((Object) this instanceof CarriedCratePanel.Host host && host.barotrauma$cratePanel().contains(x, y)) {
            return false;
        }
        return super.mouseClicked(x, y, button);
    }

    @Inject(method = "isHovering(Lnet/minecraft/world/inventory/Slot;DD)Z", at = @At("HEAD"), cancellable = true)
    private void barotrauma$crateHover(Slot slot, double x, double y, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof CarriedCratePanel.Host host
                && !(slot instanceof CarriedCrateSlots.Cell) && host.barotrauma$cratePanel().contains(x, y)) {
            cir.setReturnValue(false);
        }
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;renderSlot(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/world/inventory/Slot;)V"))
    private void barotrauma$renderLayeredSlot(AbstractContainerScreen<?> container, GuiGraphics graphics, Slot slot) {
        AbstractContainerScreenAccessor renderer = (AbstractContainerScreenAccessor) container;
        if (container instanceof InventoryScreen screen && container instanceof CarriedCratePanel.Host host
                && !(slot instanceof CarriedCrateSlots.Cell)) {
            host.barotrauma$cratePanel().drawBehind(graphics, screen, slot,
                    () -> renderer.barotrauma$renderSlot(graphics, slot));
        } else {
            renderer.barotrauma$renderSlot(graphics, slot);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void barotrauma$releasePopupClick(double mouseX, double mouseY, int button,
                                              CallbackInfoReturnable<Boolean> cir) {
        if (com.opamb.barotrauma.client.equipment.PopupMouseGesture.release(
                (AbstractContainerScreen<?>) (Object) this, button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void barotrauma$handsSlotCountsAsInside(double mouseX, double mouseY,
                                                    int guiLeft, int guiTop, int mouseButton,
                                                    CallbackInfoReturnable<Boolean> cir) {
        AbstractContainerMenu menu = ((AbstractContainerScreen<?>) (Object) this).getMenu();
        if (menu == null) {
            return;
        }
        for (Slot slot : menu.slots) {
            if (slot instanceof HandsSlot && HandsSlot.contains(slot, guiLeft, guiTop, mouseX, mouseY)) {
                cir.setReturnValue(false);
                return;
            }
        }
        // 缩放界面在面板左边留了一条放双手格的空白：那一整条都算面板内，
        // 否则点歪 1px 就会把手上拿着的东西丢到地上。
        if ((Object) this instanceof com.opamb.barotrauma.client.gui.ScaledContainerScreen<?> scaled) {
            // 双手格箱子的内容弹窗也一样：点格子松手时不能算"面板外点击"。
            if (com.opamb.barotrauma.client.equipment.CratePreviewOverlay.isOverPopup(menu, mouseX, mouseY)) {
                cir.setReturnValue(false);
                return;
            }
            int gutter = scaled.leftGutter();
            if (gutter > 0 && mouseX < guiLeft && mouseX >= guiLeft - gutter
                    && mouseY >= guiTop && mouseY <= guiTop + scaled.getYSize()) {
                cir.setReturnValue(false);
            }
        }
    }

    /**
     * 兜底：任何还走到 THROW 的双手格点击都按普通拾取处理。
     * 服务端的 THROW 会绕过 {@code mayPickup} 直接把东西拿走丢地，不能让它落到双手格上。
     */
    @Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true)
    private void barotrauma$handsSlotNeverThrows(@Nullable Slot slot, int slotId, int mouseButton,
                                                 ClickType type, CallbackInfo ci) {
        if (type == ClickType.THROW && slot instanceof HandsSlot) {
            ((AbstractContainerScreenAccessor) this).barotrauma$slotClicked(
                    slot, slot.index, mouseButton, ClickType.PICKUP);
            ci.cancel();
        }
    }
}
