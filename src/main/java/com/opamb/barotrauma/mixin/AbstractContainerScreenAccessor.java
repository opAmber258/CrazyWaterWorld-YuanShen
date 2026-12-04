package com.opamb.barotrauma.mixin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Reuses vanilla slot hit testing and click dispatch. */
@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {

    @Invoker("findSlot")
    @Nullable Slot barotrauma$findSlot(double mouseX, double mouseY);

    @Invoker("slotClicked")
    void barotrauma$slotClicked(@Nullable Slot slot, int slotId, int mouseButton, ClickType type);

    @Invoker("renderSlot")
    void barotrauma$renderSlot(GuiGraphics graphics, Slot slot);
}
