package com.opamb.barotrauma.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.world.level.LevelParams;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 深海维度生成器：一整根 1000 格高的岩柱，中间掏出一整片开阔的"潜渊症式"海域。
 *
 * <p>形状（对照原作 Cold Caverns 关卡参数）：</p>
 * <ul>
 *   <li><b>全局开阔海</b>：顶部岩壳 -44 起、底部岩床 -544 左右，中间是开阔水域，
 *       岩柱/钟乳石/浮岩岛从 2D 噪声长出来；</li>
 *   <li><b>航行关卡</b>：{@link RoutePath} 在岩体里挖出左右蜿蜒、上下起伏的大椭圆洞窟
 *       （横向最大 480、纵向最大 440），侧洞是首尾都接主航道的环路；潜艇看到的是
 *       看不到边的洞窟，而不是细管子；</li>
 *   <li><b>POI 净空</b>：沉船/中继站周围强制留空，不会被岩柱埋掉。</li>
 * </ul>
 *
 * <p>上一版的 Voronoi 细胞壁已按用户要求撤掉（方块状细胞墙太丑）；关卡地形完全由
 * {@link SeaTerrain} 的隧道剖面决定，不再叠加岩柱/岩墙/浮岩岛。</p>
 */
public class DeepSeaChunkGenerator extends ChunkGenerator {

    public static final Codec<DeepSeaChunkGenerator> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(ChunkGenerator::getBiomeSource))
                    .apply(instance, DeepSeaChunkGenerator::new));

    private static final int STEP = 4;
    private static final int MAX_CACHED_CONNECTION_TERRAINS = 32;
    private final java.util.Map<MissionInstance.RouteLevel, RouteTerrain> connectionTerrain =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final int GRID_XZ = 16 / STEP + 1;
    private static final int GRID_Y = ModDimensions.HEIGHT / STEP + 1;

    /** 岩柱/钟乳石/浮岩岛/岩墙的形状噪声（高度场本体在 {@link SeaTerrain}）。 */
    private static final long SALT_WALL = 0x3C6EF372L;
    private static final long SALT_PILLAR = 0xA54FF53AL;
    private static final long SALT_HANG = 0x510E527FL;
    private static final long SALT_ISLAND = 0x1F83D9ABL;
    private static final long SALT_ISLAND_Y = 0x5BE0CD19L;

    private volatile long cachedWorldSeed = Long.MIN_VALUE;

    /**
     * 地形生成实际使用的派生种子；还没生成过区块时返回 {@link Long#MIN_VALUE}。
     * {@code SeaTerrain} 的噪声、海底高度和 {@code MineralVeins} 的动态矿脉候选
     * 必须用同一个值，不能用 {@code level.getSeed()}。
     */
    public long terrainSeed() {
        return cachedWorldSeed;
    }

    /**
     * 从服务器现取 {@code RandomState} 初始化派生种子。
     *
     * <p>读档后航线区块可能全都已存在，{@code fillFromNoise} 不会再跑，缓存会一直是
     * {@link Long#MIN_VALUE}；矿脉生成必须在这里补上，否则会退回 {@code level.getSeed()}。</p>
     */
    public long terrainSeed(net.minecraft.server.level.ServerLevel level) {
        if (cachedWorldSeed == Long.MIN_VALUE && level != null) {
            cachedWorldSeed = worldSeed(level.getChunkSource().randomState());
        }
        return cachedWorldSeed;
    }

    public DeepSeaChunkGenerator(BiomeSource biomeSource) {
        super(biomeSource);
    }

    @Override
    protected Codec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    // ------------------------------------------------------------------
    // 生成
    // ------------------------------------------------------------------

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor, Blender blender, RandomState randomState,
                                                        StructureManager structureManager, ChunkAccess chunk) {
        long seed = worldSeed(randomState);
        return CompletableFuture.supplyAsync(() -> {
            // 整块持读锁：setRouteLevel 不能在生成中途换掉关卡配置/航道。
            try (MissionInstance.RouteLock ignored = MissionInstance.holdRouteReadLock()) {
                generate(chunk, seed);
            }
            return chunk;
        }, executor);
    }

    private void generate(ChunkAccess chunk, long seed) {
        ChunkPos chunkPos = chunk.getPos();
        int originX = chunkPos.getMinBlockX();
        int originZ = chunkPos.getMinBlockZ();
        int minY = chunk.getMinBuildHeight();
        CampaignLevels.Connection connection = CampaignLevels.regionConnection(originX, originZ);
        DockingBay.Site station = CampaignLevels.regionStation(originX, originZ);
        MissionInstance.RouteLevel connectionLevel = connection == null ? null : connection.level(seed);
        LevelParams params = connectionLevel == null ? MissionInstance.activeParams() : connectionLevel.type().params();
        RouteTerrain terrain;
        if (connectionLevel == null) {
            terrain = MissionInstance.activeTerrain();
        } else {
            RouteTerrain cached = connectionTerrain.get(connectionLevel);
            if (cached == null) {
                if (connectionTerrain.size() >= MAX_CACHED_CONNECTION_TERRAINS) {
                    connectionTerrain.clear();
                }
                cached = connectionTerrain.computeIfAbsent(connectionLevel, level -> {
                    MissionInstance.Anchor end = CampaignLevels.anchor(level);
                    DockingBay.Site start = connection.endpoint(level, connection.first());
                    RoutePath path = RoutePath.build(params, level.seed(),
                            start.x(), start.z(), end.x(), end.z(), level.terrain());
                    return new RouteTerrain(level, start, end, path);
                });
            }
            terrain = cached;
        }

        // 海域用空气而不是真实水：水下效果由客户端雾/滤镜表现，进水走数值模拟。
        BlockState ocean = Blocks.AIR.defaultBlockState();
        BlockState ice = Blocks.PACKED_ICE.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState deepslate = Blocks.DEEPSLATE.defaultBlockState();
        BlockState tuff = Blocks.TUFF.defaultBlockState();

        LevelChunkSection[] sections = chunk.getSections();
        int sectionCount = sections.length;

        // 预先算出模板列：如果整段 16 格全在开阔水域内，就跳过“先填石头再写凝灰岩再挖成空气”的三重写入。
        RouteTerrain.Column[] columns = terrain == null ? null : new RouteTerrain.Column[256];
        boolean[] sectionAllAir = null;
        if (columns != null) {
            boolean anyAllAir = true;
            sectionAllAir = new boolean[sectionCount];
            java.util.Arrays.fill(sectionAllAir, true);
            boolean connectionOnly = connection != null;
            for (int lx = 0; lx < 16; lx++) {
                int x = originX + lx;
                int row = lx << 4;
                for (int lz = 0; lz < 16; lz++) {
                    RouteTerrain.Column col = terrain.column(seed, x, originZ + lz, connectionOnly);
                    columns[row | lz] = col;
                    if (!anyAllAir) {
                        continue;
                    }
                    if (col == null) {
                        java.util.Arrays.fill(sectionAllAir, false);
                        anyAllAir = false;
                        continue;
                    }
                    boolean hasRock = col.rockBottom() <= col.rockTop();
                    int openLow = col.floor() + 1;
                    int openHigh = col.ceiling() - 1;
                    boolean stillAny = false;
                    for (int si = 0; si < sectionCount; si++) {
                        if (!sectionAllAir[si]) {
                            continue;
                        }
                        int sy = minY + (si << 4);
                        int syTop = sy + 15;
                        if (sy < openLow || syTop > openHigh
                                || (hasRock && syTop >= col.rockBottom() && sy <= col.rockTop())) {
                            sectionAllAir[si] = false;
                        } else {
                            stillAny = true;
                        }
                    }
                    anyAllAir = stillAny;
                }
            }
        }

        // 1) 整根岩柱：上冰盖、中石头、深处深板岩（纯水域段直接跳过，保留空段调色板）
        for (int i = 0; i < sectionCount; i++) {
            LevelChunkSection section = sections[i];
            if (sectionAllAir != null && sectionAllAir[i]) {
                if (!section.hasOnlyAir()) {
                    fillSection(section, ocean);
                }
                continue;
            }
            int sectionY = minY + (i << 4);
            BlockState fill;
            if (sectionY >= ModDimensions.CEILING_BOTTOM_Y) {
                fill = ice;
            } else if (sectionY <= -704) {
                fill = deepslate;
            } else {
                fill = stone;
            }
            fillSection(section, fill);
        }

        // 2) 海床表面掺杂凝灰岩（按段直接写，跳过纯空段以及随后会被挖空的格）
        int maxTuffY = Math.min(ModDimensions.SEABED_TOP_Y, minY + (sectionCount << 4) - 1);
        for (int y = minY; y <= maxTuffY; y++) {
            int si = (y - minY) >> 4;
            if (sectionAllAir != null && sectionAllAir[si]) {
                y = minY + ((si + 1) << 4) - 1;
                continue;
            }
            LevelChunkSection section = sections[si];
            int ly = y & 15;
            int yTerm = y * 13;
            for (int lx = 0; lx < 16; lx++) {
                int row = lx << 4;
                int xyTerm = lx * 31 + yTerm;
                for (int lz = 0; lz < 16; lz++) {
                    if (((xyTerm + lz * 17) & 7) == 0) {
                        if (columns != null) {
                            RouteTerrain.Column col = columns[row | lz];
                            if (col != null && y > col.floor() && y < col.ceiling() && !col.hasRockAt(y)) {
                                continue;
                            }
                        }
                        section.setBlockState(lx, ly, lz, tuff, false);
                    }
                }
            }
        }

        // 3) 海域：新航次按地形模板雕刻。旧航次和全局区块继续走原来的生成规则。
        for (int lx = 0; lx < 16; lx++) {
            int row = lx << 4;
            for (int lz = 0; lz < 16; lz++) {
                int x = originX + lx;
                int z = originZ + lz;
                RouteTerrain.Column column = columns == null ? null : columns[row | lz];
                if (column != null) {
                    int yStart = Math.max(minY, column.floor() + 1);
                    int yEnd = Math.min(minY + (sectionCount << 4), column.ceiling());
                    for (int y = yStart; y < yEnd; y++) {
                        int si = (y - minY) >> 4;
                        if (sectionAllAir[si]) {
                            y = minY + ((si + 1) << 4) - 1;
                            continue;
                        }
                        if (!column.hasRockAt(y)) {
                            sections[si].setBlockState(lx, y & 15, lz, ocean, false);
                        }
                    }
                    int floorY = column.floor();
                    if (floorY >= minY && floorY < minY + (sectionCount << 4)
                            && ((x * 31 + z * 17 + floorY * 13) & 7) == 0) {
                        sections[(floorY - minY) >> 4].setBlockState(lx, floorY & 15, lz, tuff, false);
                    }
                    continue;
                }
                if (connection != null || station != null) {
                    continue; // 独立关卡外围保留岩层，不能游进通用海域。
                }
                int ceiling = SeaTerrain.ceilingY(seed, x, z);
                int floor = SeaTerrain.floorY(seed, x, z);
                int open = ceiling - floor;
                if (open <= 0) {
                    continue; // 整列都是岩（噪声把洞顶压到洞底以下），保持原样
                }

                double routeDistance = params == null || terrain != null ? Double.MAX_VALUE
                        : MissionInstance.distanceToActiveRoute(x, z);
                boolean inLevel = params != null
                        && routeDistance <= SeaTerrain.levelInfluence(params);
                boolean clear = !inLevel && SeaTerrain.inClearZone(x, z);

                // 关卡内的大岩体：只长在洞窟外圈（离隧道中心 > 0.45×半宽），
                // 中央航道永远留空。岩柱从洞底长、钟乳石从洞顶垂、浮岩岛在中间。
                int formationTop = Integer.MIN_VALUE;
                int formationBottom = Integer.MIN_VALUE;
                if (inLevel && params != null
                        && routeDistance > params.cavernHalfWidth() * 0.45D) {
                    double islandNoise = DeepSeaNoise.fbm2(
                            seed ^ SALT_ISLAND, x / 110.0D, z / 110.0D, 2);
                    if (islandNoise > 0.52D) {
                        double islandYNoise = DeepSeaNoise.fbm2(
                                seed ^ SALT_ISLAND_Y, x / 70.0D, z / 70.0D, 2);
                        int centerY = floor + (int) ((0.5D + islandYNoise * 0.30D) * open);
                        int half = (int) ((islandNoise - 0.52D) * open * 0.60D) + 16;
                        formationTop = centerY + half;
                        formationBottom = centerY - half;
                    }
                    double pillarNoise = DeepSeaNoise.fbm2(
                            seed ^ SALT_PILLAR, x / 90.0D, z / 90.0D, 2);
                    if (pillarNoise > 0.56D) {
                        formationTop = floor + (int) ((pillarNoise - 0.56D) * open * 0.50D) + 4;
                        formationBottom = floor;
                    }
                    double hangNoise = DeepSeaNoise.fbm2(
                            seed ^ SALT_HANG, x / 90.0D, z / 90.0D, 2);
                    if (hangNoise > 0.56D) {
                        formationBottom = ceiling - (int) ((hangNoise - 0.56D) * open * 0.50D) - 4;
                        formationTop = ceiling;
                    }
                }

                int pillarTop = floor;
                int hangBottom = ceiling;
                int islandBottom = Integer.MIN_VALUE;
                int islandTop = Integer.MIN_VALUE;
                boolean wall = false;
                if (!inLevel && !clear) {
                    double pillarThreshold = 0.34D;
                    double wallThreshold = 0.58D;
                    double islandThreshold = 0.55D;
                    wall = DeepSeaNoise.fbm2(seed ^ SALT_WALL, x / 110.0D, z / 110.0D, 3)
                            > wallThreshold;
                    double pillarNoise = DeepSeaNoise.fbm2(seed ^ SALT_PILLAR, x / 48.0D, z / 48.0D, 2);
                    double hangNoise = DeepSeaNoise.fbm2(seed ^ SALT_HANG, x / 46.0D, z / 46.0D, 2);
                    double islandNoise = DeepSeaNoise.fbm2(seed ^ SALT_ISLAND, x / 130.0D, z / 130.0D, 2);
                    double islandYNoise = DeepSeaNoise.fbm2(seed ^ SALT_ISLAND_Y, x / 70.0D, z / 70.0D, 2);

                    // 岩柱/钟乳石只长到水域高度的 18%：用户反馈三成仍然太高。
                    pillarTop = pillarNoise > pillarThreshold
                            ? floor + (int) ((pillarNoise - pillarThreshold) * open * 0.18D) : floor;
                    hangBottom = hangNoise > pillarThreshold
                            ? ceiling - (int) ((hangNoise - pillarThreshold) * open * 0.18D) : ceiling;
                    if (islandNoise > islandThreshold) {
                        int centerY = floor + (int) ((0.5D + islandYNoise * 0.30D) * open);
                        int half = (int) ((islandNoise - islandThreshold) * 24.0D) + 2;
                        islandBottom = centerY - half;
                        islandTop = centerY + half;
                    }
                }

                for (int y = floor + 1; y < ceiling; y++) {
                    if (inLevel) {
                        boolean rock = y <= formationTop && y >= formationBottom;
                        if (!rock) {
                            sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, ocean, false);
                        } else if (y <= -704 || y >= ModDimensions.CEILING_BOTTOM_Y) {
                            sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, stone, false);
                        }
                        continue;
                    }
                    if (clear) {
                        sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, ocean, false);
                        continue;
                    }
                    boolean rock = wall
                            || y <= pillarTop
                            || y >= hangBottom
                            || (y >= islandBottom && y <= islandTop);
                    if (!rock) {
                        sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, ocean, false);
                    } else if (y <= -704 || y >= ModDimensions.CEILING_BOTTOM_Y) {
                        sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, stone, false);
                    }
                }

                // 岩床表面掺凝灰岩，别让整片海底是一块纯石头
                if (!clear) {
                    for (int y = floor; y > floor - 3; y--) {
                        if (y >= minY && ((x * 31 + z * 17 + y * 13) & 7) == 0) {
                            sections[(y - minY) >> 4].setBlockState(lx, y & 15, lz, tuff, false);
                        }
                    }
                }
            }
        }

        if (connection != null) {
            for (int node : new int[]{connection.first(), connection.second()}) {
                DockingBay.Site endpoint = connection.endpoint(connectionLevel, node);
                if (CampaignLevels.hasOutpost(node) && OutpostBuilder.intersectsWell(chunkPos, endpoint)) {
                    OutpostBuilder.carveDockWell(chunk, endpoint);
                    DockingBay.buildEntrance(chunk, endpoint);
                }
            }
        } else if (station != null) {
            StationWaters.carve(chunk, station, seed);
            if (OutpostBuilder.intersects(chunkPos, station)) {
                OutpostBuilder.build(chunk, station);
            }
        } else {
            generateLegacyStructures(chunk, seed, originX, originZ, minY);
        }

        Heightmap.primeHeightmaps(chunk,
                EnumSet.of(Heightmap.Types.WORLD_SURFACE_WG, Heightmap.Types.OCEAN_FLOOR_WG));
    }

    private static void generateLegacyStructures(ChunkAccess chunk, long seed, int originX, int originZ, int minY) {
        ChunkPos chunkPos = chunk.getPos();
        placeLegacyVeins(chunk, seed, originX, originZ, minY);

        // 6b) 任务 POI：沉船/侦察点/B 中继站（确定性，幂等）
        PoiNetwork.buildInto(chunk);

        // 6d) 哨站：主站 + 本轮关卡两端的站（无人航路点两端不建站，和原作一致）。
        for (DockingBay.Site site : DockingBay.sitesNear(chunkPos)) {
            if (!MissionInstance.outpostExpected(site)) {
                continue;
            }
            if (DockingBay.Site.MAIN.equals(site)) {
                if (OutpostBuilder.intersectsCavern(chunkPos, site)) {
                    OutpostBuilder.carveCavern(chunk, site);
                }
            } else if (OutpostBuilder.intersectsWell(chunkPos, site)) {
                // 副本站只挖码头竖井，站体挂在压平的洞顶上。
                OutpostBuilder.carveDockWell(chunk, site);
            }
            if (OutpostBuilder.intersects(chunkPos, site)) {
                OutpostBuilder.build(chunk, site);
            }
        }
    }

    /**
     * 在副本航线附近的岩壁/海底表面撒矿脉。
     *
     * <p>矿脉是普通方块，玩家把潜艇停在附近、穿潜水服出舱，用等离子切割机
     * 切碎后带回。位置完全由（世界种子, x, z）决定，同一存档重进不会变；
     * 生成时避开码头正下方，也不会替换掉站体/沉船（那些在 6b/6d 之后覆盖）。</p>
     *
     * <p>除了海底，还会在岩柱/浮岩岛的表面按散列撒少量矿脉，这样不用一路潜到
     * 500 格海底也能采矿。</p>
     */
    private static void placeLegacyVeins(ChunkAccess chunk, long seed, int originX, int originZ, int minY) {
        if (!MissionInstance.inMiningZone(originX + 8, originZ + 8)
                && !MissionInstance.inMiningZone(originX, originZ)
                && !MissionInstance.inMiningZone(originX + 15, originZ + 15)) {
            return;
        }
        // 关卡参数：海底/岩壁密度和盐只对本槽位的关卡生效，旧槽位保持原密度。
        // 按列认领活动关卡（旧存档锚点不一定落在当前间距反推的槽位上）。
        LevelParams params = MissionInstance.paramsForColumn(originX);
        int floorModulus = params == null ? 1024 : params.seafloorVeinModulus();
        int wallModulus = params == null ? 256 : params.wallVeinModulus();
        long veinSeed = params == null ? seed
                : seed ^ MissionInstance.routeLevel().seed();
        // 环境矿脉：原作资源点间隔 96–192 格 × 0.2–0.3 概率；这里按区块门控，
        // 一个区块最多一簇，避免声纳上一扫全是矿。
        int gate = params == null ? 16 : params.ambientChunkGate();
        long chunkGate = veinHash(veinSeed, originX >> 4, originZ >> 4);
        if (Math.floorMod(chunkGate, gate) != 0) {
            return;
        }
        boolean[] placed = {false};
        BlockState[] veins = {
                com.opamb.barotrauma.registry.ModBlocks.QUARTZ_VEIN.get().defaultBlockState(),
                com.opamb.barotrauma.registry.ModBlocks.PYROMORPHITE_VEIN.get().defaultBlockState(),
                com.opamb.barotrauma.registry.ModBlocks.URANIUM_VEIN.get().defaultBlockState()
        };
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = originX + lx;
                int z = originZ + lz;
                if (!MissionInstance.inMiningZone(x, z)) {
                    continue;
                }
                long hash = veinHash(veinSeed, x, z);
                int floor = SeaTerrain.floorY(seed, x, z);
                int ceiling = SeaTerrain.ceilingY(seed, x, z);
                // 整列是岩（关卡隧道之外）：没有可采矿壁。
                if (ceiling <= floor) {
                    continue;
                }
                // 海底表面：密度由关卡 resourceSpawnChance 决定（basic 0.2 → 1/1024）。
                if (!placed[0] && Math.floorMod(hash, floorModulus) == 0 && floor > minY
                        && floor < ModDimensions.CEILING_BOTTOM_Y
                        && touchesAir(chunk, x, floor, z, lx, lz)) {
                    BlockState vein = veins[(int) Math.floorMod(hash >>> 10, 3L)];
                    setBlock(chunk, x, floor, z, vein);
                    placed[0] = true;
                    // 一半概率向 x 方向再带一格，让矿脉看着是“一簇”而不是单点。
                    if (((hash >>> 11) & 1L) == 0L) {
                        int nx = lx < 15 ? lx + 1 : lx - 1;
                        if (nx >= 0) {
                            int nxWorld = originX + nx;
                            // 邻列海底高度可能不同：必须用邻列自己的 floorY，
                            // 否则矿脉会悬空或埋进岩石里。
                            boolean sameFloor = MissionInstance.inMiningZone(nxWorld, z)
                                    && SeaTerrain.floorY(seed, nxWorld, z) == floor;
                            if (sameFloor
                                    && touchesAir(chunk, nxWorld, floor, z, nx, lz)) {
                                setBlock(chunk, nxWorld, floor, z, vein);
                            }
                        }
                    }
                }
                // 岩壁表面：每列抽 2 个深度，命中岩壁才长。
                if (ceiling - floor <= 8) {
                    continue;
                }
                for (int sample = 0; sample < 2 && !placed[0]; sample++) {
                    long sampleHash = veinHash(hash ^ (0x632BE59BD9B4E019L * (sample + 1L)), x, z);
                    if (Math.floorMod(sampleHash, wallModulus) != 0) {
                        continue;
                    }
                    int y = floor + 3 + (int) Math.floorMod(sampleHash >>> 8,
                            Math.max(1, ceiling - floor - 6));
                    if (y <= minY || y >= ModDimensions.CEILING_BOTTOM_Y) {
                        continue;
                    }
                    if (!isRock(chunk, x, y, z) || !touchesAir(chunk, x, y, z, lx, lz)) {
                        continue;
                    }
                    setBlock(chunk, x, y, z, veins[(int) Math.floorMod(sampleHash >>> 20, 3L)]);
                    placed[0] = true;
                }
            }
        }
    }

    /** 世界生成阶段的岩层判断（矿脉只会替换这三种石头）。 */
    private static boolean isRock(ChunkAccess chunk, int x, int y, int z) {
        BlockState state = getBlock(chunk, x & 15, y, z & 15);
        return state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.TUFF);
    }

    /** 这一格岩壁是否贴着空气（只在同一区块内查，避免触发邻区块生成）。 */
    private static boolean touchesAir(ChunkAccess chunk, int x, int y, int z, int lx, int lz) {
        if (lx > 0 && getBlock(chunk, lx - 1, y, lz).isAir()) return true;
        if (lx < 15 && getBlock(chunk, lx + 1, y, lz).isAir()) return true;
        if (lz > 0 && getBlock(chunk, lx, y, lz - 1).isAir()) return true;
        if (lz < 15 && getBlock(chunk, lx, y, lz + 1).isAir()) return true;
        if (getBlock(chunk, lx, y - 1, lz).isAir()) return true;
        return getBlock(chunk, lx, y + 1, lz).isAir();
    }

    private static BlockState getBlock(ChunkAccess chunk, int lx, int y, int lz) {
        int sectionIndex = (y - chunk.getMinBuildHeight()) >> 4;
        LevelChunkSection[] sections = chunk.getSections();
        if (sectionIndex < 0 || sectionIndex >= sections.length) {
            return Blocks.AIR.defaultBlockState();
        }
        return sections[sectionIndex].getBlockState(lx, y & 15, lz);
    }

    /** 矿脉位置/类型的确定性散列。 */
    private static long veinHash(long seed, int x, int z) {
        long h = seed ^ 0x9E3779B97F4A7C15L;
        h ^= x * 0xC2B2AE3D27D4EB4FL;
        h ^= z * 0x165667B19E3779F9L;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return h;
    }

    private static void fillSection(LevelChunkSection section, BlockState state) {
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    section.setBlockState(x, y, z, state, false);
                }
            }
        }
    }

    private static void setBlock(ChunkAccess chunk, int x, int y, int z, BlockState state) {
        int sectionIndex = (y - chunk.getMinBuildHeight()) >> 4;
        chunk.getSection(sectionIndex).setBlockState(x & 15, y & 15, z & 15, state, false);
    }

    private long worldSeed(RandomState randomState) {
        if (cachedWorldSeed == Long.MIN_VALUE) {
            RandomSource random = randomState
                    .getOrCreateRandomFactory(new ResourceLocation(BarotraumaMod.MOD_ID, "deep_sea"))
                    .fromHashOf("seed");
            cachedWorldSeed = random.nextLong();
        }
        return cachedWorldSeed;
    }

    // ------------------------------------------------------------------
    // ChunkGenerator 必须实现的部分
    // ------------------------------------------------------------------

    @Override
    public void buildSurface(WorldGenRegion region, StructureManager structureManager, RandomState randomState,
                             ChunkAccess chunk) {
        // 地形在 fillFromNoise 里一次写完。
    }

    @Override
    public void applyCarvers(WorldGenRegion region, long seed, RandomState randomState, BiomeManager biomeManager,
                             StructureManager structureManager, ChunkAccess chunk, GenerationStep.Carving step) {
        // 隧道由本生成器自己雕刻。
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {
        // 深海生物后续单独实现。
    }

    @Override
    public int getGenDepth() {
        return ModDimensions.HEIGHT;
    }

    @Override
    public int getMinY() {
        return ModDimensions.MIN_Y;
    }

    @Override
    public int getSeaLevel() {
        return ModDimensions.CEILING_BOTTOM_Y;
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState randomState) {
        return type == Heightmap.Types.OCEAN_FLOOR_WG
                ? ModDimensions.WATER_BOTTOM_Y
                : ModDimensions.CEILING_BOTTOM_Y + 15;
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState randomState) {
        BlockState[] states = new BlockState[ModDimensions.HEIGHT];
        BlockState ice = Blocks.PACKED_ICE.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int i = 0; i < states.length; i++) {
            int y = ModDimensions.MIN_Y + i;
            states[i] = y >= ModDimensions.CEILING_BOTTOM_Y ? ice : stone;
        }
        return new NoiseColumn(ModDimensions.MIN_Y, states);
    }

    @Override
    public void addDebugScreenInfo(List<String> info, RandomState randomState, BlockPos pos) {
        info.add("Barotrauma depth: " + ModDimensions.toMeters(pos.getY()) + " m");
    }
}
