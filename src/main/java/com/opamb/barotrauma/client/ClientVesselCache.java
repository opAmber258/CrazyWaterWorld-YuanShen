package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.VesselEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 客户端缓存的船体调色板（按实体 id）。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ClientVesselCache {

    public record Palette(List<BlockState> states, List<BlockPos> offsets, int sizeX, int sizeY, int sizeZ) {
    }

    private static final Map<Integer, Palette> CACHE = new HashMap<>();

    private ClientVesselCache() {
    }

    public static void put(int entityId, List<BlockState> states, List<BlockPos> offsets,
                           int sizeX, int sizeY, int sizeZ) {
        CACHE.put(entityId, new Palette(List.copyOf(states), List.copyOf(offsets), sizeX, sizeY, sizeZ));
    }

    public static Palette get(int entityId) {
        return CACHE.get(entityId);
    }

    public static void remove(int entityId) {
        CACHE.remove(entityId);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof VesselEntity) {
            CACHE.remove(event.getEntity().getId());
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CACHE.clear();
        com.opamb.barotrauma.client.equipment.CratePreviewOverlay.clearPinned();
        com.opamb.barotrauma.client.equipment.ItemSubSlotOverlay.clearPinned();
        com.opamb.barotrauma.equipment.BagManager.clearClient();
        ClientMissionCache.clear();
        MineralVeinClient.reset();
        com.opamb.barotrauma.event.LadderSoundEvents.clearAll();
    }

    @SubscribeEvent
    public static void onScreenClosing(net.minecraftforge.client.event.ScreenEvent.Closing event) {
        com.opamb.barotrauma.client.equipment.CratePreviewOverlay.clearPinned();
        com.opamb.barotrauma.client.equipment.ItemSubSlotOverlay.clearPinned();
    }
}
