package com.opamb.barotrauma.client;

import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.ParticleGroup;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** Entrained air in the receiving water. Lifetime and count follow the particle engine. */
public final class ShipBubbleParticle extends ShipFlowParticle {
    private static final Optional<ParticleGroup> GROUP = Optional.of(new ParticleGroup(160));
    private ShipBubbleParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz) {
        super(level, x, y, z);
        setSize(0.065F, 0.065F);
        quadSize = 0.08F + random.nextFloat() * 0.09F;
        oRoll = roll = (random.nextFloat() - 0.5F) * 1.6F;
        var color = UnderwaterEffects.waterLight(y);
        setColor(0.67F + color.red(), 0.75F + color.green(), 0.77F + color.blue());
        setAlpha(0.76F);
        xd = vx + (random.nextDouble() - 0.5D) * 0.027D;
        yd = vy + (random.nextDouble() - 0.5D) * 0.027D;
        zd = vz + (random.nextDouble() - 0.5D) * 0.027D;
        lifetime = 42 + random.nextInt(19);
        hasPhysics = false;
    }

    @Override
    public void tick() {
        beginMotion();
        yd += 0.004D;
        move(xd, yd, zd);
        xd *= 0.92D;
        yd *= 0.92D;
        zd *= 0.92D;
        if (++age >= lifetime || !OceanEnvironment.isOceanWaterAt(level, new Vec3(x, y + quadSize * 0.55F, z))) {
            remove();
        } else {
            setAlpha(0.78F * Math.min(1F, age / 2F) * (1F - (float) age / lifetime));
        }
    }

    @Override
    public float getQuadSize(float partialTick) {
        return quadSize * (0.8F + 0.4F * (age + partialTick) / lifetime);
    }

    @Override
    public Optional<ParticleGroup> getParticleGroup() {
        return GROUP;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static final class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z,
                                       double vx, double vy, double vz) {
            ShipBubbleParticle particle = new ShipBubbleParticle(level, x, y, z, vx, vy, vz);
            particle.pickSprite(sprites);
            return particle;
        }
    }
}
