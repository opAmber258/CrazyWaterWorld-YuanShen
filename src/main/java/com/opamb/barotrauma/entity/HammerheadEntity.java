package com.opamb.barotrauma.entity;

import com.opamb.barotrauma.BarotraumaMod;

import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.block.HullBlock;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.medical.MedicalCapabilities;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import com.opamb.barotrauma.menu.HammerheadCorpseMenu;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.RepairTarget;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.sonar.SonarCycle;
import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.network.NetworkHooks;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class HammerheadEntity extends Mob implements GeoEntity {
    public static final float BODY_WIDTH = 2.6F;
    public static final float BODY_HEIGHT = 2.4F;
    public static final double MODEL_AXIS_Y = 33.453 / 16;
    private static final double NOSE = 82.176 / 16;
    private static final double CRUISE = 8.0 / 20;
    private static final double FAST = 12.0 / 20;
    private static final double FAST_ANIMATION_SPEED = (CRUISE + FAST) / 2;
    private static final double RAM_RUN_UP = 12;
    private static final int RAM_ATTACK_TICKS = 32;
    private static final int BREACH_COAST_TICKS = 3;
    private static final double RAM_LUNGE_SPEED = 23.0 / 20;
    private static final double RAM_ACCELERATION = 0.065;
    private static final double RAM_DEPARTURE_TURN = Math.toRadians(6);
    private static final int REFERENCE_STEPS_PER_TICK = 3;
    private static final float TICK_SECONDS = 1F / 20;
    private static final float TURN_PREDICTION_SECONDS = 1F / 60;
    private static final float ANGULAR_DAMPING = 5;
    // Barotrauma uses a steer torque of 40. The inertia per unit mass is an
    // estimate for applying its capsule response about two axes in 3D.
    private static final float TURN_ACCELERATION = 60 * 0.40F / 1.55F;
    private static final int BLOCKED_STEERING_TICKS = 6;
    // Give the long tail room to swing after backing away from the bow.
    private static final int ESCAPE_PROBE_STEPS = 22;
    private static final double ESCAPE_DISTANCE = ESCAPE_PROBE_STEPS * CRUISE;
    private static final double MIN_ESCAPE_LEG = 0.8;
    private static final double MIN_ESCAPE_DISTANCE = 4.8;
    private static final double MIN_RETREAT_BEFORE_TURN = 2.0;
    private static final double SIGHT = 20;
    private static final double ATTACK_ALIGNMENT = Math.cos(Math.toRadians(20));
    private static final float RAM_DAMAGE = 90;
    private static final float SHOCKWAVE_DAMAGE = 40;
    private static final double SHOCKWAVE_RADIUS = 2.5;
    public static final int CORPSE_SLOTS = 4;
    private static final double CORPSE_REACH = 5;
    private static final double DRAG_RELEASE_DISTANCE = 8;
    private static final int DYING_TICKS = 20;
    private static final float MAX_CORPSE_BANK = 10;
    private static final EntityDataAccessor<Byte> MOTION =
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> BEND =
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> CORPSE_ROLL =
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.FLOAT);
    private static final RawAnimation CRUISE_ANIMATION = RawAnimation.begin().thenLoop("animation.hammerhead.swim_cruise");
    private static final RawAnimation FAST_ANIMATION = RawAnimation.begin().thenLoop("animation.hammerhead.swim_fast");

    private static final List<EntityDataAccessor<Integer>> CLAW_POSE = List.of(
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT),
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT));

    private final HammerheadClawMotion clawMotion = new HammerheadClawMotion();
    private final int[] previousClawPose = new int[4];
    private final int[] clawPose = new int[4];
    private double clawImpact;

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final HammerheadPart[] parts = {
            new HammerheadPart(this, Region.HEAD, 0, 0, 3.7, 3.2F, 2.3F),
            new HammerheadPart(this, Region.TAIL, 0, -0.2, -3.6, 2.4F, 1.6F),
            new HammerheadPart(this, Region.TAIL, 0, -0.45, -6.1, 2.9F, 1.8F),
            new HammerheadPart(this, Region.TAIL, 0, -0.4, -8.8, 3.2F, 2.8F),
            new HammerheadPart(this, Region.TAIL, 0, -0.4, -11, 2.0F, 2.0F),
            new HammerheadPart(this, Region.CLAW, -2.5, 0.65, -0.35, 1.25F, 1.15F),
            new HammerheadPart(this, Region.CLAW, 2.5, 0.65, -0.35, 1.25F, 1.15F),
            new HammerheadPart(this, Region.CLAW, -2.45, -0.95, -1.8, 1.3F, 1.2F),
            new HammerheadPart(this, Region.CLAW, 2.45, -0.95, -1.8, 1.3F, 1.2F)
    };
    private Vec3 waypoint;
    private Vec3 patrolCenter;
    private Vec3 idleSteering = Vec3.ZERO;
    private Vec3 lastSeen;
    private Vec3 lastShipContact;
    private Vec3 fallback;
    private int memoryTicks;
    private int shipMemoryTicks;
    private int ramCooldown;
    private int noseCooldown;
    private int clawCooldown;
    private int meleeRecoveryTicks;
    private Vec3 followThrough = Vec3.ZERO;
    private int strikeTicks;
    private boolean strikeHit;
    private int avoidanceTicks;
    private Vec3 avoidanceHeading;
    private int blockedSwimTicks;
    private float yawRate;
    private float pitchRate;
    private HammerheadBend bend = HammerheadBend.STRAIGHT;
    private HammerheadBend previousBend = bend;
    private HammerheadBend bendSteering = bend;
    private Vec3 escapeOrigin;
    private Vec3 escapeGoal;
    private int escapeReplanTick;
    private boolean keepFacingDuringEscape;
    private int ramChargeTicks;
    private Vec3 ramChargeHeading;
    private int breachCoastTicks;
    private Vec3 ramSlide = Vec3.ZERO;
    private double swimPhase;
    private static final EntityDataAccessor<Integer> STROKE =
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.INT);
    private Vec3 ramDeparture;
    private Vec3 ramContactNormal;
    private boolean ramHitMovingShip;
    private boolean ramImpulseApplied;
    private Attack strike;
    private LivingEntity strikeVictim;
    private long encounterRound = Long.MIN_VALUE;
    private final ItemStackHandler corpseItems = new ItemStackHandler(CORPSE_SLOTS);
    private static final EntityDataAccessor<Optional<UUID>> CORPSE_DRAGGER =
            SynchedEntityData.defineId(HammerheadEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private int grabbedPart = -1;
    private double dragSlack;
    private Vec3 corpseVelocity = Vec3.ZERO;
    private float previousCorpseRoll;
    private float currentCorpseRoll;
    private boolean corpseResting;

    public HammerheadEntity(EntityType<? extends HammerheadEntity> type, Level level) {
        super(type, level);
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
        setNoGravity(true);
        setPersistenceRequired();
        lookControl = new LookControl(this) {
            @Override public void tick() { }
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 350)
                .add(Attributes.FOLLOW_RANGE, SIGHT)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MOTION, (byte) 0);
        entityData.define(BEND, 0);
        entityData.define(STROKE, 0);
        entityData.define(CORPSE_ROLL, 0F);
        entityData.define(CORPSE_DRAGGER, Optional.empty());
        for (var pose : CLAW_POSE) entityData.define(pose, 0);
    }

    @Override public boolean isMultipartEntity() { return true; }
    @Override public PartEntity<?>[] getParts() { return parts; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canBreatheUnderwater() { return true; }
    @Override public void travel(Vec3 input) { }

    @Override public void setId(int id) {
        super.setId(id);
        if (parts != null) {
            for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
        }
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel server && encounterRound != Long.MIN_VALUE) {
            var round = CampaignState.get(server).round();
            if (!round.isDiving() || round.startedAtGameTime() != encounterRound) {
                discard();
                return;
            }
        }
        Vec3 startPosition = position();
        float startYaw = getYRot();
        float startPitch = getXRot();
        super.tick();
        if (level().isClientSide) {
            previousCorpseRoll = currentCorpseRoll;
            currentCorpseRoll = entityData.get(CORPSE_ROLL);
            for (int i = 0; i < clawPose.length; i++) {
                previousClawPose[i] = clawPose[i];
                clawPose[i] = entityData.get(CLAW_POSE.get(i));
            }
            previousBend = bend;
            bend = HammerheadBend.unpack(entityData.get(BEND), HammerheadBend.Stroke.unpack(entityData.get(STROKE)));
        } else if (level() instanceof ServerLevel server) {
            if (isAlive()) advanceTailStroke(server, position().distanceTo(new Vec3(xo, yo, zo)));
            Vec3 velocity = position().subtract(startPosition);
            clawMotion.step(velocity, getLookAngle(), Vec3.directionFromRotation(0, getYRot() - 90),
                    Mth.wrapDegrees(getYRot() - startYaw), getXRot() - startPitch, clawImpact);
            clawImpact = 0;
            for (int i = 0; i < CLAW_POSE.size(); i++) {
                entityData.set(CLAW_POSE.get(i), clawMotion.packed(i));
            }
        }
        Vec3 center = bodyCenter();
        for (HammerheadPart part : parts) part.follow(center);
    }

    public HammerheadBend.Angles clawAngles(int limb, boolean tip, float partialTick) {
        int shift = tip ? 16 : 0;
        return new HammerheadBend.Angles(
                interpolateClawAngle(limb, shift, partialTick),
                interpolateClawAngle(limb, shift + 8, partialTick));
    }

    private float interpolateClawAngle(int limb, int shift, float partialTick) {
        return 0.5F * Mth.lerp(partialTick,
                (byte) (previousClawPose[limb] >> shift), (byte) (clawPose[limb] >> shift));
    }

    @Override protected void customServerAiStep() {
        if (!(level() instanceof ServerLevel server)) return;
        Vec3 center = bodyCenter();
        if (patrolCenter == null) patrolCenter = center;
        if (!canSwimAt(server, center)) {
            entityData.set(MOTION, (byte) 0);
            setBend(HammerheadBend.STRAIGHT);
            yawRate = 0;
            pitchRate = 0;
            setDeltaMovement(new Vec3(0, Math.max(-0.38, getDeltaMovement().y - 0.04), 0));
            move(MoverType.SELF, getDeltaMovement());
            return;
        }
        ramCooldown = Math.max(0, ramCooldown - 1);
        noseCooldown = Math.max(0, noseCooldown - 1);
        clawCooldown = Math.max(0, clawCooldown - 1);
        meleeRecoveryTicks = Math.max(0, meleeRecoveryTicks - 1);
        avoidanceTicks = Math.max(0, avoidanceTicks - 1);
        memoryTicks = Math.max(0, memoryTicks - 1);
        shipMemoryTicks = Math.max(0, shipMemoryTicks - 1);
        if (escapeOrigin != null) {
            swimAway(server, center);
            return;
        }
        if (breachCoastTicks > 0) {
            coastIntoBreach(server, center);
            return;
        }
        if (ramChargeTicks > 0) {
            chargeHull(server, center);
            return;
        }
        if (tickCount % 5 == 1) acquireTarget(server, center);

        LivingEntity target = getTarget();
        if (target != null && (!canTarget(target) || memoryTicks == 0)) {
            setTarget(null);
            target = null;
        }
        if (target == null && tickCount % 5 == 1) {
            Vec3 located = shipTarget(server, center);
            if (located != null) {
                lastShipContact = located;
                shipMemoryTicks = 20 * 25;
            }
        }
        if (ramCooldown > 0 && fallback == null && shipMemoryTicks > 0) {
            // Older saves kept the cooldown but did not keep the retreat pose.
            Vec3 away = center.subtract(lastShipContact).normalize();
            if (away.lengthSqr() > 0) {
                fallback = away;
                ramDeparture = away;
                ramContactNormal = away;
                ramHitMovingShip = lastShipContact.equals(VsPilot.shipPosition(server));
            }
        }
        Vec3 targetPoint = target != null ? lastSeen : shipMemoryTicks > 0 ? lastShipContact : null;
        if (strikeTicks > 0 || targetPoint != null) idleSteering = Vec3.ZERO;
        if (strikeTicks == 0 && target != strikeVictim) strikeVictim = null;
        if (strikeTicks > 0) {
            if (!strikeHit) strikeHit = tryStrike(server, center);
            Vec3 heading = getLookAngle();
            if (--strikeTicks == 0) {
                finishStrike(heading);
            }
            swim(server, center, heading, strikeTicks > 0 ? FAST : CRUISE);
        } else if (fallback != null && ramCooldown > 0) {
            swimAwayFromRam(server, center);
        } else if (targetPoint != null) {
            fallback = null;
            Vec3 heading = targetPoint.subtract(center).normalize();
            if (target != null && target == strikeVictim) {
                if (strike == Attack.NOSE && noseCooldown > 0 && (meleeRecoveryTicks > 0 || clawCooldown > 0)) {
                    swim(server, center, followThrough, CRUISE);
                    return;
                }
                if (strike == Attack.CLAW && meleeRecoveryTicks > 0) {
                    swim(server, center, heading, CRUISE);
                    return;
                }
            }
            Vec3 forward = getLookAngle();
            BlockHitResult hullAhead = target == null
                    ? ramContact(server, center, forward, NOSE + RAM_RUN_UP) : null;
            boolean seesHullAhead = hullAhead != null && isShipImpact(server, hullAhead);
            double distanceToHull = seesHullAhead
                    ? worldHit(server, center, hullAhead).subtract(center).dot(forward) : Double.POSITIVE_INFINITY;
            if (seesHullAhead && avoidanceTicks == 0 && ramCooldown == 0
                    && hasOpenRamLane(server, center, forward, hullAhead)) {
                ramChargeTicks = RAM_ATTACK_TICKS;
                ramChargeHeading = forward;
                ramImpulseApplied = false;
                chargeHull(server, center);
                return;
            } else if (target != null && noseCooldown == 0 && !isStunned(target)
                    && noseInRange(server, center, forward, target)) {
                startStrike(Attack.NOSE, target);
            } else if (target != null && clawCooldown == 0 && clawInRange(server, target, 2.5)) {
                startStrike(Attack.CLAW, target);
            }
            if (strikeTicks > 0) strikeHit = tryStrike(server, center);
            if (target == null) {
                // Detect the ship by its core, then steer to the first intervening hull.
                BlockHitResult wall = clip(server, center, targetPoint);
                if (isShipImpact(server, wall)) {
                    heading = worldHit(server, center, wall).subtract(center).normalize();
                }
            }
            boolean coolingDown = target == null ? ramCooldown > 0 || distanceToHull <= NOSE + 2
                    : noseCooldown > 0 && clawCooldown > 0;
            double speed = coolingDown ? CRUISE : FAST;
            swim(server, center, heading, speed, target == null);
        } else {
            fallback = null;
            if (waypoint == null || tickCount % 100 == 1 || center.distanceToSqr(waypoint) < 9) {
                waypoint = patrolCenter.add(random.nextDouble() * 32 - 16,
                        random.nextDouble() * 14 - 7, random.nextDouble() * 32 - 16);
            }
            Vec3 heading = waypoint.subtract(center);
            for (HammerheadEntity other : server.getEntitiesOfClass(HammerheadEntity.class,
                    getBoundingBox().inflate(30), h -> h != this && h.isAlive())) {
                Vec3 offset = other.bodyCenter().subtract(center);
                heading = heading.add(offset.lengthSqr() < 9 ? offset.scale(-2) : offset.scale(0.25));
            }
            // The original idle AI uses the magnitude of accumulated steering
            // as its target speed. One unit is added per 60 Hz reference step.
            idleSteering = idleSteering.add(heading.normalize().scale(REFERENCE_STEPS_PER_TICK * TICK_SECONDS));
            double speed = idleSteering.length();
            Vec3 course = idleSteering.normalize();
            if (speed > CRUISE) idleSteering = course.scale(CRUISE);
            swim(server, center, course, Math.min(speed, CRUISE));
        }
    }

    private void acquireTarget(ServerLevel level, Vec3 center) {
        LivingEntity nearest = null;
        double distance = SIGHT * SIGHT;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class,
                getBoundingBox().inflate(SIGHT), this::canTarget)) {
            Vec3 point = candidate.getBoundingBox().getCenter();
            double distanceSq = point.distanceToSqr(center);
            if (distanceSq < distance && visible(level, center, point)) {
                nearest = candidate;
                distance = distanceSq;
            }
        }
        if (nearest != null) {
            setTarget(nearest);
            lastSeen = nearest.getBoundingBox().getCenter();
            memoryTicks = 60;
        }
    }

    private boolean canTarget(LivingEntity target) {
        return target.isAlive() && target != this && !(target instanceof HammerheadEntity)
                && !(target instanceof Player player && (player.isCreative() || player.isSpectator()))
                && canSwimAt(level(), target.getBoundingBox().getCenter());
    }

    private Vec3 shipTarget(ServerLevel level, Vec3 center) {
        Vec3 ship = VsPilot.shipPosition(level);
        ShipCoreBlockEntity terminal;
        if (ship == null) {
            var core = ShipCores.nearestCore(level, BlockPos.containing(center), 40);
            if (core == null || VsState.isPhysical(level, core.getBlockPos())) return null;
            terminal = core;
            ship = Vec3.atCenterOf(core.getBlockPos());
        } else {
            BlockPos corePos = VsPilot.coreYardPos();
            terminal = corePos != null && level.getBlockEntity(corePos) instanceof ShipCoreBlockEntity core ? core : null;
        }
        if (OceanEnvironment.isInOutpostDryZone(level, ship)) return null;
        double distance = center.distanceToSqr(ship);
        if (terminal != null) {
            int heardRange = Math.max(terminal.sonarCycle().activeNoiseRange(level.getGameTime()),
                    terminal.state() == null ? 0 : SonarCycle.passiveNoiseRange(terminal.state()));
            if (distance <= heardRange * heardRange) return ship;
        }
        if (distance > 40 * 40) return null;
        BlockHitResult hit = clip(level, center, ship);
        if (!isShipImpact(level, hit)) return null;
        return center.distanceToSqr(worldHit(level, center, hit)) <= SIGHT * SIGHT ? ship : null;
    }

    private void swim(ServerLevel level, Vec3 center, Vec3 heading, double speed) {
        swim(level, center, heading, speed, false);
    }

    private void swim(ServerLevel level, Vec3 center, Vec3 heading, double speed, boolean pursuingShip) {
        if (avoidanceTicks > 0 && strikeTicks == 0) heading = avoidanceHeading;
        Vec3 forward = getLookAngle();
        Turn turn = turnToward(heading);

        double response = swimResponse(forward.dot(heading));
        Vec3 movement = getDeltaMovement().lerp(heading.scale(speed), response);
        HammerheadCollision collision = new HammerheadCollision(level, this, center, 0);
        Vec3 previous = position();
        boolean appliedTurn = swimStep(level, collision, center, movement, turn.yaw(), turn.pitch(), Set.of());
        if (appliedTurn) {
            blockedSwimTicks = 0;
        } else if (strikeTicks == 0 && ++blockedSwimTicks >= BLOCKED_STEERING_TICKS) {
            if (pursuingShip) beginRamReposition(center);
            else beginEscape(center);
            swimAway(level, center);
            return;
        } else {
            Vec3 straight = getDeltaMovement().lerp(forward.scale(speed), response);
            if (!swimStep(level, collision, center, straight, getYRot(), getXRot(), Set.of())) {
                if (pursuingShip && isShipImpact(level, ramContact(level, center, forward, NOSE + 1))) {
                    // An ordinary approach reached the plating without a charge.
                    // Peel away before repeated forward steps pin the head there.
                    beginRamReposition(center);
                    swimAway(level, center);
                    return;
                }
                appliedTurn = swimStep(level, collision, center, Vec3.ZERO, turn.yaw(), turn.pitch(), Set.of());
            }
        }
        rememberTurn(turn, appliedTurn);
        syncSwimMotion(position().subtract(previous));
    }

    private Turn turnToward(Vec3 heading) {
        float targetYaw = heading.horizontalDistanceSqr() < 1.0E-6
                ? getYRot() : (float) (Mth.atan2(-heading.x, heading.z) * Mth.RAD_TO_DEG);
        float targetPitch = (float) (-Math.asin(Mth.clamp(heading.y, -1, 1)) * Mth.RAD_TO_DEG);
        float nextYawRate = steerRate(Mth.wrapDegrees(targetYaw - getYRot()), yawRate);
        float nextPitchRate = steerRate(targetPitch - getXRot(), pitchRate);
        float nextPitch = getXRot() + nextPitchRate * TICK_SECONDS;
        float boundedPitch = Mth.clamp(nextPitch, -90, 90);
        return new Turn(getYRot() + nextYawRate * TICK_SECONDS, boundedPitch,
                nextYawRate, nextPitch == boundedPitch ? nextPitchRate : 0);
    }

    private void rememberTurn(Turn turn, boolean applied) {
        yawRate = applied ? turn.yawRate() : 0;
        pitchRate = applied ? turn.pitchRate() : 0;
    }

    private record Turn(float yaw, float pitch, float yawRate, float pitchRate) { }

    private static double swimResponse(double alignment) {
        double response = alignment < 0 ? Mth.clamp((1 + alignment) / 10, 0.01, 0.10) : 0.50;
        // Combine the reference physics steps into one 20 Hz velocity update.
        return 1 - Math.pow(1 - response, REFERENCE_STEPS_PER_TICK);
    }

    private static float steerRate(float angleError, float currentRate) {
        float errorAhead = angleError - currentRate * TURN_PREDICTION_SECONDS;
        float acceleration = errorAhead * TURN_ACCELERATION;
        return (currentRate + acceleration * TICK_SECONDS) / (1 + ANGULAR_DAMPING * TICK_SECONDS);
    }

    private int ramLaneRetryTick = -1;

    private boolean hasOpenRamLane(ServerLevel level, Vec3 center, Vec3 forward, BlockHitResult hit) {
        if (tickCount < ramLaneRetryTick) {
            return false;
        }
        double travel = Math.max(0.15, worldHit(level, center, hit).subtract(center).dot(forward));
        HammerheadCollision collision = new HammerheadCollision(level, this, center, travel);
        boolean open = ramSweep(level, collision, center, forward, travel).hit() != null;
        if (!open) {
            ramLaneRetryTick = tickCount + 4;
        }
        return open;
    }

    private HammerheadCollision.RamSweep ramSweep(ServerLevel level, HammerheadCollision collision,
                                                   Vec3 center, Vec3 heading, double travel) {
        return collision.sweepRam(center, heading, travel, getYRot(), getXRot(), bend,
                cell -> isShipImpact(level, cell));
    }

    private void chargeHull(ServerLevel level, Vec3 center) {
        if (ramCooldown > 0) {
            ramChargeTicks = 0;
            return;
        }
        Vec3 heading = ramChargeHeading;
        double closingSpeed = Math.max(CRUISE, getDeltaMovement().dot(heading));
        double speed = Math.min(RAM_LUNGE_SPEED, closingSpeed + RAM_ACCELERATION);
        BlockHitResult nearHull = ramContact(level, center, heading, NOSE + 2);
        if (!ramImpulseApplied && isShipImpact(level, nearHull)) {
            speed += 0.45;
            ramImpulseApplied = true;
        } else if (ramImpulseApplied) {
            speed = Math.max(speed, closingSpeed);
        }
        HammerheadCollision collision = new HammerheadCollision(level, this, center, 0);
        var sweep = ramSweep(level, collision, center, heading, speed);
        double advanced = sweep.distance();
        Vec3 movement = heading.scale(advanced);
        setPos(position().add(movement));
        syncSwimMotion(movement);
        BlockHitResult hit = sweep.hit();
        if (hit != null) {
            Vec3 impact = worldHit(level, center, hit);
            ramChargeTicks = 0;
            ramCooldown = cooldown(10, 0.10);
            BarotraumaMod.LOGGER.info("Hammerhead {} ram at tick {} in {} against {} (cooldown {} ticks)",
                    getUUID(), level.getGameTime(), level.dimension().location(), hit.getBlockPos(), ramCooldown);
            hitHull(level, hit, impact);
            Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
            if (!impact.equals(hit.getLocation())) {
                normal = VsPilot.shipyardPointToWorld(level, hit.getBlockPos(), hit.getLocation().add(normal))
                        .subtract(impact).normalize();
            }
            // Resolve the impact in world space, including rotated VS hulls.
            // The head slips along the plating while the torso carries clear.
            Vec3 tangent = heading.subtract(normal.scale(heading.dot(normal)));
            ramSlide = tangent.scale(speed);
            if (tangent.lengthSqr() < 0.0025) {
                Vec3 side = Vec3.directionFromRotation(0, getYRot() - 90);
                tangent = side.subtract(normal.scale(side.dot(normal)));
            }
            tangent = tangent.normalize();
            fallback = normal;
            ramContactNormal = normal;
            ramHitMovingShip = VsState.isPhysical(level, hit.getBlockPos());
            Vec3 departure = tangent.scale(0.9).add(normal.scale(0.45)).normalize();
            ramDeparture = departure;
            if (HullBlock.isBreached(level.getBlockState(hit.getBlockPos()))) {
                breachCoastTicks = BREACH_COAST_TICKS;
                setDeltaMovement(heading.scale(speed));
                return;
            }
            clawImpact = Math.max(0, -heading.dot(normal) * speed);
            startRamRecovery();
        } else if (advanced + 1.0E-6 < speed || --ramChargeTicks == 0) {
            BarotraumaMod.LOGGER.debug("Hammerhead {} repositioning before impact at tick {} (moved: {} of {})",
                    getUUID(), level.getGameTime(), advanced, speed);
            ramChargeTicks = 0;
            beginRamReposition(bodyCenter());
            if (advanced == 0) swimAway(level, bodyCenter());
        }
    }

    private void coastIntoBreach(ServerLevel level, Vec3 center) {
        HammerheadCollision collision = new HammerheadCollision(level, this, center, 0);
        // Re-read the actual shapes after damage. The next plate, an internal
        // bulkhead or the sides of a narrow hole can still stop the hammer.
        double speed = getDeltaMovement().length() * 0.86;
        for (double distance = speed; distance >= 0.06; distance *= 0.5) {
            Vec3 movement = ramChargeHeading.scale(distance);
            if (swimStep(level, collision, center, movement, getYRot(), getXRot(), Set.of())) {
                syncSwimMotion(movement);
                if (--breachCoastTicks == 0) finishBreachCoast(movement);
                return;
            }
        }
        finishBreachCoast(getDeltaMovement());
        swimAwayFromRam(level, center);
    }

    private void finishBreachCoast(Vec3 velocity) {
        breachCoastTicks = 0;
        ramSlide = velocity.subtract(fallback.scale(velocity.dot(fallback)));
        startRamRecovery();
    }

    private void startRamRecovery() {
        // Contact removes inward velocity. The surviving slide feeds into the
        // same steering response on the next tick.
        syncSwimMotion(ramSlide);
    }

    private boolean hasRamRetreatClearance(ServerLevel level, HammerheadCollision collision, Vec3 center) {
        // Check the swept body before committing to retreat into a nearby wall.
        for (int step = 1; step <= 5; step++) {
            Vec3 point = center.add(fallback.scale(step * CRUISE));
            if (!canSwimAt(level, point) || !collision.clear(point, getYRot(), getXRot(), bend, Set.of())) {
                return false;
            }
        }
        return true;
    }

    private void swimAwayFromRam(ServerLevel level, Vec3 center) {
        HammerheadCollision collision = new HammerheadCollision(level, this, center, 0);
        if (getDeltaMovement().dot(fallback) <= 0
                && !hasRamRetreatClearance(level, collision, center)) {
            beginEscape(center);
            swimAway(level, center);
            return;
        }
        Vec3 away = ramRetreatAxis(level, center);
        // Swimming against the body's facing builds very little speed. Keep
        // the initial side bias near contact and let it fade as the body turns.
        double alignment = getLookAngle().dot(fallback);
        Vec3 course = fallback.lerp(ramDeparture, Math.max(0, -alignment));
        // A detour or a moving ship can make the old tangent point back at
        // the hull. Keep a small outward component before applying steering.
        course = course.add(away.scale(Math.max(0, 0.15 - course.dot(away)))).normalize();
        // The full-sized swept model needs some visible outward movement
        // while it is still nearly square to the plate.
        double response = Math.max(0.20, swimResponse(alignment));
        Vec3 momentum = getDeltaMovement();
        momentum = momentum.subtract(away.scale(Math.min(0, momentum.dot(away))));
        // Let the torso lead the turn. The velocity follows on a separate,
        // slower curve so crossing alignment zero cannot snap the swim path.
        double speed = Mth.lerp(response, momentum.length(), CRUISE);
        Vec3 movement = turnRamVelocity(momentum, course).scale(speed);
        Turn turn = turnToward(course);
        boolean turned = swimStep(level, collision, center, movement, turn.yaw(), turn.pitch(), Set.of());
        if (!turned && !swimStep(level, collision, center, movement, getYRot(), getXRot(), Set.of(), false)) {
            beginEscape(center);
            swimAway(level, center);
            return;
        }
        rememberTurn(turn, turned);
        syncSwimMotion(movement);
    }

    private static Vec3 turnRamVelocity(Vec3 momentum, Vec3 course) {
        if (momentum.lengthSqr() < 1.0E-6) return course;
        Vec3 heading = momentum.normalize();
        double dot = Mth.clamp(heading.dot(course), -1, 1);
        if (dot >= Math.cos(RAM_DEPARTURE_TURN)) return course;
        Vec3 side = course.subtract(heading.scale(dot)).normalize();
        return heading.scale(Math.cos(RAM_DEPARTURE_TURN)).add(side.scale(Math.sin(RAM_DEPARTURE_TURN)));
    }

    private Vec3 ramRetreatAxis(ServerLevel level, Vec3 center) {
        if (ramCooldown == 0 || ramContactNormal == null) return Vec3.ZERO;
        if (ramHitMovingShip) {
            Vec3 ship = VsPilot.shipPosition(level);
            if (ship != null) {
                Vec3 away = center.subtract(ship).normalize();
                if (away.lengthSqr() > 0) return away;
            }
        }
        return ramContactNormal;
    }

    private void beginRamReposition(Vec3 center) {
        beginEscape(center);
        keepFacingDuringEscape = true;
    }

    private void beginEscape(Vec3 center) {
        keepFacingDuringEscape = false;
        escapeOrigin = center;
        escapeGoal = null;
        escapeReplanTick = tickCount;
        blockedSwimTicks = 0;
        yawRate = 0;
        pitchRate = 0;
        avoidanceTicks = 0;
        waypoint = null;
        idleSteering = Vec3.ZERO;
    }

    private void swimAway(ServerLevel level, Vec3 center) {
        Vec3 away = ramRetreatAxis(level, center);
        if (escapeGoal != null && escapeGoal.subtract(center).dot(away) < -1.0E-6) {
            escapeGoal = null;
            escapeReplanTick = tickCount;
        }
        boolean planning = escapeGoal == null && tickCount >= escapeReplanTick;
        if (escapeGoal == null && !planning) {
            syncSwimMotion(Vec3.ZERO);
            return;
        }
        HammerheadCollision collision = new HammerheadCollision(level, this, center, planning ? ESCAPE_DISTANCE : 0);
        Set<HammerheadCollision.Contact> overlap = collision.contacts(center, getYRot(), getXRot(), bend);
        if (planning) {
            escapeGoal = findEscapeGoal(level, collision, center, overlap, away);
            if (escapeGoal == null) {
                escapeReplanTick = tickCount + 8;
                syncSwimMotion(Vec3.ZERO);
                return;
            }
        }

        Vec3 remaining = escapeGoal.subtract(center);
        double distance = remaining.length();
        Vec3 direction = remaining.normalize();
        // Keep only momentum along the already checked route. Residual
        // momentum toward a wall cannot be carried into the retreat.
        double currentSpeed = Math.max(0, getDeltaMovement().dot(direction));
        double retreatSpeed = Mth.lerp(swimResponse(1), currentSpeed, CRUISE);
        Vec3 movement = direction.scale(Math.min(retreatSpeed, distance));
        // Start turning while moving away as soon as the swept body fits.
        // Keep the pose when peeling an existing overlap out of the hull.
        Turn turn = turnToward(direction);
        boolean turned = !keepFacingDuringEscape && overlap.isEmpty()
                && center.distanceToSqr(escapeOrigin) >= MIN_RETREAT_BEFORE_TURN * MIN_RETREAT_BEFORE_TURN
                && swimStep(level, collision, center, movement, turn.yaw(), turn.pitch(), Set.of());
        rememberTurn(turn, turned);
        if (!turned && !swimStep(level, collision, center, movement, getYRot(), getXRot(), overlap, false)) {
            escapeGoal = null;
            escapeReplanTick = tickCount + 1;
            syncSwimMotion(Vec3.ZERO);
            return;
        }
        syncSwimMotion(movement);
        if (distance > retreatSpeed + 1.0E-6) return;

        escapeGoal = null;
        escapeReplanTick = tickCount + 1;
        if (bodyCenter().distanceToSqr(escapeOrigin) >= MIN_ESCAPE_DISTANCE * MIN_ESCAPE_DISTANCE) {
            finishEscape(direction);
        }
    }

    private void finishEscape(Vec3 direction) {
        escapeOrigin = null;
        avoidanceHeading = direction;
        avoidanceTicks = keepFacingDuringEscape ? 0 : 24;
        keepFacingDuringEscape = false;
        if (fallback != null && ramCooldown > 0) {
            fallback = direction;
            ramDeparture = direction;
        }
    }

    @Nullable
    private Vec3 findEscapeGoal(ServerLevel level, HammerheadCollision collision, Vec3 center,
                               Set<HammerheadCollision.Contact> overlap, Vec3 away) {
        Vec3 back = getLookAngle().reverse();
        Vec3 side = Vec3.directionFromRotation(0, getYRot() - 90);
        Vec3 up = new Vec3(0, 1, 0);
        Vec3[] routes = {back, back.add(side), back.subtract(side), side, side.reverse(),
                back.add(up), back.subtract(up), up, up.reverse(), side.subtract(back),
                side.reverse().subtract(back), back.reverse(), away};
        if (keepFacingDuringEscape) {
            routes = new Vec3[]{side, side.reverse(), back.add(side), back.subtract(side),
                    up, up.reverse(), back.add(up), back.subtract(up), back};
        }
        Vec3 fromTrap = center.subtract(escapeOrigin);
        double maxBacktrack = -0.25 * fromTrap.length();
        Vec3 best = null;
        int longestClear = 0;
        int probeBudget = 160;
        for (Vec3 route : routes) {
            if (probeBudget <= 0) break;
            if (route.lengthSqr() < 1.0E-6) continue;
            Vec3 axis = route.normalize();
            // When a later leg gets blocked, don't spend the next leg going back
            // into the same corner. A perpendicular route can still get farther out.
            if (fromTrap.dot(axis) < maxBacktrack || axis.dot(away) < -1.0E-6) continue;
            int clearSteps = 0;
            Set<HammerheadCollision.Contact> remaining = overlap;
            for (int step = 1; step <= ESCAPE_PROBE_STEPS && probeBudget > 0; step++) {
                probeBudget--;
                Vec3 point = center.add(axis.scale(step * CRUISE));
                if (!canSwimAt(level, point) || !collision.clear(point, getYRot(), getXRot(), bend, remaining)) break;
                if (!remaining.isEmpty()) {
                    probeBudget--;
                    remaining = collision.contacts(point, getYRot(), getXRot(), bend);
                }
                if (remaining.isEmpty()) clearSteps = step;
            }
            if (clearSteps == ESCAPE_PROBE_STEPS) return center.add(axis.scale(ESCAPE_DISTANCE));
            if (clearSteps > longestClear && clearSteps * CRUISE >= MIN_ESCAPE_LEG) {
                longestClear = clearSteps;
                best = center.add(axis.scale(clearSteps * CRUISE));
            }
        }
        return best;
    }

    private void syncSwimMotion(Vec3 actual) {
        double speedSquared = actual.lengthSqr();
        byte mode = 0;
        if (speedSquared >= 0.0025) {
            mode = speedSquared > FAST_ANIMATION_SPEED * FAST_ANIMATION_SPEED ? (byte) 2 : (byte) 1;
        }
        entityData.set(MOTION, mode);
        setDeltaMovement(actual);
    }

    private boolean swimStep(ServerLevel level, HammerheadCollision collision, Vec3 center,
                             Vec3 movement, float yaw, float pitch, Set<HammerheadCollision.Contact> allowed) {
        return swimStep(level, collision, center, movement, yaw, pitch, allowed, true);
    }

    private boolean swimStep(ServerLevel level, HammerheadCollision collision, Vec3 center,
                             Vec3 movement, float yaw, float pitch, Set<HammerheadCollision.Contact> allowed,
                             boolean steerBody) {
        float yawDelta = Mth.wrapDegrees(yaw - getYRot());
        float pitchDelta = pitch - getXRot();
        HammerheadBend steering = steerBody ? bendSteering.steer(yawDelta, pitchDelta) : bendSteering;
        HammerheadBend nextBend = HammerheadBend.unpack(steering.pack(), bend.stroke());
        boolean turning = Math.abs(yawDelta) + Math.abs(pitchDelta) > 0.01F;
        double bendTravel = bend.sweepDistance(nextBend);
        if (!turning && bendTravel == 0 && movement.lengthSqr() < 1.0E-6) return false;
        Vec3 end = center.add(movement);
        if (!canSwimAt(level, end)) return false;
        // A few degrees of rotation at the pivot can move the tail several times
        // farther than the creature translates in the same tick.
        double tipTravel = movement.length() + 13 * Math.toRadians(Math.hypot(yawDelta, pitchDelta)) + bendTravel;
        int steps = Math.max(1, Mth.ceil(tipTravel / 0.42));
        for (int step = 1; step <= steps; step++) {
            float part = (float) step / steps;
            if (!collision.clear(center.add(movement.scale(part)), getYRot() + yawDelta * part,
                    getXRot() + pitchDelta * part, bend.lerp(nextBend, part), allowed)) return false;
        }
        // The hull/terrain checks above include the whole body. Do not let the
        // vanilla center box slide along a different path from the one we checked.
        setPos(position().add(movement));
        setYRot(yaw);
        setXRot(pitch);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setBend(steering);
        return true;
    }

    private void advanceTailStroke(ServerLevel level, double distance) {
        boolean fast = entityData.get(MOTION) == 2;
        swimPhase += Math.min(distance, 1.6) * 2 * Math.PI / (fast ? 18 : 24);
        HammerheadBend.Stroke target = distance < 0.01 ? HammerheadBend.Stroke.REST
                : HammerheadBend.Stroke.sample(swimPhase, fast);
        var stroke = bend.stroke().lerp(target, 0.55F);
        int packed = stroke.pack();
        if (packed == entityData.get(STROKE)) return;
        HammerheadBend candidate = bend.withStroke(HammerheadBend.Stroke.unpack(packed));
        Vec3 center = bodyCenter();
        HammerheadCollision collision = new HammerheadCollision(level, this, center, 0);
        int steps = Math.max(1, Mth.ceil(bend.sweepDistance(candidate) / 0.42));
        for (int i = 1; i <= steps; i++) {
            if (!collision.clear(center, getYRot(), getXRot(), bend.lerp(candidate, (float) i / steps), Set.of())) return;
        }
        bend = candidate;
        entityData.set(STROKE, packed);
    }

    private void setBend(HammerheadBend steering) {
        bendSteering = steering;
        int encoded = steering.pack();
        bend = HammerheadBend.unpack(encoded, bend.stroke());
        entityData.set(BEND, encoded);
    }

    public HammerheadBend bend(float partialTick) {
        return level().isClientSide ? previousBend.lerp(bend, partialTick) : bend;
    }

    public static boolean canSwimAt(Level level, Vec3 point) {
        BlockPos cell = BlockPos.containing(point);
        return level.hasChunkAt(cell) && OceanEnvironment.isOpenOceanWater(level, point);
    }

    private boolean noseInRange(ServerLevel level, Vec3 center, Vec3 forward, LivingEntity target) {
        Vec3 point = target.getBoundingBox().getCenter();
        Vec3 nose = center.add(forward.scale(NOSE));
        // The contact point is already in front. A second cone at the nose
        // would reject nearby targets slightly off-center during a turn.
        return nose.distanceToSqr(point) <= 1 && visible(level, center, point);
    }

    private boolean inRange(ServerLevel level, Vec3 contact, LivingEntity target, double distance) {
        Vec3 point = target.getBoundingBox().getCenter();
        Vec3 offset = point.subtract(contact);
        return offset.lengthSqr() <= distance * distance && visible(level, bodyCenter(), point)
                && (offset.lengthSqr() < 0.1 || offset.normalize().dot(getLookAngle()) >= ATTACK_ALIGNMENT);
    }

    private boolean clawInRange(ServerLevel level, LivingEntity target, double reach) {
        for (HammerheadPart part : parts) {
            if (part.region == Region.CLAW && inRange(level, part.contact(bodyCenter()), target, reach)) return true;
        }
        return false;
    }

    private void startStrike(Attack attack, @Nullable LivingEntity victim) {
        strike = attack;
        strikeVictim = victim;
        strikeTicks = attack == Attack.CLAW ? 4 : 5;
    }

    private boolean tryStrike(ServerLevel level, Vec3 center) {
        Vec3 forward = getLookAngle();
        LivingEntity victim = strikeVictim;
        switch (strike) {
            case NOSE -> {
                if (victim == null || !canTarget(victim) || isStunned(victim)
                        || !noseInRange(level, center, forward, victim)) return false;
                injure(victim, true);
                return true;
            }
            case CLAW -> {
                if (victim == null || !canTarget(victim) || !clawInRange(level, victim, 2)) return false;
                injure(victim, false);
                return true;
            }
        }
        return false;
    }

    private BlockHitResult ramContact(ServerLevel level, Vec3 center, Vec3 forward, double reach) {
        // Probe both cheeks so a glancing blow can contact the hull too.
        Vec3 side = new Vec3(forward.z, 0, -forward.x).normalize().scale(1.45);
        Vec3 end = center.add(forward.scale(reach));
        BlockHitResult hit = clip(level, center, end);
        if (hit.getType() != HitResult.Type.MISS) return hit;
        hit = clip(level, center.add(side), end.add(side));
        if (hit.getType() != HitResult.Type.MISS) return hit;
        return clip(level, center.subtract(side), end.subtract(side));
    }

    private void finishStrike(Vec3 forward) {
        switch (strike) {
            case NOSE -> {
                noseCooldown = cooldown(10, 0.10);
                meleeRecoveryTicks = 40;
                followThrough = forward;
            }
            case CLAW -> {
                clawCooldown = cooldown(3, 0.25);
                meleeRecoveryTicks = 20;
            }
        }
        strikeHit = false;
    }

    private static boolean isStunned(LivingEntity target) {
        if (!(target instanceof Player player)) return false;
        var afflictions = MedicalCapabilities.container(player);
        return afflictions != null && afflictions.totalStrength(AfflictionType.STUN) > 0;
    }

    private int cooldown(double seconds, double variance) {
        return (int) Math.round(seconds * 20 * (1 + (2 * random.nextDouble() - 1) * variance));
    }

    private void injure(LivingEntity target, boolean nose) {
        if (target instanceof ServerPlayer player) {
            var afflictions = MedicalCapabilities.container(player);
            if (afflictions != null) {
                afflictions.add(nose ? AfflictionType.BLUNT_TRAUMA : AfflictionType.LACERATIONS, Limb.TORSO, nose ? 120 : 50);
                if (!nose) afflictions.add(AfflictionType.BLEEDING, Limb.TORSO, 50);
                afflictions.add(AfflictionType.STUN, Limb.TORSO, nose ? 3 : 0.3);
            }
        } else {
            target.hurt(damageSources().mobAttack(this), nose ? 120 : 50);
        }
        target.push(getLookAngle().x * 0.65, 0.08, getLookAngle().z * 0.65);
        target.hurtMarked = true;
    }

    private static boolean isShipImpact(ServerLevel level, BlockHitResult hit) {
        return hit.getType() == HitResult.Type.BLOCK && isShipImpact(level, hit.getBlockPos());
    }

    private static boolean isShipImpact(ServerLevel level, BlockPos cell) {
        return (ModShipBlocks.isRepairableHull(level.getBlockState(cell))
                || level.getBlockEntity(cell) instanceof RepairTarget)
                && (VsState.isPhysical(level, cell) || ShipCores.coreOwning(level, cell, 64) != null);
    }

    private static void hitHull(ServerLevel level, BlockHitResult hit, Vec3 impact) {
        BlockPos cell = hit.getBlockPos();
        if (level.getBlockEntity(cell) instanceof RepairTarget hardware) hardware.damage(60);
        if (VsState.isPhysical(level, cell)) {
            VsPilot.damageHullAtImpact(level, cell, RAM_DAMAGE);
            VsState.damageExplosion(level, impact, SHOCKWAVE_RADIUS, SHOCKWAVE_DAMAGE);
        } else {
            var core = ShipCores.coreOwning(level, cell, 64);
            if (core != null) {
                core.damageBlock(level, cell, RAM_DAMAGE, null);
                core.applyExplosion(level, BlockPos.betweenClosedStream(
                        BlockPos.containing(impact.subtract(3, 3, 3)),
                        BlockPos.containing(impact.add(3, 3, 3))).map(BlockPos::immutable).toList(),
                        impact, SHOCKWAVE_RADIUS, SHOCKWAVE_DAMAGE);
            }
        }
        for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class,
                new AABB(impact, impact).inflate(SHOCKWAVE_RADIUS))) {
            if (player.isCreative() || player.isSpectator()
                    || player.position().distanceToSqr(impact) > SHOCKWAVE_RADIUS * SHOCKWAVE_RADIUS
                    || !OceanEnvironment.isInsideShipCompartment(level, player.position())) continue;
            var afflictions = MedicalCapabilities.container(player);
            if (afflictions != null) afflictions.add(AfflictionType.STUN, Limb.TORSO, 3);
        }
        level.sendParticles(ParticleTypes.BUBBLE, impact.x, impact.y, impact.z, 18, 0.55, 0.55, 0.55, 0.04);
    }

    private BlockHitResult clip(Level level, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
    }

    private boolean visible(Level level, Vec3 from, Vec3 to) {
        return clip(level, from, to).getType() == HitResult.Type.MISS;
    }

    private static Vec3 worldHit(Level level, Vec3 from, BlockHitResult hit) {
        Vec3 position = hit.getLocation();
        Vec3 transformed = VsPilot.shipyardPointToWorld(level, hit.getBlockPos(), position);
        return transformed.distanceToSqr(from) < position.distanceToSqr(from) ? transformed : position;
    }

    Vec3 bodyCenter() { return position().add(0, BODY_HEIGHT / 2, 0); }

    public void markEncounter(long roundStart) { encounterRound = roundStart; }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (source.is(DamageTypes.MAGIC) && hasEffect(MobEffects.POISON) && source.getEntity() == null) {
            damage *= 0.6F;
        }
        boolean hurt = super.hurt(source, damage);
        if (hurt && !level().isClientSide && isAlive() && source.getEntity() instanceof LivingEntity attacker
                && canTarget(attacker)) {
            setTarget(attacker);
            lastSeen = attacker.getBoundingBox().getCenter();
            memoryTicks = 60;
        }
        return hurt;
    }

    boolean hurtPart(Region region, DamageSource source, float damage) {
        boolean burn = source.is(DamageTypeTags.IS_FIRE);
        float multiplier = switch (region) {
            case HEAD -> headArmorFaces(source) ? (burn ? 0.25F : 0.10F) : 1;
            case TAIL -> burn ? 1 : 0.75F;
            case CLAW -> 0.50F;
        };
        return hurt(source, damage * multiplier);
    }

    private boolean headArmorFaces(DamageSource source) {
        if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile projectile) {
            return projectile.getDeltaMovement().dot(getLookAngle()) <= 0;
        }
        Vec3 origin = source.getSourcePosition();
        return origin == null || origin.subtract(parts[0].contact(bodyCenter())).dot(getLookAngle()) >= 0;
    }

    @Override public void die(DamageSource cause) {
        boolean wasDead = dead;
        Vec3 velocity = getDeltaMovement();
        super.die(cause);
        if (!level().isClientSide && !wasDead && dead) {
            fillCorpseInventory(random.nextInt(4) == 0);
            corpseVelocity = velocity;
            bendSteering = bend;
            entityData.set(MOTION, (byte) 0);
            setDeltaMovement(Vec3.ZERO);
        }
    }

    private void fillCorpseInventory(boolean ribs) {
        corpseItems.setStackInSlot(0, new ItemStack(ModItems.SWIM_BLADDER.get()));
        corpseItems.setStackInSlot(1, new ItemStack(ribs ? ModItems.HAMMERHEAD_RIBS.get() : ModItems.ALIEN_BLOOD.get()));
    }

    @Override protected void tickDeath() {
        deathTime = Math.min(DYING_TICKS, deathTime + 1);
        if (level() instanceof ServerLevel server) tickCorpse(server);
    }

    private void tickCorpse(ServerLevel server) {
        Vec3 center = bodyCenter();
        Vec3 pull = Vec3.ZERO;
        UUID corpseDragger = entityData.get(CORPSE_DRAGGER).orElse(null);
        if (corpseDragger != null) {
            Player player = server.getPlayerByUUID(corpseDragger);
            Vec3 grip = corpseGrip(grabbedPart);
            if (player == null || !player.isAlive() || player.isSpectator() || player.level() != server
                    || grip.distanceToSqr(player.position()) > DRAG_RELEASE_DISTANCE * DRAG_RELEASE_DISTANCE) {
                if (player != null) tellCorpseDrag(player, "released");
                entityData.set(CORPSE_DRAGGER, Optional.empty());
            } else {
                Vec3 tether = player.getBoundingBox().getCenter().subtract(grip);
                double stretch = tether.length() - dragSlack;
                if (stretch > 0) pull = tether.normalize().scale(Math.min(0.42, stretch * 0.20));
            }
        }

        if (corpseResting && pull.lengthSqr() == 0 && tickCount % 5 != 0) return;
        boolean submerged = isInWater() || OceanEnvironment.isSubmerged(server, center);
        Vec3 movement = corpseVelocity.scale(submerged ? 0.68 : 0.83)
                .add(pull).add(0, submerged ? -0.012 : -0.045, 0);
        double maxSpeed = 0.43;
        if (movement.lengthSqr() > maxSpeed * maxSpeed) movement = movement.normalize().scale(maxSpeed);
        float roll = entityData.get(CORPSE_ROLL);
        float lateral = (float) movement.dot(Vec3.directionFromRotation(0, getYRot() - 90));
        float nextRoll = Mth.lerp(0.20F, roll, Mth.clamp(-lateral * 30, -MAX_CORPSE_BANK, MAX_CORPSE_BANK));
        if (Math.abs(nextRoll) < 0.05F) nextRoll = 0;
        // A brief opposing head/tail motion dies away as the body coasts and the joints relax.
        float strength = 1 - deathTime / (float) DYING_TICKS;
        float twitch = 9 * strength * Mth.sin(deathTime * 0.48F);
        HammerheadBend relaxed = bendSteering.lerp(HammerheadBend.dying(twitch), 0.27F);
        int jointPose = relaxed.pack();
        int tailStroke = relaxed.stroke().pack();
        HammerheadBend candidate = HammerheadBend.unpack(jointPose, HammerheadBend.Stroke.unpack(tailStroke));
        HammerheadCollision collision = new HammerheadCollision(server, this, center, maxSpeed);
        Set<HammerheadCollision.Contact> allowed = collision.corpseContacts(center, getYRot(), getXRot(), roll, bend);
        // Keep the relaxed pose in the same hull collision space as the moving corpse.
        if (collision.corpseClear(center, getYRot(), getXRot(), nextRoll, candidate, allowed)) {
            roll = nextRoll;
            bendSteering = relaxed;
            bend = candidate;
            entityData.set(CORPSE_ROLL, roll);
            entityData.set(BEND, jointPose);
            entityData.set(STROKE, tailStroke);
        }
        Vec3 advanced = Vec3.ZERO;
        int steps = Math.max(1, Mth.ceil(movement.length() / 0.15));
        Vec3 step = movement.scale(1.0 / steps);
        for (int i = 0; i < steps; i++) {
            Vec3 next = center.add(advanced);
            if (canMoveCorpse(server, collision, next.add(step), roll, allowed)) {
                advanced = advanced.add(step);
                continue;
            }
            // When settling or towing along a wall, preserve motion along its free axes.
            for (Vec3 axis : List.of(new Vec3(step.x, 0, 0), new Vec3(0, 0, step.z), new Vec3(0, step.y, 0))) {
                if (axis.lengthSqr() > 0
                        && canMoveCorpse(server, collision, center.add(advanced).add(axis), roll, allowed)) {
                    advanced = advanced.add(axis);
                }
            }
        }
        if (advanced.lengthSqr() > 0) setPos(position().add(advanced));
        corpseVelocity = advanced;
        corpseResting = advanced.lengthSqr() == 0 && deathTime >= DYING_TICKS;
    }

    private boolean canMoveCorpse(ServerLevel server, HammerheadCollision collision, Vec3 center, float roll,
                                  Set<HammerheadCollision.Contact> allowed) {
        BlockPos pos = BlockPos.containing(center);
        return !server.isOutsideBuildHeight(pos) && server.hasChunkAt(pos)
                && collision.corpseClear(center, getYRot(), getXRot(), roll, bend, allowed);
    }

    public float corpseRoll(float partialTick) {
        return level().isClientSide ? Mth.lerp(partialTick, previousCorpseRoll, currentCorpseRoll)
                : entityData.get(CORPSE_ROLL);
    }

    private Vec3 corpseGrip(int part) {
        return part < 0 ? bodyCenter() : parts[part].contact(bodyCenter());
    }

    public boolean canAccessCorpse(Player player) {
        if (!isDeadOrDying() || isRemoved() || !player.isAlive() || player.isSpectator()
                || player.level() != level()) return false;
        Vec3 eye = player.getEyePosition();
        if (canReachCorpseBox(eye, getBoundingBox())) return true;
        for (HammerheadPart part : parts) {
            if (canReachCorpseBox(eye, part.getBoundingBox())) return true;
        }
        return false;
    }

    private boolean canReachCorpseBox(Vec3 eye, AABB box) {
        Vec3 closest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ));
        return eye.distanceToSqr(closest) <= CORPSE_REACH * CORPSE_REACH
                && clip(level(), eye, closest).getType() == HitResult.Type.MISS;
    }

    public HammerheadCorpseMenu createCorpseMenu(int id, Inventory inventory) {
        return new HammerheadCorpseMenu(id, inventory, this, corpseItems);
    }

    private static void tellCorpseDrag(Player player, String key) {
        player.displayClientMessage(Component.translatable("interaction.barotrauma.hammerhead_corpse." + key,
                Component.keybind("key.barotrauma.hammerhead_corpse")), true);
    }

    @Nullable
    public static HammerheadEntity corpseDragParent(@Nullable Entity target) {
        if (target instanceof HammerheadPart limb) return limb.getParent();
        return target instanceof HammerheadEntity hammerhead ? hammerhead : null;
    }

    private boolean isCorpseDragReachable(Player player, Entity target) {
        return isDeadOrDying() && !isRemoved()
                && canReachCorpseBox(player.getEyePosition(), target.getBoundingBox());
    }

    public boolean canStartCorpseDrag(Player player, Entity target) {
        return isCorpseDragReachable(player, target) && entityData.get(CORPSE_DRAGGER).isEmpty()
                && draggedCorpse(player) == null;
    }

    @Nullable
    private static HammerheadEntity draggedCorpse(Player player) {
        // The grab point can be on the tail, well away from the entity's center.
        for (HammerheadEntity corpse : player.level().getEntitiesOfClass(HammerheadEntity.class,
                player.getBoundingBox().inflate(DRAG_RELEASE_DISTANCE + 14))) {
            if (corpse.entityData.get(CORPSE_DRAGGER).filter(player.getUUID()::equals).isPresent()) {
                return corpse;
            }
        }
        return null;
    }

    public static boolean toggleCorpseDrag(ServerLevel level, Player player, int targetId) {
        if (!player.isAlive() || player.isSpectator() || player.level() != level) return false;
        HammerheadEntity dragged = draggedCorpse(player);
        if (dragged != null) {
            dragged.entityData.set(CORPSE_DRAGGER, Optional.empty());
            tellCorpseDrag(player, "released");
            return true;
        }

        Entity target = level.getEntityOrPart(targetId);
        HammerheadEntity corpse = corpseDragParent(target);
        if (corpse == null || !corpse.isCorpseDragReachable(player, target)) return false;
        if (corpse.entityData.get(CORPSE_DRAGGER).isPresent()) {
            tellCorpseDrag(player, "busy");
            return false;
        }

        int part = target instanceof HammerheadPart ? target.getId() - corpse.getId() - 1 : -1;
        corpse.grabbedPart = part;
        corpse.entityData.set(CORPSE_DRAGGER, Optional.of(player.getUUID()));
        corpse.dragSlack = Mth.clamp(player.getBoundingBox().getCenter().distanceTo(corpse.corpseGrip(part)), 1.5, 3.5);
        tellCorpseDrag(player, "grabbed");
        return true;
    }

    private InteractionResult interactCorpse(Player player, InteractionHand hand, int part) {
        if (!isDeadOrDying() || player.isSpectator() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        AABB box = part < 0 ? getBoundingBox() : parts[part].getBoundingBox();
        if (!canAccessCorpse(player) || !canReachCorpseBox(player.getEyePosition(), box)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) {
            NetworkHooks.openScreen(serverPlayer, new SimpleMenuProvider((id, inventory, owner) ->
                    createCorpseMenu(id, inventory), Component.translatable("container.barotrauma.hammerhead_corpse")));
        }
        return InteractionResult.CONSUME;
    }

    @Override public InteractionResult interactAt(Player player, Vec3 hit, InteractionHand hand) {
        return interactCorpse(player, hand, -1);
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (isDeadOrDying()) {
            tag.put("CorpseItems", corpseItems.serializeNBT());
            tag.putFloat("CorpseBank", entityData.get(CORPSE_ROLL));
            tag.putInt("CorpseBend", bend.pack());
            tag.putInt("CorpseStroke", bend.stroke().pack());
            writeVector(tag, "CorpseVelocity", corpseVelocity);
        } else {
            tag.putInt("RamCooldown", ramCooldown);
            if (ramCooldown > 0 && fallback != null) {
                writeVector(tag, "RamRetreat", fallback);
                if (ramDeparture != null) writeVector(tag, "RamDeparture", ramDeparture);
                if (ramContactNormal != null) {
                    writeVector(tag, "RamNormal", ramContactNormal);
                    tag.putBoolean("RamMovingShip", ramHitMovingShip);
                }
            }
            if (ramChargeHeading != null && (ramChargeTicks > 0 || breachCoastTicks > 0)) {
                writeVector(tag, "RamHeading", ramChargeHeading);
                tag.putInt("RamChargeTicks", ramChargeTicks);
                tag.putBoolean("RamImpulseApplied", ramImpulseApplied);
                tag.putInt("BreachCoastTicks", breachCoastTicks);
            }
        }
        tag.putLong("EncounterRound", encounterRound);
        tag.putInt("NoseCooldown", noseCooldown);
        tag.putInt("ClawCooldown", clawCooldown);
        if (patrolCenter != null) writeVector(tag, "Patrol", patrolCenter);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (isDeadOrDying()) {
            if (tag.contains("CorpseItems")) {
                corpseItems.deserializeNBT(tag.getCompound("CorpseItems"));
            } else if (tag.getByte("CorpseLoot") > 0) {
                fillCorpseInventory(tag.getByte("CorpseLoot") == 2);
            }
            float bank = tag.getFloat("CorpseBank");
            entityData.set(CORPSE_ROLL, Float.isFinite(bank) ? Mth.clamp(bank, -MAX_CORPSE_BANK, MAX_CORPSE_BANK) : 0);
            entityData.set(BEND, tag.getInt("CorpseBend"));
            entityData.set(STROKE, tag.getInt("CorpseStroke"));
            bend = HammerheadBend.unpack(entityData.get(BEND), HammerheadBend.Stroke.unpack(entityData.get(STROKE)));
            bendSteering = bend;
            corpseVelocity = readVector(tag, "CorpseVelocity");
        } else {
            restoreRam(tag);
        }
        encounterRound = tag.contains("EncounterRound") ? tag.getLong("EncounterRound") : Long.MIN_VALUE;
        noseCooldown = Math.max(0, tag.getInt("NoseCooldown"));
        clawCooldown = Math.max(0, tag.getInt("ClawCooldown"));
        if (tag.contains("PatrolX")) patrolCenter = readVector(tag, "Patrol");
    }

    private void restoreRam(CompoundTag tag) {
        ramCooldown = Math.max(0, tag.getInt("RamCooldown"));
        Vec3 retreat = readVector(tag, "RamRetreat").normalize();
        if (ramCooldown > 0 && retreat.lengthSqr() > 0) {
            fallback = retreat;
            Vec3 departure = readVector(tag, "RamDeparture").normalize();
            ramDeparture = departure.lengthSqr() > 0 ? departure : retreat;
            Vec3 normal = readVector(tag, "RamNormal").normalize();
            ramContactNormal = normal.lengthSqr() > 0 ? normal : retreat;
            ramHitMovingShip = tag.getBoolean("RamMovingShip");
        }
        Vec3 heading = readVector(tag, "RamHeading").normalize();
        if (heading.lengthSqr() == 0) return;
        if (ramCooldown == 0) {
            ramChargeTicks = Mth.clamp(tag.getInt("RamChargeTicks"), 0, RAM_ATTACK_TICKS);
            ramImpulseApplied = tag.getBoolean("RamImpulseApplied");
        } else if (fallback != null) {
            breachCoastTicks = Mth.clamp(tag.getInt("BreachCoastTicks"), 0, BREACH_COAST_TICKS);
        }
        if (ramChargeTicks > 0 || breachCoastTicks > 0) ramChargeHeading = heading;
    }

    private static void writeVector(CompoundTag tag, String prefix, Vec3 vector) {
        tag.putDouble(prefix + "X", vector.x);
        tag.putDouble(prefix + "Y", vector.y);
        tag.putDouble(prefix + "Z", vector.z);
    }

    private static Vec3 readVector(CompoundTag tag, String prefix) {
        Vec3 vector = new Vec3(tag.getDouble(prefix + "X"), tag.getDouble(prefix + "Y"),
                tag.getDouble(prefix + "Z"));
        return Double.isFinite(vector.lengthSqr()) ? vector : Vec3.ZERO;
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "swim", 5, state -> {
            byte motion = entityData.get(MOTION);
            if (isDeadOrDying() || motion == 0) return PlayState.STOP;
            return state.setAndContinue(motion == 2 ? FAST_ANIMATION : CRUISE_ANIMATION);
        }));
    }

    enum Region { HEAD, TAIL, CLAW }
    private enum Attack { NOSE, CLAW }

    public static final class HammerheadPart extends PartEntity<HammerheadEntity> {
        final Region region;
        private final Vec3 offset;
        private final float width;
        private final float height;

        HammerheadPart(HammerheadEntity parent, Region region, double x, double y, double z,
                       float width, float height) {
            super(parent);
            this.region = region;
            this.offset = new Vec3(x, y, z);
            this.width = width;
            this.height = height;
        }

        Vec3 contact(Vec3 center) {
            HammerheadEntity parent = getParent();
            Vec3 local = switch (region) {
                case HEAD -> parent.bend.headPoint(offset);
                case TAIL -> parent.bend.tailPoint(offset);
                case CLAW -> offset;
            };
            return center.add(local.zRot(-parent.entityData.get(CORPSE_ROLL) * Mth.DEG_TO_RAD)
                    .xRot(-parent.getXRot() * Mth.DEG_TO_RAD)
                    .yRot(-parent.getYRot() * Mth.DEG_TO_RAD));
        }

        void follow(Vec3 center) {
            Vec3 cell = contact(center);
            setPos(cell);
            double half = width / 2;
            setBoundingBox(new AABB(cell.x - half, cell.y - height / 2, cell.z - half,
                    cell.x + half, cell.y + height / 2, cell.z + half));
        }

        @Override public boolean isPickable() { return !getParent().isRemoved(); }
        @Override public boolean canBeHitByProjectile() { return getParent().isAlive() && super.canBeHitByProjectile(); }
        @Override public boolean is(Entity other) { return this == other || getParent() == other; }
        @Override public boolean hurt(DamageSource source, float amount) { return getParent().hurtPart(region, source, amount); }
        @Override public InteractionResult interactAt(Player player, Vec3 position, InteractionHand hand) {
            return getParent().interactCorpse(player, hand, getId() - getParent().getId() - 1);
        }
        @Override protected void defineSynchedData() { }
        @Override protected void readAdditionalSaveData(CompoundTag tag) { }
        @Override protected void addAdditionalSaveData(CompoundTag tag) { }
    }
}
