package com.opamb.barotrauma.network;

import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardSavedData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：打开编辑器时请求当前地块状态（带 500ms 节流防止空包刷全量校验）。 */
public record ShipyardRequestPacket() {

    private static final java.util.Map<java.util.UUID, Long> LAST_REQ_MS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void clearPlayer(java.util.UUID uuid) {
        if (uuid != null) {
            LAST_REQ_MS.remove(uuid);
        }
    }

    public static void clearAll() {
        LAST_REQ_MS.clear();
    }

    public void encode(FriendlyByteBuf buf) {
    }

    public static ShipyardRequestPacket decode(FriendlyByteBuf buf) {
        return new ShipyardRequestPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)
                    || !level.dimension().equals(ModDimensions.SHIPYARD)) {
                return;
            }
            long now = System.currentTimeMillis();
            Long prev = LAST_REQ_MS.get(player.getUUID());
            if (prev != null && now - prev < 500L) {
                return;
            }
            LAST_REQ_MS.put(player.getUUID(), now);
            ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
            if (plot != null) {
                ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
                ModNetwork.sendToPlayer(player, ShipyardStatusPacket.of(
                        com.opamb.barotrauma.world.shipyard.ShipyardValidator.validate(level, plot)));
                com.opamb.barotrauma.world.shipyard.ShipyardServer.sendBuildLog(player);
            }
        });
        context.setPacketHandled(true);
    }
}
