package com.opamb.barotrauma.event;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.mission.MissionCargo;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/** 任务散箱和采购散货跟随船体；普通玩家丢弃的物品仍按物理处理。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CargoFollowEvents {

    private static final String SHIP_ID = "BarotraumaCargoShip";
    // 在瞬移后的区块尚未开始跟踪实体时，空间查询可能漏掉刚搬过去的货物。
    private static final Set<ItemEntity> PINNED = Collections.newSetFromMap(new WeakHashMap<>());

    private CargoFollowEvents() {}

    @SubscribeEvent
    public static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof ItemEntity item
                && item.getPersistentData().getBoolean(MissionCargo.TAG_PINNED)) {
            PINNED.add(item);
        }
    }

    public static Set<ItemEntity> looseItemsNear(ServerLevel level, AABB area, long shipId) {
        Set<ItemEntity> items = new LinkedHashSet<>(level.getEntitiesOfClass(ItemEntity.class, area));
        for (ItemEntity item : PINNED) {
            if (!item.isRemoved() && item.level() == level
                    && (isBoundTo(item, shipId) || area.intersects(item.getBoundingBox()))) items.add(item);
        }
        return items;
    }

    public static boolean isBoundTo(ItemEntity item, long shipId) {
        var tag = item.getPersistentData();
        return tag.contains(SHIP_ID) && tag.getLong(SHIP_ID) == shipId;
    }

    public static void bind(ServerLevel level, ItemEntity item, long shipId) {
        if (!item.getPersistentData().getBoolean(MissionCargo.TAG_PINNED) || isBoundTo(item, shipId)) return;
        Vec3 local = VsPilot.worldToAssemblyPoint(level, item.position());
        if (local == null) return;
        var tag = item.getPersistentData();
        tag.putLong(SHIP_ID, shipId);
        tag.putDouble(MissionCargo.TAG_OFFSET + "X", local.x);
        tag.putDouble(MissionCargo.TAG_OFFSET + "Y", local.y);
        tag.putDouble(MissionCargo.TAG_OFFSET + "Z", local.z);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !VsState.active()) return;
        ServerLevel deep = event.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return;
        Long shipId = VsState.queryActiveShipId(deep);
        Vec3 ship = VsPilot.shipPosition();
        if (shipId == null || ship == null) return;
        for (ItemEntity item : List.copyOf(PINNED)) {
            if (item.isRemoved() || item.level() != deep) continue;
            if (!isBoundTo(item, shipId) && item.position().distanceToSqr(ship) <= 48 * 48
                    && Boolean.TRUE.equals(VsState.queryInsideCompartment(deep, item.position()))) {
                bind(deep, item, shipId);
            }
            if (!isBoundTo(item, shipId)) continue;
            var tag = item.getPersistentData();
            Vec3 next = VsPilot.assemblyPointToWorld(new Vec3(tag.getDouble(MissionCargo.TAG_OFFSET + "X"),
                    tag.getDouble(MissionCargo.TAG_OFFSET + "Y"), tag.getDouble(MissionCargo.TAG_OFFSET + "Z")));
            item.setPos(next.x, next.y, next.z);
            item.setDeltaMovement(Vec3.ZERO);
        }
    }
}
