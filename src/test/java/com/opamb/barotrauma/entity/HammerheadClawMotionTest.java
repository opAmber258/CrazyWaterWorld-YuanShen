package com.opamb.barotrauma.entity;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HammerheadClawMotionTest {
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Vec3 SIDE = new Vec3(1, 0, 0);

    @Test
    void squareImpactDrivesMirroredArmsAndTipsThenDampsOut() {
        var motion = new HammerheadClawMotion();
        motion.step(Vec3.ZERO, FORWARD, SIDE, 0, 0, 1.6);
        int left = motion.packed(0);
        int right = motion.packed(1);
        assertTrue((byte) left > 12);
        assertEquals((byte) left, -(byte) right);
        assertNotEquals((byte) left, (byte) (left >> 16));
        assertNotEquals(left, motion.packed(2));

        for (int tick = 0; tick < 80; tick++) motion.step(Vec3.ZERO, FORWARD, SIDE, 0, 0, 0);
        for (int i = 0; i < 4; i++) assertEquals(0, motion.packed(i));
    }

    @Test
    void oppositeTurnsSwingAllLimbsInOppositeDirections() {
        var clockwise = new HammerheadClawMotion();
        var counterclockwise = new HammerheadClawMotion();
        clockwise.step(Vec3.ZERO, FORWARD, SIDE, 12, 0, 0);
        counterclockwise.step(Vec3.ZERO, FORWARD, SIDE, -12, 0, 0);
        for (int i = 0; i < 4; i++) {
            assertTrue((byte) clockwise.packed(i) < 0);
            assertEquals((byte) clockwise.packed(i), -(byte) counterclockwise.packed(i));
        }
    }
}
