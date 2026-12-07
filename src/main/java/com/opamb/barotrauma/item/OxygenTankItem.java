package com.opamb.barotrauma.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Portable oxygen source. The connected equipment consumes its remaining condition. */
public class OxygenTankItem extends Item {

    public OxygenTankItem(Properties properties) {
        super(properties);
    }

    /** Match Barotrauma's truncation of ConditionPercentage without changing the stored charge. */
    public static int remainingPercent(ItemStack stack) {
        int capacity = stack.getMaxDamage();
        if (capacity <= 0) return 0;
        int remaining = Math.max(0, capacity - stack.getDamageValue());
        return (int) (100L * remaining / capacity);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.barotrauma.oxygen_tank").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.barotrauma.equipment.slot",
                Component.translatable("tooltip.barotrauma.equipment.slot.oxygen_tank"))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.barotrauma.equipment.oxygen_tank_equipped")
                .withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, level, tooltip, flag);
    }
}
