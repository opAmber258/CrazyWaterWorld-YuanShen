package com.opamb.barotrauma.network;

import com.opamb.barotrauma.equipment.ItemSubSlot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Changes one wearable or tool sub-slot in the player's inventory. */
public record ItemSubSlotPacket(int menuIndex, @Nullable ItemStack creativeCursor) {

    public static void encode(ItemSubSlotPacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.menuIndex);
        buf.writeBoolean(message.creativeCursor != null);
        if (message.creativeCursor != null) buf.writeItem(message.creativeCursor);
    }

    public static ItemSubSlotPacket decode(FriendlyByteBuf buf) {
        int index = buf.readVarInt();
        return new ItemSubSlotPacket(index, buf.readBoolean() ? buf.readItem() : null);
    }

    public static void handle(ItemSubSlotPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) apply(player, message);
        });
        context.setPacketHandled(true);
    }

    public static boolean apply(Player player, ItemSubSlotPacket message) {
        AbstractContainerMenu menu = player.containerMenu;
        boolean creative = message.creativeCursor != null;
        if (!player.isAlive() || player.isSpectator() || menu != player.inventoryMenu
                || message.menuIndex < 0 || message.menuIndex >= menu.slots.size()
                || creative && !player.isCreative()) return false;

        Slot slot = menu.slots.get(message.menuIndex);
        if (!slot.isActive() || !slot.mayPickup(player)) return false;
        ItemStack cursor = creative ? message.creativeCursor : menu.getCarried();
        if (creative && !cursor.isEmpty()
                && (cursor.getCount() > cursor.getMaxStackSize()
                || !cursor.isItemEnabled(player.level().enabledFeatures()))) return false;

        ItemStack result = ItemSubSlot.transfer(slot.getItem(), cursor);
        if (result == null) return false;
        // Creative inventory owns its cursor locally, as in the vanilla item picker.
        if (!creative) menu.setCarried(result);
        slot.setChanged();
        com.opamb.barotrauma.equipment.BagManager.commit(player);
        menu.broadcastChanges();
        if (slot.getItem().getItem() instanceof com.opamb.barotrauma.item.DivingSuitItem) {
            ItemStack tank = ItemSubSlot.get(slot.getItem());
            com.opamb.barotrauma.BarotraumaMod.LOGGER.debug(
                    "[diving-suit] tank transfer player={} suit={} slot={} installed={} remaining={} returned={} remaining={} availableOxygen={}",
                    player.getScoreboardName(), slot.getItem().getHoverName().getString(), message.menuIndex,
                    tank.getHoverName().getString(), com.opamb.barotrauma.equipment.EquipmentEffects.suitOxygenRemaining(tank),
                    result.getHoverName().getString(), com.opamb.barotrauma.equipment.EquipmentEffects.suitOxygenRemaining(result),
                    com.opamb.barotrauma.ship.ShipBreathing.availableOxygen(player));
        }
        return true;
    }
}
