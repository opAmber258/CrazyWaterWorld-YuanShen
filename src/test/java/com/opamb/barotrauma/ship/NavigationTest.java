package com.opamb.barotrauma.ship;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NavigationTest {
    private static final Vec3 FORWARD = new Vec3(1, 0, 0);

    @Test
    void brakesOverspeedForwardAndInReverse() {
        var forward = NavigationMotion.physical(4, 0, 0, 6, 0, 0, 1, 0, 6, 0.12, 0);
        var reverse = NavigationMotion.physical(-4, 0, 0, -6, 0, 0, 1, 0, 6, 0.12, 0);
        assertTrue(forward.forward() < 0);
        assertTrue(reverse.forward() > 0);
        assertFalse(forward.stopped());
        assertFalse(reverse.stopped());
    }

    @Test
    void caseOfTargetBelowDoesNotContinueDivingWhenDescentIsTooFast() {
        var approach = NavigationMotion.physical(0, -0.7, 0, 0, -2.0, 0, 1, 0, 6, 0.08, -0.2);
        assertTrue(approach.vertical() > 0);
        var holding = NavigationMotion.physical(0, 0, 0, 0, 0, 0, 1, 0, 6, 0.08, 0);
        assertTrue(holding.stopped());
    }

    @Test
    void distantDepthUsesFullBallastAtDugongDescentSpeed() {
        var descent = NavigationMotion.physical(0, -80, 0, 0, -13.6 / 3.6, 0, 1, 0, 6, 0.08, 0);
        assertEquals(-1.0D, descent.vertical());
        var approaching = NavigationMotion.physical(0, -22, 0, 0, -2, 0, 1, 0, 6, 0.08, 0);
        assertEquals(-0.4D, approaching.vertical(), 1.0E-8D);
    }

    @Test
    void anticipatesBrakingInAWeakEngineWithForceLag() {
        double x = 0.0D;
        double velocity = 3.0D;
        double actualForce = 0.0D;
        double target = 50.0D;
        double engineAcceleration = 0.08D;
        boolean stopped = false;
        for (int tick = 0; tick < 2400; tick++) {
            var command = NavigationMotion.physical(target - x, 0, 0, velocity, 0, 0, 1, 0, 6,
                    engineAcceleration, 0);
            if (command.stopped()) {
                stopped = true;
                break;
            }
            actualForce += (command.forward() - actualForce) * (1.0D - Math.exp(-0.5D));
            double acceleration = actualForce * engineAcceleration - velocity * Math.abs(velocity) * 0.01D;
            velocity += acceleration / 20.0D;
            x += velocity / 20.0D;
            assertTrue(x <= target + NavigationMotion.HORIZONTAL_STOP);
        }
        assertTrue(stopped);
        assertEquals(target, x, NavigationMotion.HORIZONTAL_STOP);
    }

    @Test
    void rotatesAndCancelsLateralDriftWhileApproaching() {
        double x = 0.0D;
        double z = 0.0D;
        double vx = 0.0D;
        double vz = 3.0D;
        double heading = 0.0D;
        double actualForce = 0.0D;
        for (int tick = 0; tick < 2400; tick++) {
            double ux = Math.cos(heading);
            double uz = Math.sin(heading);
            var command = NavigationMotion.physical(20 - x, 0, -z, vx, 0, vz, ux, uz, 6, 0.08, 0);
            if (command.stopped()) {
                assertTrue(Math.hypot(20 - x, z) <= NavigationMotion.HORIZONTAL_STOP);
                return;
            }
            double angle = command.yawError();
            if (Math.abs(angle) >= 0.06D) {
                double turn = Math.max(0.15D, Math.min(1.0D, (Math.abs(angle) - 0.06D) / 0.54D));
                heading -= Math.copySign(turn * Math.toRadians(15.0D) / 20.0D, angle);
            }
            actualForce += (command.forward() - actualForce) * (1.0D - Math.exp(-0.5D));
            double surge = vx * ux + vz * uz;
            double sway = vz * ux - vx * uz;
            double surgeAccel = actualForce * 0.08D - surge * Math.abs(surge) * 0.01D;
            double swayAccel = -sway * Math.abs(sway) * 0.05D;
            vx += (surgeAccel * ux - swayAccel * uz) / 20.0D;
            vz += (surgeAccel * uz + swayAccel * ux) / 20.0D;
            x += vx / 20.0D;
            z += vz / 20.0D;
        }
        fail("Did not settle after lateral drift: " + x + ", " + z);
    }

    @Test
    void keepsTurningTheSameWayAcrossBroadside() {
        var first = NavigationMotion.physical(0, 0, 0, -0.01, 0, 0.5, 1, 0, 6, 0.12, 0, 0);
        var next = NavigationMotion.physical(0, 0, 0, 0.01, 0, 0.5, 1, 0, 6, 0.12, 0, first.direction());
        assertTrue(first.yawError() > 0);
        assertTrue(next.yawError() > 0);
        assertEquals(first.direction(), next.direction());
        assertEquals(0.0, next.forward());
    }

    @Test
    void trimmingBallastAtTargetDoesNotStartAnotherTurn() {
        var command = NavigationMotion.physical(0.03, -0.7, -0.04, 0, 0.1, 0, 1, 0, 6, 0.12, 0, 1);
        assertEquals(0.0, command.yawError());
        assertEquals(0.0, command.forward());
        assertTrue(command.vertical() < 0);
        assertFalse(command.stopped());
    }

    @Test
    void brakesResidualDriftInsideArrivalRadiusAndStaysThere() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        ship.holdAt(Vec3.ZERO);
        double x = 0.42D;
        double velocity = 0.12D;
        double acceleration = 0.0D;
        int holdTicks = 0;
        for (int tick = 0; tick < 1800; tick++) {
            ship.autopilotStep(new Vec3(x, 0, 0), new Vec3(x, 0, 0), new Vec3(velocity, 0, 0), FORWARD,
                    0.36D, 1, acceleration, 0, 0);
            double requested = ship.helmForward() * ship.engineThrottle(true) * 0.36D;
            acceleration += (requested - acceleration) * (1.0D - Math.exp(-0.5D));
            velocity += (acceleration - velocity * Math.abs(velocity) * 0.01D) / 20.0D;
            x += velocity / 20.0D;
            assertTrue(Math.abs(x) <= NavigationMotion.HORIZONTAL_STOP);
            holdTicks = ship.navigationMode() == NavigationMode.HOLD ? holdTicks + 1 : 0;
        }
        assertTrue(holdTicks >= 600);
    }

    @Test
    void keepsTheOffCenterCoreOnTheMarkAfterTurning() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        BlockPos target = new BlockPos(-16, 0, -15);
        Vec3 mark = Vec3.atCenterOf(target);
        ship.setAutopilotTarget(target);
        Vec3 center = new Vec3(0, mark.y, 0);
        Vec3 velocity = new Vec3(0.95, 0, 0);
        double heading = 0.0D;
        double yawRate = 0.0D;
        double acceleration = 0.0D;
        int holdTicks = 0;
        for (int tick = 0; tick < 2400; tick++) {
            Vec3 bow = new Vec3(Math.cos(heading), 0, Math.sin(heading));
            Vec3 starboard = new Vec3(-bow.z, 0, bow.x);
            Vec3 core = center.add(bow.scale(-1.68D)).add(starboard.scale(-4.18D));
            ship.autopilotStep(core, center, velocity, bow, 0.36D, 1, acceleration, 0, yawRate);
            double requested = ship.helmForward() * ship.engineThrottle(true) * 0.36D;
            acceleration += (requested - acceleration) * (1.0D - Math.exp(-0.5D));
            double surge = velocity.dot(bow);
            double sway = velocity.dot(starboard);
            velocity = velocity.add(bow.scale((acceleration - 0.01D * surge * Math.abs(surge)) / 20.0D))
                    .subtract(starboard.scale(0.05D * sway * Math.abs(sway) / 20.0D));
            center = center.add(velocity.scale(1.0D / 20.0D));
            double requestedYawRate = ship.helmYaw() * ship.helmYawScale() * Math.toRadians(15.0D);
            yawRate += (requestedYawRate - yawRate) * (1.0D - Math.exp(-0.05D / 1.6D));
            heading -= yawRate / 20.0D;
            if (ship.navigationMode() == NavigationMode.HOLD) {
                assertTrue(core.distanceTo(mark) <= NavigationMotion.HORIZONTAL_STOP);
                if (++holdTicks >= 600) {
                    return;
                }
            } else {
                holdTicks = 0;
            }
        }
        fail("Did not hold the mark with an off-center core");
    }

    @Test
    void arrivedShipRetainsTargetAndCorrectsLaterDrift() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        BlockPos target = new BlockPos(40, -15, 19);
        Vec3 center = Vec3.atCenterOf(target);
        ship.setAutopilotTarget(target);
        for (int i = 0; i < 10; i++) {
            ship.autopilotStep(center, center, Vec3.ZERO, FORWARD, 0.12, 1, 0, 0, 0);
        }
        assertEquals(NavigationMode.HOLD, ship.navigationMode());
        assertEquals(target, ship.autopilotTarget());
        assertFalse(ship.throttled());

        ship.autopilotStep(center.add(-2, -1, 0), center.add(-2, -1, 0), Vec3.ZERO, FORWARD, 0.12, 1, 0, 0, 0);
        assertEquals(NavigationMode.SETTLING, ship.navigationMode());
        assertEquals(target, ship.autopilotTarget());
        assertTrue(ship.engineThrottle(true) > 0);
        assertTrue(ship.verticalInput() > 0);
    }

    @Test
    void lockingWhileMovingBrakesWithoutReportingHold() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        ship.holdAt(Vec3.ZERO);
        ship.autopilotStep(Vec3.ZERO, Vec3.ZERO, new Vec3(6.7 / 3.6, 0, 0), FORWARD, 0.08, 0.7, 0.08, 0, 0);
        assertEquals(NavigationMode.SETTLING, ship.navigationMode());
        assertEquals(-1, ship.helmForward());
        assertEquals(0.7, ship.engineThrottle(true));
        for (int i = 0; i < 20; i++) {
            ship.autopilotStep(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, FORWARD, 0.08, 0.7, 0.08, 0, 0);
        }
        assertEquals(NavigationMode.SETTLING, ship.navigationMode());
        for (int i = 0; i < 9; i++) {
            ship.autopilotStep(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, FORWARD, 0.08, 0.7, 0, 0, 0);
        }
        assertEquals(NavigationMode.SETTLING, ship.navigationMode());
        ship.autopilotStep(Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, FORWARD, 0.08, 0.7, 0, 0, 0);
        assertEquals(NavigationMode.HOLD, ship.navigationMode());
    }

    @Test
    void manualLeaseExpiresEvenWhenAnotherObserverIsStillPresent() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        UUID driver = UUID.randomUUID();
        UUID observer = UUID.randomUUID();
        ship.acceptManualInput(driver, 10, 0.55, -0.25, 0.30, true);
        ship.acceptManualInput(observer, 11, 0, 0, 0, true);
        assertEquals(0.55, ship.engineThrottle(true));
        assertEquals(-0.25, ship.verticalInput());
        assertFalse(ship.expireManualInput(29));
        assertTrue(ship.expireManualInput(30));
        assertFalse(ship.throttled());
        ship.acceptManualInput(observer, 31, 0.4, 0, 0, true);
        assertEquals(0.4, ship.engineThrottle(true));
    }

    @Test
    void helmTakeoverClearsLocalEngineWithoutResumingItOnRelease() {
        ShipState ship = new ShipState(null, new MachineCount(0, 0, 0, 0, 0, 0, 0));
        BlockPos engine = new BlockPos(3, 0, 1);
        UUID pilot = UUID.randomUUID();
        ship.setLocalEngineForce(engine, -50);
        assertFalse(ship.helmHasControl(100));
        assertEquals(-50, ship.localEngineForce(engine));

        ship.acceptManualInput(pilot, 100, 0.25, 0, 0, true);
        assertTrue(ship.helmHasControl(100));
        assertEquals(0, ship.localEngineForce(engine));
        assertTrue(ship.expireManualInput(120));
        assertFalse(ship.helmHasControl(120));
        assertFalse(ship.hasLocalEngineControl());

        ship.setLocalEngineForce(engine, 30);
        ship.setAutopilotTarget(BlockPos.ZERO);
        assertTrue(ship.helmHasControl(121));
        assertFalse(ship.hasLocalEngineControl());
    }
}
