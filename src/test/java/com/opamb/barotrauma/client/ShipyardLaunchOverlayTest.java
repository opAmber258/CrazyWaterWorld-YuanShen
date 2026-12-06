package com.opamb.barotrauma.client;

import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShipyardLaunchOverlayTest {

    @Test
    void progressIsMonotonicAndBoundedAcrossStages() {
        float s0 = ShipyardLaunchOverlay.computeTargetProgress(0, 0);
        float s1Start = ShipyardLaunchOverlay.computeTargetProgress(1, 0);
        float s1Mid = ShipyardLaunchOverlay.computeTargetProgress(1, 50);
        float s1End = ShipyardLaunchOverlay.computeTargetProgress(1, 100);
        float s2 = ShipyardLaunchOverlay.computeTargetProgress(2, 100);
        float s3 = ShipyardLaunchOverlay.computeTargetProgress(3, 100);

        assertTrue(s0 >= 0.0F && s0 < s1Start);
        assertTrue(s1Start < s1Mid && s1Mid < s1End);
        assertTrue(s1End < s2 && s2 < s3);
        assertEquals(1.0F, s3, 0.0001F);

        assertEquals(s1Start, ShipyardLaunchOverlay.computeTargetProgress(1, -25), 0.0001F);
        assertEquals(s1End, ShipyardLaunchOverlay.computeTargetProgress(1, 200), 0.0001F);
    }

    @Test
    void allowedLoadingScreensYieldToDialogsAndErrors() {
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(null, 500L));
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(TitleScreen.class, 200L));
        assertFalse(ShipyardLaunchOverlay.isAllowedLoadingScreen(TitleScreen.class, 1500L));

        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(GenericDirtMessageScreen.class, 3000L));
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(LevelLoadingScreen.class, 3000L));
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(ProgressScreen.class, 3000L));
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(ReceivingLevelScreen.class, 3000L));
        assertTrue(ShipyardLaunchOverlay.isAllowedLoadingScreen(ShipyardEditorScreen.class, 3000L));

        assertFalse(ShipyardLaunchOverlay.isAllowedLoadingScreen(ConfirmScreen.class, 200L));
        assertFalse(ShipyardLaunchOverlay.isAllowedLoadingScreen(DisconnectedScreen.class, 200L));
        assertFalse(ShipyardLaunchOverlay.isAllowedLoadingScreen(PauseScreen.class, 200L));
    }
}
