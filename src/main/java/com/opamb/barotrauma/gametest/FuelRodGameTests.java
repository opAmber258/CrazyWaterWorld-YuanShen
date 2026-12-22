package com.opamb.barotrauma.gametest;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.EquipmentData;
import com.opamb.barotrauma.equipment.EquipmentItems;
import com.opamb.barotrauma.equipment.EquipmentSlotType;
import com.opamb.barotrauma.fabricator.FabricatorData;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.bridge.CarriedRadiation;
import com.opamb.barotrauma.reactor.ReactorFuel;
import com.opamb.barotrauma.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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
