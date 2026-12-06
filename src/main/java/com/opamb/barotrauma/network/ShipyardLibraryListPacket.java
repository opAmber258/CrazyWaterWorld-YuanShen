package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.ShipyardClient;
import com.opamb.barotrauma.world.shipyard.ShipLibrary;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：船库条目列表。 */
public record ShipyardLibraryListPacket(List<Entry> entries, int totalCount) {

    public record Entry(String id, String name, int blocks, int sizeX, int sizeY, int sizeZ,
                        String ownerName, boolean verified,
                        String tag, boolean sample, int lastScore, String lastScenario) {
    }

    public static ShipyardLibraryListPacket of(List<ShipLibrary.Entry> entries) {
        int total = entries.size();
        int cap = Math.min(MAX_ENTRIES, total);
        return new ShipyardLibraryListPacket(entries.subList(0, cap).stream()
                .map(entry -> new Entry(entry.id(), entry.name(), entry.blocks(),
                        entry.sizeX(), entry.sizeY(), entry.sizeZ(),
                        entry.ownerName(), entry.verified(),
                        entry.tag(), entry.sample(), entry.lastScore(), entry.lastScenario()))
                .toList(), total);
    }

    private static final int MAX_ENTRIES = 512;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(totalCount);
        int count = Math.min(MAX_ENTRIES, entries.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            Entry entry = entries.get(i);
            buf.writeUtf(entry.id(), 64);
            buf.writeUtf(entry.name(), 64);
            buf.writeVarInt(entry.blocks());
            buf.writeVarInt(entry.sizeX());
            buf.writeVarInt(entry.sizeY());
            buf.writeVarInt(entry.sizeZ());
            buf.writeUtf(entry.ownerName(), 48);
            buf.writeBoolean(entry.verified());
            buf.writeUtf(entry.tag() == null ? "" : entry.tag(), 24);
            buf.writeBoolean(entry.sample());
            buf.writeVarInt(entry.lastScore());
            buf.writeUtf(entry.lastScenario() == null ? "" : entry.lastScenario(), 32);
        }
    }

    public static ShipyardLibraryListPacket decode(FriendlyByteBuf buf) {
        int totalCount = Math.max(0, buf.readVarInt());
        int count = Math.min(MAX_ENTRIES, Math.max(0, buf.readVarInt()));
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(buf.readUtf(64), buf.readUtf(64),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readUtf(48), buf.readBoolean(),
                    buf.readUtf(24), buf.readBoolean(), buf.readVarInt(), buf.readUtf(32)));
        }
        return new ShipyardLibraryListPacket(entries, Math.max(entries.size(), totalCount));
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ShipyardClient.acceptLibrary(this)));
        context.setPacketHandled(true);
    }
}
