package com.opamb.barotrauma.medical;

import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.psychosis.PsychosisConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CigarEffectsTest {
    @Test
    void forwardConeIncludesItsBoundaryButNotTheSidesOrBack() {
        assertEquals(2, CigarEffects.rangeScale(1));
        assertEquals(2, CigarEffects.rangeScale(Math.cos(Math.toRadians(45))));
        assertEquals(1.5, CigarEffects.rangeScale(Math.cos(Math.toRadians(45.01))));
        assertEquals(1.5, CigarEffects.rangeScale(0));
        assertEquals(1.5, CigarEffects.rangeScale(-1));
    }

    @Test
    void wholeSecondsOnlyAndLockedIntensityCanBeTreated() {
        var config = new PsychosisConfig();
        config.setIntensity(60);
        config.setIntensityLocked(true);
        var player = new AfflictionContainer();
        int durability = CigarEffects.DURABILITY;
        assertFalse(CigarEffects.consumeAt(0));
        for (int tick = 1; tick <= 600; tick++) {
            if (CigarEffects.consumeAt(tick)) {
                durability--;
                player.addMentalResistance(CigarEffects.RESISTANCE);
                config.setIntensity(CigarEffects.relieve(config.intensity()));
            }
            assertEquals(30 - tick / 20, durability);
            assertEquals(25 * (tick / 20), player.mentalResistancePoints());
            assertEquals(Math.max(0, 60 - 5 * (tick / 20)), config.intensity());
        }
        assertTrue(config.intensityLocked());
        assertEquals(0, CigarEffects.relieve(3));
        player.clearConditions();
        player.tickSecond();
        assertEquals(748, player.mentalResistancePoints());
    }

    @Test
    void shakeRampsAndSettles() {
        assertEquals(0, CigarEffects.tremor(19));
        assertEquals(0.1f, CigarEffects.tremor(20));
        assertTrue(CigarEffects.tremor(60) > CigarEffects.tremor(20));
        assertEquals(1, CigarEffects.tremor(100));
        assertEquals(1, CigarEffects.tremor(600));
        assertEquals(0, CigarEffects.afterTremor(19, 1));
        assertEquals(0.55f, CigarEffects.afterTremor(100, 10), 0.0001);
        assertEquals(0.1f, CigarEffects.afterTremor(100, 20));
        assertEquals(0.1f, CigarEffects.afterTremor(100, 39));
        assertEquals(0, CigarEffects.afterTremor(100, 40));
    }

    @Test
    void smokeBudgetCoversEveryDurationAndIncludesEmissionTime() {
        assertEquals(new CigarEffects.Breath(0, 2, 1, 20), CigarEffects.breath(40));
        assertEquals(new CigarEffects.Breath(1, 720, 60, 160), CigarEffects.breath(300));
        assertEquals(CigarEffects.breath(300), CigarEffects.breath(600));
        for (int i = 1; i <= 600; i++) {
            var b = CigarEffects.breath(i);
            assertTrue(b.count() >= CigarEffects.breath(i - 1).count());
            int sum = 0;
            for (int tick = 0; tick < b.emissionTicks(); tick++) {
                sum += b.emitAt(tick);
                assertTrue(b.totalTicks() - tick > 0);
            }
            assertEquals(b.count(), sum);
        }
    }
}
