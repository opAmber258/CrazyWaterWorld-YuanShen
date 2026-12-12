package com.opamb.barotrauma.client;

import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedicalAfflictionPanelTest {
    @Test
    void conditionListUsesTheSameLimbAndVisibilityAsTheBodyMarker() {
        var rows = List.of("bleeding|LEFT_LEG|10", "bloodloss|20", "opiateaddiction|19", "stun|25");
        assertEquals(10, MedicalArt.visibleStrength(rows, AfflictionType.BLEEDING, Limb.LEFT_LEG));
        assertEquals(0, MedicalArt.visibleStrength(rows, AfflictionType.BLEEDING, Limb.RIGHT_LEG));
        assertEquals(20, MedicalArt.visibleStrength(rows, AfflictionType.BLOODLOSS, Limb.TORSO));
        assertEquals(0, MedicalArt.visibleStrength(rows, AfflictionType.BLOODLOSS, Limb.LEFT_LEG));
        assertEquals(0, MedicalArt.visibleStrength(rows, AfflictionType.OPIATE_ADDICTION, Limb.HEAD));
        assertEquals(0, MedicalArt.visibleStrength(rows, AfflictionType.STUN, Limb.HEAD));
    }

    @Test
    void originalDescriptionRangesIncludeTheirUpperBoundaryAndDistinguishTheViewer() {
        String prefix = "medical.barotrauma.affliction_description.";
        assertEquals(prefix + "bleeding.low",
                MedicalAfflictionPanel.descriptionKey(AfflictionType.BLEEDING, 20, false));
        assertEquals(prefix + "bleeding",
                MedicalAfflictionPanel.descriptionKey(AfflictionType.BLEEDING, 20.01, false));
        assertEquals(prefix + "bloodloss.low.self",
                MedicalAfflictionPanel.descriptionKey(AfflictionType.BLOODLOSS, 30, true));
        assertEquals(prefix + "bloodloss",
                MedicalAfflictionPanel.descriptionKey(AfflictionType.BLOODLOSS, 31, false));
        assertEquals("medical.barotrauma.affliction_low", MedicalAfflictionPanel.severityKey(33, 100));
        assertEquals("medical.barotrauma.affliction_medium", MedicalAfflictionPanel.severityKey(34, 100));
        assertEquals("medical.barotrauma.affliction_high", MedicalAfflictionPanel.severityKey(200, 200));
    }

    @Test
    void treatmentIndicatorFollowsTheAppliedPartAndDisappearsWithTheServerEffect() {
        var panel = new MedicalAfflictionPanel();
        var treated = List.of("bleeding|LEFT_LEG|10", "bleeding|RIGHT_LEG|10", "t|bleeding|LEFT_LEG|1.5|12");
        panel.update(treated, Limb.LEFT_LEG, 1);
        assertTrue(panel.active(AfflictionType.BLEEDING));
        assertFalse(panel.active(AfflictionType.BLOODLOSS));
        panel.update(treated, Limb.RIGHT_LEG, 2);
        assertFalse(panel.active(AfflictionType.BLEEDING));
        panel.update(List.of("bleeding|LEFT_LEG|2"), Limb.LEFT_LEG, 221);
        assertFalse(panel.active(AfflictionType.BLEEDING));
    }
}
