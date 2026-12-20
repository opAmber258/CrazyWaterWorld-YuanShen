package com.opamb.barotrauma.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** 先喷出，随后缓慢扩散；贴墙时只抵消法向速度，仍能沿墙飘走。 */
final class CigarSmokeParticle extends TextureSheetParticle {
    private double rangeScale = 1;
    private float power;
    private float radius;
    private final float phase;

    private CigarSmokeParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z);
        pickSprite(sprites);
        setSize(0.09f, 0.09f);
        setPos(x, y, z);
        xd = vx;
        yd = vy;
        zd = vz;
        phase = random.nextFloat() * Mth.TWO_PI;
        roll = oRoll = phase;
        setColor(0.97f, 0.98f, 1.0f);
        configure(0, 20, 1);
    }

    void configure(float intensity, int remaining, double scale) {
        rangeScale = scale;
        power = intensity;
        radius = (0.13f + 0.54f * power) * (0.78f + 0.44f * random.nextFloat());
        lifetime = Math.max(1, (int) (remaining * (0.78f + random.nextFloat() * 0.22f)));
        alpha = 0.4f;
        quadSize = 0.08f;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (++age >= lifetime) {
            remove();
            return;
        }
        float t = (float) age / lifetime;
        roll += 0.012f * Mth.sin(phase + age * 0.08f);
        quadSize = radius * (0.25f + 0.75f * Math.min(1, age / (6f + 22 * power)));
        alpha = (0.52f + 0.22f * power) * Math.min(1, (1 - t) / 0.4f);
        // 按比例放大整条无障碍轨迹，阻尼与上浮仍按原时间推进。
        Vec3 motion = new Vec3(xd, yd, zd).scale(rangeScale);
        Vec3 step = Entity.collideBoundingBox(null, motion, getBoundingBox(), level, List.of());
        setBoundingBox(getBoundingBox().move(step));
        setLocationFromBoundingbox();
        double drag = (age < 12 ? 0.85 : 0.94) / rangeScale;
        xd = step.x * drag;
        yd = step.y * drag;
        zd = step.z * drag;
        if (age >= 10) {
            double drift = 0.0004 + 0.0023 * power;
            xd += drift * Mth.cos(phase + age * 0.071f);
            zd += drift * Mth.sin(phase + age * 0.083f);
            yd += 0.0007 + drift * 0.64 * Mth.sin(phase * 3 + age * 0.11f);
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    record Provider(SpriteSet sprites) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double vx, double vy, double vz) {
            return new CigarSmokeParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
