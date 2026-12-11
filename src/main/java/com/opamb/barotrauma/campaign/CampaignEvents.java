package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.mission.MissionCargo;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.CampaignLevels;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CampaignEvents {
    private CampaignEvents() {}

    // 先发布海图，再让 DeepSeaEvents 恢复在途航段与入口。
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void started(ServerStartedEvent event) {
        var deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep != null) CampaignLevels.setServerMap(CampaignState.get(deep).map());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        CampaignLobby.stopped(event.getServer());
        CampaignManager.clearPendingDeparture();
        CampaignLevels.setServerMap(null);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var deep = player.server.getLevel(ModDimensions.THE_DEEP);
            if (deep != null) {
                if (!(player instanceof FakePlayer)) {
                    var state = CampaignState.get(deep);
                    state.initializeMap(deep.getSeed(), Boolean.getBoolean("barotrauma.legacyCampaignFixture"));
                    CampaignLevels.setServerMap(state.map());
                    if (CampaignLobby.enabled(player.server)) {
                        CampaignLobby.open(player, deep);
                        return;
                    }
                }
                MissionCargo.clearExpiredInventory(deep, player);
                CampaignSpectating.onLogin(player, deep);
            }
            CampaignManager.sync(player);
        }
    }

    @SubscribeEvent
    public static void initialCheckpoint(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !CampaignCheckpoint.enabled(event.getServer())
                || event.getServer().getTickCount() % 20 != 1) return;
        var deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep != null && deep.players().stream().anyMatch(player -> player.isAlive() && !player.isSpectator())) {
            CampaignManager.ensureCheckpoint(deep);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !CampaignLobby.waiting(player)) {
            CampaignManager.rememberLogout(player);
        }
    }

    @SubscribeEvent
    public static void cloneOnDeath(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getOriginal() instanceof ServerPlayer original
                && event.getEntity() instanceof ServerPlayer replacement) {
            CampaignSpectating.copyDeath(original, replacement);
        }
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (!event.isEndConquered()) CampaignSpectating.finishVanillaRespawn(player);
            CampaignManager.sync(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) CampaignSpectating.recordDeath(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            CampaignSpectating.holdEndedRound(player);
            CampaignManager.sync(player);
        }
    }
}
