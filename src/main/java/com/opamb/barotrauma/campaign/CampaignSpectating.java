package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.medical.bridge.MedicalEvents;
import com.opamb.barotrauma.mission.MissionCargo;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket.Action;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket.Decision;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket.State;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsServerDrag;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.ship.vs.VsSupport;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.StarterSub;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.util.List;
import java.util.WeakHashMap;

import static com.opamb.barotrauma.campaign.CampaignDeathConfig.RespawnMode;

/** The server owns round/respawn decisions. Vanilla supplies the player clone and spectator controls. */
public final class CampaignSpectating {
    private static final String DEATH = "BarotraumaCampaignDeath";
    private static final WeakHashMap<MinecraftServer, Runtime> RUNTIME = new WeakHashMap<>();

    private CampaignSpectating() {}

    static void recordDeath(ServerPlayer player) {
        if (player.isSpectator() || !player.level().dimension().equals(ModDimensions.THE_DEEP)) return;
        var data = new CompoundTag();
        data.putLong("round", CampaignState.get(player.serverLevel()).roundSerial());
        data.putString("gameMode", player.gameMode.getGameModeForPlayer().getName());
        data.putDouble("x", player.getX());
        data.putDouble("y", player.getY());
        data.putDouble("z", player.getZ());
        data.putString("cause", Component.Serializer.toJson(player.getCombatTracker().getDeathMessage()));
        if (multiplayer(player.server) && mode() == RespawnMode.PERMADEATH) {
            data.putBoolean("permanent", true);
            if (ironman()) {
                try {
                    CampaignCheckpoint.recordIronmanDeath(CampaignCheckpoint.worldDirectory(player.server),
                            player.getUUID());
                } catch (IOException e) {
                    BarotraumaMod.LOGGER.error("[campaign] Could not save Ironman death for {}", player.getUUID(), e);
                }
            }
        }
        player.getPersistentData().put(DEATH, data);
        send(player, State.DEAD);
    }

    static boolean pending(ServerPlayer player) {
        return player.getPersistentData().contains(DEATH, Tag.TAG_COMPOUND);
    }

    public static boolean isCampaignObserver(ServerPlayer player) {
        return player.isSpectator() && pending(player);
    }

    static void copyDeath(ServerPlayer original, ServerPlayer replacement) {
        if (pending(original)) replacement.getPersistentData().put(DEATH, death(original).copy());
    }

    static boolean finishVanillaRespawn(ServerPlayer player) {
        if (!pending(player)) return false;
        var deep = player.server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return false;
        var data = death(player);
        player.setGameMode(GameType.SPECTATOR);
        move(player, deep, new Vec3(data.getDouble("x"), data.getDouble("y"), data.getDouble("z")));
        sync(player);
        return true;
    }

    static void onLogin(ServerPlayer player, ServerLevel deep) {
        if (!pending(player) && ironmanObserver(player)) {
            var data = new CompoundTag();
            data.putBoolean("permanent", true);
            data.putBoolean("decided", true);
            data.putBoolean("wait", true);
            player.getPersistentData().put(DEATH, data);
            player.setGameMode(GameType.SPECTATOR);
            Vec3 position = CampaignManager.returnToShipPosition(deep);
            if (position == null) position = Vec3.atBottomCenterOf(deep.getSharedSpawnPos());
            move(player, deep, position);
        }
        if (pending(player)) {
            if (player.isAlive() && !player.isSpectator()) {
                finishVanillaRespawn(player);
            } else {
                sync(player);
            }
        } else if (player.serverLevel() == deep && !holdEndedRound(player)) {
            CampaignManager.rejoinScene(player, deep, false);
        }
    }

    static boolean ironmanObserver(ServerPlayer player) {
        if (multiplayer(player.server) && ironman()) {
            try {
                return CampaignCheckpoint.ironmanDeath(CampaignCheckpoint.worldDirectory(player.server),
                        player.getUUID());
            } catch (IOException e) {
                BarotraumaMod.LOGGER.error("[campaign] Could not read Ironman death for {}", player.getUUID(), e);
                // A storage failure cannot grant control to an Ironman player whose death cannot be checked.
                return true;
            }
        }
        return false;
    }

    static boolean wasKilled(ServerPlayer player) {
        return pending(player) && !death(player).getBoolean("endedAlive");
    }

    static boolean holdEndedRound(ServerPlayer player) {
        if (!multiplayer(player.server) || CampaignLobby.waiting(player) || player.isSpectator() || !player.isAlive()
                || !player.serverLevel().dimension().equals(ModDimensions.THE_DEEP)
                || CampaignState.get(player.serverLevel()).round().phase() != RoundPhase.FAILED) return false;
        markEnded(player);
        sync(player);
        return true;
    }

    static void sync(ServerPlayer player) {
        if (!pending(player) || CampaignLobby.waiting(player)) return;
        var deep = player.server.getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return;
        if (!player.isAlive()) {
            send(player, State.DEAD);
            return;
        }
        if (!player.isSpectator()) {
            finishVanillaRespawn(player);
            return;
        }
        boolean ended = CampaignState.get(deep).round().phase() == RoundPhase.FAILED;
        if (ended && CampaignLobby.enabled(player.server)) {
            CampaignLobby.open(player, deep);
            return;
        }
        send(player, multiplayer(player.server)
                ? (ended ? State.MULTIPLAYER_SUMMARY : State.MULTIPLAYER)
                : (ended ? State.SOLO_SUMMARY : State.SOLO));
    }

    public static boolean handle(ServerPlayer player, Action action, int targetId) {
        var deep = player.server.getLevel(ModDimensions.THE_DEEP);
        if (action == Action.JOIN_CAMPAIGN || action == Action.RESTORE_CHECKPOINT) {
            if (deep == null || !CampaignLobby.enabled(player.server)) return false;
            return action == Action.JOIN_CAMPAIGN ? CampaignLobby.join(player, deep)
                    : CampaignLobby.restoreFromLobby(player, deep);
        }
        if (CampaignLobby.waiting(player)) return false;
        if (!pending(player) || !player.isAlive() || !player.isSpectator() || !multiplayer(player.server)) return false;
        if (deep == null || player.serverLevel() != deep
                || CampaignState.get(deep).round().phase() == RoundPhase.FAILED) return false;
        if (action == Action.LOOK_AT_CREW) {
            if (!(deep.getEntity(targetId) instanceof ServerPlayer other) || !other.isAlive()
                    || other.isSpectator() || pending(other)) return false;
            move(player, deep, other.position());
            return true;
        }
        if (action == Action.RESPAWN && !canRespawn(player)) return false;
        var data = death(player);
        data.putBoolean("decided", true);
        data.putBoolean("wait", action == Action.WAIT);
        sync(player);
        return true;
    }

    static void tick(ServerLevel deep) {
        var server = deep.getServer();
        var round = CampaignState.get(deep).round();
        if (round.phase() == RoundPhase.FAILED) return;
        var crew = connectedCrew(deep);
        var runtime = runtime(server);
        long now = deep.getGameTime();
        if (runtime.started < 0 && !crew.isEmpty()) {
            runtime.started = round.isDiving() ? Math.min(now, round.startedAtGameTime()) : now;
        }
        runtime.queued = 0;
        if (multiplayer(server)) {
            if (now % 20 == 0) {
                respawnAtSub(deep, crew.stream().filter(player -> awaitingNextRound(player, deep)).toList());
            }
            var queued = crew.stream().filter(player -> pending(player) && player.isSpectator()
                    && canRespawn(player) && decision(player) == Decision.RESPAWN).toList();
            runtime.queued = queued.size();
            runtime.timing.updateQueue(now, runtime.started, crew.size(), queued.size(),
                    CampaignDeathConfig.MIN_RATIO.get(), CampaignDeathConfig.INTERVAL.get());
            if (runtime.timing.ready(now) && respawnAtSub(deep, queued)) {
                runtime.queued = 0;
                runtime.timing.finishDispatch();
            }
        }
        boolean multiplayer = multiplayer(server);
        boolean ableToAct = crew.stream().anyMatch(player -> player.isAlive() && !pending(player)
                && (!multiplayer || !MedicalEvents.isIncapacitated(player)));
        long roundSerial = CampaignState.get(deep).roundSerial();
        boolean hasCurrentCrew = crew.stream().anyMatch(player -> countsForWipe(death(player), roundSerial));
        // A restored Ironman observer did not participate in this round.
        if (runtime.timing.updateWipe(now, hasCurrentCrew, ableToAct, multiplayer)) {
            endRound(deep, crew);
        } else if (now % 20 == 0) {
            crew.forEach(CampaignSpectating::sync);
        }
    }

    static boolean countsForWipe(CompoundTag death, long currentRound) {
        return !death.getBoolean("permanent") || (death.contains("round", Tag.TAG_LONG)
                && death.getLong("round") == currentRound);
    }

    private static void endRound(ServerLevel deep, List<ServerPlayer> crew) {
        CampaignState.get(deep).failRound();
        var ship = VsPilot.state();
        if (ship != null) {
            ship.setThrottle(0, 0, 0);
            ship.setHelm(0, 0, 0);
        }
        for (ServerPlayer player : crew) {
            if (!pending(player) && player.isAlive()) markEnded(player);
            sync(player);
        }
        CampaignManager.syncAll(deep.getServer());
        CampaignManager.saveCampaign(deep);
        BarotraumaMod.LOGGER.info("[campaign] Round ended after crew loss");
    }

    private static void markEnded(ServerPlayer player) {
        var data = new CompoundTag();
        data.putString("gameMode", player.gameMode.getGameModeForPlayer().getName());
        data.putDouble("x", player.getX());
        data.putDouble("y", player.getY());
        data.putDouble("z", player.getZ());
        data.putBoolean("endedAlive", true);
        player.getPersistentData().put(DEATH, data);
        player.setGameMode(GameType.SPECTATOR);
    }

    private static boolean awaitingNextRound(ServerPlayer player, ServerLevel deep) {
        return player.isAlive() && player.isSpectator() && pending(player)
                && !death(player).getBoolean("permanent")
                && death(player).getLong("round") != CampaignState.get(deep).roundSerial();
    }

    static void nextRound(ServerLevel deep) {
        RUNTIME.put(deep.getServer(), new Runtime());
        if (multiplayer(deep.getServer())) {
            respawnAtSub(deep, connectedCrew(deep).stream().filter(player -> awaitingNextRound(player, deep)).toList());
        }
    }

    private static List<ServerPlayer> connectedCrew(ServerLevel deep) {
        return deep.getServer().getPlayerList().getPlayers().stream()
                .filter(player -> player.serverLevel() == deep && !CampaignLobby.waiting(player)
                        && (!player.isSpectator() || pending(player))).toList();
    }

    static boolean respawnAtSub(ServerLevel deep, List<ServerPlayer> players) {
        if (players.isEmpty()) return false;
        List<Vec3> positions = VsPilot.hasShip() ? VsState.boardingPositions(deep, players.size()) : List.of();
        if (positions.size() < players.size()) {
            Vec3 position = CampaignManager.returnToShipPosition(deep);
            if (position == null) return false;
            positions = java.util.Collections.nCopies(players.size(), position);
        }
        boolean spawned = false;
        for (int i = 0; i < players.size(); i++) {
            var player = players.get(i);
            GameType mode = GameType.byName(death(player).getString("gameMode"), GameType.SURVIVAL);
            move(player, deep, positions.get(i));
            if (!player.setGameMode(mode)) continue;
            player.getPersistentData().remove(DEATH);
            MissionCargo.clearExpiredInventory(deep, player);
            CampaignManager.markBoarded(deep, player);
            send(player, State.NONE);
            CampaignManager.sync(player);
            spawned = true;
        }
        return spawned;
    }

    private static boolean multiplayer(MinecraftServer server) {
        return !server.isSingleplayer() || server.isPublished();
    }

    private static boolean canRespawn(ServerPlayer player) {
        return !player.server.isHardcore() && mode() == RespawnMode.MID_ROUND
                && !death(player).getBoolean("permanent");
    }

    private static RespawnMode mode() {
        return CampaignDeathConfig.MODE.get();
    }

    private static boolean ironman() {
        return mode() == RespawnMode.PERMADEATH && CampaignDeathConfig.IRONMAN.get();
    }

    private static CompoundTag death(ServerPlayer player) {
        return player.getPersistentData().getCompound(DEATH);
    }

    private static Decision decision(ServerPlayer player) {
        var data = death(player);
        if (data.getBoolean("wait") || (data.getBoolean("decided") && !canRespawn(player))) return Decision.WAIT;
        return data.getBoolean("decided") && canRespawn(player) ? Decision.RESPAWN : Decision.UNDECIDED;
    }

    private static Runtime runtime(MinecraftServer server) {
        return RUNTIME.computeIfAbsent(server, ignored -> new Runtime());
    }

    private static void move(ServerPlayer player, ServerLevel deep, Vec3 position) {
        player.setCamera(player);
        player.stopRiding();
        if (VsSupport.available()) VsServerDrag.detach(player);
        player.teleportTo(deep, position.x, position.y, position.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    private static void send(ServerPlayer player, State state) {
        var runtime = runtime(player.server);
        boolean active = state == State.MULTIPLAYER;
        boolean summary = state == State.SOLO_SUMMARY || state == State.MULTIPLAYER_SUMMARY;
        boolean host = player.server.isSingleplayerOwner(player.getGameProfile());
        boolean canLoad = summary && host && CampaignCheckpoint.enabled(player.server)
                && CampaignCheckpoint.available(CampaignCheckpoint.worldDirectory(player.server));
        var data = death(player);
        Component cause = data.contains("cause", Tag.TAG_STRING) ? Component.Serializer.fromJson(data.getString("cause")) : null;
        var deep = player.server.getLevel(ModDimensions.THE_DEEP);
        var crew = deep != null && (active || summary) ? connectedCrew(deep).stream()
                .map(member -> new CrewSpectatorStatePacket.CrewMember(member.getId(), member.getDisplayName(),
                        !death(member).getBoolean("endedAlive") && (pending(member) || !member.isAlive()))).toList()
                : List.<CrewSpectatorStatePacket.CrewMember>of();
        Vec3 velocity = active ? VsPilot.shipVelocity() : null;
        if (velocity == null) velocity = Vec3.ZERO;
        boolean permanent = active && data.getBoolean("permanent");
        ModNetwork.sendToPlayer(player, new CrewSpectatorStatePacket(state, cause,
                state == State.NONE ? Decision.UNDECIDED : decision(player), active && canRespawn(player), canLoad,
                permanent, permanent && ironman(), active ? runtime.queued : 0,
                active ? runtime.timing.secondsLeft(player.serverLevel().getGameTime()) : -1,
                velocity.x, velocity.y, velocity.z, crew, deep != null && StarterSub.layout(deep).dugong()));
    }

    private static final class Runtime {
        private final CampaignDeathTiming timing = new CampaignDeathTiming();
        private long started = -1;
        private int queued;
    }
}
