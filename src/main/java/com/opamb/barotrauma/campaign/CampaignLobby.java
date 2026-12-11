package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.event.DeepSeaEvents;
import com.opamb.barotrauma.mixin.CommandSourceStackAccessor;
import com.opamb.barotrauma.mission.MissionCargo;
import com.opamb.barotrauma.network.CampaignLobbyPacket;
import com.opamb.barotrauma.network.CampaignLobbyPacket.CrewStatus;
import com.opamb.barotrauma.network.CampaignLobbyPacket.RestoreStatus;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardManager;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/** Dedicated campaign admission and the server-side recovery request. */
public final class CampaignLobby {
    private static final String RETURN_MODE = "BarotraumaLobbyReturnMode";
    private static final WeakHashMap<MinecraftServer, Recovery> RECOVERY = new WeakHashMap<>();
    private static DedicatedCheckpointRestore.Outcome startupOutcome = DedicatedCheckpointRestore.Outcome.NONE;

    private CampaignLobby() {}

    public static boolean enabled(MinecraftServer server) {
        return server.isDedicatedServer() && !ShipyardManager.isStandaloneShipyard(server);
    }

    public static boolean waiting(ServerPlayer player) {
        return player.server.isDedicatedServer() && player.getPersistentData().contains(RETURN_MODE, Tag.TAG_STRING);
    }

    public static void recordStartupOutcome(DedicatedCheckpointRestore.Outcome outcome) {
        startupOutcome = outcome;
    }

    static void open(ServerPlayer player, ServerLevel deep) {
        if (!waiting(player)) {
            player.getPersistentData().putString(RETURN_MODE, player.gameMode.getGameModeForPlayer().getName());
        }
        player.closeContainer();
        player.setCamera(player);
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.setGameMode(GameType.SPECTATOR);
        sync(deep);
    }

    static boolean join(ServerPlayer player, ServerLevel deep) {
        if (!waiting(player) || CampaignState.get(deep).round().phase() == RoundPhase.FAILED) return false;
        var data = player.getPersistentData();
        GameType previous = GameType.byName(data.getString(RETURN_MODE), GameType.SURVIVAL);
        data.remove(RETURN_MODE);
        if (!CampaignSpectating.pending(player) && !CampaignSpectating.ironmanObserver(player)) {
            player.setGameMode(previous);
        }
        ModNetwork.sendToPlayer(player, CampaignLobbyPacket.close());
        MissionCargo.clearExpiredInventory(deep, player);
        CampaignSpectating.onLogin(player, deep);
        if (!CampaignSpectating.pending(player)) DeepSeaEvents.enterCampaign(player);
        CampaignManager.sync(player);
        sync(deep);
        return true;
    }

    public static boolean canUseRecoveryCommand(CommandSourceStack source) {
        if (!source.hasPermission(4) || !source.getServer().isDedicatedServer()) return false;
        var origin = ((CommandSourceStackAccessor) source).barotrauma$source();
        return (origin instanceof ServerPlayer player && player.hasPermissions(4)) || origin == source.getServer();
    }

    public static int restoreFromCommand(CommandSourceStack source) {
        if (!canUseRecoveryCommand(source)) return 0;
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        return deep != null && requestRestore(deep, source.getTextName(), source::sendSystemMessage) ? 1 : 0;
    }

    static boolean restoreFromLobby(ServerPlayer player, ServerLevel deep) {
        if (!player.hasPermissions(4) || !waiting(player)) {
            BarotraumaMod.LOGGER.warn("[campaign] Denied checkpoint restore from {} ({})",
                    player.getGameProfile().getName(), player.getUUID());
            player.sendSystemMessage(Component.translatable("campaign_lobby.barotrauma.denied"));
            return false;
        }
        return requestRestore(deep, player.getGameProfile().getName(), player::sendSystemMessage);
    }

    private static boolean requestRestore(ServerLevel deep, String requester, Consumer<Component> reply) {
        var server = deep.getServer();
        if (!enabled(server) || CampaignState.get(deep).round().phase() != RoundPhase.FAILED) {
            reply.accept(Component.translatable("campaign_lobby.barotrauma.requires_failure"));
            return false;
        }
        var recovery = recovery(server);
        Path world = CampaignCheckpoint.worldDirectory(server);
        if (recovery.status == RestoreStatus.PREPARING || recovery.status == RestoreStatus.RESTARTING) {
            reply.accept(Component.translatable("campaign_lobby.barotrauma.already_requested"));
            return false;
        }
        if (!CampaignCheckpoint.enabled(server) || !CampaignCheckpoint.available(world)) {
            reply.accept(statusText(CampaignCheckpoint.enabled(server) ? RestoreStatus.MISSING : RestoreStatus.HARDCORE));
            sync(deep);
            return false;
        }
        recovery.status = RestoreStatus.PREPARING;
        recovery.preparation = CompletableFuture.supplyAsync(() -> {
            try {
                return DedicatedCheckpointRestore.prepare(world);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.ioPool());
        recovery.requester = requester;
        reply.accept(statusText(RestoreStatus.PREPARING));
        sync(deep);
        return true;
    }

    static void tick(ServerLevel deep) {
        var server = deep.getServer();
        if (!server.isDedicatedServer()) return;
        var recovery = recovery(server);
        if (recovery.preparation != null && recovery.preparation.isDone()) {
            finishPreparing(deep, recovery);
        }
        if (recovery.stopAt >= 0 && server.getTickCount() >= recovery.stopAt) {
            recovery.stopAt = -1;
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
                player.connection.disconnect(statusText(RestoreStatus.RESTARTING));
            }
            server.halt(false);
        } else if (server.getTickCount() % 20 == 0) {
            sync(deep);
        }
    }

    private static void finishPreparing(ServerLevel deep, Recovery recovery) {
        var server = deep.getServer();
        Path prepared = null;
        try {
            prepared = recovery.preparation.join();
            if (CampaignState.get(deep).round().phase() != RoundPhase.FAILED) {
                throw new IOException("The campaign is no longer waiting for recovery");
            }
            DedicatedCheckpointRestore.queue(CampaignCheckpoint.worldDirectory(server), prepared);
            recovery.status = RestoreStatus.RESTARTING;
            recovery.stopAt = server.getTickCount() + 20;
            BarotraumaMod.LOGGER.info("[campaign] Checkpoint restore requested by {}; restart the dedicated server to apply it",
                    recovery.requester);
        } catch (IOException | RuntimeException e) {
            if (prepared != null) DedicatedCheckpointRestore.discard(prepared);
            recovery.status = RestoreStatus.ERROR;
            BarotraumaMod.LOGGER.error("[campaign] Checkpoint validation or queuing failed; current world retained", e);
        } finally {
            recovery.preparation = null;
        }
        sync(deep);
    }

    static void stopped(MinecraftServer server) {
        var recovery = RECOVERY.remove(server);
        if (recovery != null && recovery.preparation != null) {
            // A normal stop during validation has not authorized an install on the next launch.
            recovery.preparation.thenAccept(DedicatedCheckpointRestore::discard);
        }
    }

    private static Recovery recovery(MinecraftServer server) {
        return RECOVERY.computeIfAbsent(server, ignored -> new Recovery());
    }

    static void sync(ServerLevel deep) {
        var server = deep.getServer();
        var players = server.getPlayerList().getPlayers();
        if (players.stream().noneMatch(CampaignLobby::waiting)) return;
        var state = CampaignState.get(deep);
        var round = state.round();
        var phase = round.phase();
        boolean failed = phase == RoundPhase.FAILED;
        var recovery = recovery(server);
        boolean available = failed && CampaignCheckpoint.enabled(server)
                && CampaignCheckpoint.available(CampaignCheckpoint.worldDirectory(server));
        var status = recovery.status;
        if (!failed) status = RestoreStatus.NONE;
        else if (!CampaignCheckpoint.enabled(server)) status = RestoreStatus.HARDCORE;
        else if (!available) status = RestoreStatus.MISSING;
        else if (status == RestoreStatus.NONE) status = RestoreStatus.AVAILABLE;
        var crew = players.stream().map(player -> new CampaignLobbyPacket.CrewMember(
                player.getDisplayName(), crewStatus(player))).toList();
        for (ServerPlayer player : players) {
            if (!waiting(player)) continue;
            boolean canRestore = available && player.hasPermissions(4)
                    && status != RestoreStatus.PREPARING && status != RestoreStatus.RESTARTING;
            ModNetwork.sendToPlayer(player, new CampaignLobbyPacket(true, phase, nodeName(state, state.currentNode()),
                    nodeName(state, round.destination()), crew, canRestore, CampaignSpectating.ironmanObserver(player),
                    status, startupOutcome == DedicatedCheckpointRestore.Outcome.RESTORED));
        }
    }

    private static Component nodeName(CampaignState state, int id) {
        var node = state.node(id);
        return node == null ? Component.empty() : node.displayName();
    }

    private static CrewStatus crewStatus(ServerPlayer player) {
        if (!player.isAlive() || CampaignSpectating.wasKilled(player)) return CrewStatus.DEAD;
        if (CampaignSpectating.pending(player)) return CrewStatus.INCAPACITATED;
        if (waiting(player)) return CrewStatus.IN_LOBBY;
        return player.isSpectator() ? CrewStatus.OBSERVING : CrewStatus.IN_CAMPAIGN;
    }

    public static Component statusText(RestoreStatus status) {
        return Component.translatable("campaign_lobby.barotrauma.restore."
                + status.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static final class Recovery {
        private RestoreStatus status = startupOutcome == DedicatedCheckpointRestore.Outcome.ORIGINAL_RETAINED
                ? RestoreStatus.ERROR : RestoreStatus.NONE;
        private CompletableFuture<Path> preparation;
        private String requester;
        private int stopAt = -1;
    }
}
