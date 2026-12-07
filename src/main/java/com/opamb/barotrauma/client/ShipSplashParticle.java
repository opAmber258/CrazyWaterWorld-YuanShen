package com.opamb.barotrauma.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;
import com.opamb.barotrauma.world.OceanEnvironment;

/** A short expanding sheet of droplets, with the foot of its sprite at the impact. */
public final class ShipSplashParticle extends ShipFlowParticle {
    private ShipSplashParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz) {
        super(level, x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        quadSize = (float) Math.min(0.58D, 0.23D + 2.7D * Math.abs(vy) + random.nextDouble() * 0.10D);
        lifetime = 9 + random.nextInt(6);
        oRoll = roll = (random.nextFloat() - 0.5F) * 0.38F;
        setSize(0.035F, 0.035F);
        setPos(x, y + 0.54F * getQuadSize(0), z);
        yo = this.y;
        setAlpha(0.82F);
    }

    @Override
    public float getQuadSize(float partialTick) {
        float t = Math.min(1F, (age + partialTick) / lifetime);
        return quadSize * (0.32F + 0.90F * (1F - (1F - t) * (1F - t)));
    }

    @Override
    public void tick() {
        beginMotion();
        float oldSize = getQuadSize(0);
        if (++age >= lifetime) {
            remove();
            return;
        }
        move(xd, yd + (getQuadSize(0) - oldSize) * 0.54F, zd);
        xd *= 0.85D;
        zd *= 0.85D;
        yd = yd * 0.85D - 0.008D;
        setAlpha(0.82F * (1F - (float) age / lifetime));
        if (OceanEnvironment.isOceanWaterAt(level, new Vec3(x, y, z))) remove();
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            var particle = new ShipSplashParticle(level, x, y, z, vx, vy, vz);
            particle.pickSprite(sprites);
            return particle;
        }
    }
}
