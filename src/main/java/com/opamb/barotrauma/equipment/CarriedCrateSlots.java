package com.opamb.barotrauma.equipment;

import com.opamb.barotrauma.item.CrateItem;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Extra vanilla inventory slots backed by the currently open crate item. */
public final class CarriedCrateSlots extends SimpleContainer {
    public static final int START = HandsSlot.MENU_INDEX + 1;
    public static final int MAX_CAPACITY = 20;

    private final Player owner;
    private int selected = -1;
    private ItemStack bound = ItemStack.EMPTY;
    private Tag boundContents;
    private CrateContainer contents = new CrateContainer(ItemStack.EMPTY, 0);

    public CarriedCrateSlots(Player owner) {
        super(MAX_CAPACITY);
        this.owner = owner;
    }

    public static CarriedCrateSlots of(InventoryMenu menu) {
        return (CarriedCrateSlots) menu.getSlot(START).container;
    }

    public boolean select(int index) {
        if (hostAt(index).isEmpty()) return false;
        selected = index;
        return true;
    }

    public void resetSelection() {
        selected = -1;
    }

    public ItemStack host() {
        if (owner.isCreative() || owner.isSpectator()) return ItemStack.EMPTY;
        ItemStack choice = hostAt(selected);
        if (!choice.isEmpty()) return choice;
        ItemStack held = hostAt(HandsSlot.MENU_INDEX);
        return held.isEmpty() ? hostAt(36 + owner.getInventory().selected) : held;
    }

    private ItemStack hostAt(int index) {
        if (index != HandsSlot.MENU_INDEX && (index < 36 || index >= 45)) return ItemStack.EMPTY;
        ItemStack stack = owner.getInventory().getItem(index == HandsSlot.MENU_INDEX ? 40 : index - 36);
        return stack.getItem() instanceof CrateItem crate && crate.capacity() > 0 ? stack : ItemStack.EMPTY;
    }

    public int capacity() {
        return host().getItem() instanceof CrateItem crate ? crate.capacity() : 0;
    }

    private CrateContainer contents() {
        ItemStack host = host();
        Tag latest = storedItems(host);
        if (host != bound || latest != boundContents) {
            bound = host;
            boundContents = latest;
            contents = new CrateContainer(host, capacity());
        }
        return contents;
    }

    private static Tag storedItems(ItemStack host) {
        var tag = host.getTagElement(CrateContainer.TAG);
        return tag == null ? null : tag.get("Items");
    }

    @Override
    public ItemStack getItem(int slot) {
        return contents().getItem(slot);
    }

    @Override
    public boolean isEmpty() {
        return contents().isEmpty();
    }

    @Override
    public void clearContent() {
        contents().clearContent();
        boundContents = storedItems(bound);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack item = contents().removeItem(slot, amount);
        boundContents = storedItems(bound);
        return item;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        CrateContainer crate = contents();
        if (slot >= crate.getContainerSize()) return ItemStack.EMPTY;
        ItemStack item = crate.removeItemNoUpdate(slot);
        boundContents = storedItems(bound);
        return item;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        contents().setItem(slot, stack);
        boundContents = storedItems(bound);
    }

    @Override
    public void setChanged() {
        contents().setChanged();
        boundContents = storedItems(bound);
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return contents().canPlaceItem(slot, stack);
    }

    public static final class Cell extends Slot {
        private final CarriedCrateSlots crate;

        public Cell(CarriedCrateSlots crate, int slot) {
            super(crate, slot, -10000, -10000);
            this.crate = crate;
        }

        @Override
        public boolean isActive() {
            return getContainerSlot() < crate.capacity();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return crate.canPlaceItem(getContainerSlot(), stack);
        }

        @Override
        public boolean mayPickup(Player player) {
            return isActive();
        }
    }
}
