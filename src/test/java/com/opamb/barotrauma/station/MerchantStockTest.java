package com.opamb.barotrauma.station;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MerchantStockTest {
    @Test
    void mainMerchantsReadDistinctVanillaPricesAndStockLimits() {
        String oxygen = "barotrauma:oxygen_tank";
        assertEquals(new MerchantStock.ItemPrice(75, 1, 10, 10), MerchantStock.price("merchantoutpost", oxygen));
        assertEquals(new MerchantStock.ItemPrice(93, 1, 20, 20), MerchantStock.price("merchantmine", oxygen));
        assertEquals(6000, MerchantStock.initialBalance("merchantcity"));
        assertFalse(MerchantStock.price("merchanttutorial", oxygen).buyable());
        assertEquals(new MerchantStock.ItemPrice(108, 1, 15, 15),
                MerchantStock.price("merchantarmory", "barotrauma:coilgun_ammo_box"));
    }
}
