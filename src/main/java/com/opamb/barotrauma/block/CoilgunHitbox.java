package com.opamb.barotrauma.block;

import com.opamb.barotrauma.blockentity.TurretBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Oriented interaction bounds measured from the R9 gun model, in model pixels. */
public final class CoilgunHitbox {
    public static final double MAX_OFFSET = 7.0;
    private static final Vec3 YAW_PIVOT = new Vec3(0, 0, -25.2);
    private static final Vec3 PITCH_PIVOT = new Vec3(0, 38.24, -23.52);
    private static final AABB[] CARRIAGE = {
            new AABB(-19, 9, -49, 19, 17, -1),
            new AABB(-23, 12, -46, -12, 43, -8),
            new AABB(12, 12, -46, 23, 43, -8)
    };
    private static final AABB[] GUN = {
            new AABB(-15.2, 27.5, -55.7, 15.2, 51.8, 7),
            new AABB(-14.4, 30.5, -26.9, -7.5, 54.1, 17.2),
            new AABB(7.5, 30.5, -26.9, 14.4, 54.1, 17.2)
    };
    private static final AABB[] BARREL = {
            new AABB(-6.7, 37.1, -8.4, 6.7, 49.6, 41.2),
            new AABB(-8.3, 37, 40.4, 8.3, 49.6, 48.72)
    };

    private CoilgunHitbox() {}

    /** Position a little below the pitch joint so dry dock and ship use the same entity anchor. */
    public static Vec3 anchor(BlockPos pos, Direction mount) {
        return Vec3.atBottomCenterOf(pos).add(0, mount == Direction.DOWN ? -1 : 2, 0);
    }

    // R9 fire_single: full travel is 7.2 model pixels, then a held stroke and eased return.
    public static double recoilPixels(double ticks) {
        if (ticks < 0 || ticks >= 23.334) return 0;
        if (ticks < 0.834) return 7.2 * ticks / 0.834;
        double t = Math.max(0, (ticks - 3.334) / 20.0);
        return 7.2 * (1 - t * t * (3 - 2 * t));
    }

    @Nullable
    public static Vec3 clip(BlockPos pos, Direction mount, float yaw, float pitch, double recoil,
                            UnaryOperator<Vec3> toWorld, Vec3 start, Vec3 end, double padding) {
        Pose pose = pose(pos, mount, yaw, pitch, recoil, toWorld);
        double hit = pose.carriage.firstHit(CARRIAGE, start, end, 0, padding);
        hit = Math.min(hit, pose.barrel.firstHit(GUN, start, end, 0, padding));
        hit = Math.min(hit, pose.barrel.firstHit(BARREL, start, end, recoil, padding));
        return hit <= 1 ? start.lerp(end, hit) : null;
    }

    public static Pose pose(BlockPos pos, Direction mount, float yaw, float pitch, double recoil,
                            UnaryOperator<Vec3> toWorld) {
        int sign = mount == Direction.DOWN ? -1 : 1;
        Vec3 deck = Vec3.atBottomCenterOf(pos).add(0, sign < 0 ? 1 : 0, 0);
        Vec3 flat = TurretBlockEntity.localLookVector(yaw, 0);
        Vec3 right = new Vec3(flat.z, 0, -flat.x).scale(sign);
        Vec3 vertical = new Vec3(0, sign, 0);
        Vec3 hinge = deck.add(vertical.scale(PITCH_PIVOT.y / 16))
                .add(flat.scale((PITCH_PIVOT.z - YAW_PIVOT.z) / 16));
        double angle = Math.toRadians(pitch);
        Vec3 up = flat.scale(Math.sin(angle)).add(0, Math.cos(angle), 0).scale(sign);
        Vec3 forward = TurretBlockEntity.localLookVector(yaw, pitch);
        Frame carriage = Frame.inWorld(toWorld, deck, right, vertical, flat, YAW_PIVOT);
        Frame barrel = Frame.inWorld(toWorld, hinge, right, up, forward, PITCH_PIVOT);
        return new Pose(carriage, barrel, recoil);
    }

    public record Pose(Frame carriage, Frame barrel, double recoil) {
        public List<VoxelShape> collisionShapes() {
            List<VoxelShape> shapes = new ArrayList<>(CARRIAGE.length + GUN.length + BARREL.length);
            for (AABB box : CARRIAGE) shapes.add(carriage.voxelize(box));
            for (AABB box : GUN) shapes.add(barrel.voxelize(box));
            for (AABB box : BARREL) shapes.add(barrel.voxelize(box.move(0, 0, -recoil)));
            return shapes;
        }

        /** 近似相等判断：吸收物理船微幅抖动，避免每 tick 重建 8 个体素碰撞箱。 */
        public boolean approxEquals(@Nullable Pose other) {
            if (other == null) return false;
            return Math.abs(recoil - other.recoil) < 0.25D
                    && carriage.approxEquals(other.carriage)
                    && barrel.approxEquals(other.barrel);
        }

        /** 整门炮全部部件的世界空间粗包围盒，用于碰撞查询 O(1) 预筛。 */
        public AABB bounds() {
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
            for (AABB box : CARRIAGE) {
                AABB b = carriage.worldAabb(box);
                minX = Math.min(minX, b.minX); minY = Math.min(minY, b.minY); minZ = Math.min(minZ, b.minZ);
                maxX = Math.max(maxX, b.maxX); maxY = Math.max(maxY, b.maxY); maxZ = Math.max(maxZ, b.maxZ);
            }
            for (AABB box : GUN) {
                AABB b = barrel.worldAabb(box);
                minX = Math.min(minX, b.minX); minY = Math.min(minY, b.minY); minZ = Math.min(minZ, b.minZ);
                maxX = Math.max(maxX, b.maxX); maxY = Math.max(maxY, b.maxY); maxZ = Math.max(maxZ, b.maxZ);
            }
            for (AABB box : BARREL) {
                AABB b = barrel.worldAabb(box.move(0, 0, -recoil));
                minX = Math.min(minX, b.minX); minY = Math.min(minY, b.minY); minZ = Math.min(minZ, b.minZ);
                maxX = Math.max(maxX, b.maxX); maxY = Math.max(maxY, b.maxY); maxZ = Math.max(maxZ, b.maxZ);
            }
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }

    private static final class CollisionShape extends ArrayVoxelShape {
        CollisionShape(BitSetDiscreteVoxelShape voxels, double[] xs, double[] ys, double[] zs) {
            super(voxels, xs, ys, zs);
        }
    }

    private record Frame(Vec3 origin, Vec3 right, Vec3 up, Vec3 forward, Vec3 pivot) {
        static Frame inWorld(UnaryOperator<Vec3> transform, Vec3 origin,
                             Vec3 right, Vec3 up, Vec3 forward, Vec3 pivot) {
            Vec3 world = transform.apply(origin);
            return new Frame(world, transform.apply(origin.add(right)).subtract(world),
                    transform.apply(origin.add(up)).subtract(world),
                    transform.apply(origin.add(forward)).subtract(world), pivot);
        }

        private Vec3 toWorld(Vec3 model) {
            Vec3 delta = model.subtract(pivot).scale(1.0 / 16);
            return origin.add(right.scale(delta.x)).add(up.scale(delta.y)).add(forward.scale(delta.z));
        }

        boolean approxEquals(Frame other) {
            return origin.distanceToSqr(other.origin) < 4.0E-4D
                    && right.distanceToSqr(other.right) < 1.0E-4D
                    && up.distanceToSqr(other.up) < 1.0E-4D
                    && forward.distanceToSqr(other.forward) < 1.0E-4D;
        }

        AABB worldAabb(AABB box) {
            Vec3 center = toWorld(box.getCenter());
            Vec3 halfX = right.scale(box.getXsize() / 32);
            Vec3 halfY = up.scale(box.getYsize() / 32);
            Vec3 halfZ = forward.scale(box.getZsize() / 32);
            double rx = Math.abs(halfX.x) + Math.abs(halfY.x) + Math.abs(halfZ.x);
            double ry = Math.abs(halfX.y) + Math.abs(halfY.y) + Math.abs(halfZ.y);
            double rz = Math.abs(halfX.z) + Math.abs(halfY.z) + Math.abs(halfZ.z);
            return new AABB(center.x - rx, center.y - ry, center.z - rz,
                    center.x + rx, center.y + ry, center.z + rz);
        }

        private static boolean isAxisAligned(Vec3 v) {
            int nonZero = (Math.abs(v.x) > 1.0E-5D ? 1 : 0)
                    + (Math.abs(v.y) > 1.0E-5D ? 1 : 0)
                    + (Math.abs(v.z) > 1.0E-5D ? 1 : 0);
            return nonZero <= 1;
        }

        VoxelShape voxelize(AABB box) {
            Vec3 center = toWorld(box.getCenter());
            Vec3 halfX = right.scale(box.getXsize() / 32);
            Vec3 halfY = up.scale(box.getYsize() / 32);
            Vec3 halfZ = forward.scale(box.getZsize() / 32);
            double rx = Math.abs(halfX.x) + Math.abs(halfY.x) + Math.abs(halfZ.x);
            double ry = Math.abs(halfX.y) + Math.abs(halfY.y) + Math.abs(halfZ.y);
            double rz = Math.abs(halfX.z) + Math.abs(halfY.z) + Math.abs(halfZ.z);
            // 轴对齐姿态直接生成单 AABB VoxelShape（O(1) 零体素扫描）。
            if (isAxisAligned(right) && isAxisAligned(up) && isAxisAligned(forward)) {
                return net.minecraft.world.phys.shapes.Shapes.create(
                        center.x - rx, center.y - ry, center.z - rz,
                        center.x + rx, center.y + ry, center.z + rz);
            }
            double[] xs = grid(center.x, rx);
            double[] ys = grid(center.y, ry);
            double[] zs = grid(center.z, rz);
            int nx = xs.length - 1;
            int ny = ys.length - 1;
            int nz = zs.length - 1;
            BitSetDiscreteVoxelShape voxels = new BitSetDiscreteVoxelShape(nx, ny, nz);
            double scaleX = 16 / right.lengthSqr();
            double scaleY = 16 / up.lengthSqr();
            double scaleZ = 16 / forward.lengthSqr();
            double rxx = right.x * scaleX, rxy = right.y * scaleX, rxz = right.z * scaleX;
            double ux = up.x * scaleY, uy = up.y * scaleY, uz = up.z * scaleY;
            double fx = forward.x * scaleZ, fy = forward.y * scaleZ, fz = forward.z * scaleZ;
            double minMx = box.minX, maxMx = box.maxX;
            double minMy = box.minY, maxMy = box.maxY;
            double minMz = box.minZ, maxMz = box.maxZ;
            double px = pivot.x, py = pivot.y, pz = pivot.z;
            double ox = origin.x, oy = origin.y, oz = origin.z;
            double[] zMid = new double[nz];
            for (int z = 0; z < nz; z++) zMid[z] = midpoint(zs, z) - oz;
            for (int x = 0; x < nx; x++) {
                double dx = midpoint(xs, x) - ox;
                double baseMx = px + dx * rxx;
                double baseMy = py + dx * ux;
                double baseMz = pz + dx * fx;
                for (int y = 0; y < ny; y++) {
                    double dy = midpoint(ys, y) - oy;
                    double xyMx = baseMx + dy * rxy;
                    double xyMy = baseMy + dy * uy;
                    double xyMz = baseMz + dy * fy;
                    for (int z = 0; z < nz; z++) {
                        double dz = zMid[z];
                        double mx = xyMx + dz * rxz;
                        if (mx < minMx || mx >= maxMx) continue;
                        double my = xyMy + dz * uz;
                        if (my < minMy || my >= maxMy) continue;
                        double mz = xyMz + dz * fz;
                        if (mz >= minMz && mz < maxMz) voxels.fill(x, y, z);
                    }
                }
            }
            return new CollisionShape(voxels, xs, ys, zs);
        }

        private static double[] grid(double center, double radius) {
            // 1/8 格体素分辨率：较 1/16 格减少 8 倍体素遍历，仍足够精确覆盖玩家/实体碰撞与单测采样。
            int steps = Math.max(1, (int) Math.ceil(radius * 8));
            double[] values = new double[steps + 1];
            for (int i = 0; i <= steps; i++) values[i] = center - radius + 2 * radius * i / steps;
            return values;
        }

        private static double midpoint(double[] row, int index) {
            return (row[index] + row[index + 1]) * 0.5;
        }

        Vec3 toModel(Vec3 world) {
            Vec3 offset = world.subtract(origin);
            return pivot.add(project(offset, right), project(offset, up), project(offset, forward));
        }

        private static double project(Vec3 offset, Vec3 axis) {
            return 16 * offset.dot(axis) / axis.lengthSqr();
        }

        double firstHit(AABB[] boxes, Vec3 start, Vec3 end, double recoil, double padding) {
            Vec3 from = toModel(start).add(0, 0, recoil);
            Vec3 to = toModel(end).add(0, 0, recoil);
            double best = Double.POSITIVE_INFINITY;
            for (AABB bounds : boxes) {
                AABB box = padding == 0 ? bounds : bounds.inflate(padding * 16);
                if (box.contains(from)) return 0;
                Vec3 hit = box.clip(from, to).orElse(null);
                if (hit != null) best = Math.min(best, from.distanceToSqr(hit));
            }
            return Math.sqrt(best / from.distanceToSqr(to));
        }
    }
}
