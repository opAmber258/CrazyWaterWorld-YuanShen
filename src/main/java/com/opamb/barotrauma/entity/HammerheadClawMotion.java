package com.opamb.barotrauma.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Damped, limited arm and claw joints driven by motion of the thorax. */
final class HammerheadClawMotion {
    private static final int SUBSTEPS = 3;
    private final Limb[] limbs = {new Limb(), new Limb(), new Limb(), new Limb()};
    private Vec3 previousVelocity = Vec3.ZERO;

    void step(Vec3 velocity, Vec3 forward, Vec3 side, float yawChange, float pitchChange, double impact) {
        Vec3 acceleration = velocity.subtract(previousVelocity);
        previousVelocity = velocity;
        double fore = impact > 0 ? Math.min(acceleration.dot(forward), -impact) : acceleration.dot(forward);
        double lateral = acceleration.dot(side);
        for (int i = 0; i < limbs.length; i++) {
            double handedness = (i % 2 == 0) ? 1 : -1;
            double leverage = i < 2 ? 1 : 0.83;
            Limb limb = limbs[i];
            double yawLoad = leverage * (-yawChange * 2.2 - lateral * 30 - handedness * fore * 36);
            double pitchLoad = leverage * (-pitchChange * 2.5 - acceleration.y * 28 + fore * 12);
            for (int substep = 0; substep < SUBSTEPS; substep++) {
                limb.yaw.step(yawLoad, 30, 46);
                limb.pitch.step(pitchLoad, 18, 28);
            }
        }
    }

    int packed(int index) {
        Limb limb = limbs[index];
        return pack(limb.yaw.arm) | pack(limb.pitch.arm) << 8
                | pack(limb.yaw.claw) << 16 | pack(limb.pitch.claw) << 24;
    }

    private static int pack(double angle) {
        return (int) Math.round(angle * 2) & 0xff;
    }

    private static final class Limb {
        final Axis yaw = new Axis();
        final Axis pitch = new Axis();
    }

    private static final class Axis {
        double arm;
        double claw;
        double armSpeed;
        double clawSpeed;

        void step(double load, double armLimit, double clawLimit) {
            // Torso acceleration loads the root. The outer segment is also
            // dragged by the arm, with a weaker restoring spring at its hinge.
            armSpeed = (armSpeed + (load - 0.65 * arm) / SUBSTEPS) * 0.76;
            clawSpeed = (clawSpeed + (0.38 * load - 1.8 * armSpeed - 0.40 * claw) / SUBSTEPS) * 0.81;
            double nextArm = arm + armSpeed / SUBSTEPS;
            double nextClaw = claw + clawSpeed / SUBSTEPS;
            arm = Mth.clamp(nextArm, -armLimit, armLimit);
            claw = Mth.clamp(nextClaw, -clawLimit, clawLimit);
            if (arm != nextArm) armSpeed = 0;
            if (claw != nextClaw) clawSpeed = 0;
        }
    }
}
