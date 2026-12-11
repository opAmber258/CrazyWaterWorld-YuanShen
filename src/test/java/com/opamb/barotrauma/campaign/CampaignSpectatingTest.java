package com.opamb.barotrauma.campaign;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CampaignSpectatingTest {
    @Test
    void previousPermanentDeathsDoNotWipeRestoredRound() {
        var death = new CompoundTag();
        death.putBoolean("permanent", true);
        assertFalse(CampaignSpectating.countsForWipe(death, 0));
        death.putLong("round", 5);
        assertFalse(CampaignSpectating.countsForWipe(death, 6));
        assertTrue(CampaignSpectating.countsForWipe(death, 5));
        assertTrue(CampaignSpectating.countsForWipe(new CompoundTag(), 6));
    }
}
