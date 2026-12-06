package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.HammerheadEntity;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.RoutePath;
import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.world.level.LevelType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID)
public final class HammerheadEncounters {
    private static final double MIN_SPAWN_DISTANCE = 90;

    enum Group {
        TUTORIAL(0, new double[]{}, new int[]{}),
        ENTRY(0.10, new double[]{0.50}, new int[]{300}),
        BASIC(0.10, new double[]{0.30, 0.60}, new int[]{180, 900}),
        ADVANCED(0.15, new double[]{0.25, 0.50, 0.75}, new int[]{180, 600, 1800}),
        NONE(0, new double[]{}, new int[]{});

        final double maxIntensity;
        final double[] progress;
        final int[] seconds;

        Group(double maxIntensity, double[] progress, int[] seconds) {
            this.maxIntensity = maxIntensity;
            this.progress = progress;
            this.seconds = seconds;
        }
    }

    enum Candidate { CRAWLER, MUDRAPTOR_UNARMORED, SPINELING, HAMMERHEAD }

    private HammerheadEncounters() { }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.THE_DEEP) || level.getGameTime() % 20 != 0
                || level.getDifficulty() == Difficulty.PEACEFUL) return;
        CampaignState campaign = CampaignState.get(level);
        RoundState round = campaign.round();
        if (!round.isDiving() || !round.connection()) return;
        var edge = campaign.map() == null ? null : campaign.map().edge(round.origin(), round.destination());
        String seed = edge == null ? Long.toString(round.levelSeed()) : edge.seed();
        Group group = selectGroup(round.levelType(), round.levelDifficulty(), seed);
        if (group.seconds.length == 0) return;
        RoutePath path = MissionInstance.activePath();
        Vec3 ship = VsPilot.shipPosition(level);
        var state = VsPilot.state();
        if (path == null || ship == null || state == null) return;

        var crew = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
        if (crew.isEmpty()) return;
        long now = level.getGameTime();
        if (crew.stream().filter(p -> VsPilot.isAboard(level, p)).count() * 2 < crew.size()) {
            round.delayEncountersForAwayCrew(now + 1200);
            campaign.setDirty();
        }

        var from = CampaignLevels.origin(round);
        var to = CampaignLevels.destination(round);
        double start = path.nearest(from.x(), from.z()).along();
        double end = path.nearest(to.x(), to.z()).along();
        if (Math.abs(end - start) < 0.001) return;
        double along = path.nearest(ship.x, ship.z).along();
        double progress = Math.max(0, Math.min(1, (along - start) / (end - start)));
        var pending = round.hammerheadSpawn();
        if (pending != null && validSpawn(level, pending, ship)) {
            HammerheadEntity mob = ModEntities.HAMMERHEAD.get().create(level);
            if (mob != null) {
                Vec3 heading = ship.subtract(pending);
                mob.moveTo(pending.x, pending.y - HammerheadEntity.BODY_HEIGHT / 2, pending.z,
                        (float) Math.toDegrees(Math.atan2(-heading.x, heading.z)), 0);
                mob.markEncounter(round.startedAtGameTime());
                if (level.addFreshEntity(mob)) {
                    round.setHammerheadSpawn(null);
                    campaign.setDirty();
                    BarotraumaMod.LOGGER.info("[encounters] 自然锤头煞生成 #{} → #{} at {} uuid={}",
                            round.origin(), round.destination(), pending, mob.getUUID());
                }
            }
        }
        if (round.hammerheadSpawn() != null || now < round.nextHammerheadEvent()
                || now < round.encountersResumeAt()) return;

        double health = crew.stream().mapToDouble(p -> p.getHealth() / p.getMaxHealth()).average().orElse(0.5);
        double flooding = state.floodRatio();
        double hull = Math.min(1, state.breaches().size() / 10.0);
        int monsters = level.getEntitiesOfClass(HammerheadEntity.class, new AABB(ship, ship).inflate(150),
                HammerheadEntity::isAlive).size();
        double intensity = (1 - health + hull + (flooding < 0.10 ? 0 : flooding * 1.5)) / 3 + monsters * 0.08;
        if (intensity > group.maxIntensity || group == Group.ADVANCED && (nearBerth(ship, from) || nearBerth(ship, to))) return;

        for (int slot = 0; slot < group.seconds.length; slot++) {
            if (round.hammerheadEventResolved(slot) || !ready(group, slot, progress, now - round.startedAtGameTime())) continue;
            Candidate candidate = selectCandidate(group, round.levelSeed(), slot);
            Vec3 spawn = candidate == Candidate.HAMMERHEAD ? findSpawn(level, path, ship, along, end) : null;
            round.setHammerheadSpawn(spawn);
            round.resolveHammerheadEvent(slot, now + 1200);
            campaign.setDirty();
            BarotraumaMod.LOGGER.info("[encounters] #{} → #{} {} 子组 {} 选中 {}，seed={} progress={} ticks={} intensity={} spawn={}",
                    round.origin(), round.destination(), group, slot + 1, candidate, seed,
                    progress, now - round.startedAtGameTime(), intensity, spawn);
            return;
        }
    }

    static boolean eligible(String levelType, int difficulty) {
        LevelType type = LevelType.fromId(levelType);
        return difficulty <= 15 && (type == LevelType.ADVANCED || type == LevelType.MAZE);
    }

    static boolean ready(int slot, double progress, long ticks) {
        return ready(Group.ADVANCED, slot, progress, ticks);
    }

    private static boolean ready(Group group, int slot, double progress, long ticks) {
        return progress >= group.progress[slot] || ticks >= group.seconds[slot] * 20L;
    }

    static Group selectGroup(String preset, float difficulty, String seed) {
        LevelType type = LevelType.fromId(preset);
        if (type == LevelType.TUTORIAL) return Group.TUTORIAL;
        if (difficulty > 15 || type != LevelType.BASIC && type != LevelType.ADVANCED && type != LevelType.MAZE) return Group.NONE;
        Group regular = type == LevelType.BASIC ? Group.BASIC : Group.ADVANCED;
        if (difficulty <= 1) {
            // The additive transit root rerolls the main group when selected.
            CampaignRandom random = new CampaignRandom(seed);
            double roll = random.nextDouble() * 3;
            if (roll < 1) roll = 1 + random.nextDouble() * 2;
            return roll < 2 ? Group.ENTRY : regular;
        }
        return regular;
    }

    static boolean selectsHammerhead(long seed, int slot) {
        return selectCandidate(Group.ADVANCED, seed, slot) == Candidate.HAMMERHEAD;
    }

    static Candidate selectCandidate(Group group, long seed, int slot) {
        RandomSource random = RandomSource.create(seed ^ (0x9E3779B97F4A7C15L * (1 + slot)));
        if (group != Group.ADVANCED) return random.nextBoolean() ? Candidate.CRAWLER : Candidate.MUDRAPTOR_UNARMORED;
        int roll = random.nextInt(100);
        if (roll < 20) return random.nextBoolean() ? Candidate.HAMMERHEAD : Candidate.SPINELING;
        return roll < 60 ? Candidate.CRAWLER : Candidate.MUDRAPTOR_UNARMORED;
    }

    public static String describe(RoundState round, GeneratedCampaignMap.Edge edge, long now) {
        String seed = edge == null ? Long.toString(round.levelSeed()) : edge.seed();
        Group group = selectGroup(round.levelType(), round.levelDifficulty(), seed);
        var slots = new java.util.ArrayList<String>();
        for (int i = 0; i < group.seconds.length; i++) {
            slots.add("#" + (i + 1) + " " + selectCandidate(group, round.levelSeed(), i)
                    + (round.hammerheadEventResolved(i) ? " 已处理" : " 待定")
                    + " " + Math.round(100 * group.progress[i]) + "%/" + group.seconds[i] + "s");
        }
        return group + " · 航段 " + round.levelType() + " · seed=" + seed + " / " + round.levelSeed()
                + " · 难度 " + round.levelDifficulty() + " · 时间 " + Math.max(0, now - round.startedAtGameTime()) / 20
                + "s · 待生成锤头煞坐标 " + round.hammerheadSpawn() + " · " + slots;
    }

    private static Vec3 findSpawn(ServerLevel level, RoutePath path, Vec3 ship, double along, double end) {
        double direction = Math.signum(end - along);
        // Try loaded main/side-path points in travel order. The unloaded path does not generate chunks.
        for (int step = 1; step <= 18; step++) {
            double progress = along + direction * 0.025 * step;
            if (progress <= 0.04 || progress >= 0.96) continue;
            var point = path.pointAt(progress);
            Vec3 position = positionOf(point);
            if (validSpawn(level, position, ship)) return position;
            for (var branch : path.branches()) {
                for (var side : branch.points()) {
                    if (Math.abs(side.z() - point.z()) <= 12 && validSpawn(level, positionOf(side), ship)) {
                        return positionOf(side);
                    }
                }
            }
        }
        return null;
    }

    private static Vec3 positionOf(RoutePath.Point point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    private static boolean validSpawn(ServerLevel level, Vec3 point, Vec3 ship) {
        double distance = point.distanceToSqr(ship);
        if (distance < MIN_SPAWN_DISTANCE * MIN_SPAWN_DISTANCE || distance > 144 * 144) return false;
        BlockPos cell = BlockPos.containing(point);
        if (level.getChunkSource().getChunkNow(cell.getX() >> 4, cell.getZ() >> 4) == null
                || !HammerheadEntity.canSwimAt(level, point)) return false;
        if (CampaignManager.exitAt(level, point) >= 0) return false;
        return level.noCollision(new AABB(point, point).inflate(8, 4, 8))
                && level.players().stream().noneMatch(p -> p.distanceToSqr(point) < 48 * 48);
    }

    private static boolean nearBerth(Vec3 ship, DockingBay.Site site) {
        return ship.distanceToSqr(Vec3.atCenterOf(site.at(0, MissionInstance.ANCHOR_Y, 0))) < 50 * 50;
    }
}
