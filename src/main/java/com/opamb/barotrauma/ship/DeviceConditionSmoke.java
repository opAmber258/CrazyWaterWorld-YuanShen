package com.opamb.barotrauma.ship;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.registry.ModParticles;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Supplier;

/** Durability smoke configured by the matching original Repairable entries. */
public final class DeviceConditionSmoke {
    private record Emitter(Supplier<SimpleParticleType> particle, double minCondition, double maxCondition,
                           int perSecond, double spread, double horizontalSpeed, double rise, boolean airOnly) {
        boolean activeAt(double condition) {
            return condition >= minCondition && condition <= maxCondition;
        }
    }

    private static final Emitter SMOKE = new Emitter(() -> ModParticles.DEVICE_SMOKE.get(), .15, .50, 2, 0, .018, .017, true);
    private static final Emitter PUMP_HEAVY = new Emitter(() -> ModParticles.DEVICE_HEAVY_SMOKE.get(),
            0, .15, 2, .075, 0, .012, true);
    private static final Emitter HEAVY = new Emitter(() -> ModParticles.DEVICE_WIDE_HEAVY_SMOKE.get(),
            0, .15, 2, .225, 0, .012, true);
    private static final Emitter FLESH = new Emitter(() -> ModParticles.DEVICE_FLESH_SMOKE.get(),
            0, .50, 2, 0, 0, .012, false);

    private static final List<Emitter> PUMP = List.of(SMOKE, PUMP_HEAVY);
    private static final List<Emitter> WORKSHOP = List.of(SMOKE, HEAVY);
    private static final List<Emitter> ENGINE = List.of(
            new Emitter(() -> ModParticles.DEVICE_DARK_SMOKE.get(), 0, .80, 8, .375, .018, .017, true),
            new Emitter(() -> ModParticles.DEVICE_WIDE_HEAVY_SMOKE.get(), 0, .15, 2, .375, 0, .012, true));
    private static final List<Emitter> REACTOR = List.of(
            new Emitter(() -> ModParticles.DEVICE_DARK_SMOKE.get(), 0, .50, 8, .225, .018, .017, true), HEAVY);
    private static final List<Emitter> STORAGE = List.of(mist(.094), FLESH);

    private static Emitter mist(double spread) {
        return new Emitter(() -> ModParticles.DEVICE_MIST_SMOKE.get(), 0, .50, 30, spread, .007, .015, true);
    }

    public enum Mount {
        SMALL(3.5, 6.25, 1.1, PUMP),
        BALLAST(0, 17.65, 4.1, PUMP),
        DRAIN(0, 16.4, 0, PUMP),
        ENGINE(10, 28, 8.8, DeviceConditionSmoke.ENGINE), // upper vent face
        REACTOR(0, 40.4, 3, DeviceConditionSmoke.REACTOR), // top pipes
        FABRICATOR(4, 33.5, 9.6, WORKSHOP), // drive and vent, with the renderer's half-block side offset
        DECONSTRUCTOR(1.5, 36, 7.8, WORKSHOP), // hood vent, with the same side offset
        OXYGEN_GENERATOR(0, 16.4, 0, WORKSHOP),
        COILGUN_LOADER(0, 16.4, 0, WORKSHOP),
        JUNCTION_BOX(0, 16.35, -3.5, List.of(mist(.1125), FLESH)),
        BATTERY(0, 15.9, -4.4, STORAGE),
        SUPERCAPACITOR(0, 22.65, 0, STORAGE),
        NAVIGATION_TERMINAL(0, 38.4, -4, List.of(
                new Emitter(() -> ModParticles.DEVICE_FLESH_SMOKE.get(), 0, .50, 2, .1125, 0, .012, false))),
        SONAR(0, 16.4, 0, List.of(FLESH));

        private final double side;
        private final double height;
        private final double front;
        private final List<Emitter> emitters;

        Mount(double side, double height, double front, List<Emitter> emitters) {
            this.side = side / 16;
            this.height = height / 16;
            this.front = front / 16;
            this.emitters = emitters;
        }

        Vec3 anchor(BlockPos pos, Direction facing) {
            Direction right = facing.getClockWise();
            return Vec3.atBottomCenterOf(pos).add(
                    right.getStepX() * side + facing.getStepX() * front, height,
                    right.getStepZ() * side + facing.getStepZ() * front);
        }

        int emitters(double condition, boolean submerged) {
            int active = 0;
            for (int i = 0; i < emitters.size(); i++) {
                Emitter emitter = emitters.get(i);
                if (emitter.activeAt(condition) && !(submerged && emitter.airOnly())) {
                    active |= 1 << i;
                }
            }
            return active;
        }

        int particlesPerSecond(int emitter) {
            return emitters.get(emitter).perSecond();
        }
    }

    private final Mount mount;
    private final int[] emissionCredit;
    private RandomSource random;
    private int lastEmitters;

    public DeviceConditionSmoke(Mount mount) {
        this.mount = mount;
        emissionCredit = new int[mount.emitters.size()];
    }

    public void tick(ServerLevel level, BlockPos pos, BlockState state, double condition) {
        tick(level, pos, state, condition, 1);
    }

    public void tick(ServerLevel level, BlockPos pos, BlockState state, double condition, int elapsedTicks) {
        int emitters = mount.emitters(condition, false);
        Vec3 anchor = null;
        if (emitters != 0) {
            Direction facing = state.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING).orElse(Direction.NORTH);
            anchor = mount.anchor(pos, facing);
            if (VsState.isPhysical(level, pos)) {
                anchor = VsPilot.shipyardPointToWorld(level, pos, anchor);
            }
            boolean submerged = OceanEnvironment.isSubmerged(level, anchor)
                    || level.getFluidState(BlockPos.containing(anchor)).is(FluidTags.WATER);
            if (submerged) emitters = mount.emitters(condition, true);
        }
        if (emitters != lastEmitters) {
            BarotraumaMod.LOGGER.debug("[device-smoke] device={} pos={} condition={} emitters={} anchor={}",
                    mount, pos.toShortString(), condition, emitters, anchor);
            lastEmitters = emitters;
        }
        if (emitters == 0) return;
        for (int i = 0; i < emissionCredit.length; i++) {
            if ((emitters & (1 << i)) == 0) continue;
            Emitter emitter = mount.emitters.get(i);
            emissionCredit[i] += emitter.perSecond() * elapsedTicks;
            while (emissionCredit[i] >= 20) {
                emissionCredit[i] -= 20;
                emit(level, anchor, emitter);
            }
        }
    }

    private void emit(ServerLevel level, Vec3 anchor, Emitter emitter) {
        if (random == null) random = RandomSource.create();
        double angle = random.nextDouble() * Math.PI * 2;
        double distance = random.nextDouble() * emitter.spread();
        double speed = emitter.horizontalSpeed();
        level.sendParticles(emitter.particle().get(),
                anchor.x + Math.cos(angle) * distance, anchor.y, anchor.z + Math.sin(angle) * distance,
                0, random.nextDouble() * 2 * speed - speed, emitter.rise(),
                random.nextDouble() * 2 * speed - speed, 1.0);
    }
}
