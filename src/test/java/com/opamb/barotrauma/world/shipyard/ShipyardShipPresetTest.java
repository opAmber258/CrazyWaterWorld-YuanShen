package com.opamb.barotrauma.world.shipyard;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 每船独立出厂状态预设（燃料、电力、自动补连线、弹药与仓库配给）单元测试。
 */
class ShipyardShipPresetTest {

    @Test
    void presetRoundTripsThroughJsonFile(@TempDir Path tempDir) {
        ShipyardShipPreset original = ShipyardShipPreset.tritonCruiser();
        assertTrue(ShipyardShipPreset.writeToDir(tempDir, original));

        ShipyardShipPreset loaded = ShipyardShipPreset.readFromDir(tempDir);
        assertNotNull(loaded);
        assertEquals(original.profile(), loaded.profile());
        assertEquals(original.fuelRodId(), loaded.fuelRodId());
        assertEquals(original.fuelRodCount(), loaded.fuelRodCount());
        assertEquals(original.cratesPerShelf(), loaded.cratesPerShelf());
        assertEquals(original.cabinetPacks().size(), loaded.cabinetPacks().size());
        assertEquals("barotrauma:welding_fuel_tank",
                loaded.cabinetPacks().get(0).items().get(0).containedItemId());
    }

    @Test
    void tritonCruiserPresetStocksDivingSuitsCratesCabinetsAndPreservesWiring() {
        CompoundTag tag = ShipyardDefaultSubmarineBuilder.buildTag();
        ShipyardShipPreset preset = ShipyardShipPreset.tritonCruiser();

        ShipyardShipPresetService.ApplySummary summary =
                ShipyardShipPresetService.applyToStructureTag(tag, null, preset, false);

        assertEquals(0, summary.powerLinksAdded(), "崔顿号本身已全预接线，不应破坏或重复新增");
        assertEquals(3, summary.divingLockersStocked(), "3 座潜水服柜应全部预装带氧潜水服");
        assertEquals(16, summary.cratesStocked(), "8 座货箱架 × 每架 2 箱 = 16 个补给箱");
        assertTrue(summary.cabinetsStocked() >= 10, "全船钢柜与带窗钢柜应全部分区配给物资");

        Map<BlockPos, ShipyardBlueprintVerifier.ParsedCell> grid = ShipyardBlueprintVerifier.parseGrid(tag);
        int divingWithTank = 0;
        int weldingWithFuel = 0;
        for (ShipyardBlueprintVerifier.ParsedCell cell : grid.values()) {
            if (cell.nbt() == null) {
                continue;
            }
            if ("barotrauma:diving_suit_locker".equals(cell.id()) && "0".equals(cell.props().get("part"))) {
                ListTag items = cell.nbt().getList("Items", Tag.TAG_COMPOUND);
                assertEquals(1, items.size());
                CompoundTag suit = items.getCompound(0);
                assertEquals("barotrauma:diving_suit", suit.getString("id"));
                assertEquals("barotrauma:oxygen_tank",
                        suit.getCompound("tag").getCompound("ContainedItem").getString("id"));
                divingWithTank++;
            }
            if ("barotrauma:medium_steel_cabinet".equals(cell.id())
                    || "barotrauma:medium_windowed_steel_cabinet".equals(cell.id())) {
                ListTag items = cell.nbt().getList("Items", Tag.TAG_COMPOUND);
                for (int i = 0; i < items.size(); i++) {
                    CompoundTag it = items.getCompound(i);
                    if ("barotrauma:welding_tool".equals(it.getString("id"))
                            && "barotrauma:welding_fuel_tank".equals(
                            it.getCompound("tag").getCompound("ContainedItem").getString("id"))) {
                        weldingWithFuel++;
                    }
                }
            }
        }
        assertEquals(3, divingWithTank);
        assertTrue(weldingWithFuel >= 2, "损管包内的焊枪应预装焊枪燃料罐");
    }

    @Test
    void bareBuiltinSubmarineReceivesPerShipFuelAutoWiringAndPower() {
        CompoundTag scoutTag = ShipyardBuiltins.buildSubmarineTag(13, 6, 7);
        ShipyardShipPreset scoutPreset = ShipyardShipPreset.defaultForShip("sample_scout_minnow", "侦察", Map.of());
        ShipyardShipPresetService.ApplySummary scoutSummary =
                ShipyardShipPresetService.applyToStructureTag(scoutTag, new BlockPos(100, 64, 200), scoutPreset, false);

        assertEquals(1, scoutSummary.fuelRodsLoaded(), "侦察艇默认预装 1 根铀燃料棒");
        assertTrue(scoutSummary.powerLinksAdded() >= 4, "未接线模板船应自动为声纳/堆/引擎/泵补齐 PowerBox");

        CompoundTag gunboatTag = ShipyardBuiltins.buildSubmarineTag(23, 8, 9);
        ShipyardShipPreset gunboatPreset = ShipyardShipPreset.defaultForShip("sample_gunboat_orca", "战斗", Map.of());
        ShipyardShipPresetService.ApplySummary gunboatSummary =
                ShipyardShipPresetService.applyToStructureTag(gunboatTag, new BlockPos(0, 64, 0), gunboatPreset, false);

        assertEquals(3, gunboatSummary.fuelRodsLoaded(), "战斗炮艇默认预装 3 根铀燃料棒");

        // 保护已有内容：再次应用 preserveExistingItems=true 不应重复覆写已装燃料
        ShipyardShipPresetService.ApplySummary secondPass =
                ShipyardShipPresetService.applyToStructureTag(gunboatTag, new BlockPos(0, 64, 0), gunboatPreset, false);
        assertEquals(0, secondPass.fuelRodsLoaded(), "保护模式不应重复覆写已有燃料槽");

        // 覆盖模式：overwriteExisting=true 可按新预设强制刷新燃料数
        ShipyardShipPresetService.ApplySummary forced =
                ShipyardShipPresetService.applyToStructureTag(gunboatTag, new BlockPos(0, 64, 0),
                        ShipyardShipPreset.minimal(), true);
        assertEquals(1, forced.fuelRodsLoaded(), "覆盖模式应按 minimal 预设刷新为 1 根燃料棒");
    }

    @Test
    void emptyRodsDoNotCountAsFuelOrGetOverwrittenWhenPreservingSupplies() {
        var ship = ShipyardBuiltins.buildSubmarineTag(13, 6, 7);
        var preset = ShipyardShipPreset.scout();
        ShipyardShipPresetService.applyToStructureTag(ship, BlockPos.ZERO, preset, false);
        var reactor = ship.getList("blocks", Tag.TAG_COMPOUND).stream()
                .map(block -> ((CompoundTag) block).getCompound("nbt"))
                .filter(tag -> tag.contains("ReactorState")).findFirst().orElseThrow();
        reactor.getList("Items", Tag.TAG_COMPOUND).getCompound(0).putString("id", "barotrauma:empty_fuel_rod");
        var refill = ShipyardShipPresetService.applyToStructureTag(ship, BlockPos.ZERO, preset, false);
        assertEquals(1, refill.fuelRodsLoaded());
        var slots = reactor.getList("Items", Tag.TAG_COMPOUND);
        assertEquals("barotrauma:empty_fuel_rod", slots.getCompound(0).getString("id"));
        assertEquals("barotrauma:uranium_fuel_rod", slots.getCompound(1).getString("id"));
        assertEquals(1, slots.getCompound(1).getByte("Slot"));
        assertEquals(0, ShipyardShipPresetService.applyToStructureTag(ship, BlockPos.ZERO, preset, false).fuelRodsLoaded());
    }

    @Test
    void emptyRodPresetCannotSupplyFuel() {
        var ship = ShipyardBuiltins.buildSubmarineTag(13, 6, 7);
        var preset = ShipyardShipPreset.fromJson("""
                {"reactor":{"fuelRodId":"barotrauma:empty_fuel_rod","fuelRodCount":2}}
                """);
        assertEquals(0, ShipyardShipPresetService.applyToStructureTag(ship, BlockPos.ZERO, preset, true).fuelRodsLoaded());
    }

    @Test
    void autoWiringNeverCreatesCycleWithExistingDownstreamJunctionBox() {
        // R(0,2,0) 无上级，A(5,2,0) 已手工连向 B(6,2,0)，B(6,2,0) 无上级；
        // 补线后必须保留 A->B 并让 B 连向已连通根的 R，不得生成 B->A 环路。
        CompoundTag tag = new CompoundTag();
        ListTag size = new ListTag();
        size.add(net.minecraft.nbt.IntTag.valueOf(10));
        size.add(net.minecraft.nbt.IntTag.valueOf(6));
        size.add(net.minecraft.nbt.IntTag.valueOf(6));
        tag.put("size", size);

        ListTag palette = new ListTag();
        CompoundTag jbEntry = new CompoundTag();
        jbEntry.putString("Name", "barotrauma:junction_box");
        palette.add(jbEntry);
        tag.put("palette", palette);

        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos posR = new BlockPos(0, 2, 0);
        BlockPos posA = new BlockPos(5, 2, 0);
        BlockPos posB = new BlockPos(6, 2, 0);

        ListTag blocks = new ListTag();
        blocks.add(makeBlockTag(posR, 0, null));
        CompoundTag nbtA = new CompoundTag();
        nbtA.putString("id", "barotrauma:junction_box");
        nbtA.putLong("PowerBox", origin.offset(posB).asLong());
        blocks.add(makeBlockTag(posA, 0, nbtA));
        blocks.add(makeBlockTag(posB, 0, null));
        tag.put("blocks", blocks);

        ShipyardShipPresetService.applyToStructureTag(tag, origin, ShipyardShipPreset.minimal(), false);

        Map<BlockPos, ShipyardBlueprintVerifier.ParsedCell> grid = ShipyardBlueprintVerifier.parseGrid(tag);
        BlockPos parentA = BlockPos.of(grid.get(posA).nbt().getLong("PowerBox")).subtract(origin);
        BlockPos parentB = BlockPos.of(grid.get(posB).nbt().getLong("PowerBox")).subtract(origin);
        assertEquals(posB, parentA, "已有手工连线 A->B 必须保留");
        assertEquals(posR, parentB, "B 必须连向已确认连通根节点的 R，不得反向连向 A 成环");
        assertFalse(grid.get(posR).nbt().contains("PowerBox", Tag.TAG_LONG), "主根 R 不应生成上级指针");
    }

    private static CompoundTag makeBlockTag(BlockPos pos, int state, CompoundTag nbt) {
        CompoundTag b = new CompoundTag();
        ListTag p = new ListTag();
        p.add(net.minecraft.nbt.IntTag.valueOf(pos.getX()));
        p.add(net.minecraft.nbt.IntTag.valueOf(pos.getY()));
        p.add(net.minecraft.nbt.IntTag.valueOf(pos.getZ()));
        b.put("pos", p);
        b.putInt("state", state);
        if (nbt != null) {
            b.put("nbt", nbt);
        }
        return b;
    }
}
