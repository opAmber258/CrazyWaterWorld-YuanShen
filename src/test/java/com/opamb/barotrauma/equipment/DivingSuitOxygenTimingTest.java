package com.opamb.barotrauma.equipment;

import org.junit.jupiter.api.Test;

import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DivingSuitOxygenTimingTest {
    @Test
    void preservesTheOriginalFractionalConsumptionRateAtTheExistingTankCapacity() {
        // Original: 0.3 / 200 per second. Mod: 9 / 300 per 20 seconds.
        assertEquals(9, IntStream.rangeClosed(1, 400)
                .filter(EquipmentEffects::consumesSuitOxygenOnTick).count());
        assertEquals(300, IntStream.rangeClosed(1, 13_334)
                .filter(EquipmentEffects::consumesSuitOxygenOnTick).count());
    }
}
