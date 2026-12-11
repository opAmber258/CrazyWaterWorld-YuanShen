package com.opamb.barotrauma.psychosis;

/** 余光黑影的纯几何与“直视 0.15 秒后消散”判定。 */
public final class PeripheralShadowMath {
    public static final double MIN_OFFSET_DEGREES = 38.0;
    public static final double MAX_OFFSET_DEGREES = 68.0;
    public static final double DIRECT_LOOK_DEGREES = 18.0;
    public static final int DEFAULT_VANISH_TICKS = 3;

    private PeripheralShadowMath() {
    }

    public static double clampOffset(double degrees) {
        return Double.isFinite(degrees)
                ? Math.max(MIN_OFFSET_DEGREES, Math.min(MAX_OFFSET_DEGREES, degrees))
                : MIN_OFFSET_DEGREES;
    }

    public static double angleBetween(double ax, double ay, double az,
                                      double bx, double by, double bz) {
        double aLength = Math.sqrt(ax * ax + ay * ay + az * az);
        double bLength = Math.sqrt(bx * bx + by * by + bz * bz);
        if (aLength < 1.0E-8 || bLength < 1.0E-8) {
            return 180.0;
        }
        double dot = (ax * bx + ay * by + az * bz) / (aLength * bLength);
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
    }

    public static boolean isDirectLook(double angleDegrees) {
        return angleDegrees < DIRECT_LOOK_DEGREES;
    }

    public static int advanceLookTicks(int currentTicks, double angleDegrees) {
        return isDirectLook(angleDegrees) ? currentTicks + 1 : 0;
    }

    public static boolean shouldVanish(int consecutiveLookTicks) {
        return consecutiveLookTicks >= DEFAULT_VANISH_TICKS;
    }
}
