package com.opamb.barotrauma.client.equipment;

import com.opamb.barotrauma.equipment.CarriedCrateSlots;
import com.opamb.barotrauma.menu.CrateMenu;
import com.opamb.barotrauma.mixin.SlotPositionAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.Slot;

/** Positions the real crate slots in a draggable pane attached to the inventory screen. */
public final class CarriedCratePanel {
    public static final int DEPTH = 120;
    private static final int CELL = CrateMenu.CRATE_CELL;
    private static final int PAD = 4;
    private static final int HEADER = 18;

    private int x;
    private int y;
    private int width;
    private int height;
    private int dragX;
    private int dragY;
    private Integer movedX;
    private int movedY;
    private boolean dragging;
    private boolean visible;

    public interface Host {
        CarriedCratePanel barotrauma$cratePanel();
    }

    public static void openInventory(int index) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.containerMenu != minecraft.player.inventoryMenu) return;
        if (!(minecraft.screen instanceof InventoryScreen)) {
            if (minecraft.screen != null) return;
            minecraft.setScreen(new InventoryScreen(minecraft.player));
        }
        CarriedCrateSlots.of(minecraft.player.inventoryMenu).select(index);
    }

    public void layout(InventoryScreen screen, boolean show) {
        int capacity = show ? CarriedCrateSlots.of(screen.getMenu()).capacity() : 0;
        visible = capacity > 0;
        if (!visible) {
            dragging = false;
            return;
        }
        int columns = CrateMenu.columnsFor(capacity);
        width = columns * CELL + 2 * PAD;
        height = HEADER + PAD + (capacity + columns - 1) / columns * CELL;
        x = Mth.clamp(movedX == null ? screen.getGuiLeft() - width - 6 : movedX,
                3, Math.max(3, screen.width - width - 3));
        y = Mth.clamp(movedX == null ? screen.getGuiTop() : movedY,
                3, Math.max(3, screen.height - height - 3));
        for (int i = 0; i < capacity; i++) {
            Slot slot = screen.getMenu().getSlot(CarriedCrateSlots.START + i);
            SlotPositionAccessor pos = (SlotPositionAccessor) slot;
            pos.barotrauma$setX(x + PAD + 1 + i % columns * CELL - screen.getGuiLeft());
            pos.barotrauma$setY(y + HEADER + 1 + i / columns * CELL - screen.getGuiTop());
        }
    }

    public void render(GuiGraphics g, InventoryScreen screen) {
        if (!visible) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, DEPTH);
        draw(g, screen);
        g.pose().popPose();
    }

    private void draw(GuiGraphics g, InventoryScreen screen) {
        var crate = CarriedCrateSlots.of(screen.getMenu());
        g.fill(x, y, x + width, y + height, 0xFF7A8582);
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF191F21);
        g.fill(x + 1, y + 1, x + width - 1, y + HEADER - 2, 0xFF344347);
        int grip = x + width - 11;
        for (int row = 0; row < 3; row++) {
            g.fill(grip, y + 6 + row * 2, grip + 6, y + 7 + row * 2, 0xFFB3BFBB);
        }
        var font = Minecraft.getInstance().font;
        String title = font.plainSubstrByWidth(crate.host().getHoverName().getString(), width - 18);
        g.drawString(font, title, x + PAD, y + 5, 0xFFF4F4F0, false);
        for (int i = 0; i < crate.capacity(); i++) {
            Slot slot = screen.getMenu().getSlot(CarriedCrateSlots.START + i);
            int sx = screen.getGuiLeft() + slot.x;
            int sy = screen.getGuiTop() + slot.y;
            g.fill(sx - 1, sy - 1, sx + 17, sy + 17, 0xFF424846);
            g.fill(sx, sy, sx + 16, sy + 16, 0xFF8B8B8B);
        }
    }

    public boolean contains(double mouseX, double mouseY) {
        return visible && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** Paint the visible parts of a slot underneath the opaque crate panel. */
    public void drawBehind(GuiGraphics graphics, InventoryScreen screen, Slot slot, Runnable draw) {
        int left = screen.getGuiLeft() + slot.x - 2;
        int top = screen.getGuiTop() + slot.y - 2;
        int right = left + 22;
        int bottom = top + 22;
        int paneRight = x + width;
        int paneBottom = y + height;
        if (!visible || right <= x || left >= paneRight || bottom <= y || top >= paneBottom) {
            draw.run();
            return;
        }

        // GuiGraphics scissor coordinates are absolute, even during the translated slot pass.
        drawClipped(graphics, draw, left, top, x, bottom);
        drawClipped(graphics, draw, paneRight, top, right, bottom);
        int middleLeft = Math.max(left, x);
        int middleRight = Math.min(right, paneRight);
        drawClipped(graphics, draw, middleLeft, top, middleRight, y);
        drawClipped(graphics, draw, middleLeft, paneBottom, middleRight, bottom);
    }

    private static void drawClipped(GuiGraphics graphics, Runnable draw, int left, int top, int right, int bottom) {
        if (left >= right || top >= bottom) return;
        graphics.enableScissor(left, top, right, bottom);
        try {
            draw.run();
        } finally {
            graphics.disableScissor();
        }
    }

    public boolean press(InventoryScreen screen, double mouseX, double mouseY, int button, Slot slot) {
        if (!contains(mouseX, mouseY) || slot instanceof CarriedCrateSlots.Cell) return false;
        if (mouseY < y + HEADER && screen.getMenu().getCarried().isEmpty()) {
            if (button == 0) {
                dragging = true;
                dragX = (int) mouseX - x;
                dragY = (int) mouseY - y;
            } else if (button == 1) {
                movedX = null;
                layout(screen, true);
            }
        }
        return true;
    }

    public boolean drag(InventoryScreen screen, double mouseX, double mouseY, int button) {
        if (!dragging || button != 0) return false;
        movedX = (int) mouseX - dragX;
        movedY = (int) mouseY - dragY;
        layout(screen, true);
        return true;
    }

    public void release(int button) {
        if (button == 0) dragging = false;
    }
}
