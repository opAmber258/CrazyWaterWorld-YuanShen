package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.ChatFormatting;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * 造船厂入口/出口与地块分配。
 *
 * <p>首版用命令做入口兜底；编辑器 UI 接入后走同一套方法。</p>
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID)
public final class ShipyardManager {

    private static final java.util.Set<java.util.UUID> WAS_SPECTATOR = new java.util.HashSet<>();

    private ShipyardManager() {
    }

    /** 试航维度旧存档迁移：加载到残留原版水方块的旧区块时立即洗清为空气海域（模组假水）。 */
    @SubscribeEvent
    public static void onShipyardTestChunkLoad(net.minecraftforge.event.level.ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel serverLevel
                && ModDimensions.SHIPYARD_TEST.equals(serverLevel.dimension())
                && event.getChunk() instanceof net.minecraft.world.level.chunk.LevelChunk levelChunk) {
            ShipyardTestService.scrubLegacyWaterInChunk(serverLevel, levelChunk);
        }
    }

    /** 造船厂与试航海域严禁刷出或加载原版怪物/野生生物；造船厂内禁止掉落物（ItemEntity）存在。 */
    @SubscribeEvent
    public static void onEntityJoinShipyard(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        ResourceKey<Level> dim = event.getLevel().dimension();
        if (dim.equals(ModDimensions.SHIPYARD) && event.getEntity() instanceof net.minecraft.world.entity.item.ItemEntity itemEntity) {
            net.minecraft.world.item.ItemStack stack = itemEntity.getItem();
            if (!stack.isEmpty() && event.getLevel() instanceof ServerLevel serverLevel) {
                net.minecraft.world.entity.player.Player nearest = serverLevel.getNearestPlayer(itemEntity, 12.0D);
                if (nearest instanceof ServerPlayer sp && !sp.isCreative()) {
                    if (!sp.getInventory().add(stack.copy())) {
                        sp.displayClientMessage(Component.literal("背包已满，部分容器/方块掉落未能收入").withStyle(ChatFormatting.YELLOW), true);
                    }
                }
            }
            event.setCanceled(true);
            return;
        }
        if (!dim.equals(ModDimensions.SHIPYARD) && !dim.equals(ModDimensions.SHIPYARD_TEST)) {
            return;
        }
        if (isUnwantedShipyardMob(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** 造船厂内丢弃物品直接拦截，不在地上生成掉落物实体；生存模式下归还背包避免误丢。 */
    @SubscribeEvent
    public static void onItemToss(net.minecraftforge.event.entity.item.ItemTossEvent event) {
        if (event.getPlayer() != null && !event.getPlayer().level().isClientSide()
                && event.getPlayer().level().dimension().equals(ModDimensions.SHIPYARD)) {
            if (!event.getPlayer().isCreative() && event.getEntity() != null) {
                net.minecraft.world.item.ItemStack stack = event.getEntity().getItem();
                if (!stack.isEmpty() && !event.getPlayer().getInventory().add(stack.copy())) {
                    if (event.getPlayer() instanceof ServerPlayer sp) {
                        sp.displayClientMessage(Component.literal("背包已满，造船厂内禁止丢弃物品").withStyle(ChatFormatting.YELLOW), true);
                    }
                }
            }
            event.setCanceled(true);
        }
    }

    private static boolean isUnwantedShipyardMob(net.minecraft.world.entity.Entity entity) {
        return entity instanceof net.minecraft.world.entity.Mob
                && !(entity instanceof com.opamb.barotrauma.entity.TrainingDummyEntity)
                && !(entity instanceof com.opamb.barotrauma.entity.NpcEntity);
    }

    public static void purgeUnwantedMobs(ServerLevel level) {
        if (level == null) {
            return;
        }
        boolean isShipyard = level.dimension().equals(ModDimensions.SHIPYARD);
        java.util.List<net.minecraft.world.entity.Entity> discardList = new java.util.ArrayList<>();
        for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
            if (isUnwantedShipyardMob(entity)
                    || (isShipyard && entity instanceof net.minecraft.world.entity.item.ItemEntity)) {
                discardList.add(entity);
            }
        }
        for (net.minecraft.world.entity.Entity entity : discardList) {
            entity.discard();
        }
        if (isShipyard) {
            purgeStrayPhysicsShips(level);
        }
    }

    /** 清理造船厂编辑维度中任何残留的 VS2 孤儿物理船（编辑维度不允许存在物理船）。 */
    public static int purgeStrayPhysicsShips(ServerLevel level) {
        if (level == null || !level.dimension().equals(ModDimensions.SHIPYARD)
                || !com.opamb.barotrauma.ship.vs.VsSupport.available()) {
            return 0;
        }
        int purged = com.opamb.barotrauma.ship.vs.VsBridge.purgeShipsInLevel(level);
        if (purged > 0) {
            BarotraumaMod.LOGGER.info("[shipyard] 已自动清理造船厂维度中残留的 {} 艘 VS2 物理船", purged);
        }
        return purged;
    }

    public static boolean isStandaloneShipyard(MinecraftServer server) {
        if (server == null) {
            return false;
        }
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        ShipyardSavedData data = shipyard != null ? ShipyardSavedData.get(shipyard) : null;
        if (data != null && data.isStandalone()) {
            return true;
        }
        boolean matched = "潜渊症 · 独立造船厂".equals(server.getWorldData().getLevelName());
        if (!matched) {
            java.nio.file.Path root = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
            if (root != null) {
                java.nio.file.Path norm = root.toAbsolutePath().normalize();
                matched = norm.getFileName() != null && "barotrauma_shipyard".equals(norm.getFileName().toString());
            }
        }
        if (matched && data != null) {
            data.markStandalone();
        }
        return matched;
    }

    /** 玩家重进存档时若仍在船厂，补发地块状态；若滞留在无活跃试航的试航海域，自动安全送回船厂。 */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (isStandaloneShipyard(server) && !level.dimension().equals(ModDimensions.SHIPYARD)
                && !level.dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            server.execute(() -> enter(player));
            return;
        }
        if (level.dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            ServerLevel shipyard = server == null ? null : server.getLevel(ModDimensions.SHIPYARD);
            boolean activeOwner = shipyard != null
                    && player.getUUID().equals(ShipyardSavedData.get(shipyard).testOwner())
                    && com.opamb.barotrauma.ship.vs.VsPilot.hasShip();
            if (!activeOwner) {
                // 服务器重启或试航已结束，不能把玩家丢在空试航海里。
                if (!enter(player)) {
                    leave(player);
                }
            }
            return;
        }
        if (!level.dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        purgeUnwantedMobs(level);
        if (server != null) {
            // VS2 部分历史刚体在世界首 tick 后才懒加载进 shipWorld，延迟 1 tick 再补清一次确保彻底清除。
            server.execute(() -> purgeStrayPhysicsShips(level));
        }
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
        if (plot != null) {
            ShipyardPlot.refreshPlatformLight(level, ShipyardPlot.center(plot), 32);
            grantShipyardFlight(player);
            if (player.isDeadOrDying() || player.getHealth() <= 0.0F) {
                player.setHealth(player.getMaxHealth());
            }
            if (player.getY() < plot.originY() - 1.0D || !ShipyardServer.insidePlot(plot, player.blockPosition())) {
                rescueToPlot(player, level, plot);
            } else if (!player.onGround() && player.getAbilities().mayfly && !player.getAbilities().flying) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            }
            com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                    com.opamb.barotrauma.network.ShipyardStatePacket.of(plot));
        }
    }

    /** 造船厂内免疫虚空/创造模式意外死亡，掉出安全区时自动拉回地块中心。 */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onLivingAttack(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        if (player.isCreative() || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)
                || event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FALL)) {
            event.setCanceled(true);
            if (event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
                    || player.getY() < ModDimensions.SHIPYARD_PLOT_Y - 1) {
                rescueToPlot(player);
            }
        }
    }

    /** 造船厂台面往低一格（Y=63，视觉仍为虚空）即世界最低可站立平面，不允许再往下落。 */
    @SubscribeEvent
    public static void onPlayerTick(net.minecraftforge.event.TickEvent.PlayerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END
                || event.player.level().isClientSide()
                || !(event.player instanceof ServerPlayer player)
                || !player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        double floorY = ModDimensions.SHIPYARD_PLOT_Y - 1.0D;
        // 兼容旧存档已生成的虚空区块：仅在台面外围且玩家接近地面时每 5 tick 补一层隐形屏障
        if (player.tickCount % 5 == 0 && player.getY() <= ModDimensions.SHIPYARD_PLOT_Y + 4.0D) {
            ServerLevel level = player.serverLevel();
            int px = net.minecraft.util.Mth.floor(player.getX());
            int pz = net.minecraft.util.Mth.floor(player.getZ());
            ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
            int ox = plot != null ? plot.originX() : ModDimensions.SHIPYARD_ORIGIN_X;
            int oz = plot != null ? plot.originZ() : 0;
            if (Math.abs(px - ox) > 31 || Math.abs(pz - oz) > 31) {
                int by = ModDimensions.SHIPYARD_PLOT_Y - 2;
                BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        cursor.set(px + dx, by, pz + dz);
                        if (level.isLoaded(cursor) && level.getBlockState(cursor).isAir()) {
                            level.setBlock(cursor, net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState(), 2);
                        }
                    }
                }
            }
        }
        if (player.getY() < floorY - 0.05D) {
            player.resetFallDistance();
            player.setDeltaMovement(player.getDeltaMovement().x, 0.0D, player.getDeltaMovement().z);
            player.teleportTo(player.serverLevel(), player.getX(), floorY,
                    player.getZ(), player.getYRot(), player.getXRot());
        }
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void onLivingDeath(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        event.setCanceled(true);
        player.setHealth(player.getMaxHealth());
        rescueToPlot(player);
    }

    private static void rescueToPlot(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
        if (plot != null) {
            rescueToPlot(player, level, plot);
        }
    }

    private static double safeStandingY(ServerLevel level, BlockPos center) {
        int startY = Math.max(center.getY() + 1, level.getMinBuildHeight() + 2);
        int maxY = Math.min(level.getMaxBuildHeight() - 2, center.getY() + 48);
        for (int y = startY; y <= maxY; y++) {
            BlockPos feet = new BlockPos(center.getX(), y, center.getZ());
            if (!level.getBlockState(feet).blocksMotion()
                    && !level.getBlockState(feet.above()).blocksMotion()) {
                return y;
            }
        }
        return center.getY() + 2.0D;
    }

    private static void rescueToPlot(ServerPlayer player, ServerLevel level, ShipyardSavedData.Plot plot) {
        BlockPos center = ShipyardPlot.center(plot);
        player.resetFallDistance();
        player.teleportTo(level, center.getX() + 0.5D, safeStandingY(level, center),
                center.getZ() + 0.5D, player.getYRot(), player.getXRot());
        grantShipyardFlight(player);
        if (player.getAbilities().mayfly) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        WAS_SPECTATOR.clear();
        MinecraftServer server = event.getServer();
        ServerLevel shipyard = server == null ? null : server.getLevel(ModDimensions.SHIPYARD);
        if (shipyard != null) {
            ShipyardSavedData data = ShipyardSavedData.get(shipyard);
            if (data.testOwner() != null) {
                ServerLevel test = server.getLevel(ModDimensions.SHIPYARD_TEST);
                net.minecraft.world.phys.Vec3 shipPos = null;
                int shipRadius = 36;
                if (test != null && com.opamb.barotrauma.ship.vs.VsPilot.hasShip()) {
                    var shipState = com.opamb.barotrauma.ship.vs.VsPilot.state();
                    shipPos = com.opamb.barotrauma.ship.vs.VsPilot.shipPosition();
                    if (shipState != null && shipState.scanBounds() != null) {
                        var bounds = shipState.scanBounds();
                        shipRadius = Math.max(bounds.sizeX(), Math.max(bounds.sizeY(), bounds.sizeZ())) / 2 + 12;
                    }
                    try {
                        com.opamb.barotrauma.ship.vs.VsPilot.dock(test, true);
                    } catch (RuntimeException ignored) {
                    }
                }
                ShipyardTestService.cleanupTestArea(test, data, shipPos, shipRadius);
                data.endTest();
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        // 撤销历史是会话级的；登录进另一个存档后旧坐标不能继续生效。
        ShipyardServer.clearPlayer(event.getEntity().getUUID());
        ShipyardTestService.cancelPendingLaunch(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer sp) {
            // 登出前撤销船厂临时飞行权限并恢复观察者模式（内部负责清理 WAS_SPECTATOR），
            // 避免提前删除记录导致观察者模式无法恢复或 mayfly 写入玩家 NBT 泄漏到主世界。
            restoreNormalFlight(sp);
        } else {
            WAS_SPECTATOR.remove(event.getEntity().getUUID());
        }
        MinecraftServer server = event.getEntity().getServer();
        ServerLevel shipyard = server == null ? null : server.getLevel(ModDimensions.SHIPYARD);
        if (shipyard != null) {
            ShipyardSavedData data = ShipyardSavedData.get(shipyard);
            data.releaseWriteLocksOwnedBy(event.getEntity().getUUID());
            if (event.getEntity().getUUID().equals(data.testOwner())) {
                ServerLevel test = server.getLevel(ModDimensions.SHIPYARD_TEST);
                net.minecraft.world.phys.Vec3 shipPos = null;
                int shipRadius = 36;
                if (test != null && com.opamb.barotrauma.ship.vs.VsPilot.hasShip()) {
                    var shipState = com.opamb.barotrauma.ship.vs.VsPilot.state();
                    shipPos = com.opamb.barotrauma.ship.vs.VsPilot.shipPosition();
                    if (shipState != null && shipState.scanBounds() != null) {
                        var bounds = shipState.scanBounds();
                        shipRadius = Math.max(bounds.sizeX(), Math.max(bounds.sizeY(), bounds.sizeZ())) / 2 + 12;
                    }
                    try {
                        com.opamb.barotrauma.ship.vs.VsPilot.dock(test, true);
                    } catch (RuntimeException ignored) {
                    }
                }
                if (!com.opamb.barotrauma.ship.vs.VsPilot.hasShip()) {
                    ShipyardTestService.cleanupTestArea(test, data, shipPos, shipRadius);
                    data.endTest();
                    if (test != null) {
                        for (ServerPlayer other : new java.util.ArrayList<>(test.players())) {
                            ShipyardSavedData.Plot ownPlot = data.plot(other.getUUID());
                            if (ownPlot != null) {
                                BlockPos center = ShipyardPlot.center(ownPlot);
                                other.teleportTo(shipyard, center.getX() + 0.5D, center.getY() + 2.0D,
                                        center.getZ() + 0.5D, 0.0F, 15.0F);
                            } else {
                                ServerLevel overworld = server.overworld();
                                BlockPos spawn = overworld.getSharedSpawnPos();
                                other.teleportTo(overworld, spawn.getX() + 0.5D, spawn.getY() + 1.0D,
                                        spawn.getZ() + 0.5D, 0.0F, 0.0F);
                            }
                        }
                    }
                }
            }
        }
    }

    /** 任意途径离开造船厂（/tp、死亡重生、他模组传送等）都必须回收临时飞行权限，避免生存模式飞行泄漏。 */
    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getFrom().equals(ModDimensions.SHIPYARD) && !event.getTo().equals(ModDimensions.SHIPYARD)) {
            ShipyardTestService.cancelPendingLaunch(player.getUUID());
            restoreNormalFlight(player);
        } else if (event.getTo().equals(ModDimensions.SHIPYARD)) {
            grantShipyardFlight(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            restoreNormalFlight(player);
        }
    }

    /** 第一人称放置/破坏也要进地块 bounds，否则保存/试航/清单看不到这些方块。 */
    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!guard(player, event.getPos(), event.getPlacedBlock())) {
            event.setCanceled(true);
            return;
        }
        track(player, event.getPos());
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (!guard(player, event.getPos(), event.getState())) {
            event.setCanceled(true);
            return;
        }
        track(player, event.getPos());
    }

    /** 船厂内第一人称也只能编辑自己地块内的船体/设备方块。 */
    private static boolean guard(ServerPlayer player, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return true;
        }
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
        if (plot == null || !plot.canEdit(player.getUUID())) {
            return false;
        }
        if (!ShipyardServer.insidePlot(plot, pos)) {
            player.displayClientMessage(Component.translatable("shipyard.message.outside_plot")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        if (!com.opamb.barotrauma.registry.ModShipBlocks.isShipBlock(state)
                && !com.opamb.barotrauma.registry.ModShipBlocks.isEquipment(state)
                && !ShipyardServer.isScaffold(state)) {
            player.displayClientMessage(Component.translatable("shipyard.message.not_ship_block")
                    .withStyle(ChatFormatting.RED), true);
            return false;
        }
        return true;
    }

    private static void track(ServerPlayer player, BlockPos pos) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot != null && ShipyardServer.insidePlot(plot, pos)) {
            ShipyardServer.protectPosFromActiveClears(plot.index, pos);
            plot.expand(pos.offset(-4, -4, -4));
            plot.expand(pos.offset(4, 4, 4));
            data.setDirty(player.getUUID(), true);
            data.setDirty();
            ShipyardServer.refreshCore(level, plot,
                    pos.offset(-4, -4, -4), pos.offset(4, 4, 4));
            ShipyardServer.schedule(player, level, plot);
        }
    }

    public static boolean enter(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            player.displayClientMessage(Component.translatable("shipyard.message.no_level")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            player.displayClientMessage(Component.translatable("shipyard.message.already"), false);
            return true;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        ShipyardSavedData.Plot existing = data.plot(player.getUUID());
        ShipyardSavedData.Plot plot = data.allocate(player.getUUID());
        if (existing == null) {
            ShipyardPlot.prepare(shipyard, plot, ShipyardPlot.Preset.PLATFORM);
        } else {
            ShipyardPlot.refreshPlatformLight(shipyard, ShipyardPlot.center(plot), 32);
        }
        purgeUnwantedMobs(shipyard);
        // 记录返回点：只从非船厂维度覆盖，避免从试航区回来时把返回点改成试航区。
        // SHIPYARD_TEST 也是船厂系列维度，从它进入时同样不能覆盖原世界的返回点。
        ResourceLocation current = player.level().dimension().location();
        if (!current.equals(ModDimensions.SHIPYARD.location())
                && !current.equals(ModDimensions.SHIPYARD_TEST.location())) {
            data.recordReturn(player.getUUID(), current,
                    player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }
        BlockPos center = ShipyardPlot.center(plot);
        ShipyardChunkTickets.touch(shipyard, plot);
        player.teleportTo(shipyard, center.getX() + 0.5D, safeStandingY(shipyard, center),
                center.getZ() + 0.5D, 0.0F, 15.0F);
        grantShipyardFlight(player);
        data.markVisited(player.getUUID(), shipyard.getGameTime());
        data.setDirty();
        com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                com.opamb.barotrauma.network.ShipyardStatePacket.of(plot));
        player.displayClientMessage(Component.translatable("shipyard.message.entered",
                plot.index, center.getX(), center.getZ()), false);
        player.displayClientMessage(Component.literal(
                "⚠ 免责声明：当前造船厂的船体存放与逻辑都有可能在未来发生重大改变，请妥善保存您的产物。")
                .withStyle(ChatFormatting.YELLOW), false);
        return true;
    }

    public static boolean leave(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        if (isStandaloneShipyard(server)) {
            player.displayClientMessage(Component.literal("当前为独立造船厂存档，可直接通过 Esc 返回主菜单")
                    .withStyle(ChatFormatting.AQUA), false);
            return false;
        }
        if (player.level().dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            // 试航中直接 leave 会把船和锁留在测试维度；先结算试航再走正常返回。
            if (!ShipyardTestService.stop(player)) {
                return false;
            }
            return leave(player);
        }
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        if (shipyard != null) {
            ShipyardSavedData.Plot plot = ShipyardSavedData.get(shipyard).plot(player.getUUID());
            if (plot != null && plot.returnDimension != null) {
                ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, plot.returnDimension);
                ServerLevel target = server.getLevel(key);
                if (target != null) {
                    restoreNormalFlight(player);
                    player.teleportTo(target, plot.returnX, plot.returnY, plot.returnZ,
                            plot.returnYaw, plot.returnPitch);
                    player.displayClientMessage(Component.translatable("shipyard.message.left"), false);
                    return true;
                }
            }
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos();
        restoreNormalFlight(player);
        player.teleportTo(overworld, spawn.getX() + 0.5D, spawn.getY() + 1.0D,
                spawn.getZ() + 0.5D, 0.0F, 0.0F);
        player.displayClientMessage(Component.translatable("shipyard.message.left_fallback"), false);
        return true;
    }

    public static void grantShipyardFlight(ServerPlayer player) {
        if (player.isSpectator()) {
            WAS_SPECTATOR.add(player.getUUID());
            player.setGameMode(player.hasPermissions(2)
                    ? net.minecraft.world.level.GameType.CREATIVE
                    : net.minecraft.world.level.GameType.SURVIVAL);
        }
        if (!player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }
    }

    private static void restoreNormalFlight(ServerPlayer player) {
        if (WAS_SPECTATOR.remove(player.getUUID())) {
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            return;
        }
        if (!player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = false;
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
    }

    public static ShipyardSavedData.Plot plot(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return null;
        }
        ServerLevel shipyard = server.getLevel(ModDimensions.SHIPYARD);
        return shipyard == null ? null : ShipyardSavedData.get(shipyard).plot(player.getUUID());
    }

    /** 命令用：打印当前地块信息。 */
    public static void report(ServerPlayer player) {
        ShipyardSavedData.Plot plot = plot(player);
        if (plot == null) {
            player.displayClientMessage(Component.translatable("shipyard.message.no_plot"), false);
            return;
        }
        player.displayClientMessage(Component.translatable("shipyard.message.plot",
                plot.index, plot.originX(), plot.originY(), plot.originZ(),
                plot.shipId.isEmpty() ? "-" : plot.shipId), false);
    }

    static ResourceKey<Level> key(ResourceLocation location) {
        return ResourceKey.create(Registries.DIMENSION, location);
    }
}
