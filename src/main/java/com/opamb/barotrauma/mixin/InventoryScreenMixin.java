package com.opamb.barotrauma.mixin;

import com.opamb.barotrauma.client.equipment.BagOverlay;
import com.opamb.barotrauma.client.equipment.CarriedCratePanel;
import com.opamb.barotrauma.client.equipment.EquipmentScreenOverlay;
import com.opamb.barotrauma.client.equipment.ItemSubSlotOverlay;
import com.opamb.barotrauma.client.equipment.PopupMouseGesture;
import com.opamb.barotrauma.equipment.BagSlots;
import com.opamb.barotrauma.equipment.CarriedCrateSlots;
import com.opamb.barotrauma.equipment.HandsSlot;
import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.item.CrateItem;
import com.opamb.barotrauma.item.ToolConsumable;
import com.opamb.barotrauma.network.ItemSubSlotPacket;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.OpenCratePacket;
import com.opamb.barotrauma.network.TankDragPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在原版背包界面上补画：
 * <ul>
 *   <li>装备背包区域（工具带/背包提供的格子 + 物品贴图底纹）；</li>
 *   <li>左侧/右侧的装备槽背景与空槽 tooltip；</li>
 *   <li>潜水服/焊接工具的悬停子格（氧气瓶/油箱）。</li>
 * </ul>
 *
 * <p>注入 {@code renderBg} 的 TAIL 而不是重写整个界面，所以继承
 * {@code InventoryScreen} 的医疗界面也会自动带上。</p>
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends EffectRenderingInventoryScreen<InventoryMenu> implements CarriedCratePanel.Host {
    @Shadow private boolean widthTooNarrow;
    @Unique private int barotrauma$pressedSlot = -1;
    @Unique private boolean barotrauma$pressedPopup;
    @Unique private ItemStack barotrauma$dragTank = ItemStack.EMPTY;
    @Unique private double barotrauma$pressX;
    @Unique private double barotrauma$pressY;
    @Unique private boolean barotrauma$dragged;
    @Unique private final CarriedCratePanel barotrauma$cratePanel = new CarriedCratePanel();

    @Override
    public CarriedCratePanel barotrauma$cratePanel() {
        return barotrauma$cratePanel;
    }

    protected InventoryScreenMixin(InventoryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (barotrauma$cratePanel.drag((InventoryScreen) (Object) this, mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && barotrauma$pressedSlot >= 0 && barotrauma$movedFromPress(mouseX, mouseY)) {
            barotrauma$dragged = true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Inject(method = "renderBg", at = @At("TAIL"))
    private void barotrauma$renderEquipmentSlots(GuiGraphics graphics, float partialTick,
                                                 int mouseX, int mouseY, CallbackInfo ci) {
        InventoryScreen screen = (InventoryScreen) (Object) this;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            // 装备的背包换了（容量变化）→ 重建 9..20 的格子位置，再画。
            BagSlots.rebuildClient(screen.getMenu(), minecraft.player);
            BagOverlay.render(graphics, screen.getGuiLeft(), screen.getGuiTop(), minecraft.player);
        }
        // 创造物品栏会把 47 号双手栏位挪出屏幕，回到背包界面时复位。
        if (screen.getMenu().slots.size() > HandsSlot.MENU_INDEX) {
            var hands = screen.getMenu().slots.get(
                    HandsSlot.MENU_INDEX);
            if (hands instanceof HandsSlot) {
                SlotPositionAccessor accessor = (SlotPositionAccessor) hands;
                accessor.barotrauma$setX(HandsSlot.X);
                accessor.barotrauma$setY(HandsSlot.Y);
            }
        }
        EquipmentScreenOverlay.renderSlots(graphics, screen.getMenu(),
                screen.getGuiLeft(), screen.getGuiTop());
        barotrauma$cratePanel.layout(screen, !widthTooNarrow || !screen.getRecipeBookComponent().isVisible());
    }

    @Redirect(method = "mouseClicked", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/recipebook/RecipeBookComponent;mouseClicked(DDI)Z"))
    private boolean barotrauma$recipeBehindCrate(RecipeBookComponent book, double x, double y, int button) {
        return !barotrauma$cratePanel.contains(x, y) && book.mouseClicked(x, y, button);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void barotrauma$renderEquipmentTooltip(GuiGraphics graphics, int mouseX, int mouseY,
                                                   float partialTick, CallbackInfo ci) {
        InventoryScreen screen = (InventoryScreen) (Object) this;
        if (widthTooNarrow && screen.getRecipeBookComponent().isVisible()) {
            return;
        }
        EquipmentScreenOverlay.renderTooltip(graphics, screen.getMenu(),
                screen.getSlotUnderMouse(), mouseX, mouseY);
        if (!barotrauma$cratePanel.contains(mouseX, mouseY)) {
            ItemSubSlotOverlay.render(graphics, screen.getMenu(),
                    screen.getGuiLeft(), screen.getGuiTop(), mouseX, mouseY);
        }
        // 赃物（任务货物）格子上的红手。
        com.opamb.barotrauma.client.StolenMarker.renderSlots(graphics, screen.getMenu(),
                screen.getGuiLeft(), screen.getGuiTop());
    }

    /** The part of the carry slot outside the panel is still a normal slot. */
    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void barotrauma$handsSlotCountsAsInside(double mouseX, double mouseY,
                                                    int guiLeft, int guiTop, int mouseButton,
                                                    CallbackInfoReturnable<Boolean> cir) {
        InventoryScreen screen = (InventoryScreen) (Object) this;
        Slot target = ((AbstractContainerScreenAccessor) screen).barotrauma$findSlot(mouseX, mouseY);
        if (target instanceof HandsSlot || barotrauma$cratePanel.contains(mouseX, mouseY)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
    private void barotrauma$releasePopupClick(double mouseX, double mouseY, int button,
                                              CallbackInfoReturnable<Boolean> cir) {
        InventoryScreen screen = (InventoryScreen) (Object) this;
        barotrauma$cratePanel.release(button);
        boolean captured = PopupMouseGesture.release(screen, button);
        if (button == 0 && barotrauma$pressedSlot >= 0) {
            boolean dragged = barotrauma$dragged || barotrauma$movedFromPress(mouseX, mouseY);
            int popup = barotrauma$cratePanel.contains(mouseX, mouseY) ? -1
                    : ItemSubSlotOverlay.hitTest(screen.getMenu(), mouseX, mouseY);
            if (dragged && barotrauma$dropTank(screen, popup, mouseX, mouseY)) {
                captured = true;
            } else if (!dragged && barotrauma$pressedPopup && popup == barotrauma$pressedSlot) {
                ModNetwork.sendToServer(new ItemSubSlotPacket(popup, null));
            }
            barotrauma$pressedSlot = -1;
            barotrauma$dragTank = ItemStack.EMPTY;
        }
        if (captured) {
            screen.setDragging(false);
            cir.setReturnValue(true);
        }
    }

    @Unique
    private boolean barotrauma$dropTank(InventoryScreen screen, int popup, double x, double y) {
        AbstractContainerMenu menu = screen.getMenu();
        ItemStack donor = barotrauma$dragTank;
        if (donor.isEmpty() || (barotrauma$pressedPopup ? !menu.getCarried().isEmpty()
                : !ItemStack.matches(donor, menu.getCarried()))) return false;
        Slot target = popup >= 0 ? menu.getSlot(popup)
                : ((AbstractContainerScreenAccessor) screen).barotrauma$findSlot(x, y);
        if (target == null || target.index == barotrauma$pressedSlot || !target.isActive()) return false;
        ItemStack stack = target.getItem();
        boolean nested = ItemSubSlot.accepts(stack, donor);
        if (!nested && (popup >= 0 || !stack.is(donor.getItem()))) return false;
        ModNetwork.sendToServer(new TankDragPacket(barotrauma$pressedSlot, barotrauma$pressedPopup,
                target.index, nested));
        return true;
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void barotrauma$subSlotClick(double mouseX, double mouseY, int button,
                                         CallbackInfoReturnable<Boolean> cir) {
        InventoryScreen screen = (InventoryScreen) (Object) this;
        if (widthTooNarrow && screen.getRecipeBookComponent().isVisible()) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (button == 0) {
            barotrauma$pressedSlot = -1;
            barotrauma$dragTank = ItemStack.EMPTY;
        }
        barotrauma$cratePanel.layout(screen, true);
        Slot target = ((AbstractContainerScreenAccessor) screen).barotrauma$findSlot(mouseX, mouseY);
        if (barotrauma$cratePanel.press(screen, mouseX, mouseY, button, target)) {
            PopupMouseGesture.capture(screen, button);
            cir.setReturnValue(true);
            return;
        }
        if (!(target instanceof CarriedCrateSlots.Cell) && (button == 0 || button == 1)
                && ItemSubSlotOverlay.isOverPopup(menu, mouseX, mouseY)) {
            int index = ItemSubSlotOverlay.hitTest(menu, mouseX, mouseY);
            if (button == 0 && index >= 0) {
                ItemStack tank = ItemSubSlot.get(menu.getSlot(index).getItem());
                barotrauma$trackPress(index, true, mouseX, mouseY,
                        menu.getCarried().isEmpty() ? tank : ItemStack.EMPTY);
            }
            PopupMouseGesture.capture(screen, button);
            cir.setReturnValue(true);
            return;
        }
        if (button == 0 && menu.getCarried().isEmpty() && !Screen.hasShiftDown()
                && !Minecraft.getInstance().options.touchscreen().get()) {
            if (target != null && ToolConsumable.canCombine(target.getItem())) {
                barotrauma$trackPress(target.index, false, mouseX, mouseY, target.getItem());
            }
        }
        // A carried stack keeps vanilla right-click placement, even on a crate slot.
        if (button == 1 && menu.getCarried().isEmpty()) {
            if (target != null && target.getItem().getItem() instanceof CrateItem crate
                    && crate.capacity() > 0) {
                ModNetwork.sendToServer(new OpenCratePacket(target.index));
                PopupMouseGesture.capture(screen, button);
                cir.setReturnValue(true);
            }
        }
    }

    @Unique
    private void barotrauma$trackPress(int index, boolean popup, double x, double y, ItemStack tank) {
        barotrauma$pressedSlot = index;
        barotrauma$pressedPopup = popup;
        barotrauma$pressX = x;
        barotrauma$pressY = y;
        barotrauma$dragged = false;
        barotrauma$dragTank = ToolConsumable.canCombine(tank) ? tank.copy() : ItemStack.EMPTY;
    }

    @Unique
    private boolean barotrauma$movedFromPress(double x, double y) {
        return Math.abs(x - barotrauma$pressX) >= 3 || Math.abs(y - barotrauma$pressY) >= 3;
    }
}
