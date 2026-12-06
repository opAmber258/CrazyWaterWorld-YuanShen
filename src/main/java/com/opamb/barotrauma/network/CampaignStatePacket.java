package com.opamb.barotrauma.network;

import com.opamb.barotrauma.campaign.CampaignFaction;
import com.opamb.barotrauma.campaign.CampaignMap;
import com.opamb.barotrauma.campaign.CampaignMission;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public record CampaignStatePacket(int current, RoundPhase phase, int destination, int credits, List<String> missions,
                                  Set<Long> passed, Set<Integer> visited, GeneratedCampaignMap map, int crushDepth,
                                  Map<CampaignFaction, Integer> factionReputations,
                                  net.minecraft.core.BlockPos beaconObjective, boolean beaconObjectiveShown) {
    public CampaignStatePacket(int current, RoundPhase phase, int destination, int credits, List<String> missions,
                               Set<Long> passed, Set<Integer> visited, GeneratedCampaignMap map) {
        this(current, phase, destination, credits, missions, passed, visited, map, 0, Map.of(), null, false);
    }
    public CampaignStatePacket {
        missions = List.copyOf(missions);
        passed = Set.copyOf(passed);
        visited = Set.copyOf(visited);
        var values = new EnumMap<CampaignFaction, Integer>(CampaignFaction.class);
        for (CampaignFaction faction : CampaignFaction.values()) {
            values.put(faction, CampaignFaction.clampReputation(
                    factionReputations.getOrDefault(faction, faction.initialReputation())));
        }
        factionReputations = Map.copyOf(values);
    }

    public int reputation(CampaignFaction faction) {
        return factionReputations.getOrDefault(faction, faction.initialReputation());
    }

    public List<com.opamb.barotrauma.campaign.MapNode> nodes() {
        return map == null ? CampaignMap.nodes() : map.nodes();
    }

    public com.opamb.barotrauma.campaign.MapNode node(int id) {
        return map == null ? CampaignMap.node(id) : map.node(id);
    }

    public boolean connects(int from, int to) {
        return map == null ? CampaignMap.connects(from, to) : map.edge(from, to) != null;
    }

    public boolean open(int from, int to) {
        if (map == null) return CampaignMap.connects(from, to);
        var edge = map.edge(from, to);
        return edge != null && edge.navigable();
    }

    public boolean hasPassed(int from, int to) {
        return passed.contains(CampaignMap.edgeKey(from, to));
    }
    public static CampaignStatePacket build(CampaignState state, int crushDepth) {
        boolean objective = com.opamb.barotrauma.campaign.CampaignManager.hasBeaconObjective(state);
        return new CampaignStatePacket(state.currentNode(), state.round().phase(), state.round().destination(),
                state.credits(), state.selectedMissions(), state.passed(), state.visited(), state.map(), crushDepth,
                state.factionReputations(), objective ? state.round().beacon() : null,
                objective && state.round().beaconObjectiveShown());
    }
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(current); buf.writeEnum(phase); buf.writeVarInt(destination); buf.writeVarInt(credits);
        buf.writeVarInt(missions.size());
        for (String id : missions) buf.writeUtf(id, 64);
        buf.writeNbt(map == null ? null : map.save());
        buf.writeVarInt(passed.size());
        for (long edge : passed) buf.writeLong(edge);
        buf.writeVarIntArray(visited.stream().mapToInt(Integer::intValue).toArray());
        buf.writeVarInt(crushDepth);
        for (CampaignFaction faction : CampaignFaction.values()) buf.writeByte(reputation(faction));
        buf.writeBoolean(beaconObjective != null);
        if (beaconObjective != null) {
            buf.writeBlockPos(beaconObjective);
            buf.writeBoolean(beaconObjectiveShown);
        }
    }
    public static CampaignStatePacket decode(FriendlyByteBuf buf) {
        int current = buf.readVarInt(); RoundPhase phase = buf.readEnum(RoundPhase.class);
        int destination = buf.readVarInt(), credits = buf.readVarInt(), count = buf.readVarInt();
        if (count < 0 || count > CampaignMission.LIMIT) throw new IllegalArgumentException("campaign mission count");
        var ids = new java.util.ArrayList<String>();
        for (int i = 0; i < count; i++) ids.add(buf.readUtf(64));
        var mapTag = buf.readNbt();
        var map = mapTag == null ? null : GeneratedCampaignMap.load(mapTag);
        int passedCount = buf.readVarInt();
        int edgeCount = map == null ? CampaignMap.edgeCount() : map.edges().size();
        if (passedCount < 0 || passedCount > edgeCount) throw new IllegalArgumentException("campaign connection count");
        Set<Long> passed = new HashSet<>();
        for (int i = 0; i < passedCount; i++) {
            long key = buf.readLong();
            boolean valid = map == null ? CampaignMap.isEdge(key) : map.edge((int) (key >>> 32), (int) key) != null;
            if (!valid || !passed.add(key)) {
                throw new IllegalArgumentException("campaign connection key");
            }
        }
        Set<Integer> visited = new HashSet<>();
        for (int node : buf.readVarIntArray(map == null ? CampaignMap.nodes().size() : map.nodes().size())) {
            if ((map == null ? CampaignMap.node(node) : map.node(node)) == null || !visited.add(node)) {
                throw new IllegalArgumentException("campaign visited node");
            }
        }
        int crushDepth = buf.readVarInt();
        var reputations = new EnumMap<CampaignFaction, Integer>(CampaignFaction.class);
        for (CampaignFaction faction : CampaignFaction.values()) {
            reputations.put(faction, CampaignFaction.clampReputation(buf.readByte()));
        }
        var beacon = buf.readBoolean() ? buf.readBlockPos() : null;
        return new CampaignStatePacket(current, phase, destination, credits, ids, passed, visited, map, crushDepth,
                reputations, beacon, beacon != null && buf.readBoolean());
    }
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        if (ctx.getDirection().getReceptionSide().isClient()) ctx.enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        com.opamb.barotrauma.client.CampaignClient.accept(this)));
        ctx.setPacketHandled(true);
    }
}
