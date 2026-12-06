package com.opamb.barotrauma.world.shipyard;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipyardValidatorTest {

    @Test
    void emptyHullWithOnlyCoreFailsConnectivity() {
        BlockPos core = new BlockPos(0, 64, 0);
        var result = ShipyardValidator.evaluateConnectivity(Set.of(core), 0, core);
        assertFalse(result.connected());
    }

    @Test
    void connectedHullAndCorePasses() {
        BlockPos core = new BlockPos(0, 65, 0);
        Set<BlockPos> hullAndCore = Set.of(
                core,
                new BlockPos(0, 64, 0),
                new BlockPos(1, 64, 0),
                new BlockPos(-1, 64, 0)
        );
        var result = ShipyardValidator.evaluateConnectivity(hullAndCore, 3, core);
        assertTrue(result.connected());
        assertTrue(result.disconnected().isEmpty());
    }

    @Test
    void floatingHullIslandIsReportedDisconnected() {
        BlockPos core = new BlockPos(0, 65, 0);
        BlockPos stray = new BlockPos(10, 64, 0);
        Set<BlockPos> structural = Set.of(core, new BlockPos(0, 64, 0), stray);
        var result = ShipyardValidator.evaluateConnectivity(structural, 2, core);
        assertFalse(result.connected());
        assertEquals(1, result.disconnected().size());
        assertTrue(result.disconnected().contains(stray));
    }

    @Test
    void sealedRequiresAtLeastOneClosedCompartmentAndZeroOpenPockets() {
        // 5×5 起手平底板或全开口船（0 封闭舱室）不得判为水密
        assertFalse(ShipyardValidator.isSealed(true, 0, 0));
        assertFalse(ShipyardValidator.isSealed(true, 2, 1));
        assertFalse(ShipyardValidator.isSealed(false, 2, 0));
        assertTrue(ShipyardValidator.isSealed(true, 1, 0));
    }
}
