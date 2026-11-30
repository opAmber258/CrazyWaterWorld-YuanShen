package com.opamb.barotrauma.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Additional head and tail rotation in the same local axes as the body. */
public record HammerheadBend(Angles head, Angles tail, Angles tip, Stroke stroke) {
    public static final HammerheadBend STRAIGHT = new HammerheadBend(Angles.ZERO, Angles.ZERO, Angles.ZERO, Stroke.REST);

    // Model pivots converted from Bedrock pixels to blocks relative to the body axis.
    private static final double HEAD_Z = 34.692 / 16;
    private static final double TAIL_X = -0.6195 / 16;
    private static final double TAIL_Y = (29.8599 - 33.453) / 16;
    private static final double TAIL_Z = -31.828 / 16;
    private static final double TIP_X = -2.2302 / 16;
    private static final double TIP_Y = (26.2668 - 33.453) / 16;
    private static final double TIP_Z = -81.3932 / 16;

    HammerheadBend steer(float yawStep, float pitchStep) {
        Angles direction = new Angles(yawStep, pitchStep);
        return new HammerheadBend(head.lerp(direction.scaled(1.65F, 10, 9), 0.72F),
                tail.lerp(direction.scaled(-1.85F, 15, 10), 0.42F),
                tip.lerp(tail.scaled(0.80F, 12, 8), 0.32F), stroke);
    }

    static HammerheadBend dying(float pitch) {
        return new HammerheadBend(new Angles(0, pitch), new Angles(0, -pitch),
                new Angles(0, -0.65F * pitch), Stroke.REST);
    }

    HammerheadBend lerp(HammerheadBend next, float partialTick) {
        return new HammerheadBend(head.lerp(next.head, partialTick), tail.lerp(next.tail, partialTick),
                tip.lerp(next.tip, partialTick), stroke.lerp(next.stroke, partialTick));
    }

    int pack() {
        return head.pack() | (tail.pack() << 10) | (tip.pack() << 20);
    }

    static HammerheadBend unpack(int packed, Stroke stroke) {
        return new HammerheadBend(Angles.unpack(packed), Angles.unpack(packed >>> 10),
                Angles.unpack(packed >>> 20), stroke);
    }

    double sweepDistance(HammerheadBend next) {
        return 4 * head.distance(next.head) + 11 * tail.distance(next.tail) + 8 * tip.distance(next.tip)
                + Math.toRadians(12 * Math.abs(stroke.first - next.stroke.first)
                + 10 * Math.abs(stroke.middle - next.stroke.middle) + 8 * Math.abs(stroke.last - next.stroke.last));
    }

    Matrix4d atHead(Matrix4d pose) { return head.rotateAround(pose, 0, 0, HEAD_Z); }
    Matrix4d atFirst(Matrix4d pose) {
        return new Angles(stroke.first, 0).rotateAround(pose, 0, (32.7096 - 33.453) / 16, -3.0291 / 16);
    }
    Matrix4d atTail(Matrix4d pose) {
        return new Angles(tail.yaw + middleStroke(), tail.pitch).rotateAround(atFirst(pose), TAIL_X, TAIL_Y, TAIL_Z);
    }
    Matrix4d atTip(Matrix4d tailPose) { return new Angles(tip.yaw + lastStroke(), tip.pitch).rotateAround(tailPose, TIP_X, TIP_Y, TIP_Z); }

    Vec3 headPoint(Vec3 point) {
        return transform(atHead(new Matrix4d()), point);
    }

    public Vec3 tailPoint(Vec3 point) {
        Matrix4d pose = atTail(new Matrix4d());
        return transform(point.z < TIP_Z ? atTip(pose) : pose, point);
    }

    private static Vec3 transform(Matrix4d pose, Vec3 point) {
        Vector3d transformed = pose.transformPosition(new Vector3d(point.x, point.y, point.z));
        return new Vec3(transformed.x, transformed.y, transformed.z);
    }

    // Steering and tail beats share the original ragdoll joint limits.
    public float middleStroke() { return Mth.clamp(tail.yaw + stroke.middle, -30, 30) - tail.yaw; }
    public float lastStroke() { return Mth.clamp(tip.yaw + stroke.last, -45, 45) - tip.yaw; }

    HammerheadBend withStroke(Stroke value) { return new HammerheadBend(head, tail, tip, value); }

    public record Stroke(float first, float middle, float last) {
        static final Stroke REST = new Stroke(0, 0, 0);
        static Stroke sample(double phase, boolean fast) {
            return new Stroke((float) Math.sin(phase) * (fast ? 15 : 6),
                    (float) Math.sin(phase - 1.05) * (fast ? 23 : 9),
                    (float) Math.sin(phase - 2.10) * (fast ? 38 : 14));
        }
        Stroke lerp(Stroke next, float t) {
            return new Stroke(Mth.lerp(t, first, next.first), Mth.lerp(t, middle, next.middle),
                    Mth.lerp(t, last, next.last));
        }
        int pack() { return (Math.round(first) & 255) | ((Math.round(middle) & 255) << 8)
                | ((Math.round(last) & 255) << 16); }
        static Stroke unpack(int value) { return new Stroke((byte) value, (byte) (value >> 8), (byte) (value >> 16)); }
    }

    public record Angles(float yaw, float pitch) {
        private static final Angles ZERO = new Angles(0, 0);

        Angles lerp(Angles next, float amount) {
            return new Angles(Mth.lerp(amount, yaw, next.yaw), Mth.lerp(amount, pitch, next.pitch));
        }

        Angles scaled(float amount, float maxYaw, float maxPitch) {
            return new Angles(Mth.clamp(yaw * amount, -maxYaw, maxYaw),
                    Mth.clamp(pitch * amount, -maxPitch, maxPitch));
        }

        int pack() {
            return (Math.round(yaw) & 31) | ((Math.round(pitch) & 31) << 5);
        }

        static Angles unpack(int packed) {
            // Treat each five-bit field as a signed angle in degrees.
            return new Angles((packed << 27) >> 27, (packed << 22) >> 27);
        }

        double distance(Angles next) {
            return Math.toRadians(Math.hypot(next.yaw - yaw, next.pitch - pitch));
        }

        Matrix4d rotateAround(Matrix4d pose, double x, double y, double z) {
            return new Matrix4d(pose).translate(x, y, z)
                    .rotateY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).translate(-x, -y, -z);
        }
    }
}
