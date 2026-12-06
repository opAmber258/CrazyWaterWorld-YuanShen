package com.opamb.barotrauma.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static com.opamb.barotrauma.ship.DeviceConditionSmoke.Mount.*;

class DeviceConditionSmokeTest {
    @Test
    void bothPumpEmittersIncludeFifteenPercent() {
        for (var mount : new DeviceConditionSmoke.Mount[]{SMALL, BALLAST, DRAIN, FABRICATOR,
                DECONSTRUCTOR, OXYGEN_GENERATOR, COILGUN_LOADER}) {
            assertEquals(2, mount.emitters(0, false), mount.name());
            assertEquals(2, mount.emitters(Math.nextDown(.15), false), mount.name());
            assertEquals(3, mount.emitters(.15, false), mount.name());
            assertEquals(1, mount.emitters(Math.nextUp(.15), false), mount.name());
            assertEquals(1, mount.emitters(.50, false), mount.name());
            assertEquals(0, mount.emitters(Math.nextUp(.50), false), mount.name());
            assertEquals(0, mount.emitters(.15, true), mount.name());
            assertEquals(2, mount.particlesPerSecond(0), mount.name());
            assertEquals(2, mount.particlesPerSecond(1), mount.name());
        }
    }

    @Test
    void engineStartsDarkSmokeEarlierThanReactorAndAddsHeavySmokeAtFifteenPercent() {
        assertEquals(1, ENGINE.emitters(.80, false));
        assertEquals(0, ENGINE.emitters(Math.nextUp(.80), false));
        assertEquals(0, REACTOR.emitters(Math.nextUp(.50), false));
        assertEquals(1, REACTOR.emitters(.50, false));
        for (var mount : new DeviceConditionSmoke.Mount[]{ENGINE, REACTOR}) {
            assertEquals(3, mount.emitters(.15, false), mount.name());
            assertEquals(3, mount.emitters(0, false), mount.name());
            assertEquals(0, mount.emitters(.15, true), mount.name());
            assertEquals(8, mount.particlesPerSecond(0), mount.name());
            assertEquals(2, mount.particlesPerSecond(1), mount.name());
        }
    }

    @Test
    void electricalMistIsAirOnlyAndConsoleSmokeCanAlsoAppearUnderwater() {
        for (var mount : new DeviceConditionSmoke.Mount[]{JUNCTION_BOX, BATTERY, SUPERCAPACITOR}) {
            assertEquals(3, mount.emitters(.50, false), mount.name());
            assertEquals(2, mount.emitters(.50, true), mount.name());
            assertEquals(0, mount.emitters(Math.nextUp(.50), false), mount.name());
            assertEquals(30, mount.particlesPerSecond(0), mount.name());
            assertEquals(2, mount.particlesPerSecond(1), mount.name());
        }
        for (var mount : new DeviceConditionSmoke.Mount[]{NAVIGATION_TERMINAL, SONAR}) {
            assertEquals(1, mount.emitters(.50, false), mount.name());
            assertEquals(1, mount.emitters(.50, true), mount.name());
            assertEquals(0, mount.emitters(Math.nextUp(.50), false), mount.name());
        }
    }

    @Test
    void machineMountsFollowBlockFacing() {
        var pos = new BlockPos(7, 2, -13);
        var origin = net.minecraft.world.phys.Vec3.atBottomCenterOf(pos);
        for (var mount : DeviceConditionSmoke.Mount.values()) {
            var north = mount.anchor(pos, Direction.NORTH).subtract(origin);
            var east = mount.anchor(pos, Direction.EAST).subtract(origin);
            var south = mount.anchor(pos, Direction.SOUTH).subtract(origin);
            var west = mount.anchor(pos, Direction.WEST).subtract(origin);
            assertEquals(-north.z, east.x, 1.0E-9);
            assertEquals(north.x, east.z, 1.0E-9);
            assertEquals(-north.x, south.x, 1.0E-9);
            assertEquals(-north.z, south.z, 1.0E-9);
            assertEquals(north.z, west.x, 1.0E-9);
            assertEquals(-north.x, west.z, 1.0E-9);
            assertEquals(north.y, east.y, 1.0E-9);
        }
    }
}
