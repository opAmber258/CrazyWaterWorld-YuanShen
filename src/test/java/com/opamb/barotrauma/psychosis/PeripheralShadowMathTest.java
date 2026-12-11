package com.opamb.barotrauma.psychosis;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PeripheralShadowMathTest {
    @Test
    void offsetIsClampedToThePeripheralBand() {
        assertEquals(38, PeripheralShadowMath.clampOffset(20));
        assertEquals(52, PeripheralShadowMath.clampOffset(52));
        assertEquals(68, PeripheralShadowMath.clampOffset(90));
        assertEquals(38, PeripheralShadowMath.clampOffset(Double.NaN));
    }

    @Test
    void angleAndDirectLookUseThreeDimensionalDirections() {
        assertEquals(90, PeripheralShadowMath.angleBetween(0, 0, 1, 1, 0, 0), 1.0E-8);
        assertEquals(0, PeripheralShadowMath.angleBetween(0, 0, 1, 0, 0, 4), 1.0E-8);
        assertEquals(180, PeripheralShadowMath.angleBetween(0, 0, 1, 0, 0, -1), 1.0E-8);
        assertTrue(PeripheralShadowMath.isDirectLook(17.99));
        assertFalse(PeripheralShadowMath.isDirectLook(18));
    }

    @Test
    void directLookMustRemainForThreeTicksBeforeVanishing() {
        int ticks = 0;
        ticks = PeripheralShadowMath.advanceLookTicks(ticks, 12);
        assertFalse(PeripheralShadowMath.shouldVanish(ticks));
        ticks = PeripheralShadowMath.advanceLookTicks(ticks, 12);
        assertFalse(PeripheralShadowMath.shouldVanish(ticks));
        ticks = PeripheralShadowMath.advanceLookTicks(ticks, 12);
        assertTrue(PeripheralShadowMath.shouldVanish(ticks));
        assertEquals(0, PeripheralShadowMath.advanceLookTicks(2, 30));
    }

    @Test
    void defaultConfigurationUsesPointFifteenSecondVanishDelay() {
        PsychosisConfig config = new PsychosisConfig();
        assertEquals(3, config.channel(PsychosisChannel.PERIPHERAL_SHADOW).shadowVanishTicks());
        double offset = config.channel(PsychosisChannel.PERIPHERAL_SHADOW).shadowOffsetDegrees();
        assertTrue(offset >= 38 && offset <= 68);
    }
}
