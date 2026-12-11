package com.opamb.barotrauma.network;

import com.opamb.barotrauma.campaign.CampaignSpectating;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record CrewSpectatorActionPacket(Action action, int targetId) {
    public enum Action { WAIT, RESPAWN, LOOK_AT_CREW, JOIN_CAMPAIGN, RESTORE_CHECKPOINT }

    public CrewSpectatorActionPacket(Action action) {
        this(action, -1);
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeEnum(action);
        buffer.writeVarInt(targetId);
    }

    public static CrewSpectatorActionPacket decode(FriendlyByteBuf buffer) {
        return new CrewSpectatorActionPacket(buffer.readEnum(Action.class), buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null) CampaignSpectating.handle(player, action, targetId);
        });
        context.setPacketHandled(true);
    }
}
