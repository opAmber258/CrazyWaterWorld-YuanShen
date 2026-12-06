package com.opamb.barotrauma.gametest;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.BulkheadDoorBlock;
import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.blockentity.BulkheadDoorBlockEntity;
import com.opamb.barotrauma.blockentity.DrainPumpBlockEntity;
import com.opamb.barotrauma.blockentity.HatchBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.blockentity.TurretBlockEntity;
import com.opamb.barotrauma.equipment.ItemSubSlot;
import com.opamb.barotrauma.equipment.CarriedCrateSlots;
import com.opamb.barotrauma.equipment.CrateContainer;
import com.opamb.barotrauma.menu.SonarMenu;
import com.opamb.barotrauma.menu.PumpMenu;
import com.opamb.barotrauma.menu.RepairSession;
import com.opamb.barotrauma.network.ItemSubSlotPacket;
import com.opamb.barotrauma.network.TankDragPacket;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.AutomationUtil;
import com.opamb.barotrauma.world.AirOceanSwimmer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShipInteractionGameTests {

    private ShipInteractionGameTests() {
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void pumpRepairStopsOnlyWhenLastWrenchIsLost(GameTestHelper helper) {
        var level = helper.getLevel();
        var cell = new BlockPos(3, 2, 3);
        helper.setBlock(cell, ModBlocks.SMALL_PUMP.get());
        var pos = helper.absolutePos(cell);
        var pump = (DrainPumpBlockEntity) level.getBlockEntity(pos);
        pump.damage(65);
        pump.setEnabled(false);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "pump-repair"));
        player.setPos(pos.getX() + 1.5D, pos.getY(), pos.getZ() + 0.5D);
        var first = new PumpMenu(1, player.getInventory(), pos);
        player.containerMenu = first;
        first.repair().start();
        first.repair().tick();
        helper.assertTrue(pump.condition() == 35 && first.repair().data().get(RepairSession.ACTIVE) == 0,
                "A missing wrench must not start repair");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WRENCH.get()));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.WRENCH.get()));
        startPumpRepair(first.repair());
        double before = pump.condition();
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        first.repair().tick();
        double stoppedAt = pump.condition();
        helper.assertTrue(before > 35 && stoppedAt > before && player.containerMenu == first,
                "An offhand wrench must keep repair active after losing the main hand wrench");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        first.repair().tick();
        helper.assertTrue(pump.condition() == stoppedAt && player.containerMenu == player.inventoryMenu,
                "Losing both wrenches must close the menu and retain exact condition");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.WRENCH.get()));
        var next = new PumpMenu(2, player.getInventory(), pos);
        player.containerMenu = next;
        next.repair().tick();
        helper.assertTrue(pump.condition() == stoppedAt, "Equipping a wrench must not restart repair");
        startPumpRepair(next.repair());
        helper.assertTrue(pump.condition() > stoppedAt, "Starting again must continue from retained condition");
        helper.succeed();
    }

    private static void startPumpRepair(RepairSession session) {
        // Mechanical repair can fail its initial skill roll. Wait out the stun and retry as a player can.
        for (int tick = 0; tick < 1_000; tick++) {
            session.start();
            session.tick();
            if (session.data().get(RepairSession.ACTIVE) != 0) return;
        }
        throw new AssertionError("Repair never became active");
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void itemPopupTransfersWithoutChangingOtherStacks(GameTestHelper helper) {
        var level = helper.getLevel();
        var survival = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "subslot-survival"));
        var creative = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "subslot-creative")) {
            @Override public boolean isCreative() { return true; }
        };
        int hotbar = 36;
        var cell = new ItemStack(ModItems.BATTERY_CELL.get(), 2);
        cell.setDamageValue(17);
        var tool = new ItemStack(ModItems.FLASHLIGHT.get());
        var menu = survival.inventoryMenu;
        menu.getSlot(hotbar).set(tool);
        var request = new ItemSubSlotPacket(hotbar, null);
        helper.assertTrue(!ItemSubSlotPacket.apply(survival, new ItemSubSlotPacket(hotbar, cell)),
                "Creative cursor data must be ignored for survival players");
        menu.setCarried(new ItemStack(Blocks.STONE));
        helper.assertTrue(!ItemSubSlotPacket.apply(survival, request) && ItemSubSlot.get(tool).isEmpty(),
                "An invalid item must remain on the cursor");
        menu.setCarried(cell);
        helper.assertTrue(ItemSubSlotPacket.apply(survival, request)
                        && menu.getCarried().getCount() == 1 && ItemSubSlot.get(tool).getDamageValue() == 17,
                "Left click must insert exactly one cell and preserve its charge");
        helper.assertTrue(!ItemSubSlotPacket.apply(survival, request),
                "An occupied sub-slot must not overwrite its battery");
        menu.setCarried(ItemStack.EMPTY);
        helper.assertTrue(ItemSubSlotPacket.apply(survival, request) && ItemSubSlot.get(tool).isEmpty()
                        && menu.getCarried().getDamageValue() == 17,
                "An empty cursor must retrieve the battery exactly once");

        var creativeTool = new ItemStack(ModItems.FLASHLIGHT.get());
        creative.inventoryMenu.getSlot(hotbar).set(creativeTool);
        helper.assertTrue(ItemSubSlotPacket.apply(creative, new ItemSubSlotPacket(hotbar, cell.copyWithCount(1)))
                        && !ItemSubSlot.get(creativeTool).isEmpty() && creative.inventoryMenu.getCarried().isEmpty(),
                "The creative item picker must send its own cursor without changing the server cursor");
        helper.assertTrue(ItemSubSlotPacket.apply(creative, new ItemSubSlotPacket(hotbar, ItemStack.EMPTY))
                        && ItemSubSlot.get(creativeTool).isEmpty(),
                "The creative picker must also be able to empty the server-side tool");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void toolPopupSwapsNamedTanks(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "subslot-swap"));
        var menu = player.inventoryMenu;
        int hotbar = 36;
        var request = new ItemSubSlotPacket(hotbar, null);
        for (int slot = hotbar + 1; slot < hotbar + 9; slot++) {
            menu.getSlot(slot).set(new ItemStack(Blocks.STONE, 64));
        }
        var tools = java.util.List.of(ModItems.WELDING_TOOL.get(), ModItems.PLASMA_CUTTER.get());
        var supplies = java.util.List.of(ModItems.WELDING_FUEL_TANK.get(), ModItems.OXYGEN_TANK.get());
        for (int i = 0; i < tools.size(); i++) {
            var tool = new ItemStack(tools.get(i));
            var spent = new ItemStack(supplies.get(i));
            spent.setDamageValue(spent.getMaxDamage());
            spent.setHoverName(net.minecraft.network.chat.Component.literal("Spent tank"));
            spent.getOrCreateTag().putInt("TankQA", 71);
            var fresh = new ItemStack(supplies.get(i));
            fresh.setDamageValue(7);
            fresh.getOrCreateTag().putInt("TankQA", 72);
            menu.getSlot(hotbar).set(tool);
            ItemSubSlot.set(tool, spent);
            menu.setCarried(fresh);
            helper.assertTrue(ItemSubSlotPacket.apply(player, request)
                            && ItemStack.matches(ItemSubSlot.get(tool), fresh)
                            && ItemStack.matches(menu.getCarried(), spent),
                    "One click must exchange both stacks and preserve their names, damage and tags");

            var invalid = new ItemStack(Blocks.STONE);
            menu.setCarried(invalid);
            helper.assertTrue(!ItemSubSlotPacket.apply(player, request)
                            && ItemStack.matches(ItemSubSlot.get(tool), fresh)
                            && ItemStack.matches(menu.getCarried(), invalid),
                    "An incompatible cursor item must leave both stacks intact");
        }
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void tankDragCombinesWithoutSwappingOrLosingTanks(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "tank-drag"));
        var menu = player.inventoryMenu;
        var donor = new ItemStack(ModItems.WELDING_FUEL_TANK.get());
        donor.setDamageValue(169);
        donor.getOrCreateTag().putInt("TankQA", 1);
        donor.getOrCreateTag().putInt("BarotraumaToolUseTicks", 7);
        var receiver = new ItemStack(ModItems.WELDING_FUEL_TANK.get());
        receiver.setDamageValue(50);
        receiver.getOrCreateTag().putInt("TankQA", 2);
        receiver.getOrCreateTag().putInt("BarotraumaToolUseTicks", 2);
        var welder = new ItemStack(ModItems.WELDING_TOOL.get());
        menu.getSlot(36).set(welder);
        ItemSubSlot.set(welder, receiver);
        menu.setCarried(donor);

        var drag = new TankDragPacket(37, false, 36, true);
        helper.assertTrue(TankDragPacket.apply(player, drag), "A compatible drag must be handled");
        var spent = menu.getSlot(37).getItem();
        var filled = ItemSubSlot.get(welder);
        helper.assertTrue(menu.getCarried().isEmpty() && spent.getCount() == 1 && filled.getCount() == 1
                        && spent.getDamageValue() == 200 && filled.getDamageValue() == 19
                        && filled.getTag().getInt("BarotraumaToolUseTicks") == 9
                        && spent.getTag().getInt("TankQA") == 1 && filled.getTag().getInt("TankQA") == 2,
                "The source tank must return empty and the target must receive the exact amount, including partial ticks");
        helper.assertTrue(!TankDragPacket.apply(player, drag), "A repeated request must not move the same tank twice");

        var full = new ItemStack(ModItems.WELDING_FUEL_TANK.get());
        menu.getSlot(38).set(full);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(36, true, 38, false))
                        && ItemStack.matches(ItemSubSlot.get(welder), filled)
                        && ItemStack.matches(menu.getSlot(38).getItem(), full),
                "Dragging onto a full tank must not fall back to a swap");

        var oxygen = new ItemStack(ModItems.OXYGEN_TANK.get());
        oxygen.setDamageValue(20);
        menu.setCarried(oxygen);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(39, false, 36, true))
                        && ItemStack.matches(ItemSubSlot.get(welder), filled)
                        && ItemStack.matches(menu.getSlot(39).getItem(), oxygen),
                "An incompatible donor must not change the tool or lose its contents");

        var otherFuel = new ItemStack(ModItems.WELDING_FUEL_TANK.get());
        otherFuel.setDamageValue(155);
        menu.getSlot(38).set(otherFuel);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(36, true, 38, false))
                        && ItemSubSlot.get(welder).getDamageValue() == 174
                        && menu.getSlot(38).getItem().getDamageValue() == 0,
                "A tool can also donate to a loose tank, capped at the receiver's capacity");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void carriedCrateUsesInventoryMenuSlots(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "carried-crate"));
        var menu = player.inventoryMenu;
        var host = new ItemStack(ModItems.METAL_CRATE.get());
        var other = new ItemStack(ModItems.MEDIC_CRATE.get());
        player.getInventory().setItem(40, host);
        player.getInventory().setItem(8, other);
        ItemStack ingots = new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 3);
        new CrateContainer(host, 20).setItem(0, ingots);
        int first = CarriedCrateSlots.START;
        menu.clicked(first, 1, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().getCount() == 2 && new CrateContainer(host, 20).getItem(0).getCount() == 1,
                "Right click splits a real crate slot and persists the remainder");
        menu.clicked(first, 1, ClickType.PICKUP, player);
        menu.clicked(36, 0, ClickType.PICKUP, player);
        menu.clicked(first, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(player.getInventory().getItem(0).getCount() == 3 && new CrateContainer(host, 20).isEmpty(),
                "Shift-click moves from the crate into the hotbar");
        menu.clicked(36, 0, ClickType.QUICK_MOVE, player);
        menu.clicked(first, 1, ClickType.SWAP, player);
        helper.assertTrue(player.getInventory().getItem(1).getCount() == 3 && new CrateContainer(host, 20).isEmpty(),
                "Shift-click loads a crate and a number key swaps with the matching hotbar slot");

        helper.assertTrue(CarriedCrateSlots.of(menu).select(44) && !menu.getSlot(first + 12).isActive(),
                "Selecting a second crate uses its own capacity");
        menu.clicked(37, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(new CrateContainer(host, 20).isEmpty()
                        && new CrateContainer(other, 12).getItem(0).getCount() == 3,
                "Selecting a different crate must not transfer items to the held crate");
        menu.removed(player);
        helper.assertTrue(menu.getSlot(first).getItem().isEmpty() && menu.getSlot(first + 19).isActive(),
                "Closing the inventory returns focus to the held crate");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void oxygenCombinesWithinCrateAndAcrossInventory(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "crate-oxygen"));
        var menu = player.inventoryMenu;
        var host = new ItemStack(ModItems.METAL_CRATE.get());
        player.getInventory().setItem(40, host);
        var original = new CrateContainer(host, 20);
        var donor = new ItemStack(ModItems.OXYGEN_TANK.get());
        donor.setDamageValue(210);
        donor.setHoverName(net.minecraft.network.chat.Component.literal("Donor"));
        var receiver = new ItemStack(ModItems.OXYGEN_TANK.get());
        receiver.setDamageValue(150);
        receiver.setHoverName(net.minecraft.network.chat.Component.literal("Receiver"));
        original.setItem(0, donor);
        original.setItem(1, receiver);

        int first = CarriedCrateSlots.START;
        menu.clicked(first, 0, ClickType.PICKUP, player);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(first, false, first + 1, false)),
                "Two named oxygen tanks can combine in a carried crate");
        var after = new CrateContainer(host, 20);
        helper.assertTrue(after.getItem(0).getCount() == 1 && after.getItem(0).getDamageValue() == 300
                        && after.getItem(0).getHoverName().getString().equals("Donor")
                        && after.getItem(1).getCount() == 1 && after.getItem(1).getDamageValue() == 60
                        && after.getItem(1).getHoverName().getString().equals("Receiver") && menu.getCarried().isEmpty(),
                "The receiving tank is filled, the empty donor returns, and both names persist");

        var hotbar = new ItemStack(ModItems.OXYGEN_TANK.get());
        hotbar.setDamageValue(210);
        menu.getSlot(36).set(hotbar);
        menu.clicked(36, 0, ClickType.PICKUP, player);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(36, false, first + 1, false))
                        && new CrateContainer(host, 20).getItem(1).getDamageValue() == 0
                        && menu.getSlot(36).getItem().getDamageValue() == 270,
                "A hotbar donor fills only the free capacity and keeps its excess");

        var outside = new ItemStack(ModItems.OXYGEN_TANK.get());
        outside.setDamageValue(20);
        menu.getSlot(37).set(outside);
        original = new CrateContainer(host, 20);
        original.setItem(2, menu.getSlot(36).getItem());
        menu.getSlot(36).set(ItemStack.EMPTY);
        menu.clicked(first + 2, 0, ClickType.PICKUP, player);
        helper.assertTrue(TankDragPacket.apply(player, new TankDragPacket(first + 2, false, 37, false))
                        && new CrateContainer(host, 20).getItem(2).getDamageValue() == 290
                        && menu.getSlot(37).getItem().getDamageValue() == 0 && menu.getCarried().isEmpty(),
                "A crate donor can fill a tank in the inventory");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void sonarMenuStaysBoundToItsOpeningTerminal(GameTestHelper helper) {
        BlockPos first = new BlockPos(4, 2, 4);
        BlockPos second = first.east(3);
        helper.setBlock(first, ModShipBlocks.SONAR.get());
        helper.setBlock(second, ModShipBlocks.SONAR.get());
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "sonar-test"));
        Vec3 closerToSecond = Vec3.atCenterOf(helper.absolutePos(second.south()));
        player.setPos(closerToSecond.x, closerToSecond.y, closerToSecond.z);

        BlockPos terminalPos = helper.absolutePos(first);
        var openedTerminal = helper.getLevel().getBlockEntity(terminalPos);
        SonarMenu menu = new SonarMenu(1, player.getInventory(), terminalPos, 96);
        helper.assertTrue(openedTerminal != null && menu.terminal() == openedTerminal && menu.stillValid(player),
                "另一个声纳台更近时，菜单仍应绑定最初打开的终端");
        helper.setBlock(first, Blocks.AIR);
        helper.setBlock(first, ModShipBlocks.SONAR.get());
        helper.assertTrue(!menu.stillValid(player), "同一格重新放置终端后，旧的菜单应失效");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void sensorDoorCanOpenManuallyOutsideRange(GameTestHelper helper) {
        BlockPos core = new BlockPos(5, 2, 5);
        BlockPos door = new BlockPos(6, 2, 5);
        helper.setBlock(core, ModShipBlocks.SONAR.get());
        helper.setBlock(door.below(), ModShipBlocks.TEST_HULL.get());
        helper.setBlock(door.below().east(), ModShipBlocks.TEST_HULL.get());
        Player player = helper.makeMockPlayer();
        Vec3 playerPos = Vec3.atCenterOf(helper.absolutePos(door.south(4)));
        player.setPos(playerPos.x, playerPos.y, playerPos.z);
        ItemStack doorItem = new ItemStack(ModItems.BULKHEAD_DOOR.get());
        BlockPos floor = helper.absolutePos(door.below());
        var hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
        ((BlockItem) doorItem.getItem()).place(new BlockPlaceContext(
                player, InteractionHand.MAIN_HAND, doorItem, hit));
        var level = helper.getLevel();
        BlockPos doorPos = helper.absolutePos(door);
        if (!(level.getBlockEntity(doorPos) instanceof BulkheadDoorBlockEntity sensor)
                || !(level.getBlockEntity(helper.absolutePos(core)) instanceof ShipCoreBlockEntity sonar)) {
            helper.fail("舱门和船核心应当已放置");
            return;
        }
        helper.assertTrue(sonar.rescan(level).tracksHullBlock(doorPos), "舱门应当属于测试船");
        sensor.cycleAutomation();
        helper.useBlock(door, player);
        helper.runAfterDelay(10, () -> helper.assertBlockProperty(door, BulkheadDoorBlock.OPEN, true));
        helper.runAfterDelay(AutomationUtil.MOTION_HOLD_TICKS + 2, () -> {
            helper.assertBlockProperty(door, BulkheadDoorBlock.OPEN, false);
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void sensorHatchClosesAfterManualOpen(GameTestHelper helper) {
        BlockPos hatch = new BlockPos(6, 2, 5);
        BlockPos core = hatch.below().west();
        helper.setBlock(core, ModShipBlocks.SONAR.get());
        helper.setBlock(hatch.below(), ModShipBlocks.TEST_HULL.get());

        Player player = helper.makeMockPlayer();
        Vec3 playerPos = Vec3.atCenterOf(helper.absolutePos(hatch.south(4)));
        player.setPos(playerPos.x, playerPos.y, playerPos.z);
        ItemStack hatchItem = new ItemStack(ModItems.HATCH.get());
        BlockPos floor = helper.absolutePos(hatch.below());
        var hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
        ((BlockItem) hatchItem.getItem()).place(new BlockPlaceContext(
                player, InteractionHand.MAIN_HAND, hatchItem, hit));

        var level = helper.getLevel();
        BlockPos hatchPos = helper.absolutePos(hatch);
        if (!(level.getBlockEntity(hatchPos) instanceof HatchBlockEntity sensor)
                || !(level.getBlockEntity(helper.absolutePos(core)) instanceof ShipCoreBlockEntity sonar)) {
            helper.fail("舱口和船核心应当已放置");
            return;
        }
        helper.assertTrue(sonar.rescan(level).tracksHullBlock(hatchPos), "舱口应当属于测试船");
        sensor.cycleAutomation();
        helper.useBlock(hatch, player);
        helper.runAfterDelay(AutomationUtil.MOTION_HOLD_TICKS - 1,
                () -> helper.assertBlockProperty(hatch, HatchBlock.OPEN, true));
        helper.runAfterDelay(AutomationUtil.MOTION_HOLD_TICKS + 2, () -> {
            helper.assertBlockProperty(hatch, HatchBlock.OPEN, false);
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void periscopeNeedsStandAndUsesTurretCamera(GameTestHelper helper) {
        BlockPos scope = new BlockPos(4, 2, 3);
        BlockPos beside = scope.west();
        BlockPos turretCell = new BlockPos(12, 2, 3);
        helper.setBlock(beside, Blocks.IRON_BLOCK);
        helper.setBlock(turretCell.below(), Blocks.IRON_BLOCK);
        helper.setBlock(turretCell, ModBlocks.TURRET.get());

        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "periscope-test"));
        Vec3 position = Vec3.atCenterOf(helper.absolutePos(scope.south()));
        player.setPos(position.x, position.y, position.z);
        ItemStack item = new ItemStack(ModItems.PERISCOPE.get());
        BlockItem periscope = (BlockItem) item.getItem();
        BlockPos anchor = helper.absolutePos(beside);
        var hit = new BlockHitResult(Vec3.atCenterOf(anchor), Direction.EAST, anchor, false);
        var placement = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, hit);
        helper.assertTrue(periscope.place(placement) == InteractionResult.FAIL,
                "没有底座时不能放置潜望镜");
        helper.setBlock(scope.below(), ModBlocks.PERISCOPE_STAND.get());
        helper.assertTrue(periscope.place(placement).consumesAction(), "有底座时应可放置");

        BlockPos scopePos = helper.absolutePos(scope);
        var scopeState = helper.getLevel().getBlockState(scopePos);
        scopeState.use(helper.getLevel(), player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(scopePos), Direction.SOUTH, scopePos, false));
        BlockPos turretPos = helper.absolutePos(turretCell);
        if (!(helper.getLevel().getBlockEntity(turretPos) instanceof TurretBlockEntity turret)) {
            helper.fail("炮塔方块实体未加载");
            return;
        }
        var packet = turret.statePacket();
        turret.exit(player);
        helper.assertTrue(scopePos.equals(packet.controllerPos()), "潜望镜应保留操作位置");
        helper.assertTrue(packet.cameraAnchor()
                        .equals(TurretBlockEntity.cameraPosition(turret.getBlockState(), turretPos)),
                "潜望镜视角应使用炮塔的镜头坐标");
        helper.succeed();
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID)
    public static void vanillaTickKeepsAirOceanSwimming(GameTestHelper helper) {
        Player player = helper.makeMockSurvivalPlayer();
        AirOceanSwimmer swimmer = (AirOceanSwimmer) player;
        swimmer.barotrauma$setAirOceanSwimState(true, true);

        player.updateSwimming();
        player.setSwimming(false);
        player.updateSwimming();
        helper.assertTrue(player.isSwimming() && player.getPose() == Pose.SWIMMING,
                "原版更新与 VS2 的直接清除都要保留假水泳姿");

        swimmer.barotrauma$setAirOceanSwimState(true, false);
        helper.assertTrue(swimmer.barotrauma$isInAirOceanWater() && !player.isSwimming(),
                "松开疾跑时仍在水里移动，清除疾游标志");

        swimmer.barotrauma$setAirOceanSwimState(false, true);
        helper.assertTrue(!swimmer.barotrauma$isInAirOceanWater() && !player.isSwimming(),
                "干燥位置即使按疾跑也不能进入疾游");
        helper.succeed();
    }
}
