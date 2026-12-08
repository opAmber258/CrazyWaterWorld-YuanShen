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
}
