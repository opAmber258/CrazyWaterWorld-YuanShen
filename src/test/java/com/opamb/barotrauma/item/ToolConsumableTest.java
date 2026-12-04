package com.opamb.barotrauma.item;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ToolConsumableTest {
    @Test
    void firstTickAccumulatesWithoutSpendingAPoint() {
        assertEquals(1, ToolConsumable.elapsedTicks(0, 0));
    }

    @Test
    void twentiethTickSpendsOnePoint() {
        assertEquals(ToolConsumable.TICKS_PER_POINT, ToolConsumable.elapsedTicks(19, 0));
    }

    @Test
    void legacyCutCreditCarriesIntoTheNextPoint() {
        assertEquals(24, ToolConsumable.elapsedTicks(5, 18));
    }
}
