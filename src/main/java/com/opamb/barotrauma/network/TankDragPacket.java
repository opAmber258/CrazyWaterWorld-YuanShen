package com.opamb.barotrauma.network;

import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.item.ToolConsumable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** A held drag can fill a compatible tank or load an empty tool slot. */
public record TankDragPacket(int sourceIndex, boolean fromSubSlot, int targetIndex, boolean toSubSlot) {
    public static void encode(TankDragPacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.sourceIndex);
        buf.writeBoolean(message.fromSubSlot);
        buf.writeVarInt(message.targetIndex);
        buf.writeBoolean(message.toSubSlot);
    }

    public static TankDragPacket decode(FriendlyByteBuf buf) {
        return new TankDragPacket(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(TankDragPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            Player player = context.getSender();
            if (player != null) apply(player, message);
        });
        context.setPacketHandled(true);
    }

    public static boolean apply(Player player, TankDragPacket message) {
        var menu = player.inventoryMenu;
        if (!player.isAlive() || player.isSpectator() || player.isCreative() || player.containerMenu != menu
                || message.sourceIndex == message.targetIndex
                || message.sourceIndex < 0 || message.sourceIndex >= menu.slots.size()
                || message.targetIndex < 0 || message.targetIndex >= menu.slots.size()) return false;
        Slot source = menu.getSlot(message.sourceIndex);
        Slot target = menu.getSlot(message.targetIndex);
        if (!source.isActive() || !source.mayPickup(player) || !target.isActive() || !target.mayPickup(player)) {
            return false;
        }
        ItemStack sourceHost = source.getItem();
        ItemStack targetHost = target.getItem();
        ItemStack cursor = menu.getCarried();
        if (message.fromSubSlot ? !cursor.isEmpty() : !sourceHost.isEmpty()) return false;
        ItemStack donor = (message.fromSubSlot ? ItemSubSlot.get(sourceHost) : cursor).copy();
        if (!ToolConsumable.canCombine(donor)
                || (message.fromSubSlot ? !ItemSubSlot.accepts(sourceHost, donor) : !source.mayPlace(donor))) {
            return false;
        }

        ItemStack receiver = (message.toSubSlot ? ItemSubSlot.get(targetHost) : targetHost).copy();
        boolean canLoad = message.toSubSlot && ItemSubSlot.accepts(targetHost, donor);
        if (canLoad && receiver.isEmpty()) {
            ItemSubSlot.set(targetHost, donor);
            donor = ItemStack.EMPTY;
        } else if ((message.toSubSlot ? canLoad : target.mayPlace(receiver))
                && ToolConsumable.combine(donor, receiver)) {
            if (message.toSubSlot) ItemSubSlot.set(targetHost, receiver);
            else target.set(receiver);
        }

        // A refused combine returns the unchanged donor, even if the target is already full.
        if (message.fromSubSlot) {
            ItemSubSlot.set(sourceHost, donor);
            source.setChanged();
        } else {
            source.set(donor);
            menu.setCarried(ItemStack.EMPTY);
        }
        target.setChanged();
        BagManager.commit(player);
        menu.broadcastChanges();
        return true;
    }
}
