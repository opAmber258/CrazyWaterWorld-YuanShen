package com.opamb.barotrauma.item;

import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.registry.ModItems;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A tank stores the fraction already spent toward the next displayed point. */
public final class ToolConsumable {
    static final int TICKS_PER_POINT = 20;
    private static final String USE_TICKS = "BarotraumaToolUseTicks";

    private ToolConsumable() {
    }

    static boolean canFire(ItemStack tool) {
        ItemStack tank = ItemSubSlot.get(tool);
        return ItemSubSlot.accepts(tool, tank) && tank.getDamageValue() < tank.getMaxDamage();
    }

    /** Advances an active tick and returns true when that tick emptied the tank. */
    static boolean useTick(ItemStack tool, Player player, int previousToolTicks) {
        if (player.getAbilities().instabuild) return false;
        ItemStack tank = ItemSubSlot.get(tool);
        int partial = tank.hasTag() ? tank.getTag().getInt(USE_TICKS) : 0;
        int ticks = elapsedTicks(partial, previousToolTicks);
        int damage = Math.min(tank.getMaxDamage(), tank.getDamageValue() + ticks / TICKS_PER_POINT);
        tank.setDamageValue(damage);
        boolean empty = damage == tank.getMaxDamage();
        if (empty || ticks % TICKS_PER_POINT == 0) {
            if (tank.hasTag()) tank.removeTagKey(USE_TICKS);
        } else {
            tank.getOrCreateTag().putInt(USE_TICKS, ticks % TICKS_PER_POINT);
        }
        ItemSubSlot.set(tool, tank);
        return empty;
    }

    public static boolean canCombine(ItemStack tank) {
        return tank.getCount() == 1 && (tank.is(ModItems.WELDING_FUEL_TANK.get())
                || tank.is(ModItems.OXYGEN_TANK.get()));
    }

    /** Transfer only between two partly filled tanks of the same kind. */
    public static boolean combine(ItemStack donor, ItemStack receiver) {
        if (!canCombine(donor) || !canCombine(receiver) || !receiver.is(donor.getItem())) return false;
        int available = remainingTicks(donor);
        int remaining = remainingTicks(receiver);
        int capacity = receiver.getMaxDamage() * TICKS_PER_POINT;
        if (available <= 0 || available >= donor.getMaxDamage() * TICKS_PER_POINT
                || remaining <= 0 || remaining >= capacity) return false;
        int transferred = Math.min(available, capacity - remaining);
        setRemainingTicks(donor, available - transferred);
        setRemainingTicks(receiver, remaining + transferred);
        return true;
    }

    private static int remainingTicks(ItemStack tank) {
        int partial = tank.hasTag() ? Mth.clamp(tank.getTag().getInt(USE_TICKS), 0, TICKS_PER_POINT - 1) : 0;
        return (tank.getMaxDamage() - tank.getDamageValue()) * TICKS_PER_POINT - partial;
    }

    private static void setRemainingTicks(ItemStack tank, int remaining) {
        int spent = tank.getMaxDamage() * TICKS_PER_POINT - remaining;
        tank.setDamageValue(spent / TICKS_PER_POINT);
        int partial = spent % TICKS_PER_POINT;
        if (partial == 0) {
            tank.removeTagKey(USE_TICKS);
        } else {
            tank.getOrCreateTag().putInt(USE_TICKS, partial);
        }
    }

    static int elapsedTicks(int partial, int carried) {
        return Mth.clamp(partial, 0, TICKS_PER_POINT - 1)
                + Mth.clamp(carried, 0, TICKS_PER_POINT - 1) + 1;
    }
}
