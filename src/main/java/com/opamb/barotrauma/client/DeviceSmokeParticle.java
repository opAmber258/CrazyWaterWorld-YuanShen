package com.opamb.barotrauma.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/** Machine smoke using Minecraft's own particle sprites. */
final class DeviceSmokeParticle extends TextureSheetParticle {
    // Keep the puff readable next to the 3D casing. This only scales the rendered sprite.
    private static final float PUFF_RENDER_SCALE = 1.6F;

    private final SpriteSet sprites;
    private final float puffSize;
    private final Style style;

    enum Style {
        NORMAL(40, 40, .09F, .225F, .48F, .78F, true),
        PUMP_HEAVY(40, 40, .12F, .18F, .28F, .92F, true),
        HEAVY(40, 40, .12F, .30F, .28F, .92F, true),
        DARK(40, 80, .16F, .23F, .19F, .86F, true),
        MIST(20, 40, .055F, .075F, .49F, .55F, false),
        FLESH(60, 60, .055F, .11F, .55F, .55F, false);

        final int minLife;
        final int maxLife;
        final float minSize;
        final float maxSize;
        final float gray;
        final float opacity;
        final boolean collision;

        Style(int minLife, int maxLife, float minSize, float maxSize, float gray, float opacity, boolean collision) {
            this.minLife = minLife;
            this.maxLife = maxLife;
            this.minSize = minSize;
            this.maxSize = maxSize;
            this.gray = gray;
            this.opacity = opacity;
            this.collision = collision;
        }
    }

    private DeviceSmokeParticle(ClientLevel level, double x, double y, double z,
                                double vx, double vy, double vz, SpriteSet sprites, Style style) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.style = style;
        this.lifetime = Mth.nextInt(random, style.minLife, style.maxLife);
        this.friction = 0.96F;
        this.gravity = -0.025F;
        this.hasPhysics = style.collision;
        setSize(0.10F, 0.10F);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        puffSize = Mth.lerp(random.nextFloat(), style.minSize, style.maxSize);
        roll = oRoll = random.nextFloat() * Mth.TWO_PI;
        updatePuff();
    }

    @Override
    public void tick() {
        super.tick();
        if (isAlive()) updatePuff();
    }

    private void updatePuff() {
        setSpriteFromAge(sprites);
        float remaining = 1 - (float) age / lifetime;
        float gray = style.gray * (0.60F + 0.40F * remaining);
        setColor(gray, gray, gray);
        quadSize = puffSize * PUFF_RENDER_SCALE * Math.min(1, age / 4.0F + 0.20F)
                * (1.65F - 0.65F * remaining);
        setAlpha(remaining * style.opacity);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    record Provider(SpriteSet sprites, Style style) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new DeviceSmokeParticle(level, x, y, z, vx, vy, vz, sprites, style);
        }
    }
}
