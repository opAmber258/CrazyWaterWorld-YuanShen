package com.opamb.barotrauma.ship.vs;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** Normalizes VS block picks, whose block position remains in the yard when the hit point is in the world. */
public final class VsBlockHit {
    private static final double CELL_LIMIT = 0.50001D;

    private VsBlockHit() {
    }

    @Nullable
    public static Vec3 localLocation(ClientLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        Vec3 point = hit.getLocation();
        if (inCell(pos, point)) return point;
        if (!VsSupport.available()) return null;
        var ship = VSGameUtilsKt.getLoadedShipManagingPos(level, pos);
        if (ship == null) return null;
        var local = ship.getRenderTransform().getWorldToShip()
                .transformPosition(new Vector3d(point.x, point.y, point.z));
        Vec3 result = new Vec3(local.x, local.y, local.z);
        return inCell(pos, result) ? result : null;
    }

    public static Vec3 worldLocation(Level level, BlockHitResult hit) {
        Vec3 point = hit.getLocation();
        BlockPos pos = hit.getBlockPos();
        if (!inCell(pos, point) || !VsSupport.available()) return point;
        if (!level.isClientSide) {
            return VsPilot.shipyardPointToWorld(level, pos, point);
        }
        return VsClientTurret.toWorld((ClientLevel) level, pos, point);
    }

    public static Vec3 interactionPoint(Level level, BlockPos pos, Vec3 point, boolean toWorld) {
        if (!VsSupport.available()) return point;
        var ship = VSGameUtilsKt.getShipManagingPos(level, pos);
        if (ship == null) return point;
        var pose = ship instanceof org.valkyrienskies.core.api.ships.ClientShip clientShip
                ? clientShip.getRenderTransform() : ship.getTransform();
        var matrix = toWorld ? pose.getShipToWorld() : pose.getWorldToShip();
        Vector3d result = matrix.transformPosition(new Vector3d(point.x, point.y, point.z));
        return new Vec3(result.x, result.y, result.z);
    }

    private static boolean inCell(BlockPos pos, Vec3 point) {
        Vec3 delta = point.subtract(Vec3.atCenterOf(pos));
        return Math.abs(delta.x) <= CELL_LIMIT && Math.abs(delta.y) <= CELL_LIMIT
                && Math.abs(delta.z) <= CELL_LIMIT;
    }
}
