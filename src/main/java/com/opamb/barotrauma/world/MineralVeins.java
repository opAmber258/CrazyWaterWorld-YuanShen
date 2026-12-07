package com.opamb.barotrauma.world;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.MineralDepositBlock;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionCatalog;
import com.opamb.barotrauma.mission.MissionType;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.world.level.LevelParams;
import com.opamb.barotrauma.world.level.LevelSelector;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import static com.opamb.barotrauma.world.MineralType.Zone.ABYSS;
import static com.opamb.barotrauma.world.MineralType.Zone.CAVE;
import static com.opamb.barotrauma.world.MineralType.Zone.PASSAGE;

/** Places the campaign round's resources on the exposed faces of the generated terrain. */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID)
public final class MineralVeins {
    private static final int DOCK_CLEARANCE = 32;
    private static final int MAX_SURFACE_CHOICES = 24;
    private static final double[] ADDITIONAL_CLUSTER_WEIGHTS = {0, 5, 2.5, 1, 0};

    /** 延迟到区块真正加载后再落块的待刷新区块队列，避免起航时在主线程同步生成整条航线的未加载区块。 */
    private static final Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, Queue<Long>> READY_CHUNKS =
            new ConcurrentHashMap<>();

    private MineralVeins() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel server)
                || !ModDimensions.THE_DEEP.equals(server.dimension())) {
            return;
        }
        ChunkPos chunkPos = event.getChunk().getPos();
        long key = chunkPos.toLong();
        Deposits deposits = Deposits.get(server);
        if (deposits.hasPendingChunk(key)) {
            READY_CHUNKS.computeIfAbsent(server.dimension(), k -> new ConcurrentLinkedQueue<>()).add(key);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel server)) {
            return;
        }
        Queue<Long> queue = READY_CHUNKS.get(server.dimension());
        if (queue == null || queue.isEmpty()) {
            return;
        }
        Deposits deposits = Deposits.get(server);
        int budget = 16;
        while (budget-- > 0) {
            Long chunkKey = queue.poll();
            if (chunkKey == null) {
                break;
            }
            int cx = ChunkPos.getX(chunkKey);
            int cz = ChunkPos.getZ(chunkKey);
            if (!server.hasChunk(cx, cz)) {
                continue;
            }
            deposits.flushChunk(server, chunkKey);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        READY_CHUNKS.clear();
    }

    public record Objective(MineralType mineral, Vec3 position) {}

    record MissionCluster(int missionId, MineralType mineral, List<BlockPos> blocks) {
        Vec3 center() {
            Vec3 sum = Vec3.ZERO;
            for (BlockPos block : blocks) sum = sum.add(Vec3.atCenterOf(block));
            return sum.scale(1.0 / blocks.size());
        }
    }

    public static List<Objective> missionObjectives(ServerLevel level) {
        if (!ModDimensions.THE_DEEP.equals(level.dimension())) return List.of();
        var campaign = CampaignState.get(level);
        var round = campaign.round();
        if (!round.isDiving() || !round.connection() || campaign.selectedMissions().isEmpty()) return List.of();
        String connection = Integer.toString(round.instanceX());
        Deposits deposits = Deposits.get(level);
        var missions = MissionSavedData.get(level).missions();
        var mining = missions.values().stream()
                .filter(m -> m.type == MissionType.MINERAL && campaign.selectedMissions().contains(Integer.toString(m.id)))
                .filter(m -> m.state() == Mission.State.ACTIVE || m.state() == Mission.State.READY)
                .toList();
        if (mining.isEmpty()) return List.of();
        List<MissionCluster> clusters = deposits.hasClusters(connection) ? deposits.clusters(connection)
                : recoverLegacyClusters(level, deposits.positions("mission:" + connection), mining);
        Set<Integer> ids = mining.stream().map(m -> m.id).collect(java.util.stream.Collectors.toSet());
        return clusters.stream().filter(cluster -> ids.contains(cluster.missionId()))
                .filter(cluster -> cluster.blocks().stream().anyMatch(pos -> {
                    if (!level.hasChunkAt(pos) || deposits.isPendingPlacement(pos)) return true;
                    var block = level.getBlockState(pos);
                    return block.is(ModBlocks.MINERAL_DEPOSIT.get()) && block.getValue(MineralDepositBlock.TYPE) == cluster.mineral();
                }))
                .map(cluster -> new Objective(cluster.mineral(), cluster.center())).toList();
    }

    /** Older voyages only saved the mission-only positions, without contract or ore IDs. */
    private static List<MissionCluster> recoverLegacyClusters(ServerLevel level, List<BlockPos> positions,
                                                               List<Mission> mining) {
        List<MissionCluster> clusters = new ArrayList<>();
        for (Mission mission : mining) {
            for (var ore : mission.minerals()) {
                var mineral = MineralType.byItemId(ore.item());
                if (mineral == null || mining.stream().filter(other -> other.minerals().stream()
                        .anyMatch(requirement -> requirement.item().equals(ore.item()))).count() != 1) continue;
                // Each normal voyage currently has at most one cluster per contract and ore.
                // For the single-ore legacy case, retain its center even outside loaded chunks.
                boolean singleOre = mining.size() == 1 && mission.minerals().size() == 1;
                var blocks = singleOre ? positions : positions.stream().filter(level::hasChunkAt)
                        .filter(pos -> {
                            var block = level.getBlockState(pos);
                            return block.is(ModBlocks.MINERAL_DEPOSIT.get())
                                    && block.getValue(MineralDepositBlock.TYPE) == mineral;
                        }).toList();
                if (!blocks.isEmpty()) clusters.add(new MissionCluster(mission.id, mineral, blocks));
            }
        }
        return clusters;
    }

    public static void spawnForTravel(ServerLevel level, MissionInstance.RouteLevel route,
                                      DockingBay.Site start, List<Integer> booked, long terrainSeed) {
        MissionInstance.Anchor end = CampaignLevels.anchor(route);
        RoutePath path = RoutePath.build(route.type().params(), route.seed(),
                start.x(), start.z(), end.x(), end.z(), route.terrain());
        RouteTerrain terrain = new RouteTerrain(route, start, end, path);

        Deposits deposits = Deposits.get(level);
        String connection = Integer.toString(route.anchorX());
        deposits.clearRoute(level, connection);
        Generation generation = new Generation(level, route, start, terrain, terrainSeed, deposits);
        generation.placeAmbient(path);
        Set<BlockPos> missionPositions = new LinkedHashSet<>(generation.placed);
        generation.placeMissions(path, booked);
        var missionOnly = new LinkedHashSet<>(generation.placed);
        missionOnly.removeAll(missionPositions);
        deposits.put(connection, generation.placed);
        deposits.put("mission:" + connection, missionOnly);
        deposits.putClusters(connection, generation.missionClusters);
        deposits.syncPending();
        BarotraumaMod.LOGGER.info("[mining] 航线 {} 放置 {} 个矿物标本", route.anchorX(), generation.placed.size());
    }

    public static void clearMissionDeposits(ServerLevel level, int routeAnchor) {
        Deposits deposits = Deposits.get(level);
        String key = "mission:" + routeAnchor;
        deposits.clearRoute(level, key);
        deposits.remove(key);
        deposits.remove("clusters:" + routeAnchor);
    }

    public static UUID harvestRound(ServerLevel level, BlockPos pos) {
        if (!ModDimensions.THE_DEEP.equals(level.dimension())) return null;
        var round = CampaignState.get(level).round();
        if (!round.isDiving() || !round.connection() || round.mineralHarvestRound() == null) return null;
        String connection = Integer.toString(round.instanceX());
        return Deposits.get(level).contains(connection, pos) ? round.mineralHarvestRound() : null;
    }

    private record Surface(BlockPos air, Direction normal) {
        BlockPos rock() {
            return air.relative(normal.getOpposite());
        }
    }

    private record ResourcePoint(Vec3 position, MineralType.Zone zone, boolean enabled, int reach) {}

    private static final class Site {
        final ResourcePoint point;
        final List<Surface> placed = new ArrayList<>();
        int clusters;

        Site(ResourcePoint point) {
            this.point = point;
        }
    }

    private static final class Generation {
        final ServerLevel level;
        final MissionInstance.RouteLevel route;
        final DockingBay.Site start;
        final RouteTerrain terrain;
        final long terrainSeed;
        final Deposits deposits;
        final LevelParams.Content config;
        final Random random;
        final Set<BlockPos> placed = new LinkedHashSet<>();
        final List<MissionCluster> missionClusters = new ArrayList<>();
        final Map<Long, RouteTerrain.Column> columnCache = new HashMap<>();

        Generation(ServerLevel level, MissionInstance.RouteLevel route, DockingBay.Site start,
                   RouteTerrain terrain, long terrainSeed, Deposits deposits) {
            this.level = level;
            this.route = route;
            this.start = start;
            this.terrain = terrain;
            this.terrainSeed = terrainSeed;
            this.deposits = deposits;
            this.config = route.type().params().content();
            this.random = new Random(route.seed());
        }

        private RouteTerrain.Column columnAt(int x, int z) {
            long key = (((long) x) << 32) | (z & 0xFFFFFFFFL);
            if (columnCache.containsKey(key)) {
                return columnCache.get(key);
            }
            RouteTerrain.Column col = terrain.column(terrainSeed, x, z, true);
            columnCache.put(key, col);
            return col;
        }

        private boolean predictedAir(BlockPos pos) {
            RouteTerrain.Column col = columnAt(pos.getX(), pos.getZ());
            if (col == null) {
                return false;
            }
            int y = pos.getY();
            return y > col.floor() && y < col.ceiling() && !col.hasRockAt(y);
        }

        void placeAmbient(RoutePath path) {
            placeAbyss(path);
            List<ResourcePoint> points = new ArrayList<>();
            // RoutePath represents the remaining caves as side passages.
            int branchCaves = Math.max(0, route.type().params().shape().caveCount() - path.chambers().size());
            addPathPoints(points, path.points(), PASSAGE);
            int branchIndex = 0;
            for (RoutePath.Tunnel branch : path.branches()) {
                addPathPoints(points, branch.points(), branchIndex < branchCaves ? CAVE : PASSAGE);
                branchIndex++;
            }
            for (RoutePath.Chamber chamber : path.chambers()) {
                addPathPoints(points, caveAxis(chamber), CAVE);
            }

            int remaining = config.itemCount();
            List<Site> sites = new ArrayList<>();
            for (ResourcePoint point : points) {
                if (remaining == 0) break;
                if (!point.enabled()) continue;
                Site site = new Site(point);
                int amount = placeNextCluster(site, remaining, points);
                if (amount == 0) continue;
                remaining -= amount;
                sites.add(site);
            }
            while (remaining > 0 && !sites.isEmpty()) {
                double roll = random.nextDouble() * sites.stream()
                        .mapToDouble(site -> ADDITIONAL_CLUSTER_WEIGHTS[site.clusters]).sum();
                Site selected = sites.get(sites.size() - 1);
                for (Site site : sites) {
                    roll -= ADDITIONAL_CLUSTER_WEIGHTS[site.clusters];
                    if (roll < 0) {
                        selected = site;
                        break;
                    }
                }
                int amount = placeNextCluster(selected, remaining, points);
                remaining -= amount;
                if (amount == 0 || selected.clusters == 4) sites.remove(selected);
            }
        }

        void addPathPoints(List<ResourcePoint> points, RoutePath.Point[] nodes, MineralType.Zone zone) {
            boolean cave = zone == CAVE;
            int min = scaled(cave ? config.caveResourceIntervalMin() : config.resourceIntervalMin());
            int max = scaled(cave ? config.caveResourceIntervalMax() : config.resourceIntervalMax());
            double chance = cave ? config.caveResourceSpawnChance() : config.resourceSpawnChance();
            Vec3 cursor = position(nodes[0]);
            Vec3 end = position(nodes[nodes.length - 1]);
            int nextNode = 1;
            do {
                double step = min + random.nextDouble() * (max - min);
                while (nextNode < nodes.length) {
                    Vec3 next = position(nodes[nextNode]);
                    double distance = cursor.distanceTo(next);
                    if (step <= distance && distance > 0) {
                        cursor = cursor.lerp(next, step / distance);
                        break;
                    }
                    cursor = next;
                    step -= distance;
                    nextNode++;
                }
                boolean enabled = chance >= 1 || random.nextDouble() <= chance;
                points.add(new ResourcePoint(cursor, zone, enabled, max));
            } while (nextNode < nodes.length && cursor.distanceToSqr(end) > (double) max * max);
        }

        void placeAbyss(RoutePath path) {
            // The voxel terrain has no separate abyss map. Use its deepest exposed seabed.
            int clusters = switch (route.type()) {
                case BASIC -> 3 + (int) (2 * route.difficulty() / LevelSelector.MAX_DIFFICULTY);
                case ADVANCED, MAZE -> 10 + (int) (10 * route.difficulty() / LevelSelector.MAX_DIFFICULTY);
                default -> 0;
            };
            if (clusters == 0) return;
            List<Surface> seabed = new ArrayList<>();
            int reach = scaled(config.resourceIntervalMin());
            for (int i = 1; i <= clusters * 3; i++) {
                Vec3 point = position(path.pointAt(i / (clusters * 3.0 + 1)));
                seabed.addAll(candidates(new ResourcePoint(point, ABYSS, true, reach)).stream().limit(8).toList());
            }
            int deepest = seabed.stream().mapToInt(face -> face.air().getY()).min().orElse(0);
            List<Surface> pool = new ArrayList<>(seabed.stream().distinct()
                    .filter(face -> face.air().getY() <= deepest + 40).toList());
            for (int i = 0; i < clusters && !pool.isEmpty(); i++) {
                Surface face = pool.remove(random.nextInt(pool.size()));
                MineralType mineral = select(ABYSS);
                int size = random.nextInt(config.resourceClusterMin(), config.resourceClusterMax() + 1);
                if (place(connectedEdge(face, size, Set.of()), mineral, size) == 0) i--;
            }
        }

        int placeNextCluster(Site site, int remaining, List<ResourcePoint> points) {
            MineralType mineral = select(site.point.zone());
            int cap = Math.min(remaining, clusterCap(config, mineral, site.point.zone()));
            Set<Surface> excluded = Set.copyOf(site.placed);
            List<Surface> starts = site.placed.isEmpty() ? candidates(site.point) :
                    site.placed.stream().flatMap(face -> neighboringFaces(face).stream()).distinct().toList();
            for (Surface face : starts) {
                if (site.placed.isEmpty() && !nearestToSite(site.point, face, points)) continue;
                List<Surface> edge = connectedEdge(face, cap, excluded);
                if (edge.isEmpty()) continue;
                int max = edge.size();
                int size = random.nextInt(Math.min(config.resourceClusterMin(), max), max + 1);
                int amount = place(edge, mineral, size);
                if (amount == 0) continue;
                site.placed.addAll(edge.subList(0, size).stream().filter(f -> placed.contains(f.air())).toList());
                site.clusters++;
                return amount;
            }
            return 0;
        }

        void placeMissions(RoutePath path, List<Integer> booked) {
            if (booked.isEmpty()) return;
            MissionSavedData data = MissionSavedData.get(level);
            for (int id : booked) {
                Mission mission = data.missions().get(id);
                if (mission == null || mission.type != MissionType.MINERAL) continue;
                var spec = MissionCatalog.offer(id);
                ResourcePoint target = missionTarget(path, spec != null && spec.spawnType().equals("cave"));
                for (var ore : mission.minerals()) {
                    MineralType mineral = MineralType.byItemId(ore.item());
                    if (mineral == null || ore.count() <= 0) continue;
                    List<Surface> edge = missionEdge(target, ore.count());
                    int placedCount = place(edge, mineral, ore.count());
                    var blocks = edge.stream().map(Surface::air).filter(placed::contains).toList();
                    if (!blocks.isEmpty()) missionClusters.add(new MissionCluster(id, mineral, blocks));
                    BarotraumaMod.LOGGER.info("[mining] 任务 #{} 岩壁 {}，放置 {}/{} 个 {} at {}",
                            id, target.zone(), placedCount, ore.count(), mineral, target.position());
                }
            }
        }

        List<Surface> missionEdge(ResourcePoint target, int required) {
            List<Surface> edge = List.of();
            for (Surface face : candidates(target)) {
                List<Surface> candidate = connectedEdge(face, required, Set.of());
                if (candidate.size() > edge.size()) edge = candidate;
                if (edge.size() >= required) break;
            }
            return edge;
        }

        ResourcePoint missionTarget(RoutePath path, boolean cave) {
            if (cave) {
                List<Vec3> positions = new ArrayList<>();
                for (RoutePath.Chamber chamber : path.chambers()) {
                    positions.add(new Vec3(chamber.x(), chamber.y(), chamber.z()));
                }
                int caveBranches = Math.min(path.branches().size(),
                        Math.max(0, route.type().params().shape().caveCount() - path.chambers().size()));
                for (int i = 0; i < caveBranches; i++) {
                    RoutePath.Point[] points = path.branches().get(i).points();
                    positions.add(position(points[points.length - 1]));
                }
                if (!positions.isEmpty()) {
                    return new ResourcePoint(positions.get(random.nextInt(positions.size())), CAVE,
                            true, scaled(config.caveResourceIntervalMax()));
                }
                if (!path.branches().isEmpty()) {
                    RoutePath.Point[] points = path.branches().get(random.nextInt(path.branches().size())).points();
                    return new ResourcePoint(position(points[points.length / 2]), PASSAGE,
                            true, scaled(config.resourceIntervalMax()));
                }
            }
            return new ResourcePoint(position(path.pointAt(0.25 + random.nextDouble() * 0.5)), PASSAGE,
                    true, scaled(config.resourceIntervalMax()));
        }

        List<Surface> candidates(ResourcePoint point) {
            BlockPos center = BlockPos.containing(point.position());
            List<Surface> faces = new ArrayList<>();
            int step = Math.max(8, point.reach() / 10);
            for (int dx = -10; dx <= 10; dx++) {
                for (int dz = -10; dz <= 10; dz++) {
                    int x = center.getX() + dx * step;
                    int z = center.getZ() + dz * step;
                    if (nearDock(x, z)) continue;
                    RouteTerrain.Column col = columnAt(x, z);
                    if (col == null || col.ceiling() - col.floor() < 3) continue;
                    faces.add(new Surface(new BlockPos(x, col.floor() + 1, z), Direction.UP));
                    if (point.zone() == ABYSS) continue;
                    faces.add(new Surface(new BlockPos(x, col.ceiling() - 1, z), Direction.DOWN));
                    if (col.rockBottom() <= col.rockTop()) {
                        if (col.rockTop() + 1 < col.ceiling()) {
                            faces.add(new Surface(new BlockPos(x, col.rockTop() + 1, z), Direction.UP));
                        }
                        if (col.rockBottom() - 1 > col.floor()) {
                            faces.add(new Surface(new BlockPos(x, col.rockBottom() - 1, z), Direction.DOWN));
                        }
                    }
                }
            }
            return faces.stream()
                    .filter(face -> face.air().distToCenterSqr(point.position()) <= 3.0 * point.reach() * point.reach()
                            || point.zone() == ABYSS)
                    .sorted(Comparator.comparingDouble(face -> face.air().distToCenterSqr(point.position())))
                    .limit(MAX_SURFACE_CHOICES).toList();
        }

        boolean nearDock(int x, int z) {
            return Math.hypot(x - start.x(), z - start.z()) < DOCK_CLEARANCE
                    || Math.hypot(x - route.anchorX(), z) < DOCK_CLEARANCE;
        }

        List<Surface> connectedEdge(Surface startFace, int size, Set<Surface> excluded) {
            List<Surface> edge = new ArrayList<>();
            if (excluded.contains(startFace) || !available(startFace)) return edge;
            Set<BlockPos> seen = new LinkedHashSet<>();
            seen.add(startFace.air());
            edge.add(startFace);
            for (int index = 0; index < edge.size() && edge.size() < size; index++) {
                for (Surface face : neighboringFaces(edge.get(index))) {
                    if (!excluded.contains(face) && !seen.contains(face.air()) && available(face)) {
                        seen.add(face.air());
                        edge.add(face);
                        if (edge.size() >= size) break;
                    }
                }
            }
            return edge;
        }

        boolean available(Surface face) {
            BlockPos air = face.air();
            BlockPos rockPos = face.rock();
            if (placed.contains(air) || nearDock(air.getX(), air.getZ())
                    || level.isOutsideBuildHeight(air) || level.isOutsideBuildHeight(rockPos)) {
                return false;
            }
            // 未加载区块用确定性地形数学公式判定，绝不在起航时主线程同步生成整条航线区块。
            boolean airOpen = level.hasChunkAt(air)
                    ? level.getBlockState(air).isAir()
                    : predictedAir(air);
            if (!airOpen) {
                return false;
            }
            if (level.hasChunkAt(rockPos)) {
                BlockState rock = level.getBlockState(rockPos);
                return rock.is(Blocks.STONE) || rock.is(Blocks.DEEPSLATE)
                        || rock.is(Blocks.TUFF) || rock.is(Blocks.PACKED_ICE);
            }
            return !predictedAir(rockPos);
        }

        int place(List<Surface> edge, MineralType mineral, int limit) {
            BlockState state = ModBlocks.MINERAL_DEPOSIT.get().defaultBlockState()
                    .setValue(MineralDepositBlock.TYPE, mineral);
            int placedCount = 0;
            for (Surface face : edge) {
                if (placedCount >= limit) break;
                BlockPos air = face.air();
                if (level.hasChunkAt(air)) {
                    if (level.setBlock(air, state, 3)) {
                        placed.add(air);
                        placedCount++;
                    }
                } else {
                    deposits.queuePlacement(air, mineral);
                    placed.add(air);
                    placedCount++;
                }
            }
            return placedCount;
        }

        MineralType select(MineralType.Zone zone) {
            MineralType[] types = MineralType.values();
            double total = 0;
            for (MineralType mineral : types) total += mineral.weight(zone);
            double roll = random.nextDouble() * total;
            for (MineralType mineral : types) {
                roll -= mineral.weight(zone);
                if (roll < 0) return mineral;
            }
            throw new IllegalStateException("No mineral weights for " + zone);
        }
    }

    static int clusterCap(LevelParams.Content config, MineralType mineral, MineralType.Zone zone) {
        double min = Double.POSITIVE_INFINITY;
        double max = 0;
        for (MineralType type : MineralType.values()) {
            double weight = type.weight(zone);
            if (weight > 0) {
                min = Math.min(min, weight);
                max = Math.max(max, weight);
            }
        }
        double fraction = max > min ? (mineral.weight(zone) - min) / (max - min) : 0;
        return (int) (config.resourceClusterMin() + fraction
                * (config.resourceClusterMax() - config.resourceClusterMin()));
    }

    private static boolean nearestToSite(ResourcePoint point, Surface face, List<ResourcePoint> points) {
        double distance = face.air().distToCenterSqr(point.position());
        return points.stream().noneMatch(other -> other != point && other.zone() == point.zone()
                && face.air().distToCenterSqr(other.position()) < distance);
    }

    private static List<Surface> neighboringFaces(Surface face) {
        List<Surface> neighbors = new ArrayList<>(12);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos next = face.air().relative(direction);
            neighbors.add(new Surface(next, face.normal()));
            neighbors.add(new Surface(next.above(), face.normal()));
            neighbors.add(new Surface(next.below(), face.normal()));
        }
        return neighbors;
    }

    private static int scaled(int distance) {
        return (int) Math.round(distance * LevelParams.TERRAIN_SCALE);
    }

    private static Vec3 position(RoutePath.Point point) {
        return new Vec3(point.x(), point.y(), point.z());
    }

    private static RoutePath.Point[] caveAxis(RoutePath.Chamber chamber) {
        return new RoutePath.Point[]{
                new RoutePath.Point(chamber.x() - chamber.halfWidth(), chamber.y(), chamber.z(),
                        chamber.halfWidth(), chamber.halfHeight()),
                new RoutePath.Point(chamber.x() + chamber.halfWidth(), chamber.y(), chamber.z(),
                        chamber.halfWidth(), chamber.halfHeight())
        };
    }

    static final class Deposits extends SavedData {
        private static final String KEY_PENDING_PLACE = "pending_place";
        private static final String KEY_PENDING_REMOVE = "pending_remove";

        private final CompoundTag routes;
        private final Map<Long, Map<BlockPos, MineralType>> pendingPlaceByChunk = new HashMap<>();
        private final Map<Long, Set<BlockPos>> pendingRemoveByChunk = new HashMap<>();

        Deposits() {
            this(new CompoundTag());
        }

        Deposits(CompoundTag saved) {
            routes = saved.copy();
            rebuildPendingIndex();
        }

        private void rebuildPendingIndex() {
            pendingPlaceByChunk.clear();
            pendingRemoveByChunk.clear();
            ListTag placeList = routes.getList(KEY_PENDING_PLACE, Tag.TAG_COMPOUND);
            for (int i = 0; i < placeList.size(); i++) {
                CompoundTag tag = placeList.getCompound(i);
                BlockPos pos = BlockPos.of(tag.getLong("pos"));
                MineralType mineral = MineralType.byItemId("barotrauma:" + tag.getString("mineral"));
                if (mineral != null) {
                    long ck = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
                    pendingPlaceByChunk.computeIfAbsent(ck, k -> new HashMap<>()).put(pos, mineral);
                }
            }
            for (long packed : routes.getLongArray(KEY_PENDING_REMOVE)) {
                BlockPos pos = BlockPos.of(packed);
                long ck = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
                pendingRemoveByChunk.computeIfAbsent(ck, k -> new LinkedHashSet<>()).add(pos);
            }
        }

        private void syncPendingToTag() {
            ListTag placeList = new ListTag();
            for (Map<BlockPos, MineralType> entries : pendingPlaceByChunk.values()) {
                for (Map.Entry<BlockPos, MineralType> entry : entries.entrySet()) {
                    CompoundTag tag = new CompoundTag();
                    tag.putLong("pos", entry.getKey().asLong());
                    tag.putString("mineral", entry.getValue().getSerializedName());
                    placeList.add(tag);
                }
            }
            if (placeList.isEmpty()) {
                routes.remove(KEY_PENDING_PLACE);
            } else {
                routes.put(KEY_PENDING_PLACE, placeList);
            }
            int removeCount = 0;
            for (Set<BlockPos> set : pendingRemoveByChunk.values()) {
                removeCount += set.size();
            }
            if (removeCount == 0) {
                routes.remove(KEY_PENDING_REMOVE);
            } else {
                long[] arr = new long[removeCount];
                int idx = 0;
                for (Set<BlockPos> set : pendingRemoveByChunk.values()) {
                    for (BlockPos pos : set) {
                        arr[idx++] = pos.asLong();
                    }
                }
                routes.putLongArray(KEY_PENDING_REMOVE, arr);
            }
            setDirty();
        }

        void queuePlacement(BlockPos pos, MineralType mineral) {
            BlockPos immutable = pos.immutable();
            long ck = ChunkPos.asLong(immutable.getX() >> 4, immutable.getZ() >> 4);
            // 保留同一位置的待删除记录：flushChunk 会先移除旧矿床再落新矿种，避免旧矿占格导致新矿丢失。
            pendingPlaceByChunk.computeIfAbsent(ck, k -> new HashMap<>()).put(immutable, mineral);
        }

        void syncPending() {
            syncPendingToTag();
        }

        boolean hasPendingChunk(long chunkKey) {
            return pendingPlaceByChunk.containsKey(chunkKey) || pendingRemoveByChunk.containsKey(chunkKey);
        }

        boolean isPendingPlacement(BlockPos pos) {
            long ck = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
            Map<BlockPos, MineralType> entries = pendingPlaceByChunk.get(ck);
            return entries != null && entries.containsKey(pos);
        }

        void flushChunk(ServerLevel level, long chunkKey) {
            boolean changed = false;
            Set<BlockPos> removes = pendingRemoveByChunk.remove(chunkKey);
            if (removes != null) {
                changed = true;
                for (BlockPos pos : removes) {
                    if (level.hasChunkAt(pos) && level.getBlockState(pos).is(ModBlocks.MINERAL_DEPOSIT.get())) {
                        level.removeBlock(pos, false);
                    }
                }
            }
            Map<BlockPos, MineralType> placements = pendingPlaceByChunk.remove(chunkKey);
            if (placements != null) {
                changed = true;
                for (Map.Entry<BlockPos, MineralType> entry : placements.entrySet()) {
                    BlockPos pos = entry.getKey();
                    if (!level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockPos target = pos;
                    if (!level.getBlockState(pos).isAir()) {
                        // 预测格已被玩家方块占用：绝不覆盖玩家建筑，在邻近有效暴露岩面补放并同步更新任务簇坐标。
                        target = findFallbackSurface(level, pos);
                        if (target == null) {
                            continue;
                        }
                    }
                    BlockState state = ModBlocks.MINERAL_DEPOSIT.get().defaultBlockState()
                            .setValue(MineralDepositBlock.TYPE, entry.getValue());
                    if (level.setBlock(target, state, 3) && !target.equals(pos)) {
                        relocateRecordedPos(pos, target);
                    }
                }
            }
            if (changed) {
                syncPendingToTag();
            }
        }

        private static BlockPos findFallbackSurface(ServerLevel level, BlockPos origin) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
            Direction[] dirs = Direction.values();
            for (int r = 1; r <= 6; r++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dy = -r; dy <= r; dy++) {
                        for (int dz = -r; dz <= r; dz++) {
                            if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != r) {
                                continue;
                            }
                            int x = origin.getX() + dx;
                            int y = origin.getY() + dy;
                            int z = origin.getZ() + dz;
                            cursor.set(x, y, z);
                            if (level.isOutsideBuildHeight(cursor) || !level.hasChunkAt(cursor)) {
                                continue;
                            }
                            if (!level.getBlockState(cursor).isAir()) {
                                continue;
                            }
                            for (Direction dir : dirs) {
                                neighbor.setWithOffset(cursor, dir);
                                if (!level.hasChunkAt(neighbor)) {
                                    continue;
                                }
                                BlockState rock = level.getBlockState(neighbor);
                                if (rock.is(Blocks.STONE) || rock.is(Blocks.DEEPSLATE)
                                        || rock.is(Blocks.TUFF) || rock.is(Blocks.PACKED_ICE)) {
                                    return cursor.immutable();
                                }
                            }
                        }
                    }
                }
            }
            return null;
        }

        private void relocateRecordedPos(BlockPos oldPos, BlockPos newPos) {
            long oldPacked = oldPos.asLong();
            long newPacked = newPos.asLong();
            boolean dirty = false;
            for (String key : routes.getAllKeys()) {
                if (KEY_PENDING_PLACE.equals(key) || KEY_PENDING_REMOVE.equals(key)) {
                    continue;
                }
                if (key.startsWith("clusters:") && routes.contains(key, Tag.TAG_LIST)) {
                    ListTag list = routes.getList(key, Tag.TAG_COMPOUND);
                    for (int i = 0; i < list.size(); i++) {
                        CompoundTag tag = list.getCompound(i);
                        long[] arr = tag.getLongArray("blocks");
                        boolean replaced = false;
                        for (int j = 0; j < arr.length; j++) {
                            if (arr[j] == oldPacked) {
                                arr[j] = newPacked;
                                replaced = true;
                            }
                        }
                        if (replaced) {
                            tag.putLongArray("blocks", arr);
                            dirty = true;
                        }
                    }
                } else if (routes.contains(key, Tag.TAG_LONG_ARRAY)) {
                    long[] arr = routes.getLongArray(key);
                    boolean replaced = false;
                    for (int j = 0; j < arr.length; j++) {
                        if (arr[j] == oldPacked) {
                            arr[j] = newPacked;
                            replaced = true;
                        }
                    }
                    if (replaced) {
                        routes.putLongArray(key, arr);
                        dirty = true;
                    }
                }
            }
            if (dirty) {
                setDirty();
            }
        }

        static Deposits get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(
                    Deposits::new, Deposits::new, "barotrauma_route_deposits");
        }

        boolean contains(String key, BlockPos pos) {
            long packed = pos.asLong();
            for (long value : routes.getLongArray(key)) {
                if (value == packed) return true;
            }
            return false;
        }

        List<BlockPos> positions(String key) {
            return java.util.Arrays.stream(routes.getLongArray(key)).mapToObj(BlockPos::of).toList();
        }

        boolean hasClusters(String connection) {
            return routes.contains("clusters:" + connection, Tag.TAG_LIST);
        }

        List<MissionCluster> clusters(String connection) {
            List<MissionCluster> clusters = new ArrayList<>();
            ListTag list = routes.getList("clusters:" + connection, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                CompoundTag tag = list.getCompound(i);
                var mineral = MineralType.byItemId("barotrauma:" + tag.getString("mineral"));
                var blocks = java.util.Arrays.stream(tag.getLongArray("blocks")).mapToObj(BlockPos::of).toList();
                if (mineral != null && !blocks.isEmpty()) clusters.add(new MissionCluster(tag.getInt("mission"), mineral, blocks));
            }
            return clusters;
        }

        void putClusters(String connection, List<MissionCluster> clusters) {
            ListTag list = new ListTag();
            for (MissionCluster cluster : clusters) {
                CompoundTag tag = new CompoundTag();
                tag.putInt("mission", cluster.missionId());
                tag.putString("mineral", cluster.mineral().getSerializedName());
                tag.putLongArray("blocks", cluster.blocks().stream().mapToLong(BlockPos::asLong).toArray());
                list.add(tag);
            }
            routes.put("clusters:" + connection, list);
            setDirty();
        }

        void clearRoute(ServerLevel level, String key) {
            boolean pendingChanged = false;
            for (BlockPos pos : positions(key)) {
                long ck = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
                Map<BlockPos, MineralType> queued = pendingPlaceByChunk.get(ck);
                if (queued != null && queued.remove(pos) != null) {
                    if (queued.isEmpty()) pendingPlaceByChunk.remove(ck);
                    pendingChanged = true;
                    continue;
                }
                if (level.hasChunkAt(pos)) {
                    if (level.getBlockState(pos).is(ModBlocks.MINERAL_DEPOSIT.get())) {
                        level.removeBlock(pos, false);
                    }
                } else {
                    pendingRemoveByChunk.computeIfAbsent(ck, k -> new LinkedHashSet<>()).add(pos);
                    pendingChanged = true;
                }
            }
            if (pendingChanged) {
                syncPendingToTag();
            }
        }

        void put(String key, Set<BlockPos> positions) {
            routes.putLongArray(key, positions.stream().mapToLong(BlockPos::asLong).toArray());
            setDirty();
        }

        void remove(String key) {
            if (!routes.contains(key)) return;
            routes.remove(key);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            return tag.merge(routes);
        }
    }
}
