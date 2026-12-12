package com.opamb.barotrauma.client;

import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedicalArtTest {

    @Test
    void visiblePartsMapToAnatomicalLimbs() {
        assertEquals(Limb.HEAD, MedicalArt.limbAt(26, 8, 52, 120));
        assertEquals(Limb.TORSO, MedicalArt.limbAt(26, 40, 52, 120));
        assertEquals(Limb.LEFT_ARM, MedicalArt.limbAt(47, 40, 52, 120));
        assertEquals(Limb.RIGHT_ARM, MedicalArt.limbAt(5, 40, 52, 120));
        assertEquals(Limb.LEFT_LEG, MedicalArt.limbAt(34, 90, 52, 120));
        assertEquals(Limb.RIGHT_LEG, MedicalArt.limbAt(18, 90, 52, 120));
    }

    @Test
    void gapsAndOutsideTheSilhouetteDoNotSelectALimb() {
        assertNull(MedicalArt.limbAt(26, 90, 52, 120));
        assertNull(MedicalArt.limbAt(10, 40, 52, 120));
        assertNull(MedicalArt.limbAt(26, 22, 52, 120));
        assertNull(MedicalArt.limbAt(-0.1, 40, 52, 120));
        assertNull(MedicalArt.limbAt(52, 40, 52, 120));
        assertNull(MedicalArt.limbAt(18, 120, 52, 120));
    }

    @Test
    void scaledSidebarKeepsTheShapeAndAnatomicalLimbs() {
        assertEquals(65, MedicalArt.bodyWidth(150));
        assertEquals(Limb.LEFT_LEG, MedicalArt.limbAt(43, 110, 65, 150));
        assertEquals(Limb.RIGHT_LEG, MedicalArt.limbAt(22, 110, 65, 150));
        assertNull(MedicalArt.limbAt(33, 110, 65, 150));
    }

    @Test
    void activeInjuryTintsOnlyTheAffectedLimb() {
        List<String> rows = List.of("bleeding|LEFT_LEG|9");
        int healthy = 0xFFFFA500;
        assertEquals(healthy, MedicalArt.limbColor(rows, Limb.RIGHT_LEG));
        int injured = MedicalArt.limbColor(rows, Limb.LEFT_LEG);
        assertTrue(((injured >> 8) & 255) < ((healthy >> 8) & 255));
        assertEquals(0xFFFF0000, MedicalArt.limbColor(List.of("bleeding|LEFT_LEG|30"), Limb.LEFT_LEG));
    }

    @Test
    void reportsOneIconWithACountForOtherVisibleAfflictions() {
        List<String> rows = List.of("bleeding|LEFT_LEG|20", "blunttrauma|LEFT_LEG|4", "bloodloss|10");
        assertEquals(new MedicalArt.Marker(AfflictionType.BLEEDING, 2),
                MedicalArt.marker(rows, rows, Limb.LEFT_LEG));
        assertEquals(new MedicalArt.Marker(AfflictionType.BLOODLOSS, 1),
                MedicalArt.marker(rows, rows, Limb.TORSO));
        assertNull(MedicalArt.marker(rows, rows, Limb.RIGHT_LEG));
    }
}
