package com.opamb.barotrauma.entity;

import com.opamb.barotrauma.ship.vs.VsBridge;
import com.opamb.barotrauma.ship.vs.VsSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Intersectiond;
import org.joml.Matrix4d;
import org.joml.Vector3d;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Solid clearance for the rendered body, independent of the multipart damage hitboxes. */
final class HammerheadCollision {
    // Allow for the transform order of the steering joints below authored bones.
    private static final double TIP_BEND_MARGIN = 0.09;
    // Bounds in blocks relative to the renderer's rotation axis. Measured over the rest
    // pose and both swim loops. Separate the fins and hooks from the centerline.
    private static final AABB[] BODY = {
            new AABB(-1.79, -1.43, 2.05, 1.73, 1.14, 5.17), // hammer
            new AABB(-1.75, -1.32, -1.05, 1.75, 1.57, 3.32), // thorax
            new AABB(-1.15, -1.30, -5.53, 1.15, 1.55, -2.55),
            new AABB(-1.11, -1.18, -7.28, 1.36, 0.34, -4.88).inflate(TIP_BEND_MARGIN),
            new AABB(-2.20, -1.36, -12.18, 3.54, 1.34, -6.25).inflate(TIP_BEND_MARGIN), // tail fan
            new AABB(-1.27, -2.51, -9.26, 2.11, -0.23, -6.90).inflate(TIP_BEND_MARGIN),
            new AABB(-1.36, -2.92, -4.45, 0.14, -0.24, -2.05), // small fin
            new AABB(0.23, -1.81, -3.89, 1.97, -0.33, -0.98), // large fin
            new AABB(-2.97, 0.10, -0.71, -0.36, 1.76, 2.51),
            new AABB(-3.28, 0.35, -4.27, -1.87, 3.17, -0.05),
            new AABB(0.38, 0.19, -1.07, 2.89, 1.66, 2.31),
            new AABB(1.88, 0.35, -4.81, 3.35, 1.60, -0.44),
            new AABB(-3.08, -1.91, -2.00, -0.44, -0.34, 1.48),
            new AABB(-3.33, -3.66, -5.39, -1.70, -0.66, -1.31),
            new AABB(0.45, -1.91, -2.15, 2.86, -0.41, 1.24),
            new AABB(1.89, -2.23, -5.87, 3.20, -0.85, -1.57),
            new AABB(-0.95, -0.48, -7.60, 1.54, 1.09, -5.78).inflate(TIP_BEND_MARGIN), // upper caudal fin root
            new AABB(-1.75, -1.32, -2.75, 1.75, 1.57, -1.04) // first tail segment
    };
    private static final Vector3d WORLD_X = new Vector3d(1, 0, 0);
    private static final Vector3d WORLD_Y = new Vector3d(0, 1, 0);
    private static final Vector3d WORLD_Z = new Vector3d(0, 0, 1);

    private final ServerLevel level;
    private final HammerheadEntity mob;
    private final List<Matrix4d> worldToShip;

    HammerheadCollision(ServerLevel level, HammerheadEntity mob, Vec3 center, double planningDistance) {
        this.level = level;
        this.mob = mob;
        // The tail can sweep over 12 blocks from the pivot. Collect nearby ship
        // transforms once so all substeps see the same hull positions.
        worldToShip = VsSupport.available()
                ? VsBridge.collisionSpaces(level, new AABB(center, center).inflate(15 + planningDistance)) : List.of();
    }

    boolean clear(Vec3 center, float yaw, float pitch, HammerheadBend bend, Set<Contact> allowed) {
        return scan(center, yaw, pitch, bend, allowed, null);
    }

    Set<Contact> contacts(Vec3 center, float yaw, float pitch, HammerheadBend bend) {
        Set<Contact> contacts = new HashSet<>();
        scan(center, yaw, pitch, bend, Set.of(), contacts);
        return contacts;
    }

    boolean corpseClear(Vec3 center, float yaw, float pitch, float roll, HammerheadBend bend,
                        Set<Contact> allowed) {
        return scan(center, yaw, pitch, roll, bend, allowed, null);
    }

    Set<Contact> corpseContacts(Vec3 center, float yaw, float pitch, float roll, HammerheadBend bend) {
        Set<Contact> contacts = new HashSet<>();
        scan(center, yaw, pitch, roll, bend, Set.of(), contacts);
        return contacts;
    }

    record RamSweep(double distance, BlockHitResult hit) { }

    RamSweep sweepRam(Vec3 center, Vec3 heading, double travel, float yaw, float pitch,
                      HammerheadBend bend, Predicate<BlockPos> canStrike) {
        int steps = Math.max(1, (int) Math.ceil(travel / 0.15));
        double clearDistance = 0;
        for (int i = 1; i <= steps; i++) {
            double distance = travel * i / steps;
            Vec3 point = center.add(heading.scale(distance));
            if (!HammerheadEntity.canSwimAt(level, point)) return new RamSweep(clearDistance, null);
            if (clear(point, yaw, pitch, bend, Set.of())) {
                clearDistance = distance;
                continue;
            }
            BlockHitResult hit = contacts(point, yaw, pitch, bend).stream()
                    .filter(contact -> contact.bodyPart == 0)
                    .sorted(Comparator.comparingDouble((Contact contact) -> ramOffsetSquared(contact, point, heading))
                            .thenComparingLong(contact -> BlockPos.containing(contact.block.getCenter()).asLong()))
                    .map(contact -> contactHit(contact, heading))
                    .filter(contact -> contact != null && canStrike.test(contact.getBlockPos()))
                    .findFirst()
                    .orElse(null);
            // Close the last substep without putting the head inside the solid.
            for (int refine = 0; refine < 4; refine++) {
                double midpoint = (clearDistance + distance) / 2;
                if (clear(center.add(heading.scale(midpoint)), yaw, pitch, bend, Set.of())) {
                    clearDistance = midpoint;
                } else {
                    distance = midpoint;
                }
            }
            return new RamSweep(clearDistance, hit);
        }
        return new RamSweep(clearDistance, null);
    }

    private double ramOffsetSquared(Contact contact, Vec3 point, Vec3 heading) {
        Vector3d origin = new Vector3d(point.x, point.y, point.z);
        Vector3d direction = new Vector3d(heading.x, heading.y, heading.z);
        if (contact.space >= 0) {
            Matrix4d transform = worldToShip.get(contact.space);
            transform.transformPosition(origin);
            transform.transformDirection(direction);
        }
        direction.normalize();
        Vec3 center = contact.block.getCenter();
        Vector3d offset = new Vector3d(center.x, center.y, center.z).sub(origin);
        return offset.cross(direction).lengthSquared();
    }

    private BlockHitResult contactHit(Contact contact, Vec3 heading) {
        AABB shape = contact.block;
        Vec3 center = shape.getCenter();
        BlockPos cell = BlockPos.containing(center);
        Vector3d local = new Vector3d(heading.x, heading.y, heading.z);
        if (contact.space >= 0) worldToShip.get(contact.space).transformDirection(local);
        local.normalize();
        Vec3 offset = new Vec3(local.x, local.y, local.z).scale(2);
        return AABB.clip(List.of(shape.move(-cell.getX(), -cell.getY(), -cell.getZ())),
                center.subtract(offset), center.add(offset), cell);
    }

    private boolean scan(Vec3 center, float yaw, float pitch, HammerheadBend bend,
                         Set<Contact> allowed, Set<Contact> found) {
        return scan(center, yaw, pitch, 0, bend, allowed, found);
    }

    private boolean scan(Vec3 center, float yaw, float pitch, float roll, HammerheadBend bend,
                         Set<Contact> allowed, Set<Contact> found) {
        Matrix4d pose = new Matrix4d().translation(center.x, center.y, center.z)
                .rotateY(Math.toRadians(-yaw)).rotateX(Math.toRadians(pitch)).rotateZ(Math.toRadians(roll));
        if (!scan(pose, bend, -1, allowed, found)) return false;
        for (int i = 0; i < worldToShip.size(); i++) {
            if (!scan(worldToShip.get(i).mul(pose, new Matrix4d()), bend, i, allowed, found)) return false;
        }
        return true;
    }

    private boolean scan(Matrix4d pose, HammerheadBend bend, int space, Set<Contact> allowed, Set<Contact> found) {
        // 整身粗筛：如果覆盖整条锤头鲨（含弯曲摆动余量）的所有区块段均为纯空气，直接 O(1) 放行。
        double sx = Math.sqrt(pose.m00() * pose.m00() + pose.m01() * pose.m01() + pose.m02() * pose.m02());
        double sy = Math.sqrt(pose.m10() * pose.m10() + pose.m11() * pose.m11() + pose.m12() * pose.m12());
        double sz = Math.sqrt(pose.m20() * pose.m20() + pose.m21() * pose.m21() + pose.m22() * pose.m22());
        double boundRadius = 14.5D * Math.max(sx, Math.max(sy, sz));
        double px = pose.m30();
        double py = pose.m31();
        double pz = pose.m32();
        if (allSectionsAir(px - boundRadius, py - boundRadius, pz - boundRadius,
                px + boundRadius, py + boundRadius, pz + boundRadius)) {
            return true;
        }
        Frame body = new Frame(pose);
        Frame head = new Frame(bend.atHead(pose));
        Frame first = new Frame(bend.atFirst(pose));
        Frame tail = new Frame(bend.atTail(pose));
        Frame tip = new Frame(bend.atTip(tail.pose));
        Vector3d center = new Vector3d();
        Vector3d half = new Vector3d();
        Vector3d blockCenter = new Vector3d();
        Vector3d blockHalf = new Vector3d();
        for (int i = 0; i < BODY.length; i++) {
            Frame frame = switch (i) {
                case 0 -> head;
                case 2 -> tail;
                case 6, 17 -> first;
                case 3, 4, 5, 16 -> tip;
                default -> body;
            };
            AABB part = BODY[i];
            center.set((part.minX + part.maxX) * 0.5D, (part.minY + part.maxY) * 0.5D, (part.minZ + part.maxZ) * 0.5D);
            frame.pose.transformPosition(center);
            half.set(part.getXsize() * frame.sx * 0.5D,
                    part.getYsize() * frame.sy * 0.5D, part.getZsize() * frame.sz * 0.5D);
            double dx = Math.abs(frame.x.x) * half.x + Math.abs(frame.y.x) * half.y + Math.abs(frame.z.x) * half.z;
            double dy = Math.abs(frame.x.y) * half.x + Math.abs(frame.y.y) * half.y + Math.abs(frame.z.y) * half.z;
            double dz = Math.abs(frame.x.z) * half.x + Math.abs(frame.y.z) * half.y + Math.abs(frame.z.z) * half.z;
            if (allSectionsAir(center.x - dx, center.y - dy, center.z - dz,
                    center.x + dx, center.y + dy, center.z + dz)) {
                continue;
            }
            AABB broad = new AABB(center.x - dx, center.y - dy, center.z - dz,
                    center.x + dx, center.y + dy, center.z + dz);
            for (var shape : level.getBlockCollisions(mob, broad)) {
                for (AABB block : shape.toAabbs()) {
                    if (!overlaps(center, frame.x, frame.y, frame.z, half, block, blockCenter, blockHalf)) continue;
                    if (found != null) {
                        found.add(new Contact(space, i, block));
                    } else if (allowed.isEmpty() || !allowed.contains(new Contact(space, i, block))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private boolean allSectionsAir(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (!level.getWorldBorder().isWithinBounds(minX, minZ)
                || !level.getWorldBorder().isWithinBounds(maxX, maxZ)) {
            return false;
        }
        int minBx = (int) Math.floor(minX) - 1;
        int maxBx = (int) Math.floor(maxX) + 1;
        int minBy = (int) Math.floor(minY) - 1;
        int maxBy = (int) Math.floor(maxY) + 1;
        int minBz = (int) Math.floor(minZ) - 1;
        int maxBz = (int) Math.floor(maxZ) + 1;
        int worldMinY = level.getMinBuildHeight();
        int worldMaxY = level.getMaxBuildHeight() - 1;
        int clampedMinY = Math.max(worldMinY, minBy);
        int clampedMaxY = Math.min(worldMaxY, maxBy);
        if (clampedMinY > clampedMaxY) {
            return true;
        }
        int minSec = (clampedMinY - worldMinY) >> 4;
        int maxSec = (clampedMaxY - worldMinY) >> 4;
        int minCx = minBx >> 4;
        int maxCx = maxBx >> 4;
        int minCz = minBz >> 4;
        int maxCz = maxBz >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    return false;
                }
                net.minecraft.world.level.chunk.LevelChunkSection[] sections = level.getChunk(cx, cz).getSections();
                for (int si = minSec; si <= maxSec; si++) {
                    if (si >= 0 && si < sections.length) {
                        net.minecraft.world.level.chunk.LevelChunkSection sec = sections[si];
                        if (sec != null && !sec.hasOnlyAir()) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private static final class Frame {
        final Matrix4d pose;
        final Vector3d x;
        final Vector3d y;
        final Vector3d z;
        final double sx;
        final double sy;
        final double sz;

        Frame(Matrix4d pose) {
            this.pose = pose;
            x = pose.transformDirection(new Vector3d(WORLD_X));
            y = pose.transformDirection(new Vector3d(WORLD_Y));
            z = pose.transformDirection(new Vector3d(WORLD_Z));
            sx = x.length();
            sy = y.length();
            sz = z.length();
            x.div(sx);
            y.div(sy);
            z.div(sz);
        }
    }

    record Contact(int space, int bodyPart, AABB block) { }

    private static boolean overlaps(Vector3d center, Vector3d x, Vector3d y, Vector3d z, Vector3d half,
                                    AABB block, Vector3d blockCenter, Vector3d blockHalf) {
        blockCenter.set((block.minX + block.maxX) * 0.5D,
                (block.minY + block.maxY) * 0.5D, (block.minZ + block.maxZ) * 0.5D);
        blockHalf.set(block.getXsize() * 0.5D, block.getYsize() * 0.5D, block.getZsize() * 0.5D);
        return Intersectiond.testObOb(center, x, y, z, half,
                blockCenter, WORLD_X, WORLD_Y, WORLD_Z, blockHalf);
    }
}
