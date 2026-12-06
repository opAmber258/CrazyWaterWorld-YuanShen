package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.item.TwoHanded;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The carry slot shares the hotbar row. A normal offhand uses the vanilla indicator. */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class TwoHandedHud {

    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");

    private TwoHandedHud() {
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.options.hideGui
                || minecraft.player.isSpectator()) {
            return;
        }
        if (minecraft.getCameraEntity() != minecraft.player) {
            return;
        }
        ItemStack held = minecraft.player.getOffhandItem();
        if (!held.isEmpty() && !TwoHanded.is(held)) {
            return;
        }
        GuiGraphics graphics = event.getGuiGraphics();
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        int x = width / 2 - 91 - 25;
        int y = height - 22;
        // Use the two rounded ends of the vanilla bar to frame a single cell.
        graphics.blit(WIDGETS, x, y, 0, 0, 20, 22);
        graphics.blit(WIDGETS, x + 20, y, 180, 0, 2, 22);
        if (!held.isEmpty()) {
            graphics.blit(WIDGETS, x - 1, y - 1, 0, 22, 24, 22);
            graphics.renderItem(held, x + 3, y + 3);
            graphics.renderItemDecorations(minecraft.font, held, x + 3, y + 3);
        }
    }
}
