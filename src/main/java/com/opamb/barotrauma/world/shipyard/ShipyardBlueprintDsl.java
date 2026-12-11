package com.opamb.barotrauma.world.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * 声明式、带物理/渲染约束的语义潜艇蓝图构造器（造船工具链运行时底座）。
 *
 * <p>核心设计原则：</p>
 * <ul>
 *   <li><b>构造即合法</b>：内置多方块分片展开、占位冲突检测、超级电容器侧向/顶部净空、
 *       接线盒离地贴墙校验、灯具附着墙面校验、竖井舱口梯与直梯自动对齐，且在 API 层
 *       禁用未完成模型的占位方块（避免紫黑缺失贴图块）；</li>
 *   <li><b>语义分区与动线保护</b>：支持按舱室定义主题墙材（全部为完整耐久的水密 {@code HullBlock}）、
 *       声明走廊保留带（设备误闯走廊直接抛错）、对称/成组摆放设备与等距顶灯；</li>
 *   <li><b>逻辑连线图</b>：用命名总线（{@code busId}）与命名炮塔（{@code turretId}）描述供电与火控，
 *       导出 {@code StructureTemplate} NBT 时统一按 {@code BaroOrigin} 编码坐标。</li>
 * </ul>
 */
public final class ShipyardBlueprintDsl {

    /** 已完成建模且具备完整船壳耐久与水密性的墙/壳材质。 */
    public enum HullMaterial {
        PLATING("barotrauma:submarine_plating", false),
        WHITE_PANEL("barotrauma:square_white_panel_wall", true),
        WHITE_SMOOTH("barotrauma:smooth_cement_wall", true),
        GRAY_SMOOTH("barotrauma:gray_smooth_cement_wall", true),
        DARK_GREEN_TILE("barotrauma:dark_green_mosaic_tile_wall", true),
        CEMENT("barotrauma:cement_wall", true),
        WHITE_CEMENT("barotrauma:white_cement_wall", true),
        GLASS("barotrauma:hull_glass", false);

        private final String blockId;
        private final boolean hasVariant;

        HullMaterial(String blockId, boolean hasVariant) {
            this.blockId = blockId;
            this.hasVariant = hasVariant;
        }

        public String blockId() {
            return blockId;
        }

        public Map<String, String> defaultProperties() {
            return hasVariant
                    ? Map.of("breached", "false", "variant", "0")
                    : Map.of("breached", "false");
        }
    }

    /** 已完成建模的容器家具类型与真实高度（格）。 */
    public enum CabinetStyle {
        STEEL("barotrauma:medium_steel_cabinet", 3),
        WINDOWED("barotrauma:medium_windowed_steel_cabinet", 3),
        CRATE_SHELF("barotrauma:crate_shelf", 2),
        DIVING_LOCKER("barotrauma:diving_suit_locker", 3);

        private final String blockId;
        private final int height;

        CabinetStyle(String blockId, int height) {
            this.blockId = blockId;
            this.height = height;
        }

        public String blockId() {
            return blockId;
        }

        public int height() {
            return height;
        }
    }

    /** 房间内侧靠墙方位。 */
    public enum WallSide {
        PORT,   // -Z 舷墙，设备面朝 SOUTH (+Z)
        STBD,   // +Z 舷墙，设备面朝 NORTH (-Z)
        AFT,    // -X 后隔墙，设备面朝 EAST (+X)
        FORE    // +X 前隔墙，设备面朝 WEST (-X)
    }

    /** 记录在蓝图中的方块格数据。 */
    public record Cell(String blockId, Map<String, String> props, @Nullable CompoundTag nbt, boolean equipment) {
    }

    /** 声明式舱室元数据（供测试验收与多视角渲染器使用）。 */
    public record RoomSpec(
            String id,
            String label,
            String deck,
            int x0, int x1,
            int yFloor, int yCeil,
            int zPort, int zStbd,
            HullMaterial wallMaterial,
            HullMaterial floorMaterial,
            int corridorZ0, int corridorZ1
    ) {
        public boolean contains(int x, int y, int z) {
            return x >= x0 && x <= x1 && y >= yFloor && y <= yCeil && z >= zPort && z <= zStbd;
        }
    }

    /** 连线元数据（供审计与渲染叠加电路/火控图）。 */
    public record WireLink(String kind, BlockPos from, BlockPos to) {
    }

    private static final Set<String> BANNED_PLACEHOLDER_BLOCKS = Set.of(
            "barotrauma:oxygen_tank_shelf",
            "barotrauma:diving_suit_station"
    );

    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final int originY;

    private final Map<Long, Cell> cells = new LinkedHashMap<>();
    private final Set<Long> clearanceCells = new LinkedHashSet<>();
    private final Set<Long> corridorCells = new LinkedHashSet<>();
    private final List<RoomSpec> rooms = new ArrayList<>();
    private final Map<String, BlockPos> namedPoints = new LinkedHashMap<>();
    private final List<WireLink> wireLinks = new ArrayList<>();
    private final Map<String, Integer> deviceCounts = new LinkedHashMap<>();

    public ShipyardBlueprintDsl(int sizeX, int sizeY, int sizeZ, int originY) {
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.originY = originY;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public int originY() {
        return originY;
    }

    public Map<Long, Cell> cells() {
        return Collections.unmodifiableMap(cells);
    }

    public List<RoomSpec> rooms() {
        return Collections.unmodifiableList(rooms);
    }

    public List<WireLink> wireLinks() {
        return Collections.unmodifiableList(wireLinks);
    }

    public Set<Long> corridorCells() {
        return Collections.unmodifiableSet(corridorCells);
    }

    public Map<String, Integer> deviceCounts() {
        return Collections.unmodifiableMap(deviceCounts);
    }

    public BlockPos point(String name) {
        BlockPos pos = namedPoints.get(name);
        if (pos == null) {
            throw new IllegalStateException("未注册的命名设备坐标: " + name);
        }
        return pos;
    }

    // ------------------------------------------------------------------
    // 1. 船壳与基础体素操作
    // ------------------------------------------------------------------

    public void setHull(int x, int y, int z, HullMaterial material) {
        setRawBlock(x, y, z, material.blockId(), material.defaultProperties(), null, false);
    }

    public void setHull(int x, int y, int z) {
        setHull(x, y, z, HullMaterial.PLATING);
    }

    public void fillHull(int x0, int y0, int z0, int x1, int y1, int z1, HullMaterial material) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    setHull(x, y, z, material);
                }
            }
        }
    }

    public void carveAir(int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    boundsCheck(x, y, z);
                    cells.remove(key(x, y, z));
                }
            }
        }
    }

    public void setStructuralBlock(int x, int y, int z, String blockId, Map<String, String> props) {
        setRawBlock(x, y, z, blockId, props, null, false);
    }

    /** 注册一个语义舱室并自动为其铺设地板、天花板与两侧内衬水密墙，同时保护走廊带。 */
    public Room defineRoom(String id, String label, String deck,
                           int x0, int x1, int yFloor, int yCeil, int zPort, int zStbd,
                           HullMaterial wallMaterial, HullMaterial floorMaterial,
                           int corridorZ0, int corridorZ1) {
        RoomSpec spec = new RoomSpec(id, label, deck, x0, x1, yFloor, yCeil, zPort, zStbd,
                wallMaterial, floorMaterial, corridorZ0, corridorZ1);
        rooms.add(spec);
        // 标记 2 格高主走廊净空，防止后续设备误闯人行主通道
        if (corridorZ0 <= corridorZ1) {
            for (int x = x0; x <= x1; x++) {
                for (int z = corridorZ0; z <= corridorZ1; z++) {
                    corridorCells.add(key(x, yFloor, z));
                    corridorCells.add(key(x, yFloor + 1, z));
                }
            }
        }
        return new Room(this, spec);
    }

    /** 为整间舱室的内壁涂装分区墙材（仅覆写已有非玻璃船壳块，保留外部装甲与全景窗）。 */
    public void paintRoomShell(RoomSpec room, @Nullable HullMaterial sideWall,
                               @Nullable HullMaterial floorMat, @Nullable HullMaterial ceilingMat) {
        for (int x = room.x0(); x <= room.x1(); x++) {
            if (sideWall != null) {
                for (int y = room.yFloor(); y <= room.yCeil(); y++) {
                    replaceNonGlassHull(x, y, room.zPort() - 1, sideWall);
                    replaceNonGlassHull(x, y, room.zStbd() + 1, sideWall);
                }
            }
            if (floorMat != null) {
                for (int z = room.zPort(); z <= room.zStbd(); z++) {
                    replaceNonGlassHull(x, room.yFloor() - 1, z, floorMat);
                }
            }
            if (ceilingMat != null) {
                for (int z = room.zPort(); z <= room.zStbd(); z++) {
                    replaceNonGlassHull(x, room.yCeil() + 1, z, ceilingMat);
                }
            }
        }
    }

    private void replaceNonGlassHull(int x, int y, int z, HullMaterial mat) {
        if (x < 0 || x >= sizeX || y < 0 || y >= sizeY || z < 0 || z >= sizeZ) {
            return;
        }
        Cell existing = cells.get(key(x, y, z));
        if (existing != null && !existing.equipment() && !"barotrauma:hull_glass".equals(existing.blockId())) {
            setHull(x, y, z, mat);
        }
    }

    /** 放置横向水密隔舱壁（固定 X，沿 Y×Z 铺设）。 */
    public void buildBulkhead(int x, int y0, int y1, int z0, int z1, HullMaterial material) {
        fillHull(x, y0, z0, x, y1, z1, material);
    }

    /** 放置纵向水密隔舱壁（固定 Z，沿 X×Y 铺设，用于将主走廊与左右舷舱室分隔开）。 */
    public void buildLongitudinalBulkhead(int z, int x0, int x1, int y0, int y1, HullMaterial material) {
        fillHull(x0, y0, z, x1, y1, z, material);
    }

    // ------------------------------------------------------------------
    // 2. 门、竖井舱口梯与排水格栅
    // ------------------------------------------------------------------

    /** 放置 1 格宽 × 2 格高水密舱壁门（part=lower/upper；EAST/WEST 装横向墙，NORTH/SOUTH 装纵向墙）。 */
    public void placeBulkheadDoor(int x, int y, int z, Direction facing) {
        String f = facing.getName();
        setRawBlock(x, y, z, "barotrauma:bulkhead_door",
                Map.of("facing", f, "part", "lower", "open", "false"), null, false);
        setRawBlock(x, y + 1, z, "barotrauma:bulkhead_door",
                Map.of("facing", f, "part", "upper", "open", "false"), null, false);
        countDevice("bulkhead_door");
    }

    /**
     * 原子化放置一条对齐的垂直舱口梯井（默认 {@code hatchFacing=WEST}，沿 Z 展开 3 格）。
     */
    public void placeVerticalLadderShaft(int x, int z, int bottomFloorY, int topLadderY, int... hatchYs) {
        placeVerticalLadderShaft(x, z, Direction.WEST, bottomFloorY, topLadderY, hatchYs);
    }

    /**
     * 原子化放置一条指定朝向的垂直舱口梯井：
     * <ul>
     *   <li>{@code hatchFacing=WEST} → 舱口沿 Z 展开 3 格，直梯 {@code facing=NORTH}；</li>
     *   <li>{@code hatchFacing=NORTH} → 舱口沿 X 展开 3 格（仅占 1 格 Z 宽），直梯 {@code facing=EAST}。</li>
     * </ul>
     */
    public void placeVerticalLadderShaft(int x, int z, Direction hatchFacing,
                                         int bottomFloorY, int topLadderY, int... hatchYs) {
        Direction ladderFacing = hatchFacing.getClockWise();
        Set<Integer> hatchSet = new LinkedHashSet<>();
        for (int hy : hatchYs) {
            hatchSet.add(hy);
            placeHatchLadder(x, hy, z, hatchFacing);
        }
        for (int y = bottomFloorY; y <= topLadderY; y++) {
            if (hatchSet.contains(y)) {
                continue;
            }
            setEquipmentCell(x, y, z, "barotrauma:iron_ladder",
                    Map.of("facing", ladderFacing.getName(), "waterlogged", "false"), null, true);
        }
    }

    public void placeHatchLadder(int x, int y, int z, Direction facing) {
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        BlockPos mid = new BlockPos(x, y, z);
        String[] parts = {"left", "middle", "right"};
        for (int i = 0; i < 3; i++) {
            BlockPos p = mid.relative(axis, i - 1);
            setRawBlock(p.getX(), p.getY(), p.getZ(), "barotrauma:hatch_ladder",
                    Map.of("facing", f, "part", parts[i], "open", "false"), null, false);
        }
        countDevice("hatch_ladder");
    }

    public void placeDrainOutlet(int x, int y, int z) {
        setRawBlock(x, y, z, "barotrauma:drain_outlet", Map.of(), null, false);
    }

    // ------------------------------------------------------------------
    // 3. 受规则约束的机电、武备、储物与照明设备原语
    // ------------------------------------------------------------------

    public BlockPos placeJunctionBox(String name, int x, int y, int z, Direction facing,
                                     @Nullable String parentBusName) {
        BlockPos pos = new BlockPos(x, y, z);
        requireSolidBlock(pos.relative(facing.getOpposite()), "接线盒背面必须贴实心墙: " + name);
        requireAirCell(pos.below(), "接线盒模型向下探出 3px，下方必须留空不可贴地: " + name);
        BlockPos parent = parentBusName == null ? null : point(parentBusName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:junction_box");
        nbt.putDouble("Condition", 100.0D);
        if (parent != null) {
            nbt.putLong("PowerBox", worldBoxLong(parent));
            wireLinks.add(new WireLink("power", pos, parent));
        }
        setEquipmentCell(x, y, z, "barotrauma:junction_box",
                Map.of("facing", facing.getName(), "lower", "false"), nbt, false);
        namedPoints.put(name, pos);
        countDevice("junction_box");
        return pos;
    }

    public void placeBattery(int x, int y, int z, Direction facing, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        requireSolidBlock(pos.relative(facing.getOpposite()), "蓄电池背面必须贴实心墙");
        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:battery");
        nbt.putDouble("Condition", 100.0D);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        nbt.putDouble("Charge", 1600.0D);
        nbt.putDouble("Recharge", 250.0D);
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, "barotrauma:battery",
                Map.of("facing", facing.getName(), "charge", "3"), nbt, false);
        countDevice("battery");
    }

    public BlockPos placeSupercapacitor(String name, int x, int y, int z, Direction facing, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        requireSolidBlock(pos.below(), "超级电容器必须落地放置: " + name);
        requireAirCell(pos.above(), "超级电容器高 1.4 格，上方必须留空: " + name);
        Direction lateral = facing.getClockWise();
        BlockPos left = pos.relative(lateral, -1);
        BlockPos right = pos.relative(lateral, 1);
        requireNoEquipment(left, "超级电容器宽 1.5 格，左侧存在穿模设备: " + name);
        requireNoEquipment(right, "超级电容器宽 1.5 格，右侧存在穿模设备: " + name);

        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:supercapacitor");
        nbt.putDouble("Condition", 100.0D);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        nbt.putDouble("Charge", 20.0D);
        nbt.putDouble("Recharge", 400.0D);
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, "barotrauma:supercapacitor",
                Map.of("facing", facing.getName(), "charge", "5"), nbt, false);
        // 锁定上方与左右防穿模净空
        reserveClearance(pos.above());
        reserveClearance(left);
        reserveClearance(right);
        namedPoints.put(name, pos);
        countDevice("supercapacitor");
        return pos;
    }

    public BlockPos placeNavigationTerminal(int x, int y, int z, Direction facing, String busName) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        String[] cols = {"left", "middle", "right"};
        String[] rows = {"lower", "upper", "top"};
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                BlockPos p = master.relative(axis, c - 1).above(r);
                String part = rows[r] + "_" + cols[c];
                CompoundTag nbt = null;
                if (r == 0 && c == 1) {
                    nbt = new CompoundTag();
                    nbt.putString("id", "barotrauma:navigation_terminal");
                    nbt.putDouble("Condition", 100.0D);
                    nbt.putLong("PowerBox", worldBoxLong(bus));
                    nbt.putFloat("BarotraumaEngineMultiplier", 1.0F);
                    nbt.putFloat("BarotraumaHullMultiplier", 1.0F);
                    wireLinks.add(new WireLink("power", master, bus));
                }
                setEquipmentCell(p.getX(), p.getY(), p.getZ(), "barotrauma:navigation_terminal",
                        Map.of("facing", f, "part", part), nbt, false);
            }
        }
        namedPoints.put("navigation_terminal", master);
        countDevice("navigation_terminal");
        return master;
    }

    public BlockPos placeReactor(int x, int y, int z, Direction facing, String busName) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        Direction back = facing.getOpposite();
        String[] layers = {"front", "back"};
        String[] rows = {"lower", "middle", "upper"};
        String[] cols = {"left", "middle", "right"};
        for (int l = 0; l < 2; l++) {
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    BlockPos p = master.relative(axis, c - 1).relative(back, l).above(r);
                    String part = layers[l] + "_" + rows[r] + "_" + cols[c];
                    CompoundTag nbt = null;
                    if (l == 0 && r == 0 && c == 1) {
                        nbt = new CompoundTag();
                        nbt.putString("id", "barotrauma:reactor");
                        nbt.putDouble("Condition", 100.0D);
                        nbt.putLong("PowerBox", worldBoxLong(bus));
                        ListTag state = new ListTag();
                        double[] vals = {1.0D, 1.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D};
                        for (double v : vals) {
                            state.add(DoubleTag.valueOf(v));
                        }
                        nbt.put("ReactorState", state);
                        ListTag items = new ListTag();
                        for (int slot = 0; slot < 2; slot++) {
                            CompoundTag rod = new CompoundTag();
                            rod.putByte("Slot", (byte) slot);
                            rod.putString("id", "barotrauma:uranium_fuel_rod");
                            rod.putByte("Count", (byte) 1);
                            CompoundTag rodTag = new CompoundTag();
                            rodTag.putInt("Damage", 0);
                            rod.put("tag", rodTag);
                            items.add(rod);
                        }
                        nbt.put("Items", items);
                        wireLinks.add(new WireLink("power", master, bus));
                    }
                    setEquipmentCell(p.getX(), p.getY(), p.getZ(), "barotrauma:reactor",
                            Map.of("facing", f, "part", part), nbt, false);
                }
            }
        }
        namedPoints.put("reactor", master);
        countDevice("reactor");
        return master;
    }

    public BlockPos placeEngine(int x, int y, int z, Direction facing, String busName) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        Direction back = facing.getOpposite();
        String[] layers = {"front", "middle", "back"};
        String[] rows = {"lower", "upper"};
        String[] cols = {"left", "middle", "right"};
        for (int l = 0; l < 3; l++) {
            for (int r = 0; r < 2; r++) {
                for (int c = 0; c < 3; c++) {
                    BlockPos p = master.relative(axis, c - 1).relative(back, l).above(r);
                    String part = layers[l] + "_" + rows[r] + "_" + cols[c];
                    CompoundTag nbt = null;
                    if (l == 0 && r == 0 && c == 1) {
                        nbt = new CompoundTag();
                        nbt.putString("id", "barotrauma:engine");
                        nbt.putDouble("Condition", 100.0D);
                        nbt.putLong("PowerBox", worldBoxLong(bus));
                        wireLinks.add(new WireLink("power", master, bus));
                    }
                    setEquipmentCell(p.getX(), p.getY(), p.getZ(), "barotrauma:engine",
                            Map.of("facing", f, "part", part), nbt, true);
                }
            }
        }
        namedPoints.put("engine", master);
        countDevice("engine");
        return master;
    }

    public void placeBallastPump(int x, int y, int z, Direction facing, String busName) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        String[] rows = {"lower", "upper"};
        String[] cols = {"left", "middle", "right"};
        for (int r = 0; r < 2; r++) {
            for (int c = 0; c < 3; c++) {
                BlockPos p = master.relative(axis, c - 1).above(r);
                String part = rows[r] + "_" + cols[c];
                CompoundTag nbt = null;
                if (r == 0 && c == 1) {
                    nbt = new CompoundTag();
                    nbt.putString("id", "barotrauma:ballast_pump");
                    nbt.putDouble("Condition", 100.0D);
                    nbt.putLong("PowerBox", worldBoxLong(bus));
                    nbt.putBoolean("PumpOn", true);
                    nbt.putBoolean("PumpAuto", true);
                    nbt.putInt("PumpFlow", -100);
                    wireLinks.add(new WireLink("power", master, bus));
                }
                setEquipmentCell(p.getX(), p.getY(), p.getZ(), "barotrauma:ballast_pump",
                        Map.of("facing", f, "part", part), nbt, false);
            }
        }
        countDevice("ballast_pump");
    }

    public void placeDrainPump(int x, int y, int z, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:drain_pump");
        nbt.putDouble("Condition", 100.0D);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        nbt.putBoolean("PumpOn", true);
        nbt.putBoolean("PumpAuto", true);
        nbt.putInt("PumpFlow", -100);
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, "barotrauma:drain_pump", Map.of(), nbt, false);
        countDevice("drain_pump");
    }

    public void placeSmallPump(int x, int y, int z, Direction facing, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:small_pump");
        nbt.putDouble("Condition", 100.0D);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        nbt.putBoolean("PumpOn", true);
        nbt.putBoolean("PumpAuto", true);
        nbt.putInt("PumpFlow", -100);
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, "barotrauma:small_pump", Map.of("facing", facing.getName()), nbt, false);
        countDevice("small_pump");
    }

    public void placeFabricator(int x, int y, int z, Direction facing, String busName) {
        placeTwoByThreeStation("barotrauma:fabricator", "barotrauma:fabricator",
                x, y, z, facing, busName, false);
        countDevice("fabricator");
    }

    public void placeDeconstructor(int x, int y, int z, Direction facing, String busName) {
        placeTwoByThreeStation("barotrauma:deconstructor", "barotrauma:deconstructor",
                x, y, z, facing, busName, true);
        countDevice("deconstructor");
    }

    private void placeTwoByThreeStation(String blockId, String beId,
                                        int x, int y, int z, Direction facing, String busName,
                                        boolean hasWorkingProp) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        String f = facing.getName();
        Direction axis = facing.getClockWise();
        String[] rows = {"lower", "middle", "upper"};
        String[] cols = {"left", "right"};
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 2; c++) {
                BlockPos p = master.relative(axis, c).above(r);
                String part = rows[r] + "_" + cols[c];
                CompoundTag nbt = null;
                if (r == 0 && c == 0) {
                    nbt = new CompoundTag();
                    nbt.putString("id", beId);
                    nbt.putDouble("Condition", 100.0D);
                    nbt.putLong("PowerBox", worldBoxLong(bus));
                    wireLinks.add(new WireLink("power", master, bus));
                }
                Map<String, String> props = hasWorkingProp
                        ? Map.of("facing", f, "part", part, "working", "false")
                        : Map.of("facing", f, "part", part);
                setEquipmentCell(p.getX(), p.getY(), p.getZ(), blockId, props, nbt, false);
            }
        }
    }

    public void placeOxygenGenerator(int x, int y, int z, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:oxygen_generator");
        nbt.putDouble("Condition", 100.0D);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, "barotrauma:oxygen_generator", Map.of(), nbt, false);
        countDevice("oxygen_generator");
    }

    public void placeVent(int x, int y, int z) {
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:vent");
        setEquipmentCell(x, y, z, "barotrauma:vent", Map.of(), nbt, true);
        countDevice("vent");
    }

    public BlockPos placeCoilgunLoader(String name, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:coilgun_loader");
        nbt.putDouble("Condition", 100.0D);
        CompoundTag ammo = new CompoundTag();
        ammo.putString("id", "barotrauma:coilgun_ammo_box");
        ammo.putByte("Count", (byte) 1);
        nbt.put("Ammo", ammo);
        setEquipmentCell(x, y, z, "barotrauma:coilgun_loader", Map.of(), nbt, false);
        namedPoints.put(name, pos);
        countDevice("coilgun_loader");
        return pos;
    }

    public BlockPos placeCoilgun(String name, int x, int y, int z, Direction facing, Direction mount,
                                 String loaderName, List<String> capNames) {
        BlockPos master = new BlockPos(x, y, z);
        BlockPos loaderPos = point(loaderName);
        List<BlockPos> caps = new ArrayList<>();
        for (String cn : capNames) {
            caps.add(point(cn));
        }
        String f = facing.getName();
        String m = mount.getName();
        Direction right = facing.getCounterClockWise();
        for (int part = 0; part <= 24; part++) {
            BlockPos pos;
            if (part == 0) {
                pos = master;
            } else {
                int index = part <= 12 ? part - 1 : part;
                int gx = index % 5 - 2;
                int gz = index / 5 - 2;
                pos = master.offset(right.getStepX() * gx + facing.getStepX() * gz, 0,
                        right.getStepZ() * gx + facing.getStepZ() * gz);
            }
            CompoundTag nbt = null;
            if (part == 0) {
                nbt = new CompoundTag();
                nbt.putString("id", "barotrauma:turret");
                nbt.putBoolean("AutoFire", false);
                nbt.putLong("LoaderOffset", loaderPos.subtract(master).asLong());
                long[] offsets = new long[caps.size()];
                for (int i = 0; i < caps.size(); i++) {
                    offsets[i] = caps.get(i).subtract(master).asLong();
                    wireLinks.add(new WireLink("turret_power", master, caps.get(i)));
                }
                nbt.putLongArray("PowerOffsets", offsets);
                wireLinks.add(new WireLink("turret_loader", master, loaderPos));
            }
            setEquipmentCell(pos.getX(), pos.getY(), pos.getZ(), "barotrauma:coilgun",
                    Map.of("facing", f, "mount", m, "part", Integer.toString(part)), nbt, true);
        }
        namedPoints.put(name, master);
        countDevice("coilgun");
        return master;
    }

    public void placePeriscopeStation(int x, int y, int z, Direction facing, String turretName) {
        BlockPos turretMaster = point(turretName);
        String f = facing.getName();
        CompoundTag standNbt = new CompoundTag();
        standNbt.putString("id", "barotrauma:periscope_stand");
        setEquipmentCell(x, y, z, "barotrauma:periscope_stand", Map.of("facing", f), standNbt, false);

        BlockPos scopePos = new BlockPos(x, y + 1, z);
        CompoundTag scopeNbt = new CompoundTag();
        scopeNbt.putString("id", "barotrauma:periscope");
        scopeNbt.putLong("TurretOffset", turretMaster.subtract(scopePos).asLong());
        wireLinks.add(new WireLink("periscope", scopePos, turretMaster));
        setEquipmentCell(x, y + 1, z, "barotrauma:periscope", Map.of("facing", f), scopeNbt, false);
        countDevice("periscope");
    }

    public void placeCabinet(int x, int y, int z, CabinetStyle style, Direction facing) {
        String f = facing.getName();
        for (int part = 0; part < style.height(); part++) {
            CompoundTag nbt = null;
            if (part == 0) {
                nbt = new CompoundTag();
                nbt.putString("id", "barotrauma:cabinet");
                nbt.put("Items", new ListTag());
            }
            setEquipmentCell(x, y + part, z, style.blockId(),
                    Map.of("facing", f, "part", Integer.toString(part)), nbt, false);
        }
        String key = style.blockId().substring("barotrauma:".length());
        countDevice(key);
    }

    public void placeLight(int x, int y, int z, String blockId, Direction backing,
                           int color, int alpha, String busName) {
        BlockPos pos = new BlockPos(x, y, z);
        requireSolidBlock(pos.relative(backing), "灯具附着方向无实心块: " + blockId + " @ " + pos + " backing=" + backing);
        BlockPos bus = point(busName);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:light");
        nbt.putInt("Color", color);
        nbt.putInt("Alpha", alpha);
        nbt.putBoolean("Lit", true);
        nbt.putLong("PowerBox", worldBoxLong(bus));
        wireLinks.add(new WireLink("power", pos, bus));
        setEquipmentCell(x, y, z, blockId, Map.of("backing", backing.getName(), "light", "0"), nbt, true);
    }

    public void placeEmergencyLight(int x, int y, int z, Direction backing) {
        BlockPos pos = new BlockPos(x, y, z);
        requireSolidBlock(pos.relative(backing), "应急灯附着方向无实心块 @ " + pos + " backing=" + backing);
        CompoundTag nbt = new CompoundTag();
        nbt.putString("id", "barotrauma:light");
        nbt.putInt("Color", 0xFF2820);
        nbt.putInt("Alpha", 100);
        nbt.putBoolean("Lit", true);
        setEquipmentCell(x, y, z, "barotrauma:emergency_light",
                Map.of("backing", backing.getName(), "light", "6"), nbt, true);
    }

    public void placeBed(int footX, int footY, int footZ, String bedBlockId, Direction facing) {
        String f = facing.getName().toLowerCase(Locale.ROOT);
        BlockPos foot = new BlockPos(footX, footY, footZ);
        BlockPos head = foot.relative(facing);
        CompoundTag footNbt = new CompoundTag();
        footNbt.putString("id", "minecraft:bed");
        CompoundTag headNbt = new CompoundTag();
        headNbt.putString("id", "minecraft:bed");
        setEquipmentCell(foot.getX(), foot.getY(), foot.getZ(), bedBlockId,
                Map.of("facing", f, "part", "foot", "occupied", "false"), footNbt, false);
        setEquipmentCell(head.getX(), head.getY(), head.getZ(), bedBlockId,
                Map.of("facing", f, "part", "head", "occupied", "false"), headNbt, false);
    }

    // ------------------------------------------------------------------
    // 4. 导出标准 Minecraft StructureTemplate NBT
    // ------------------------------------------------------------------

    public CompoundTag toTag() {
        CompoundTag root = new CompoundTag();
        root.putInt("DataVersion", 3465);
        root.putInt("BaroSchema", 2);
        root.putIntArray("BaroOrigin", new int[]{0, originY, 0});

        ListTag sizeTag = new ListTag();
        sizeTag.add(IntTag.valueOf(sizeX));
        sizeTag.add(IntTag.valueOf(sizeY));
        sizeTag.add(IntTag.valueOf(sizeZ));
        root.put("size", sizeTag);

        Map<String, Integer> paletteIndex = new LinkedHashMap<>();
        ListTag palette = new ListTag();
        ListTag blocks = new ListTag();

        for (Map.Entry<Long, Cell> entry : cells.entrySet()) {
            BlockPos p = BlockPos.of(entry.getKey());
            Cell cell = entry.getValue();
            int stateIdx = internPalette(paletteIndex, palette, cell.blockId(), cell.props());

            CompoundTag blockTag = new CompoundTag();
            ListTag posTag = new ListTag();
            posTag.add(IntTag.valueOf(p.getX()));
            posTag.add(IntTag.valueOf(p.getY()));
            posTag.add(IntTag.valueOf(p.getZ()));
            blockTag.put("pos", posTag);
            blockTag.putInt("state", stateIdx);
            if (cell.nbt() != null) {
                blockTag.put("nbt", cell.nbt().copy());
            }
            blocks.add(blockTag);
        }

        root.put("palette", palette);
        root.put("blocks", blocks);
        root.put("entities", new ListTag());
        return root;
    }

    // ------------------------------------------------------------------
    // 5. 房间语义辅助句柄
    // ------------------------------------------------------------------

    public static final class Room {
        private final ShipyardBlueprintDsl dsl;
        private final RoomSpec spec;

        Room(ShipyardBlueprintDsl dsl, RoomSpec spec) {
            this.dsl = dsl;
            this.spec = spec;
        }

        public RoomSpec spec() {
            return spec;
        }

        public int x0() { return spec.x0(); }
        public int x1() { return spec.x1(); }
        public int floorY() { return spec.yFloor(); }
        public int eyeY() { return spec.yFloor() + 1; }
        public int ceilY() { return spec.yCeil(); }
        public int portZ() { return spec.zPort(); }
        public int stbdZ() { return spec.zStbd(); }
        public int midZ() { return (spec.zPort() + spec.zStbd()) / 2; }

        /** 按房间主题涂装内壁与甲板。 */
        public Room paintInterior(@Nullable HullMaterial ceilingMat) {
            dsl.paintRoomShell(spec, spec.wallMaterial(), spec.floorMaterial(), ceilingMat);
            return this;
        }

        /** 在舱室中轴天花板按固定节奏布设顶灯。 */
        public Room placeCeilingLights(String lightBlockId, int color, int alpha, String busName, int... xs) {
            for (int x : xs) {
                dsl.placeLight(x, spec.yCeil(), midZ(), lightBlockId, Direction.UP, color, alpha, busName);
            }
            return this;
        }

        /** 在舱室隔舱门上方门楣（floorY + 2，紧贴 2 格高 BulkheadDoor 上沿）贴墙安装应急红灯。 */
        public Room placeDoorEmergencyLight(int x, Direction backing) {
            int y = Math.min(spec.yCeil(), spec.yFloor() + 2);
            dsl.placeEmergencyLight(x, y, midZ(), backing);
            return this;
        }

        /** 在指定坐标的门楣安装应急红灯（用于偏心/侧向隔舱门）。 */
        public Room placeEmergencyLightAt(int x, int y, int z, Direction backing) {
            dsl.placeEmergencyLight(x, y, z, backing);
            return this;
        }

        /** 在舱室天花板角落放置通风口。 */
        public Room placeVent(int x, WallSide side) {
            int z = side == WallSide.PORT ? spec.zPort() : spec.zStbd();
            dsl.placeVent(x, spec.yCeil(), z);
            return this;
        }

        /** 在舷墙上成排放置同型号容器柜，自动对齐朝向。 */
        public Room placeWallCabinetRow(WallSide side, CabinetStyle style, int... xs) {
            int z = zForSide(side);
            Direction facing = facingForSide(side);
            for (int x : xs) {
                dsl.placeCabinet(x, spec.yFloor(), z, style, facing);
            }
            return this;
        }

        public int zForSide(WallSide side) {
            return side == WallSide.PORT ? spec.zPort() : spec.zStbd();
        }

        public Direction facingForSide(WallSide side) {
            return switch (side) {
                case PORT -> Direction.SOUTH;
                case STBD -> Direction.NORTH;
                case AFT -> Direction.EAST;
                case FORE -> Direction.WEST;
            };
        }
    }

    // ------------------------------------------------------------------
    // 内部约束检查与辅助方法
    // ------------------------------------------------------------------

    private void setRawBlock(int x, int y, int z, String blockId,
                             Map<String, String> props, @Nullable CompoundTag nbt, boolean equipment) {
        boundsCheck(x, y, z);
        if (BANNED_PLACEHOLDER_BLOCKS.contains(blockId)) {
            throw new IllegalArgumentException("禁止放置未完成模型的占位方块: " + blockId);
        }
        cells.put(key(x, y, z), new Cell(blockId, new TreeMap<>(props), nbt, equipment));
    }

    private void setEquipmentCell(int x, int y, int z, String blockId,
                                  Map<String, String> props, @Nullable CompoundTag nbt,
                                  boolean allowCorridor) {
        boundsCheck(x, y, z);
        if (BANNED_PLACEHOLDER_BLOCKS.contains(blockId)) {
            throw new IllegalArgumentException("禁止放置未完成模型的占位方块: " + blockId);
        }
        long k = key(x, y, z);
        if (!allowCorridor && corridorCells.contains(k)) {
            throw new IllegalStateException("设备 " + blockId + " 侵入了主走廊净空区 @ ("
                    + x + "," + y + "," + z + ")");
        }
        if (clearanceCells.contains(k)) {
            throw new IllegalStateException("设备 " + blockId + " 侵入了相邻超宽/高设备的防穿模净空区 @ ("
                    + x + "," + y + "," + z + ")");
        }
        Cell existing = cells.get(k);
        if (existing != null && existing.equipment()) {
            throw new IllegalStateException("设备重叠冲突 @ (" + x + "," + y + "," + z + "): 已有 "
                    + existing.blockId() + "，试图写入 " + blockId);
        }
        cells.put(k, new Cell(blockId, new TreeMap<>(props), nbt, true));
    }

    private void reserveClearance(BlockPos pos) {
        if (pos.getX() >= 0 && pos.getX() < sizeX
                && pos.getY() >= 0 && pos.getY() < sizeY
                && pos.getZ() >= 0 && pos.getZ() < sizeZ) {
            clearanceCells.add(key(pos.getX(), pos.getY(), pos.getZ()));
        }
    }

    private void requireSolidBlock(BlockPos pos, String message) {
        Cell cell = cells.get(key(pos.getX(), pos.getY(), pos.getZ()));
        if (cell == null || cell.equipment()) {
            throw new IllegalStateException(message + " @ " + pos);
        }
    }

    private void requireAirCell(BlockPos pos, String message) {
        if (cells.containsKey(key(pos.getX(), pos.getY(), pos.getZ()))) {
            throw new IllegalStateException(message + " @ " + pos);
        }
    }

    private void requireNoEquipment(BlockPos pos, String message) {
        Cell cell = cells.get(key(pos.getX(), pos.getY(), pos.getZ()));
        if (cell != null && cell.equipment()) {
            throw new IllegalStateException(message + " @ " + pos + " (冲突: " + cell.blockId() + ")");
        }
    }

    private void boundsCheck(int x, int y, int z) {
        if (x < 0 || x >= sizeX || y < 0 || y >= sizeY || z < 0 || z >= sizeZ) {
            throw new IllegalArgumentException("蓝图坐标越界: (" + x + "," + y + "," + z
                    + ") 不在 [0," + sizeX + ")×[0," + sizeY + ")×[0," + sizeZ + ")");
        }
    }

    private void countDevice(String key) {
        deviceCounts.merge(key, 1, Integer::sum);
    }

    private long worldBoxLong(BlockPos bpPos) {
        return new BlockPos(bpPos.getX(), bpPos.getY() + originY, bpPos.getZ()).asLong();
    }

    private static long key(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    private static int internPalette(Map<String, Integer> index, ListTag palette,
                                     String name, Map<String, String> props) {
        StringBuilder sig = new StringBuilder(name);
        for (Map.Entry<String, String> e : props.entrySet()) {
            sig.append('|').append(e.getKey()).append('=').append(e.getValue());
        }
        String k = sig.toString();
        Integer existing = index.get(k);
        if (existing != null) {
            return existing;
        }
        int id = palette.size();
        CompoundTag entry = new CompoundTag();
        entry.putString("Name", name);
        if (!props.isEmpty()) {
            CompoundTag pTag = new CompoundTag();
            for (Map.Entry<String, String> e : props.entrySet()) {
                pTag.putString(e.getKey(), e.getValue());
            }
            entry.put("Properties", pTag);
        }
        palette.add(entry);
        index.put(k, id);
        return id;
    }

    public static String requireNonBlank(String s, String label) {
        Objects.requireNonNull(s, label);
        if (s.isBlank()) {
            throw new IllegalArgumentException(label + " 不能为空");
        }
        return s;
    }
}
