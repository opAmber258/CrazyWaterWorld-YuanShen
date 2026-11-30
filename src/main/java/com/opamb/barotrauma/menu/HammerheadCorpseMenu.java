package com.opamb.barotrauma.menu;

import com.opamb.barotrauma.entity.HammerheadEntity;
import com.opamb.barotrauma.equipment.BagSlots;
import com.opamb.barotrauma.equipment.HandsSlot;
import com.opamb.barotrauma.registry.ModMenus;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.Nullable;

public final class HammerheadCorpseMenu extends AbstractContainerMenu {
    public static final int CORPSE_SLOTS = HammerheadEntity.CORPSE_SLOTS;
    public static final int BAG_X = 8;
    public static final int BAG_Y = 66;
    public static final int BAG_WIDTH = 160;
    public static final int BAG_HEIGHT = 54;
    public static final int HOTBAR_Y = BAG_Y + 58;
    private static final int HOTBAR_START = CORPSE_SLOTS + 27;
    private static final int HOTBAR_END = HOTBAR_START + 9;

    private final HammerheadEntity corpse;

    public HammerheadCorpseMenu(int id, Inventory inventory, FriendlyByteBuf ignored) {
        this(id, inventory, null, new ItemStackHandler(CORPSE_SLOTS));
    }

    public HammerheadCorpseMenu(int id, Inventory inventory, @Nullable HammerheadEntity corpse,
                               ItemStackHandler items) {
        super(ModMenus.HAMMERHEAD_CORPSE.get(), id);
        this.corpse = corpse;
        for (int i = 0; i < CORPSE_SLOTS; i++) {
            addSlot(new SlotItemHandler(items, i, 53 + i * 18, 26));
        }
        for (int i = 0; i < 27; i++) {
            addSlot(new Slot(inventory, i + 9, BAG_X + i % 9 * 18, BAG_Y + i / 9 * 18));
        }
        for (int i = 0; i < 9; i++) {
            addSlot(new Slot(inventory, i, BAG_X + i * 18, HOTBAR_Y));
        }
        BagSlots.installAt(this, inventory.player, CORPSE_SLOTS, BAG_X, BAG_Y, BAG_WIDTH, BAG_HEIGHT);
        addSlot(new HandsSlot(inventory, HandsSlot.CONTAINER_X, HandsSlot.containerY(BAG_Y)));
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().isClientSide || corpse != null && corpse.canAccessCorpse(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !stillValid(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        boolean moved = index < CORPSE_SLOTS
                ? moveItemStackTo(stack, CORPSE_SLOTS, HOTBAR_START, false)
                    || moveItemStackTo(stack, HOTBAR_START, HOTBAR_END, false)
                    || moveItemStackTo(stack, HOTBAR_END, slots.size(), false)
                : moveItemStackTo(stack, 0, CORPSE_SLOTS, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return original;
    }
}
