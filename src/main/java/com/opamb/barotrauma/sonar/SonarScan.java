package com.opamb.barotrauma.sonar;

import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * 声纳扫描：把周围空间压成一团点云。
 *
 * <p>做法是"抽稀网格 + 只留表面"：以声纳为中心按 {@code stride} 格采样一个球，
 * 先记下每格是不是实心（这一步只查一次方块），再挑出六个网格邻居里至少有一个是空的格子。
 * 这样输出的是岩壁 / 船体的**轮廓**，而不是一整块实心石头——这才像声纳看到的东西，
 * 而且查询次数从 6 倍降到 1 倍（半径 48 时约 1.6 万次）。</p>
 *
 * <p>三种模式对应原版的被动 / 主动 / 定向（见 wiki 的 Navigation Terminal）：</p>
 * <ul>
 *   <li>{@link Mode#ACTIVE}：360° 全向脉冲，打出什么就显示什么；</li>
 *   <li>{@link Mode#DIRECTIONAL}：只在 30° 锥内打，其余方向不显示；</li>
 *   <li>{@link Mode#PASSIVE}：只听声源和声源附近的弱回波。</li>
 * </ul>
 */
public final class SonarScan {

    /** 地形（岩壁、海底）。 */
    public static final int TYPE_TERRAIN = 0;
    /** 本船船体。 */
    public static final int TYPE_HULL = 1;
    /** 活物接触点。 */
    public static final int TYPE_CONTACT = 2;
    /** 岩壁矿脉（采矿任务）：金色标记，和普通地形分开画。 */
    public static final int TYPE_ORE = 3;

    public static final int MIN_RANGE = 16;
    /**
     * 最大射程。大洞窟横向半宽 180–240，160 的射程连洞壁都看不到，所以放到 248
     * （打包坐标是 9 位偏移 -256..255，248 仍在安全范围内）。
     */
    public static final int MAX_RANGE = 248;
    /** 声纳默认射程（格）。 */
    public static final int DEFAULT_RANGE = 96;
    /** 一次扫描最多多少点（包大小上限）。 */
    public static final int MAX_POINTS = 4096;
    /**
     * 给矿脉点预留的缓冲额度。
     *
     * <p>地形表面点先写满 MAX_POINTS 的话，后面的矿脉点一个都进不去——
     * 采矿任务的金色矿点会在洞窟壁面复杂（表面点 ≥4096）的区域整批消失。
     * 地形最多用到 MAX_POINTS - 预留值，矿脉点始终有位置。</p>
     */
    private static final int VEIN_POINT_RESERVE = 512;
    private static final int CONTACT_POINT_RESERVE = 128;
    private static final int MAX_SOUND_SOURCES = 12;

    /** 定向脉冲的锥角：wiki 写的是 30 度。 */
    public static final float CONE_DEGREES = 30.0F;
    private static final float CONE_COS2 = 0.9330127F; // cos(15°)^2

    /** 声纳工作模式。 */
    public enum Mode {
        /** 360° 主动脉冲。 */
        ACTIVE,
        /** 被动：只听声源及其附近的弱回波。 */
        PASSIVE,
        /** 30° 定向脉冲。 */
        DIRECTIONAL;

        public static Mode byOrdinal(int ordinal) {
            Mode[] values = values();
            return ordinal >= 0 && ordinal < values.length ? values[ordinal] : ACTIVE;
        }

        public int id() {
            return ordinal();
        }
    }

    /**
     * 一个扫描帧。{@code points} 是打包后的点：类型 2 位，x/y/z 偏移各 9 位。
     */
    public record Frame(int range, int[] points) {
        public int size() {
            return points.length;
        }
    }

    private SonarScan() {
    }

    /** 抽稀步长：射程越远格子越粗，保证每次扫描的方块查询数基本恒定。 */
    public static int strideFor(int range) {
        return Math.max(2, (int) Math.round(Mth.clamp(range, MIN_RANGE, MAX_RANGE) / 12.0D));
    }

    /** 全向扫描（主动）。 */
    public static Frame scan(Level level, BlockPos center, int range,
                             @Nullable Set<BlockPos> hull, @Nullable Entity exclude) {
        return scan(level, center, range, hull, exclude, Mode.ACTIVE, 0.0F, 0.0F, 0.0F);
    }

    public static Frame scan(Level level, BlockPos center, int range,
                             @Nullable Set<BlockPos> hull, @Nullable Entity exclude,
                             Mode mode, float dirX, float dirY, float dirZ) {
        return scan(level, center, range, hull, exclude, mode, dirX, dirY, dirZ, 0);
    }

    public static Frame listen(Level level, BlockPos center, int range, int shipSoundRange) {
        return scan(level, center, range, null, null, Mode.PASSIVE, 0, 0, 0, shipSoundRange);
    }

    private static Frame scan(Level level, BlockPos center, int range,
                              @Nullable Set<BlockPos> hull, @Nullable Entity exclude,
                              Mode mode, float dirX, float dirY, float dirZ, int shipSoundRange) {
        int r = Mth.clamp(range, MIN_RANGE, MAX_RANGE);

        // 定向模式的锥向；没给方向就退化成全向
        float length = Mth.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        boolean directional = mode == Mode.DIRECTIONAL && Float.isFinite(length) && length > 1.0E-4F;
        float ux = directional ? dirX / length : 0.0F;
        float uy = directional ? dirY / length : 0.0F;
        float uz = directional ? dirZ / length : 0.0F;

        int[] buffer = new int[MAX_POINTS];
        int count = 0;

        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();
        boolean passive = mode == Mode.PASSIVE;
        List<SoundSource> sources = passive ? audibleSources(level, center, r, shipSoundRange, exclude) : List.of();

        if (!passive || !sources.isEmpty()) {
            int terrainRange = r;
            if (passive) {
                int maxReach = shipSoundRange;
                for (SoundSource source : sources) {
                    maxReach = Math.max(maxReach, source.reach());
                }
                terrainRange = Math.min(r, maxReach);
            }
            int terrainRangeSq = terrainRange * terrainRange;
            int stride = strideFor(terrainRange);
            // 向上取整：r 不是 stride 整数倍时，射程边缘也要有采样点；
            // 球外点仍由 x²+y²+z² > r² 跳过，不会生成虚假球壳。
            int base = ((terrainRange + stride - 1) / stride) * stride;
            int n = 2 * (base / stride) + 2;
            // Keep sampling the same world lattice while the submarine moves.
            int startX = -base - Math.floorMod(cx, stride);
            int startY = -base - Math.floorMod(cy, stride);
            int startZ = -base - Math.floorMod(cz, stride);

            // 三态：0 = 不知道（球外 / 区块没加载），1 = 实心，2 = 空。
            // 之前用的是 boolean 且默认 true（"球外当实心"），结果球边界那一圈全被判成"实心且有空的邻居"，
            // 屏幕上就出现一个完美的球壳——用户看到的"一转就变成球"。未加载区块同理。
            byte[] kind = new byte[n * n * n];

            int minY = level.getMinBuildHeight();
            int maxY = level.getMaxBuildHeight();
            float coneMargin = stride * 2.0F;
            for (int i = 0; i < n; i++) {
                int x = startX + i * stride;
                int wx = cx + x;
                int chunkX = wx >> 4;
                int lx = wx & 15;
                int x2 = x * x;
                for (int k = 0; k < n; k++) {
                    int z = startZ + k * stride;
                    int xz2 = x2 + z * z;
                    if (xz2 > terrainRangeSq) {
                        continue;
                    }
                    int wz = cz + z;
                    int chunkZ = wz >> 4;
                    // 关键：没加载的区块**不能**去读。Level#getBlockState 会同步加载区块，
                    // 一次 48 m 扫描会硬拉 49 个区块，卡掉两百毫秒。读不到就保持"不知道"。
                    if (!level.hasChunk(chunkX, chunkZ)) {
                        continue;
                    }
                    net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                    net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
                    int lz = wz & 15;
                    for (int j = 0; j < n; j++) {
                        int y = startY + j * stride;
                        int distSq = xz2 + y * y;
                        if (distSq > terrainRangeSq) {
                            continue;
                        }
                        if (directional && !inExpandedCone(x, y, z, distSq, ux, uy, uz, coneMargin)) {
                            continue;
                        }
                        int wy = cy + y;
                        if (wy < minY || wy >= maxY) {
                            kind[index(i, j, k, n)] = EMPTY;
                            continue;
                        }
                        int si = (wy - minY) >> 4;
                        net.minecraft.world.level.chunk.LevelChunkSection section =
                                si >= 0 && si < sections.length ? sections[si] : null;
                        if (section == null || section.hasOnlyAir()) {
                            kind[index(i, j, k, n)] = EMPTY;
                            continue;
                        }
                        BlockState state = section.getBlockState(lx, wy & 15, lz);
                        kind[index(i, j, k, n)] = (byte) (state.isAir() || !state.getFluidState().isEmpty()
                                ? EMPTY
                                : (state.getBlock() instanceof com.opamb.barotrauma.block.MineralVeinBlock
                                ? ORE : SOLID));
                    }
                }
            }

            int terrainBudget = MAX_POINTS - VEIN_POINT_RESERVE - CONTACT_POINT_RESERVE;
            for (int i = 0; i < n && count < terrainBudget; i++) {
                for (int j = 0; j < n && count < terrainBudget; j++) {
                    for (int k = 0; k < n && count < terrainBudget; k++) {
                        byte blockKind = kind[index(i, j, k, n)];
                        if (blockKind != SOLID) {
                            continue;
                        }
                        int x = startX + i * stride;
                        int y = startY + j * stride;
                        int z = startZ + k * stride;
                        if (directional && !inCone(x, y, z, ux, uy, uz)) {
                            continue;
                        }
                        int faceAxis = echoFaceAxis(kind, n, i, j, k, x, y, z, passive, sources);
                        if (faceAxis == 0) {
                            continue;
                        }
                        buffer[count++] = pack(TYPE_TERRAIN, x, y, z) | (faceAxis << 29);
                    }
                }
            }
        }

        // ---- 矿脉：按区块调色板精确找，不依赖上面的抽稀网格 ----
        // 矿脉只有 1~3 格，按 stride 抽稀很容易漏掉；原作的矿物扫描也是单独标簇的。
        if (!passive) {
            count = addVeinPoints(level, cx, cy, cz, r, buffer, count, directional, ux, uy, uz);
        }

        // ---- 本船船体（精确坐标，自己永远看得见） ----
        if (hull != null) {
            for (BlockPos pos : hull) {
                if (count >= MAX_POINTS) {
                    break;
                }
                int dx = pos.getX() - cx;
                int dy = pos.getY() - cy;
                int dz = pos.getZ() - cz;
                if (dx * dx + dy * dy + dz * dz > r * r) {
                    continue;
                }
                buffer[count++] = pack(TYPE_HULL, dx, dy, dz);
            }
        }

        // ---- 接触点：被动模式靠的就是这些"声源" ----
        if (passive) {
            for (SoundSource source : sources) {
                if (source.contact() && count < MAX_POINTS) {
                    buffer[count++] = pack(TYPE_CONTACT, source.x(), source.y(), source.z());
                }
            }
            return new Frame(r, Arrays.copyOf(buffer, count));
        }
        for (Entity entity : detectableEntities(level, center, r, exclude)) {
            if (count >= MAX_POINTS) {
                break;
            }
            int dx = Mth.floor(entity.getX()) - cx;
            int dy = Mth.floor(entity.getY()) - cy;
            int dz = Mth.floor(entity.getZ()) - cz;
            if (dx * dx + dy * dy + dz * dz > r * r) {
                continue;
            }
            if (directional && !inCone(dx, dy, dz, ux, uy, uz)) {
                continue;
            }
            buffer[count++] = pack(TYPE_CONTACT, dx, dy, dz);
        }

        return new Frame(r, Arrays.copyOf(buffer, count));
    }

    public static int[] hullPoints(@Nullable Set<BlockPos> hull, BlockPos center) {
        if (hull == null) {
            return new int[0];
        }
        int[] points = new int[Math.min(hull.size(), MAX_POINTS)];
        int count = 0;
        for (BlockPos pos : hull) {
            int x = pos.getX() - center.getX();
            int y = pos.getY() - center.getY();
            int z = pos.getZ() - center.getZ();
            if (Math.abs(x) > MAX_RANGE || Math.abs(y) > MAX_RANGE || Math.abs(z) > MAX_RANGE) {
                continue;
            }
            points[count++] = pack(TYPE_HULL, x, y, z);
            if (count == points.length) {
                break;
            }
        }
        return Arrays.copyOf(points, count);
    }

    private record SoundSource(int x, int y, int z, int radius, boolean contact) {
        int reach() {
            return (int) Math.ceil(Math.sqrt(x * x + y * y + z * z)) + radius;
        }

        boolean illuminates(int dx, int dy, int dz) {
            int ox = dx - x;
            int oy = dy - y;
            int oz = dz - z;
            return ox * ox + oy * oy + oz * oz <= radius * radius;
        }
    }

    private static int echoFaceAxis(byte[] kind, int n, int i, int j, int k, int x, int y, int z,
                                       boolean passive, List<SoundSource> sources) {
        if (!passive) {
            return exposedAxis(kind, n, i, j, k, -x, -y, -z);
        }
        for (SoundSource source : sources) {
            if (source.illuminates(x, y, z)) {
                int axis = exposedAxis(kind, n, i, j, k, source.x - x, source.y - y, source.z - z);
                if (axis != 0) {
                    return axis;
                }
            }
        }
        return 0;
    }

    private static int exposedAxis(byte[] kind, int n, int i, int j, int k, int x, int y, int z) {
        int nx = x != 0 && knownEmpty(kind, i + Integer.signum(x), j, k, n) ? Math.abs(x) : 0;
        int ny = y != 0 && knownEmpty(kind, i, j + Integer.signum(y), k, n) ? Math.abs(y) : 0;
        int nz = z != 0 && knownEmpty(kind, i, j, k + Integer.signum(z), n) ? Math.abs(z) : 0;
        if (nx == 0 && ny == 0 && nz == 0) {
            return 0;
        }
        return nx >= ny && nx >= nz ? 1 : ny >= nz ? 2 : 3;
    }

    private static List<SoundSource> audibleSources(Level level, BlockPos center, int range,
                                                    int shipSoundRange, @Nullable Entity exclude) {
        List<SoundSource> sources = new ArrayList<>(MAX_SOUND_SOURCES);
        if (shipSoundRange > 0) {
            sources.add(new SoundSource(0, 0, 0, shipSoundRange, false));
        }
        // A submerged, moving entity is the initial external sound source. Quiet contacts need an active ping.
        for (Entity entity : detectableEntities(level, center, Math.min(range, 34), exclude)) {
            Vec3 velocity = entity.getDeltaMovement();
            double speed = velocity.length();
            if (speed < 0.045D) {
                continue;
            }
            int audibleRange = Math.min(34, (int) Math.round(8 + 45 * speed));
            BlockPos pos = entity.blockPosition();
            int x = pos.getX() - center.getX();
            int y = pos.getY() - center.getY();
            int z = pos.getZ() - center.getZ();
            int reach = Math.min(range, audibleRange);
            if (x * x + y * y + z * z > reach * reach) {
                continue;
            }
            sources.add(new SoundSource(x, y, z, Math.max(6, audibleRange / 2), true));
            if (sources.size() == MAX_SOUND_SOURCES) {
                break;
            }
        }
        return sources;
    }

    private static List<Entity> detectableEntities(Level level, BlockPos center, int range, @Nullable Entity exclude) {
        return level.getEntities(exclude, new AABB(center).inflate(range), entity -> {
            if (!(entity instanceof LivingEntity) || !entity.isAlive() || entity.isSpectator()) {
                return false;
            }
            Vec3 pos = entity.position();
            return entity.isInWater() || (OceanEnvironment.isInOcean(level, pos)
                    && !OceanEnvironment.isInsideShipCompartment(level, pos)
                    && !OceanEnvironment.isInOutpostDryZone(level, pos));
        });
    }

    /**
     * 精确标出射程内的矿脉格。
     *
     * <p>只遍历已加载区块；用 section 的调色板跳过没有矿脉的区段。</p>
     */
    private static int addVeinPoints(Level level, int cx, int cy, int cz, int r,
                                     int[] buffer, int count,
                                     boolean directional, float ux, float uy, float uz) {
        int chunkRadius = (r >> 4) + 1;
        int centerChunkX = cx >> 4;
        int centerChunkZ = cz >> 4;
        int rSq = r * r;
        BlockPos.MutableBlockPos neighborCursor = new BlockPos.MutableBlockPos();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            int chunkX = centerChunkX + dx;
            int minChunkX = chunkX << 4;
            int clampedX = Mth.clamp(cx, minChunkX, minChunkX + 15) - cx;
            int cdxSq = clampedX * clampedX;
            if (cdxSq > rSq) {
                continue;
            }
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                int chunkZ = centerChunkZ + dz;
                int minChunkZ = chunkZ << 4;
                int clampedZ = Mth.clamp(cz, minChunkZ, minChunkZ + 15) - cz;
                if (cdxSq + clampedZ * clampedZ > rSq) {
                    continue;
                }
                if (!level.hasChunk(chunkX, chunkZ)) {
                    continue;
                }
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(chunkX, chunkZ);
                net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    net.minecraft.world.level.chunk.LevelChunkSection section = sections[si];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }
                    // 先按 Y 区间剪枝：调色板检查通过不代表这一层在声纳球内。
                    int sectionY = chunk.getMinBuildHeight() + (si << 4);
                    if (sectionY + 15 < cy - r || sectionY > cy + r) {
                        continue;
                    }
                    if (!section.getStates().maybeHas(state ->
                            state.getBlock() instanceof com.opamb.barotrauma.block.MineralVeinBlock)) {
                        continue;
                    }
                    for (int ly = 0; ly < 16; ly++) {
                        for (int lx = 0; lx < 16; lx++) {
                            for (int lz = 0; lz < 16; lz++) {
                                if (!(section.getBlockState(lx, ly, lz).getBlock()
                                        instanceof com.opamb.barotrauma.block.MineralVeinBlock)) {
                                    continue;
                                }
                                int ox = (chunkX << 4) + lx - cx;
                                int oy = sectionY + ly - cy;
                                int oz = (chunkZ << 4) + lz - cz;
                                if (ox * ox + oy * oy + oz * oz > rSq) {
                                    continue;
                                }
                                if (directional && !inCone(ox, oy, oz, ux, uy, uz)) {
                                    continue;
                                }
                                // 同一簇只标最小角：否则一个 2–3 格的矿簇会在声纳上
                                // 刷出好几个金点，看起来"一扫全是矿"。
                                int wx = (chunkX << 4) + lx;
                                int wy = sectionY + ly;
                                int wz = (chunkZ << 4) + lz;
                                // 只有相邻矿格本身也会被本次扫描输出时才让它抑制当前点；
                                // 射程外/锥外的邻居不能把可见矿脉挤掉。
                                if (veinSuppresses(level, section, neighborCursor, lx, ly, lz, wx, wy, wz, ox, oy, oz,
                                        -1, 0, 0, rSq, directional, ux, uy, uz)
                                        || veinSuppresses(level, section, neighborCursor, lx, ly, lz, wx, wy, wz, ox, oy, oz,
                                        0, -1, 0, rSq, directional, ux, uy, uz)
                                        || veinSuppresses(level, section, neighborCursor, lx, ly, lz, wx, wy, wz, ox, oy, oz,
                                        0, 0, -1, rSq, directional, ux, uy, uz)) {
                                    continue;
                                }
                                if (count >= MAX_POINTS - CONTACT_POINT_RESERVE) {
                                    return count;
                                }
                                buffer[count++] = pack(TYPE_ORE, ox, oy, oz);
                            }
                        }
                    }
                }
            }
        }
        return count;
    }

    /** 相邻矿格是否会出现在本次扫描里；是则当前格不单独标点。 */
    private static boolean veinSuppresses(Level level,
                                          net.minecraft.world.level.chunk.LevelChunkSection section,
                                          BlockPos.MutableBlockPos cursor,
                                          int lx, int ly, int lz,
                                          int wx, int wy, int wz,
                                          int ox, int oy, int oz, int dx, int dy, int dz,
                                          int rSq, boolean directional,
                                          float ux, float uy, float uz) {
        int nx = ox + dx;
        int ny = oy + dy;
        int nz = oz + dz;
        if (nx * nx + ny * ny + nz * nz > rSq) {
            return false;
        }
        if (directional && !inCone(nx, ny, nz, ux, uy, uz)) {
            return false;
        }
        int nlx = lx + dx;
        int nly = ly + dy;
        int nlz = lz + dz;
        if (nlx >= 0 && nly >= 0 && nlz >= 0) {
            return section.getBlockState(nlx, nly, nlz).getBlock()
                    instanceof com.opamb.barotrauma.block.MineralVeinBlock;
        }
        return isVein(level, cursor, wx + dx, wy + dy, wz + dz);
    }

    /** 这一格是不是矿脉（用于合并同簇金点）；区块没加载时直接当不是。 */
    private static boolean isVein(Level level, BlockPos.MutableBlockPos cursor, int x, int y, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) {
            return false;
        }
        cursor.set(x, y, z);
        return level.getBlockState(cursor).getBlock()
                instanceof com.opamb.barotrauma.block.MineralVeinBlock;
    }

    /** 采样阶段用的宽松圆锥预检：多留 2*stride 边界，保证锥内点查六邻不会漏掉锥外紧邻的空网格。 */
    private static boolean inExpandedCone(int x, int y, int z, int distSq,
                                          float ux, float uy, float uz, float margin) {
        if (distSq <= margin * margin) {
            return true;
        }
        float dot = x * ux + y * uy + z * uz;
        if (dot <= -margin) {
            return false;
        }
        float expandedDot = dot + margin;
        if (expandedDot <= 0.0F) {
            return false;
        }
        float dist = Mth.sqrt(distSq);
        float shrunk = Math.max(0.0F, dist - margin);
        return expandedDot * expandedDot >= CONE_COS2 * shrunk * shrunk;
    }

    /** 点是否落在以原点到该方向为中心的 30° 圆锥内。 */
    static boolean inCone(int x, int y, int z, float ux, float uy, float uz) {
        float dot = x * ux + y * uy + z * uz;
        if (dot <= 0.0F) {
            return false;
        }
        float lengthSq = x * x + y * y + z * z;
        return dot * dot >= CONE_COS2 * lengthSq;
    }

    /** 三态网格：不知道（球外 / 未加载）、实心、空；矿脉单独标出来给声纳上色。 */
    private static final byte UNKNOWN = 0;
    private static final byte SOLID = 1;
    private static final byte EMPTY = 2;
    private static final byte ORE = 3;

    private static int index(int i, int j, int k, int n) {
        return (i * n + j) * n + k;
    }

    /** 只有"确定是空的"邻居才算数；网格外和未加载一律是"不知道"，不当成空。 */
    private static boolean knownEmpty(byte[] kind, int i, int j, int k, int n) {
        if (i < 0 || j < 0 || k < 0 || i >= n || j >= n || k >= n) {
            return false;
        }
        return kind[index(i, j, k, n)] == EMPTY;
    }

    /**
     * 打包一个点：类型 2 位 + 三个 9 位坐标（偏移 256，覆盖 −256..255）。
     *
     * <p>原来是 8 位 + 偏移 64（只支持 −64..191），射程一旦超过 64 格，负方向的坐标就会被
     * 截断成垃圾值。放到 9 位之后，160 格射程也能正确表示。</p>
     */
    public static int pack(int type, int dx, int dy, int dz) {
        return ((type & 0x3) << 27)
                | ((dx + 256) & 0x1FF)
                | (((dy + 256) & 0x1FF) << 9)
                | (((dz + 256) & 0x1FF) << 18);
    }

    public static int type(int point) {
        return (point >>> 27) & 0x3;
    }

    /** 0 unspecified, 1 X, 2 Y, 3 Z. The face sign is irrelevant to the echo tail. */
    public static int echoFaceAxis(int point) {
        return (point >>> 29) & 0x3;
    }

    public static int x(int point) {
        return (point & 0x1FF) - 256;
    }

    public static int y(int point) {
        return ((point >>> 9) & 0x1FF) - 256;
    }

    public static int z(int point) {
        return ((point >>> 18) & 0x1FF) - 256;
    }
}
