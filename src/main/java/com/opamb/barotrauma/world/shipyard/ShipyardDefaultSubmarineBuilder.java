package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.world.shipyard.ShipyardBlueprintDsl.CabinetStyle;
import com.opamb.barotrauma.world.shipyard.ShipyardBlueprintDsl.HullMaterial;
import com.opamb.barotrauma.world.shipyard.ShipyardBlueprintDsl.Room;
import com.opamb.barotrauma.world.shipyard.ShipyardBlueprintDsl.WallSide;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统默认旗舰潜艇「标准巡洋艇 · 崔顿号 (Triton Mk.III)」语义构造器。
 *
 * <p>尺寸 41(长X) × 15(高Y) × 17(宽Z)（中轴 {@code Z=8}），彻底打破单线火车布局，采用
 * <b>水滴宽体双舷分支结构 + 独立出海气闸隔离舱 + 类虎鲸双色阶梯舰桥剪影</b>，共 12 间水密隔舱：</p>
 * <ul>
 *   <li><b>上层甲板（8 间水密舱，中央观景主走廊向左右舷分叉进独立翼舱）</b>：
 *     <ol>
 *       <li><b>舰桥指挥室 (X=28..36, Z=4..12, 高顶 Y=7..11)</b>：5×3 全景环绕舰艏窗 + 双侧窗、导航终端、对称双窗钢柜与双潜望镜；</li>
 *       <li><b>中央主走廊大厅 (X=11..26, Z=7..9)</b>：3 格宽玻璃观景廊道，设 4 扇侧门分别通往左右 4 间独立翼舱；</li>
 *       <li><b>左舷制造工坊 (X=19..26, Z=2..5)</b>：加工台、解构仪分置左舷观景窗两侧与双备料柜；</li>
 *       <li><b>右舷船员生活舱 (X=19..26, Z=11..14)</b>：对称双船员铺位、右舷观景窗与双带窗钢柜；</li>
 *       <li><b>左舷军械与火控舱 (X=11..17, Z=2..5)</b>：对称双超级电容与双电磁炮装弹器；</li>
 *       <li><b>右舷潜水准备舱 (X=15..17, Z=11..14，干舱)</b>：3 座成品潜水服柜与工具柜，经独立内门进入气闸隔离舱；</li>
 *       <li><b>独立出海气闸隔离舱 (X=11..13, Z=11..14，湿舱)</b>：不直通主走廊！独享外舷直通大海的水密出海门 + 艇顶对接舱口梯 + 专用气闸小泵；</li>
 *       <li><b>舰艉配电与维生室 (X=5..9, Z=4..12)</b>：眼平 3 级离地接线盒、对面墙挂双蓄电池、制氧机与后部梯井。</li>
 *     </ol>
 *   </li>
 *   <li><b>下层甲板（4 间水密舱，同样采用中厅 + 左右独立货舱分支）</b>：
 *     <ol>
 *       <li><b>反应堆与轮机大厅 (X=5..15)</b>：3×2×3 主推进引擎、宽体左翼 3×3×2 核反应堆（预装双铀棒）、右翼轮机小泵与工具柜；</li>
 *       <li><b>下层中央排水大厅 (X=17..26, Z=6..10)</b>：中部梯井落点、主排水泵，左右侧门直通双舷货舱；</li>
 *       <li><b>左舷货舱 (X=17..26, Z=2..4) &amp; 右舷货舱 (X=17..26, Z=12..14)</b>：镜像对称 8 座货箱架（32 货箱位）与 4 座带窗钢柜；</li>
 *       <li><b>舰艏主压载水舱 (X=28..36, Z=4..12)</b>：暗绿马赛克湿区墙、3×2×1 压载泵（压载容积比约 14%）。</li>
 *     </ol>
 *   </li>
 *   <li><b>外部武备</b>：艇背 (18, 12, 8) + 艇腹 (21, 0, 8) 双 5×5 电磁炮。</li>
 * </ul>
 */
public final class ShipyardDefaultSubmarineBuilder {

    public static final String ID = "sample_default_triton";
    public static final String NAME = "标准巡洋艇 · 崔顿号";
    public static final String TAG = "系统默认";

    public static final int SIZE_X = 41;
    public static final int SIZE_Y = 15;
    public static final int SIZE_Z = 17;
    public static final int ORIGIN_Y = 64;
    public static final int CENTER_Z = 8;

    /** 玩家在舰桥中轴走廊的默认巡检起点。 */
    public static final BlockPos WALK_START = new BlockPos(33, 7, CENTER_Z);

    /** 独立出海气闸隔离舱内部采样坐标（供自动化测试验证其独立水密与隔离门拓扑）。 */
    public static final BlockPos AIRLOCK_INTERIOR_SAMPLE = new BlockPos(12, 7, 12);

    private ShipyardDefaultSubmarineBuilder() {
    }

    /** 构造完整 DSL 模型（供测试验收与多视角渲染器复用）。 */
    public static ShipyardBlueprintDsl buildBlueprint() {
        ShipyardBlueprintDsl bp = new ShipyardBlueprintDsl(SIZE_X, SIZE_Y, SIZE_Z, ORIGIN_Y);
        buildTeardropHull(bp);
        List<Room> rooms = buildBranchedRoomsAndBulkheads(bp);
        buildDoorsAirlockAndShafts(bp);
        buildSystemsAndInteriors(bp, rooms);
        return bp;
    }

    /** 构造崔顿号完整 StructureTemplate NBT。 */
    public static CompoundTag buildTag() {
        return buildBlueprint().toTag();
    }

    /** 设备统计摘要（与实际方块 100% 一致）。 */
    public static Map<String, Integer> deviceSummary() {
        Map<String, Integer> counts = buildBlueprint().deviceCounts();
        Map<String, Integer> summary = new LinkedHashMap<>();
        String[] keys = {
                "navigation_terminal", "reactor", "engine", "ballast_pump", "drain_pump",
                "small_pump", "oxygen_generator", "vent", "junction_box", "battery",
                "supercapacitor", "coilgun", "coilgun_loader", "periscope",
                "fabricator", "deconstructor", "bulkhead_door", "hatch_ladder",
                "diving_suit_locker", "crate_shelf"
        };
        for (String key : keys) {
            int n = counts.getOrDefault(key, 0);
            if (n > 0) {
                summary.put(key, n);
            }
        }
        return summary;
    }

    // ------------------------------------------------------------------
    // 1. 水滴宽体双色外耐压壳 + 抬升舰桥 + 破浪鼻锥 + 敞开尾舵
    // ------------------------------------------------------------------

    private static void buildTeardropHull(ShipyardBlueprintDsl bp) {
        // ---- 中段宽体（X=10..27）：外壳 Z=1 & Z=15，内部 Z=2..14（13 格宽），顶板 Y=11 ----
        for (int x = 10; x <= 27; x++) {
            for (int z = 2; z <= 14; z++) {
                bp.setHull(x, 1, z, HullMaterial.PLATING);
                bp.setHull(x, 11, z, HullMaterial.PLATING);
            }
            for (int y = 2; y <= 6; y++) {
                bp.setHull(x, y, 1, HullMaterial.PLATING);
                bp.setHull(x, y, 15, HullMaterial.PLATING);
            }
            for (int y = 7; y <= 10; y++) {
                HullMaterial side = (y == 10) ? HullMaterial.PLATING : HullMaterial.GRAY_SMOOTH;
                bp.setHull(x, y, 1, side);
                bp.setHull(x, y, 15, side);
            }
        }

        // ---- 舰艉收窄段（X=5..9）：外壳 Z=3 & Z=13，内部 Z=4..12（9 格宽），顶板 Y=11 ----
        for (int x = 5; x <= 9; x++) {
            for (int z = 4; z <= 12; z++) {
                bp.setHull(x, 1, z, HullMaterial.PLATING);
                bp.setHull(x, 11, z, HullMaterial.PLATING);
            }
            for (int y = 2; y <= 6; y++) {
                bp.setHull(x, y, 3, HullMaterial.PLATING);
                bp.setHull(x, y, 13, HullMaterial.PLATING);
            }
            for (int y = 7; y <= 10; y++) {
                HullMaterial side = (y == 10) ? HullMaterial.PLATING : HullMaterial.GRAY_SMOOTH;
                bp.setHull(x, y, 3, side);
                bp.setHull(x, y, 13, side);
            }
        }
        // X=10 宽体→舰艉过渡肩板（封严 Z=1..3 与 Z=13..15，水密无斜缝）
        for (int y = 1; y <= 11; y++) {
            for (int z : new int[]{2, 3, 13, 14}) {
                bp.setHull(10, y, z, HullMaterial.PLATING);
            }
        }
        // X=9 外部水滴过渡整流肩（实心无空腔）
        for (int y = 3; y <= 9; y++) {
            bp.setHull(9, y, 2, HullMaterial.PLATING);
            bp.setHull(9, y, 14, HullMaterial.PLATING);
        }

        // ---- 舰艏抬升舰桥与压载段（X=28..36）：外壳 Z=3 & Z=13，内部 Z=4..12，顶板抬升至 Y=12 ----
        for (int x = 28; x <= 36; x++) {
            for (int z = 4; z <= 12; z++) {
                bp.setHull(x, 1, z, HullMaterial.PLATING);
                bp.setHull(x, 12, z, HullMaterial.PLATING);
            }
            for (int y = 2; y <= 6; y++) {
                bp.setHull(x, y, 3, HullMaterial.PLATING);
                bp.setHull(x, y, 13, HullMaterial.PLATING);
            }
            for (int y = 7; y <= 11; y++) {
                HullMaterial side = (y == 11) ? HullMaterial.PLATING : HullMaterial.WHITE_SMOOTH;
                bp.setHull(x, y, 3, side);
                bp.setHull(x, y, 13, side);
            }
        }
        // X=27 宽体→舰艏过渡肩板（封严 Z=1..3、Z=13..15 及 Y=11..12 阶梯过渡）
        for (int y = 1; y <= 11; y++) {
            for (int z : new int[]{2, 3, 13, 14}) {
                bp.setHull(27, y, z, HullMaterial.PLATING);
            }
        }
        for (int z = 4; z <= 12; z++) {
            bp.setHull(27, 11, z, HullMaterial.PLATING);
            bp.setHull(27, 12, z, HullMaterial.PLATING);
        }
        // 阶梯舰桥流线整流斜脊（X=25..26 顶部导流 + X=28 侧翼整流肩）
        for (int z = 6; z <= 10; z++) {
            bp.setHull(26, 12, z, HullMaterial.PLATING);
        }
        for (int z = 7; z <= 9; z++) {
            bp.setHull(25, 12, z, HullMaterial.PLATING);
        }
        for (int y = 3; y <= 9; y++) {
            bp.setHull(28, y, 2, HullMaterial.PLATING);
            bp.setHull(28, y, 14, HullMaterial.PLATING);
        }

        // ---- 舰艉封板与敞开式尾舵（X=4 封板，Y=2..3 Z=7..9 留给 3×2×3 推进引擎） ----
        for (int y = 2; y <= 10; y++) {
            for (int z = 4; z <= 12; z++) {
                boolean engineCutout = y >= 2 && y <= 3 && z >= 7 && z <= 9;
                if (!engineCutout) {
                    bp.setHull(4, y, z, HullMaterial.PLATING);
                }
            }
        }
        for (int z = 5; z <= 11; z++) {
            bp.setHull(4, 1, z, HullMaterial.PLATING);
            bp.setHull(4, 10, z, HullMaterial.PLATING);
        }
        for (int z = 6; z <= 10; z++) {
            bp.setHull(3, 5, z, HullMaterial.PLATING);
            bp.setHull(3, 6, z, HullMaterial.PLATING);
            bp.setHull(3, 7, z, HullMaterial.PLATING);
            bp.setHull(3, 8, z, HullMaterial.PLATING);
            bp.setHull(3, 9, z, HullMaterial.PLATING);
        }
        for (int z = 7; z <= 9; z++) {
            bp.setHull(3, 1, z, HullMaterial.PLATING);
            bp.setHull(3, 4, z, HullMaterial.PLATING);
            bp.setHull(2, 5, z, HullMaterial.PLATING);
            bp.setHull(2, 6, z, HullMaterial.PLATING);
            bp.setHull(2, 7, z, HullMaterial.PLATING);
        }
        bp.setHull(2, 4, CENTER_Z, HullMaterial.PLATING);
        bp.setHull(1, 5, CENTER_Z, HullMaterial.PLATING);
        bp.setHull(1, 6, CENTER_Z, HullMaterial.PLATING);
        bp.setHull(0, 6, CENTER_Z, HullMaterial.PLATING);

        // ---- 舰艏全景装甲窗（X=37）与下巴斜切流线鼻锥（X=37..40） ----
        for (int y = 2; y <= 6; y++) {
            for (int z = 4; z <= 12; z++) {
                bp.setHull(37, y, z, HullMaterial.PLATING);
            }
        }
        for (int z = 4; z <= 12; z++) {
            bp.setHull(37, 7, z, HullMaterial.PLATING);
            bp.setHull(37, 11, z, HullMaterial.PLATING);
        }
        for (int y = 7; y <= 11; y++) {
            bp.setHull(37, y, 3, HullMaterial.PLATING);
            bp.setHull(37, y, 13, HullMaterial.PLATING);
        }
        // X=37 Y=8..10 Z=6..10 五格宽×三格高全景舰艏装甲玻璃
        for (int y = 8; y <= 10; y++) {
            bp.setHull(37, y, 4, HullMaterial.PLATING);
            bp.setHull(37, y, 5, HullMaterial.PLATING);
            bp.setHull(37, y, 11, HullMaterial.PLATING);
            bp.setHull(37, y, 12, HullMaterial.PLATING);
            for (int z = 6; z <= 10; z++) {
                bp.setHull(37, y, z, HullMaterial.GLASS);
            }
        }
        // 舰桥左右舷大窗（X=34..36, Y=8..10, Z=3 & Z=13）
        for (int x = 34; x <= 36; x++) {
            for (int y = 8; y <= 10; y++) {
                bp.setHull(x, y, 3, HullMaterial.GLASS);
                bp.setHull(x, y, 13, HullMaterial.GLASS);
            }
        }
        // 中段制造工坊与船员生活舱外舷观景窗（X=22..24, Y=8..9, Z=1 & Z=15）
        for (int x = 22; x <= 24; x++) {
            for (int y = 8; y <= 9; y++) {
                bp.setHull(x, y, 1, HullMaterial.GLASS);
                bp.setHull(x, y, 15, HullMaterial.GLASS);
            }
        }
        // 破浪鼻锥（X=38..40，斜切下巴且不遮挡舰桥视野）
        for (int y = 3; y <= 6; y++) {
            for (int z = 5; z <= 11; z++) {
                if (y == 3 && (z == 5 || z == 11)) {
                    continue;
                }
                bp.setHull(38, y, z, HullMaterial.PLATING);
            }
        }
        for (int y = 4; y <= 6; y++) {
            for (int z = 6; z <= 10; z++) {
                bp.setHull(39, y, z, HullMaterial.PLATING);
            }
        }
        for (int z = 7; z <= 9; z++) {
            bp.setHull(40, 5, z, HullMaterial.PLATING);
        }

        // ---- 中层全船甲板（Y=6） ----
        bp.fillHull(5, 6, 4, 9, 6, 12, HullMaterial.PLATING);
        bp.fillHull(10, 6, 2, 27, 6, 14, HullMaterial.PLATING);
        bp.fillHull(28, 6, 4, 36, 6, 12, HullMaterial.PLATING);
    }

    // ------------------------------------------------------------------
    // 2. 12 间 2D 分支水密隔舱与双色观景内壁
    // ------------------------------------------------------------------

    private static List<Room> buildBranchedRoomsAndBulkheads(ShipyardBlueprintDsl bp) {
        // ---- 上层 8 间水密舱 ----
        Room bridge = bp.defineRoom("bridge", "舰桥指挥室", "upper",
                28, 36, 7, 11, 4, 12,
                HullMaterial.WHITE_PANEL, HullMaterial.GRAY_SMOOTH, 7, 9);
        Room promenade = bp.defineRoom("promenade", "中央观景主走廊", "upper",
                11, 26, 7, 10, 7, 9,
                HullMaterial.WHITE_SMOOTH, HullMaterial.GRAY_SMOOTH, 8, 8);
        Room workshop = bp.defineRoom("workshop", "左舷制造工坊", "upper",
                19, 26, 7, 10, 2, 5,
                HullMaterial.WHITE_SMOOTH, HullMaterial.GRAY_SMOOTH, 3, 4);
        Room quarters = bp.defineRoom("quarters", "右舷船员生活舱", "upper",
                19, 26, 7, 10, 11, 14,
                HullMaterial.WHITE_PANEL, HullMaterial.GRAY_SMOOTH, 12, 13);
        Room gunnery = bp.defineRoom("gunnery", "左舷军械火控舱", "upper",
                11, 17, 7, 10, 2, 5,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 3, 4);
        Room divingPrep = bp.defineRoom("diving_prep", "右舷潜水准备舱", "upper",
                15, 17, 7, 10, 11, 14,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 12, 13);
        Room airlock = bp.defineRoom("airlock", "出海气闸隔离舱", "upper",
                11, 13, 7, 10, 11, 14,
                HullMaterial.DARK_GREEN_TILE, HullMaterial.PLATING, 12, 12);
        Room electrical = bp.defineRoom("electrical", "舰艉维生配电室", "upper",
                5, 9, 7, 10, 4, 12,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 7, 9);

        // ---- 下层 4 间水密舱（同样为中厅 + 左右舷货舱分支） ----
        Room engineering = bp.defineRoom("engineering", "反应堆与轮机大厅", "lower",
                5, 15, 2, 5, 4, 12,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 7, 9);
        Room lowerHall = bp.defineRoom("lower_hall", "下层中央排水大厅", "lower",
                17, 26, 2, 5, 6, 10,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 8, 8);
        Room portCargo = bp.defineRoom("port_cargo", "左舷货舱", "lower",
                17, 26, 2, 5, 2, 4,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 3, 4);
        Room stbdCargo = bp.defineRoom("stbd_cargo", "右舷货舱", "lower",
                17, 26, 2, 5, 12, 14,
                HullMaterial.GRAY_SMOOTH, HullMaterial.PLATING, 12, 13);
        Room ballast = bp.defineRoom("ballast", "舰艏主压载水舱", "lower",
                28, 36, 2, 5, 4, 12,
                HullMaterial.DARK_GREEN_TILE, HullMaterial.PLATING, 7, 9);

        // 室内甲板涂装
        bp.paintRoomShell(bridge.spec(), null, HullMaterial.GRAY_SMOOTH, null);
        bp.paintRoomShell(promenade.spec(), null, HullMaterial.GRAY_SMOOTH, null);
        bp.paintRoomShell(workshop.spec(), null, HullMaterial.GRAY_SMOOTH, null);
        bp.paintRoomShell(quarters.spec(), null, HullMaterial.GRAY_SMOOTH, null);

        // ---- 上层横向隔舱壁 ----
        bp.buildBulkhead(27, 7, 11, 4, 12, HullMaterial.WHITE_PANEL); // 舰桥隔墙
        bp.buildBulkhead(10, 7, 10, 4, 12, HullMaterial.GRAY_SMOOTH); // 配电室隔墙
        bp.buildBulkhead(18, 7, 10, 2, 5, HullMaterial.WHITE_SMOOTH); // 左舷：工坊 ↔ 军械
        bp.buildBulkhead(18, 7, 10, 11, 14, HullMaterial.WHITE_SMOOTH); // 右舷：生活 ↔ 潜水准备
        bp.buildBulkhead(14, 7, 10, 11, 14, HullMaterial.DARK_GREEN_TILE); // 右舷：潜水准备 ↔ 独立气闸隔离舱

        // ---- 上层纵向隔舱壁（将中央主走廊与左右翼舱隔离成独立水密隔舱） ----
        bp.buildLongitudinalBulkhead(6, 11, 26, 7, 10, HullMaterial.WHITE_SMOOTH);
        bp.buildLongitudinalBulkhead(10, 11, 26, 7, 10, HullMaterial.WHITE_SMOOTH);
        // 气闸侧壁采用暗绿马赛克湿区材质，视觉一眼区分危险湿区
        bp.buildLongitudinalBulkhead(10, 11, 14, 7, 10, HullMaterial.DARK_GREEN_TILE);

        // 纵向观景内窗（工坊、生活舱、军械舱与气闸监控窗，全水密且通透极具纵深感！）
        for (int y = 8; y <= 9; y++) {
            for (int x : new int[]{20, 21, 25, 12, 16}) {
                bp.setHull(x, y, 6, HullMaterial.GLASS);
            }
            for (int x : new int[]{20, 21, 25, 12}) {
                bp.setHull(x, y, 10, HullMaterial.GLASS);
            }
            // 舰桥隔墙对称观察窗
            bp.setHull(27, y, 6, HullMaterial.GLASS);
            bp.setHull(27, y, 10, HullMaterial.GLASS);
        }

        // ---- 下层横向隔舱壁 ----
        bp.buildBulkhead(16, 2, 5, 2, 14, HullMaterial.GRAY_SMOOTH);  // 轮机 ↔ 下层货舱区
        bp.buildBulkhead(27, 2, 5, 4, 12, HullMaterial.DARK_GREEN_TILE); // 下层中厅 ↔ 舰艏主压载

        // ---- 下层纵向隔舱壁（隔离左右舷独立货舱与中央排水大厅） ----
        bp.buildLongitudinalBulkhead(5, 17, 26, 2, 5, HullMaterial.GRAY_SMOOTH);
        bp.buildLongitudinalBulkhead(11, 17, 26, 2, 5, HullMaterial.GRAY_SMOOTH);
        for (int y = 3; y <= 4; y++) {
            for (int x : new int[]{19, 20, 24}) {
                bp.setHull(x, y, 5, HullMaterial.GLASS);
                bp.setHull(x, y, 11, HullMaterial.GLASS);
            }
        }

        return List.of(
                bridge, promenade, workshop, quarters, gunnery, divingPrep, airlock, electrical,
                engineering, lowerHall, portCargo, stbdCargo, ballast
        );
    }

    // ------------------------------------------------------------------
    // 3. 主干与侧向分支水密门、独立出海气闸门、紧凑竖井梯与排水格栅
    // ------------------------------------------------------------------

    private static void buildDoorsAirlockAndShafts(ShipyardBlueprintDsl bp) {
        // ---- 上层主干水密门（中轴 Z=8） ----
        bp.placeBulkheadDoor(27, 7, CENTER_Z, Direction.EAST); // 走廊 ↔ 舰桥
        bp.placeBulkheadDoor(10, 7, CENTER_Z, Direction.EAST); // 配电室 ↔ 走廊

        // ---- 上层左右舷分支侧门（纵向墙 Z=6 & Z=10，垂直于主走廊） ----
        bp.placeBulkheadDoor(23, 7, 6, Direction.SOUTH);  // 走廊 ↔ 左舷制造工坊
        bp.placeBulkheadDoor(23, 7, 10, Direction.NORTH); // 走廊 ↔ 右舷船员生活舱
        bp.placeBulkheadDoor(14, 7, 6, Direction.SOUTH);  // 走廊 ↔ 左舷军械火控舱（居中对称门）
        bp.placeBulkheadDoor(16, 7, 10, Direction.NORTH); // 走廊 ↔ 右舷潜水准备舱（干舱）

        // ---- 独立出海气闸双门隔离系统（干舱 → 内门 → 气闸隔离舱 → 外海门/顶对接舱口） ----
        bp.placeBulkheadDoor(14, 7, 12, Direction.EAST);  // 气闸内门：潜水准备舱 ↔ 出海气闸隔离舱
        bp.placeBulkheadDoor(12, 7, 15, Direction.SOUTH); // 气闸外门：直接穿透右舷外壳直通深海！
        // 气闸顶部对接/出海竖井梯（位于气闸隔离舱内 X=11..13 Z=13，沿 X 展开，梯面朝东）
        bp.placeVerticalLadderShaft(12, 13, Direction.NORTH, 7, 10, 11);

        // ---- 下层主干与左右货舱分支水密门 ----
        bp.placeBulkheadDoor(16, 2, CENTER_Z, Direction.EAST); // 轮机 ↔ 下层排水大厅
        bp.placeBulkheadDoor(27, 2, CENTER_Z, Direction.EAST); // 下层排水大厅 ↔ 舰艏压载
        bp.placeBulkheadDoor(22, 2, 5, Direction.SOUTH);       // 下层大厅 ↔ 左舷货舱
        bp.placeBulkheadDoor(22, 2, 11, Direction.NORTH);      // 下层大厅 ↔ 右舷货舱

        // ---- 2 条上下甲板紧凑竖井梯（沿 X 展开仅占 1 格 Z 宽，完全不挡主通道） ----
        // 1) 中部主竖井（中央观景走廊北侧 Z=7 ↔ 下层中央排水大厅 Z=7）
        bp.placeVerticalLadderShaft(20, 7, Direction.NORTH, 2, 5, 6);
        // 2) 后部轮机竖井（配电室 Z=6 ↔ 反应堆轮机大厅 Z=6）
        bp.placeVerticalLadderShaft(7, 6, Direction.NORTH, 2, 5, 6);

        // ---- 2 处地板排水格栅 ----
        bp.placeDrainOutlet(32, 6, CENTER_Z); // 舰桥 → 舰艏压载
        bp.placeDrainOutlet(25, 6, CENTER_Z); // 中央走廊 → 下层主排水大厅
    }

    // ------------------------------------------------------------------
    // 4. 对称成组设备、完整供电总线与双电磁炮火控链路
    // ------------------------------------------------------------------

    private static void buildSystemsAndInteriors(ShipyardBlueprintDsl bp, List<Room> rooms) {
        Room bridge = rooms.get(0);
        Room promenade = rooms.get(1);
        Room workshop = rooms.get(2);
        Room quarters = rooms.get(3);
        Room gunnery = rooms.get(4);
        Room divingPrep = rooms.get(5);
        Room airlock = rooms.get(6);
        Room electrical = rooms.get(7);
        Room engineering = rooms.get(8);
        Room lowerHall = rooms.get(9);
        Room portCargo = rooms.get(10);
        Room stbdCargo = rooms.get(11);
        Room ballast = rooms.get(12);

        // ---- 1) 舰艉维生与配电室 (U5: X=5..9, Z=4..12) ----
        // 3 级接线盒挂在左舷墙眼平高度 Y=8（下方 Y=7 留空）
        bp.placeJunctionBox("jb_main", 5, electrical.eyeY(), electrical.portZ(), Direction.SOUTH, null);
        bp.placeJunctionBox("jb_sys", 7, electrical.eyeY(), electrical.portZ(), Direction.SOUTH, "jb_main");
        bp.placeJunctionBox("jb_aux", 9, electrical.eyeY(), electrical.portZ(), Direction.SOUTH, "jb_sys");

        // 对面右舷墙挂对称双满充蓄电池（Y=8）+ 制氧机
        bp.placeBattery(7, electrical.eyeY(), electrical.stbdZ(), Direction.NORTH, "jb_main");
        bp.placeBattery(9, electrical.eyeY(), electrical.stbdZ(), Direction.NORTH, "jb_main");
        bp.placeOxygenGenerator(5, electrical.floorY(), electrical.stbdZ(), "jb_sys");
        electrical.placeVent(8, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF4DE, 165, "jb_main", 6, 8)
                .placeEmergencyLightAt(9, 9, CENTER_Z, Direction.EAST);

        // ---- 2) 左舷军械与火控舱 (U3P: X=11..17, Z=2..5) + 外部双 5×5 电磁炮（100% 镜像对称） ----
        bp.placeSupercapacitor("cap_dorsal", 12, gunnery.floorY(), gunnery.portZ(), Direction.SOUTH, "jb_aux");
        bp.placeSupercapacitor("cap_ventral", 16, gunnery.floorY(), gunnery.portZ(), Direction.SOUTH, "jb_aux");
        bp.placeCoilgunLoader("loader_dorsal", 12, gunnery.floorY(), gunnery.stbdZ());
        bp.placeCoilgunLoader("loader_ventral", 16, gunnery.floorY(), gunnery.stbdZ());

        // 艇背与艇腹双电磁炮
        bp.placeCoilgun("gun_dorsal", 18, 12, CENTER_Z, Direction.EAST, Direction.UP,
                "loader_dorsal", List.of("cap_dorsal", "cap_ventral"));
        bp.placeCoilgun("gun_ventral", 21, 0, CENTER_Z, Direction.EAST, Direction.DOWN,
                "loader_ventral", List.of("cap_dorsal", "cap_ventral"));

        gunnery.placeVent(14, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light_l02", 0xD2F6FA, 165, "jb_sys", 12, 16)
                .placeEmergencyLightAt(14, 9, 5, Direction.SOUTH);

        // ---- 3) 舰桥指挥室 (U1: X=28..36, Z=4..12, 高顶 Y=7..11) ----
        bp.placeNavigationTerminal(31, bridge.floorY(), bridge.portZ(), Direction.SOUTH, "jb_main");
        bridge.placeWallCabinetRow(WallSide.STBD, CabinetStyle.WINDOWED, 30, 32);
        bp.placePeriscopeStation(35, bridge.floorY(), 6, Direction.EAST, "gun_dorsal");
        bp.placePeriscopeStation(35, bridge.floorY(), 10, Direction.EAST, "gun_ventral");
        bridge.placeVent(33, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light_l01", 0xFFF6DE, 175, "jb_sys", 30, 34)
                .placeEmergencyLightAt(28, 9, CENTER_Z, Direction.WEST);

        // ---- 4) 中央观景主走廊 (U-CORR: X=11..26, Z=7..9) ----
        promenade.placeVent(22, WallSide.STBD)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF4DC, 165, "jb_sys", 13, 18, 23, 26)
                .placeEmergencyLightAt(26, 9, CENTER_Z, Direction.EAST)
                .placeEmergencyLightAt(11, 9, CENTER_Z, Direction.WEST);

        // ---- 5) 左舷制造工坊 (U2P: X=19..26, Z=2..5) ----
        bp.placeFabricator(21, workshop.floorY(), workshop.portZ(), Direction.SOUTH, "jb_sys");
        bp.placeDeconstructor(26, workshop.floorY(), workshop.portZ(), Direction.SOUTH, "jb_sys");
        workshop.placeWallCabinetRow(WallSide.STBD, CabinetStyle.STEEL, 19, 26);
        workshop.placeVent(23, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF4DE, 165, "jb_sys", 21, 25);

        // ---- 6) 右舷船员生活舱 (U2S: X=19..26, Z=11..14) ----
        bp.placeBed(20, quarters.floorY(), quarters.stbdZ(), "minecraft:blue_bed", Direction.EAST);
        bp.placeBed(25, quarters.floorY(), quarters.stbdZ(), "minecraft:blue_bed", Direction.EAST);
        quarters.placeWallCabinetRow(WallSide.PORT, CabinetStyle.WINDOWED, 19, 26);
        quarters.placeVent(23, WallSide.STBD)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF4DE, 165, "jb_sys", 21, 25);

        // ---- 7) 右舷潜水准备舱（干舱 U3S: X=15..17, Z=11..14） ----
        divingPrep.placeWallCabinetRow(WallSide.STBD, CabinetStyle.DIVING_LOCKER, 15, 16, 17);
        divingPrep.placeWallCabinetRow(WallSide.PORT, CabinetStyle.STEEL, 15);
        divingPrep.placeVent(17, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light_l02", 0xD2F4F2, 165, "jb_sys", 16)
                .placeEmergencyLightAt(15, 9, 12, Direction.WEST);

        // ---- 8) 独立出海气闸隔离舱（湿舱 U4: X=11..13, Z=11..14） ----
        bp.placeSmallPump(11, airlock.floorY(), airlock.stbdZ(), Direction.NORTH, "jb_aux");
        airlock.placeVent(13, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light_l02", 0xAEF4F0, 175, "jb_sys", 12)
                .placeEmergencyLightAt(12, 9, 14, Direction.SOUTH); // 紧邻外海出海门正上方门楣

        // ---- 9) 反应堆与轮机大厅 (L1: X=5..15，宽体大厅中轴 + 左右翼对称补光消除暗角) ----
        bp.placeEngine(5, engineering.floorY(), CENTER_Z, Direction.EAST, "jb_main");
        // 核反应堆置于中段左翼开阔区（X=12..14, Z=2..3），四周留足检修通道
        bp.placeReactor(13, engineering.floorY(), 3, Direction.SOUTH, "jb_main");
        bp.placeSmallPump(11, engineering.floorY(), 14, Direction.NORTH, "jb_aux");
        bp.placeCabinet(13, engineering.floorY(), 14, CabinetStyle.STEEL, Direction.NORTH);
        bp.placeCabinet(14, engineering.floorY(), 14, CabinetStyle.STEEL, Direction.NORTH);
        engineering.placeVent(12, WallSide.STBD)
                .placeCeilingLights("barotrauma:fluorescent_light_l01", 0xFFF2D8, 200, "jb_aux", 7, 11, 14)
                .placeEmergencyLightAt(15, 4, CENTER_Z, Direction.EAST);
        // 左右宽翼对称辅灯（反应堆检修区 Z=4 与右舷工具区 Z=12）
        for (int lx : new int[]{11, 14}) {
            bp.placeLight(lx, engineering.ceilY(), 4, "barotrauma:fluorescent_light", Direction.UP, 0xFFF2D8, 185, "jb_aux");
            bp.placeLight(lx, engineering.ceilY(), 12, "barotrauma:fluorescent_light", Direction.UP, 0xFFF2D8, 185, "jb_aux");
        }

        // ---- 10) 下层中央排水大厅 (L2C: X=17..26, Z=6..10) ----
        bp.placeDrainPump(25, lowerHall.floorY(), lowerHall.portZ(), "jb_aux");
        lowerHall.placeVent(23, WallSide.STBD)
                .placeCeilingLights("barotrauma:fluorescent_light_l01", 0xFFF6E2, 200, "jb_aux", 18, 22, 26);

        // ---- 11) 左舷与右舷独立货舱 (L2P & L2S: 镜像对称 8 座货箱架 = 32 货箱位) ----
        portCargo.placeWallCabinetRow(WallSide.PORT, CabinetStyle.WINDOWED, 18, 25);
        portCargo.placeWallCabinetRow(WallSide.PORT, CabinetStyle.CRATE_SHELF, 19, 20, 23, 24);
        portCargo.placeVent(22, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF6E2, 190, "jb_aux", 19, 22, 25);

        stbdCargo.placeWallCabinetRow(WallSide.STBD, CabinetStyle.WINDOWED, 18, 25);
        stbdCargo.placeWallCabinetRow(WallSide.STBD, CabinetStyle.CRATE_SHELF, 19, 20, 23, 24);
        stbdCargo.placeVent(22, WallSide.STBD)
                .placeCeilingLights("barotrauma:fluorescent_light", 0xFFF6E2, 190, "jb_aux", 19, 22, 25);

        // ---- 12) 舰艏主压载水舱 (L3: X=28..36, Z=4..12，中轴 + 两侧对称布灯) ----
        bp.placeBallastPump(32, ballast.floorY(), ballast.portZ(), Direction.SOUTH, "jb_aux");
        ballast.placeVent(34, WallSide.PORT)
                .placeCeilingLights("barotrauma:fluorescent_light_l02", 0xDCF4FF, 195, "jb_aux", 30, 33, 35)
                .placeEmergencyLightAt(28, 4, CENTER_Z, Direction.WEST);
        bp.placeLight(33, ballast.ceilY(), 5, "barotrauma:fluorescent_light", Direction.UP, 0xDCF4FF, 180, "jb_aux");
        bp.placeLight(33, ballast.ceilY(), 11, "barotrauma:fluorescent_light", Direction.UP, 0xDCF4FF, 180, "jb_aux");
    }
}
