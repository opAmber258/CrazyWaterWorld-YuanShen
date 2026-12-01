package com.opamb.barotrauma.world;

import com.opamb.barotrauma.block.BulkheadDoorBlock;
import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.world.level.LevelParams;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * 哨站与潜艇之间的对接结构（2026-11-07 按实机存档重做）。
 *
 * <p>竖剖面（中心 x=0、z=0）：</p>
 * <pre>
 *   y=-62  哨站内部地面
 *   y=-63  站内地板表层：3×1 洞口 + 5×3 半砖围沿
 *   y=-64  哨站外壳底层 + 站侧水平舱口（3×1，对接时打开）
 *   -65..-67  气闸室内部 5×3×3，两侧 x=±3 各一扇 2 格高舱壁门
 *   y=-68  气闸室地板（5×3 平台）+ 中层舱口
 *   y=-69  潜艇顶部舱口（紧贴中层平台下方，两层舱口上下叠着）
 *   -70..-72  潜艇内部
 *   y=-73  潜艇底部
 * </pre>
 *
 * <p>铁梯立在 x=0、z=0 的一列：潜艇内部、竖井、气闸室、站内地板洞口各有一段；
 * 三道水平舱口占掉的那一格本身在打开时算攀爬面（{@link HatchBlock#isLadder}），
 * 所以梯子和舱口不需要互相伸进对方方块——这正好是原版"梯子伸出舱门半格"的
 * 方块化等价物。</p>
 *
 * <p>气闸室的四角和地板边条都必须封死：只留两道舱口和两扇侧门，否则开舱口
 * 时海水会从缝隙灌进竖井，再从艇顶舱口进船（用户实测的"对接时船里进水"）。</p>
 */
public final class DockingBay {

    /** 通道中心（= 哨站中心 x/z）。 */
    public static final int X = 0;
    public static final int Z = 0;
    /** 竖井内部 x 方向 3 格：x -1..1。 */
    public static final int HALF_WIDTH = 1;
    /** 气闸室内部：5 长（x -2..2）× 3 深（z -1..1）。 */
    public static final int ROOM_HALF_X = 2;
    public static final int ROOM_HALF_Z = 1;
    private static final int ENTRANCE_ROCK_SLOPE = 8;

    /** 哨站外壳底层（也是站侧舱口所在层）。 */
    public static final int STATION_FLOOR_Y = OutpostBuilder.MIN_Y;
    /** 站内地板表层：开洞 + 半砖围沿。 */
    public static final int STATION_FLOOR_UPPER_Y = STATION_FLOOR_Y + 1;
    /** 站侧水平舱口 y。 */
    public static final int STATION_HATCH_Y = STATION_FLOOR_Y;
    /** 气闸室中层水平舱口 y。 */
    public static final int MID_HATCH_Y = -68;
    /** 潜艇顶部水平舱口 y（船顶，紧贴中层平台下方）。 */
    public static final int SUB_HATCH_Y = -69;
    /** 旧存档潜艇仍停在 -78，顶部舱口在 -74；开合舱口时兼容一下。 */
    public static final int LEGACY_SUB_HATCH_Y = -74;

    /** 气闸室内部 y 范围（3 高）。 */
    public static final int ROOM_MIN_Y = -67;
    public static final int ROOM_MAX_Y = -65;
    /** 下层竖井内部 y 范围（3 高）。 */
    public static final int SHAFT_TOP_Y = -69;
    public static final int SHAFT_BOTTOM_Y = -71;
    /** 两侧舱壁门的下半格 y（占 -67..-66 两格）。 */
    public static final int SIDE_DOOR_Y = -67;

    /**
     * 一座哨站的原点（站中心 x/z）。主站是 (0,0)；每个任务副本在自己的锚点
     * 再生成一座一模一样的站，所以对接相关的判定都必须先找到站点再算相对坐标。
     */
    public record Site(int x, int z) {
        public static final Site MAIN = new Site(0, 0);

        /** 第 {@code slot} 个副本站的站点（和 {@link MissionInstance#anchorForRound} 同一套坐标）。 */
        public static Site forSlot(int slot) {
            MissionInstance.Anchor anchor = MissionInstance.anchorForRound(slot);
            return new Site(anchor.x(), anchor.z());
        }

        public BlockPos at(int localX, int y, int localZ) {
            return new BlockPos(x + localX, y(y), z + localZ);
        }

        public BlockPos at(Level level, int localX, int y, int localZ) {
            return new BlockPos(x + localX, y + heightOffset(level), z + localZ);
        }

        public int y(int referenceY) {
            int campaignOffset = CampaignLevels.stationOffset(this);
            return referenceY + (campaignOffset != 0 ? campaignOffset : MissionInstance.stationOffsetY(x, z));
        }

        int heightOffset(Level level) {
            int active = y(0);
            if (level == null || equals(MAIN) || (active != 0 && !level.isClientSide())) {
                return active;
            }
            // 专用服务器的客户端和离开后的旧站，从已经同步的哨站方块识别标高。
            return hasStationBlocks(level, MissionInstance.DESTINATION_OFFSET_Y)
                    ? MissionInstance.DESTINATION_OFFSET_Y : active;
        }

        boolean hasStationBlocks(Level level, int offset) {
            if (level == null) {
                return false;
            }
            BlockPos floor = new BlockPos(x + 10, STATION_FLOOR_Y + offset, z);
            BlockPos hatch = new BlockPos(x, STATION_HATCH_Y + offset, z);
            return (level.hasChunkAt(floor) && level.getBlockState(floor).is(ModShipBlocks.STATION_PLATING.get()))
                    || (level.hasChunkAt(hatch) && level.getBlockState(hatch).getBlock() instanceof HatchBlock);
        }
    }

    /** 站点/水腔的横向判定半径（比建筑外墙大，覆盖站下水腔和停靠的潜艇）。 */
    private static final int SITE_RADIUS = 40;

    /** 世界生成用：这个区块可能碰到的站点（主站 + 本轮副本的出发站/目的站）。 */
    public static java.util.List<Site> sitesNear(ChunkPos pos) {
        java.util.List<Site> sites = new java.util.ArrayList<>(3);
        sites.add(Site.MAIN);
        int centerX = pos.getMiddleBlockX();
        int centerZ = pos.getMiddleBlockZ();
        for (MissionInstance.Anchor anchor : anchorsNear(centerX)) {
            Site destination = new Site(anchor.x(), anchor.z());
            if (Math.abs(centerX - destination.x()) <= SITE_RADIUS
                    && Math.abs(centerZ - destination.z()) <= SITE_RADIUS) {
                sites.add(destination);
            }
            Site start = MissionInstance.startSite(anchor);
            if (Math.abs(centerX - start.x()) <= SITE_RADIUS
                    && Math.abs(centerZ - start.z()) <= SITE_RADIUS) {
                sites.add(start);
            }
        }
        return sites;
    }

    /**
     * 当前 x 附近要检查的槽位：活动槽位 + base±1。
     *
     * <p>旧存档锚点不按当前 {@link MissionInstance#SPACING}（例如旧槽位 5 的锚点
     * 25120 会落在 base=3 的 base±1 之外），所以活动槽位要单独加。反过来，
     * 旧锚点也可能正好等于某个默认槽位的锚点（旧槽位 4 的 24096 = 新布局槽位 2），
     * 那个默认槽位的出发站是虚构的（24288）——按 x 去重，只保留活动槽位，
     * 否则 {@code siteAt} 会认出不存在的站并给它建哨站。</p>
     */
    private static java.util.List<MissionInstance.Anchor> anchorsNear(int x) {
        int base = Math.max(0, Math.round((x - MissionInstance.BASE_X)
                / (float) MissionInstance.SPACING));
        int first = Math.max(0, base - 1);
        int last = base + 1;
        java.util.List<MissionInstance.Anchor> out = new java.util.ArrayList<>(4);
        java.util.Set<Integer> seenX = new java.util.HashSet<>();
        MissionInstance.RouteLevel level = MissionInstance.routeLevel();
        if (level != null) {
            // 活动槽位优先：它的锚点才是真实存在的那个。
            MissionInstance.Anchor active = MissionInstance.anchorForRound(
                    Math.max(0, level.slot()));
            out.add(active);
            seenX.add(active.x());
        }
        for (int slot = first; slot <= last; slot++) {
            MissionInstance.Anchor anchor = MissionInstance.anchorForRound(slot);
            if (seenX.add(anchor.x())) {
                out.add(anchor);
            }
        }
        return out;
    }

    /**
     * 找出包含 (x,z) 的哨站；不在任何站范围就返回 null。
     * 副本关卡里同时有出发站和目的站，两个都要能认出来。
     */
    public static Site siteAt(int x, int z) {
        if (Math.abs(x) <= SITE_RADIUS && Math.abs(z) <= SITE_RADIUS) {
            return Site.MAIN;
        }
        if (x < 0) {
            return CampaignLevels.nearbySite(x, z, SITE_RADIUS);
        }
        for (MissionInstance.Anchor anchor : anchorsNear(x)) {
            Site destination = new Site(anchor.x(), anchor.z());
            if (Math.abs(x - destination.x()) <= SITE_RADIUS
                    && Math.abs(z - destination.z()) <= SITE_RADIUS) {
                return destination;
            }
            Site start = MissionInstance.startSite(anchor);
            if (Math.abs(x - start.x()) <= SITE_RADIUS
                    && Math.abs(z - start.z()) <= SITE_RADIUS) {
                return start;
            }
        }
        return null;
    }

    private DockingBay() {
    }

    /** 该 (x,z) 是否落在梯子所在的 3×1 通道（用户存档的竖井是敞开的，没有额外墙）。 */
    public static boolean inTube(int x, int z) {
        return Math.abs(x - X) <= HALF_WIDTH && z == Z;
    }

    /** 该 (x,z) 是否落在气闸室内部（5×3）。 */
    public static boolean inRoom(int x, int z) {
        return Math.abs(x - X) <= ROOM_HALF_X && Math.abs(z - Z) <= ROOM_HALF_Z;
    }

    /**
     * 上一版误把潜艇顶到 -68、顶掉了站侧 5×3 平台；旧档降 1 格后补回平台和中层舱口。
     * 只用于 {@link StarterSub#PREV_ORIGIN_Y} 的迁移，不参与正常世界生成。
     */
    public static void restoreMidDeck(ServerLevel level) {
        BlockState plating = ModShipBlocks.STATION_PLATING.get().defaultBlockState();
        for (int x = X - ROOM_HALF_X; x <= X + ROOM_HALF_X; x++) {
            for (int z = Z - ROOM_HALF_Z; z <= Z + ROOM_HALF_Z; z++) {
                level.setBlock(new BlockPos(x, MID_HATCH_Y, z), plating, 3);
            }
        }
        for (int sx = -1; sx <= 1; sx += 2) {
            level.setBlock(new BlockPos(X + sx * (ROOM_HALF_X + 1), MID_HATCH_Y, Z), plating, 3);
        }
        for (int i = 0; i < 3; i++) {
            int x = X - HALF_WIDTH + i;
            BlockState state = ModShipBlocks.HATCH.get().defaultBlockState()
                    .setValue(HatchBlock.FACING, Direction.NORTH)
                    .setValue(HatchBlock.PART, HatchBlock.Part.values()[i])
                    .setValue(HatchBlock.OPEN, true);
            level.setBlock(new BlockPos(x, MID_HATCH_Y, Z), state, 3);
        }
        ensureHatchRow(level, Site.MAIN, MID_HATCH_Y);
    }

    /**
     * 某个站点「靠泊标准位」的核心坐标，按存档里出生潜艇的布局版本算。
     *
     * <p>靠泊吸附、声纳对接判定必须用同一套坐标，否则船会被吸到别的版本的
     * 码头位上，舱口对不上、看起来就是「对接对歪了」。</p>
     */
    public static BlockPos dockCore(Site site, StarterSub.Layout layout) {
        return layout.coreAt(site.x(), site.z()).offset(0, site.y(0), 0);
    }

    /** 是不是出生潜艇在码头的位置（三代布局的核心位都认，y 覆盖新旧几版）。 */
    public static boolean isDockedCore(BlockPos core) {
        Site site = siteAt(core.getX(), core.getZ());
        if (site == null) {
            return false;
        }
        // 儒艮号（旧/新两代）：只认 x/z 对齐 + 标称位/低一格，
        // 和 StarterSub.starterCore 同一判定。
        for (StarterSub.Layout layout : StarterSub.Layout.values()) {
            if (layout.dugong()
                    && StarterSub.isStarterCoreAt(dockCore(site, layout), core)) {
                return true;
            }
        }
        // 旧出生潜艇在码头里的几版位置。
        return core.getX() == site.x() + 1
                && core.getZ() == site.z() - 3
                && core.getY() >= site.y(StarterSub.LEGACY_ORIGIN_Y + 1)
                && core.getY() <= site.y(StarterSub.ORIGIN_Y + 1);
    }

    /** 船体扫描用站侧中层舱口封住对接缝。站侧平台以外的空格仍通海。 */
    public static boolean isDockCapRow(BlockPos pos) {
        return isStationDockHatch(pos, true);
    }

    /** 站侧/中层 3×1 舱口格（中层舱口现在就是潜艇顶部舱口）。 */
    public static boolean isStationDockHatch(BlockPos pos) {
        return isStationDockHatch(pos, false);
    }

    private static boolean isStationDockHatch(BlockPos pos, boolean midOnly) {
        int y = pos.getY();
        int deepY = y - MissionInstance.DESTINATION_OFFSET_Y;
        if (y != MID_HATCH_Y && deepY != MID_HATCH_Y
                && (midOnly || (y != STATION_HATCH_Y && deepY != STATION_HATCH_Y))) {
            return false;
        }
        Site site = siteAt(pos.getX(), pos.getZ());
        return site != null
                && pos.getZ() == site.z()
                && Math.abs(pos.getX() - site.x()) <= HALF_WIDTH
                && (y == site.y(MID_HATCH_Y) || (!midOnly && y == site.y(STATION_HATCH_Y)));
    }

    /** 气闸室两侧的舱壁门：站体方块，不能算进潜艇船体（否则潜艇上移后会连成一片）。 */
    public static boolean isStationSideDoor(BlockPos pos) {
        Site site = siteAt(pos.getX(), pos.getZ());
        return site != null
                && pos.getZ() == site.z()
                && Math.abs(pos.getX() - site.x()) == ROOM_HALF_X + 1
                && (pos.getY() == site.y(SIDE_DOOR_Y) || pos.getY() == site.y(SIDE_DOOR_Y + 1));
    }

    /** 站内竖井/地板洞口的铁梯：不属于潜艇，装配时不能被 collectBlocks 收走。 */
    public static boolean isStationLadder(BlockPos pos) {
        Site site = siteAt(pos.getX(), pos.getZ());
        return site != null
                && pos.getX() == site.x() && pos.getZ() == site.z()
                && pos.getY() >= site.y(MID_HATCH_Y) && pos.getY() <= site.y(STATION_FLOOR_UPPER_Y);
    }

    /** 站侧气闸室和相邻的舱口足迹，使用各格实际占用的半开区间。 */
    public static boolean inDryZone(double x, double z, double y) {
        Site site = siteAt((int) Math.floor(x), (int) Math.floor(z));
        return site != null && inDryZone(site, x, z, (int) Math.floor(y) - site.y(0));
    }

    private static boolean inDryZone(Site site, double x, double z, int layer) {
        if (layer < SUB_HATCH_Y || layer > STATION_FLOOR_UPPER_Y) {
            return false;
        }
        int lx = (int) Math.floor(x) - site.x();
        int lz = (int) Math.floor(z) - site.z();
        return layer >= ROOM_MIN_Y && layer <= ROOM_MAX_Y
                ? inRoom(lx, lz) : inTube(lx, lz);
    }

    public static boolean isDryPassage(Level level, Vec3 point) {
        if (level == null) {
            return false;
        }
        BlockPos cell = BlockPos.containing(point);
        Site site = siteAt(cell.getX(), cell.getZ());
        if (site == null) {
            return false;
        }
        int offset = site.heightOffset(level);
        int localY = cell.getY() - offset;
        if (!inDryZone(site, point.x, point.z, localY)) {
            return false;
        }
        if (!site.equals(Site.MAIN) && !hasBerth(level, site)) {
            return false;
        }
        if (localY == SUB_HATCH_Y) {
            return level.getBlockState(cell).getBlock() instanceof HatchBlock
                    && level.getBlockState(cell.above()).getBlock() instanceof HatchBlock;
        }
        return true;
    }

    public static boolean hasBerth(Level level, Site site) {
        BlockPos hatch = site.at(level, 0, MID_HATCH_Y, 0);
        return level.hasChunkAt(hatch) && level.getBlockState(hatch).getBlock() instanceof HatchBlock;
    }

    // ------------------------------------------------------------------
    // 世界生成：哨站侧通道
    // ------------------------------------------------------------------

    /** 由 {@link OutpostBuilder#build} 调用：挖洞、砌气闸室/竖井、放梯子/侧门/舱口。 */
    public static void buildStation(ChunkAccess chunk, Site site) {
        ChunkPos pos = chunk.getPos();
        int sx = site.x();
        int sz = site.z();
        BlockState plating = ModShipBlocks.STATION_PLATING.get().defaultBlockState();
        BlockState slab = Blocks.SMOOTH_STONE_SLAB.defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.BOTTOM)
                .setValue(SlabBlock.WATERLOGGED, Boolean.FALSE);

        // 站内地板两层都开 3×1 洞：只开 -64 会被 -63 的表层挡住。
        for (int y = STATION_FLOOR_Y; y <= STATION_FLOOR_UPPER_Y; y++) {
            for (int x = sx - HALF_WIDTH; x <= sx + HALF_WIDTH; x++) {
                setAir(chunk, x, site.y(y), sz);
            }
        }
        // -63 洞口围一圈半砖（5×3），和实机存档一致。
        for (int z = sz - 1; z <= sz + 1; z++) {
            for (int x = sx - 2; x <= sx + 2; x++) {
                if (z == sz && Math.abs(x - sx) <= HALF_WIDTH) {
                    continue;
                }
                set(chunk, x, site.y(STATION_FLOOR_UPPER_Y), z, slab);
            }
        }

        // 气闸室内部 5×3×3 先清空。
        for (int y = ROOM_MIN_Y; y <= ROOM_MAX_Y; y++) {
            for (int x = sx - ROOM_HALF_X; x <= sx + ROOM_HALF_X; x++) {
                for (int z = sz - ROOM_HALF_Z; z <= sz + ROOM_HALF_Z; z++) {
                    setAir(chunk, x, site.y(y), z);
                }
            }
        }
        // 气闸室墙：只砌前后端墙（z=±2）和左右侧墙（x=±3），
        // 四个角按用户存档保持敞开，不再额外封角。
        for (int y = ROOM_MIN_Y; y <= ROOM_MAX_Y; y++) {
            for (int x = sx - ROOM_HALF_X - 1; x <= sx + ROOM_HALF_X + 1; x++) {
                for (int z = sz - ROOM_HALF_Z - 1; z <= sz + ROOM_HALF_Z + 1; z++) {
                    boolean endWall = Math.abs(z - sz) == ROOM_HALF_Z + 1
                            && Math.abs(x - sx) <= ROOM_HALF_X;
                    boolean sideWall = Math.abs(x - sx) == ROOM_HALF_X + 1
                            && Math.abs(z - sz) <= ROOM_HALF_Z;
                    if (endWall || sideWall) {
                        set(chunk, x, site.y(y), z, plating);
                    }
                }
            }
        }
        // 两侧舱壁门：门面朝气闸室内。
        placeBulkheadDoor(chunk, sx - ROOM_HALF_X - 1, site.y(SIDE_DOOR_Y), sz, Direction.EAST);
        placeBulkheadDoor(chunk, sx + ROOM_HALF_X + 1, site.y(SIDE_DOOR_Y), sz, Direction.WEST);
        // 门框下方的支撑块（-68，x=±3、z=0）。
        for (int side = -1; side <= 1; side += 2) {
            set(chunk, sx + side * (ROOM_HALF_X + 1), site.y(MID_HATCH_Y), sz, plating);
        }

        // 中层平台（-68，5×3）+ 中层舱口。
        for (int x = sx - ROOM_HALF_X; x <= sx + ROOM_HALF_X; x++) {
            for (int z = sz - ROOM_HALF_Z; z <= sz + ROOM_HALF_Z; z++) {
                set(chunk, x, site.y(MID_HATCH_Y), z, plating);
            }
        }
        placeHatch(chunk, pos, site, MID_HATCH_Y, true);

        // 下层现在就是潜艇内部（船顶 -69），竖井梯子由 StarterSub 在船内铺，
        // 站侧不再额外放梯子，避免和船内梯子重叠/朝向打架。

        // 气闸室内和站内地板洞口的梯子（舱口格本身打开时可攀爬，不占梯子方块）。
        for (int y = ROOM_MIN_Y; y <= ROOM_MAX_Y; y++) {
            set(chunk, sx, site.y(y), sz, ironLadder());
        }
        set(chunk, sx, site.y(STATION_FLOOR_UPPER_Y), sz, ironLadder());

        // 站侧对接舱口（对接时打开）。
        placeHatch(chunk, pos, site, STATION_HATCH_Y, true);
    }

    /** 无人节点发展成哨站后，在已有航段区块补上原本未生成的对接入口。 */
    public static void ensureDevelopedEntrance(ServerLevel level, Site site) {
        if (hasBerth(level, site) || !CampaignLevels.isEntrance(site)) return;
        var origin = new ChunkPos(site.x() >> 4, site.z() >> 4);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var chunk = level.getChunk(origin.x + dx, origin.z + dz);
                if (!OutpostBuilder.intersectsWell(chunk.getPos(), site)) continue;
                OutpostBuilder.carveDockWell(chunk, site);
                buildEntrance(chunk, site);
                chunk.setUnsaved(true);
            }
        }
    }

    /** 航行关只有对接入口。顶盖封闭，靠泊时会切入完整站区。 */
    static void buildEntrance(ChunkAccess chunk, Site site) {
        buildStation(chunk, site);
        BlockState plating = ModShipBlocks.STATION_PLATING.get().defaultBlockState();
        for (int dx = -ROOM_HALF_X - 1; dx <= ROOM_HALF_X + 1; dx++) {
            for (int dz = -ROOM_HALF_Z - 1; dz <= ROOM_HALF_Z + 1; dz++) {
                set(chunk, site.x() + dx, site.y(STATION_HATCH_Y), site.z() + dz, plating);
            }
        }
        set(chunk, site.x(), site.y(STATION_FLOOR_UPPER_Y), site.z(), plating);
        placeHatch(chunk, chunk.getPos(), site, MID_HATCH_Y, false);
        forEachEntranceRoofBlock(chunk.getPos(), site, pos -> {
            if (chunk.getBlockState(pos).isAir()) {
                chunk.setBlockState(pos, Blocks.STONE.defaultBlockState(), false);
            }
        });
    }

    private static void forEachEntranceRoofBlock(ChunkPos chunk, Site site, Consumer<BlockPos> place) {
        int ceiling = site.y(LevelParams.BAND_CEILING_Y);
        int cap = site.y(STATION_FLOOR_UPPER_Y);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            int dx = Math.max(0, Math.abs(x - site.x()) - ROOM_HALF_X - 1);
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                int dz = Math.max(0, Math.abs(z - site.z()) - ROOM_HALF_Z - 1);
                double blend = SeaTerrain.smooth(Math.hypot(dx, dz) / ENTRANCE_ROCK_SLOPE);
                int bottom = cap + (int) Math.round((ceiling - cap) * blend);
                for (int y = bottom; y < ceiling; y++) {
                    place.accept(cursor.set(x, y, z));
                }
            }
        }
    }

    /** Joins already-generated route entrances to their ceiling without replacing existing blocks. */
    public static void repairEntranceRoof(ServerLevel level, Site site) {
        if (!CampaignLevels.isEntrance(site)
                || !level.getBlockState(site.at(0, STATION_FLOOR_UPPER_Y, 0)).is(ModShipBlocks.STATION_PLATING.get())) {
            return;
        }
        int radiusX = ROOM_HALF_X + ENTRANCE_ROCK_SLOPE;
        int radiusZ = ROOM_HALF_Z + ENTRANCE_ROCK_SLOPE;
        for (int cx = (site.x() - radiusX) >> 4; cx <= (site.x() + radiusX) >> 4; cx++) {
            for (int cz = (site.z() - radiusZ) >> 4; cz <= (site.z() + radiusZ) >> 4; cz++) {
                var chunk = level.getChunk(cx, cz);
                forEachEntranceRoofBlock(chunk.getPos(), site, pos -> {
                    if (chunk.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                });
            }
        }
    }

    /** 免支撑铁梯的默认状态（立在井里，不依赖墙面）。 */
    private static BlockState ironLadder() {
        return ModBlocks.IRON_LADDER.get().defaultBlockState()
                .setValue(LadderBlock.FACING, Direction.EAST)
                .setValue(LadderBlock.WATERLOGGED, Boolean.FALSE);
    }

    /**
     * 玩家进世界时补方块实体并做旧档密封（幂等）。
     *
     * <p>世界生成阶段放的舱口/门没有方块实体（GeckoLib 模型靠方块实体渲染），
     * 而同状态的 {@code setBlock} 是 no-op，必须显式创建中段的
     * {@link com.opamb.barotrauma.blockentity.HatchBlockEntity} / 门下半格实体。</p>
     */
    public static void ensureStationHatch(ServerLevel level) {
        // 旧存档修复：地板两层开洞是新改动，老哨站区块不会重跑 worldgen（issue #22）。
        repairStationShaft(level);
        for (Site site : activeSites(level)) {
            ensureStationHatch(level, site);
        }
    }

    /** 单个站点：补齐三道舱口和两扇侧门的方块实体。 */
    public static void ensureStationHatch(ServerLevel level, Site site) {
        level.getChunk(site.x() >> 4, site.z() >> 4);
        repairEntranceRoof(level, site);
        StarterOutpost.repairLayout(level, site);
        ensureHatchRow(level, site, STATION_HATCH_Y);
        ensureHatchRow(level, site, MID_HATCH_Y);
        ensureHatchRow(level, site, SUB_HATCH_Y);
        int doorY = SIDE_DOOR_Y + site.heightOffset(level);
        ensureBulkhead(level, site.x() - ROOM_HALF_X - 1, doorY, site.z());
        ensureBulkhead(level, site.x() + ROOM_HALF_X + 1, doorY, site.z());
    }

    /** 主站、当前目的站和航行中仍可返回的出发站。 */
    public static java.util.List<Site> activeSites(ServerLevel level) {
        java.util.List<Site> sites = new java.util.ArrayList<>(3);
        sites.add(Site.MAIN);
        try {
            var state = com.opamb.barotrauma.campaign.CampaignState.wallet(level);
            var round = state.round();
            if (round.stationNode() > 0) {
                sites.add(CampaignLevels.station(round.stationNode()));
            }
            if (round.connection()) {
                if (round.isDiving()) {
                    if (round.startHasOutpost()) sites.add(CampaignLevels.origin(round));
                    if (round.endHasOutpost()) sites.add(CampaignLevels.destination(round));
                }
                return sites;
            }
            // 抵达后仍按保存的目的站操作气闸，出发站只在航行中补齐。
            if (round.hasInstance() && round.endHasOutpost()) {
                Site instance = new Site(round.instanceX(), round.instanceZ());
                if (!instance.equals(Site.MAIN)) {
                    sites.add(instance);
                }
            }
            if (round.phase() == com.opamb.barotrauma.campaign.RoundPhase.DIVING
                    && round.hasInstance() && round.startHasOutpost()) {
                // 旧存档的槽位间距/出发距离以保存值为准：按当前 SPACING 反推会把
                // 槽位 5（锚点 25120）算成槽位 3，列出一个实际不存在的出发站，
                // ensureStationHatch/open/close 于是漏掉真正的出发站。
                int slot = MissionInstance.slotForX(round.instanceX(), round.levelSpacing());
                MissionInstance.Anchor anchor = MissionInstance.anchorForRound(slot);
                int distance = round.levelDistance() > 0
                        ? round.levelDistance() : MissionInstance.startDistanceFor(anchor);
                Site start = MissionInstance.startSite(anchor, distance);
                if (!sites.contains(start)) {
                    sites.add(start);
                }
            }
        } catch (Throwable ignored) {
            // 世界数据还没初始化（测试/非常早的加载）：只处理主站。
        }
        return sites;
    }

    /** 确保某层 3×1 舱口的方块实体存在（只有中段需要）。 */
    private static void ensureHatchRow(ServerLevel level, Site site, int y) {
        for (int i = 0; i < 3; i++) {
            int x = site.x() - HALF_WIDTH + i;
            BlockPos pos = site.at(level, x - site.x(), y, 0);
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof HatchBlock)) {
                continue;
            }
            if (state.getValue(HatchBlock.PART) != HatchBlock.Part.MIDDLE) {
                continue;
            }
            if (level.getBlockEntity(pos) == null) {
                level.setBlockEntity(
                        new com.opamb.barotrauma.blockentity.HatchBlockEntity(pos, state));
            }
        }
    }

    /** 确保舱壁门下半格有方块实体（整扇门由它渲染）。 */
    private static void ensureBulkhead(ServerLevel level, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof BulkheadDoorBlock
                && state.getValue(BulkheadDoorBlock.PART) == BulkheadDoorBlock.Part.LOWER
                && level.getBlockEntity(pos) == null) {
            level.setBlockEntity(
                    new com.opamb.barotrauma.blockentity.BulkheadDoorBlockEntity(pos, state));
        }
    }

    /**
     * 旧存档一次性修复：y=-63/-64 的 3×1 通道若仍是哨站装甲则打通。
     *
     * <p>只替换哨站装甲，玩家自己改过的方块不动；跑过一次后写世界级标记，
     * 之后永久跳过（玩家在通道放的装甲不会再被删）。issue #22：老哨站区块
     * 不会重跑 worldgen。</p>
     */
    public static void repairStationShaft(ServerLevel level) {
        StarterOutpost.repairLayout(level, Site.MAIN);
        // 修复只跑一次：之后玩家在通道放的装甲不再被删（StationRepairSavedData 标记）。
        if (StationRepairSavedData.get(level).done()) {
            return;
        }
        for (int y = STATION_FLOOR_Y; y <= STATION_FLOOR_UPPER_Y; y++) {
            for (int x = X - HALF_WIDTH; x <= X + HALF_WIDTH; x++) {
                BlockPos pos = new BlockPos(x, y, Z);
                if (level.getBlockState(pos).is(ModShipBlocks.STATION_PLATING.get())) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        StationRepairSavedData.get(level).markDone();
    }

    // ------------------------------------------------------------------
    // 运行时：开合对接舱口
    // ------------------------------------------------------------------

    /** 潜艇离站前调用：所有已知站点（主站 + 本轮副本站）的站侧、中层和潜艇侧舱口都关上。 */
    public static void close(ServerLevel level) {
        for (Site site : activeSites(level)) {
            setHatchOpen(level, site, STATION_HATCH_Y, false);
            setHatchOpen(level, site, MID_HATCH_Y, false);
            if (!com.opamb.barotrauma.ship.vs.VsState.active()) {
                setHatchOpen(level, site, SUB_HATCH_Y, false);
                setHatchOpen(level, site, LEGACY_SUB_HATCH_Y, false);
            }
        }
    }

    /** 靠泊时调用：各层舱口打开。 */
    public static void open(ServerLevel level) {
        for (Site site : activeSites(level)) {
            setHatchOpen(level, site, STATION_HATCH_Y, true);
            setHatchOpen(level, site, MID_HATCH_Y, true);
            if (!com.opamb.barotrauma.ship.vs.VsState.active()) {
                setHatchOpen(level, site, SUB_HATCH_Y, true);
                setHatchOpen(level, site, LEGACY_SUB_HATCH_Y, true);
            }
        }
    }

    /** 单个站点：开/关该站的三道舱口（物理船状态下不动艇侧）。 */
    public static void setHatchOpen(ServerLevel level, Site site, boolean open) {
        setHatchOpen(level, site, STATION_HATCH_Y, open);
        setHatchOpen(level, site, MID_HATCH_Y, open);
        if (!com.opamb.barotrauma.ship.vs.VsState.active()) {
            setHatchOpen(level, site, SUB_HATCH_Y, open);
            setHatchOpen(level, site, LEGACY_SUB_HATCH_Y, open);
        }
    }

    /** 按行设置某层 3 格舱口的开关。 */
    private static void setHatchOpen(ServerLevel level, Site site, int y, boolean open) {
        for (int x = site.x() - HALF_WIDTH; x <= site.x() + HALF_WIDTH; x++) {
            BlockPos pos = site.at(level, x - site.x(), y, 0);
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof HatchBlock && state.hasProperty(HatchBlock.OPEN)) {
                level.setBlock(pos, state.setValue(HatchBlock.OPEN, open), 2);
            }
        }
    }

    // ------------------------------------------------------------------
    // 方块摆放
    // ------------------------------------------------------------------

    /**
     * 3×1 水平舱口：中段和左右段各占一格，{@code facing} 指长轴方向。
     * 这里固定朝北（长轴沿 x），和潜艇顶部舱口使用同一套部件顺序。
     *
     * <p>站侧对接舱口（-64）的中段用带梯变种 {@code hatch_ladder}：舱口格本身就是
     * 梯子，和下面 -65..-67 的铁梯连成一条；开关舱口不影响梯子。</p>
     */
    public static void placeHatch(ChunkAccess chunk, ChunkPos chunkPos, Site site,
                                  int y, boolean open) {
        HatchBlock.Part[] parts = {
                HatchBlock.Part.LEFT, HatchBlock.Part.MIDDLE, HatchBlock.Part.RIGHT
        };
        for (int i = 0; i < parts.length; i++) {
            int x = site.x() - HALF_WIDTH + i;
            if (!inChunk(chunkPos, x, site.z())) {
                continue;
            }
            boolean withLadder = parts[i] == HatchBlock.Part.MIDDLE;
            BlockState state = (withLadder ? ModShipBlocks.HATCH_LADDER.get() : ModShipBlocks.HATCH.get())
                    .defaultBlockState()
                    .setValue(HatchBlock.FACING, Direction.NORTH)
                    .setValue(HatchBlock.PART, parts[i])
                    .setValue(HatchBlock.OPEN, open);
            BlockPos pos = site.at(x - site.x(), y, 0);
            chunk.setBlockState(pos, state, false);
            // 世界生成阶段就把中段的舱口 BE 建好，模型不用右键才出现
            if (state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock entityBlock) {
                var be = entityBlock.newBlockEntity(pos, state);
                if (be != null) {
                    chunk.setBlockEntity(be);
                }
            }
        }
    }

    /** 潜艇顶部的 3×1 舱口（由 {@link StarterSub} 放置）；中段也用带梯变种。 */
    public static BlockState subHatchState(int index, boolean open) {
        HatchBlock.Part[] parts = {
                HatchBlock.Part.LEFT, HatchBlock.Part.MIDDLE, HatchBlock.Part.RIGHT
        };
        HatchBlock.Part part = parts[Math.max(0, Math.min(2, index))];
        return (part == HatchBlock.Part.MIDDLE
                ? ModShipBlocks.HATCH_LADDER.get() : ModShipBlocks.HATCH.get())
                .defaultBlockState()
                .setValue(HatchBlock.FACING, Direction.NORTH)
                .setValue(HatchBlock.PART, part)
                .setValue(HatchBlock.OPEN, open);
    }

    /** 2 格高舱壁门（侧向出口，门面朝气闸室内）。 */
    static void placeBulkheadDoor(ChunkAccess chunk, int x, int y, int z, Direction facing) {
        if (!inChunk(chunk.getPos(), x, z)) {
            return;
        }
        BlockState lower = ModShipBlocks.BULKHEAD_DOOR.get().defaultBlockState()
                .setValue(BulkheadDoorBlock.FACING, facing)
                .setValue(BulkheadDoorBlock.OPEN, Boolean.FALSE)
                .setValue(BulkheadDoorBlock.PART, BulkheadDoorBlock.Part.LOWER);
        chunk.setBlockState(new BlockPos(x, y, z), lower, false);
        chunk.setBlockState(new BlockPos(x, y + 1, z),
                lower.setValue(BulkheadDoorBlock.PART, BulkheadDoorBlock.Part.UPPER), false);
        // 世界生成阶段就把下半格门 BE 建好，模型不用右键才出现
        if (lower.getBlock() instanceof net.minecraft.world.level.block.EntityBlock entityBlock) {
            var be = entityBlock.newBlockEntity(new BlockPos(x, y, z), lower);
            if (be != null) {
                chunk.setBlockEntity(be);
            }
        }
    }

    private static void set(ChunkAccess chunk, int x, int y, int z, BlockState state) {
        if (inChunk(chunk.getPos(), x, z)) {
            chunk.setBlockState(new BlockPos(x, y, z), state, false);
        }
    }

    private static void setAir(ChunkAccess chunk, int x, int y, int z) {
        set(chunk, x, y, z, Blocks.AIR.defaultBlockState());
    }

    private static boolean inChunk(ChunkPos pos, int x, int z) {
        return x >= pos.getMinBlockX() && x <= pos.getMaxBlockX()
                && z >= pos.getMinBlockZ() && z <= pos.getMaxBlockZ();
    }
}
