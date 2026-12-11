package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.network.CampaignStatePacket;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.ship.vs.VsSupport;
import com.opamb.barotrauma.world.BeaconStation;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DeepSeaChunkGenerator;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.StarterSub;
import com.opamb.barotrauma.world.StarterOutpost;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 战役的出航、返港和任务结算。 */
public final class CampaignManager {
    // 只保留旧测试/诊断 API，不用于抵达判定。
    public static final double ARRIVAL_HORIZONTAL = 64, ARRIVAL_VERTICAL = 32;
    private static final String LAST_VOYAGE = "BarotraumaLastVoyage";
    private static final String REJOIN_PENDING = "BarotraumaRejoinPending";
    private static final String LOGGED_OUT_ABOARD = "BarotraumaLoggedOutAboard";
    private static final String LOGOUT_SHIP_POSITION = "BarotraumaLogoutShipPosition";
    private record PendingDeparture(ServerLevel level, UUID requester, int origin, int destination,
                                    List<String> missions, long earliest, long expires) {}
    private static PendingDeparture pendingDeparture;
    private record PendingBorderJump(ServerLevel level, int destination, long earliest, long expires) {}
    private static PendingBorderJump pendingBorderJump;
    private record BoardingCheck(UUID voyage, long tick, long expires) {}
    private static final Map<UUID, BoardingCheck> boardingChecks = new HashMap<>();
    private CampaignManager() {}

    /** 从当前节点出发到相邻节点。 */
    public static boolean startTravel(ServerPlayer player, int destination) {
        ServerLevel deep = player.server.getLevel(ModDimensions.THE_DEEP);
        return deep != null && startTravel(player, CampaignState.wallet(deep).currentNode(), destination, List.of());
    }

    /** 校验相邻边、阶段与全员登船后开始下潜。 */
    public static boolean startTravel(ServerPlayer player, int origin, int destination, List<String> ids) {
        return startTravel(player, origin, destination, ids, false);
    }

    /** 正常界面首次装配时，让 VS2 先在原泊位完成船坞区块注册。 */
    public static boolean requestTravel(ServerPlayer player, int origin, int destination, List<String> ids) {
        return startTravel(player, origin, destination, ids, true);
    }

    private static boolean startTravel(ServerPlayer player, int origin, int destination, List<String> ids,
                                       boolean waitForAssembly) {
        ServerLevel deep = player.server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return false;
        CampaignState state = CampaignState.wallet(deep);
        var requestedEdge = state.map() == null ? null : state.map().edge(origin, destination);
        if (requestedEdge != null && requestedEdge.locked() && state.currentNode() == origin) {
            BarotraumaMod.LOGGER.info("[border] blocked departure player={} origin={} destination={}",
                    player.getGameProfile().getName(), origin, destination);
            player.sendSystemMessage(Component.translatable("campaign.barotrauma.chart.locked_info"));
            sync(player);
            return false;
        }
        // 海图勾选的任务 id（字符串）；格式不对、报价已被接取或超出出航上限时拒绝。
        java.util.List<Integer> booked = missionIds(ids);
        if (player.serverLevel() != deep || !player.isAlive() || player.isSpectator()
                || state.round().phase() != RoundPhase.AT_NODE
                || pendingDeparture != null || pendingBorderJump != null
                || state.currentNode() != origin
                || !state.connects(origin, destination)
                || booked == null
                || !com.opamb.barotrauma.mission.MissionNpc.canBook(deep, player, origin, destination, booked)) {
            BarotraumaMod.LOGGER.info("[campaign] 下潜被拒绝：level={} alive={} spectator={} phase={} current={} origin={} dest={} ids={}",
                    player.serverLevel() == deep, player.isAlive(), player.isSpectator(),
                    state.round().phase(), state.currentNode(), origin, destination, ids);
            player.sendSystemMessage(Component.translatable("campaign.barotrauma.invalid"));
            sync(player);
            return false;
        }
        List<ServerPlayer> players = crew(deep);
        DockingBay.Site station = currentSite(state);
        boolean assembledHere = !VsState.active();
        if (players.stream().anyMatch(p -> !p.isAlive())
                || (station == null && (assembledHere || !crewAboard(deep)))
                || (!assembledHere && station != null && !canDepartBerth(deep, station))) {
            return departureFailed(player, "请把潜艇开回出发泊位，并让船员做好出航准备");
        }

        ensureCheckpoint(deep);

        var connection = CampaignLevels.connection(origin, destination);
        if (!(deep.getChunkSource().getGenerator() instanceof DeepSeaChunkGenerator generator)) {
            return departureFailed(player, "深海区块生成器不可用");
        }
        var level = connection.level(generator.terrainSeed(deep));
        var anchor = CampaignLevels.anchor(level);
        DockingBay.Site start = connection.endpoint(level, origin);
        DockingBay.Site end = connection.endpoint(level, destination);
        boolean startHasOutpost = CampaignLevels.hasOutpost(origin);
        boolean endHasOutpost = CampaignLevels.hasOutpost(destination);
        MissionInstance.preloadNear(deep, start.at(0, MissionInstance.ANCHOR_Y, 0), 2);
        MissionInstance.preloadNear(deep, end.at(0, MissionInstance.ANCHOR_Y, 0), 1);
        if (state.wasSettled(origin)) DockingBay.ensureDevelopedEntrance(deep, start);
        if (state.wasSettled(destination)) DockingBay.ensureDevelopedEntrance(deep, end);
        if ((startHasOutpost && !DockingBay.hasBerth(deep, start))
                || (endHasOutpost && !DockingBay.hasBerth(deep, end))) {
            return departureFailed(player, "航行关的对接入口未生成");
        }
        if (startHasOutpost) DockingBay.repairEntranceRoof(deep, start);
        if (endHasOutpost) DockingBay.repairEntranceRoof(deep, end);

        if (station != null) {
            DockingBay.setHatchOpen(deep, station, false);
        }
        if (assembledHere) {
            String result = launchStarter(deep, station);
            if (!VsState.active()) {
                DockingBay.setHatchOpen(deep, station, true);
                return departureFailed(player, result);
            }
            if (waitForAssembly) {
                long now = deep.getGameTime();
                pendingDeparture = new PendingDeparture(deep, player.getUUID(), origin, destination,
                        List.copyOf(ids), now + 5L, now + 120L);
                return true;
            }
        }

        Vec3 before = VsPilot.shipPosition();
        Vec3 target = Vec3.atBottomCenterOf(start.at(0, MissionInstance.ANCHOR_Y, 0));
        List<Vec3> positions = VsState.boardingPositions(deep, players.size());
        String moveError = before == null || positions.size() != players.size()
                ? "船内可用登船点不足" : VsPilot.checkTransfer(deep, target);
        if (moveError == null) {
            moveError = VsPilot.teleportShipTo(deep, target);
        }
        if (moveError != null) {
            if (assembledHere) {
                VsPilot.dock(deep, true);
                DockingBay.setHatchOpen(deep, station, true);
            }
            return departureFailed(player, moveError);
        }

        ShipState ship = VsPilot.state();
        if (ship != null) {
            ship.setThrottle(0, 0, 0);
            ship.setHelm(0, 0, 0);
            ship.setAutopilotHold(false);
        }
        state.selectMissions(ids);
        state.beginTravel(destination, deep.getGameTime(), startHasOutpost, endHasOutpost);
        state.setInstance(anchor.x(), anchor.y(), anchor.z());
        state.round().setLevel(level.type().id(), level.seed(), level.difficulty(),
                level.startDistance(), MissionInstance.SPACING, level.terrain());
        state.round().updateConnection(true);
        restoreRoute(state.round());
        if (connection.edge() != null && BeaconStation.supports(connection.edge())) {
            var position = BeaconStation.prepare(deep, connection.edge(), generator.terrainSeed(deep));
            state.round().placeBeacon(position);
            if (position == null && !connection.edge().beaconActive()) {
                state.removeUnplacedBeacon(origin, destination);
                CampaignLevels.setServerMap(state.map());
            }
        }

        Vec3 shift = target.subtract(before);
        for (int i = 0; i < players.size(); i++) {
            ServerPlayer online = players.get(i);
            Vec3 pos = positions.get(i).add(shift);
            if (online.connection != null) {
                ModNetwork.sendToPlayer(online, new com.opamb.barotrauma.network.SwimStatePacket(
                        false, false, com.opamb.barotrauma.network.SwimStatePacket.DETACH_FOR_DOCK));
            }
            online.stopRiding();
            com.opamb.barotrauma.ship.vs.VsServerDrag.detach(online);
            online.teleportTo(deep, pos.x, pos.y, pos.z, online.getYRot(), online.getXRot());
            online.setDeltaMovement(Vec3.ZERO);
            online.fallDistance = 0;
            board(state, online);
            if (online.connection != null) {
                long now = deep.getGameTime();
                boardingChecks.put(online.getUUID(), new BoardingCheck(state.round().voyageId(), now + 12, now + 60));
            }
            online.sendSystemMessage(Component.translatable("campaign.barotrauma.boarded"));
        }
        com.opamb.barotrauma.data.MissionSavedData.get(deep).endVisit(origin);
        com.opamb.barotrauma.station.StoreService.deliverPendingOnDeparture(deep, VsPilot.corePos(), players);
        if (!booked.isEmpty()) {
            com.opamb.barotrauma.mission.MissionNpc.accept(player, origin, destination, booked);
            for (ServerPlayer online : deep.players()) {
                if (online == player || online.connection == null) continue;
                ModNetwork.sendToPlayer(online, com.opamb.barotrauma.network.MissionStatePacket.build(online, deep));
            }
        }
        com.opamb.barotrauma.world.MineralVeins.spawnForTravel(
                deep, level, connection.endpoint(level, connection.first()), booked, generator.terrainSeed(deep));
        BarotraumaMod.LOGGER.info("[campaign] 离港 {} → {}，关卡 {}，种子 {}，难度 {}，泊位 {} → {}",
                origin, destination, level.type().id(), level.seed(), level.difficulty(), start, end);
        if (level.type() == com.opamb.barotrauma.world.level.LevelType.COLD_CAVERNS_TRANSITION) {
            BarotraumaMod.LOGGER.info("[border] loaded biome=europanridge type=LocationConnection preset={} seed={} hash={} width={} ship={} voyage={} crew={}",
                    level.type().id(), connection.edge().seed(), level.seed(), connection.edge().width(), target,
                    state.round().voyageId(), players.stream().map(p -> p.getGameProfile().getName() + "@" + p.position()).toList());
        }
        CampaignSpectating.nextRound(deep);
        if (hasBeaconObjective(state)) announceBeacon(deep, "campaign.barotrauma.beacon_objective");
        syncAll(player.server);
        saveCampaign(deep);
        return true;
    }

    private static boolean departureFailed(ServerPlayer player, String reason) {
        BarotraumaMod.LOGGER.warn("[campaign] 离港失败：{}", reason);
        player.sendSystemMessage(Component.translatable("campaign.barotrauma.instance_failed", reason));
        sync(player);
        return false;
    }

    private static List<ServerPlayer> crew(ServerLevel level) {
        return level.players().stream().filter(player -> !player.isSpectator()).toList();
    }

    public static boolean crewAboard(ServerLevel level) {
        return crew(level).stream().allMatch(player -> player.isAlive()
                && Boolean.TRUE.equals(VsState.queryInsideCompartment(level, player.position())));
    }

    public static boolean canFinishPassage(ServerLevel level, @org.jetbrains.annotations.Nullable DockingBay.Site approach) {
        return crew(level).stream().anyMatch(player -> player.isAlive() && !CampaignSpectating.pending(player)
                && (VsPilot.isAboard(level, player) || (approach != null
                && approach.equals(DockingBay.siteAt(player.getBlockX(), player.getBlockZ()))
                && DockingBay.isDryPassage(level, player.getBoundingBox().getCenter()))));
    }

    private static boolean canDepartBerth(ServerLevel level, DockingBay.Site station) {
        Vec3 ship = VsPilot.shipPosition();
        return ship != null && ship.distanceToSqr(Vec3.atCenterOf(
                DockingBay.dockCore(station, StarterSub.layout(level)))) < 24.0D * 24.0D;
    }

    /** 海图下潜包里勾的任务 id（字符串）→ int；格式不对返回 null。 */
    private static java.util.List<Integer> missionIds(List<String> ids) {
        java.util.List<Integer> out = new java.util.ArrayList<>(ids.size());
        for (String id : ids) {
            try {
                out.add(Integer.parseInt(id));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }

    /** 出发站是否已经由世界生成铺出来（旧存档的区块不会补生成）。 */
    public static DockingBay.Site currentSite(CampaignState state) {
        if (!CampaignLevels.hasOutpost(state.currentNode())) {
            return null;
        }
        RoundState round = state.round();
        if (round.stationNode() >= 0) {
            return CampaignLevels.station(round.stationNode());
        }
        if (round.hasInstance()) {
            return new DockingBay.Site(round.instanceX(), round.instanceZ());
        }
        return CampaignLevels.station(state.currentNode());
    }

    public static boolean spawnNewCrewAtStation(ServerPlayer player, ServerLevel deep) {
        CampaignState state = CampaignState.get(deep);
        DockingBay.Site site = currentSite(state);
        if (site == null || state.round().phase() != RoundPhase.AT_NODE || !player.isAlive()) return false;
        BlockPos hall = site.at(4, -62, 5);
        deep.getChunkAt(hall);
        BlockPos staff = StarterOutpost.staffSpot(deep, site, com.opamb.barotrauma.entity.NpcEntity.ROLE_MISSION);
        BlockPos spawn = staff == null ? hall : staff.north(2);
        if (!safeStationSpawn(deep, player, spawn)) {
            spawn = com.opamb.barotrauma.mission.MissionNpc.spotFor(deep, site);
            if (spawn == null || !safeStationSpawn(deep, player, spawn)) return false;
        }
        if (state.currentNode() == CampaignMap.START_NODE) StarterSub.ensure(deep);
        Vec3 entry = Vec3.atBottomCenterOf(spawn);
        player.teleportTo(deep, entry.x, entry.y, entry.z, 0, 0);
        player.setRespawnPosition(ModDimensions.THE_DEEP, spawn, 0, true, false);
        return true;
    }

    private static boolean safeStationSpawn(ServerLevel deep, ServerPlayer player, BlockPos pos) {
        Vec3 entry = Vec3.atBottomCenterOf(pos);
        return deep.hasChunkAt(pos) && deep.getBlockState(pos.below()).isSolid()
                && com.opamb.barotrauma.world.OceanEnvironment.isInOutpostDryZone(deep, entry)
                && deep.noCollision(player, player.getBoundingBox().move(entry.subtract(player.position())));
    }

    /** 深海玩家从旧关卡重连时，先尝试回到当前站区或潜艇。 */
    public static boolean rejoinScene(ServerPlayer player, ServerLevel deep, boolean force) {
        if (!player.isAlive() || player.isSpectator() || (!force && player.level() != deep)) {
            return false;
        }
        CampaignState state = CampaignState.get(deep);
        RoundState round = state.round();
        Vec3 spawn;
        boolean restoredAboard = false;
        if (round.connection()) {
            var current = CampaignLevels.regionConnection(round.instanceX(), round.instanceZ());
            var saved = CampaignLevels.regionConnection(player.getBlockX(), player.getBlockZ());
            var tag = player.getPersistentData();
            UUID voyage = round.voyageId();
            boolean sameVoyage = !tag.hasUUID(LAST_VOYAGE) || voyage == null
                    || voyage.equals(tag.getUUID(LAST_VOYAGE));
            if (!VsState.active()) {
                tag.putBoolean(REJOIN_PENDING, true);
                return true;
            }
            if (!force && !tag.getBoolean(LOGGED_OUT_ABOARD) && sameVoyage
                    && current != null && current.equals(saved)) {
                board(state, player);
                tag.remove(REJOIN_PENDING);
                return false;
            }
            spawn = restoreLogoutPosition(player, deep, voyage);
            restoredAboard = spawn != null;
            if (spawn == null) {
                List<Vec3> positions = VsState.boardingPositions(deep, 1);
                if (positions.isEmpty()) {
                    tag.putBoolean(REJOIN_PENDING, true);
                    return true;
                }
                spawn = positions.get(0);
            }
        } else if (round.stationNode() >= 0) {
            DockingBay.Site site = CampaignLevels.station(round.stationNode());
            if (!force && site.equals(DockingBay.siteAt(player.getBlockX(), player.getBlockZ()))) return false;
            Vec3 local = StarterSub.layout(deep).spawn();
            spawn = local.add(site.x(), site.y(0), site.z());
            BlockPos feet = BlockPos.containing(spawn);
            deep.getChunkAt(feet);
            if (!deep.noCollision(player, player.getBoundingBox().move(spawn.subtract(player.position())))) {
                spawn = Vec3.atBottomCenterOf(site.at(4, -62, 3));
            }
        } else {
            return false;
        }
        player.stopRiding();
        // VS2 can already have loaded the saved relative position before Forge fires login.
        // Skip a second world-space teleport if it already placed the player at this spot.
        boolean alreadyAtSavedPosition = restoredAboard && player.serverLevel() == deep
                && player.position().distanceToSqr(spawn) < 0.1D * 0.1D;
        if (!alreadyAtSavedPosition && VsSupport.available()) {
            com.opamb.barotrauma.ship.vs.VsServerDrag.detach(player);
        }
        if (player.connection != null) {
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
            if (!alreadyAtSavedPosition) {
                ModNetwork.sendToPlayer(player, new com.opamb.barotrauma.network.SwimStatePacket(
                        false, false, com.opamb.barotrauma.network.SwimStatePacket.DETACH_FOR_DOCK));
            }
        }
        if (!alreadyAtSavedPosition) {
            player.teleportTo(deep, spawn.x, spawn.y, spawn.z, player.getYRot(), player.getXRot());
        }
        player.setDeltaMovement(Vec3.ZERO);
        if (restoredAboard) VsPilot.resumeAboard(deep, player);
        player.fallDistance = 0;
        player.getPersistentData().remove(REJOIN_PENDING);
        player.getPersistentData().remove(LOGGED_OUT_ABOARD);
        player.getPersistentData().remove(LOGOUT_SHIP_POSITION);
        if (round.isDiving()) board(state, player);
        return true;
    }

    /** A safe seat on the current physical or docked campaign submarine. */
    static Vec3 returnToShipPosition(ServerLevel deep) {
        CampaignState state = CampaignState.get(deep);
        if (VsPilot.hasShip()) {
            var positions = VsState.boardingPositions(deep, 1);
            return positions.isEmpty() ? null : positions.get(0);
        }
        if (state.round().isDiving()) return null;
        DockingBay.Site station = currentSite(state);
        if (station == null || starterCorePos(deep, station) == null) return null;
        Vec3 spawn = StarterSub.layout(deep).spawn().add(station.x(), station.y(0), station.z());
        BlockPos feet = BlockPos.containing(spawn);
        deep.getChunkAt(feet);
        return deep.noCollision(new net.minecraft.world.phys.AABB(spawn.x - 0.3, spawn.y, spawn.z - 0.3,
                spawn.x + 0.3, spawn.y + 1.8, spawn.z + 0.3)) ? spawn : null;
    }

    static void rememberLogout(ServerPlayer player) {
        var tag = player.getPersistentData();
        tag.remove(LOGGED_OUT_ABOARD);
        tag.remove(LOGOUT_SHIP_POSITION);
        ServerLevel level = player.serverLevel();
        if (!player.isAlive() || player.isSpectator() || !level.dimension().equals(ModDimensions.THE_DEEP)) {
            return;
        }
        RoundState round = CampaignState.get(level).round();
        if (!round.isDiving() || !VsPilot.isAboard(level, player)) return;

        tag.putBoolean(LOGGED_OUT_ABOARD, true);
        Long shipId = VsState.queryActiveShipId(level);
        UUID voyage = round.voyageId();
        Vec3 local = VsPilot.worldToAssemblyPoint(level, player.position());
        if (shipId == null || voyage == null || local == null) return;
        var position = new net.minecraft.nbt.CompoundTag();
        position.putUUID("Voyage", voyage);
        position.putLong("Ship", shipId);
        position.putDouble("X", local.x);
        position.putDouble("Y", local.y);
        position.putDouble("Z", local.z);
        tag.put(LOGOUT_SHIP_POSITION, position);
    }

    private static Vec3 restoreLogoutPosition(ServerPlayer player, ServerLevel level, UUID voyage) {
        var position = player.getPersistentData().getCompound(LOGOUT_SHIP_POSITION);
        Long shipId = VsState.queryActiveShipId(level);
        if (voyage == null || !position.hasUUID("Voyage") || !voyage.equals(position.getUUID("Voyage"))
                || shipId == null || shipId != position.getLong("Ship")) {
            return null;
        }
        Vec3 local = new Vec3(position.getDouble("X"), position.getDouble("Y"), position.getDouble("Z"));
        return VsPilot.safeRejoinPosition(level, player, local);
    }

    private static void board(CampaignState state, ServerPlayer player) {
        UUID voyage = state.round().voyageId();
        if (voyage != null) player.getPersistentData().putUUID(LAST_VOYAGE, voyage);
    }

    static void markBoarded(ServerLevel deep, ServerPlayer player) {
        board(CampaignState.get(deep), player);
    }

    static void ensureCheckpoint(ServerLevel deep) {
        var server = deep.getServer();
        if (CampaignCheckpoint.enabled(server) && !CampaignCheckpoint.available(CampaignCheckpoint.worldDirectory(server))
                && CampaignState.get(deep).round().phase() == RoundPhase.AT_NODE) {
            saveCampaign(deep);
            CampaignCheckpoint.captureSavedWorld(server);
        }
    }

    static void saveCampaign(ServerLevel deep) {
        VsPilot.flushShipRecord(deep);
        deep.getServer().saveEverything(false, true, true);
    }

    private static String launchStarter(ServerLevel deep, DockingBay.Site site) {
        BlockPos pos = starterCorePos(deep, site);
        if (pos == null || !(deep.getBlockEntity(pos) instanceof ShipCoreBlockEntity core)) {
            return "找不到出发泊位的潜艇核心";
        }
        ShipState state = core.state() != null ? core.state() : core.rescan(deep);
        return VsPilot.launch(deep, state.collectBlocks(deep), state, core.getBlockPos());
    }

    /** 找到这个站停靠的出生潜艇核心；儒艮号只在主站，旧存档兼容 -75/-77。 */
    private static BlockPos starterCorePos(ServerLevel deep, com.opamb.barotrauma.world.DockingBay.Site site) {
        StarterSub.Layout layout = StarterSub.layout(deep);
        if (layout.dugong()) {
            // 儒艮号只在主站；驾驶室改过后核心可能比标称位置低一格。
            if (com.opamb.barotrauma.world.DockingBay.Site.MAIN.equals(site)) {
                ShipCoreBlockEntity core = StarterSub.starterCore(deep);
                return core == null ? null : core.getBlockPos();
            }
            BlockPos pos = com.opamb.barotrauma.world.DockingBay.dockCore(site, layout);
            deep.getChunkAt(pos);
            return deep.getBlockEntity(pos) instanceof ShipCoreBlockEntity ? pos : null;
        }
        BlockPos pos = site.at(1, StarterSub.ORIGIN_Y + 1, -3);
        deep.getChunkAt(pos);
        if (deep.getBlockEntity(pos) instanceof ShipCoreBlockEntity) {
            return pos;
        }
        if (com.opamb.barotrauma.world.DockingBay.Site.MAIN.equals(site)) {
            for (BlockPos legacy : List.of(StarterSub.oldCorePos(), StarterSub.legacyCorePos())) {
                deep.getChunkAt(legacy);
                if (deep.getBlockEntity(legacy) instanceof ShipCoreBlockEntity) {
                    return legacy;
                }
            }
        }
        return null;
    }

    /**
     * 把 RoundState 里的关卡配置重放回 {@code MissionInstance} 静态桥。
     *
     * <p>读档、每 tick、服务器启动都走这里：槽位换算/距离回退/哨站标记只有一份规则。
     * 旧存档的槽位间距和锚点以保存值为准。</p>
     */
    public static void restoreRoute(RoundState round) {
        if (!round.hasInstance()) {
            MissionInstance.publishRoute(null, Integer.MIN_VALUE, true, true);
            return;
        }
        var connection = round.connection() ? CampaignLevels.regionConnection(round.instanceX(), round.instanceZ()) : null;
        if (round.connection() && connection == null) {
            MissionInstance.publishRoute(null, Integer.MIN_VALUE, true, true);
            return;
        }
        int slot = connection != null ? connection.slot()
                : MissionInstance.slotForX(round.instanceX(), round.levelSpacing());
        com.opamb.barotrauma.world.level.LevelType type =
                com.opamb.barotrauma.world.level.LevelType.fromId(round.levelType());
        com.opamb.barotrauma.world.level.LevelParams params = type.params();
        int fallbackDistance = round.terrain() == com.opamb.barotrauma.world.level.TerrainTemplate.LEGACY
                ? params.routeLength() : params.terrainRouteLength();
        int distance = round.levelDistance() > 0 ? round.levelDistance() : fallbackDistance;
        int width = connection != null && connection.edge() != null ? connection.edge().width() : 0;
        MissionInstance.RouteLevel level = new MissionInstance.RouteLevel(
                slot, type, round.levelSeed(), round.levelDifficulty(), distance,
                round.instanceX(), round.terrain(), width);
        // AT_NODE 也恢复哨站标记：routeSlot 不随存档保存，重启后默认 true 会在无人航路点建站。
        // 关卡配置与标记一次写锁发布，生成线程不会读到"新关卡 + 旧 routeSlot"。
        boolean reversed = connection != null && round.isDiving() && round.origin() == connection.second();
        MissionInstance.publishRoute(level, slot,
                reversed ? round.endHasOutpost() : round.startHasOutpost(),
                reversed ? round.startHasOutpost() : round.endHasOutpost());
    }

    public static void tick(MinecraftServer server) {
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return;
        CampaignLobby.tick(deep);
        continueBorderJump(deep);
        continueDeparture(deep);
        CampaignState state = CampaignState.wallet(deep);
        RoundState round = state.round();
        CampaignSpectating.tick(deep);
        if (round.phase() == RoundPhase.FAILED) {
            BeaconStation.keepLoaded(deep, round.beacon(), false);
            return;
        }
        restoreRoute(round);
        if (round.isDiving() && round.beacon() != null) {
            if (deep.getGameTime() % 20 == 0) BeaconStation.keepLoaded(deep, round.beacon(), true);
            if (hasBeaconObjective(state) && !round.beaconObjectiveShown()
                    && BeaconStation.working(deep, round.beacon())) {
                round.showBeaconObjectiveComplete();
                state.setDirty();
                BarotraumaMod.LOGGER.info("[beacon] {} → {} 开始传输，声呐 {}",
                        round.origin(), round.destination(), round.beacon().toShortString());
                announceBeacon(deep, "campaign.barotrauma.beacon_online");
                syncAll(server);
            }
        }
        boardingChecks.entrySet().removeIf(entry -> {
            BoardingCheck check = entry.getValue();
            if (!round.isDiving() || !check.voyage.equals(round.voyageId())) return true;
            if (deep.getGameTime() < check.tick) return false;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator() || player.serverLevel() != deep
                    || deep.getGameTime() >= check.expires) return true;
            // VS2 先发布刚体变换，再开始模拟目的地的船体碰撞。
            if (!Boolean.TRUE.equals(VsState.queryInsideCompartment(deep, player.position()))) {
                BarotraumaMod.LOGGER.debug("[campaign] 转场后补齐登船落点 {}", player.position());
                rejoinScene(player, deep, true);
            }
            entry.setValue(new BoardingCheck(check.voyage, deep.getGameTime() + 12, check.expires));
            return false;
        });
        // VS2 may restore the block snapshot at the original berth if its saved body is missing.
        if (round.isDiving() && round.connection() && round.startHasOutpost() && !VsPilot.hasShip()
                && deep.getGameTime() % 20 == 0
                && com.opamb.barotrauma.data.ShipSavedData.get(deep).assembled() == null) {
            DockingBay.Site station = CampaignLevels.station(round.origin());
            if (starterCorePos(deep, station) != null) {
                DockingBay.setHatchOpen(deep, station, true);
                finishTravel(deep, state, round.origin(), true);
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isAlive() && player.getPersistentData().getBoolean(REJOIN_PENDING)) {
                rejoinScene(player, deep, true);
            }
        }
        // 在途旧存档仍可抵达以前生成的无人出口。
        if (!round.connection() && round.isDiving() && !round.endHasOutpost()
                && exitAt(deep, VsPilot.shipPosition()) >= 0) {
            finishTravel(deep, state, round.destination(), false);
        }
    }

    static void clearPendingDeparture() {
        pendingDeparture = null;
        pendingBorderJump = null;
        boardingChecks.clear();
    }

    /** 验收指令离开物理艇时，停止本次登船纠偏。 */
    public static void detachForBeaconTeleport(ServerPlayer player) {
        boardingChecks.remove(player.getUUID());
        player.getPersistentData().remove(REJOIN_PENDING);
        com.opamb.barotrauma.ship.vs.VsServerDrag.detach(player);
        if (player.connection != null) {
            ModNetwork.sendToPlayer(player, new com.opamb.barotrauma.network.SwimStatePacket(
                    false, false, com.opamb.barotrauma.network.SwimStatePacket.DETACH_FOR_DOCK));
        }
    }

    /** Shortcut for a fresh OP test campaign. Uses the actual ship and station berth. */
    public static String requestBorderJump(ServerPlayer player, int destination) {
        ServerLevel deep = player.serverLevel();
        if (!deep.dimension().equals(ModDimensions.THE_DEEP) || !player.isAlive() || player.isSpectator()) {
            return "请在深海起始站以存活船员身份执行";
        }
        var state = CampaignState.wallet(deep);
        var target = state.node(destination);
        if (pendingDeparture != null || pendingBorderJump != null || VsState.active()
                || state.round().phase() != RoundPhase.AT_NODE || state.currentNode() != CampaignMap.START_NODE
                || state.roundsCompleted() != 0 || !state.selectedMissions().isEmpty()) {
            return "请从尚未出航、未选择合同的新测试档执行";
        }
        if (!CampaignBorder.hasLockedExit(state.map(), target)) return "目标不是仍封锁的寒冷深穴边境站";
        var station = CampaignLevels.station(destination);
        MissionInstance.preloadNear(deep, station.at(0, -72, 0), 2);
        if (!DockingBay.hasBerth(deep, station)) return "目标站泊位未生成";

        var origin = CampaignLevels.station(CampaignMap.START_NODE);
        DockingBay.setHatchOpen(deep, origin, false);
        String result = launchStarter(deep, origin);
        if (!VsState.active()) {
            DockingBay.setHatchOpen(deep, origin, true);
            return result;
        }
        long now = deep.getGameTime();
        pendingBorderJump = new PendingBorderJump(deep, destination, now + 5, now + 200);
        return null;
    }

    private static void continueBorderJump(ServerLevel deep) {
        var jump = pendingBorderJump;
        long now = deep.getGameTime();
        if (jump == null || jump.level() != deep || now < jump.earliest()) return;
        boolean ready = VsPilot.coreYardPos() != null;
        if (!ready && now < jump.expires()) return;
        pendingBorderJump = null;
        var target = CampaignLevels.station(jump.destination());
        String result = ready ? VsPilot.dockAtCampaignEntrance(deep, target) : "潜艇装配超时";
        if (!ready || VsPilot.hasShip()) {
            var origin = CampaignLevels.station(CampaignMap.START_NODE);
            if (VsPilot.hasShip()) VsPilot.dockAtCampaignEntrance(deep, origin);
            for (ServerPlayer player : crew(deep)) departureFailed(player, result);
            return;
        }

        var state = CampaignState.wallet(deep);
        state.finishTravel(jump.destination(), true);
        restoreRoute(state.round());
        for (ServerPlayer player : crew(deep)) {
            rejoinScene(player, deep, true);
            player.sendSystemMessage(Component.literal("快捷验收已抵达边境站 #" + jump.destination()
                    + "。请上站与边境官员交谈。"));
        }
        com.opamb.barotrauma.mission.MissionNpc.ensureStations(deep);
        saveCampaign(deep);
        if (CampaignCheckpoint.enabled(deep.getServer())) CampaignCheckpoint.captureSavedWorld(deep.getServer());
        syncAll(deep.getServer());
        BarotraumaMod.LOGGER.info("[border] acceptance shortcut docked at station={} bank={} faction={}",
                jump.destination(), state.credits(), state.node(jump.destination()).faction());
    }

    private static void continueDeparture(ServerLevel deep) {
        PendingDeparture pending = pendingDeparture;
        if (pending == null || pending.level != deep || deep.getGameTime() < pending.earliest) return;
        var server = deep.getServer();
        var player = server.getPlayerList().getPlayer(pending.requester);
        var state = CampaignState.get(deep);
        boolean expired = deep.getGameTime() >= pending.expires;
        if (player != null && player.isAlive() && !player.isSpectator() && player.serverLevel() == deep
                && state.round().phase() == RoundPhase.AT_NODE && state.currentNode() == pending.origin
                && !expired) {
            if (VsPilot.coreYardPos() == null) return;
            pendingDeparture = null;
            if (startTravel(player, pending.origin, pending.destination, pending.missions, false)) return;
        }
        pendingDeparture = null;
        if (state.round().phase() == RoundPhase.AT_NODE && state.currentNode() == pending.origin) {
            DockingBay.Site station = currentSite(state);
            if (station != null) DockingBay.setHatchOpen(deep, station, true);
        }
        if (expired && player != null) departureFailed(player, "潜艇装配未就绪，请重新出航");
    }

    /** 在无人端点显示结束航程按钮。返回值为即将进入的海图节点。 */
    public static int exitAt(ServerLevel deep, Vec3 ship) {
        if (ship == null || !deep.dimension().equals(ModDimensions.THE_DEEP)) return -1;
        RoundState round = CampaignState.get(deep).round();
        if (!round.isDiving() || !round.hasInstance()
                || MissionInstance.routeLevel() == null) return -1;
        if (!round.endHasOutpost()
                && ship.distanceToSqr(Vec3.atCenterOf(CampaignLevels.destinationExit(round))) <= 32 * 32) {
            return round.destination();
        }
        if (round.connection() && !round.startHasOutpost()) {
            DockingBay.Site start = CampaignLevels.origin(round);
            if (ship.distanceToSqr(Vec3.atCenterOf(start.at(0, MissionInstance.ANCHOR_Y, 0))) <= 32 * 32) {
                return round.origin();
            }
        }
        return -1;
    }

    public static boolean leaveAtExit(ServerPlayer player, ServerLevel deep) {
        int node = exitAt(deep, VsPilot.shipPosition());
        if (node < 0) return false;
        if (!canFinishPassage(deep, null)) {
            player.sendSystemMessage(Component.translatable("campaign.barotrauma.not_ready"));
            return true;
        }
        finishTravel(deep, CampaignState.get(deep), node, false);
        return true;
    }

    /** 管理员结算只适用于无需转场的旧存档或已经到出口的航次。 */
    public static boolean forceArrive(MinecraftServer server) {
        ServerLevel deep = server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return false;
        CampaignState state = CampaignState.wallet(deep);
        if (!state.round().isDiving() || (state.round().connection()
                && exitAt(deep, VsPilot.shipPosition()) != state.round().destination())) {
            return false;
        }
        finishTravel(deep, state, state.round().destination(), false);
        return true;
    }

    private static int dockingNode(RoundState round, DockingBay.Site approach) {
        if (!round.isDiving() || !round.hasInstance()
                || MissionInstance.routeLevel() == null) return -1;
        if (round.endHasOutpost() && CampaignLevels.destination(round).equals(approach)) return round.destination();
        if (round.startHasOutpost() && CampaignLevels.origin(round).equals(approach)) return round.origin();
        return -1;
    }

    /** 根据航行关对接的入口确定实际落位的独立站区。 */
    public static DockingBay.Site transferDock(ServerLevel deep, DockingBay.Site approach) {
        if (!deep.dimension().equals(ModDimensions.THE_DEEP)) return approach;
        int node = dockingNode(CampaignState.get(deep).round(), approach);
        return node >= 0 ? CampaignLevels.station(node) : approach;
    }

    public static void onDocked(ServerLevel deep, DockingBay.Site approach, DockingBay.Site berth) {
        if (!deep.dimension().equals(ModDimensions.THE_DEEP)) return;
        CampaignState state = CampaignState.wallet(deep);
        int node = dockingNode(state.round(), approach);
        if (node >= 0 && berth.equals(CampaignLevels.station(node))) {
            finishTravel(deep, state, node, true);
        }
    }

    private static void finishTravel(ServerLevel deep, CampaignState state, int node, boolean atStation) {
        RoundState round = state.round();
        BlockPos berth = atStation ? DockingBay.dockCore(CampaignLevels.station(node), StarterSub.layout(deep)) : null;
        int origin = round.origin();
        boolean returned = node == origin;
        settleBeacon(deep, state);
        if (!returned) {
            settleMissions(deep, state, node, berth);
        } else {
            abandonRouteMissions(deep, round.destination(), berth);
        }
        if (round.connection()) com.opamb.barotrauma.world.MineralVeins.clearMissionDeposits(deep, round.instanceX());
        if (!atStation && VsPilot.state() != null && VsPilot.shipPosition() != null) {
            VsPilot.state().setHelm(0, 0, 0);
            VsPilot.state().holdAt(VsPilot.shipPosition());
        }
        BarotraumaMod.LOGGER.info("[campaign] 结束航程 {} → {}，进入节点 {}（站区={}）",
                round.origin(), round.destination(), node, atStation);
        int elapsed = (int) Math.min(5, Math.max(0, deep.getGameTime() - round.startedAtGameTime()) / 12000);
        int steps = returned ? elapsed : Math.max(1, elapsed);
        state.finishTravel(node, atStation);
        state.progressWorld(steps);
        CampaignLevels.setServerMap(state.map());
        var missions = com.opamb.barotrauma.data.MissionSavedData.get(deep);
        missions.progressOffers(origin, steps);
        restoreRoute(round);
        for (ServerPlayer player : crew(deep)) {
            if (!CampaignSpectating.pending(player) && (atStation || (VsState.active() && !VsPilot.isAboard(deep, player)))) {
                rejoinScene(player, deep, !atStation);
            }
        }
        CampaignSpectating.nextRound(deep);
        missions.resetFailed();
        for (ServerPlayer online : deep.players()) {
            if (returned) {
                online.sendSystemMessage(Component.translatable("campaign.barotrauma.returned"));
            }
            ModNetwork.sendToPlayer(online,
                    com.opamb.barotrauma.network.MissionStatePacket.build(online, deep));
        }
        syncAll(deep.getServer());
        saveCampaign(deep);
        if (CampaignCheckpoint.enabled(deep.getServer())
                && deep.players().stream().anyMatch(player -> player.isAlive() && !player.isSpectator())) {
            CampaignCheckpoint.captureSavedWorld(deep.getServer());
        }
    }

    public static boolean hasBeaconObjective(CampaignState state) {
        RoundState round = state.round();
        if (!round.isDiving() || round.beacon() == null || state.map() == null) return false;
        var edge = state.map().edge(round.origin(), round.destination());
        return edge != null && edge.survey().beacon() && !edge.beaconActive();
    }

    private static void settleBeacon(ServerLevel deep, CampaignState state) {
        RoundState round = state.round();
        if (hasBeaconObjective(state)) {
            int creditsBefore = state.credits();
            boolean success = state.settleBeacon(round.origin(), round.destination(), BeaconStation.working(deep, round.beacon()));
            BarotraumaMod.LOGGER.info("[beacon] {} → {} 结算={}，钱包 {} → {}，途中上线={}",
                    round.origin(), round.destination(), success, creditsBefore, state.credits(),
                    round.beaconObjectiveShown());
            announceBeacon(deep, success ? "campaign.barotrauma.beacon_success"
                    : "campaign.barotrauma.beacon_failure");
        }
        BeaconStation.keepLoaded(deep, round.beacon(), false);
    }

    private static void announceBeacon(ServerLevel deep, String key) {
        for (ServerPlayer player : deep.players()) {
            player.sendSystemMessage(Component.translatable(key));
        }
    }

    private static void abandonRouteMissions(ServerLevel deep, int destination, BlockPos berth) {
        var data = com.opamb.barotrauma.data.MissionSavedData.get(deep);
        for (var owner : data.playersWithActiveMissions()) {
            ServerPlayer player = deep.getServer().getPlayerList().getPlayer(owner);
            for (var mission : data.activeMissions(owner)) {
                if (mission.destinationNode() >= 0 && mission.destinationNode() != destination) continue;
                if (mission.isCargo()) clearCargo(deep, player, mission, berth);
                data.failMission(mission);
            }
        }
    }

    /**
     * 靠泊目的站时自动结算所有进行中的任务（一趟最多 3 条，原作都是到站结算）：
     *
     * <ul>
     *   <li>货运：统计还在船上/玩家身上的任务箱，达到 98% 才算完成，报酬 = 箱数 × 每箱单价；</li>
     *   <li>打捞：身上/装备背包里有黑匣子就完成并消耗掉，否则失败；</li>
     *   <li>侦察：途中到过目标点（READY）就完成，否则失败。</li>
     * </ul>
     *
     * <p>按“任务持有者”遍历（含离线）：离线持有者的任务不能一直挂着占名额，
     * 货运按船上的箱子结算，打捞/侦察无法核对背包时按失败处理。</p>
     *
     * <p>无论成败都清掉任务货（原作任务结束会移除所有货物）。</p>
     */
    private static void settleMissions(ServerLevel deep, CampaignState wallet, int arrivedNode, BlockPos berth) {
        com.opamb.barotrauma.data.MissionSavedData data =
                com.opamb.barotrauma.data.MissionSavedData.get(deep);
        java.util.Set<java.util.UUID> holders =
                new java.util.LinkedHashSet<>(data.playersWithActiveMissions());
        for (ServerPlayer online : deep.getServer().getPlayerList().getPlayers()) {
            holders.add(online.getUUID());
        }
        for (java.util.UUID owner : holders) {
            ServerPlayer player = deep.getServer().getPlayerList().getPlayer(owner);
            for (com.opamb.barotrauma.mission.Mission mission
                    : java.util.List.copyOf(data.activeMissions(owner))) {
                // 任务绑定在某个目的地：只有在那个站靠泊才结算；旧存档没有绑定（-1）照旧。
                if (mission.destinationNode() >= 0 && mission.destinationNode() != arrivedNode) {
                    continue;
                }
                if (mission.state() == com.opamb.barotrauma.mission.Mission.State.FAILED) {
                    // 已超时失败：货物在超时那一刻就清掉了，这里只等抵达后回池。
                    continue;
                }
                boolean cargo = mission.type == com.opamb.barotrauma.mission.MissionType.DELIVERY
                        || mission.type == com.opamb.barotrauma.mission.MissionType.URGENT_DELIVERY;
                // 超时检查每 20 tick 才跑一次，靠泊可能卡在两次检查之间：这里补一次。
                if (mission.isOverdue(deep.getGameTime())) {
                    data.failMission(mission);
                    if (cargo) {
                        clearCargo(deep, player, mission, berth);
                    }
                    if (player != null) {
                        player.sendSystemMessage(Component.literal(
                                        "任务 #" + mission.id + " 超时失败（零报酬）")
                                .withStyle(net.minecraft.ChatFormatting.RED));
                    }
                    continue;
                }
                if (player == null) {
                    settleOffline(deep, wallet, data, owner, mission, cargo, berth);
                    continue;
                }
                int payout;
                String detail;
                boolean ok;
                if (cargo) {
                    var delivery = com.opamb.barotrauma.mission.MissionCargo.checkDelivery(deep, player, berth, mission);
                    ok = delivery.completed();
                    payout = mission.cargoPayout();
                    detail = delivery.detail();
                } else if (mission.type == com.opamb.barotrauma.mission.MissionType.SALVAGE) {
                    ok = consumeBlackBox(player);
                    payout = mission.reward;
                    detail = "黑匣子";
                } else if (mission.type == com.opamb.barotrauma.mission.MissionType.MINERAL) {
                    var delivery = com.opamb.barotrauma.mission.MissionProgress.settleVoyageMineral(
                            deep, berth, mission, wallet.round().mineralHarvestRound());
                    ok = delivery.completed();
                    payout = mission.reward;
                    detail = delivery.detail();
                } else {
                    // 侦察：途中到过目标点就是 READY。
                    ok = mission.state() == com.opamb.barotrauma.mission.Mission.State.READY;
                    payout = mission.reward;
                    detail = "侦察点";
                }
                if (cargo) clearCargo(deep, player, mission, berth);
                BarotraumaMod.LOGGER.info("[campaign] #{} → #{} 合同 #{} 结算={} · {} · 奖励 {}",
                        mission.originNode(), arrivedNode, mission.id, ok, detail, ok ? payout : 0);
                if (ok) {
                    wallet.addCredits(payout);
                    wallet.rewardMissionReputation(mission);
                    data.finish(player.getUUID(), mission);
                    player.sendSystemMessage(Component.literal(
                            "任务 #" + mission.id + " 完成！" + detail + " · +" + payout + " 马克")
                            .withStyle(net.minecraft.ChatFormatting.GREEN));
                } else {
                    data.failMission(mission);
                    player.sendSystemMessage(Component.literal(
                            "任务 #" + mission.id + " 失败：" + detail + " 不达标（零报酬）")
                            .withStyle(net.minecraft.ChatFormatting.RED));
                }
            }
        }
    }

    /** 离线持有者的结算：货运只数船上的箱子，打捞/侦察无法核对背包时按失败处理。 */
    private static void settleOffline(ServerLevel deep, CampaignState wallet,
                                      com.opamb.barotrauma.data.MissionSavedData data,
                                      java.util.UUID owner,
                                      com.opamb.barotrauma.mission.Mission mission,
                                      boolean cargo, BlockPos berth) {
        boolean ok;
        int payout;
        String detail;
        if (cargo) {
            var delivery = com.opamb.barotrauma.mission.MissionCargo.checkDelivery(deep, null, berth, mission);
            ok = delivery.completed();
            payout = mission.cargoPayout();
            detail = delivery.detail();
            clearCargo(deep, null, mission, berth);
        } else if (mission.type == com.opamb.barotrauma.mission.MissionType.SALVAGE) {
            ok = false;
            payout = 0;
            detail = "黑匣子（持有者离线，无法核对）";
        } else if (mission.type == com.opamb.barotrauma.mission.MissionType.MINERAL) {
            var delivery = com.opamb.barotrauma.mission.MissionProgress.settleVoyageMineral(
                    deep, berth, mission, wallet.round().mineralHarvestRound());
            ok = delivery.completed();
            payout = mission.reward;
            detail = delivery.detail();
        } else {
            ok = mission.state() == com.opamb.barotrauma.mission.Mission.State.READY;
            payout = mission.reward;
            detail = "侦察点（持有者离线）";
        }
        if (ok) {
            wallet.addCredits(payout);
            wallet.rewardMissionReputation(mission);
            data.finish(owner, mission);
        } else {
            data.failMission(mission);
        }
        BarotraumaMod.LOGGER.info("[campaign] 离线持有者 {} 的任务 #{} 结算：{} · {}",
                owner, mission.id, ok, detail);
    }

    private static void clearCargo(ServerLevel level, ServerPlayer owner,
                                   com.opamb.barotrauma.mission.Mission mission, BlockPos berth) {
        if (berth != null) {
            com.opamb.barotrauma.mission.MissionCargo.clearAtBerth(level, berth, mission);
        } else if (owner != null) {
            com.opamb.barotrauma.mission.MissionCargo.clear(level, owner, mission);
        } else {
            com.opamb.barotrauma.mission.MissionCargo.clearShip(level, mission);
        }
    }

    /** 交付打捞：优先从背包扣一个黑匣子，其次装备背包；扣到返回 true。 */
    private static boolean consumeBlackBox(ServerPlayer player) {
        net.minecraft.world.item.Item blackBox =
                com.opamb.barotrauma.registry.ModItems.BLACK_BOX.get().asItem();
        if (player.getInventory().clearOrCountMatchingItems(
                stack -> stack.is(blackBox), 1, player.getInventory()) > 0) {
            return true;
        }
        return com.opamb.barotrauma.equipment.BagManager.removeOne(
                player, stack -> stack.is(blackBox));
    }

    /** 仅恢复战役核心数据，绝非船/玩家/物品的完整回档。 */
    public static boolean failAndRollback(ServerLevel level) {
        CampaignState state = CampaignState.wallet(level);
        if (!state.round().isDiving() || state.round().connection() || !state.hasSnapshot()) return false;
        state.failRound();
        boolean restored = state.rollback();
        restoreRoute(state.round());
        syncAll(level.getServer());
        return restored;
    }

    /** 把战役状态推给单个玩家。 */
    public static void sync(ServerPlayer player) {
        ServerLevel deep = player.server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) {
            return;
        }
        CampaignState state = CampaignState.wallet(deep);
        ShipState ship = VsPilot.activeLevel() == deep ? VsPilot.state() : null;
        if (ship == null) {
            DockingBay.Site station = currentSite(state);
            if (station != null) {
                BlockPos core = DockingBay.dockCore(station, StarterSub.layout(deep));
                if (deep.hasChunkAt(core) && deep.getBlockEntity(core) instanceof ShipCoreBlockEntity terminal) {
                    ship = terminal.state();
                }
            }
        }
        int rating = ship == null ? 0 : com.opamb.barotrauma.ship.ShipPressure.ratingMeters(ship);
        ModNetwork.sendToPlayer(player, CampaignStatePacket.build(state, rating));
    }

    /** 把战役状态推给所有在线玩家。 */
    public static void syncAll(MinecraftServer server) {
        for (ServerPlayer online : server.getPlayerList().getPlayers()) sync(online);
    }

    public static boolean near(BlockPos pos, BlockPos anchor) {
        double dx = pos.getX() - anchor.getX(), dz = pos.getZ() - anchor.getZ();
        return dx * dx + dz * dz <= ARRIVAL_HORIZONTAL * ARRIVAL_HORIZONTAL
                && Math.abs(pos.getY() - anchor.getY()) <= ARRIVAL_VERTICAL;
    }

}
