package com.opamb.barotrauma.network;

import com.opamb.barotrauma.menu.CrateMenu;
import com.opamb.barotrauma.equipment.CarriedCrateSlots;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Selects the crate whose slots are shown in the player's inventory.
 */
public record OpenCratePacket(int menuIndex) {

    public static void encode(OpenCratePacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.menuIndex);
    }

    public static OpenCratePacket decode(FriendlyByteBuf buf) {
        return new OpenCratePacket(buf.readVarInt());
    }

    public static void handle(OpenCratePacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            AbstractContainerMenu menu = player.containerMenu;
            // 只在玩家自己背包界面里生效；别的容器菜单下标含义不同。
            if (menu == null || menu != player.inventoryMenu) {
                return;
            }
            if (menu.getCarried().isEmpty()) openInventory(player, message.menuIndex);
        });
        context.setPacketHandled(true);
    }

    public static void openInventory(ServerPlayer player, int index) {
        if (player.containerMenu != player.inventoryMenu || !player.isAlive() || player.isSpectator()) return;
        if (player.isCreative()) {
            CrateMenu.open(player, index);
        } else if (CarriedCrateSlots.of(player.inventoryMenu).select(index)) {
            ModNetwork.sendToPlayer(player, new OpenCrateInventoryPacket(index));
            player.inventoryMenu.broadcastChanges();
        }
    }
}
