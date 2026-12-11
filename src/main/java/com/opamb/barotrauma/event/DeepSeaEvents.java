package com.opamb.barotrauma.event;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.command.CampaignCommand;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionType;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsBridge;
import com.opamb.barotrauma.ship.vs.VsFloodSmoke;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.ship.vs.VsSupport;
import com.opamb.barotrauma.ship.water.ShipVolumeGuard;
import com.opamb.barotrauma.sonar.SonarScan;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.StarterSub;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Locale;

/**
 * 深海维度的进入、出生与自检。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DeepSeaEvents {

    private static final String VISITED_TAG = "barotrauma_visited_deep";

    /** 自检用：还要跑多少 tick，以及要观察的船核心。 */
    private static int smokeTicks = 0;
    private static ShipCoreBlockEntity smokeCore;

    private DeepSeaEvents() {
    }

    /**
     * 交互锚点不许被拆掉（创造模式能拆".strength(-1)"的方块）。
     *
     * <p>它不是真实的船上设备，只是声纳的点击代理；被拆掉玩家就再也开不了声纳。</p>
     */
    @SubscribeEvent
    public static void onProxyBreak(net.minecraftforge.event.level.BlockEvent.BreakEvent event) {
        if (event.getState().is(ModShipBlocks.SONAR_PROXY.get())) {
            event.setCanceled(true);
        }
    }

    /**
     * 退出世界前把物理船的认领记录落盘。
     *
     * <p>实测退出世界时 VS2 的 shipyard-entities mixin 会抛
     * {@code NoSuchElementException} 打断世界保存；不提前写盘的话认领记录会退回
     * 装配前，物理船变永久孤儿。这里只写数据文件，不碰方块。</p>
     */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            com.opamb.barotrauma.network.PowerPanelState.clear(player);
            com.opamb.barotrauma.item.PlasmaCutterItem.clearPlayer(player.getUUID());
            com.opamb.barotrauma.item.InstrumentItem.clearPlayer(player.getUUID());
            com.opamb.barotrauma.blockentity.TurretBlockEntity.clearPlayer(player.getUUID());
            if (VsSupport.available()) {
                com.opamb.barotrauma.ship.vs.VsServerDrag.clearPlayer(player.getUUID());
            }
            com.opamb.barotrauma.ship.vs.VsPilot.flushShipRecord(player.serverLevel());
        }
    }

    /** 第一次进服的玩家直接送进哨站，并把重生点设在那里。 */
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && !com.opamb.barotrauma.campaign.CampaignLobby.enabled(player.server)) {
            enterCampaign(player);
        }
    }

    public static void enterCampaign(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        if (server == null || com.opamb.barotrauma.world.shipyard.ShipyardManager.isStandaloneShipyard(server)) {
            return;
        }
        // 旧存档通道修复不依赖首次登录：老玩家每次登录也跑一遍（幂等，issue #22）。
        ServerLevel deepEarly = server.getLevel(ModDimensions.THE_DEEP);
        if (deepEarly != null) {
            com.opamb.barotrauma.world.DockingBay.repairStationShaft(deepEarly);
        }
        if (player.getPersistentData().getBoolean(VISITED_TAG)) {
            return;
        }
        player.getPersistentData().putBoolean(VISITED_TAG, true);
        // 登录事件里直接传送容易被打断，推迟到下一 tick。
        server.execute(() -> sendToOutpost(player, true));
        // 新手引导：不依赖文档，聊天里说清楚第一步；左上角还有常驻目标 HUD（ObjectiveOverlay）。
        player.sendSystemMessage(Component.literal("欢迎来到《潜渊症》深海。潜艇已与哨站对接；可从站内竖井登艇，按 ~ 选择航线并下潜。")
                .withStyle(ChatFormatting.AQUA));
        player.sendSystemMessage(Component.literal("▸ 右键潜艇里的声纳台打开舵台：停靠时右下圆钮是「离港」（打开海图选任务），出海后靠近哨站会变成「对接」")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(Component.literal("▸ WASD/空格/Shift 操舵；受损船壳用焊接工具右键修复；破口会进水，别沉了")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(Component.literal("▸ 到达目的地后靠泊进入哨站；无人航路点在出口点「驶出」。深度越深海压越危险")
                .withStyle(ChatFormatting.GRAY));
    }

    /** 把玩家送回哨站（登录/换维/首次引导入口）；返回是否成功。 */
    public static boolean sendToOutpost(ServerPlayer player) {
        return sendToOutpost(player, false);
    }

    private static boolean sendToOutpost(ServerPlayer player, boolean newCrew) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return false;
        }
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) {
            BarotraumaMod.LOGGER.warn("[Barotrauma] 深海维度未加载，检查 data/barotrauma/dimension/the_deep.json");
            return false;
        }
        if (newCrew && com.opamb.barotrauma.campaign.CampaignManager.spawnNewCrewAtStation(player, deep)) return true;
        if (com.opamb.barotrauma.campaign.CampaignManager.rejoinScene(player, deep, true)) {
            return true;
        }
        // 先造好潜艇，再把人放进舱内；否则出生点还是一片空水。
        StarterSub.ensure(deep);
        boolean newStarter = StarterSub.newStarterActive(deep);
        // 潜艇位置判定（issue #22 + CodeRabbit 审查）：统一用"声纳台是否在码头原位"兜底。
        // 旧存档没有 starterClaimed 标记但艇已装配驶离时，声纳台不在 → 不会误判在码头；
        // 活动物理船是别的船、初始方块潜艇仍在码头时，声纳台在 → 仍然算在码头。
        var sonarBlock = com.opamb.barotrauma.registry.ModShipBlocks.SONAR.get();
        boolean legacyDock = !newStarter
                && !deep.getBlockState(StarterSub.corePos()).is(sonarBlock)
                && deep.getBlockState(StarterSub.legacyCorePos()).is(sonarBlock);
        boolean sonarAtDock = newStarter || legacyDock
                || deep.getBlockState(StarterSub.corePos()).is(sonarBlock);
        boolean docked;
        if (com.opamb.barotrauma.ship.vs.VsState.active()) {
            var ship = com.opamb.barotrauma.ship.vs.VsPilot.shipPosition();
            var dock = newStarter ? StarterSub.layout(deep).spawn()
                    : (legacyDock ? StarterSub.legacySpawnPos() : StarterSub.spawnPos());
            boolean activeNear = ship != null && ship.distanceToSqr(dock) < 24.0D * 24.0D;
            docked = activeNear || sonarAtDock;
        } else {
            // 未认领（方块潜艇在码头）或已靠泊拆回 → 声纳台在原位；
            // 刚体认领挂起（世界里既没方块也没活动船）→ 不在，退回哨站内部。
            docked = sonarAtDock;
        }
        if (docked) {
            var spawn = newStarter ? StarterSub.layout(deep).spawn()
                    : (legacyDock ? StarterSub.legacySpawnPos() : StarterSub.spawnPos());
            player.teleportTo(deep, spawn.x, spawn.y, spawn.z, 0.0F, 0.0F);
            player.setRespawnPosition(ModDimensions.THE_DEEP, BlockPos.containing(spawn), 0.0F, true, false);
        } else {
            player.teleportTo(deep, 0.5D, ModDimensions.OUTPOST_SPAWN_Y, 0.5D, 0.0F, 0.0F);
            player.setRespawnPosition(ModDimensions.THE_DEEP,
                    new BlockPos(ModDimensions.OUTPOST_X, ModDimensions.OUTPOST_SPAWN_Y, ModDimensions.OUTPOST_Z),
                    0.0F, true, false);
        }
        return true;
    }

    /** 持久化回归：首航载货离港、船壳受损后停服，重启后继续靠泊并结算。 */
    private static boolean persistPhase1;
    private static int persistTicks;

    private static void tickPersistScenario(MinecraftServer server) {
        if (persistTicks > 0) {
            return; // 未到点
        }
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) {
            server.halt(false);
            return;
        }
        if (persistPhase1) {
            ShipCoreBlockEntity core = StarterSub.ensure(deep);
            if (core == null) {
                BarotraumaMod.LOGGER.error("[smoketest-persist] 初始潜艇没造出来");
                server.halt(false);
                return;
            }
            var requester = new ServerPlayer(server, deep,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "FirstVoyageSmoke"));
            new net.minecraft.server.network.ServerGamePacketListenerImpl(server,
                    new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), requester);
            requester.moveTo(core.getBlockPos().getX() + 0.5, core.getBlockPos().getY(),
                    core.getBlockPos().getZ() + 0.5);
            var missions = com.opamb.barotrauma.data.MissionSavedData.get(deep);
            var cargo = missions.grantBatch(0, java.util.List.of(1), 3).stream()
                    .map(missions.missions()::get)
                    .filter(m -> m.type == com.opamb.barotrauma.mission.MissionType.DELIVERY)
                    .findFirst().orElseThrow();
            var selection = java.util.List.of(Integer.toString(cargo.id));
            if (!com.opamb.barotrauma.campaign.CampaignManager.startTravel(requester, 0, 1, selection)
                    || VsPilot.state() == null || cargo.cargoTotal() <= 0) {
                BarotraumaMod.LOGGER.error("[smoketest-persist] FAIL 首航未能载货离港");
                server.halt(false);
                return;
            }
            var round = com.opamb.barotrauma.campaign.CampaignState.get(deep).round();
            var heading = Vec3.atCenterOf(CampaignLevels.destinationExit(round)).subtract(VsPilot.shipPosition());
            String transferError = VsPilot.teleportShipTo(deep, VsPilot.shipPosition().add(heading.normalize().scale(64)));
            if (transferError != null) {
                BarotraumaMod.LOGGER.error("[smoketest-persist] FAIL 船未能驶离起点：{}", transferError);
                server.halt(false);
                return;
            }
            // 损伤两格：直接走 HullDamage（等价被砸到 50%），验证耐久随存档往返
            ShipState live = VsPilot.state();
            var hulls = java.util.List.copyOf(live.geometry().hull());
            live.hullDamage().applyDamage(hulls.get(4), 100.0F, 200.0F);
            live.hullDamage().applyDamage(hulls.get(5), 100.0F, 200.0F);
            VsPilot.syncAssembledRecord(deep);
            BarotraumaMod.LOGGER.info("[smoketest-persist] 损伤格数={}，记录耐久={}，现在正常停服存档",
                    live.hullDamage().entries().size(),
                    com.opamb.barotrauma.data.ShipSavedData.get(deep).assembled()
                            .hullDamage.entries().size());
            server.halt(false);
        } else {
            boolean ok = VsPilot.hasShip() && VsPilot.state() != null;
            int damageCount = ok ? VsPilot.state().hullDamage().entries().size() : -1;
            BarotraumaMod.LOGGER.info("[smoketest-persist] 认领结果：船={} 耐久记录={}", ok, damageCount);
            var state = com.opamb.barotrauma.campaign.CampaignState.get(deep);
            var round = state.round();
            var missions = com.opamb.barotrauma.data.MissionSavedData.get(deep);
            var cargo = missions.playersWithActiveMissions().stream().flatMap(id -> missions.activeMissions(id).stream())
                    .filter(com.opamb.barotrauma.mission.MissionCargo::isCargoMission).findFirst().orElse(null);
            boolean restored = ok && damageCount > 0 && round.isDiving() && round.origin() == 0
                    && round.destination() == 1 && cargo != null && cargo.cargoTotal() > 0;
            if (restored) {
                var start = CampaignLevels.origin(round);
                restored = VsPilot.shipPosition().distanceTo(Vec3.atBottomCenterOf(start.at(0,
                        MissionInstance.ANCHOR_Y, 0))) > 32
                        && com.opamb.barotrauma.mission.MissionCargo.countDeliveredOffline(deep, cargo)
                        == cargo.cargoTotal();
            }
            if (restored) {
                int expected = state.credits() + cargo.cargoPayout();
                var end = CampaignLevels.destination(round);
                BlockPos berth = DockingBay.dockCore(end, StarterSub.layout(deep));
                Vec3 ship = VsPilot.shipPosition();
                Vec3 core = VsPilot.assemblyPointToWorld(Vec3.atCenterOf(VsPilot.corePos()));
                Vec3 target = ship.add(Vec3.atCenterOf(berth).subtract(core));
                MissionInstance.preloadNear(deep, berth, 2);
                String docking = VsPilot.teleportShipTo(deep, target);
                if (docking == null) docking = VsPilot.dock(deep);
                BarotraumaMod.LOGGER.info("[smoketest-persist] 重启后靠泊：{}", docking);
                restored = !VsPilot.hasShip() && state.currentNode() == 1 && state.credits() == expected
                        && cargo.state() == com.opamb.barotrauma.mission.Mission.State.DONE;
            }
            BarotraumaMod.LOGGER.info("[smoketest-persist] {} 首航存档恢复及到站结算",
                    restored ? "PASS" : "FAIL");
            server.halt(false);
        }
    }

    /**
     * P4 持久化场景的标记检测：匹配 .smoketest-persist / .smoketest-persist-check 就
     * 设定场景阶段并返回 true（onServerStarted 里直接 return）。
     */
    private static boolean runPersistScenario(MinecraftServer server, File root, File fallback,
                                              boolean checkPhase) {
        File marker = root.isFile() ? root : (fallback.isFile() ? fallback : null);
        if (marker == null) {
            return false;
        }
        if (!marker.delete()) {
            BarotraumaMod.LOGGER.warn("[smoketest-persist] 无法删除标记 {}", marker.getAbsolutePath());
        }
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null || !VsSupport.available()) {
            BarotraumaMod.LOGGER.error("[smoketest-persist] 维度或 VS2 不可用");
            server.halt(false);
            return true;
        }
        persistPhase1 = !checkPhase;
        persistTicks = checkPhase ? 400 : 160;
        BarotraumaMod.LOGGER.info("[smoketest-persist] 场景启动：{}", checkPhase ? "检查认领" : "装配+损伤");
        return true;
    }

    /** P4 任务闭环场景：POI 存在性 + 任务状态机 + 经济，全服务端无玩家。 */
    private static boolean runMissionScenario(MinecraftServer server, File root, File fallback) {
        File marker = root.isFile() ? root : (fallback.isFile() ? fallback : null);
        if (marker == null) {
            return false;
        }
        if (!marker.delete()) {
            BarotraumaMod.LOGGER.warn("[smoketest-mission] 无法删除标记 {}", marker.getAbsolutePath());
        }
        missionTicks = 200;
        BarotraumaMod.LOGGER.info("[smoketest-mission] 场景启动");
        return true;
    }

    private static int missionTicks;

    /**
     * P4 任务闭环场景（服务端、无玩家）：验证生成器把终端/沉船/黑匣子放进世界，
     * 再用 MissionSavedData 走一遍 接取→达成→交付→credits，最后确认 300m 任务可接。
     */
    private static void tickMissionScenario(MinecraftServer server) {
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) {
            server.halt(false);
            return;
        }
        var failures = new java.util.ArrayList<String>();

        // 1) 任务目录（任务终端已弃用，改由导航终端发布）
        if (com.opamb.barotrauma.mission.MissionCatalog.offers().isEmpty()) {
            failures.add("任务目录没有可发布条目");
        }
        // 2) 沉船 A 的黑匣子方块
        if (!deep.getBlockState(com.opamb.barotrauma.world.PoiNetwork.WRECK_A)
                .is(com.opamb.barotrauma.registry.ModBlocks.BLACK_BOX_BLOCK.get())) {
            failures.add("沉船 A 里没有黑匣子方块");
        }

        // 3) 任务状态机 + 经济（合成 UUID 当虚拟玩家）
        java.util.UUID tester = new java.util.UUID(0xBA12, 0x0C4E);
        MissionSavedData data = MissionSavedData.get(deep);
        var missions = data.missions();
        Mission salvage = missions.values().stream()
                .filter(m -> m.type == MissionType.SALVAGE).findFirst().orElse(null);
        Mission cargo = missions.values().stream()
                .filter(m -> m.type == MissionType.DELIVERY
                        || m.type == MissionType.URGENT_DELIVERY)
                .findFirst().orElse(null);
        if (salvage == null || cargo == null) {
            failures.add("任务池缺少打捞/货运任务");
        } else {
            if (!data.accept(tester, salvage.id, 0)) {
                failures.add("接取打捞任务失败");
            } else if (salvage.state() != Mission.State.ACTIVE) {
                failures.add("打捞任务接取后不是 ACTIVE");
            }
            data.markReady(salvage);
            if (salvage.state() != Mission.State.READY) {
                failures.add("打捞任务 markReady 后不是 READY");
            }
            var wallet = com.opamb.barotrauma.campaign.CampaignState.wallet(deep);
            int walletBefore = wallet.credits();
            wallet.addCredits(salvage.reward);
            data.finish(tester, salvage);
            if (wallet.credits() - walletBefore != salvage.reward) {
                failures.add("交付打捞任务后共享钱包 +" + (wallet.credits() - walletBefore)
                        + " != " + salvage.reward);
            }
            if (salvage.state() != Mission.State.DONE) {
                failures.add("交付打捞任务后不是 DONE");
            }
            if (!data.accept(tester, cargo.id, 0)) {
                failures.add("接取货运任务失败");
            } else {
                data.abandon(tester, cargo.id);
                if (cargo.state() != Mission.State.OFFERED) {
                    failures.add("放弃货运任务后没有回到 OFFERED");
                }
            }
        }

        BarotraumaMod.LOGGER.info("[smoketest-mission] {}",
                failures.isEmpty() ? "PASS" : "FAIL: " + String.join("; ", failures));
        server.halt(false);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("barotrauma")
                .then(Commands.literal("deep").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (!sendToOutpost(player)) {
                        ctx.getSource().sendFailure(Component.literal("深海维度未加载"));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("已进入深海哨站"), false);
                    return 1;
                }))
                .then(Commands.literal("surface").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    ServerLevel overworld = player.getServer().overworld();
                    BlockPos spawn = overworld.getSharedSpawnPos();
                    player.teleportTo(overworld, spawn.getX() + 0.5D, spawn.getY() + 1.0D, spawn.getZ() + 0.5D, 0.0F, 0.0F);
                    ctx.getSource().sendSuccess(() -> Component.literal("已返回主世界"), false);
                    return 1;
                }))
                // 新潜艇施工场地：默认 49×65 平台（原作儒艮号 ≈40×13 格，含指挥塔）。
                .then(Commands.literal("buildplot")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> buildPlot(ctx, 49, 65, 24))
                        .then(Commands.argument("width", IntegerArgumentType.integer(16, 96))
                                .executes(ctx -> buildPlot(ctx,
                                        IntegerArgumentType.getInteger(ctx, "width"), 65, 24))
                                .then(Commands.argument("length", IntegerArgumentType.integer(16, 96))
                                        .executes(ctx -> buildPlot(ctx,
                                                IntegerArgumentType.getInteger(ctx, "width"),
                                                IntegerArgumentType.getInteger(ctx, "length"), 24))
                                        .then(Commands.argument("height",
                                                        IntegerArgumentType.integer(8, 64))
                                                .executes(ctx -> buildPlot(ctx,
                                                        IntegerArgumentType.getInteger(ctx, "width"),
                                                        IntegerArgumentType.getInteger(ctx, "length"),
                                                        IntegerArgumentType.getInteger(ctx, "height")))))))
                .then(com.opamb.barotrauma.world.shipyard.ShipyardCommand.node())
                .then(Commands.literal("depth").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    int meters = ModDimensions.toMeters(player.blockPosition().getY());
                    ctx.getSource().sendSuccess(
                            () -> Component.literal("当前深度 " + meters + " m").withStyle(ChatFormatting.AQUA), false);
                    return 1;
                }))
                .then(CampaignCommand.node())
                .then(com.opamb.barotrauma.medical.MedicalCommand.node())
                .then(Commands.literal("ship")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            BlockEntity found = findShipCore(player);
                            if (!(found instanceof ShipCoreBlockEntity core)) {
                                ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
                                return 0;
                            }
                            ShipState ship = core.rescan(player.serverLevel());
                            player.sendSystemMessage(ship.summary());
                            player.sendSystemMessage(ship.liveReport());
                            return 1;
                        })
                        .then(Commands.literal("spawn")
                                .requires(src -> src.hasPermission(2))
                                .executes(ctx -> spawnShipTemplate(ctx,
                                        "dugong_custom_20261117", null))
                                .then(Commands.argument("template", StringArgumentType.word())
                                        .executes(ctx -> spawnShipTemplate(ctx,
                                                StringArgumentType.getString(ctx, "template"), null))
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(ctx -> spawnShipTemplate(ctx,
                                                        StringArgumentType.getString(ctx, "template"),
                                                        BlockPosArgument.getBlockPos(ctx, "pos"))))))
                        .then(Commands.literal("sim")
                                .then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0.1D, 600.0D))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            BlockEntity found = findShipCore(player);
                                            if (!(found instanceof ShipCoreBlockEntity core)) {
                                                ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
                                                return 0;
                                            }
                                            ShipState ship = ensureState(core, player.serverLevel());
                                            double seconds = DoubleArgumentType.getDouble(ctx, "seconds");
                                            player.sendSystemMessage(ship.simulate(seconds));
                                            return 1;
                                        })))
                        .then(Commands.literal("flood")
                                .then(Commands.argument("units", DoubleArgumentType.doubleArg(0.0D, 100000.0D))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            ServerLevel level = player.serverLevel();
                                            ShipState ship;
                                            boolean physical = false;
                                            BlockEntity found = findShipCore(player);
                                            if (found instanceof ShipCoreBlockEntity core) {
                                                ship = ensureState(core, level);
                                            } else if (VsSupport.available() && VsPilot.hasShip()) {
                                                // 物理船的声纳方块在 VS2 船坞里，世界坐标下找不到核心；
                                                // 直接给装配时那份船状态加水，只更新模拟水量。
                                                ship = VsPilot.state();
                                                physical = ship != null;
                                            } else {
                                                ctx.getSource().sendFailure(
                                                        Component.literal("附近 16 格内没有船核心，也没有物理船"));
                                                return 0;
                                            }
                                            if (ship == null) {
                                                ctx.getSource().sendFailure(Component.literal("没有可用的船状态"));
                                                return 0;
                                            }
                                            double units = DoubleArgumentType.getDouble(ctx, "units");
                                            ship.simulation().flood(0, units);
                                            if (physical) {
                                                player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                                                                "向物理船 1 号舱注入 %d 单位水（只更新模拟水量，不写世界水方块）",
                                                                Math.round(units)))
                                                        .withStyle(ChatFormatting.AQUA));
                                            } else {
                                                int changed = ship.applyWater(level);
                                                player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                                                                "向 1 号舱注入 %d 单位水，写入 %d 格水方块",
                                                                Math.round(units), changed))
                                                        .withStyle(ChatFormatting.AQUA));
                                            }
                                            return 1;
                                        })))
                        .then(Commands.literal("throttle")
                                .then(Commands.argument("dx", IntegerArgumentType.integer(-1, 1))
                                        .then(Commands.argument("dy", IntegerArgumentType.integer(-1, 1))
                                                .then(Commands.argument("dz", IntegerArgumentType.integer(-1, 1))
                                                        .executes(DeepSeaEvents::throttle)))))
                        .then(Commands.literal("stop")
                                .executes(DeepSeaEvents::stopShip))
                        .then(Commands.literal("power")
                                .then(Commands.argument("percent", IntegerArgumentType.integer(5, 100))
                                        .executes(DeepSeaEvents::power)))
                        .then(Commands.literal("autopilot")
                                .then(Commands.literal("hold").executes(ctx -> autopilot(ctx, true)))
                                .then(Commands.literal("off").executes(ctx -> autopilot(ctx, false)))
                                .then(Commands.literal("goto")
                                        .then(Commands.argument("dx", IntegerArgumentType.integer(-64, 64))
                                                .then(Commands.argument("dy", IntegerArgumentType.integer(-64, 64))
                                                        .then(Commands.argument("dz",
                                                                        IntegerArgumentType.integer(-64, 64))
                                                                .executes(DeepSeaEvents::autopilotGoto))))))
                        .then(Commands.literal("sonar")
                                .executes(ctx -> openSonar(ctx))
                                .then(Commands.literal("passive")
                                        .executes(ctx -> sonar(ctx, SonarScan.DEFAULT_RANGE,
                                                SonarScan.Mode.PASSIVE)))
                                .then(Commands.literal("active")
                                        .executes(ctx -> sonar(ctx, SonarScan.DEFAULT_RANGE,
                                                SonarScan.Mode.ACTIVE)))
                                .then(Commands.literal("directional")
                                        .executes(ctx -> sonar(ctx, SonarScan.DEFAULT_RANGE,
                                                SonarScan.Mode.DIRECTIONAL)))
                                .then(Commands.argument("range",
                                                IntegerArgumentType.integer(SonarScan.MIN_RANGE, SonarScan.MAX_RANGE))
                                        .executes(ctx -> sonar(ctx, IntegerArgumentType.getInteger(ctx, "range"),
                                                SonarScan.Mode.ACTIVE))))
                        // 物理船（瓦尔基里天空 2）：装船后整艘船变成刚体，方块离开世界
                        .then(Commands.literal("vs")
                                .then(Commands.literal("launch")
                                        .executes(DeepSeaEvents::vsLaunch)
                                        // 控制台也能装船：不给玩家时按坐标找核心，方便无人调试
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .executes(ctx -> vsLaunchAt(ctx,
                                                        BlockPosArgument.getBlockPos(ctx, "pos")))))
                                .then(Commands.literal("dock").executes(DeepSeaEvents::vsDock))
                                .then(Commands.literal("status").executes(DeepSeaEvents::vsStatus))
                                // 进水诊断：船原来占的那片世界里现在有多少格是海水
                                .then(Commands.literal("flood").executes(DeepSeaEvents::vsFlood))
                                // 全局统计：船 / 已加载船 / 物理实体各多少。没船也能跑，
                                // 用来判断"存档里加载回来的船到底有没有物理实体"。
                                .then(Commands.literal("world").executes(DeepSeaEvents::vsWorld))
                                .then(Commands.literal("thrust")
                                        .then(Commands.argument("dx", IntegerArgumentType.integer(-1, 1))
                                                .then(Commands.argument("dy", IntegerArgumentType.integer(-1, 1))
                                                        .then(Commands.argument("dz",
                                                                        IntegerArgumentType.integer(-1, 1))
                                                                .executes(ctx -> vsThrust(ctx,
                                                                        IntegerArgumentType.getInteger(ctx, "dx"),
                                                                        IntegerArgumentType.getInteger(ctx, "dy"),
                                                                        IntegerArgumentType.getInteger(ctx, "dz")))))))
                                .then(Commands.literal("power")
                                        .then(Commands.argument("percent", IntegerArgumentType.integer(5, 100))
                                                .executes(ctx -> vsPower(ctx,
                                                        IntegerArgumentType.getInteger(ctx, "percent"))))))));
    }

    /**
     * 施工场地：固定建在主世界的<b>天顶</b>，用来搭新潜艇。
     *
     * <p>深海维度的世界顶只有 y=16（{@code dimension_type/the_deep}: min_y=-1008,
     * height=1024），冰层上面没有空间，所以场地固定建在主世界。</p>
     *
     * <p>平台不参考地形：主世界在这些坐标上的地形可能整列是空的（高度图回落到
     * 世界底部），贴地形会变成"在地底挖洞"。这里直接贴建筑上限往下排，净空多少
     * 就给多少。平台用<b>原版石头</b>，船体扫描只认模组船方块，不会算进新船 hull。</p>
     */
    private static int buildPlot(CommandContext<CommandSourceStack> ctx, int width, int length,
                                 int height) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.getServer().overworld();
        // 清空体积太大时服务端要卡好一会：先拦住明显过分的组合。
        if ((long) width * length * height > 300_000L) {
            ctx.getSource().sendFailure(Component.literal(
                    "场地太大（" + width + "×" + length + "×" + height + "）：请减小尺寸，"
                            + "宽×长×高不超过 30 万格。"));
            return 0;
        }
        // 对齐到偶数，方便左右对称搭建。
        int centerX = (player.getBlockX() >> 1) << 1;
        int centerZ = (player.getBlockZ() >> 1) << 1;
        int halfW = Math.max(8, width / 2);
        int halfL = Math.max(8, length / 2);
        // 天顶平台：贴着建筑上限往下留出正好 height 格净空。
        int floorY = level.getMaxBuildHeight() - height - 2;
        BlockState floor = Blocks.SMOOTH_STONE.defaultBlockState();
        BlockState edge = Blocks.POLISHED_ANDESITE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int dx = -halfW; dx <= halfW; dx++) {
            for (int dz = -halfL; dz <= halfL; dz++) {
                BlockPos column = new BlockPos(centerX + dx, floorY, centerZ + dz);
                boolean border = Math.abs(dx) == halfW || Math.abs(dz) == halfL;
                level.setBlock(column, border ? edge : floor, Block.UPDATE_CLIENTS);
                for (int dy = 1; dy <= height; dy++) {
                    BlockPos pos = column.above(dy);
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, air, Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
        player.teleportTo(level, centerX + 0.5D, floorY + 1.0D, centerZ + 0.5D,
                player.getYRot(), player.getXRot());
        ctx.getSource().sendSuccess(() -> Component.literal(
                "施工场地已铺好（主世界）：" + (halfW * 2 + 1) + "×" + (halfL * 2 + 1)
                        + "，净空 " + height + " 格，平台 y=" + floorY
                        + "，中心 (" + centerX + ", " + floorY + ", " + centerZ + ")。"
                        + "参考：原作儒艮号船体 ≈35×8 格、含指挥塔/外挂 ≈40×13 格。"
                        + "平台是原版石头，不会算进船体；用模组方块搭，放好导航终端后会自动扫描成船。"
                        + "回深海用 /barotrauma deep。")
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    /**
     * {@code /barotrauma ship spawn [template] [pos]}：按结构模板生成一艘方块船。
     *
     * <p>默认生成新儒艮级蓝图 {@code dugong_custom_20261117}；模板里的接线盒绑定是
     * 相对坐标，由 {@code ShipTemplateSpawner} 在放置后补上原点。</p>
     */
    private static int spawnShipTemplate(CommandContext<CommandSourceStack> ctx, String name,
                                         @Nullable BlockPos pos) throws CommandSyntaxException {
        ServerLevel level;
        BlockPos origin;
        if (pos != null) {
            level = ctx.getSource().getLevel();
            origin = pos;
        } else {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            level = player.serverLevel();
            origin = player.blockPosition();
        }
        net.minecraft.resources.ResourceLocation id = name.contains(":")
                ? new net.minecraft.resources.ResourceLocation(name)
                : new net.minecraft.resources.ResourceLocation(
                        com.opamb.barotrauma.BarotraumaMod.MOD_ID, name);
        if (!com.opamb.barotrauma.ship.ShipTemplateSpawner.spawn(level, origin, id)) {
            ctx.getSource().sendFailure(Component.literal("找不到结构模板 " + id));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "已生成 " + id + "，原点 (" + origin.getX() + ", " + origin.getY() + ", "
                        + origin.getZ() + ")。导航终端会自动扫成船，稍等几 tick。")
                .withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    /** 已有船状态就直接用，避免每次命令都重扫（重扫会重置模拟）。 */
    private static ShipState ensureState(ShipCoreBlockEntity core, ServerLevel level) {
        ShipState ship = core.state();
        return ship != null ? ship : core.rescan(level);
    }

    /** 设定推进方向。 */
    private static int throttle(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return applyThrottle(ctx, IntegerArgumentType.getInteger(ctx, "dx"),
                IntegerArgumentType.getInteger(ctx, "dy"),
                IntegerArgumentType.getInteger(ctx, "dz"));
    }

    private static int stopShip(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return applyThrottle(ctx, 0, 0, 0);
    }

    private static int applyThrottle(CommandContext<CommandSourceStack> ctx, int dx, int dy, int dz)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockEntity found = findShipCore(player);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
            return 0;
        }
        ShipState ship = ensureState(core, player.serverLevel());
        if (com.opamb.barotrauma.ship.vs.VsState.active()
                && com.opamb.barotrauma.ship.vs.VsState.activeState() == ship) {
            // 物理船：dx = 前进/后退，dz = 偏航，dy = 垂直。
            ship.setHelm(dx, dz, dy);
        } else {
            ship.setThrottle(dx, dy, dz);
        }
        player.sendSystemMessage(Component.literal("推进：" + ship.throttleName())
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /** 设定推进功率（%）。 */
    private static int power(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockEntity found = findShipCore(player);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
            return 0;
        }
        ShipState ship = ensureState(core, player.serverLevel());
        ship.setPower(IntegerArgumentType.getInteger(ctx, "percent"));
        player.sendSystemMessage(Component.literal("推力 " + ship.power() + "%")
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /** 自动驾驶：保持当前位置（wiki 的 Maintain position）。 */
    private static int autopilot(CommandContext<CommandSourceStack> ctx, boolean hold) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockEntity found = findShipCore(player);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
            return 0;
        }
        ShipState ship = ensureState(core, player.serverLevel());
        boolean physical = com.opamb.barotrauma.ship.vs.VsState.activeState() == ship;
        var position = physical ? VsPilot.assemblyToWorld(com.opamb.barotrauma.ship.vs.VsState.corePos())
                : ship.physics().positionAt(core.getBlockPos());
        if (hold && position != null) {
            ship.holdAt(position);
        } else {
            ship.setAutopilotHold(hold);
        }
        player.sendSystemMessage(Component.literal("自动驾驶：" + (hold ? "已锁定当前位置，正在稳船" : "关闭"))
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /** 自动驾驶：在当前位置偏移处标一个目标点（等价于在声纳上点一下）。 */
    private static int autopilotGoto(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockEntity found = findShipCore(player);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
            return 0;
        }
        ShipState ship = ensureState(core, player.serverLevel());
        BlockPos target = player.blockPosition().offset(
                IntegerArgumentType.getInteger(ctx, "dx"),
                IntegerArgumentType.getInteger(ctx, "dy"),
                IntegerArgumentType.getInteger(ctx, "dz"));
        ship.setAutopilotTarget(target);
        player.sendSystemMessage(Component.literal(String.format(Locale.ROOT,
                        "自动驾驶：前往 %s（%d 格）", target.toShortString(),
                        ship.autopilotDistance(core.getBlockPos())))
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /** 手动跑一次声纳扫描，看看点云和耗时（界面走的是同一个扫描器）。 */
    private static int sonar(CommandContext<CommandSourceStack> ctx, int range, SonarScan.Mode mode)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos center = player.blockPosition();

        ShipCoreBlockEntity core = ShipCores.resolve(level, null, center);
        ShipState ship = core == null ? null : ensureState(core, level);
        java.util.Set<BlockPos> hull = ship == null ? null : ship.geometry().hull();

        float dirX = ship == null ? 0.0F : ship.throttleX();
        float dirY = ship == null ? 0.0F : ship.throttleY();
        float dirZ = ship == null ? 1.0F : ship.throttleZ();
        if (com.opamb.barotrauma.ship.vs.VsState.active()) {
            net.minecraft.world.phys.Vec3 forward = com.opamb.barotrauma.ship.vs.VsPilot.forwardWorld();
            if (forward != null) {
                dirX = (float) forward.x;
                dirY = 0.0F;
                dirZ = (float) forward.z;
            }
        }

        long start = System.nanoTime();
        SonarScan.Frame frame = SonarScan.scan(level, center, range, hull, player, mode, dirX, dirY, dirZ);
        long micros = (System.nanoTime() - start) / 1000L;

        int terrain = 0;
        int hullPoints = 0;
        int contacts = 0;
        for (int point : frame.points()) {
            switch (SonarScan.type(point)) {
                case SonarScan.TYPE_HULL -> hullPoints++;
                case SonarScan.TYPE_CONTACT -> contacts++;
                default -> terrain++;
            }
        }
        String text = String.format(Locale.ROOT,
                "声纳 %s %d m（步长 %d）｜地形 %d 点｜船体 %d 点｜接触 %d｜耗时 %d µs",
                mode, frame.range(), SonarScan.strideFor(range), terrain, hullPoints, contacts, micros);
        player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.AQUA));
        return 1;
    }


    /**
     * 打开声纳界面。
     *
     * <p>物理船的方块在 VS2 船坞区块里，右键声纳台不会生效（VS2 2.4.11 不重映射方块交互），
     * 所以掌舵入口改成命令：站在船上执行 {@code /barotrauma ship sonar} 即可。</p>
     */
    private static int openSonar(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        BlockPos anchor = player.blockPosition();
        ShipCoreBlockEntity core = ShipCores.resolve(level, null, anchor);
        if (core != null && core.state() == null) {
            core.rescan(level);
        }
        NetworkHooks.openScreen(player,
                new net.minecraft.world.SimpleMenuProvider(
                        (id, inventory, p) -> new com.opamb.barotrauma.menu.SonarMenu(
                                id, inventory, anchor, SonarScan.DEFAULT_RANGE),
                        Component.translatable("block.barotrauma.sonar")),
                buf -> {
                    buf.writeBlockPos(anchor);
                    buf.writeVarInt(SonarScan.DEFAULT_RANGE);
                });
        // 命令打开的声纳页也要拿到当前任务状态，否则客户端缓存可能是空的/上一轮的。
        // 任务池属于深海维度：玩家在别的维度执行命令时不能读当前维度的（空的）任务池。
        ServerLevel deep = player.server.getLevel(
                com.opamb.barotrauma.world.ModDimensions.THE_DEEP);
        com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                com.opamb.barotrauma.network.MissionStatePacket.build(
                        player, deep != null ? deep : level));
        return 1;
    }

    // ------------------------------------------------------------------ 物理船（VS2）

    private static int vsLaunch(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2（valkyrienskies），物理船不可用"));
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        BlockEntity found = findShipCore(player);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("附近 16 格内没有船核心"));
            return 0;
        }
        ShipState state = ensureState(core, player.serverLevel());
        // 用包围盒收集全部船方块，而不是 geometry.hull()（最大连通分量）：
        // 漏掉的那些会留在原地，看起来就是"船开走了原地还剩一截"。
        java.util.Set<BlockPos> blocks = state.collectBlocks(player.serverLevel());
        player.sendSystemMessage(Component.literal(
                        "⚠ 物理船：方块会被 VS2 收进刚体（世界里那一格只剩空气，这是正常的），"
                                + "之后移动只走物理、方块那一套自动停用；舵在声纳里，"
                                + "拆回来用 /barotrauma ship vs dock（按装配快照原样铺回）")
                .withStyle(ChatFormatting.GOLD));
        player.sendSystemMessage(Component.literal(
                        VsPilot.launch(player.serverLevel(), blocks, state, core.getBlockPos()))
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /** 不给玩家时按坐标装船，控制台也能跑（无人调试用）。 */
    private static int vsLaunchAt(CommandContext<CommandSourceStack> ctx, BlockPos center) {
        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2（valkyrienskies），物理船不可用"));
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        BlockEntity found = findShipCore(level, center);
        if (!(found instanceof ShipCoreBlockEntity core)) {
            ctx.getSource().sendFailure(Component.literal("坐标附近 16 格内没有船核心"));
            return 0;
        }
        ShipState state = ensureState(core, level);
        java.util.Set<BlockPos> blocks = state.collectBlocks(level);
        ctx.getSource().sendSuccess(
                () -> Component.literal(VsPilot.launch(level, blocks, state, core.getBlockPos())), false);
        return 1;
    }

    /** 找指定坐标附近最近的船核心（不看玩家）。 */
    @Nullable
    private static BlockEntity findShipCore(ServerLevel level, BlockPos center) {
        BlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-16, -16, -16), center.offset(16, 16, 16))) {
            BlockEntity be = level.getBlockEntity(pos);
            if (!(be instanceof ShipCoreBlockEntity core)) {
                continue;
            }
            double dist = pos.distSqr(center);
            if (dist < bestDist) {
                bestDist = dist;
                best = core;
            }
        }
        return best;
    }

    private static int vsDock(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2"));
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        if (player.serverLevel().dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            return com.opamb.barotrauma.world.shipyard.ShipyardTestService.stop(player) ? 1 : 0;
        }
        player.sendSystemMessage(Component.literal(VsPilot.dock(player.serverLevel(), true))
                .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /**
     * 进水诊断：物理船原来占的那片世界现在有多少格是海水。
     *
     * <p>VS2 装配会把船体方块从世界里挖走，海里那一块立刻被海水灌满。玩家透过透明船壳看，
     * 看到的就是"船里全是水"。这条命令就是量这个数字的。</p>
     */
    private static int vsFlood(CommandContext<CommandSourceStack> ctx) {
        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2"));
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        ctx.getSource().sendSuccess(
                () -> Component.literal(VsPilot.floodProbe(level, VsPilot.state())), false);
        return 1;
    }

    private static int vsStatus(CommandContext<CommandSourceStack> ctx) {        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(VsPilot.status()), false);
        return 1;
    }

    /** 当前维度 VS2 船世界的全局统计（不看有没有我们的船）。 */
    private static int vsWorld(CommandContext<CommandSourceStack> ctx) {
        if (!VsSupport.available()) {
            ctx.getSource().sendFailure(Component.literal("没装瓦尔基里天空 2"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                VsBridge.worldStats(ctx.getSource().getLevel())), false);
        return 1;
    }

    private static int vsThrust(CommandContext<CommandSourceStack> ctx, int dx, int dy, int dz) {
        if (!VsSupport.available() || !VsPilot.hasShip()) {
            ctx.getSource().sendFailure(Component.literal("现在没有物理船（先 /barotrauma ship vs launch）"));
            return 0;
        }
        // 物理船语义：dx = 前进/后退，dz = 偏航，dy = 垂直。
        VsPilot.thruster().setHelm(dx, dz, dy);
        // 面板上的推力来自 ShipState，控制台改推力也要同步过去，否则面板显示 0 实际在推
        ShipState ship = VsPilot.state();
        if (ship != null) {
            ship.setHelm(dx, dz, dy);
        }
        ctx.getSource().sendSuccess(() -> Component.literal(
                "物理船舵令 (前进 " + dx + ", 偏航 " + dz + ", 垂直 " + dy + ")"), false);
        return 1;
    }

    private static int vsPower(CommandContext<CommandSourceStack> ctx, int percent) {
        if (!VsSupport.available() || !VsPilot.hasShip()) {
            ctx.getSource().sendFailure(Component.literal("现在没有物理船"));
            return 0;
        }
        VsPilot.thruster().setPower(percent);
        ShipState ship = VsPilot.state();
        if (ship != null) {
            ship.setPower(percent);
        }
        ctx.getSource().sendSuccess(() -> Component.literal("物理船推力 " + percent + "%"), false);
        return 1;
    }

    // ------------------------------------------------------------------ 物理船（VS2）

    /**
     * A2 自检：在实心岩里搭一个 9×5×15 的空盒子（外壳装甲板、内部空气），放船核心后扫描。
     * 预期：1 个密闭舱室、容积 7×3×13 = 273 格、进水 0%。
     */
    private static void shipSelfTest(ServerLevel deep) {
        BlockPos base = new BlockPos(200, -200, 200);
        deep.getChunk(base.getX() >> 4, base.getZ() >> 4);
        // 没有玩家时区块不会 tick；强制加载船所在区块，才能验证方块实体实时推进
        deep.setChunkForced(base.getX() >> 4, base.getZ() >> 4, true);
        // 声纳只读已加载区块（否则会同步加载区块，一次扫描卡两百毫秒），自检里把周围一圈也加载上
        for (int cdx = -3; cdx <= 3; cdx++) {
            for (int cdz = -3; cdz <= 3; cdz++) {
                deep.setChunkForced((base.getX() >> 4) + cdx, (base.getZ() >> 4) + cdz, true);
            }
        }

        // 先在岩石里挖一个水池，给后面的平移测试留出空间
        BlockState pocketWater = Blocks.WATER.defaultBlockState();
        for (int dx = -2; dx <= 12; dx++) {
            for (int dy = -2; dy <= 8; dy++) {
                for (int dz = -4; dz <= 34; dz++) {
                    deep.setBlock(base.offset(dx, dy, dz), pocketWater, 2);
                }
            }
        }

        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        for (int dx = 0; dx < 9; dx++) {
            for (int dy = 0; dy < 5; dy++) {
                for (int dz = 0; dz < 15; dz++) {
                    boolean shell = dx == 0 || dx == 8 || dy == 0 || dy == 4 || dz == 0 || dz == 14;
                    deep.setBlock(base.offset(dx, dy, dz),
                            shell ? hull : Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }

        // 声纳台就是船脑（机器/舱门已删除，自检船只有船壳 + 声纳）
        BlockPos corePos = base.offset(5, 1, 4);
        deep.setBlock(corePos, ModShipBlocks.SONAR.get().defaultBlockState(), 3);
        // 贴着船体放一圈站点装甲：它不该被算进船体
        BlockState station = ModShipBlocks.STATION_PLATING.get().defaultBlockState();
        for (int i = 1; i <= 8; i++) {
            deep.setBlock(base.offset(9, 1 + (i % 3), i), station, 3);
        }
        BlockEntity be = deep.getBlockEntity(corePos);
        if (be instanceof ShipCoreBlockEntity core) {
            ShipState ship = core.rescan(deep);
            BarotraumaMod.LOGGER.info("[smoketest] ship core -> {}",
                    ship.summary().getString().replace('\n', '|'));

            // 场景 0b：声纳点云（界面用的就是这一个扫描器）
            for (int sonarRange : new int[]{16, SonarScan.DEFAULT_RANGE, SonarScan.MAX_RANGE}) {
                long started = System.nanoTime();
                SonarScan.Frame frame = SonarScan.scan(deep, corePos, sonarRange,
                        ship.geometry().hull(), null);
                long micros = (System.nanoTime() - started) / 1000L;
                int terrain = 0;
                int hullPoints = 0;
                int contacts = 0;
                double nearestHull = Double.MAX_VALUE;
                for (int point : frame.points()) {
                    switch (SonarScan.type(point)) {
                        case SonarScan.TYPE_HULL -> {
                            hullPoints++;
                            double d = Math.sqrt(SonarScan.x(point) * SonarScan.x(point)
                                    + SonarScan.y(point) * SonarScan.y(point)
                                    + SonarScan.z(point) * SonarScan.z(point));
                            nearestHull = Math.min(nearestHull, d);
                        }
                        case SonarScan.TYPE_CONTACT -> contacts++;
                        default -> terrain++;
                    }
                }
                BarotraumaMod.LOGGER.info(
                        "[smoketest] sonar {}m stride={} -> points={} terrain={} hull={} contacts={} nearestHull={} cost={}µs",
                        frame.range(), SonarScan.strideFor(sonarRange), frame.size(), terrain, hullPoints,
                        contacts, nearestHull == Double.MAX_VALUE ? -1.0D : Math.round(nearestHull), micros);
            }

            // 场景 0c：三种模式（wiki：主动 360° / 定向 30° / 被动只听声音）
            for (SonarScan.Mode sonarMode : SonarScan.Mode.values()) {
                SonarScan.Frame frame = SonarScan.scan(deep, corePos, SonarScan.DEFAULT_RANGE,
                        ship.geometry().hull(), null, sonarMode, 0.0F, 0.0F, 1.0F);
                int terrain = 0;
                int hullPoints = 0;
                for (int point : frame.points()) {
                    if (SonarScan.type(point) == SonarScan.TYPE_HULL) {
                        hullPoints++;
                    } else if (SonarScan.type(point) == SonarScan.TYPE_TERRAIN) {
                        terrain++;
                    }
                }
                BarotraumaMod.LOGGER.info("[smoketest] sonar mode {} -> terrain={} hull={}",
                        sonarMode, terrain, hullPoints);
            }

            // 场景 0d：自动驾驶 = 前往标记点；到点 2 格内推力归零
            ship.setAutopilotTarget(corePos.offset(12, 0, 0));
            int[] far = ship.previewAutopilot(corePos);
            ship.setAutopilotTarget(corePos.offset(1, 0, 0));
            int[] near = ship.previewAutopilot(corePos);
            ship.clearAutopilotTarget();
            ship.setAutopilotHold(false);
            BarotraumaMod.LOGGER.info(
                    "[smoketest] autopilot aim -> far=({},{},{}) near=({},{},{}) (期望 1,0,0 / 0,0,0)",
                    far[0], far[1], far[2], near[0], near[1], near[2]);

            // 场景 0e：运动模型——起步是加速不是瞬移，松油门靠惯性滑；压载满会自己往下沉
            com.opamb.barotrauma.ship.ShipPhysics physics = new com.opamb.barotrauma.ship.ShipPhysics();
            for (int i = 0; i < 20; i++) {
                physics.tickManual(0.1D, 1, 0, 0, 100, 0.0D, 0.0D);
            }
            double topSpeed = physics.speed();
            for (int i = 0; i < 20; i++) {
                physics.tickManual(0.1D, 0, 0, 0, 100, 0.0D, 0.0D);
            }
            double coastSpeed = physics.speed();
            com.opamb.barotrauma.ship.ShipPhysics sinking = new com.opamb.barotrauma.ship.ShipPhysics();
            for (int i = 0; i < 30; i++) {
                sinking.tickManual(0.1D, 0, 0, 0, 100, 1.0D, 0.0D);
            }
            BarotraumaMod.LOGGER.info(
                    "[smoketest] physics -> 满推力 2s 速度={} / 松油门再 2s 速度={} / 压载满 3s 垂速={}",
                    String.format(java.util.Locale.ROOT, "%.2f", topSpeed),
                    String.format(java.util.Locale.ROOT, "%.2f", coastSpeed),
                    String.format(java.util.Locale.ROOT, "%.2f", sinking.verticalSpeed()));

            // 深海是刻意设计的空气海域：注水只进逐格场，不写真实水方块。
            ship.simulation().flood(0, 5000.0D);
            int placed = ship.applyWater(deep);
            double topLevel = 0.0D;
            for (BlockPos cell : ship.compartments().get(0).cells()) {
                topLevel = Math.max(topLevel,
                        ship.simulation().waterLevelAt(cell, java.util.List.of()));
            }
            BarotraumaMod.LOGGER.info(
                    "[smoketest] water -> levelTop={} applyWaterChanged={} (空气海域必须为 0)",
                    String.format(java.util.Locale.ROOT, "%.2f", topLevel), placed);

            // 留给实时 tick 验证：200 tick 后打印状态并关服
            if (smokeCore == null) {
                smokeCore = core;
            }
            smokeTicks = 200;
        } else {
            BarotraumaMod.LOGGER.warn("[smoketest] ship core block entity missing: {}", be);
        }
    }



    /** 找玩家附近最近的船核心。 */
    @Nullable
    private static BlockEntity findShipCore(ServerPlayer player) {
        BlockPos center = player.blockPosition();
        BlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-16, -16, -16), center.offset(16, 16, 16))) {
            BlockEntity be = player.serverLevel().getBlockEntity(pos);
            if (!(be instanceof ShipCoreBlockEntity core)) {
                continue;
            }
            double dist = pos.distSqr(center);
            if (dist < bestDist) {
                bestDist = dist;
                best = core;
            }
        }
        return best;
    }

    /**
     * 单机退出世界后 JVM 不退出，物理船是静态单例。这里在服务器停止/启动时
     * 清掉上一世界残留的船状态，否则新世界会被误判为"初始潜艇已收成物理船"。
     */
    private static void resetShipRuntime(String phase) {
        VsState.deactivate();
        ShipVolumeGuard.deactivate();
        // 单人退出世界后 JVM 不重启：上一世界的航道配置会残留到新世界。
        // onServerStarted 随后会按当前存档 restoreRoute 重新写入。
        // 站点类型标记也要一起复位（否则新世界会沿用上一轮的"是否有哨站"），
        // 两者用一次写锁发布，避免复位期间生成线程读到混合配置。
        MissionInstance.publishRoute(null, Integer.MIN_VALUE, true, true);
        if (VsSupport.available()) {
            VsPilot.resetForServerLifecycle();
        }
        BarotraumaMod.LOGGER.info("[Barotrauma] 已清理物理船静态状态（{}）", phase);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        resetShipRuntime("服务器停止");
        com.opamb.barotrauma.network.PowerPanelState.clearAll();
        com.opamb.barotrauma.item.PlasmaCutterItem.clearAll();
        com.opamb.barotrauma.item.InstrumentItem.clearAll();
        com.opamb.barotrauma.equipment.BagManager.clearAll();
        com.opamb.barotrauma.blockentity.TurretBlockEntity.clearAllActive();
        if (VsSupport.available()) {
            com.opamb.barotrauma.ship.vs.VsServerDrag.clearAll();
        }
    }

    /**
     * 开发期自检：run/.smoketest 存在时，生成一次哨站区块、打印水柱统计然后关服。
     * 用 gradlew runServer 跑，验证生成器不会崩。
     */
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        // 新服务器不可能沿用上一个服务器的刚体；顺便兜住上次崩溃没走到 ServerStoppedEvent 的情况。
        resetShipRuntime("服务器启动");
        // P1.2：世界里有装配记录就认领物理船（VS2 刚体懒加载，认领会自带 30 秒重试）。
        // 推迟到下一 tick：ServerStarted 时 VS2 的船世界不一定就绪。
        // 注意：必须放在 persist 场景分支之前，否则检查阶段 return 会跳过认领。
        ServerLevel adoptDeep = event.getServer().getLevel(ModDimensions.THE_DEEP);
        if (adoptDeep != null && VsSupport.available()) {
            event.getServer().execute(() -> VsPilot.adoptFromSave(adoptDeep));
        }
        // 读档后把本轮关卡配置重放进静态桥；否则新区块会按默认地形生成。
        if (adoptDeep != null) {
            com.opamb.barotrauma.campaign.CampaignState campaign =
                    com.opamb.barotrauma.campaign.CampaignState.wallet(adoptDeep);
            // 到达站后（AT_NODE）也要恢复；没有实例时这里会清掉上一个世界的静态路线。
            // 槽位换算/距离回退/哨站标记统一在 CampaignManager.restoreRoute 里。
            com.opamb.barotrauma.campaign.CampaignManager.restoreRoute(campaign.round());
            var round = campaign.round();
            if (round.isDiving() && round.connection() && round.hasInstance()) {
                if (round.startHasOutpost()) DockingBay.repairEntranceRoof(adoptDeep, CampaignLevels.origin(round));
                if (round.endHasOutpost()) DockingBay.repairEntranceRoof(adoptDeep, CampaignLevels.destination(round));
            }
        }
        // P4 持久化实测（两段式）：
        //   .smoketest-persist       → 造初始潜艇 + 装配成物理船 + 损伤两格，然后正常停服存档
        //   .smoketest-persist-check → 依赖 onServerStarted 的认领，200 tick 后断言船已接回
        if (runPersistScenario(event.getServer(), new File(".smoketest-persist"),
                new File("run/.smoketest-persist"), false)
                | runPersistScenario(event.getServer(), new File(".smoketest-persist-check"),
                        new File("run/.smoketest-persist-check"), true)) {
            return;
        }
        if (runMissionScenario(event.getServer(), new File(".smoketest-mission"),
                new File("run/.smoketest-mission"))) {
            return;
        }
        // 隔离场景优先：run/.smoketest-vs 只跑 VsFloodSmoke（水面空腔灌水实验），不跑总自检
        File vsMarker = new File(".smoketest-vs");
        if (!vsMarker.isFile()) {
            vsMarker = new File("run/.smoketest-vs");
        }
        if (vsMarker.isFile()) {
            MinecraftServer vsServer = event.getServer();
            ServerLevel vsDeep = vsServer.getLevel(ModDimensions.THE_DEEP);
            boolean started = vsDeep != null && VsSupport.available() && VsFloodSmoke.begin(vsDeep);
            if (!started) {
                BarotraumaMod.LOGGER.warn("[smoketest-vs] 场景无法启动（维度或 VS2 不可用）");
            }
            if (!vsMarker.delete()) {
                BarotraumaMod.LOGGER.warn("[smoketest-vs] 无法删除标记文件 {}", vsMarker.getAbsolutePath());
            }
            if (!started) {
                vsServer.halt(false);
            }
            return;
        }
        File marker = new File(".smoketest");
        if (!marker.isFile()) {
            marker = new File("run/.smoketest");
        }
        if (!marker.isFile()) {
            return;
        }
        MinecraftServer server = event.getServer();
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        BarotraumaMod.LOGGER.info("[smoketest] deep level = {}", deep);
        if (deep != null) {
            deep.getChunk(0, 0); // 生成哨站区块
            BlockState outpostFloor = deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_SPAWN_Y - 1, 0));
            BlockState outpostAir = deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_SPAWN_Y, 0));

            int water = 0;
            int rock = 0;
            int air = 0;
            for (int y = ModDimensions.WATER_TOP_Y; y >= ModDimensions.WATER_BOTTOM_Y; y--) {
                BlockState state = deep.getBlockState(new BlockPos(64, y, 64));
                if (state.is(Blocks.WATER)) {
                    water++;
                } else if (state.isAir()) {
                    air++;
                } else {
                    rock++;
                }
            }
            BarotraumaMod.LOGGER.info("[smoketest] outpost floor={} air={}", outpostFloor, outpostAir);

            // 气密性：哨站内部不允许有水
            int leaked = 0;
            for (int x = -18; x <= 18; x++) {
                for (int z = -10; z <= 10; z++) {
                    for (int y = ModDimensions.OUTPOST_SPAWN_Y; y <= ModDimensions.OUTPOST_SPAWN_Y + 16; y++) {
                        if (deep.getBlockState(new BlockPos(x, y, z)).is(Blocks.WATER)) {
                            leaked++;
                        }
                    }
                }
            }
            BarotraumaMod.LOGGER.info("[smoketest] outpost leaked water blocks = {}", leaked);

            // 新布局几何：哨站顶装甲（y=-44）上应直接是顶板岩（贴岩壁），装甲下一格缝隙（y=-45，
            // 压平区天然水层顶部）应是水＝"水池贴顶、哨站上沿嵌进岩壁"的观感来源
            BarotraumaMod.LOGGER.info("[smoketest] roof seal: armor(0,-44)={} rock(0,-43)={}",
                    deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_Y + 10, 0)),
                    deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_Y + 11, 0)));
            BarotraumaMod.LOGGER.info("[smoketest] pool: beside hull (22,-54)={} station ceiling (0,-45)={}",
                    deep.getBlockState(new BlockPos(22, ModDimensions.OUTPOST_Y, 0)),
                    deep.getBlockState(new BlockPos(0, -45, 0)));
            BarotraumaMod.LOGGER.info("[smoketest] door={} outside={} shell={}",
                    deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_SPAWN_Y, 12)),
                    deep.getBlockState(new BlockPos(0, ModDimensions.OUTPOST_SPAWN_Y, 14)),
                    deep.getBlockState(new BlockPos(20, ModDimensions.OUTPOST_Y, 0)));

            // 分层统计：远离哨站的 48x48 区域，看每个深度有多少岩体、多少"被岩石上下夹住的水"
            // 切片可视图：# 岩石  ~ 水  空格 空气
            for (int centerY : new int[]{-300, -600, -900}) {
                StringBuilder sb = new StringBuilder("\n[smoketest] slice z=200, x=176..207, y="
                        + (centerY + 11) + ".." + (centerY - 12) + "\n");
                for (int y = centerY + 11; y >= centerY - 12; y--) {
                    sb.append(String.format("%6d ", y));
                    for (int x = 176; x <= 207; x++) {
                        BlockState state = deep.getBlockState(new BlockPos(x, y, 200));
                        if (state.is(Blocks.WATER)) {
                            sb.append('~');
                        } else if (state.isAir()) {
                            sb.append(' ');
                        } else {
                            sb.append('#');
                        }
                    }
                    sb.append('\n');
                }
                BarotraumaMod.LOGGER.info(sb.toString());
            }

            // 主干道：水平切片，看是否有一条贯穿岩体的水走廊
            StringBuilder map = new StringBuilder("\n[smoketest] horizontal slice y=-610, x=128..175, z=128..175\n");
            for (int z = 128; z <= 175; z++) {
                for (int x = 128; x <= 175; x++) {
                    BlockState state = deep.getBlockState(new BlockPos(x, -610, z));
                    map.append(state.is(Blocks.WATER) ? '~' : (state.isAir() ? ' ' : '#'));
                }
                map.append('\n');
            }
            BarotraumaMod.LOGGER.info(map.toString());

            // 体积占比：32×32×32 的方块里有多少是水（衡量隧道密度）
            for (int centerY : new int[]{-300, -600, -900}) {
                int waterCells = 0;
                int totalCells = 0;
                for (int x = 128; x < 160; x++) {
                    for (int z = 128; z < 160; z++) {
                        for (int y = centerY - 16; y < centerY + 16; y++) {
                            totalCells++;
                            if (deep.getBlockState(new BlockPos(x, y, z)).is(Blocks.WATER)) {
                                waterCells++;
                            }
                        }
                    }
                }
                BarotraumaMod.LOGGER.info("[smoketest] volume y={}±16: water {}/{} = {}%",
                        centerY, waterCells, totalCells, Math.round(waterCells * 1000.0 / totalCells) / 10.0);
            }
            BarotraumaMod.LOGGER.info("[smoketest] column(64,64): water={} rock={} air={}", water, rock, air);
            BarotraumaMod.LOGGER.info("[smoketest] min_y={} height={}",
                    deep.getMinBuildHeight(), deep.getHeight());
            shipSelfTest(deep);
            com.opamb.barotrauma.blockentity.ShipCoreBlockEntity starter = StarterSub.ensure(deep);
            if (starter != null && starter.state() != null) {
                BarotraumaMod.LOGGER.info("[smoketest] starter sub -> {}",
                        starter.state().summary().getString().replace('\n', '|'));
            } else {
                BarotraumaMod.LOGGER.warn("[smoketest] starter sub missing at {}", StarterSub.corePos());
            }
            BarotraumaMod.LOGGER.info("[smoketest] dimType: skyLight={} ceiling={} ambient={} minY={} height={}",
                    deep.dimensionType().hasSkyLight(),
                    deep.dimensionType().hasCeiling(),
                    deep.dimensionType().ambientLight(),
                    deep.dimensionType().minY(),
                    deep.dimensionType().height());
            BarotraumaMod.LOGGER.info("[smoketest] biome at outpost = {}",
                    deep.getBiome(new BlockPos(0, ModDimensions.OUTPOST_Y, 0)).unwrapKey()
                            .map(key -> key.location().toString()).orElse("?"));
            BarotraumaMod.LOGGER.info("[smoketest] light at (0,{},0): sky={} block={}", ModDimensions.OUTPOST_Y,
                    deep.getBrightness(LightLayer.SKY, new BlockPos(0, ModDimensions.OUTPOST_Y, 0)),
                    deep.getBrightness(LightLayer.BLOCK, new BlockPos(0, ModDimensions.OUTPOST_Y, 0)));
        }
        if (!marker.delete()) {
            BarotraumaMod.LOGGER.warn("[smoketest] 无法删除标记文件 {}", marker.getAbsolutePath());
        }
        if (smokeTicks <= 0) {
            server.halt(false);
        }
    }

    /** 实时模拟的验证：等 200 tick（10 秒）后打印船状态再关服。 */
    @SubscribeEvent
    public static void onServerTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        if (persistTicks > 0) {
            persistTicks--;
            if (!persistPhase1 && VsSupport.available()) {
                ServerLevel deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
                if (deep != null) VsPilot.tryAdoptTick(deep);
            }
            tickPersistScenario(event.getServer());
            return;
        }
        if (missionTicks > 0) {
            missionTicks--;
            if (missionTicks == 0) {
                tickMissionScenario(event.getServer());
            }
            return;
        }
        // 物理船：补挂上一 tick 没挂上的推进器（VS2 装配后要过一 tick 才认这艘船）
        if (VsSupport.available()) {
            ServerLevel deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
            if (deep != null) {
                VsPilot.tryAdoptTick(deep);
            }
            VsPilot.tick();
        }
        // 战役：无人航路点靠“靠近目的坐标”抵达（有站时仍靠泊）
        com.opamb.barotrauma.campaign.CampaignManager.tick(event.getServer());
        // 隔离场景（.smoketest-vs）：自己管自己的节奏，跑完关服
        if (VsFloodSmoke.active()) {
            net.minecraft.server.level.ServerLevel deep =
                    event.getServer().getLevel(ModDimensions.THE_DEEP);
            if (deep != null && VsFloodSmoke.tick(deep)) {
                event.getServer().halt(false);
            }
            return;
        }
        if (smokeTicks <= 0) {
            return;
        }
        if (smokeTicks == 200) {
            beginVsSmoke(event.getServer());
        }
        smokeTicks--;
        if (smokeTicks == 0) {
            if (smokeCore != null && smokeCore.state() != null) {
                BarotraumaMod.LOGGER.info("[smoketest] live 200 ticks summary -> {}",
                        smokeCore.state().summary().getString().replace('\n', '|'));
                BarotraumaMod.LOGGER.info("[smoketest] live 200 ticks report -> {}",
                        smokeCore.state().liveReport().getString());
            }
            if (VsSupport.available() && VsPilot.hasShip()) {
                net.minecraft.server.level.ServerLevel deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
                if (deep != null) {
                    BarotraumaMod.LOGGER.info("[smoketest] {}", VsPilot.finishSmoke(deep));
                }
            }
            event.getServer().halt(false);
        }
    }

    /** 物理船自检：把船收成 VS2 刚体并给满推力，真正的位移要等物理步跑起来才看得到。 */
    private static void beginVsSmoke(net.minecraft.server.MinecraftServer server) {
        if (!VsSupport.available() || smokeCore == null || smokeCore.state() == null) {
            BarotraumaMod.LOGGER.info("[smoketest] 物理船：跳过（没装 VS2 或没有船核心）");
            return;
        }
        net.minecraft.server.level.ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) {
            return;
        }
        // 用 collectBlocks（包围盒里所有船方块）而不是 geometry.hull()：声纳台往往挂在船壳外面，
        // 不属于"最大连通分量"，用 hull() 装船会把它留在原地——那就是"船和声纳不是一体的"。
        java.util.Set<BlockPos> blocks = smokeCore.state().collectBlocks(deep);
        BarotraumaMod.LOGGER.info("[smoketest] 装船方块集 {} 格（hull {} 格）",
                blocks.size(), smokeCore.state().geometry().hull().size());
        BarotraumaMod.LOGGER.info("[smoketest] {}", VsPilot.beginSmoke(deep, blocks,
                smokeCore.state(), smokeCore.getBlockPos()));
    }

    /** 兜底：万一维度被写在别处，也可以从主世界传送门坐标判断。 */
    static boolean isDeep(Level level) {
        return level.dimension().equals(ModDimensions.THE_DEEP);
    }
}
