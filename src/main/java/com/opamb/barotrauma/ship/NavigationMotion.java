package com.opamb.barotrauma.ship;

/** Desired velocities and braking for a local navigation target. */
final class NavigationMotion {
    private NavigationMotion() {}

    static final double HORIZONTAL_STOP = 0.65D;
    static final double VERTICAL_STOP = 0.45D;
    private static final double HORIZONTAL_SETTLED_SPEED = 0.15D;
    private static final double DIRECTION_SWITCH = Math.sin(Math.toRadians(15.0D));
    private static final double VERTICAL_SETTLED_SPEED = 0.08D;
    private static final double ENGINE_RESPONSE = 0.35D;
    private static final double HOLD_LOOKAHEAD_SECONDS = 10.0D;
    private static final double HOLD_FULL_COMMAND_METERS = 5.0D;

    static double desiredSpeed(double error, double cap, double acceleration, double deadZone) {
        return desiredSpeed(error, cap, acceleration, deadZone, 0.0D);
    }

    private static double desiredSpeed(double error, double cap, double acceleration, double deadZone,
                                       double responseSeconds) {
        double distance = Math.max(0.0D, Math.abs(error) - deadZone);
        // Invert d = v * responseSeconds + v² / (2a) to get the approach speed.
        double response = acceleration * responseSeconds;
        double safeSpeed = Math.sqrt(response * response + 2.0D * acceleration * distance) - response;
        double speed = Math.min(cap, Math.min(distance * 0.8D, safeSpeed));
        return Math.copySign(speed, error);
    }

    static double thrust(double desired, double measured, double gain) {
        double error = desired - measured;
        return Math.abs(error) < 0.04D ? 0.0D : Math.max(-1.0D, Math.min(1.0D, error * gain));
    }

    /** Includes forward and reverse overspeed, including when the destination is already under the boat. */
    static PhysicalCommand physical(double dx, double dy, double dz, double vx, double vy, double vz,
                                    double forwardX, double forwardZ, double horizontalCap,
                                    double brakeAcceleration, double verticalAcceleration) {
        return physical(dx, dy, dz, vx, vy, vz, forwardX, forwardZ, horizontalCap,
                brakeAcceleration, verticalAcceleration, 0);
    }

    static PhysicalCommand physical(double dx, double dy, double dz, double vx, double vy, double vz,
                                    double forwardX, double forwardZ, double horizontalCap,
                                    double brakeAcceleration, double verticalAcceleration, int previousDirection) {
        double horizontal = Math.hypot(dx, dz);
        double speed = Math.hypot(vx, vz);
        // Original Steering uses 10 s of projected movement and a 500 cm full-command radius.
        double projectedY = dy - vy * HOLD_LOOKAHEAD_SECONDS;
        double projectedHorizontal = Math.hypot(dx - vx * HOLD_LOOKAHEAD_SECONDS,
                dz - vz * HOLD_LOOKAHEAD_SECONDS);
        double vertical = projectedY / Math.max(HOLD_FULL_COMMAND_METERS,
                Math.hypot(projectedHorizontal, projectedY));
        if (horizontal <= HORIZONTAL_STOP && speed <= HORIZONTAL_SETTLED_SPEED) {
            boolean stopped = Math.abs(dy) <= VERTICAL_STOP && Math.abs(vy) <= VERTICAL_SETTLED_SPEED
                    && Math.abs(verticalAcceleration) <= 0.06D;
            return new PhysicalCommand(0.0D, 0.0D, stopped ? 0.0D : vertical, stopped, previousDirection);
        }

        double distance = Math.max(0.0D, horizontal - HORIZONTAL_STOP * 0.5D);
        double stoppingDistance = speed * ENGINE_RESPONSE
                + speed * speed / (2.0D * Math.max(1.0E-6D, brakeAcceleration));
        boolean moving = speed > HORIZONTAL_SETTLED_SPEED;
        boolean brake = horizontal <= HORIZONTAL_STOP * 0.5D || moving && vx * dx + vz * dz > 0.0D
                && distance <= stoppingDistance;
        double desired = brake ? 0.0D : desiredSpeed(horizontal, horizontalCap,
                brakeAcceleration * 0.7D, HORIZONTAL_STOP * 0.5D, ENGINE_RESPONSE);
        // Steer toward the needed change in velocity. The stern can brake without turning the boat
        // around, and a sideways drift needs a different heading than the bearing to the target.
        double scale = desired / Math.max(1.0E-6D, horizontal);
        double correctionX = dx * scale - vx;
        double correctionZ = dz * scale - vz;
        double correction = Math.hypot(correctionX, correctionZ);
        if (brakeAcceleration <= 0.0D || correction < 0.04D) {
            return new PhysicalCommand(0.0D, 0.0D, vertical, false, previousDirection);
        }
        double along = correctionX * forwardX + correctionZ * forwardZ;
        double across = forwardZ * correctionX - forwardX * correctionZ;
        // Keep the same turn near broadside. Tiny changes in the correction vector
        // must not alternate between turning the bow and turning the stern.
        int direction = previousDirection;
        if (direction == 0 || along * direction < -DIRECTION_SWITCH * correction) {
            direction = along < 0.0D ? -1 : 1;
        }
        double yaw = Math.atan2(across * direction, along * direction);
        double alignment = Math.max(0.0D, along * direction / correction);
        double forward = thrust(0.0D, -along, 1.0D / Math.max(0.18D, brakeAcceleration)) * alignment;
        return new PhysicalCommand(forward, yaw, vertical, false, direction);
    }

    record PhysicalCommand(double forward, double yawError, double vertical, boolean stopped, int direction) {}
}
