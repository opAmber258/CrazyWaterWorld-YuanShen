package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.network.CampaignStatePacket;
import com.opamb.barotrauma.world.BeaconStation;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CampaignBeaconTest {
    @Test
    void edgeActivationPersistsAndIsSharedByBothDirections() {
        var state = new CampaignState();
        state.initializeMap(20261130, false);
        var edge = state.map().edges().stream().filter(e -> e.survey().beacon()).findFirst().orElseThrow();
        assertFalse(state.map().edge(edge.second(), edge.first()).beaconActive());
        int before = state.credits();
        var reputation = state.factionReputations();
        assertFalse(state.settleBeacon(edge.first(), edge.second(), false));
        assertFalse(state.map().edge(edge.first(), edge.second()).beaconActive());
        assertEquals(before, state.credits());
        state.round().showBeaconObjectiveComplete();
        assertFalse(state.settleBeacon(edge.first(), edge.second(), false));
        assertFalse(state.map().edge(edge.first(), edge.second()).beaconActive());
        assertEquals(before, state.credits());
        assertTrue(state.settleBeacon(edge.first(), edge.second(), true));
        assertFalse(state.settleBeacon(edge.second(), edge.first(), true));
        assertEquals(before + 1500, state.credits());
        assertEquals(reputation, state.factionReputations());
        var loaded = CampaignState.load(state.save(new net.minecraft.nbt.CompoundTag()));
        assertEquals(edge.seed(), loaded.map().edge(edge.second(), edge.first()).seed());
        assertTrue(loaded.map().edge(edge.second(), edge.first()).beaconActive());
        assertEquals(before + 1500, loaded.credits());
        assertFalse(loaded.settleBeacon(edge.second(), edge.first(), true));

        var dry = state.map().edges().stream().filter(e -> !e.survey().beacon()).findFirst().orElseThrow();
        assertFalse(loaded.settleBeacon(dry.first(), dry.second(), true));
    }

    @Test
    void displayLatchSurvivesReloadAndTravelsOutsideContractSelection() {
        var state = new CampaignState();
        state.initializeMap(20261130, false);
        var edge = state.map().edges().stream().filter(e -> e.navigable() && e.survey().beacon()).findFirst().orElseThrow();
        state.round().beginTravel(edge.first(), edge.second(), 100);
        state.round().placeBeacon(new BlockPos(-234560, -180, 30));
        state.round().showBeaconObjectiveComplete();
        var loaded = CampaignState.load(state.save(new net.minecraft.nbt.CompoundTag()));
        var source = CampaignStatePacket.build(loaded, 0);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            source.encode(wire);
            var synced = CampaignStatePacket.decode(wire);
            assertEquals(source.beaconObjective(), synced.beaconObjective());
            assertNotNull(synced.beaconObjective());
            assertTrue(synced.beaconObjectiveShown());
            assertTrue(synced.missions().isEmpty());
        } finally {
            wire.release();
        }
    }

    @Test
    void activeBeaconInfluenceCanScheduleAndPersistAnOutpost() {
        var fixture = GeneratedCampaignMap.generate("20261130").save();
        var nodes = fixture.getList("locations", net.minecraft.nbt.Tag.TAG_COMPOUND);
        nodes.removeIf(tag -> !Set.of(63, 76).contains(((net.minecraft.nbt.CompoundTag) tag).getInt("id")));
        for (int i = 0; i < nodes.size(); i++) {
            var node = nodes.getCompound(i);
            node.putIntArray("neighbors", new int[]{node.getInt("id") == 63 ? 76 : 63});
        }
        var connections = fixture.getList("connections", net.minecraft.nbt.Tag.TAG_COMPOUND);
        connections.removeIf(tag -> {
            var value = (net.minecraft.nbt.CompoundTag) tag;
            return CampaignMap.edgeKey(value.getInt("first"), value.getInt("second")) != CampaignMap.edgeKey(63, 76);
        });

        var inactive = GeneratedCampaignMap.load(fixture);
        var active = inactive.activateBeacon(inactive.edge(63, 76));
        var discovered = Set.of(63, 76);
        var steps = new CampaignSettlement();
        assertSame(inactive, steps.progress(inactive, discovered, 76, -1, () -> 0.05));
        assertTrue(steps.save().isEmpty());

        assertSame(active, steps.progress(active, discovered, 76, 63, () -> 0.05));
        assertTrue(steps.save().isEmpty(), "选中的节点在本步不得排队建站");
        assertSame(active, steps.progress(active, discovered, 76, -1, () -> 0.05));
        assertEquals(NodeType.WAYPOINT, active.node(63).type());
        assertEquals(1, steps.save().getCompound(0).getInt("remaining"));

        var reloaded = new CampaignSettlement();
        reloaded.load(steps.save());
        var founded = reloaded.progress(active, discovered, 76, -1, () -> 0.99);
        assertEquals(NodeType.OUTPOST, founded.node(63).type());
        assertTrue(founded.edge(63, 76).beaconActive());

        assertEquals(0.2F, CampaignSettlement.probability(3, 99, false, 0, 0), 0.00001F);
        assertEquals(0.3F, CampaignSettlement.probability(3, 2, false, 0, 0), 0.00001F);
        assertEquals(0.2F, CampaignSettlement.probability(99, 3, false, 0, 2), 0.00001F);
        assertEquals(0F, CampaignSettlement.probability(0, 0, true, 5, 5), 0.00001F);
    }

    @Test
    void fixedSeedCanIdentifyBothBeaconAndControlRoutes() {
        var map = GeneratedCampaignMap.generate("20261130");
        assertFalse(map.edge(0, 49).survey().beacon());
        var example = map.edge(63, 76);
        assertTrue(example.survey().beacon());
        assertEquals(BeaconStation.Template.MORKO, BeaconStation.selectTemplate(example.seed(), example.difficulty()));
        var queue = new java.util.ArrayDeque<java.util.List<Integer>>();
        var seen = new java.util.HashSet<Integer>();
        queue.add(java.util.List.of(0));
        while (!queue.isEmpty()) {
            var path = queue.remove();
            int end = path.get(path.size() - 1);
            if (!seen.add(end)) continue;
            if (end == 76) {
                System.out.println("Fixture path " + path + ", types: "
                        + path.stream().map(map::node).map(MapNode::locationType).toList()
                        + "; #63=" + map.node(63).locationType());
                break;
            }
            for (int to : map.node(end).neighbors()) {
                if (!seen.contains(to) && map.edge(end, to).navigable()) {
                    var next = new ArrayList<>(path);
                    next.add(to);
                    queue.add(next);
                }
            }
        }
        assertTrue(map.edges().stream().anyMatch(e -> e.difficulty() < 15 && e.navigable() && e.survey().beacon()
                && BeaconStation.selectTemplate(e.seed(), e.difficulty()).supported()));
        assertTrue(map.edges().stream().anyMatch(e -> e.first() == 0 && e.navigable() && !e.survey().beacon()));
    }
}
