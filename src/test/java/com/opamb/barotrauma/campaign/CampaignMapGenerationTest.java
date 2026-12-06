package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.world.level.LevelType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.opamb.barotrauma.campaign.CampaignPassage.Hostility.LOW;
import static com.opamb.barotrauma.campaign.CampaignPassage.Hostility.MEDIUM;
import static com.opamb.barotrauma.campaign.CampaignPassage.Hostility.HIGH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CampaignMapGenerationTest {
    @Test
    void matchesInstalledGameVoronoiCandidateCountsAndSeed() {
        // 从 1.15.33.2 的 ToolBox、MTRandom 和 Voronoi.MakeVoronoiGraph 直接取得。
        assertEquals(-1111015368, CampaignRandom.seedHash("EUROPA"));
        assertEquals(0.15786185627803206, new CampaignRandom("EUROPA").nextDouble());
        var candidates = CampaignMapGeometry.candidates("EUROPA");
        assertEquals(180, CampaignMapGeometry.sites("EUROPA").size());
        assertEquals(384, candidates.size());
        assertEquals(candidates, CampaignMapGeometry.candidates("EUROPA"));
        assertNotEquals(candidates, CampaignMapGeometry.candidates("a"));
        assertTrue(close(candidates.get(0).first(), 6643.4844F, 92.60425F));
        assertTrue(close(candidates.get(0).second(), 6762.441F, 83.226685F));
        assertTrue(close(candidates.get(1).first(), 6810.496F, 30.090364F));
        assertTrue(close(candidates.get(1).second(), 6762.441F, 83.226685F));
    }

    @Test
    void difficultyUsesCampaignPositionAndGateRules() {
        assertEquals(10F, CampaignPassage.difficulty(edge(700, 900), MEDIUM, true, false, false), 0.00001F);
        assertEquals(6F, CampaignPassage.difficulty(edge(700, 900), LOW, true, false, false), 0.00001F);
        assertEquals(0F, CampaignPassage.difficulty(edge(100, 200), MEDIUM, true, true, false));
        assertEquals(1.875F, CampaignPassage.difficulty(edge(100, 200), MEDIUM, false, true, false), 0.00001F);
        assertEquals(3F, CampaignPassage.difficulty(edge(100, 200), HIGH, true, true, false), 0.00001F);
        assertEquals(14.9F, CampaignPassage.difficulty(edge(1170, 1310), MEDIUM, true, false, true));
        assertEquals(15F, CampaignPassage.difficulty(edge(1200, 1400), MEDIUM, true, false, true));
    }

    @Test
    void presetDrawUsesInclusiveThresholdsAndOriginalOrder() {
        assertEquals(LevelType.BASIC, CampaignPassage.coldCavernsPreset("EUROPA", 4.999F));
        assertEquals(LevelType.ADVANCED, CampaignPassage.coldCavernsPreset("EUROPA", 5F));
        assertEquals(LevelType.BASIC, CampaignPassage.coldCavernsPreset("a", 5F));
        assertEquals(LevelType.ADVANCED, CampaignPassage.coldCavernsPreset("a", 7.999F));
        assertEquals(LevelType.MAZE, CampaignPassage.coldCavernsPreset("a", 8F));
        assertEquals(LevelType.ADVANCED, CampaignPassage.coldCavernsPreset("EUROPA", 14.9F));
        assertEquals("outpost3mine42", CampaignPassage.connectionSeed(
                CampaignPassage.outpostSeed("outpost", 3), CampaignPassage.outpostSeed("mine", 42)));
    }

    @Test
    void surveyRespectsColdCavernsHuntingThresholdAndSurvivesSave() {
        var chart = GeneratedCampaignMap.generate("20261130");
        assertTrue(chart.edges().stream().filter(edge -> edge.difficulty() < 25)
                .noneMatch(edge -> edge.survey().hunting()));
        assertTrue(chart.edges().stream().anyMatch(edge -> edge.survey().hunting()));
        assertTrue(chart.edges().stream().anyMatch(edge -> edge.survey().beacon()
                && chart.node(edge.first()).zone() == 1 && chart.node(edge.second()).zone() == 1));
        assertTrue(chart.edges().stream().noneMatch(edge -> edge.survey().beacon() && edge.survey().hunting()));
        assertEquals(chart.save(), GeneratedCampaignMap.load(chart.save()).save());
        assertEquals("coalition", chart.node(0).faction());
        assertTrue(chart.node(0).nameFormat() >= 0);
        var route = new CampaignRouteSurvey(3501, 4500, false, false);
        assertEquals(2, route.pressureWarning(3500));
        assertEquals(1, route.pressureWarning(4025));
        assertEquals(0, route.pressureWarning(4550));
    }

    @Test
    void completeChartMatchesInstalledCampaignBoundaries() {
        // Created in the installed 1.15.33.2 client with low hostility.
        var chart = GeneratedCampaignMap.generate("vOpqNbWj", LOW);
        assertEquals(chart.save(), GeneratedCampaignMap.generate("vOpqNbWj", LOW).save());
        assertNotEquals(chart.save().get("connections"), GeneratedCampaignMap.generate("a", LOW).save().get("connections"));
        assertEquals(126, chart.nodes().size());
        assertEquals(196, chart.edges().size());
        assertEquals(94, chart.node(0).mapX());
        assertEquals(489, chart.node(0).mapY());
        assertEquals(List.of(22L, 22L, 29L, 22L, 29L, 2L), java.util.stream.IntStream.rangeClosed(1, 6)
                .mapToObj(zone -> chart.nodes().stream().filter(node -> node.zone() == zone).count()).toList());
        assertEquals(8, chart.edges().stream().filter(GeneratedCampaignMap.Edge::locked).count());
        for (int zone = 1; zone <= 4; zone++) {
            int previous = zone;
            assertEquals(2, chart.edges().stream().filter(GeneratedCampaignMap.Edge::locked).filter(edge ->
                    Math.min(chart.node(edge.first()).zone(), chart.node(edge.second()).zone()) == previous).count());
        }
        var gate = chart.edges().stream().filter(edge -> edge.type() == LevelType.COLD_CAVERNS_TRANSITION
                && chart.node(edge.second()).mapX() == 1266).findFirst().orElseThrow();
        assertEquals(15F, gate.difficulty());
        assertEquals(140000, gate.width());
        assertEquals("LocationName.generic.8220LocationName.generic.7744", gate.seed());
    }

    @Test
    void newCampaignSeedHasReachableMazeAndKeepsTheSamePassageOnLoad() {
        var state = new CampaignState();
        state.initializeMap(20261130L, false);
        var map = state.map();
        assertEquals(map.save(), GeneratedCampaignMap.generate("20261130").save());
        var reached = new java.util.LinkedHashSet<Integer>();
        var queue = new java.util.ArrayDeque<Integer>();
        var previous = new java.util.HashMap<Integer, Integer>();
        reached.add(0);
        queue.add(0);
        while (!queue.isEmpty()) {
            int from = queue.removeFirst();
            for (int to : map.node(from).neighbors()) {
                if (state.connects(from, to) && reached.add(to)) {
                    queue.add(to);
                    previous.put(to, from);
                }
            }
        }
        assertTrue(map.edges().stream().filter(edge -> edge.first() == 0 || edge.second() == 0)
                .allMatch(edge -> edge.difficulty() == 0 && edge.type() == LevelType.BASIC));
        assertTrue(map.edges().stream().filter(edge -> edge.difficulty() < 8)
                .noneMatch(edge -> edge.type() == LevelType.MAZE));
        assertTrue(map.edges().stream().anyMatch(GeneratedCampaignMap.Edge::locked));
        int from = 37;
        int to = 38;
        var maze = map.edge(from, to);
        assertTrue(reached.contains(from) && reached.contains(to));
        assertEquals(LevelType.MAZE, maze.type());
        assertEquals(124000, maze.width());
        assertEquals(7.3032126F, map.edge(49, from).difficulty());
        assertEquals(LevelType.ADVANCED, map.edge(49, from).type());
        for (int destination : List.of(49, from)) {
            assertTrue(state.connects(state.currentNode(), destination));
            state.beginTravel(destination, 60L);
            state.arrive();
        }
        state.beginTravel(to, 120L);
        state.setInstance(-131072, -152, 0);
        state.round().updateConnection(true);
        state.round().setLevel(maze.type().id(), CampaignRandom.seedHash(maze.seed()), maze.difficulty());
        var restored = CampaignState.load(state.save(new net.minecraft.nbt.CompoundTag()));
        assertEquals(map.save(), restored.map().save());
        assertEquals(maze, restored.map().edge(to, from));
        assertEquals(from, restored.currentNode());
        assertEquals(to, restored.round().destination());
        assertEquals(maze.difficulty(), restored.round().levelDifficulty());
        assertEquals(java.util.Set.of(CampaignMap.edgeKey(0, 49), CampaignMap.edgeKey(49, from)),
                restored.passed());

        var packet = com.opamb.barotrauma.network.CampaignStatePacket.build(restored, 4025);
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            packet.encode(buffer);
            var decoded = com.opamb.barotrauma.network.CampaignStatePacket.decode(buffer);
            assertEquals(packet.map().save(), decoded.map().save());
            assertEquals(packet.passed(), decoded.passed());
            assertEquals(packet.visited(), decoded.visited());
            assertEquals(4025, decoded.crushDepth());
            assertTrue(decoded.open(from, to));
            assertTrue(decoded.map().edges().stream().filter(GeneratedCampaignMap.Edge::locked)
                    .noneMatch(edge -> decoded.open(edge.first(), edge.second())));
        } finally {
            buffer.release();
        }
        var route = new java.util.ArrayList<Integer>();
        for (int node = from; ; node = previous.get(node)) {
            route.add(node);
            if (node == 0) break;
        }
        java.util.Collections.reverse(route);
        route.add(to);
        assertEquals(List.of(0, 49, 37, 38), route);
        assertEquals(LevelType.MAZE, restored.map().edge(to, from).type());
    }

    @Test
    void oldConnectionsRetainExplicitRegionAndDirection() {
        var oldEdges = List.of("0:1", "1:2", "1:3", "1:5", "1:6", "2:4", "2:7", "2:9",
                "3:4", "3:8", "3:10", "4:11", "4:12", "5:7", "6:8", "9:11", "10:12");
        assertEquals(oldEdges.size(), CampaignMap.edgeCount());
        for (int index = 0; index < oldEdges.size(); index++) {
            var connection = CampaignLevels.regionConnection(-32768 - 4096 * index, 0);
            assertEquals(oldEdges.get(index), connection.first() + ":" + connection.second());
            assertEquals(4 * index, connection.slot());
            assertEquals(connection, CampaignLevels.connection(connection.second(), connection.first()));
        }
    }

    private static boolean close(CampaignMapGeometry.Point point, float x, float y) {
        return Math.abs(point.x() - x) < 0.001F && Math.abs(point.y() - y) < 0.001F;
    }

    private static CampaignMapGeometry.Segment edge(float firstX, float secondX) {
        return new CampaignMapGeometry.Segment(new CampaignMapGeometry.Point(firstX, 400),
                new CampaignMapGeometry.Point(secondX, 400));
    }
}
