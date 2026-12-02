package com.opamb.barotrauma.client;

import com.opamb.barotrauma.network.ShipWaterStatePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShipWaterSnapshotsTest {
    @Test
    void alternatingBoatAndBeaconPacketsKeepTheStationDry() {
        var snapshots = new ShipWaterSnapshots();
        var station = new BlockPos(-532580, -897, -661);
        var eye = Vec3.atCenterOf(station);
        var beacon = packet(station.asLong(), false, station, -897);
        var boat = packet(41, true, new BlockPos(0, -150, 0), -149);

        assertTrue(snapshots.accept(beacon, 100));
        assertTrue(snapshots.accept(boat, 101));
        assertFalse(snapshots.accept(beacon, 102));
        assertFalse(snapshots.accept(boat, 103));
        assertSame(beacon, snapshots.nearestFixed(eye));
        assertSame(boat, snapshots.physical());
        assertEquals(Boolean.TRUE, snapshots.fixedDryAt(eye));

        var flooded = packet(station.asLong(), false, station, -896);
        snapshots.accept(flooded, 104);
        snapshots.accept(boat, 105);
        assertSame(flooded, snapshots.nearestFixed(eye));
        assertEquals(Boolean.FALSE, snapshots.fixedDryAt(eye));

        snapshots.accept(boat, 145);
        snapshots.expire(145);
        assertNull(snapshots.fixedDryAt(eye));
        assertSame(boat, snapshots.physical());
    }

    private static ShipWaterStatePacket packet(long id, boolean physical, BlockPos cell, float surface) {
        return new ShipWaterStatePacket(id, physical, 0, 0, 0,
                new float[]{cell.getX(), cell.getY(), cell.getZ(), cell.getX(), cell.getY(), cell.getZ(), surface},
                new float[0], new float[0], new float[0]);
    }
}
