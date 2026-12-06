package com.opamb.barotrauma.event;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldInteractionTargetsTest {
    @Test
    void measuresToTheSurfaceNotToTheCenter() {
        var device = new AABB(4.45, 0, -1, 5.45, 2, 1);
        var eye = new Vec3(0, 1.62, 0);
        Vec3 point = WorldInteractionTargets.closestPoint(device, eye);
        assertEquals(new Vec3(4.45, 1.62, 0), point);
        assertTrue(eye.distanceTo(point) < 4.5);
        assertTrue(eye.distanceTo(device.getCenter()) > 4.5);
    }

    @Test
    void aFloorItemIncludesItsVerticalDistanceFromTheEye() {
        var item = new AABB(2.7, 0, -0.125, 2.95, 0.25, 0.125);
        assertEquals(Math.hypot(2.7, 1.37),
                new Vec3(0, 1.62, 0).distanceTo(WorldInteractionTargets.closestPoint(item, new Vec3(0, 1.62, 0))),
                1e-8);
    }
}
