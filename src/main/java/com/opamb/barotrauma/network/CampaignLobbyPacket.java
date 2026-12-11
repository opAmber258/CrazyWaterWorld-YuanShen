package com.opamb.barotrauma.network;

import com.opamb.barotrauma.campaign.RoundPhase;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

public record CampaignLobbyPacket(boolean open, RoundPhase phase, Component origin, Component destination,
                                  List<CrewMember> crew, boolean canRestore, boolean ironmanObserver,
                                  RestoreStatus restoreStatus, boolean restored) {
    public enum RestoreStatus { NONE, AVAILABLE, MISSING, HARDCORE, PREPARING, RESTARTING, ERROR }
    public enum CrewStatus { IN_CAMPAIGN, IN_LOBBY, OBSERVING, DEAD, INCAPACITATED }
    public record CrewMember(Component name, CrewStatus status) {}

    public static CampaignLobbyPacket close() {
        return new CampaignLobbyPacket(false, RoundPhase.AT_NODE, Component.empty(), Component.empty(),
                List.of(), false, false, RestoreStatus.NONE, false);
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(open);
        if (!open) return;
        buffer.writeEnum(phase);
        buffer.writeComponent(origin);
        buffer.writeComponent(destination);
        buffer.writeCollection(crew, (buf, member) -> {
            buf.writeComponent(member.name());
            buf.writeEnum(member.status());
        });
        buffer.writeBoolean(canRestore);
        buffer.writeBoolean(ironmanObserver);
        buffer.writeEnum(restoreStatus);
        buffer.writeBoolean(restored);
    }

    public static CampaignLobbyPacket decode(FriendlyByteBuf buffer) {
        if (!buffer.readBoolean()) return close();
        return new CampaignLobbyPacket(true, buffer.readEnum(RoundPhase.class), buffer.readComponent(),
                buffer.readComponent(), buffer.readList(buf -> new CrewMember(buf.readComponent(),
                buf.readEnum(CrewStatus.class))), buffer.readBoolean(), buffer.readBoolean(),
                buffer.readEnum(RestoreStatus.class), buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                com.opamb.barotrauma.client.CampaignLobbyClient.accept(this)));
        context.setPacketHandled(true);
    }
}
