package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.NpcEntity;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.NpcDialoguePacket;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.level.LevelType;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.WeakHashMap;

/** Cold Caverns watchman events from MainStoryEvents.xml (1.15.33.2). */
public final class CampaignBorder {
    public static final int REQUIRED_REPUTATION = 20;
    public static final int PRICE = 2000;

    enum Result { OFFER, REPUTATION, PAID, INSUFFICIENT, UNAVAILABLE }

    private record Offer(NpcEntity npc, int station, long expires) {}
    // Read and written only on the server thread, scoped to the current player connection.
    private static final Map<ServerPlayer, Offer> offers = new WeakHashMap<>();

    private CampaignBorder() {}

    public static CampaignFaction faction(MapNode station) {
        if (station == null || station.zone() != 1 || station.type() != NodeType.OUTPOST) return null;
        var faction = CampaignFaction.fromId(station.faction());
        return faction == CampaignFaction.COALITION || faction == CampaignFaction.SEPARATISTS ? faction : null;
    }

    public static boolean hasLockedExit(GeneratedCampaignMap map, MapNode station) {
        if (map == null || faction(station) == null) return false;
        return station.neighbors().stream().anyMatch(id -> {
            var edge = map.edge(station.id(), id);
            return edge != null && edge.locked() && edge.type() == LevelType.COLD_CAVERNS_TRANSITION
                    && map.node(id).zone() == 2 && map.node(id).mapX() > station.mapX();
        });
    }

    public static void talk(ServerPlayer player, NpcEntity npc) {
        offers.remove(player);
        interact(player, npc, false);
    }

    public static void decline(ServerPlayer player) {
        var offer = offers.remove(player);
        if (offer != null && player.serverLevel() == offer.npc().level()
                && player.serverLevel().getGameTime() <= offer.expires()) {
            ModNetwork.sendToPlayer(player, new NpcDialoguePacket(NpcDialoguePacket.BORDER_DECLINED,
                    offer.station(), new int[0]));
        }
    }

    public static void pay(ServerPlayer player) {
        var offer = offers.remove(player);
        if (offer != null && player.serverLevel().getGameTime() <= offer.expires()) {
            interact(player, offer.npc(), true);
        }
    }

    private static void interact(ServerPlayer player, NpcEntity npc, boolean pay) {
        var deep = player.serverLevel();
        if (!deep.dimension().equals(ModDimensions.THE_DEEP) || !player.isAlive() || player.isSpectator()
                || npc.level() != deep || !npc.isAlive() || !NpcEntity.ROLE_BORDER.equals(npc.role())
                || player.distanceToSqr(npc) > 36 || !player.hasLineOfSight(npc)) return;

        var state = CampaignState.wallet(deep);
        var station = state.currentStation(DockingBay.siteAt(npc.getBlockX(), npc.getBlockZ()));
        if (faction(station) == null) return;
        var edges = station.neighbors().stream()
                .map(id -> state.map().edge(station.id(), id))
                .filter(edge -> edge != null && edge.locked())
                .map(edge -> edge.first() + "↔" + edge.second()).toList();
        int before = state.credits();
        var result = state.requestPassage(pay);
        if (result == Result.OFFER) {
            offers.put(player, new Offer(npc, station.id(), deep.getGameTime() + 1200));
        } else if (result == Result.REPUTATION || result == Result.PAID) {
            CampaignLevels.setServerMap(state.map());
            CampaignManager.saveCampaign(deep);
            CampaignManager.syncAll(deep.getServer());
        }
        BarotraumaMod.LOGGER.info("[border] player={} station={} faction={} reputation={} result={} bank={}->{} edges={}",
                player.getGameProfile().getName(), station.id(), station.faction(), state.locationReputation(station),
                result, before, state.credits(), edges);
        int phase = switch (result) {
            case OFFER -> NpcDialoguePacket.BORDER_OFFER;
            case REPUTATION -> NpcDialoguePacket.BORDER_REPUTATION;
            case PAID -> NpcDialoguePacket.BORDER_PAID;
            case INSUFFICIENT -> NpcDialoguePacket.BORDER_INSUFFICIENT;
            case UNAVAILABLE -> NpcDialoguePacket.BORDER_UNAVAILABLE;
        };
        ModNetwork.sendToPlayer(player, new NpcDialoguePacket(phase, station.id(), new int[0]));
    }
}
