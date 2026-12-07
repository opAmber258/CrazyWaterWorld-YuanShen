package com.opamb.barotrauma.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorldLabelLayoutTest {
    @Test
    void labelsSharingAnAnchorHaveDistinctClickableRectangles() {
        var placed = new ArrayList<WorldLabelLayout.Rect>();
        for (int n = 0; n < 7; n++) {
            var rect = WorldLabelLayout.place(160, 80, 76, 17, 320, 160, placed);
            assertNotNull(rect);
            for (var prior : placed) assertFalse(prior.touches(rect));
            assertTrue(rect.contains(rect.x(), rect.y()));
            assertFalse(rect.contains(rect.right(), rect.y()));
            placed.add(rect);
        }
    }

    @Test
    void viewportClipsTheLayoutAwayFromTheHotbar() {
        var rect = WorldLabelLayout.place(1, 230, 100, 17, 320, 216, List.of());
        assertNotNull(rect);
        assertEquals(2, rect.x());
        assertEquals(214, rect.bottom());
        assertNull(WorldLabelLayout.place(10, 10, 40, 17, 40, 30, List.of()));
    }
}
