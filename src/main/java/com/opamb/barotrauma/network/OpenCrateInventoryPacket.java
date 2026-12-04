package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.equipment.CarriedCratePanel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Selects the same crate on the client before its inventory slot updates arrive. */
public record OpenCrateInventoryPacket(int menuIndex) {
    public static void encode(OpenCrateInventoryPacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.menuIndex);
    }

    public static OpenCrateInventoryPacket decode(FriendlyByteBuf buf) {
        return new OpenCrateInventoryPacket(buf.readVarInt());
    }

    public static void handle(OpenCrateInventoryPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> CarriedCratePanel.openInventory(message.menuIndex)));
        context.setPacketHandled(true);
    }
}
