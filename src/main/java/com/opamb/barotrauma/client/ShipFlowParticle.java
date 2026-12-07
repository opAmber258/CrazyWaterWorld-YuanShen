package com.opamb.barotrauma.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;

/** Advect each droplet with its own ship, including rotation around the center of mass. */
abstract class ShipFlowParticle extends TextureSheetParticle {
    private final ClientShip ship;
    private Matrix4dc previousInverse;

    ShipFlowParticle(ClientLevel level, double x, double y, double z) {
        super(level, x, y, z);
        ship = ShipWaterRenderer.particleShip(level, new Vec3(x, y, z));
        if (ship != null) previousInverse = ship.getTransform().getWorldToShip();
    }

    final void beginMotion() {
        xo = x;
        yo = y;
        zo = z;
        if (ship == null) return;
        var pose = ship.getTransform();
        var point = previousInverse.transformPosition(new Vector3d(x, y, z));
        var speed = previousInverse.transformDirection(new Vector3d(xd, yd, zd));
        pose.getShipToWorld().transformPosition(point);
        pose.getShipToWorld().transformDirection(speed);
        setPos(point.x, point.y, point.z);
        xd = speed.x;
        yd = speed.y;
        zd = speed.z;
        previousInverse = pose.getWorldToShip();
    }
}
