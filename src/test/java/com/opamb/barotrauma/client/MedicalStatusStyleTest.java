package com.opamb.barotrauma.client;

import com.opamb.barotrauma.medical.affliction.AfflictionType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedicalStatusStyleTest {
    @Test
    void usesOriginalPaletteWithSquareRootSeverity() {
        AfflictionType bleeding = AfflictionType.BLEEDING;
        assertEquals(0xFFF3A232, MedicalStatusStyle.color(bleeding, 0));
        assertEquals(0xFFC76D35, MedicalStatusStyle.color(bleeding, 6.25));
        assertEquals(0xFF9B3737, MedicalStatusStyle.color(bleeding, 25));
        assertEquals(0xFF9B3737, MedicalStatusStyle.color(AfflictionType.BURN, 50));
        assertEquals(0xFFE41B1B, MedicalStatusStyle.color(bleeding, 100));
        assertEquals(0xFFE41B1B, MedicalStatusStyle.color(bleeding, 160));
    }

    @Test
    void hudFiltersByIndividualStrengthThenMergesVisibleLimbs() {
        var statuses = BaroHud.summarizeStatuses(List.of(
                "bleeding|LEFT_LEG|25.0", "bleeding|RIGHT_LEG|5.0", "bleeding|LEFT_ARM|0.04",
                "lacerations|LEFT_ARM|0.03", "lacerations|RIGHT_ARM|0.03",
                "opiateoverdose|49.5", "stun|30.0", "t|burn|LEFT_LEG|1.0|20.0"));
        assertEquals(1, statuses.size());
        assertEquals(AfflictionType.BLEEDING, statuses.get(0).type());
        assertEquals(30, statuses.get(0).strength());
    }

    @Test
    void hudIncludesAfflictionsAtTheirOriginalThresholds() {
        assertFalse(MedicalStatusStyle.visibleInHud(AfflictionType.BLOODLOSS, 4.99));
        assertTrue(MedicalStatusStyle.visibleInHud(AfflictionType.BLOODLOSS, 5));
        assertTrue(MedicalStatusStyle.visibleInHud(AfflictionType.OXYGEN_LOW, 1));
        assertTrue(MedicalStatusStyle.visibleInHud(AfflictionType.OPIATE_OVERDOSE, 50));
    }
}
