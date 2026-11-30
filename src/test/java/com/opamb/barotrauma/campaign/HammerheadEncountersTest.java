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
        RoundState loaded = new RoundState();
        loaded.load(original.save());
        assertTrue(loaded.hammerheadEventResolved(0));
        assertFalse(loaded.hammerheadEventResolved(1));
        assertEquals(1320, loaded.nextHammerheadEvent());
        loaded.beginTravel(1, 0, 1500);
        assertFalse(loaded.hammerheadEventResolved(0));
        assertEquals(0, loaded.nextHammerheadEvent());
    }
}
