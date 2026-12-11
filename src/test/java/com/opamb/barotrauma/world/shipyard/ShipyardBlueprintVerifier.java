package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.ship.MachineCount;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.ship.ShipSimulation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 潜艇蓝图全自动验收引擎（测试侧工具，不打进模组 JAR）。
 *
 * <p>一次运行即可完成 5 维度硬性校验：</p>
 * <ol>
 *   <li>真实 {@link ShipGeometry#scanShip} 水密、压载占比、通风口与连通性校验；</li>
 *   <li>1×2 玩家碰撞盒 3D BFS 寻路可达性（跨门、上下竖井舱口梯、全设备可交互）；</li>
 *   <li>方块状态、防穿模、接线盒离地、灯具贴墙、禁未完成占位方块等空间卫生检查；</li>
 *   <li>真实 {@link ShipSimulation} 电网级联与 100 tick 氧气/负载仿真；</li>
 *   <li>导出蓝图切片 JSON 给 {@code tools/shipyard_blueprint_render.py} 生成多视角 PNG。</li>
 * </ol>
 */
public final class ShipyardBlueprintVerifier {

    private static final Set<String> BANNED_PLACEHOLDERS = Set.of(
            "barotrauma:oxygen_tank_shelf",
            "barotrauma:diving_suit_station"
    );

    private static final Set<String> NON_SOLID_SHIP_BLOCKS = Set.of(
            "barotrauma:iron_ladder",
            "barotrauma:small_pump",
            "barotrauma:fluorescent_light",
            "barotrauma:fluorescent_light_l01",
            "barotrauma:fluorescent_light_l02",
            "barotrauma:lamp",
            "barotrauma:emergency_light",
            "barotrauma:junction_box",
            "barotrauma:battery",
            "barotrauma:supercapacitor",
            "barotrauma:coilgun",
            "barotrauma:coilgun_loader",
            "barotrauma:periscope",
            "barotrauma:periscope_stand",
            "barotrauma:vent"
    );

    private static final Set<String> SHELL_BLOCKS = Set.of(
            "barotrauma:submarine_plating",
            "barotrauma:hull_glass",
            "barotrauma:dark_green_mosaic_tile_wall",
            "barotrauma:square_white_panel_wall",
            "barotrauma:smooth_cement_wall",
            "barotrauma:gray_smooth_cement_wall",
            "barotrauma:cement_wall",
            "barotrauma:white_cement_wall",
            "barotrauma:bulkhead_door",
            "barotrauma:hatch_ladder",
            "barotrauma:drain_outlet",
            "barotrauma:engine"
    );

    private static final Set<String> DOORWAY_BLOCKS = Set.of(
            "barotrauma:bulkhead_door",
            "barotrauma:hatch_ladder",
            "barotrauma:drain_outlet"
    );

    /** 玩家身体可以穿过/站进的方块（门、梯子、灯具、通风口、挂墙薄设备）。 */
    private static final Set<String> PASSABLE_FOR_WALK = Set.of(
            "barotrauma:bulkhead_door",
            "barotrauma:iron_ladder",
            "barotrauma:hatch_ladder",
            "barotrauma:fluorescent_light",
            "barotrauma:fluorescent_light_l01",
            "barotrauma:fluorescent_light_l02",
            "barotrauma:lamp",
            "barotrauma:emergency_light",
            "barotrauma:vent",
            "barotrauma:junction_box",
            "barotrauma:battery"
    );

    /** 玩家需要走近右键交互的核心设备与储物家具。 */
    private static final Set<String> INTERACTIVE_DEVICES = Set.of(
            "barotrauma:navigation_terminal",
            "barotrauma:periscope",
            "barotrauma:reactor",
            "barotrauma:engine",
            "barotrauma:ballast_pump",
            "barotrauma:drain_pump",
            "barotrauma:small_pump",
            "barotrauma:oxygen_generator",
            "barotrauma:fabricator",
            "barotrauma:deconstructor",
            "barotrauma:coilgun_loader",
            "barotrauma:supercapacitor",
            "barotrauma:junction_box",
            "barotrauma:battery",
            "barotrauma:medium_steel_cabinet",
            "barotrauma:medium_windowed_steel_cabinet",
            "barotrauma:crate_shelf",
            "barotrauma:diving_suit_locker"
    );

    public record ParsedCell(String id, Map<String, String> props, CompoundTag nbt) {
    }

    public record Report(
            String id,
            String name,
            int sizeX, int sizeY, int sizeZ,
            int totalBlocks,
            int compartmentCount,
            int totalInteriorVolume,
            int ballastVolume,
            double ballastRatio,
            int disconnectedCount,
            int openPocketCount,
            int walkableCellCount,
            int reachableCompartmentCount,
            List<String> unreachableDevices,
            double simVoltage,
            double minCompartmentOxygenPct,
            int wiredConsumerCount,
            int unpoweredConsumerCount,
            Map<String, Double> roomClutterRatios,
            List<String> violations,
            ShipGeometry.Result geometry,
            Map<BlockPos, ParsedCell> grid,
            Set<BlockPos> walkableCells
    ) {
        public boolean passed() {
            return violations.isEmpty();
        }
    }

    private ShipyardBlueprintVerifier() {
    }

    public static Report verify(String id, String name, ShipyardBlueprintDsl dsl, BlockPos walkStart) {
        return verify(id, name, dsl, dsl.toTag(), walkStart);
    }

    public static Report verify(String id, String name, ShipyardBlueprintDsl dsl, CompoundTag tag, BlockPos walkStart) {
        Map<BlockPos, ParsedCell> grid = parseGrid(tag);
        List<String> violations = new ArrayList<>();

        // 1. 扫描船体几何与水密隔舱
        BlockPos corePos = findNavigationCore(grid);
        if (corePos == null) {
            violations.add("缺少驾驶核心（barotrauma:navigation_terminal 或 sonar）");
            corePos = new BlockPos(dsl.sizeX() / 2, dsl.sizeY() / 2, dsl.sizeZ() / 2);
        }
        ShipGeometry.Probe probe = createProbe(grid);
        int radius = Math.max(dsl.sizeX(), Math.max(dsl.sizeY(), dsl.sizeZ())) + 4;
        ShipGeometry.Result geom = ShipGeometry.scanShip(
                corePos, radius,
                grid::containsKey,
                probe,
                0,
                pos -> {
                    ParsedCell c = grid.get(pos);
                    return c != null && SHELL_BLOCKS.contains(c.id());
                }
        );

        List<ShipGeometry.Compartment> leakedPockets = geom.openPockets().stream()
                .filter(pk -> pk.interiorVolume() > 0)
                .toList();
        if (!leakedPockets.isEmpty()) {
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < leakedPockets.size(); i++) {
                ShipGeometry.Compartment pk = leakedPockets.get(i);
                BlockPos sample = pk.interiorCells().iterator().next();
                if (i > 0) detail.append(", ");
                detail.append("#").append(i).append("(interiorVol=").append(pk.interiorVolume())
                        .append(", sample=").append(sample.toShortString()).append(")");
            }
            violations.add("存在船体内部泄漏空腔: " + leakedPockets.size() + " [" + detail + "]");
        }

        // 连通性检查
        Set<BlockPos> structural = new HashSet<>();
        int hullCount = 0;
        for (Map.Entry<BlockPos, ParsedCell> e : grid.entrySet()) {
            if (!"minecraft:air".equals(e.getValue().id())) {
                structural.add(e.getKey());
                if (SHELL_BLOCKS.contains(e.getValue().id())) {
                    hullCount++;
                }
            }
        }
        ShipyardValidator.ConnectivityResult conn = ShipyardValidator.evaluateConnectivity(
                structural, hullCount, corePos);
        int disconnectedCount = conn.disconnected().size();
        if (disconnectedCount != 0) {
            violations.add("存在孤立/未连通方块: " + disconnectedCount);
        }

        // 通风口覆盖与压载比例（压载泵为实心多方块，需同时检查舱内格及其 6 邻接格）
        int totalVol = 0;
        int ballastVol = 0;
        for (int i = 0; i < geom.compartments().size(); i++) {
            ShipGeometry.Compartment comp = geom.compartments().get(i);
            totalVol += comp.volume();
            boolean hasVent = false;
            boolean hasBallastPump = false;
            for (BlockPos p : comp.cells()) {
                ParsedCell c = grid.get(p);
                if (c != null) {
                    if ("barotrauma:vent".equals(c.id())) {
                        hasVent = true;
                    } else if ("barotrauma:ballast_pump".equals(c.id())) {
                        hasBallastPump = true;
                    }
                }
                if (!hasBallastPump) {
                    for (Direction dir : Direction.values()) {
                        ParsedCell adj = grid.get(p.relative(dir));
                        if (adj != null && "barotrauma:ballast_pump".equals(adj.id())) {
                            hasBallastPump = true;
                            break;
                        }
                    }
                }
            }
            if (!hasVent) {
                violations.add("水密舱 #" + i + " 缺少通风口 (vent)");
            }
            if (hasBallastPump) {
                ballastVol += comp.volume();
            }
        }
        double ballastRatio = totalVol > 0 ? (double) ballastVol / totalVol : 0.0D;
        if (ballastRatio < 0.10D || ballastRatio > 0.28D) {
            violations.add(String.format("压载容积占比 %.1f%% 超出推荐区间 [10%%, 28%%]", ballastRatio * 100.0D));
        }

        // 2. 放置规范与卫生审计
        auditPlacementHygiene(grid, violations);

        // 3. 1×2 玩家碰撞盒 BFS 寻路
        Set<BlockPos> walkable = computeWalkableCells(grid, walkStart, dsl.sizeX(), dsl.sizeY(), dsl.sizeZ());
        if (walkable.isEmpty()) {
            violations.add("寻路起点不可站立: " + walkStart);
        }
        int reachableCompartments = 0;
        for (int i = 0; i < geom.compartments().size(); i++) {
            ShipGeometry.Compartment comp = geom.compartments().get(i);
            boolean reached = false;
            for (BlockPos p : comp.cells()) {
                if (walkable.contains(p)) {
                    reached = true;
                    break;
                }
            }
            if (reached) {
                reachableCompartments++;
            } else {
                violations.add("水密舱 #" + i + " 玩家无法步行/爬梯到达");
            }
        }
        List<String> unreachableDevices = findUnreachableDevices(grid, walkable);
        if (!unreachableDevices.isEmpty()) {
            violations.add("存在玩家无法靠近交互的设备: " + unreachableDevices);
        }

        // 4. 舱室拥挤度与顶灯覆盖检查
        Map<String, Double> roomClutter = new LinkedHashMap<>();
        for (ShipyardBlueprintDsl.RoomSpec room : dsl.rooms()) {
            int area = (room.x1() - room.x0() + 1) * (room.zStbd() - room.zPort() + 1);
            int floorEquip = 0;
            boolean hasLight = false;
            for (int x = room.x0(); x <= room.x1(); x++) {
                for (int z = room.zPort(); z <= room.zStbd(); z++) {
                    ParsedCell floorCell = grid.get(new BlockPos(x, room.yFloor(), z));
                    if (floorCell != null && !PASSABLE_FOR_WALK.contains(floorCell.id())) {
                        floorEquip++;
                    }
                    for (int y = room.yFloor(); y <= room.yCeil(); y++) {
                        ParsedCell c = grid.get(new BlockPos(x, y, z));
                        if (c != null && (c.id().contains("light") || c.id().equals("barotrauma:lamp"))) {
                            hasLight = true;
                        }
                    }
                }
            }
            double clutter = area > 0 ? (double) floorEquip / area : 0.0D;
            roomClutter.put(room.id(), clutter);
            if (!hasLight) {
                violations.add("舱室 " + room.id() + " 缺少照明灯具");
            }
            if (clutter > 0.45D) {
                violations.add(String.format("舱室 %s 地面设备占用率过高 (%.0f%% > 45%%)，显杂乱",
                        room.id(), clutter * 100.0D));
            }
        }

        // 5. 真实 ShipSimulation 电网级联与氧气仿真
        SimOutcome sim = runShipSimulation(geom, grid, dsl.originY());
        if (sim.unpoweredConsumers > 0) {
            violations.add("真实电网仿真中存在未通电设备数: " + sim.unpoweredConsumers);
        }
        if (sim.voltage < 0.95D) {
            violations.add(String.format("电网稳态电压过低: %.2f (< 0.95)", sim.voltage));
        }
        if (sim.minOxygenPct < 95.0D) {
            violations.add(String.format("维生仿真最低舱室含氧量不足: %.1f%% (< 95%%)", sim.minOxygenPct));
        }

        return new Report(
                id, name,
                dsl.sizeX(), dsl.sizeY(), dsl.sizeZ(),
                grid.size(),
                geom.compartments().size(),
                totalVol, ballastVol, ballastRatio,
                disconnectedCount,
                leakedPockets.size(),
                walkable.size(),
                reachableCompartments,
                unreachableDevices,
                sim.voltage,
                sim.minOxygenPct,
                sim.wiredConsumers,
                sim.unpoweredConsumers,
                roomClutter,
                violations,
                geom,
                grid,
                walkable
        );
    }

    /** 导出蓝图快照 JSON 给 {@code tools/shipyard_blueprint_render.py} 渲染多视角 PNG。 */
    public static Path exportInspectionJson(Report report, ShipyardBlueprintDsl dsl, Path outputFile)
            throws IOException {
        Files.createDirectories(outputFile.getParent());

        // 反向建立 格 -> 水密舱室索引
        Map<BlockPos, Integer> compIndex = new HashMap<>();
        for (int i = 0; i < report.geometry().compartments().size(); i++) {
            for (BlockPos p : report.geometry().compartments().get(i).cells()) {
                compIndex.put(p, i);
            }
        }

        StringBuilder sb = new StringBuilder(65536);
        sb.append("{\n");
        sb.append("  \"id\": \"").append(esc(report.id())).append("\",\n");
        sb.append("  \"name\": \"").append(esc(report.name())).append("\",\n");
        sb.append("  \"size\": [").append(report.sizeX()).append(", ").append(report.sizeY())
                .append(", ").append(report.sizeZ()).append("],\n");
        sb.append("  \"metrics\": {\n");
        sb.append("    \"totalBlocks\": ").append(report.totalBlocks()).append(",\n");
        sb.append("    \"compartments\": ").append(report.compartmentCount()).append(",\n");
        sb.append("    \"interiorVolume\": ").append(report.totalInteriorVolume()).append(",\n");
        sb.append("    \"ballastVolume\": ").append(report.ballastVolume()).append(",\n");
        sb.append("    \"ballastRatio\": ").append(String.format(java.util.Locale.ROOT, "%.4f", report.ballastRatio())).append(",\n");
        sb.append("    \"walkableCells\": ").append(report.walkableCellCount()).append(",\n");
        sb.append("    \"reachableCompartments\": ").append(report.reachableCompartmentCount()).append(",\n");
        sb.append("    \"simVoltage\": ").append(String.format(java.util.Locale.ROOT, "%.3f", report.simVoltage())).append(",\n");
        sb.append("    \"minOxygenPct\": ").append(String.format(java.util.Locale.ROOT, "%.2f", report.minCompartmentOxygenPct())).append(",\n");
        sb.append("    \"wiredConsumers\": ").append(report.wiredConsumerCount()).append(",\n");
        sb.append("    \"unpoweredConsumers\": ").append(report.unpoweredConsumerCount()).append(",\n");
        sb.append("    \"passed\": ").append(report.passed()).append("\n");
        sb.append("  },\n");

        // Rooms
        sb.append("  \"rooms\": [\n");
        for (int i = 0; i < dsl.rooms().size(); i++) {
            ShipyardBlueprintDsl.RoomSpec r = dsl.rooms().get(i);
            double clutter = report.roomClutterRatios().getOrDefault(r.id(), 0.0D);
            sb.append("    {\"id\": \"").append(esc(r.id())).append("\", \"label\": \"").append(esc(r.label()))
                    .append("\", \"deck\": \"").append(esc(r.deck()))
                    .append("\", \"x0\": ").append(r.x0()).append(", \"x1\": ").append(r.x1())
                    .append(", \"yFloor\": ").append(r.yFloor()).append(", \"yCeil\": ").append(r.yCeil())
                    .append(", \"zPort\": ").append(r.zPort()).append(", \"zStbd\": ").append(r.zStbd())
                    .append(", \"wall\": \"").append(esc(r.wallMaterial().name()))
                    .append("\", \"corridorZ0\": ").append(r.corridorZ0())
                    .append(", \"corridorZ1\": ").append(r.corridorZ1())
                    .append(", \"clutter\": ").append(String.format(java.util.Locale.ROOT, "%.3f", clutter))
                    .append("}").append(i + 1 < dsl.rooms().size() ? ",\n" : "\n");
        }
        sb.append("  ],\n");

        // Blocks (sorted for deterministic output)
        List<Map.Entry<BlockPos, ParsedCell>> sortedBlocks = new ArrayList<>(report.grid().entrySet());
        sortedBlocks.sort(Comparator.comparingInt((Map.Entry<BlockPos, ParsedCell> e) -> e.getKey().getY())
                .thenComparingInt(e -> e.getKey().getX())
                .thenComparingInt(e -> e.getKey().getZ()));
        sb.append("  \"blocks\": [\n");
        for (int i = 0; i < sortedBlocks.size(); i++) {
            BlockPos p = sortedBlocks.get(i).getKey();
            ParsedCell c = sortedBlocks.get(i).getValue();
            sb.append("    {\"x\": ").append(p.getX()).append(", \"y\": ").append(p.getY())
                    .append(", \"z\": ").append(p.getZ())
                    .append(", \"id\": \"").append(esc(c.id())).append("\"");
            String facing = c.props().get("facing");
            if (facing != null) {
                sb.append(", \"facing\": \"").append(esc(facing)).append("\"");
            }
            String part = c.props().get("part");
            if (part != null) {
                sb.append(", \"part\": \"").append(esc(part)).append("\"");
            }
            String mount = c.props().get("mount");
            if (mount != null) {
                sb.append(", \"mount\": \"").append(esc(mount)).append("\"");
            }
            sb.append("}").append(i + 1 < sortedBlocks.size() ? ",\n" : "\n");
        }
        sb.append("  ],\n");

        // Compartments interior cells
        sb.append("  \"compartments\": [\n");
        List<Map.Entry<BlockPos, Integer>> sortedComps = new ArrayList<>(compIndex.entrySet());
        sortedComps.sort(Comparator.comparingInt((Map.Entry<BlockPos, Integer> e) -> e.getKey().getY())
                .thenComparingInt(e -> e.getKey().getX())
                .thenComparingInt(e -> e.getKey().getZ()));
        for (int i = 0; i < sortedComps.size(); i++) {
            BlockPos p = sortedComps.get(i).getKey();
            sb.append("    [").append(p.getX()).append(",").append(p.getY()).append(",").append(p.getZ())
                    .append(",").append(sortedComps.get(i).getValue()).append("]")
                    .append(i + 1 < sortedComps.size() ? ",\n" : "\n");
        }
        sb.append("  ],\n");

        // Walkable cells
        sb.append("  \"walkable\": [\n");
        List<BlockPos> sortedWalk = new ArrayList<>(report.walkableCells());
        sortedWalk.sort(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
        for (int i = 0; i < sortedWalk.size(); i++) {
            BlockPos p = sortedWalk.get(i);
            sb.append("    [").append(p.getX()).append(",").append(p.getY()).append(",").append(p.getZ()).append("]")
                    .append(i + 1 < sortedWalk.size() ? ",\n" : "\n");
        }
        sb.append("  ],\n");

        // Wire links
        sb.append("  \"wires\": [\n");
        for (int i = 0; i < dsl.wireLinks().size(); i++) {
            ShipyardBlueprintDsl.WireLink w = dsl.wireLinks().get(i);
            sb.append("    {\"kind\": \"").append(esc(w.kind()))
                    .append("\", \"from\": [").append(w.from().getX()).append(",").append(w.from().getY()).append(",").append(w.from().getZ())
                    .append("], \"to\": [").append(w.to().getX()).append(",").append(w.to().getY()).append(",").append(w.to().getZ())
                    .append("]}").append(i + 1 < dsl.wireLinks().size() ? ",\n" : "\n");
        }
        sb.append("  ]\n");
        sb.append("}\n");

        Files.writeString(outputFile, sb.toString(), StandardCharsets.UTF_8);
        return outputFile;
    }

    // ------------------------------------------------------------------
    // 内部解析、寻路、卫生与仿真实现
    // ------------------------------------------------------------------

    public static Map<BlockPos, ParsedCell> parseGrid(CompoundTag tag) {
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        List<String> names = new ArrayList<>(palette.size());
        List<Map<String, String>> propsList = new ArrayList<>(palette.size());
        for (int i = 0; i < palette.size(); i++) {
            CompoundTag p = palette.getCompound(i);
            names.add(p.getString("Name"));
            Map<String, String> props = new HashMap<>();
            if (p.contains("Properties", Tag.TAG_COMPOUND)) {
                CompoundTag pr = p.getCompound("Properties");
                for (String key : pr.getAllKeys()) {
                    props.put(key, pr.getString(key));
                }
            }
            propsList.add(props);
        }
        Map<BlockPos, ParsedCell> grid = new HashMap<>();
        ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            ListTag posTag = b.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(posTag.getInt(0), posTag.getInt(1), posTag.getInt(2));
            int st = b.getInt("state");
            CompoundTag nbt = b.contains("nbt", Tag.TAG_COMPOUND) ? b.getCompound("nbt") : null;
            grid.put(pos, new ParsedCell(names.get(st), propsList.get(st), nbt));
        }
        return grid;
    }

    private static void auditPlacementHygiene(Map<BlockPos, ParsedCell> grid, List<String> violations) {
        for (Map.Entry<BlockPos, ParsedCell> entry : grid.entrySet()) {
            BlockPos pos = entry.getKey();
            ParsedCell c = entry.getValue();
            String id = c.id();
            if (BANNED_PLACEHOLDERS.contains(id)) {
                violations.add("包含未完成模型的占位方块 " + id + " @ " + pos);
            }
            if ("barotrauma:battery".equals(id)) {
                int ch = Integer.parseInt(c.props().getOrDefault("charge", "0"));
                if (ch < 0 || ch > 3) {
                    violations.add("Battery charge 越界 " + ch + " @ " + pos);
                }
                Direction facing = Direction.byName(c.props().get("facing"));
                if (facing == null || !isHullBlock(grid.get(pos.relative(facing.getOpposite())))) {
                    violations.add("Battery 背面未贴实心墙 @ " + pos);
                }
            }
            if ("barotrauma:junction_box".equals(id)) {
                if (grid.containsKey(pos.below())) {
                    violations.add("JunctionBox 下方非空气（会陷入地面） @ " + pos);
                }
                Direction facing = Direction.byName(c.props().get("facing"));
                if (facing == null || !isHullBlock(grid.get(pos.relative(facing.getOpposite())))) {
                    violations.add("JunctionBox 背面未贴实心墙 @ " + pos);
                }
            }
            if ("barotrauma:supercapacitor".equals(id)) {
                int ch = Integer.parseInt(c.props().getOrDefault("charge", "0"));
                if (ch < 0 || ch > 5) {
                    violations.add("Supercapacitor charge 越界 " + ch + " @ " + pos);
                }
                if (grid.containsKey(pos.above())) {
                    violations.add("Supercapacitor 上方被遮挡（1.4 格高） @ " + pos);
                }
                Direction facing = Direction.byName(c.props().get("facing"));
                if (facing != null) {
                    Direction lat = facing.getClockWise();
                    ParsedCell left = grid.get(pos.relative(lat, -1));
                    ParsedCell right = grid.get(pos.relative(lat, 1));
                    if (left != null && !isHullBlock(left) && !PASSABLE_FOR_WALK.contains(left.id())) {
                        violations.add("Supercapacitor 左侧穿模 (" + left.id() + ") @ " + pos);
                    }
                    if (right != null && !isHullBlock(right) && !PASSABLE_FOR_WALK.contains(right.id())) {
                        violations.add("Supercapacitor 右侧穿模 (" + right.id() + ") @ " + pos);
                    }
                }
            }
            if (id.equals("barotrauma:emergency_light") || id.startsWith("barotrauma:fluorescent_light")
                    || id.equals("barotrauma:lamp")) {
                Direction backing = Direction.byName(c.props().get("backing"));
                if (backing == null || !isHullBlock(grid.get(pos.relative(backing)))) {
                    violations.add("灯具 " + id + " 附着方向 " + backing + " 无实心墙/顶 @ " + pos);
                }
            }
            if ("barotrauma:bulkhead_door".equals(id)) {
                String part = c.props().get("part");
                if (!"lower".equals(part) && !"upper".equals(part)) {
                    violations.add("BulkheadDoor 非法 part=" + part + "（仅支持 lower/upper） @ " + pos);
                }
            }
            if ("barotrauma:hatch_ladder".equals(id) && "middle".equals(c.props().get("part"))) {
                Direction hatchFacing = Direction.byName(c.props().get("facing"));
                Direction expectedLadder = hatchFacing == null ? null : hatchFacing.getClockWise();
                ParsedCell below = grid.get(pos.below());
                if (below == null || !"barotrauma:iron_ladder".equals(below.id())
                        || expectedLadder == null
                        || !expectedLadder.getName().equals(below.props().get("facing"))) {
                    violations.add("HatchLadder 下方缺少对齐铁梯 @ " + pos);
                }
            }
        }
    }

    private static Set<BlockPos> computeWalkableCells(Map<BlockPos, ParsedCell> grid,
                                                      BlockPos start, int sx, int sy, int sz) {
        Set<BlockPos> visited = new LinkedHashSet<>();
        if (!canStandOrClimbAt(grid, start, sx, sy, sz)) {
            return visited;
        }
        Deque<BlockPos> q = new ArrayDeque<>();
        visited.add(start);
        q.add(start);
        int[][] horiz = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        while (!q.isEmpty()) {
            BlockPos cur = q.poll();
            // 水平移动
            for (int[] d : horiz) {
                BlockPos next = cur.offset(d[0], 0, d[1]);
                if (!visited.contains(next) && canStandOrClimbAt(grid, next, sx, sy, sz)) {
                    visited.add(next);
                    q.add(next);
                }
            }
            // 沿铁梯/带梯舱口垂直上下攀爬
            if (isClimbable(grid, cur) || isClimbable(grid, cur.above())) {
                BlockPos up = cur.above();
                if (!visited.contains(up) && canClimbInto(grid, up, sx, sy, sz)) {
                    visited.add(up);
                    q.add(up);
                }
                // 爬到舱口格时允许上到舱口正上方站立
                if (isHatchLadder(grid, cur.above())) {
                    BlockPos topStand = cur.above(2);
                    if (!visited.contains(topStand) && canStandOrClimbAt(grid, topStand, sx, sy, sz)) {
                        visited.add(topStand);
                        q.add(topStand);
                    }
                }
            }
            if (isClimbable(grid, cur) || isClimbable(grid, cur.below())) {
                BlockPos down = cur.below();
                if (!visited.contains(down) && canClimbInto(grid, down, sx, sy, sz)) {
                    visited.add(down);
                    q.add(down);
                }
                // 站在带梯舱口正上方时允许向下进入梯井
                if (isHatchLadder(grid, cur.below())) {
                    BlockPos intoShaft = cur.below(2);
                    if (!visited.contains(intoShaft) && canClimbInto(grid, intoShaft, sx, sy, sz)) {
                        visited.add(intoShaft);
                        q.add(intoShaft);
                    }
                }
            }
        }
        return visited;
    }

    private static boolean canStandOrClimbAt(Map<BlockPos, ParsedCell> grid, BlockPos pos, int sx, int sy, int sz) {
        if (!inBounds(pos, sx, sy, sz) || !inBounds(pos.above(), sx, sy, sz)) {
            return false;
        }
        if (!isBodyPassable(grid, pos) || !isBodyPassable(grid, pos.above())) {
            return false;
        }
        if (isClimbable(grid, pos)) {
            return true;
        }
        ParsedCell below = grid.get(pos.below());
        return below != null && (isHullBlock(below) || "barotrauma:drain_outlet".equals(below.id())
                || "barotrauma:hatch_ladder".equals(below.id()) || "barotrauma:hatch".equals(below.id()));
    }

    private static boolean canClimbInto(Map<BlockPos, ParsedCell> grid, BlockPos pos, int sx, int sy, int sz) {
        if (!inBounds(pos, sx, sy, sz) || !inBounds(pos.above(), sx, sy, sz)) {
            return false;
        }
        return isBodyPassable(grid, pos) && isBodyPassable(grid, pos.above())
                && (isClimbable(grid, pos) || isClimbable(grid, pos.above()) || canStandOrClimbAt(grid, pos, sx, sy, sz));
    }

    private static boolean isBodyPassable(Map<BlockPos, ParsedCell> grid, BlockPos pos) {
        ParsedCell c = grid.get(pos);
        return c == null || PASSABLE_FOR_WALK.contains(c.id());
    }

    private static boolean isClimbable(Map<BlockPos, ParsedCell> grid, BlockPos pos) {
        ParsedCell c = grid.get(pos);
        return c != null && ("barotrauma:iron_ladder".equals(c.id()) || isHatchLadderMiddle(c));
    }

    private static boolean isHatchLadder(Map<BlockPos, ParsedCell> grid, BlockPos pos) {
        return isHatchLadderMiddle(grid.get(pos));
    }

    /** 对齐 HatchLadderBlock：仅 part=middle（或缺省默认中片）允许攀爬与跨舱口转移，left/right 侧片不可攀爬。 */
    private static boolean isHatchLadderMiddle(ParsedCell c) {
        if (c == null || !"barotrauma:hatch_ladder".equals(c.id())) {
            return false;
        }
        String part = c.props().get("part");
        return part == null || "middle".equals(part);
    }

    private static List<String> findUnreachableDevices(Map<BlockPos, ParsedCell> grid, Set<BlockPos> walkable) {
        List<String> bad = new ArrayList<>();
        for (Map.Entry<BlockPos, ParsedCell> entry : grid.entrySet()) {
            BlockPos pos = entry.getKey();
            ParsedCell c = entry.getValue();
            if (!INTERACTIVE_DEVICES.contains(c.id())) {
                continue;
            }
            // 只检验主块（含 NBT 的块），避免多方块高空分片误报
            if (c.nbt() == null) {
                continue;
            }
            boolean reached = false;
            for (int dx = -1; dx <= 1 && !reached; dx++) {
                for (int dz = -1; dz <= 1 && !reached; dz++) {
                    if (Math.abs(dx) + Math.abs(dz) > 2) {
                        continue;
                    }
                    for (int dy = -1; dy <= 1; dy++) {
                        if (walkable.contains(pos.offset(dx, dy, dz))) {
                            reached = true;
                            break;
                        }
                    }
                }
            }
            if (!reached) {
                bad.add(c.id() + "@" + pos.toShortString());
            }
        }
        return bad;
    }

    private record SimOutcome(double voltage, double minOxygenPct, int wiredConsumers, int unpoweredConsumers) {
    }

    private static SimOutcome runShipSimulation(ShipGeometry.Result geom,
                                                Map<BlockPos, ParsedCell> grid,
                                                int originY) {
        int reactors = 0, oxygens = 0, engines = 0, pumps = 0, ballasts = 0, sonars = 0;
        Map<BlockPos, Double> reactorConditions = new LinkedHashMap<>();
        Map<BlockPos, BlockPos> boxParents = new LinkedHashMap<>();
        Map<BlockPos, BlockPos> consumerBoxes = new LinkedHashMap<>();
        Map<BlockPos, Double> consumerLoads = new LinkedHashMap<>();
        Map<BlockPos, Double> oxygenGenConditions = new LinkedHashMap<>();
        Map<BlockPos, Integer> ventCompartments = new LinkedHashMap<>();

        Map<BlockPos, Integer> cellToComp = new HashMap<>();
        for (int i = 0; i < geom.compartments().size(); i++) {
            for (BlockPos p : geom.compartments().get(i).cells()) {
                cellToComp.put(p, i);
            }
        }

        for (Map.Entry<BlockPos, ParsedCell> e : grid.entrySet()) {
            BlockPos pos = e.getKey();
            ParsedCell c = e.getValue();
            if (c.nbt() == null) {
                continue;
            }
            String id = c.id();
            BlockPos boxLocal = null;
            if (c.nbt().contains("PowerBox", Tag.TAG_LONG)) {
                BlockPos raw = BlockPos.of(c.nbt().getLong("PowerBox"));
                boxLocal = new BlockPos(raw.getX(), raw.getY() - originY, raw.getZ());
            }
            double condition = c.nbt().contains("Condition", Tag.TAG_DOUBLE)
                    ? c.nbt().getDouble("Condition") : 100.0D;
            switch (id) {
                case "barotrauma:reactor" -> {
                    reactors++;
                    reactorConditions.put(pos, condition);
                }
                case "barotrauma:junction_box" -> boxParents.put(pos, boxLocal);
                case "barotrauma:oxygen_generator" -> {
                    oxygens++;
                    oxygenGenConditions.put(pos, condition);
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 500.0D);
                }
                case "barotrauma:engine" -> {
                    engines++;
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 1000.0D);
                }
                case "barotrauma:navigation_terminal", "barotrauma:sonar" -> {
                    sonars++;
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 100.0D);
                }
                case "barotrauma:ballast_pump" -> {
                    ballasts++;
                    pumps++;
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 250.0D);
                }
                case "barotrauma:drain_pump" -> {
                    pumps++;
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 200.0D);
                }
                case "barotrauma:small_pump" -> {
                    pumps++;
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 60.0D);
                }
                case "barotrauma:fabricator", "barotrauma:deconstructor" -> {
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 250.0D);
                }
                case "barotrauma:battery", "barotrauma:supercapacitor" -> {
                    consumerBoxes.put(pos, boxLocal);
                    consumerLoads.put(pos, 100.0D);
                }
                case "barotrauma:vent" -> {
                    Integer ci = cellToComp.get(pos);
                    if (ci != null) {
                        ventCompartments.put(pos, ci);
                    }
                }
                default -> {
                    if (boxLocal != null && id.contains("light")) {
                        consumerBoxes.put(pos, boxLocal);
                        consumerLoads.put(pos, 5.0D);
                    }
                }
            }
        }

        ShipSimulation sim = new ShipSimulation(geom,
                new MachineCount(reactors, oxygens, engines, pumps, ballasts, 1, sonars));

        // 从低于 95% 门槛的 94.5% 初始含氧起步，验证制氧机 + 通风口真实产氧恢复而非初始满氧
        Map<BlockPos, Double> lowOxygenSeed = new HashMap<>();
        for (ShipGeometry.Compartment comp : geom.compartments()) {
            for (BlockPos cell : comp.cells()) {
                lowOxygenSeed.put(cell, 94.5D);
            }
        }
        sim.seedOxygenByCell(lowOxygenSeed, geom);

        // 跑 100 tick（5 秒）稳态供电与维生仿真
        for (int t = 0; t < 100; t++) {
            for (Map.Entry<BlockPos, BlockPos> jb : boxParents.entrySet()) {
                sim.reportJunctionBox(jb.getKey(), 100.0D, jb.getValue());
            }
            for (Map.Entry<BlockPos, Double> rEntry : reactorConditions.entrySet()) {
                boolean healthy = rEntry.getValue() > 0.0D;
                double maxKw = healthy ? 3500.0D : 0.0D;
                double temp = healthy ? 3000.0D : 0.0D;
                sim.reportReactor(rEntry.getKey(), 0.0D, maxKw, maxKw, temp, false, false);
            }
            for (Map.Entry<BlockPos, BlockPos> cb : consumerBoxes.entrySet()) {
                double kw = consumerLoads.getOrDefault(cb.getKey(), 50.0D);
                sim.reportConsumer(cb.getKey(), kw, 0.5D, cb.getValue());
            }
            for (Map.Entry<BlockPos, Double> o2Entry : oxygenGenConditions.entrySet()) {
                boolean healthy = o2Entry.getValue() > 0.0D;
                boolean powered = t == 0 || sim.consumerVoltage(o2Entry.getKey()) >= 0.5D;
                if (healthy && powered) {
                    sim.reportOxygenSource(o2Entry.getKey(), 400.0D);
                }
            }
            for (Map.Entry<BlockPos, Integer> vent : ventCompartments.entrySet()) {
                sim.reportVent(vent.getKey(), vent.getValue(), true);
            }
            sim.tick(0.05D);
        }

        int unpowered = 0;
        for (BlockPos cPos : consumerBoxes.keySet()) {
            if (sim.consumerVoltage(cPos) < 0.85D) {
                unpowered++;
            }
        }
        double minO2 = 100.0D;
        for (int i = 0; i < geom.compartments().size(); i++) {
            minO2 = Math.min(minO2, sim.oxygenPercent(i));
        }
        return new SimOutcome(sim.voltage(), minO2, consumerBoxes.size(), unpowered);
    }

    private static BlockPos findNavigationCore(Map<BlockPos, ParsedCell> grid) {
        for (Map.Entry<BlockPos, ParsedCell> e : grid.entrySet()) {
            if ("barotrauma:navigation_terminal".equals(e.getValue().id())
                    && "lower_middle".equals(e.getValue().props().get("part"))) {
                return e.getKey();
            }
            if ("barotrauma:sonar".equals(e.getValue().id())) {
                return e.getKey();
            }
        }
        return null;
    }

    private static ShipGeometry.Probe createProbe(Map<BlockPos, ParsedCell> grid) {
        return new ShipGeometry.Probe() {
            @Override
            public boolean isSolid(BlockPos pos) {
                ParsedCell c = grid.get(pos);
                if (c == null) {
                    return false;
                }
                if (DOORWAY_BLOCKS.contains(c.id())) {
                    return false;
                }
                return !NON_SOLID_SHIP_BLOCKS.contains(c.id());
            }

            @Override
            public boolean isWater(BlockPos pos) {
                return false;
            }

            @Override
            public boolean isDoorway(BlockPos pos) {
                ParsedCell c = grid.get(pos);
                return c != null && DOORWAY_BLOCKS.contains(c.id());
            }

            @Override
            public boolean isOpenDoorway(BlockPos pos) {
                ParsedCell c = grid.get(pos);
                return c != null && "barotrauma:drain_outlet".equals(c.id());
            }

            @Override
            public Direction.Axis doorwayAxis(BlockPos pos) {
                ParsedCell c = grid.get(pos);
                if (c == null) {
                    return null;
                }
                if ("barotrauma:hatch_ladder".equals(c.id()) || "barotrauma:drain_outlet".equals(c.id())) {
                    return Direction.Axis.Y;
                }
                if ("barotrauma:bulkhead_door".equals(c.id())) {
                    Direction f = Direction.byName(c.props().get("facing"));
                    return f == null ? Direction.Axis.X : f.getAxis();
                }
                return null;
            }
        };
    }

    private static boolean isHullBlock(ParsedCell cell) {
        return cell != null && SHELL_BLOCKS.contains(cell.id()) && !DOORWAY_BLOCKS.contains(cell.id());
    }

    private static boolean inBounds(BlockPos p, int sx, int sy, int sz) {
        return p.getX() >= 0 && p.getX() < sx
                && p.getY() >= 0 && p.getY() < sy
                && p.getZ() >= 0 && p.getZ() < sz;
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
