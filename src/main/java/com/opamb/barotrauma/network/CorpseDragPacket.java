package com.opamb.barotrauma.network;

import com.opamb.barotrauma.entity.HammerheadEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record CorpseDragPacket(int entityId) {
    public static final int NO_TARGET = -1;

    public static void encode(CorpseDragPacket packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.entityId);
    }

    public static CorpseDragPacket decode(FriendlyByteBuf buffer) {
        return new CorpseDragPacket(buffer.readVarInt());
    }

    public static void handle(CorpseDragPacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) HammerheadEntity.toggleCorpseDrag(player.serverLevel(), player, packet.entityId);
        });
        context.setPacketHandled(true);
    }
}
