package com.opamb.barotrauma.medical;

import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MentalResistanceTest {
    private final AfflictionContainer player = new AfflictionContainer();

    @Test
    void scalesContinuouslyAndOnlyReducesIncomingPsychosis() {
        assertEquals(40, player.resistedPsychosisDelta(40));
        player.addMentalResistance(10);
        assertEquals(0.01, player.mentalResistance());
        player.addMentalResistance(490);
        assertEquals(0.50, player.mentalResistance());
        assertEquals(20, player.resistedPsychosisDelta(40));
        assertEquals(-40, player.resistedPsychosisDelta(-40));
        assertEquals(500, player.mentalResistancePoints());
    }

    @Test
    void excessPointsExtendProtectionWithoutExceedingCap() {
        player.addMentalResistance(800);
        assertEquals(800, player.mentalResistancePoints());
        assertEquals(10, player.resistedPsychosisDelta(40));
        player.addMentalResistance(300);
        assertEquals(1000, player.mentalResistancePoints());
        player.addMentalResistance(100);
        assertEquals(1000, player.mentalResistancePoints());
        for (int i = 1; i <= 125; i++) {
            player.tickSecond();
            assertEquals(1000 - 2 * i, player.mentalResistancePoints());
            assertEquals(0.75, player.mentalResistance());
        }
        player.tickSecond();
        assertEquals(0.748, player.mentalResistance());
        for (int i = 126; i < 500; i++) {
            player.tickSecond();
        }
        assertEquals(0, player.mentalResistancePoints());
    }

    @Test
    void invalidGainsAndDecayCannotCorruptPoints() {
        player.addMentalResistance(1.5);
        player.addMentalResistance(Double.NaN);
        player.addMentalResistance(Double.POSITIVE_INFINITY);
        player.addMentalResistance(-20);
        assertEquals(1.5, player.mentalResistancePoints());
        player.tickSecond();
        assertEquals(0, player.mentalResistancePoints());
    }

    @Test
    void playerCopiesAreIndependentAndClearingResetsProtection() {
        player.addMentalResistance(751);
        AfflictionContainer copy = new AfflictionContainer();
        copy.copyFrom(player);
        player.clear();
        assertEquals(0, player.mentalResistance());
        copy.tickSecond();
        assertEquals(0.749, copy.mentalResistance());
        assertEquals(100, copy.rawVitality(100));
    }
}
