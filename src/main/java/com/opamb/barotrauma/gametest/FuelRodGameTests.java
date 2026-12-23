package com.opamb.barotrauma.gametest;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.DeconstructorBlockEntity;
import com.opamb.barotrauma.blockentity.FabricatorBlockEntity;
import com.opamb.barotrauma.blockentity.ReactorBlockEntity;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.EquipmentData;
import com.opamb.barotrauma.equipment.EquipmentItems;
import com.opamb.barotrauma.equipment.EquipmentSlotType;
import com.opamb.barotrauma.fabricator.FabricatorData;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.bridge.CarriedRadiation;
import com.opamb.barotrauma.reactor.ReactorFuel;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.world.shipyard.ShipyardSavedData;
import com.opamb.barotrauma.world.shipyard.ShipyardShipPresetService;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FuelRodGameTests {
    private FuelRodGameTests() {}

    @GameTest(batch = "fuel_rods", template = "empty_16x8x16")
    public static void fuelRodMachineInputs(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(4, 2, 4));
        var machine = new FabricatorBlockEntity(pos, ModBlocks.FABRICATOR.get().defaultBlockState());
        var catalog = FabricatorData.catalog();
        var shell = catalog.recipe("empty_fuel_rod");
        machine.setItem(0, new ItemStack(ModItems.STEEL.get()));
        machine.setItem(1, new ItemStack(ModItems.LEAD.get()));
        helper.assertTrue(machine.countAvailable(null, shell) == 1, "One lead is insufficient");
        machine.setItem(1, new ItemStack(ModItems.LEAD.get(), 2));
        helper.assertTrue(machine.countAvailable(null, shell) == 0, "Two lead and steel make an empty rod");
        var empty = FabricatorData.result(shell);
        helper.assertTrue(empty.is(ModItems.EMPTY_FUEL_ROD.get()), "Empty rod output");
        var recycler = new DeconstructorBlockEntity(pos, ModBlocks.DECONSTRUCTOR.get().defaultBlockState());
        recycler.setItem(0, empty.copy());
        var recycling = recycler.recipeForInput();
        helper.assertTrue(recycling != null && recycling == catalog.deconstruct(shell.outputId()),
                "Deconstructor recognizes an empty rod");
        machine.setItem(0, empty);
        for (String material : java.util.List.of("uranium", "thorium", "fulgurium")) {
            machine.setItem(1, new ItemStack(FabricatorData.item("barotrauma:" + material)));
            var fill = catalog.recipe(material + "_fuel_rod#empty");
            helper.assertTrue(machine.countAvailable(null, fill) == 0, "Fill with " + material);
            var rod = FabricatorData.result(fill);
            helper.assertTrue(ReactorFuel.isFuel(rod) && ReactorFuel.conditionPercent(rod) == 100,
                    "Filling must produce a full rod");
        }
        machine.setItem(0, new ItemStack(ModItems.THORIUM.get()));
        machine.setItem(1, new ItemStack(ModItems.FULGURIUM.get()));
        var volatileFill = catalog.recipe("volatile_fulgurium_fuel_rod#empty");
        helper.assertTrue(machine.countAvailable(null, volatileFill) == 1,
                "Thorium and fulgurium alone must not make a volatile rod");
        machine.setItem(2, empty.copy());
        helper.assertTrue(machine.countAvailable(null, volatileFill) == 0
                && FabricatorData.result(volatileFill).is(ModItems.VOLATILE_FULGURIUM_FUEL_ROD.get()),
                "Fill an empty rod with thorium and fulgurium");
        helper.succeed();
    }

    @GameTest(batch = "fuel_rods", template = "empty_16x8x16")
    public static void shipyardCapturesOnlyUsableFuel(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(3, 2, 3));
        var level = helper.getLevel();
        level.setBlock(pos, ModBlocks.REACTOR.get().defaultBlockState(), 2);
        var reactor = (ReactorBlockEntity) level.getBlockEntity(pos);
        var plot = new ShipyardSavedData().allocate(UUID.randomUUID());
        plot.minX = plot.maxX = pos.getX();
        plot.minZ = plot.maxZ = pos.getZ();
        plot.maxY = pos.getY();
        reactor.setItem(0, new ItemStack(ModItems.THORIUM_FUEL_ROD.get()));
        reactor.setItem(1, new ItemStack(ModItems.EMPTY_FUEL_ROD.get()));
        var mixed = ShipyardShipPresetService.captureFromPlotInWorld(level, plot, "mixed");
        helper.assertTrue(mixed.fuelRodCount() == 1 && mixed.fuelRodId().equals("barotrauma:thorium_fuel_rod"),
                "A spent rod must not replace the captured fuel type or increase its count");
        reactor.setItem(0, ItemStack.EMPTY);
        var empty = ShipyardShipPresetService.captureFromPlotInWorld(level, plot, "empty");
        helper.assertTrue(empty.fuelRodCount() == 2 && empty.fuelRodId().equals("barotrauma:uranium_fuel_rod"),
                "With only empty rods, keep the default two uranium rods");
        helper.succeed();
    }

    @GameTest(batch = "fuel_rods", template = "empty_16x8x16")
    public static void allRodsLeaveEmptyShells(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(3, 2, 3));
        var block = ModBlocks.REACTOR.get().defaultBlockState();
        var reactor = new ReactorBlockEntity(pos, block);
        var rods = java.util.List.of(ModItems.URANIUM_FUEL_ROD, ModItems.THORIUM_FUEL_ROD,
                ModItems.FULGURIUM_FUEL_ROD, ModItems.VOLATILE_FULGURIUM_FUEL_ROD);
        for (int i = 0; i < rods.size(); i++) {
            var rod = new ItemStack(rods.get(i).get());
            rod.setDamageValue(rod.getMaxDamage() - 1);
            reactor.setItem(i, rod);
        }
        helper.assertTrue(reactor.availableFuel() == 480, "All four rods still have fuel");
        reactor.state().setPowerOn(true);
        reactor.state().setAutoTemp(false);
        reactor.state().setTargetFission(50);
        // 将四格都推进到最后一点消耗前，走正常服务端 tick，无需长时间等待。
        var tag = reactor.saveWithoutMetadata();
        var carry = tag.getList("ReactorBurn", Tag.TAG_DOUBLE);
        for (int i = 0; i < rods.size(); i++) {
            carry.set(i, DoubleTag.valueOf(0.999999));
        }
        reactor.load(tag);
        ReactorBlockEntity.serverTick(helper.getLevel(), pos, block, reactor);
        helper.assertTrue(reactor.availableFuel() == 0, "Empty rods cannot supply fuel");
        var restored = new ReactorBlockEntity(pos, block);
        restored.load(reactor.saveWithoutMetadata());
        for (int i = 0; i < rods.size(); i++) {
            var empty = restored.getItem(i);
            helper.assertTrue(empty.is(ModItems.EMPTY_FUEL_ROD.get()) && empty.getCount() == 1,
                    "Expected one empty rod in slot " + i);
            helper.assertTrue(!restored.canPlaceItem(i, empty) && ReactorFuel.conditionPercent(empty) == 0,
                    "Cannot insert an empty rod as fuel");
            helper.assertTrue(restored.removeItem(i, 1).is(ModItems.EMPTY_FUEL_ROD.get()),
                    "Player can remove the empty rod");
        }
        helper.assertTrue(restored.isEmpty(), "No duplicate shells");
        helper.succeed();
    }

    @GameTest(batch = "fuel_rods", template = "empty_16x8x16")
    public static void volatileRodFuelAndRefill(GameTestHelper helper) {
        var rod = new ItemStack(ModItems.VOLATILE_FULGURIUM_FUEL_ROD.get());
        var normal = new ItemStack(ModItems.FULGURIUM_FUEL_ROD.get());
        helper.assertTrue(rod.getMaxDamage() == 400 && normal.getMaxDamage() == 150, "Rod durability");
        helper.assertTrue(ReactorFuel.fuelValue(normal) == 150 && ReactorFuel.fuelValue(rod) == 150,
                "Both rods must provide 150 fuel");
        var refill = FabricatorData.catalog().recipe("volatile_fulgurium_fuel_rod#2");
        var input = refill.ingredients().stream().filter(i -> i.itemId().equals(refill.outputId()))
                .findFirst().orElseThrow();
        helper.assertTrue(!FabricatorData.matches(rod, input), "Never consume a full rod for refill");
        rod.setDamageValue(359);
        helper.assertTrue(!FabricatorData.matches(rod, input), "Above 10% cannot be refilled");
        rod.setDamageValue(360);
        helper.assertTrue(FabricatorData.matches(rod, input), "10% can be refilled");
        rod.setDamageValue(399);
        helper.assertTrue(FabricatorData.matches(rod, input) && !FabricatorData.matches(normal, input),
                "Refill only a used volatile rod");
        helper.assertTrue(ReactorFuel.fuelValue(rod) == 150 && ReactorFuel.conditionPercent(rod) == 0.25,
                "Wear must not reduce heat");
        helper.assertTrue(FabricatorData.result(refill).getDamageValue() == 0, "Refill returns a full rod");
        rod.setDamageValue(400);
        helper.assertTrue(ReactorFuel.fuelValue(rod) == 0 && !FabricatorData.matches(rod, input), "Spent rod");
        helper.succeed();
    }

    @GameTest(batch = "fuel_rods", template = "empty_16x8x16")
    public static void radioactiveCarrierOnly(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "rod-carrier"));
        var patient = new AfflictionContainer();
        var inv = player.getInventory();
        var rod = new ItemStack(ModItems.VOLATILE_FULGURIUM_FUEL_ROD.get());
        var type = AfflictionType.RADIATION;
        try {
            inv.setItem(0, new ItemStack(ModItems.EMPTY_FUEL_ROD.get()));
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 0, "Empty rod must not irradiate");
            inv.setItem(0, new ItemStack(ModItems.FULGURIUM_FUEL_ROD.get()));
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 0, "Normal rod must not irradiate");
            inv.setItem(0, rod.copy());
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 1, "Selected rod counted once");
            inv.setItem(40, rod.copy());
            inv.setItem(10, rod.copy());
            var equipment = EquipmentData.get(player);
            equipment.setStackInSlot(EquipmentSlotType.BAG, new ItemStack(EquipmentItems.BACKPACK.get()));
            BagManager.bindFromEquipment(player);
            BagManager.container(player).setItem(0, rod.copy());
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 5, "Main hand, off hand, inventory and bag");
            equipment.setStackInSlot(EquipmentSlotType.DIVING_SUIT, new ItemStack(ModItems.DIVING_SUIT.get()));
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 8, "Diving suit reduces four doses to three");
            inv.clearContent();
            equipment.setStackInSlot(EquipmentSlotType.BAG, ItemStack.EMPTY);
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(patient.totalStrength(type) == 8, "No exposure after removal");
            patient.tickSecond();
            helper.assertTrue(Math.abs(patient.totalStrength(type) - 7.93) < 1e-6, "Natural decay");
            // 背包菜单的 1～4 是个人合成输入格，0 是结果预览。
            for (int i = 1; i <= 4; i++) {
                player.inventoryMenu.getSlot(i).set(rod.copy());
            }
            player.inventoryMenu.getSlot(0).set(rod.copy());
            CarriedRadiation.applySecond(player, patient);
            helper.assertTrue(Math.abs(patient.totalStrength(type) - 10.93) < 1e-6,
                    "Four crafting inputs count under suit protection, preview must not count");
            helper.succeed();
        } finally {
            BagManager.clear(player);
        }
    }
}
