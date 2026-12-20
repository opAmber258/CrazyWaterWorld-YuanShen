package com.opamb.barotrauma.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MedicalSyncPacketTest {
    @Test
    void resistanceSurvivesWireAndUpdatesWithoutInjuries() {
        UUID target = UUID.randomUUID();
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (float points : new float[]{1000, 750, 748, 25, 0}) {
                new MedicalSyncPacket(target, new String[0], 100, false, points, true).encode(wire);
                var packet = MedicalSyncPacket.decode(wire);
                assertEquals(points, packet.resistancePoints());
                assertEquals(0, wire.readableBytes());
            }
        } finally {
            wire.release();
        }
    }

    @Test
    void unavailablePatientIsDistinctFromAHealthyPatient() {
        UUID target = UUID.randomUUID();
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            MedicalSyncPacket.unavailable(target).encode(wire);
            new MedicalSyncPacket(target, new String[0], 100, false).encode(wire);
            MedicalSyncPacket unavailable = MedicalSyncPacket.decode(wire);
            MedicalSyncPacket healthy = MedicalSyncPacket.decode(wire);
            assertEquals(target, unavailable.target());
            assertFalse(unavailable.available());
            assertEquals(target, healthy.target());
            assertTrue(healthy.available());
            assertArrayEquals(new String[0], healthy.rows());
            assertEquals(100, healthy.vitality());
            assertEquals(0, wire.readableBytes());
        } finally {
            wire.release();
        }
    }
}
