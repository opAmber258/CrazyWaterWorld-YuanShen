package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.Set;
import java.util.UUID;

/**
 * 试航：把建造地块的方块快照拷到 shipyard_test，装配成 VS2 船；返回时拆船并清空测试区。
 *
 * <p>试航只读建造地块，所有损伤/进水/耗材都留在测试副本上；返回不写回。</p>
 */
public final class ShipyardTestService {

    /** 试航船放在水面以下，才能正常受浮力/水压并测试进水。 */
    private static final int TEST_Y = -8;
    private static final int IMMEDIATE_VOLUME_LIMIT = 16384;
    private static final int BATCH_CLEAN_LIMIT = 8192;
    private static final java.util.Queue<CleanTask> CLEAN_QUEUE = new java.util.ArrayDeque<>();
    private static PendingLaunch pendingLaunch;
    private static final java.util.Deque<UUID> TEST_QUEUE = new java.util.ArrayDeque<>();
    private static ShipyardTestScenario activeScenario = ShipyardTestScenario.FREE;
    private static long testStartMs;
    private static double maxTestSpeed;
    private static double minTestDepth;
    private static double testDistance;
    private static net.minecraft.world.phys.Vec3 lastShipPos;
    private static boolean testShipConnected;
    private static boolean testShipSealed;

    public static int queuePosition(UUID playerUuid) {
        int idx = 1;
        for (UUID u : TEST_QUEUE) {
            if (u.equals(playerUuid)) {
                return idx;
            }
            idx++;
        }
        return -1;
    }

    private static boolean enqueueBusy(ServerPlayer player) {
        UUID id = player.getUUID();
        if (!TEST_QUEUE.contains(id)) {
            TEST_QUEUE.addLast(id);
        }
        int pos = queuePosition(id);
        player.displayClientMessage(Component.literal(
                "试航通道占用中，已加入排队（第 " + pos + " 位，预计约 " + (pos * 30) + " 秒）")
                .withStyle(ChatFormatting.YELLOW), false);
        return false;
    }

    private record PendingLaunch(java.util.UUID playerUuid, ServerLevel testLevel,
                                 StructureTemplate template, BlockPos origin,
                                 int sizeX, int sizeY, int sizeZ) {
    }

    private ShipyardTestService() {
    }

    public static boolean start(ServerPlayer player) {
        return start(player, ShipyardTestScenario.FREE);
    }

    public static boolean start(ServerPlayer player, ShipyardTestScenario scenario) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            player.displayClientMessage(Component.translatable("shipyard.test.only_editor")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (pendingLaunch != null) {
            return enqueueBusy(player);
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        if (data.testOwner() != null) {
            if (VsPilot.hasShip()) {
                return enqueueBusy(player);
            }
            // 上次异常退出/重启后可能留下“有锁但没船”的脏状态，直接释放。
            data.endTest();
        }
        activeScenario = scenario == null ? ShipyardTestScenario.FREE : scenario;
        TEST_QUEUE.remove(player.getUUID());
        if (VsPilot.hasShip()) {
            player.displayClientMessage(Component.translatable("shipyard.test.ship_exists")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
        if (plot == null || plot.roleOf(player.getUUID()) == null) {
            player.displayClientMessage(Component.literal("试航失败：未找到当前造船厂地块。")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ShipyardServer.flushDirtyCoresNow();
        if (!plot.onboarded) {
            plot.onboarded = true;
            data.setDirty();
        }
        ShipyardValidator.Report report = ShipyardValidator.validate(level, plot);
        testShipConnected = report.connected();
        testShipSealed = report.sealed();
        if (!report.connected()) {
            player.displayClientMessage(Component.translatable("shipyard.test.disconnected")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ServerLevel test = server.getLevel(ModDimensions.SHIPYARD_TEST);
        if (test == null) {
            player.displayClientMessage(Component.translatable("shipyard.test.no_level")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }

        int minX = plot.minX;
        int minZ = plot.minZ;
        int minY = plot.originY();
        int sizeX = Math.max(1, plot.maxX - minX + 1);
        int sizeY = Math.max(1, plot.maxY - minY + 1);
        int sizeZ = Math.max(1, plot.maxZ - minZ + 1);
        if (sizeY > 300) {
            player.displayClientMessage(Component.translatable("shipyard.test.too_tall")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, new BlockPos(minX, minY, minZ),
                new Vec3i(sizeX, sizeY, sizeZ), false, Blocks.AIR);
        int originY = Math.max(ModDimensions.SHIPYARD_TEST_WATER_BOTTOM_Y + 8,
                Math.min(TEST_Y, ModDimensions.SHIPYARD_TEST_WATER_TOP_Y - sizeY - 6));
        BlockPos origin = new BlockPos(ModDimensions.SHIPYARD_TEST_ORIGIN_X - sizeX / 2,
                originY, ModDimensions.SHIPYARD_TEST_ORIGIN_Z - sizeZ / 2);
        net.minecraft.nbt.CompoundTag rebasedTag = template.save(new net.minecraft.nbt.CompoundTag());
        ShipyardStructureIO.rebaseBlockEntityTags(rebasedTag,
                origin.getX() - minX, origin.getY() - minY, origin.getZ() - minZ);
        // 试航前按本船专属出厂预设自动补齐空反应堆燃料、未接线设备与基础仓库物资（不覆盖玩家已有配置）。
        ShipyardShipPreset preset = ShipyardShipPreset.resolveForShipId(plot.shipId);
        ShipyardShipPresetService.applyToStructureTag(rebasedTag, origin, preset, false);
        template.load(level.holderLookup(net.minecraft.core.registries.Registries.BLOCK), rebasedTag);

        // 两阶段起航：先把前置清场全部做完，再 placeInWorld + launch，
        // 避免大船分 tick 清场任务在 launch 之后把刚挂载的声纳/泵/堆/引擎交互代理删掉。
        ShipGeometry.Bounds clearBounds = new ShipGeometry.Bounds(
                origin.getX() - 2, origin.getY() - 4, origin.getZ() - 2,
                origin.getX() + sizeX + 1, origin.getY() + sizeY + 1, origin.getZ() + sizeZ + 1);
        clear(test, clearBounds);

        PendingLaunch launch = new PendingLaunch(player.getUUID(), test, template, origin, sizeX, sizeY, sizeZ);
        if (!CLEAN_QUEUE.isEmpty()) {
            pendingLaunch = launch;
            player.displayClientMessage(Component.literal("正在分批清理试航海域，清理完成后自动起航…")
                    .withStyle(ChatFormatting.AQUA), false);
            return true;
        }
        return finishLaunch(server, launch);
    }

    private static boolean finishLaunch(MinecraftServer server, PendingLaunch launch) {
        ServerPlayer player = server.getPlayerList().getPlayer(launch.playerUuid());
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        if (player == null || shipyard == null) {
            return false;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        if (VsPilot.hasShip()) {
            player.displayClientMessage(Component.translatable("shipyard.test.ship_exists")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ServerLevel test = launch.testLevel();
        BlockPos origin = launch.origin();
        int sizeX = launch.sizeX();
        int sizeY = launch.sizeY();
        int sizeZ = launch.sizeZ();

        // 试航维度采用模组空气海域（OceanEnvironment 假水），放船前清理旧存档可能残留的真实水方块。
        scrubLegacyWaterAround(test, origin, sizeX, sizeZ, 24);
        launch.template().placeInWorld(test, origin, origin, new StructurePlaceSettings(),
                test.random, Block.UPDATE_ALL);

        BlockPos mid = origin.offset(sizeX / 2, sizeY / 2, sizeZ / 2);
        var cores = ShipCores.coresNear(test, mid, Math.max(96.0D, Math.max(sizeX, sizeZ)));
        if (cores.isEmpty()) {
            clear(test, new ShipGeometry.Bounds(origin.getX() - 2, origin.getY() - 4, origin.getZ() - 2,
                    origin.getX() + sizeX + 1, origin.getY() + sizeY + 1, origin.getZ() + sizeZ + 1));
            player.displayClientMessage(Component.translatable("shipyard.test.no_core")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        // 与 ShipyardValidator 一致：取距离船体中心最近的核心，而非盲取 cores.get(0)。
        var core = cores.stream()
                .min(java.util.Comparator.comparingDouble(c -> c.getBlockPos().distSqr(mid)))
                .orElse(cores.get(0));
        ShipGeometry.Bounds testBounds = new ShipGeometry.Bounds(
                origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + sizeX - 1, origin.getY() + sizeY - 1, origin.getZ() + sizeZ - 1);
        String result;
        try {
            core.setScanBounds(testBounds);
            ShipState state = core.rescan(test);
            Set<BlockPos> blocks = state.collectBlocks(test);
            result = VsPilot.launch(test, blocks, state, core.getBlockPos());
        } catch (RuntimeException e) {
            // 装配中途异常时尽量拆掉半成品；仅在拆船失败且实船仍在时保留试航锁以便 stop/OP 回收。
            if (VsPilot.hasShip()) {
                try {
                    VsPilot.dock(test, true);
                } catch (RuntimeException ignored) {
                }
            }
            if (VsPilot.hasShip()) {
                data.beginTest(player.getUUID(), origin.getX(), origin.getY(), origin.getZ(),
                        origin.getX() + sizeX - 1, origin.getY() + sizeY - 1, origin.getZ() + sizeZ - 1);
            } else {
                data.endTest();
            }
            clear(test, new ShipGeometry.Bounds(origin.getX() - 2, origin.getY() - 4, origin.getZ() - 2,
                    origin.getX() + sizeX + 1, origin.getY() + sizeY + 1, origin.getZ() + sizeZ + 1));
            player.displayClientMessage(Component.translatable("shipyard.test.failed",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (VsPilot.hasShip()) {
            data.beginTest(player.getUUID(), origin.getX(), origin.getY(), origin.getZ(),
                    origin.getX() + sizeX - 1, origin.getY() + sizeY - 1, origin.getZ() + sizeZ - 1);
            testStartMs = System.currentTimeMillis();
            maxTestSpeed = 0.0D;
            minTestDepth = origin.getY();
            testDistance = 0.0D;
            lastShipPos = VsPilot.shipPosition();
            BlockPos spawn = core.getBlockPos().above(3);
            player.teleportTo(test, spawn.getX() + 0.5D, spawn.getY(), spawn.getZ() + 0.5D,
                    player.getYRot(), player.getXRot());
            player.displayClientMessage(Component.translatable("shipyard.test.started", result), false);
            player.displayClientMessage(Component.literal("试航剧本：" + activeScenario.label + " — " + activeScenario.objective)
                    .withStyle(ChatFormatting.AQUA), false);
            return true;
        }
        clear(test, new ShipGeometry.Bounds(origin.getX() - 2, origin.getY() - 4, origin.getZ() - 2,
                origin.getX() + sizeX + 1, origin.getY() + sizeY + 1, origin.getZ() + sizeZ + 1));
        player.displayClientMessage(Component.translatable("shipyard.test.failed", result)
                .withStyle(ChatFormatting.RED), false);
        return false;
    }

    public static boolean stop(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        ServerLevel test = server.getLevel(ModDimensions.SHIPYARD_TEST);
        if (shipyard == null || test == null) {
            player.displayClientMessage(Component.translatable("shipyard.test.no_level")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        boolean isOwner = data.testOwner() != null && data.testOwner().equals(player.getUUID());
        boolean isOp = player.hasPermissions(2);
        boolean stuckWithoutShip = !VsPilot.hasShip()
                && player.level().dimension().equals(ModDimensions.SHIPYARD_TEST);
        boolean orphanRecovery = data.testOwner() == null && VsPilot.hasShip()
                && (player.level().dimension().equals(ModDimensions.SHIPYARD_TEST) || isOp);
        if (!isOwner && !isOp && !orphanRecovery && !stuckWithoutShip) {
            player.displayClientMessage(Component.translatable("shipyard.test.not_owner")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        // 非 owner 玩家在无船状态下滞留试航维度时，直接安全送回各自地块/主世界。
        if (stuckWithoutShip && !isOwner && !isOp && data.testOwner() == null) {
            teleportBackSafely(server, shipyard, data, player);
            player.displayClientMessage(Component.translatable("shipyard.test.stopped"), false);
            return true;
        }
        // dock 之前记下船当前的位置/尺寸：船可能已经驶离起点很远。
        var shipState = VsPilot.state();
        var shipPos = VsPilot.shipPosition();
        int shipRadius = 36;
        if (shipState != null && shipState.scanBounds() != null) {
            var bounds = shipState.scanBounds();
            shipRadius = Math.max(bounds.sizeX(),
                    Math.max(bounds.sizeY(), bounds.sizeZ())) / 2 + 12;
        }
        if (VsPilot.hasShip()) {
            String result = VsPilot.dock(test, true);
            player.displayClientMessage(Component.literal(result).withStyle(ChatFormatting.GRAY), false);
            if (VsPilot.hasShip()) {
                // 拆船失败时保留 testOwner，否则之后 start 会报 ship_exists、stop 又会报 not_owner。
                player.displayClientMessage(Component.translatable("shipyard.test.stop_failed")
                        .withStyle(ChatFormatting.RED), false);
                return false;
            }
        }
        // 起点区域 + 船最后所在区域收窄外扩范围（±12格），避免百万格盲扫拖慢二次起航。
        cleanupTestArea(test, data, shipPos, shipRadius);
        // 测试维度只应该存在测试船和玩家；每个玩家送回各自地块（无地块则送主世界出生点），不再塞进他人地块或虚空。
        java.util.List<net.minecraft.world.entity.Entity> entities = new java.util.ArrayList<>();
        test.getAllEntities().forEach(entities::add);
        for (net.minecraft.world.entity.Entity entity : entities) {
            if (entity instanceof ServerPlayer other) {
                teleportBackSafely(server, shipyard, data, other);
            } else {
                entity.discard();
            }
        }
        data.endTest();
        if (player.level().dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            teleportBackSafely(server, shipyard, data, player);
        }
        player.displayClientMessage(Component.translatable("shipyard.test.stopped"), false);
        if (testStartMs > 0L) {
            long dur = Math.max(1000L, System.currentTimeMillis() - testStartMs);
            ShipyardTestScenario.ScoreReport score = ShipyardTestScenario.evaluate(
                    activeScenario, testShipConnected, testShipSealed, dur, maxTestSpeed, minTestDepth, testDistance);
            player.displayClientMessage(Component.literal("试航评分：" + score.summaryText())
                    .withStyle(ChatFormatting.GOLD), false);
            ShipyardSavedData.Plot ownPlot = data.plot(player.getUUID());
            if (ownPlot != null && ShipLibrary.validId(ownPlot.shipId)) {
                java.nio.file.Path dir = ShipLibrary.directory(ownPlot.shipId);
                ShipLibrary.Entry old = ShipLibrary.readMeta(dir);
                if (old != null && !old.sample()) {
                    ShipLibrary.writeMeta(dir, new ShipLibrary.Entry(
                            old.id(), old.name(), old.sizeX(), old.sizeY(), old.sizeZ(), old.blocks(),
                            old.devices(), old.modified(), old.directory(), old.ownerUuid(), old.ownerName(),
                            old.verified(), old.tag(), old.sample(), score.totalScore(), activeScenario.label));
                }
            }
            testStartMs = 0L;
        }
        while (!TEST_QUEUE.isEmpty()) {
            UUID nextId = TEST_QUEUE.pollFirst();
            ServerPlayer nextPlayer = server.getPlayerList().getPlayer(nextId);
            if (nextPlayer != null && nextPlayer.level().dimension().equals(ModDimensions.SHIPYARD)) {
                nextPlayer.displayClientMessage(Component.literal("轮到你试航了，正在自动起航…")
                        .withStyle(ChatFormatting.AQUA), false);
                server.execute(() -> start(nextPlayer));
                break;
            }
        }
        return true;
    }

    private static void teleportBackSafely(MinecraftServer server, ServerLevel shipyard,
                                           ShipyardSavedData data, ServerPlayer target) {
        ShipyardSavedData.Plot ownPlot = data.plot(target.getUUID());
        if (ownPlot != null) {
            BlockPos center = ShipyardPlot.center(ownPlot);
            target.teleportTo(shipyard, center.getX() + 0.5D, center.getY() + 2.0D,
                    center.getZ() + 0.5D, 0.0F, 15.0F);
            ModNetwork.sendToPlayer(target, ShipyardStatePacket.of(ownPlot));
            return;
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        target.teleportTo(overworld, spawn.getX() + 0.5D, spawn.getY() + 1.0D,
                spawn.getZ() + 0.5D, 0.0F, 0.0F);
    }

    /**
     * 清理试航维度旧区块里遗留的原版真实水方块，将其转为空气海域（模组假水由 OceanEnvironment 接管）。
     *
     * <p>直接按 {@code LevelChunkSection} 扫描并跳过纯空气段，新区块零开销、旧区块微秒级清完。</p>
     */
    public static int scrubLegacyWaterInChunk(ServerLevel level, net.minecraft.world.level.chunk.LevelChunk chunk) {
        if (level == null || chunk == null || !ModDimensions.SHIPYARD_TEST.equals(level.dimension())) {
            return 0;
        }
        BlockState air = Blocks.AIR.defaultBlockState();
        net.minecraft.world.level.chunk.LevelChunkSection[] sections = chunk.getSections();
        int minBuildY = chunk.getMinBuildHeight();
        int removed = 0;
        for (int si = 0; si < sections.length; si++) {
            var section = sections[si];
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            int baseY = minBuildY + (si << 4);
            if (baseY > ModDimensions.SHIPYARD_TEST_WATER_TOP_Y) {
                continue;
            }
            for (int ly = 0; ly < 16; ly++) {
                int worldY = baseY + ly;
                if (worldY <= minBuildY || worldY > ModDimensions.SHIPYARD_TEST_WATER_TOP_Y) {
                    continue;
                }
                for (int lz = 0; lz < 16; lz++) {
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState st = section.getBlockState(lx, ly, lz);
                        if (st.is(Blocks.WATER) || st.is(Blocks.BUBBLE_COLUMN)) {
                            section.setBlockState(lx, ly, lz, air, false);
                            removed++;
                        }
                    }
                }
            }
        }
        if (removed > 0) {
            chunk.setUnsaved(true);
        }
        return removed;
    }

    private static void scrubLegacyWaterAround(ServerLevel level, BlockPos origin, int sizeX, int sizeZ, int margin) {
        int minCx = (origin.getX() - margin) >> 4;
        int maxCx = (origin.getX() + sizeX + margin) >> 4;
        int minCz = (origin.getZ() - margin) >> 4;
        int maxCz = (origin.getZ() + sizeZ + margin) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                if (level.hasChunk(cx, cz)) {
                    scrubLegacyWaterInChunk(level, level.getChunk(cx, cz));
                }
            }
        }
    }

    public static void clearTestArea(MinecraftServer server, ShipyardSavedData data) {
        if (server == null || data == null) {
            return;
        }
        ServerLevel test = server.getLevel(ModDimensions.SHIPYARD_TEST);
        if (test == null) {
            return;
        }
        cleanupTestArea(test, data, null, 36);
    }

    public static void cleanupTestArea(ServerLevel test, ShipyardSavedData data,
                                       net.minecraft.world.phys.Vec3 shipPos, int shipRadius) {
        if (test == null || data == null) {
            return;
        }
        clear(test, new ShipGeometry.Bounds(data.testOriginX() - 12, data.testOriginY() - 8,
                data.testOriginZ() - 12, data.testMaxX() + 12, data.testMaxY() + 12,
                data.testMaxZ() + 12));
        if (shipPos != null) {
            int cx = (int) Math.floor(shipPos.x);
            int cy = (int) Math.floor(shipPos.y);
            int cz = (int) Math.floor(shipPos.z);
            int midX = (data.testOriginX() + data.testMaxX()) / 2;
            int midY = (data.testOriginY() + data.testMaxY()) / 2;
            int midZ = (data.testOriginZ() + data.testMaxZ()) / 2;
            if (Math.abs(cx - midX) > 12 || Math.abs(cy - midY) > 12 || Math.abs(cz - midZ) > 12) {
                int r = Math.max(24, shipRadius);
                clear(test, new ShipGeometry.Bounds(cx - r, cy - r, cz - r,
                        cx + r, cy + r, cz + r));
            }
        }
    }

    public static void clearPendingCleanups() {
        CLEAN_QUEUE.clear();
        TEST_QUEUE.clear();
        pendingLaunch = null;
        activeScenario = ShipyardTestScenario.FREE;
        testStartMs = 0L;
        maxTestSpeed = 0.0D;
        minTestDepth = 0.0D;
        testDistance = 0.0D;
        lastShipPos = null;
        testShipConnected = false;
        testShipSealed = false;
    }

    public static void cancelPendingLaunch(java.util.UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        TEST_QUEUE.remove(playerUuid);
        if (pendingLaunch != null && playerUuid.equals(pendingLaunch.playerUuid())) {
            pendingLaunch = null;
        }
    }

    public static void tickCleanup() {
        int budget = BATCH_CLEAN_LIMIT;
        BlockState air = Blocks.AIR.defaultBlockState();
        while (budget > 0 && !CLEAN_QUEUE.isEmpty()) {
            CleanTask task = CLEAN_QUEUE.peek();
            budget -= task.step(budget, air);
            if (task.done()) {
                CLEAN_QUEUE.poll();
            }
        }
        if (VsPilot.hasShip() && testStartMs > 0L) {
            var pos = VsPilot.shipPosition();
            if (pos != null) {
                minTestDepth = Math.min(minTestDepth, pos.y);
                if (lastShipPos != null) {
                    testDistance += pos.distanceTo(lastShipPos);
                }
                lastShipPos = pos;
            }
            var vel = VsPilot.shipVelocity();
            if (vel != null) {
                maxTestSpeed = Math.max(maxTestSpeed, vel.length());
            }
        }
        if (CLEAN_QUEUE.isEmpty() && pendingLaunch != null) {
            PendingLaunch ready = pendingLaunch;
            pendingLaunch = null;
            MinecraftServer server = ready.testLevel().getServer();
            finishLaunch(server, ready);
        }
    }

    private static void clear(ServerLevel level, ShipGeometry.Bounds bounds) {
        // 最底层是试航海域的石底，绝不能当成船体清掉。
        int minY = Math.max(bounds.minY(), level.getMinBuildHeight() + 1);
        long volume = Math.max(1L, (long) (bounds.maxX() - bounds.minX() + 1)
                * (bounds.maxY() - minY + 1)
                * (bounds.maxZ() - bounds.minZ() + 1));
        if (volume <= IMMEDIATE_VOLUME_LIMIT) {
            BlockState air = Blocks.AIR.defaultBlockState();
            for (BlockPos pos : BlockPos.betweenClosed(bounds.minX(), minY, bounds.minZ(),
                    bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
                clearCell(level, pos, air);
            }
            return;
        }
        CLEAN_QUEUE.add(new CleanTask(level, bounds.minX(), minY, bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ()));
    }

    private static void clearCell(ServerLevel level, BlockPos pos, BlockState air) {
        BlockState current = level.getBlockState(pos);
        if (current.isAir()) {
            return;
        }
        // 试航维度为空气海域（模组假水），清船及清理旧水统一恢复为空气。
        level.setBlock(pos, air, Block.UPDATE_CLIENTS);
    }

    private static final class CleanTask {
        private final ServerLevel level;
        private final int minX, minY, minZ, maxX, maxY, maxZ;
        private int x, y, z;
        private boolean done;

        CleanTask(ServerLevel level, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.level = level;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.x = minX;
            this.y = minY;
            this.z = minZ;
            this.done = minX > maxX || minY > maxY || minZ > maxZ;
        }

        int step(int limit, BlockState water) {
            int count = 0;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            while (!done && count < limit) {
                cursor.set(x, y, z);
                clearCell(level, cursor, water);
                count++;
                if (++x > maxX) {
                    x = minX;
                    if (++z > maxZ) {
                        z = minZ;
                        if (++y > maxY) {
                            done = true;
                        }
                    }
                }
            }
            return count;
        }

        boolean done() {
            return done;
        }
    }
}
