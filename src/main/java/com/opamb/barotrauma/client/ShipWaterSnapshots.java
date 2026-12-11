package com.opamb.barotrauma.client;

import com.opamb.barotrauma.network.ShipWaterStatePacket;
import com.opamb.barotrauma.ship.ShipWaterBoxes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** 独立保存正在同步的方块舱室和物理船，避免彼此覆盖干湿信息。 */
final class ShipWaterSnapshots {
    private static final long MAX_AGE_TICKS = 40;
    static final ShipWaterStatePacket EMPTY = ShipWaterStatePacket.empty();

    private record Snapshot(ShipWaterStatePacket packet, long receivedAt) {}

    private final Map<Long, Snapshot> fixed = new LinkedHashMap<>();
    private Snapshot physical;

    boolean accept(ShipWaterStatePacket packet, long tick) {
        var snapshot = new Snapshot(packet, tick);
        if (packet.physical()) {
            boolean newShip = physical == null || physical.packet().shipId() != packet.shipId();
            physical = snapshot;
            return newShip;
        }
        return fixed.put(packet.shipId(), snapshot) == null;
    }

    void expire(long tick) {
        fixed.values().removeIf(snapshot -> tick - snapshot.receivedAt() > MAX_AGE_TICKS);
        if (physical != null && tick - physical.receivedAt() > MAX_AGE_TICKS) physical = null;
    }

    void clear() {
        fixed.clear();
        physical = null;
    }

    ShipWaterStatePacket physical() {
        return physical == null ? EMPTY : physical.packet();
    }

    Boolean fixedDryAt(Vec3 pos) {
        boolean covered = false;
        for (var snapshot : fixed.values()) {
            Boolean dry = ShipWaterBoxes.dryAt(snapshot.packet().boxes(), pos.x, pos.y, pos.z);
            if (Boolean.FALSE.equals(dry)) return false;
            if (Boolean.TRUE.equals(dry)) covered = true;
        }
        return covered ? Boolean.TRUE : null;
    }

    @org.jetbrains.annotations.Nullable
    ShipWaterRenderer.DryRoom findFixedDryRoom(Vec3 pos) {
        if (!Boolean.TRUE.equals(fixedDryAt(pos))) {
            return null;
        }
        for (var snapshot : fixed.values()) {
            var packet = snapshot.packet();
            float[] boxes = packet.boxes();
            int idx = ShipWaterBoxes.dryBoxIndex(boxes, pos.x, pos.y, pos.z);
            if (idx >= 0) {
                return new ShipWaterRenderer.DryRoom(packet.shipId(),
                        boxes[idx], boxes[idx + 1], boxes[idx + 2],
                        boxes[idx + 3], boxes[idx + 4], boxes[idx + 5]);
            }
        }
        return null;
    }

    ShipWaterStatePacket nearestFixed(Vec3 camera) {
        ShipWaterStatePacket nearest = EMPTY;
        double best = Double.POSITIVE_INFINITY;
        for (var snapshot : fixed.values()) {
            var packet = snapshot.packet();
            if (packet.boxes().length < ShipWaterStatePacket.BOX_STRIDE) continue;
            double distance = distanceToFixed(packet, camera);
            if (distance < best) {
                nearest = packet;
                best = distance;
            }
        }
        return nearest;
    }

    static double distanceToFixed(ShipWaterStatePacket packet, Vec3 camera) {
        return Vec3.atCenterOf(BlockPos.of(packet.shipId())).distanceToSqr(camera);
    }
}
