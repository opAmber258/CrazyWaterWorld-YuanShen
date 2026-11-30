package com.opamb.barotrauma.campaign;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CampaignDeathTimingTest {
    @Test
    void queueRequiresRoundAgeAndCrewRatio() {
        var timing = new CampaignDeathTiming();
        timing.updateQueue(1199, 0, 10, 2, 0.2, 30);
        assertEquals(-1, timing.secondsLeft(1199));
        timing.updateQueue(1200, 0, 10, 1, 0.2, 30);
        assertEquals(-1, timing.secondsLeft(1200));
        timing.updateQueue(1201, 0, 10, 2, 0.2, 30);
        assertEquals(30, timing.secondsLeft(1201));
        assertFalse(timing.ready(1800));
        assertTrue(timing.ready(1801));
        timing.finishDispatch();
        assertFalse(timing.ready(1801));
    }

    @Test
    void withdrawingEveryRequestCancelsTheCountdown() {
        var timing = new CampaignDeathTiming();
        timing.updateQueue(1200, 0, 2, 1, 0.2, 30);
        timing.updateQueue(1450, 0, 2, 0, 0.2, 30);
        assertFalse(timing.ready(1800));
        timing.updateQueue(1800, 0, 2, 1, 0.2, 30);
        assertFalse(timing.ready(2000));
        assertTrue(timing.ready(2400));
    }

    @Test
    void regainedControlAndEmptySessionCancelWipe() {
        var timing = new CampaignDeathTiming();
        assertFalse(timing.updateWipe(100, true, false, true));
        assertFalse(timing.updateWipe(2499, true, false, true));
        assertFalse(timing.updateWipe(2500, true, true, true));
        assertFalse(timing.updateWipe(2501, true, false, true));
        assertFalse(timing.updateWipe(4901, false, false, true));
        assertFalse(timing.updateWipe(4902, true, false, true));
        assertTrue(timing.updateWipe(7302, true, false, true));
    }

    @Test
    void soloWipeWaitsFiveSeconds() {
        var timing = new CampaignDeathTiming();
        assertFalse(timing.updateWipe(100, true, false, false));
        assertFalse(timing.updateWipe(199, true, false, false));
        assertTrue(timing.updateWipe(200, true, false, false));
    }
}
