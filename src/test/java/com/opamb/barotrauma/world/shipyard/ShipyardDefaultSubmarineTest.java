package com.opamb.barotrauma.world.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 旗舰默认潜艇「崔顿号 (Triton Mk.II)」全维度自动化验收与造船工具链测试。
 */
class ShipyardDefaultSubmarineTest {

    @Test
    void tritonPassesFullGeometryWalkabilitySimulationAndHygieneAudit() throws Exception {
        ShipyardBlueprintDsl dsl = ShipyardDefaultSubmarineBuilder.buildBlueprint();
        ShipyardBlueprintVerifier.Report report = ShipyardBlueprintVerifier.verify(
                ShipyardDefaultSubmarineBuilder.ID,
                ShipyardDefaultSubmarineBuilder.NAME,
                dsl,
                ShipyardDefaultSubmarineBuilder.WALK_START
        );

        // 导出供 tools/shipyard_blueprint_render.py 渲染多视角蓝图 PNG
        Path jsonOut = Path.of("build/shipyard-preview/sample_default_triton.json");
        ShipyardBlueprintVerifier.exportInspectionJson(report, dsl, jsonOut);
        assertTrue(Files.isRegularFile(jsonOut), "应生成蓝图可视化 JSON");

        assertTrue(report.passed(), () -> "崔顿号验收发现违规项: " + report.violations());
        assertEquals(13, report.compartmentCount(), "应有 13 间独立水密隔舱（上 8 下 5）");
        assertEquals(13, report.reachableCompartmentCount(), "全部 13 间水密舱室必须可步行/爬梯到达");
        assertEquals(0, report.openPocketCount(), "不应存在内部泄漏空腔");
        assertEquals(0, report.disconnectedCount(), "不应存在孤立船体方块");
        assertTrue(report.ballastRatio() >= 0.10D && report.ballastRatio() <= 0.24D,
                () -> "压载容积占比应在 10%..24%，实际=" + report.ballastRatio());
        assertTrue(report.unreachableDevices().isEmpty(),
                () -> "存在不可交互设备: " + report.unreachableDevices());
        assertEquals(0, report.unpoweredConsumerCount(), "真实电网仿真中所有用电器均须正常通电");
        assertTrue(report.simVoltage() >= 0.95D, () -> "电网稳态电压不足: " + report.simVoltage());
        assertTrue(report.minCompartmentOxygenPct() >= 95.0D,
                () -> "最低舱室含氧量不足: " + report.minCompartmentOxygenPct());

        // 专项校验：独立出海气闸隔离舱必须为独立小体积水密舱，且配备专用气闸泵与外海出海门
        var airlockComp = report.geometry().compartments().stream()
                .filter(c -> c.cells().contains(ShipyardDefaultSubmarineBuilder.AIRLOCK_INTERIOR_SAMPLE))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到独立出海气闸水密隔舱"));
        assertTrue(airlockComp.volume() <= 64,
                () -> "出海气闸隔离舱应为紧凑独立隔间，实际体积=" + airlockComp.volume());
        assertFalse(airlockComp.cells().contains(new BlockPos(12, 7, ShipyardDefaultSubmarineBuilder.CENTER_Z)),
                "出海气闸必须与中央主走廊水密隔离，不得连通");
        assertEquals("barotrauma:bulkhead_door",
                report.grid().get(new BlockPos(12, 7, 15)).id(),
                "出海气闸应在外壳上配备直通大海的外门");
        assertEquals("barotrauma:bulkhead_door",
                report.grid().get(new BlockPos(14, 7, 12)).id(),
                "出海气闸应经独立内门连接潜水准备舱");
    }

    @Test
    void tritonWiringRebasesCleanlyToArbitraryPlotOrigin() {
        CompoundTag tag = ShipyardDefaultSubmarineBuilder.buildTag();
        assertArrayEquals(new int[]{0, ShipyardDefaultSubmarineBuilder.ORIGIN_Y, 0},
                tag.getIntArray("BaroOrigin"));

        BlockPos targetOrigin = new BlockPos(120, 64, -80);
        int[] src = tag.getIntArray("BaroOrigin");
        ShipyardStructureIO.rebaseBlockEntityTags(tag,
                targetOrigin.getX() - src[0], targetOrigin.getY() - src[1], targetOrigin.getZ() - src[2]);

        Map<BlockPos, ShipyardBlueprintVerifier.ParsedCell> grid = ShipyardBlueprintVerifier.parseGrid(tag);
        int checkedPowerBoxes = 0;
        int checkedTurrets = 0;
        int checkedPeriscopes = 0;

        for (Map.Entry<BlockPos, ShipyardBlueprintVerifier.ParsedCell> e : grid.entrySet()) {
            CompoundTag nbt = e.getValue().nbt();
            if (nbt == null) {
                continue;
            }
            if (nbt.contains("PowerBox", Tag.TAG_LONG)) {
                BlockPos worldBox = BlockPos.of(nbt.getLong("PowerBox"));
                BlockPos localBox = worldBox.subtract(targetOrigin);
                ShipyardBlueprintVerifier.ParsedCell target = grid.get(localBox);
                assertNotNull(target, "重定基后 PowerBox 指向空位: " + localBox + " (from " + e.getValue().id() + ")");
                assertEquals("barotrauma:junction_box", target.id(),
                        "重定基后 PowerBox 必须指向 junction_box: " + localBox);
                checkedPowerBoxes++;
            }
            if ("barotrauma:coilgun".equals(e.getValue().id()) && "0".equals(e.getValue().props().get("part"))) {
                BlockPos loader = e.getKey().offset(BlockPos.of(nbt.getLong("LoaderOffset")));
                assertEquals("barotrauma:coilgun_loader", grid.get(loader).id());
                long[] caps = nbt.getLongArray("PowerOffsets");
                assertEquals(2, caps.length);
                for (long off : caps) {
                    assertEquals("barotrauma:supercapacitor", grid.get(e.getKey().offset(BlockPos.of(off))).id());
                }
                checkedTurrets++;
            }
            if ("barotrauma:periscope".equals(e.getValue().id())) {
                BlockPos turret = e.getKey().offset(BlockPos.of(nbt.getLong("TurretOffset")));
                assertEquals("barotrauma:coilgun", grid.get(turret).id());
                checkedPeriscopes++;
            }
        }
        assertTrue(checkedPowerBoxes >= 25, "预接线设备数量过少: " + checkedPowerBoxes);
        assertEquals(2, checkedTurrets, "应包含背/腹 2 门完整绑定电磁炮");
        assertEquals(2, checkedPeriscopes, "应包含 2 台完整绑定潜望镜");
    }

    @Test
    void dslRejectsBannedPlaceholdersFloorJunctionBoxCorridorIntrusionAndSupercapClip() {
        ShipyardBlueprintDsl bp = new ShipyardBlueprintDsl(10, 8, 10, 64);
        bp.fillHull(0, 1, 0, 9, 1, 9, ShipyardBlueprintDsl.HullMaterial.PLATING);
        bp.fillHull(0, 2, 1, 9, 5, 1, ShipyardBlueprintDsl.HullMaterial.PLATING);
        bp.defineRoom("test", "测试舱", "upper", 1, 8, 2, 5, 2, 8,
                ShipyardBlueprintDsl.HullMaterial.GRAY_SMOOTH, ShipyardBlueprintDsl.HullMaterial.PLATING, 5, 5);

        // 1) 接线盒不可贴地
        assertThrows(IllegalStateException.class,
                () -> bp.placeJunctionBox("jb_bad", 3, 2, 2, Direction.SOUTH, null));
        // 合法眼平高度接线盒
        bp.placeJunctionBox("jb_ok", 3, 3, 2, Direction.SOUTH, null);

        // 2) 设备不可侵入主走廊 Z=5
        assertThrows(IllegalStateException.class,
                () -> bp.placeOxygenGenerator(4, 2, 5, "jb_ok"));

        // 3) 超级电容器左右相邻 1 格内不可放其他设备（1.5w 防穿模）
        bp.placeSupercapacitor("cap_1", 5, 2, 2, Direction.SOUTH, "jb_ok");
        assertThrows(IllegalStateException.class,
                () -> bp.placeSupercapacitor("cap_2", 6, 2, 2, Direction.SOUTH, "jb_ok"));

        // 4) 禁止放置未完成模型的占位方块
        assertThrows(IllegalArgumentException.class,
                () -> bp.setStructuralBlock(2, 2, 2, "barotrauma:diving_suit_station", Map.of()));
    }

    @Test
    void legacyPaletteMigrationConvertsRemovedShipCoreToSonar() {
        CompoundTag tag = new CompoundTag();
        ListTag palette = new ListTag();
        CompoundTag oldCore = new CompoundTag();
        oldCore.putString("Name", "barotrauma:ship_core");
        palette.add(oldCore);
        tag.put("palette", palette);

        ShipyardStructureIO.migrateLegacyPalette(tag);
        assertEquals("barotrauma:sonar", tag.getList("palette", Tag.TAG_COMPOUND).getCompound(0).getString("Name"));
    }

    @Test
    void verifierRejectsDamagedReactorAndMissingOxygenGenerator() {
        ShipyardBlueprintDsl dsl = ShipyardDefaultSubmarineBuilder.buildBlueprint();

        // 负例 1：把反应堆 Condition 改为 0，仿真不得再上报 3500 kW 额定出力
        CompoundTag brokenReactorTag = dsl.toTag();
        ListTag blocks1 = brokenReactorTag.getList("blocks", Tag.TAG_COMPOUND);
        boolean patchedReactor = false;
        for (int i = 0; i < blocks1.size(); i++) {
            CompoundTag b = blocks1.getCompound(i);
            if (b.contains("nbt", Tag.TAG_COMPOUND)
                    && "barotrauma:reactor".equals(b.getCompound("nbt").getString("id"))) {
                b.getCompound("nbt").putDouble("Condition", 0.0D);
                patchedReactor = true;
            }
        }
        assertTrue(patchedReactor);
        ShipyardBlueprintVerifier.Report brokenReactorReport = ShipyardBlueprintVerifier.verify(
                ShipyardDefaultSubmarineBuilder.ID, ShipyardDefaultSubmarineBuilder.NAME,
                dsl, brokenReactorTag, ShipyardDefaultSubmarineBuilder.WALK_START);
        assertFalse(brokenReactorReport.passed(), "损坏反应堆（Condition=0）必须验收失败");
        assertTrue(brokenReactorReport.simVoltage() < 0.95D,
                () -> "损坏反应堆应上报零出力导致电压不足，实际=" + brokenReactorReport.simVoltage());

        // 负例 2：移除唯一制氧机，低氧起步后应无法恢复到 95% 门槛
        CompoundTag noOxygenTag = dsl.toTag();
        ListTag blocks2 = noOxygenTag.getList("blocks", Tag.TAG_COMPOUND);
        int removedO2 = 0;
        for (int i = blocks2.size() - 1; i >= 0; i--) {
            CompoundTag b = blocks2.getCompound(i);
            if (b.contains("nbt", Tag.TAG_COMPOUND)
                    && "barotrauma:oxygen_generator".equals(b.getCompound("nbt").getString("id"))) {
                blocks2.remove(i);
                removedO2++;
            }
        }
        assertEquals(1, removedO2);
        ShipyardBlueprintVerifier.Report noO2Report = ShipyardBlueprintVerifier.verify(
                ShipyardDefaultSubmarineBuilder.ID, ShipyardDefaultSubmarineBuilder.NAME,
                dsl, noOxygenTag, ShipyardDefaultSubmarineBuilder.WALK_START);
        assertFalse(noO2Report.passed(), "缺少制氧机时维生验收必须失败");
        assertTrue(noO2Report.minCompartmentOxygenPct() < 95.0D,
                () -> "无制氧机时最低含氧量不应通过 95% 门槛，实际=" + noO2Report.minCompartmentOxygenPct());
    }
}
