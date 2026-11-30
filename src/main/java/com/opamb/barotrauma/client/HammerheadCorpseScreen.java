package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.equipment.BagOverlay;
import com.opamb.barotrauma.client.equipment.HandsSlotOverlay;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.client.gui.ScaledContainerScreen;
import com.opamb.barotrauma.equipment.BagSlots;
import com.opamb.barotrauma.menu.HammerheadCorpseMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

public final class HammerheadCorpseScreen extends ScaledContainerScreen<HammerheadCorpseMenu> {
    public HammerheadCorpseScreen(HammerheadCorpseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 150;
        titleLabelY = 8;
        inventoryLabelY = 54;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        PanelStyle.frame(graphics, 0, 0, imageWidth, imageHeight, PanelStyle.SERVICE);
        PanelStyle.divider(graphics, 8, 20, imageWidth - 16);
        PanelStyle.divider(graphics, 8, 48, imageWidth - 16);
        for (int i = 0; i < HammerheadCorpseMenu.CORPSE_SLOTS; i++) {
            Slot slot = menu.getSlot(i);
            PanelStyle.slot(graphics, slot.x - 1, slot.y - 1);
        }
        for (int i = 0; i < 9; i++) {
            PanelStyle.slot(graphics, HammerheadCorpseMenu.BAG_X + i * 18 - 1, HammerheadCorpseMenu.HOTBAR_Y - 1);
        }
        if (minecraft != null && minecraft.player != null) {
            BagSlots.rebuildClientAt(menu, minecraft.player, HammerheadCorpseMenu.CORPSE_SLOTS,
                    HammerheadCorpseMenu.BAG_X, HammerheadCorpseMenu.BAG_Y,
                    HammerheadCorpseMenu.BAG_WIDTH, HammerheadCorpseMenu.BAG_HEIGHT);
            BagOverlay.renderIn(graphics, 0, 0, minecraft.player,
                    HammerheadCorpseMenu.BAG_X, HammerheadCorpseMenu.BAG_Y,
                    HammerheadCorpseMenu.BAG_WIDTH, HammerheadCorpseMenu.BAG_HEIGHT);
            HandsSlotOverlay.renderIn(graphics, menu, 0, 0);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(font, title, titleLabelX, titleLabelY, 0xFFC8CDD2, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFC8CDD2, false);
    }
}
