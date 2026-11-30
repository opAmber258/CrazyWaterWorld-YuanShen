package com.opamb.barotrauma.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public record CrewSpectatorStatePacket(State state, @Nullable Component cause, Decision decision,
                                       boolean canRespawn, boolean canLoad, boolean permanent, boolean ironman,
                                       int queued, int seconds, double shipX, double shipY, double shipZ,
                                       List<CrewMember> crew, boolean dugong) {
    public record CrewMember(int entityId, Component name, boolean dead) {}
    public enum State { NONE, DEAD, SOLO, MULTIPLAYER, SOLO_SUMMARY, MULTIPLAYER_SUMMARY }
    public enum Decision { UNDECIDED, WAIT, RESPAWN }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeEnum(state);
        buffer.writeNullable(cause, FriendlyByteBuf::writeComponent);
        buffer.writeEnum(decision);
        buffer.writeBoolean(canRespawn);
        buffer.writeBoolean(canLoad);
        buffer.writeBoolean(permanent);
        buffer.writeBoolean(ironman);
        buffer.writeVarInt(queued);
        buffer.writeVarInt(seconds);
        buffer.writeDouble(shipX);
        buffer.writeDouble(shipY);
        buffer.writeDouble(shipZ);
        buffer.writeCollection(crew, (buf, member) -> {
            buf.writeVarInt(member.entityId());
            buf.writeComponent(member.name());
            buf.writeBoolean(member.dead());
        });
        buffer.writeBoolean(dugong);
    }

    public static CrewSpectatorStatePacket decode(FriendlyByteBuf buffer) {
        return new CrewSpectatorStatePacket(buffer.readEnum(State.class),
                buffer.readNullable(FriendlyByteBuf::readComponent), buffer.readEnum(Decision.class),
                buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readDouble(), buffer.readDouble(), buffer.readDouble(),
                buffer.readList(buf -> new CrewMember(buf.readVarInt(), buf.readComponent(), buf.readBoolean())),
                buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                com.opamb.barotrauma.client.CrewSpectatorClient.accept(this)));
        context.setPacketHandled(true);
    }
}
