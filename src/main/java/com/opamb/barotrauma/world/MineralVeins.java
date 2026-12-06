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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static com.opamb.barotrauma.world.MineralType.Zone.ABYSS;
import static com.opamb.barotrauma.world.MineralType.Zone.CAVE;
import static com.opamb.barotrauma.world.MineralType.Zone.PASSAGE;

/** Places the campaign round's resources on the exposed faces of the generated terrain. */
public final class MineralVeins {
    private static final int DOCK_CLEARANCE = 32;
    private static final int MAX_SURFACE_CHOICES = 24;
    private static final double[] ADDITIONAL_CLUSTER_WEIGHTS = {0, 5, 2.5, 1, 0};

    private MineralVeins() {}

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
                    if (!level.hasChunkAt(pos)) return true;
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
        Generation generation = new Generation(level, route, start, terrain, terrainSeed);
        generation.placeAmbient(path);
        Set<BlockPos> missionPositions = new LinkedHashSet<>(generation.placed);
        generation.placeMissions(path, booked);
        var missionOnly = new LinkedHashSet<>(generation.placed);
        missionOnly.removeAll(missionPositions);
        deposits.put(connection, generation.placed);
        deposits.put("mission:" + connection, missionOnly);
        deposits.putClusters(connection, generation.missionClusters);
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
        final LevelParams.Content config;
        final Random random;
        final Set<BlockPos> placed = new LinkedHashSet<>();
        final List<MissionCluster> missionClusters = new ArrayList<>();

        Generation(ServerLevel level, MissionInstance.RouteLevel route, DockingBay.Site start,
                   RouteTerrain terrain, long terrainSeed) {
            this.level = level;
            this.route = route;
            this.start = start;
            this.terrain = terrain;
            this.terrainSeed = terrainSeed;
            this.config = route.type().params().content();
            this.random = new Random(route.seed());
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
                    RouteTerrain.Column col = terrain.column(terrainSeed, x, z, true);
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
            if (placed.contains(air) || nearDock(air.getX(), air.getZ()) || level.isOutsideBuildHeight(air)) {
                return false;
            }
            if (!level.getBlockState(air).isAir()) return false;
            BlockState rock = level.getBlockState(face.rock());
            return rock.is(Blocks.STONE) || rock.is(Blocks.DEEPSLATE)
                    || rock.is(Blocks.TUFF) || rock.is(Blocks.PACKED_ICE);
        }

        int place(List<Surface> edge, MineralType mineral, int limit) {
            BlockState state = ModBlocks.MINERAL_DEPOSIT.get().defaultBlockState()
                    .setValue(MineralDepositBlock.TYPE, mineral);
            int placedCount = 0;
            for (Surface face : edge) {
                if (placedCount >= limit) break;
                if (level.setBlock(face.air(), state, 3)) {
                    placed.add(face.air());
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
        private final CompoundTag routes;

        Deposits() {
            this(new CompoundTag());
        }

        Deposits(CompoundTag saved) {
            routes = saved.copy();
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
            for (BlockPos pos : positions(key)) {
                if (level.getBlockState(pos).is(ModBlocks.MINERAL_DEPOSIT.get())) {
                    level.removeBlock(pos, false);
                }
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
