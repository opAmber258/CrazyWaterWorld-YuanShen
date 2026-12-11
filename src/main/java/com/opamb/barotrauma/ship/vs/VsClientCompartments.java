package com.opamb.barotrauma.ship.vs;

import com.opamb.barotrauma.network.ShipWaterStatePacket;
import com.opamb.barotrauma.ship.ShipWaterBoxes;
import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/** 用物理船的逆变换查询船坞方块和装配坐标下的水盒。 */
public final class VsClientCompartments {

    private VsClientCompartments() {
    }

    public record SonarPose(Vec3 center, org.joml.Quaternionf rotation) {}

    @Nullable
    public static SonarPose sonarPose(ClientLevel level, long shipId, Vec3 coreFromAnchor) {
        if (level == null || shipId < 0L) {
            return null;
        }
        ClientShip ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level)
                .getLoadedShips().getById(shipId);
        if (ship == null) {
            return null;
        }
        ShipTransform transform = ship.getRenderTransform();
        Vector3d center = new Vector3d(transform.getPositionInShip()).add(coreFromAnchor.x, coreFromAnchor.y, coreFromAnchor.z);
        transform.getShipToWorld().transformPosition(center);
        return new SonarPose(new Vec3(center.x, center.y, center.z),
                new org.joml.Quaternionf(transform.getShipToWorldRotation()));
    }

    public static boolean isInsideCompartment(Level level, Vec3 pos, ShipWaterStatePacket data) {
        return sample(level, pos, data, false) != null;
    }

    @Nullable
    public static Boolean dryAt(Level level, Vec3 pos, ShipWaterStatePacket data) {
        return sample(level, pos, data, true);
    }

    /** 只读查找物理船内包含世界坐标 {@code pos} 的干燥水盒，供客户端假进水在触发时锁定舱室。 */
    @Nullable
    public static com.opamb.barotrauma.client.ShipWaterRenderer.DryRoom findDryRoom(
            ClientLevel level, Vec3 pos, ShipWaterStatePacket data) {
        if (level == null || !data.physical() || data.shipId() < 0
                || data.boxes().length < ShipWaterStatePacket.BOX_STRIDE) {
            return null;
        }
        ClientShip ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(level)
                .getLoadedShips().getById(data.shipId());
        if (ship == null) {
            return null;
        }
        ShipTransform transform = ship.getRenderTransform();
        Vector3d local = new Matrix4d(transform.getShipToWorld()).invert()
                .transformPosition(new Vector3d(pos.x, pos.y, pos.z), new Vector3d());
        Vec3 yard = new Vec3(local.x, local.y, local.z);
        if (OceanEnvironment.insideCollision(level, BlockPos.containing(yard), yard)) {
            return null;
        }
        var origin = transform.getPositionInShip();
        double wx = local.x - origin.x() + data.anchorX();
        double wy = local.y - origin.y() + data.anchorY();
        double wz = local.z - origin.z() + data.anchorZ();
        float[] boxes = data.boxes();
        int idx = ShipWaterBoxes.dryBoxIndex(boxes, wx, wy, wz);
        if (idx < 0) {
            return null;
        }
        return new com.opamb.barotrauma.client.ShipWaterRenderer.DryRoom(data.shipId(),
                boxes[idx], boxes[idx + 1], boxes[idx + 2],
                boxes[idx + 3], boxes[idx + 4], boxes[idx + 5]);
    }

    @Nullable
    private static Boolean sample(Level level, Vec3 pos, ShipWaterStatePacket data, boolean camera) {
        if (!(level instanceof ClientLevel clientLevel) || !data.physical() || data.shipId() < 0) {
            return null;
        }
        ClientShip ship = org.valkyrienskies.mod.common.VSGameUtilsKt.getShipObjectWorld(clientLevel)
                .getLoadedShips().getById(data.shipId());
        if (ship == null) {
            return null;
        }
        ShipTransform transform = camera ? ship.getRenderTransform() : ship.getTransform();
        Vector3d local = new Matrix4d(transform.getShipToWorld()).invert()
                .transformPosition(new Vector3d(pos.x, pos.y, pos.z), new Vector3d());
        Vec3 yard = new Vec3(local.x, local.y, local.z);
        if (OceanEnvironment.insideCollision(level, BlockPos.containing(yard), yard)) {
            return camera ? Boolean.TRUE : null;
        }
        var origin = transform.getPositionInShip();
        return ShipWaterBoxes.dryAt(data.boxes(), local.x - origin.x() + data.anchorX(),
                local.y - origin.y() + data.anchorY(), local.z - origin.z() + data.anchorZ());
    }
}
