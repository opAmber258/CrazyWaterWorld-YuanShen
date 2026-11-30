package com.opamb.barotrauma.gametest;

import com.mojang.authlib.GameProfile;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.entity.CoilgunBolt;
import com.opamb.barotrauma.entity.HammerheadBend;
import com.opamb.barotrauma.entity.HammerheadEntity;
import com.opamb.barotrauma.network.CorpseDragPacket;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.common.util.FakePlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@GameTestHolder(BarotraumaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HammerheadGameTests {
    private HammerheadGameTests() { }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_corpse_inventory", timeoutTicks = 40)
    public static void headArmorAndCorpseInventoryPersist(GameTestHelper helper) {
        Vec3 spawn = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(8, 4, 7)));
        var level = helper.getLevel();
        var command = "summon barotrauma:hammerhead " + spawn.x + " " + spawn.y + " " + spawn.z
                + " {NoAI:1b,Rotation:[0f,0f]}";
        int result = level.getServer().getCommands().performPrefixedCommand(
                level.getServer().createCommandSourceStack().withSuppressedOutput().withLevel(level), command);
        helper.assertTrue(result == 1, "Summon command must spawn the registered creature");
        var mobs = level.getEntitiesOfClass(HammerheadEntity.class, new AABB(spawn, spawn).inflate(3));
        helper.assertTrue(mobs.size() == 1, "Expected one summoned Hammerhead");
        var mob = mobs.get(0);
        helper.assertTrue(mob.getHealth() == 350, "Normal Hammerhead vitality");
        helper.runAfterDelay(2, () -> {
            var head = mob.getParts()[0];
            Vec3 position = head.getBoundingBox().getCenter().add(0, 0, 3);
            CoilgunBolt bolt = ModEntities.COILGUN_BOLT.get().create(helper.getLevel());
            bolt.setPos(position);
            bolt.setDeltaMovement(new Vec3(0, 0, -CoilgunBolt.SPEED));
            helper.getLevel().addFreshEntity(bolt);
        });
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(Math.abs(mob.getHealth() - 348.5F) < 0.01F,
                    "Front armor must catch coilgun bolt, actual health: " + mob.getHealth());
            var player = helper.makeMockSurvivalPlayer();
            player.setPos(spawn.add(3, 0, 0));
            helper.assertTrue(!mob.canAccessCorpse(player), "Live Hammerhead inventory must be inaccessible");
            helper.assertTrue(!HammerheadEntity.toggleCorpseDrag(level, player, mob.getId()),
                    "The grab key must ignore live Hammerheads");
            mob.setDeltaMovement(new Vec3(0.28, 0, 0));
            mob.hurt(level.damageSources().genericKill(), 1000);
            helper.assertTrue(mob.getParts()[0].isPickable() && !mob.getParts()[0].canBeHitByProjectile(),
                    "A corpse part remains interactable without intercepting future shots");
            var menu = mob.createCorpseMenu(1, player.getInventory());
            var secondViewer = mob.createCorpseMenu(2, player.getInventory());
            helper.assertTrue(menu.stillValid(player), "Nearby survivor should be able to loot the corpse");
            helper.assertTrue(menu.getSlot(0).getItem().is(ModItems.SWIM_BLADDER.get()), "Swim bladder starts in the corpse");
            helper.assertTrue(menu.getSlot(1).getItem().is(ModItems.ALIEN_BLOOD.get())
                    || menu.getSlot(1).getItem().is(ModItems.HAMMERHEAD_RIBS.get()), "Second loot item follows the original table");
            menu.quickMoveStack(player, 0);
            helper.assertTrue(secondViewer.quickMoveStack(player, 0).isEmpty(), "Both viewers must share the same loot");
            var items = player.getInventory();
            helper.assertTrue(items.countItem(ModItems.SWIM_BLADDER.get()) == 1, "Exactly one swim bladder");
            menu.getSlot(3).set(new ItemStack(Items.IRON_INGOT, 3));
            CompoundTag tag = mob.saveWithoutId(new CompoundTag());
            var loaded = ModEntities.HAMMERHEAD.get().create(level);
            loaded.load(tag);
            var loadedMenu = loaded.createCorpseMenu(3, items);
            helper.assertTrue(loaded.isDeadOrDying() && loadedMenu.getSlot(0).getItem().isEmpty()
                    && loadedMenu.getSlot(1).hasItem() && loadedMenu.getSlot(3).getItem().getCount() == 3,
                    "Corpse slots and partial looting must survive a save round trip");
            double loadedX = loaded.getX();
            loaded.tick();
            helper.assertTrue(loaded.getX() > loadedX + 0.14, "A moving corpse must continue drifting after reload");
            tag.remove("CorpseItems");
            tag.putByte("CorpseLoot", (byte) 2);
            var legacyCorpse = ModEntities.HAMMERHEAD.get().create(level);
            legacyCorpse.load(tag);
            var legacyMenu = legacyCorpse.createCorpseMenu(4, items);
            helper.assertTrue(legacyMenu.getSlot(0).getItem().is(ModItems.SWIM_BLADDER.get())
                    && legacyMenu.getSlot(1).getItem().is(ModItems.HAMMERHEAD_RIBS.get())
                    && !legacyMenu.getSlot(3).hasItem(), "Legacy corpse loot must migrate to slots");
            player.setPos(spawn.add(30, 0, 0));
            helper.assertTrue(!menu.stillValid(player), "Walking away must close access");
            menu.getSlot(1).set(ItemStack.EMPTY);
            menu.getSlot(3).set(ItemStack.EMPTY);
            helper.runAfterDelay(5, () -> {
                var bend = mob.bend(1);
                helper.assertTrue(bend.head().pitch() > 0 && bend.tail().pitch() < 0,
                        "The dying head and tail must flex in opposite directions");
            });
            helper.runAfterDelay(24, () -> {
                helper.assertTrue(!mob.isRemoved(), "Empty corpse must remain in the world");
                helper.assertTrue(Math.abs(mob.corpseRoll(1)) < 1 && Math.abs(mob.bend(1).head().pitch()) < 1,
                        "Settled corpse must keep a relaxed pose without rolling onto its side");
                mob.discard();
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_corpse_drag", timeoutTicks = 52)
    public static void corpseTowsFromTheGrabbedPartAndStopsAtWall(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 spawn = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(6, 4, 8)));
        BlockPos wall = helper.absolutePos(new BlockPos(11, 1, 0));
        for (int y = 0; y < 7; y++) {
            for (int z = -5; z < 18; z++) level.setBlockAndUpdate(wall.offset(0, y, z), Blocks.STONE.defaultBlockState());
        }
        var mob = ModEntities.HAMMERHEAD.get().create(level);
        mob.moveTo(spawn.x, spawn.y, spawn.z, 0, 0);
        mob.setNoAi(true);
        level.addFreshEntity(mob);
        mob.hurt(level.damageSources().genericKill(), 1000);
        var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "CorpseDragTest"));
        player.setNoGravity(true);
        level.addNewPlayer(player);
        helper.runAfterDelay(3, () -> {
            var head = mob.getParts()[0];
            player.setPos(head.position().add(5.8, -1, 0));
            helper.assertTrue(!HammerheadEntity.toggleCorpseDrag(level, player, head.getId()),
                    "The grab key must respect a solid wall");
            player.setPos(head.position().add(2, -1, 0));
            helper.assertTrue(HammerheadEntity.toggleCorpseDrag(level, player, head.getId()),
                    "The grab key must grab the targeted head");
            player.setPos(head.position().add(6, -1, 0));
        });
        helper.runAfterDelay(26, () -> {
            double x = mob.getX();
            helper.assertTrue(x > spawn.x + 0.65 && x < wall.getX() - 1.7,
                    "The corpse must move toward the dragger while staying outside the solid wall: " + x);
            helper.assertTrue(HammerheadEntity.toggleCorpseDrag(level, player, CorpseDragPacket.NO_TARGET),
                    "The grab key must release the held corpse even while looking away");
            player.setPos(mob.getParts()[0].position().add(-4, -1, 0));
            helper.runAfterDelay(12, () -> {
                level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
                helper.assertTrue(Math.abs(mob.getX() - x) < 0.35, "Released corpse must stop following the player");
                mob.discard();
                for (int y = 0; y < 7; y++) {
                    for (int z = -5; z < 18; z++) level.removeBlock(wall.offset(0, y, z), false);
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 120)
    public static void hammerheadLeavesCrampedBowAfterRamming(GameTestHelper helper) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        BlockPos start = new BlockPos(904, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 280);
        ChunkPos chunk = new ChunkPos(start);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) ocean.setChunkForced(chunk.x + x, chunk.z + z, true);
        }
        List<BlockPos> obstacles = new ArrayList<>();
        for (int y : new int[]{-5, 4}) {
            BlockPos.betweenClosedStream(start.offset(-3, y, -12), start.offset(4, y, 6))
                    .map(BlockPos::immutable).forEach(obstacles::add);
        }
        BlockPos.betweenClosedStream(start.offset(-3, -4, -13), start.offset(5, 3, -13))
                .map(BlockPos::immutable).forEach(obstacles::add);
        BlockPos.betweenClosedStream(start.offset(5, -4, -12), start.offset(5, 3, 5))
                .map(BlockPos::immutable).forEach(obstacles::add);
        obstacles.forEach(pos -> ocean.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));

        BlockPos corePos = start.south(8);
        var hull = ModShipBlocks.TEST_HULL.get().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(corePos.offset(-2, -2, -2), corePos.offset(2, 2, 2))) {
            BlockPos relative = pos.subtract(corePos);
            if (Math.abs(relative.getX()) == 2 || Math.abs(relative.getY()) == 2 || Math.abs(relative.getZ()) == 2) {
                ocean.setBlockAndUpdate(pos, hull);
                obstacles.add(pos.immutable());
            }
        }
        ocean.setBlockAndUpdate(corePos, ModShipBlocks.SONAR.get().defaultBlockState());
        var terminal = (ShipCoreBlockEntity) ocean.getBlockEntity(corePos);
        terminal.rescan(ocean);
        obstacles.add(corePos);

        var mob = ModEntities.HAMMERHEAD.get().create(ocean);
        Vec3 spawn = Vec3.atCenterOf(start);
        mob.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z, 0, 0);
        ocean.addFreshEntity(mob);
        helper.runAfterDelay(90, () -> {
            try {
                float damage = terminal.state().hullDamage().damage(corePos.north(2));
                helper.assertTrue(damage >= 0.45F && damage <= 0.65F, "Expected a single successful ram: " + damage);
                helper.assertTrue(mob.getX() < spawn.x - 6,
                        "Hammerhead should leave on the open side instead of pacing in front of the hull: " + mob.position());
            } finally {
                mob.discard();
                obstacles.forEach(pos -> ocean.removeBlock(pos, false));
                for (int x = -1; x <= 1; x++) {
                    for (int z = -1; z <= 1; z++) ocean.setChunkForced(chunk.x + x, chunk.z + z, false);
                }
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 235)
    public static void wetHammerheadRamsExteriorAndTurnsAway(GameTestHelper helper) {
        verifyOpenWaterRam(helper, 520, -1.75, -6.25F, false);
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 235)
    public static void hammerheadBanksOffHeadOnImpact(GameTestHelper helper) {
        verifyOpenWaterRam(helper, 648, 0, 0, false);
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 140)
    public static void hammerheadDrivesThroughBrokenPlate(GameTestHelper helper) {
        verifyOpenWaterRam(helper, 776, 0, 0, true);
    }

    private static void verifyOpenWaterRam(GameTestHelper helper, int x, double sideOffset, float initialYaw,
                                           boolean weakenedHull) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        helper.assertTrue(ocean != null, "Air ocean test dimension");
        BlockPos center = new BlockPos(x, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 136);
        ChunkPos chunk = new ChunkPos(center);
        ocean.setChunkForced(chunk.x, chunk.z, true);
        ocean.setChunkForced(chunk.x, chunk.z - 1, true);
        ocean.setChunkForced(chunk.x + 1, chunk.z, true);
        ocean.setChunkForced(chunk.x + 1, chunk.z - 1, true);
        var hull = ModShipBlocks.TEST_HULL.get().defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
            BlockPos offset = pos.subtract(center);
            if (Math.abs(offset.getX()) == 2 || Math.abs(offset.getY()) == 2 || Math.abs(offset.getZ()) == 2) {
                ocean.setBlockAndUpdate(pos, hull);
            }
        }
        ocean.setBlockAndUpdate(center, ModShipBlocks.SONAR.get().defaultBlockState());
        var terminal = (ShipCoreBlockEntity) ocean.getBlockEntity(center);
        terminal.rescan(ocean);
        BlockPos plating = center.north(2);
        if (weakenedHull) {
            // Leave one weakened plate in a previously opened run of plating.
            for (BlockPos pos : BlockPos.betweenClosed(plating.offset(-2, -2, 0), plating.offset(2, 2, 0))) {
                terminal.damageBlock(ocean, pos.immutable(), pos.equals(plating) ? 150 : 200, null);
            }
        }
        List<Float> tailBeat = new ArrayList<>();
        List<Double> penetration = new ArrayList<>();
        // A slight approach angle makes the wide hammer contact with one cheek first.
        Vec3 spawn = Vec3.atCenterOf(center.north(21)).add(sideOffset, 0, 0);
        helper.assertTrue(HammerheadEntity.canSwimAt(ocean, spawn), "Clear exterior ocean");
        helper.assertFalse(HammerheadEntity.canSwimAt(ocean, Vec3.atCenterOf(center.east())), "Ship compartment exclusion");
        var original = ModEntities.HAMMERHEAD.get().create(ocean);
        original.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z, initialYaw, 0);
        ocean.addFreshEntity(original);
        var current = new AtomicReference<>(original);
        List<Double> retreatSpeeds = new ArrayList<>();
        List<Float> retreatTurns = new ArrayList<>();
        List<Vec3> retreatCourse = new ArrayList<>();
        List<HammerheadBend> bends = new ArrayList<>();
        List<Double> approachSpeeds = new ArrayList<>();
        List<Vec3> positions = new ArrayList<>();
        positions.add(original.position());
        List<Vec3> contactMotion = new ArrayList<>();
        List<Long> impactAndDeparture = new ArrayList<>();
        List<Float> impactDamage = new ArrayList<>();
        var hullCells = BlockPos.betweenClosedStream(center.offset(-2, -2, -2), center.offset(2, 2, 2))
                .map(BlockPos::immutable).filter(pos -> ocean.getBlockState(pos).is(hull.getBlock())).toList();
        List<Runnable> cooldownChecks = new ArrayList<>();
        for (int tick = 1; tick <= (weakenedHull ? 70 : 205); tick++) {
            boolean sampleApproach = tick <= 70;
            helper.runAfterDelay(tick, () -> {
                if (!cooldownChecks.isEmpty() && helper.getTick() - impactAndDeparture.get(0) < 180) {
                    cooldownChecks.get(0).run();
                }
                if (!sampleApproach) return;
                HammerheadEntity mob = current.get();
                Vec3 nose = mob.position().add(0, HammerheadEntity.BODY_HEIGHT / 2, 0)
                        .add(mob.getLookAngle().scale(5.14));
                // A breached plate can subsequently be replaced by water. Both leave the opening clear.
                boolean open = ocean.getBlockState(plating).getCollisionShape(ocean, plating).isEmpty();
                if (open) penetration.add(nose.z - plating.getZ());
                else helper.assertTrue(nose.z <= plating.getZ(), "The hammer face went through intact plating: nose="
                        + nose + ", plate=" + plating + ", state=" + ocean.getBlockState(plating)
                        + ", tick=" + helper.getTick() + ", depths=" + penetration);
                Vec3 movement = mob.position().subtract(positions.get(positions.size() - 1));
                positions.add(mob.position());
                tailBeat.add(mob.bend(1).lastStroke());
                float damage = initialYaw == 0 ? terminal.state().hullDamage().damage(plating)
                        : (float) hullCells.stream().mapToDouble(terminal.state().hullDamage()::damage).max().orElse(0);
                boolean impacted = weakenedHull ? open : damage > 0.4F;
                if (!impacted && movement.z > 0) approachSpeeds.add(movement.length());
                if (impacted && impactAndDeparture.isEmpty()) {
                    impactAndDeparture.add(helper.getTick());
                    impactDamage.add(damage);
                    if (weakenedHull) {
                        CompoundTag saved = mob.saveWithoutId(new CompoundTag());
                        helper.assertTrue(saved.getInt("BreachCoastTicks") > 0 && saved.contains("RamDepartureX"),
                                "The impact must save its ongoing coast and angled departure");
                        var reloaded = ModEntities.HAMMERHEAD.get().create(ocean);
                        mob.discard();
                        reloaded.load(saved);
                        helper.assertTrue(ocean.addFreshEntity(reloaded), "The reloaded Hammerhead must spawn");
                        current.set(reloaded);
                    } else {
                        var afterHit = hullCells.stream().map(terminal.state().hullDamage()::damage).toList();
                        double contactZ = mob.getZ();
                        cooldownChecks.add(() -> {
                            helper.assertTrue(mob.getZ() <= contactZ + 0.02,
                                    "Hammer returned toward the struck hull during cooldown");
                            helper.assertTrue(afterHit.equals(
                                            hullCells.stream().map(terminal.state().hullDamage()::damage).toList()),
                                    "A second ram damaged the hull before the minimum cooldown elapsed");
                        });
                    }
                }
                if (!impactAndDeparture.isEmpty() && helper.getTick() > impactAndDeparture.get(0)
                        && contactMotion.size() < 8) contactMotion.add(movement);
                if (movement.z < -0.01) {
                    if (impactAndDeparture.size() == 1) impactAndDeparture.add(helper.getTick());
                    retreatSpeeds.add(movement.length());
                    if (retreatSpeeds.size() <= 35) {
                        retreatTurns.add(Math.abs(mob.getYRot()));
                        retreatCourse.add(movement.normalize());
                        bends.add(mob.bend(1));
                    }
                }
            });
        }
        helper.runAfterDelay(weakenedHull ? 85 : 215, () -> {
            HammerheadEntity mob = current.get();
            try {
                float damage = impactDamage.isEmpty() ? 0 : impactDamage.get(0);
                helper.assertTrue(tailBeat.stream().anyMatch(angle -> Math.abs(angle) > 18),
                        "Fast swimming must drive the last tail joint: " + tailBeat);
                if (weakenedHull) {
                    helper.assertTrue(penetration.stream().anyMatch(depth -> depth > 0.55),
                            "Hammer must drive through the newly opened plate after reload: " + penetration);
                    helper.assertTrue(penetration.stream().allMatch(depth -> depth < 2.05),
                            "Intact sonar behind the breach must stop the head: " + penetration);
                    helper.assertTrue(impactAndDeparture.size() == 2,
                            "Hammer must withdraw after penetrating: " + contactMotion);
                    helper.succeed();
                    return;
                }
                // Damage is stored as a fraction of the 200-point plate.
                helper.assertTrue(damage >= 0.45F && damage <= 0.65F, "Expected one ram: damage=" + damage
                        + ", pos=" + mob.position() + ", ticks=" + mob.tickCount + ", yaw=" + mob.getYRot());
                helper.assertTrue(approachSpeeds.size() > 8
                                && approachSpeeds.stream().anyMatch(speed -> speed >= 0.58 && speed <= 0.62)
                                && approachSpeeds.stream().anyMatch(speed -> speed > 1.05),
                        "The run-up must gain speed over several ticks before contact: " + approachSpeeds);
                helper.assertTrue(contactMotion.size() == 8 && impactAndDeparture.size() == 2,
                        "Record the turn out of contact: " + contactMotion);
                double firstSpeed = contactMotion.get(0).length();
                helper.assertTrue(initialYaw == 0 ? firstSpeed > 0.065 && firstSpeed < 0.14
                                : firstSpeed > 0.06 && Math.abs(contactMotion.get(0).x) > 0.06,
                        "A square hit should ease back immediately, a glancing hit should carry sideways speed: "
                                + contactMotion);
                helper.assertTrue(positions.get(positions.size() - 1).distanceToSqr(Vec3.atCenterOf(center)) > 81,
                        "Hammerhead must move away after ram: " + mob.position() + ", course " + retreatCourse);
                helper.assertTrue(retreatSpeeds.size() > 8 && retreatSpeeds.get(0) < 0.4
                                && retreatSpeeds.stream().anyMatch(speed -> speed > 0.32),
                        "Accelerate away after absorbing the impact: " + retreatSpeeds);
                helper.assertTrue(retreatTurns.get(0) < 20 && retreatTurns.stream().anyMatch(yaw -> yaw > 25),
                        "Once the nose has clearance it must begin turning during the retreat: " + retreatTurns);
                Vec3 first = retreatCourse.get(0);
                Vec3 last = retreatCourse.get(retreatCourse.size() - 1);
                helper.assertTrue(first.x > 0.45 && last.z < -0.8 && first.dot(last) < 0.8,
                        "The hammer should slide sideways and arc out into open water: " + retreatCourse);
                double facingChange = Math.cos(Math.toRadians(7));
                for (int i = 1; i < retreatCourse.size(); i++) {
                    helper.assertTrue(retreatCourse.get(i - 1).dot(retreatCourse.get(i)) >= facingChange,
                            "The departure should curve over successive ticks: " + retreatCourse);
                }
                helper.assertTrue(bends.stream().anyMatch(bend -> Math.abs(bend.head().yaw()) >= 8
                                && bend.head().yaw() * bend.tail().yaw() < 0
                                && Math.abs(bend.tip().yaw()) < Math.abs(bend.tail().yaw())),
                        "The hammer must lead the rotation as the tail lags behind: " + bends);
            } finally {
                mob.discard();
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
                    ocean.removeBlock(pos, false);
                }
                ocean.setChunkForced(chunk.x, chunk.z, false);
                ocean.setChunkForced(chunk.x, chunk.z - 1, false);
                ocean.setChunkForced(chunk.x + 1, chunk.z, false);
                ocean.setChunkForced(chunk.x + 1, chunk.z - 1, false);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 45)
    public static void hammerheadBacksOutOfExistingHullOverlap(GameTestHelper helper) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        BlockPos start = new BlockPos(1032, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 392);
        ChunkPos chunk = new ChunkPos(start);
        ocean.setChunkForced(chunk.x, chunk.z, true);
        ocean.setChunkForced(chunk.x, chunk.z - 1, true);
        var wall = BlockPos.betweenClosedStream(start.offset(-5, -4, 2), start.offset(5, 4, 3))
                .map(BlockPos::immutable).toList();
        wall.forEach(pos -> ocean.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
        Vec3 spawn = Vec3.atCenterOf(start);
        var mob = ModEntities.HAMMERHEAD.get().create(ocean);
        mob.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z, 0, 0);
        ocean.addFreshEntity(mob);
        helper.runAfterDelay(32, () -> {
            try {
                helper.assertTrue(mob.getZ() < spawn.z - 4,
                        "An existing nose overlap must allow backing away from the wall: " + mob.position());
            } finally {
                mob.discard();
                wall.forEach(pos -> ocean.removeBlock(pos, false));
                ocean.setChunkForced(chunk.x, chunk.z, false);
                ocean.setChunkForced(chunk.x, chunk.z - 1, false);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 40)
    public static void hammerheadAcceleratesAndBrakesDuringOpenWaterTurn(GameTestHelper helper) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        BlockPos start = new BlockPos(968, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 328);
        ChunkPos chunk = new ChunkPos(start);
        ocean.setChunkForced(chunk.x, chunk.z, true);
        ocean.setChunkForced(chunk.x, chunk.z - 1, true);
        Vec3 spawn = Vec3.atCenterOf(start);
        var prey = EntityType.IRON_GOLEM.create(ocean);
        prey.setNoAi(true);
        prey.setNoGravity(true);
        prey.moveTo(spawn.x - 4, spawn.y - prey.getBbHeight() / 2, spawn.z - 14, 0, 0);
        ocean.addFreshEntity(prey);

        var mob = ModEntities.HAMMERHEAD.get().create(ocean);
        mob.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z, 0, 0);
        ocean.addFreshEntity(mob);
        List<Float> yaw = new ArrayList<>();
        List<Double> speed = new ArrayList<>();
        int observationTicks = 22;
        for (int tick = 1; tick <= observationTicks; tick++) {
            helper.runAfterDelay(tick, () -> {
                float heading = mob.getYRot();
                float previous = yaw.isEmpty() ? 0 : yaw.get(yaw.size() - 1);
                if (!yaw.isEmpty() || Math.abs(Mth.wrapDegrees(heading - previous)) > 0.1F) {
                    yaw.add(heading);
                    speed.add(mob.getDeltaMovement().length());
                }
            });
        }
        helper.runAfterDelay(observationTicks + 1, () -> {
            try {
                List<Float> steps = new ArrayList<>();
                float previous = 0;
                for (float heading : yaw) {
                    steps.add(Math.abs(Mth.wrapDegrees(heading - previous)));
                    previous = heading;
                }
                float peak = steps.stream().max(Float::compare).orElse(0F);
                helper.assertTrue(steps.size() >= 15 && peak > 12
                                && steps.get(0) < peak * 0.5F && steps.get(steps.size() - 1) < peak * 0.5F,
                        "The turn should accelerate and then brake: " + steps);
                helper.assertTrue(speed.stream().limit(4).anyMatch(value -> value < 0.15)
                                && speed.get(speed.size() - 1) > 0.4,
                        "It should limit propulsion while facing away and regain speed once aligned: " + speed);
            } finally {
                mob.discard();
                prey.discard();
                ocean.setChunkForced(chunk.x, chunk.z, false);
                ocean.setChunkForced(chunk.x, chunk.z - 1, false);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 40)
    public static void hammerheadChecksTailClearanceBeforeTurning(GameTestHelper helper) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        BlockPos start = new BlockPos(840, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 232);
        ChunkPos chunk = new ChunkPos(start);
        ocean.setChunkForced(chunk.x, chunk.z, true);
        ocean.setChunkForced(chunk.x, chunk.z - 1, true);
        int wallX = start.getX() + 4;
        var obstruction = BlockPos.betweenClosedStream(start.offset(4, -3, -13), start.offset(4, 3, -8))
                .map(BlockPos::immutable).toList();
        obstruction.forEach(pos -> ocean.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
        var prey = EntityType.IRON_GOLEM.create(ocean);
        prey.setNoAi(true);
        prey.setNoGravity(true);
        prey.moveTo(start.getX() - 6.5, start.getY(), start.getZ() + 8.5, 0, 0);
        ocean.addFreshEntity(prey);
        var mob = ModEntities.HAMMERHEAD.get().create(ocean);
        Vec3 spawn = Vec3.atCenterOf(start).add(-0.25, 0, 0);
        mob.moveTo(spawn.x, spawn.y - HammerheadEntity.BODY_HEIGHT / 2, spawn.z, 0, 0);
        ocean.addFreshEntity(mob);
        for (int tick = 1; tick <= 5; tick++) {
            helper.runAfterDelay(tick, () -> {
                // Follow the outboard corner of the tail envelope. The new
                // steering can slide away from the wall while it starts to turn.
                Vec3 tailCorner = mob.bend(1).tailPoint(new Vec3(3.54, 0, -12.18))
                        .xRot(-mob.getXRot() * Mth.DEG_TO_RAD).yRot(-mob.getYRot() * Mth.DEG_TO_RAD)
                        .add(mob.position()).add(0, HammerheadEntity.BODY_HEIGHT / 2, 0);
                helper.assertTrue(tailCorner.x <= wallX + 0.01,
                        "The tail must stay outside the wall while turning: " + tailCorner);
            });
        }
        helper.runAfterDelay(6, () -> {
            helper.assertTrue(mob.getZ() > spawn.z + 0.05, "The obstacle must leave straight swimming clear");
            obstruction.forEach(pos -> ocean.removeBlock(pos, false));
        });
        helper.runAfterDelay(16, () -> {
            try {
                helper.assertTrue(mob.getYRot() > 10, "After removal the same turn should be possible");
            } finally {
                obstruction.forEach(pos -> ocean.removeBlock(pos, false));
                mob.discard();
                prey.discard();
                ocean.setChunkForced(chunk.x, chunk.z, false);
                ocean.setChunkForced(chunk.x, chunk.z - 1, false);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty_16x8x16", templateNamespace = BarotraumaMod.MOD_ID,
            batch = "hammerhead_water", timeoutTicks = 110)
    public static void hammerheadChargesVisiblePreyButCannotAttackThroughStone(GameTestHelper helper) {
        var ocean = helper.getLevel().getServer().getLevel(ModDimensions.SHIPYARD_TEST);
        BlockPos base = new BlockPos(776, -55, ModDimensions.SHIPYARD_TEST_ORIGIN_Z + 184);
        ChunkPos chunk = new ChunkPos(base);
        ocean.setChunkForced(chunk.x, chunk.z, true);
        ocean.setChunkForced(chunk.x, chunk.z - 1, true);
        var wall = BlockPos.betweenClosedStream(base.offset(-4, -4, 0), base.offset(4, 4, 0))
                .map(BlockPos::immutable).toList();
        wall.forEach(pos -> ocean.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
        var victim = EntityType.IRON_GOLEM.create(ocean);
        victim.setNoAi(true);
        victim.setNoGravity(true);
        victim.setHealth(100);
        victim.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 3.5, 0, 0);
        ocean.addFreshEntity(victim);
        var behindWall = ModEntities.HAMMERHEAD.get().create(ocean);
        Vec3 start = Vec3.atCenterOf(base.north(7));
        behindWall.moveTo(start.x, start.y, start.z, 0, 0);
        ocean.addFreshEntity(behindWall);
        var pursuer = ModEntities.HAMMERHEAD.get().create(ocean);
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(victim.getHealth() == 100, "Stone must block Hammerhead attacks");
            behindWall.discard();
            wall.forEach(pos -> ocean.removeBlock(pos, false));
            // Start the clear approach with a slight heading error and no
            // inherited steering from the randomly patrolling first creature.
            pursuer.moveTo(start.x, start.y, start.z, 8, 0);
            ocean.addFreshEntity(pursuer);
        });
        helper.runAfterDelay(80, () -> {
            try {
                helper.assertTrue(!victim.isAlive(),
                        "Visible prey should take the Hammerhead's nose attack: health=" + victim.getHealth()
                                + ", hammerhead position=" + pursuer.position());
            } finally {
                wall.forEach(pos -> ocean.removeBlock(pos, false));
                pursuer.discard();
                victim.discard();
                ocean.setChunkForced(chunk.x, chunk.z, false);
                ocean.setChunkForced(chunk.x, chunk.z - 1, false);
            }
            helper.succeed();
        });
    }
}
