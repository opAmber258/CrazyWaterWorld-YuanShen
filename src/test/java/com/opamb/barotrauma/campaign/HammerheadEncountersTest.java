package com.opamb.barotrauma.campaign;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HammerheadEncountersTest {
    @Test void onlyAdvancedColdCavernsCanRoll() {
        assertFalse(HammerheadEncounters.eligible("coldcavernstutorial", 1));
        assertFalse(HammerheadEncounters.eligible("coldcavernsbasic", 3));
        assertTrue(HammerheadEncounters.eligible("coldcavernsadvanced", 15));
        assertTrue(HammerheadEncounters.eligible("coldcavernsmaze", 12));
        assertFalse(HammerheadEncounters.eligible("coldcavernsmaze", 16));
    }

    @Test void distanceOrTimeCanUnlockAnEvent() {
        assertFalse(HammerheadEncounters.ready(0, 0.24, 3599));
        assertTrue(HammerheadEncounters.ready(0, 0.25, 0));
        assertTrue(HammerheadEncounters.ready(0, 0, 3600));
        assertTrue(HammerheadEncounters.ready(1, 0.50, 0));
        assertTrue(HammerheadEncounters.ready(2, 0, 36000));
    }

    @Test void seededRollKeepsTheOtherSpeciesWeights() {
        int hits = 0;
        for (int seed = 0; seed < 10000; seed++) {
            if (HammerheadEncounters.selectsHammerhead(seed, 0)) hits++;
        }
        assertTrue(hits > 900 && hits < 1100, "Expected roughly 10% but got " + hits);
    }

    @Test void encounterResolutionSurvivesReloadAndResetsOnNextDeparture() {
        RoundState original = new RoundState();
        original.beginTravel(0, 1, 100);
        original.resolveHammerheadEvent(0, 1320);
        var pending = new net.minecraft.world.phys.Vec3(100, -400, 10);
        original.setHammerheadSpawn(pending);
        original.delayEncountersForAwayCrew(1400);
        RoundState loaded = new RoundState();
        loaded.load(original.save());
        assertTrue(loaded.hammerheadEventResolved(0));
        assertFalse(loaded.hammerheadEventResolved(1));
        assertEquals(1320, loaded.nextHammerheadEvent());
        assertEquals(1400, loaded.encountersResumeAt());
        assertEquals(pending, loaded.hammerheadSpawn());
        loaded.beginTravel(1, 0, 1500);
        assertFalse(loaded.hammerheadEventResolved(0));
        assertEquals(0, loaded.nextHammerheadEvent());
        assertNull(loaded.hammerheadSpawn());
        assertEquals(0, loaded.encountersResumeAt());
    }

    @Test void rootsDistinguishTutorialBasicAdvancedAndTransition() {
        assertEquals(HammerheadEncounters.Group.TUTORIAL,
                HammerheadEncounters.selectGroup("coldcavernstutorial", 0, "test"));
        assertEquals(HammerheadEncounters.Group.BASIC,
                HammerheadEncounters.selectGroup("coldcavernsbasic", 3, "test"));
        assertEquals(HammerheadEncounters.Group.ADVANCED,
                HammerheadEncounters.selectGroup("coldcavernsmaze", 8, "test"));
        assertEquals(HammerheadEncounters.Group.NONE,
                HammerheadEncounters.selectGroup("coldcavernstransition", 15, "test"));
    }

    @Test void findsAnAdvancedCandidateOnAReachableColdCavernsRoute() {
        var map = GeneratedCampaignMap.generate("20261130");
        var queue = new java.util.ArrayDeque<Integer>();
        var previous = new java.util.HashMap<Integer, Integer>();
        queue.add(CampaignMap.START_NODE);
        previous.put(CampaignMap.START_NODE, -1);
        while (!queue.isEmpty()) {
            int from = queue.removeFirst();
            for (int to : map.node(from).neighbors()) {
                var edge = map.edge(from, to);
                if (edge == null || !edge.navigable() || map.node(to).zone() != 1) continue;
                if (previous.putIfAbsent(to, from) == null) queue.add(to);
                long seed = com.opamb.barotrauma.world.level.CampaignRandom.seedHash(edge.seed());
                if (HammerheadEncounters.selectGroup(edge.type().id(), edge.difficulty(), edge.seed())
                        == HammerheadEncounters.Group.ADVANCED && HammerheadEncounters.selectsHammerhead(seed, 0)) {
                    System.out.printf("round5-natural-fixture %d -> %d %s %.3f %s %d%n",
                            from, to, edge.type().id(), edge.difficulty(), edge.seed(), seed);
                    var approach = new java.util.ArrayList<Integer>();
                    for (int node = from; node >= 0; node = previous.get(node)) approach.add(node);
                    java.util.Collections.reverse(approach);
                    System.out.printf("round5-natural-approach %s %s -> %s%n", approach,
                            map.node(from).locationType(), map.node(to).locationType());
                    return;
                }
            }
        }
        fail("Seed 20261130 needs at least one accessible first-slot Hammerhead candidate");
    }
}
