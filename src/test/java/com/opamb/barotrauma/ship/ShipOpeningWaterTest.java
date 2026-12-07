package com.opamb.barotrauma.ship;

import com.opamb.barotrauma.ship.water.ShipFluidField;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShipOpeningWaterTest {
    @Test
    void seaOverflowAndPressureShareTheSameGateBudget() {
        var a = BlockPos.ZERO;
        var b = a.east();
        List<ShipFluidField.Cell> cells = new ArrayList<>();
        for (int y = 0; y < 8; y++) {
            cells.add(new ShipFluidField.Cell(a.above(y), 0));
            cells.add(new ShipFluidField.Cell(b.above(y), 1));
            cells.add(new ShipFluidField.Cell(b.above(y).east(), 1));
        }
        var field = ShipFluidField.of(cells, List.of(new ShipFluidField.Gate(a, b, true)), 2);
        field.addBody(0, 800, Double.POSITIVE_INFINITY);
        double accepted = field.injectFlood(0, 600, 300);
        field.tick(0.1);
        assertEquals(800 + accepted, field.totalWater(), 1.0e-6);
        assertEquals(300, field.bodyWater(1), 1.0e-6);
        assertEquals(3000, field.sideFlows().get(0).rate(), 1.0e-6);
    }

    @Test
    void eachSeaBreachContributesOnlyToItsOwnReceivingRoom() {
        var a = BlockPos.ZERO;
        var b = new BlockPos(4, 0, 0);
        var holeA = a.above();
        var holeB = b.above();
        var geometry = new ShipGeometry.Result(List.of(), List.of(
                new ShipGeometry.Compartment(Set.of(a, a.below()), 0),
                new ShipGeometry.Compartment(Set.of(b, b.below()), 0)),
                0, 4, new ShipGeometry.Bounds(0, -1, 0, 4, 1, 0), Set.of(), List.of(), Set.of());
        var sim = new ShipSimulation(geometry, MachineCount.EMPTY);
        sim.setBreachSize(2);
        sim.tickSeaFlood(0.1, 0, List.of(holeA, holeB));
        assertEquals(60, sim.bodyWater(0), 1.0e-6);
        assertEquals(60, sim.bodyWater(1), 1.0e-6);
    }

    @Test
    void waterPacketKeepsBreachStrengthsWithTheGeometry() {
        var packet = new com.opamb.barotrauma.network.ShipWaterStatePacket(1, true, 0, 0, 0,
                new float[0], new float[18], new float[0], new float[0], "barotrauma:the_deep",
                new float[]{0.0F, 0.25F});
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            packet.encode(buf);
            var decoded = com.opamb.barotrauma.network.ShipWaterStatePacket.decode(buf);
            assertEquals(18, decoded.breaches().length);
            org.junit.jupiter.api.Assertions.assertArrayEquals(packet.breachStrengths(), decoded.breachStrengths());
        } finally {
            buf.release();
        }
    }

    @Test
    void explicitEmptyBreachListDoesNotFillAnOpenPocket() {
        var a = BlockPos.ZERO;
        var geometry = new ShipGeometry.Result(List.of(),
                List.of(new ShipGeometry.Compartment(Set.of(a, a.above()), 0)),
                0, 2, new ShipGeometry.Bounds(0, 0, 0, 0, 1, 0), Set.of(), List.of(), Set.of());
        var sim = new ShipSimulation(geometry, MachineCount.EMPTY);
        sim.tickSeaFlood(0.1, 50, List.of());
        assertEquals(0, sim.waterTotal(), 1.0e-6);
    }

    @Test
    void aThinLayerAboveAHighSillTransfersWithoutLosingWater() {
        var a = new BlockPos(0, 2, 0);
        var b = a.east();
        var field = ShipFluidField.of(List.of(new ShipFluidField.Cell(a.below(), 0),
                new ShipFluidField.Cell(a, 0), new ShipFluidField.Cell(b.below(), 1),
                new ShipFluidField.Cell(b.below().east(), 1), new ShipFluidField.Cell(b, 1)),
                List.of(new ShipFluidField.Gate(a, b, true)), 2);
        field.addBody(0, 100, Double.POSITIVE_INFINITY);
        field.tick(0.1);
        assertEquals(0, field.bodyWater(1), 1.0e-6);
        field.addBody(0, 1, Double.POSITIVE_INFINITY);
        field.tick(0.1);
        assertTrue(field.bodyWater(1) > 0);
        assertEquals(101, field.totalWater(), 1.0e-6);
        assertTrue(field.bodyLevel(0) > a.getY());
        assertTrue(field.bodyLevel(1) < b.getY());
    }
}
