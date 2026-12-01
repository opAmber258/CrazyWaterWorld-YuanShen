package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.HammerheadEntity;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.OceanEnvironment;
import com.opamb.barotrauma.world.RoutePath;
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
    private static final double[] PROGRESS = {0.25, 0.50, 0.75};
    private static final int[] TIMES = {180, 600, 1800};
    private static final double MIN_SPAWN_DISTANCE = 90;

    private HammerheadEncounters() { }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.THE_DEEP) || level.getGameTime() % 20 != 0
                || level.getDifficulty() == Difficulty.PEACEFUL) return;
        CampaignState campaign = CampaignState.get(level);
        RoundState round = campaign.round();
        if (!round.isDiving() || !round.connection() || !eligible(round.levelType(), (int) round.levelDifficulty())
                || level.getGameTime() < round.nextHammerheadEvent()) return;
        RoutePath path = MissionInstance.activePath();
        Vec3 ship = VsPilot.shipPosition(level);
        var state = VsPilot.state();
        if (path == null || ship == null || state == null || state.floodRatio() > 0.15
                || CampaignManager.exitAt(level, ship) >= 0) return;

        var crew = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator()).toList();
        if (crew.isEmpty() || crew.stream().filter(p ->
                OceanEnvironment.isInsideShipCompartment(level, p.position())).count() * 2 < crew.size()) return;
        if (!level.getEntitiesOfClass(HammerheadEntity.class, new AABB(ship, ship).inflate(45),
                HammerheadEntity::isAlive).isEmpty()) return;

        var from = CampaignLevels.origin(round);
        var to = CampaignLevels.destination(round);
        if (nearBerth(ship, from) || nearBerth(ship, to)) return;
        double start = path.nearest(from.x(), from.z()).along();
        double end = path.nearest(to.x(), to.z()).along();
        if (Math.abs(end - start) < 0.001) return;
        double along = path.nearest(ship.x, ship.z).along();
        double progress = (along - start) / (end - start);
        long elapsed = level.getGameTime() - round.startedAtGameTime();
        for (int slot = 0; slot < PROGRESS.length; slot++) {
            if (round.hammerheadEventResolved(slot) || !ready(slot, progress, elapsed)) continue;
            if (!selectsHammerhead(round.levelSeed(), slot)) {
                // The other original candidates are missing. Their rolls still occupy their original weight.
                round.resolveHammerheadEvent(slot, level.getGameTime() + 1200);
                campaign.setDirty();
                return;
            }
            Vec3 spawn = findSpawn(level, path, ship, along, end);
            if (spawn == null) return;
            HammerheadEntity mob = ModEntities.HAMMERHEAD.get().create(level);
            if (mob == null) return;
            Vec3 heading = ship.subtract(spawn);
            mob.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z,
                    (float) Math.toDegrees(Math.atan2(-heading.x, heading.z)), 0);
            mob.markEncounter(round.startedAtGameTime());
            if (level.addFreshEntity(mob)) {
                round.resolveHammerheadEvent(slot, level.getGameTime() + 1200);
                campaign.setDirty();
            }
            return;
        }
    }

    static boolean eligible(String levelType, int difficulty) {
        LevelType type = LevelType.fromId(levelType);
        return difficulty <= 15 && (type == LevelType.ADVANCED || type == LevelType.MAZE);
    }

    static boolean ready(int slot, double progress, long ticks) {
        return progress >= PROGRESS[slot] || ticks >= TIMES[slot] * 20L;
    }

    static boolean selectsHammerhead(long seed, int slot) {
        // Caverns2 selects the 20/100 group, then one of its two equally weighted species.
        RandomSource random = RandomSource.create(seed ^ (0x9E3779B97F4A7C15L * (1 + slot)));
        return random.nextInt(100) < 20 && random.nextBoolean();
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
        return ship.distanceToSqr(Vec3.atCenterOf(site.at(0, MissionInstance.ANCHOR_Y, 0))) < 32 * 32;
    }
}
