package com.opamb.barotrauma.network;

import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardSavedData;
import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：退出编辑器时把玩家放到当前轨道焦点附近，便于第一人称继续建造。 */
public record ShipyardTeleportPacket(BlockPos pos, float yaw, float pitch) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(pos);
        buf.writeFloat(yaw);
        buf.writeFloat(pitch);
    }

    public static ShipyardTeleportPacket decode(FriendlyByteBuf buf) {
        return new ShipyardTeleportPacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)
                    || !level.dimension().equals(ModDimensions.SHIPYARD)) {
                return;
            }
            ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).activePlot(player.getUUID());
            if (plot == null || !ShipyardServer.insidePlot(plot, pos)
                    || pos.getY() < plot.originY()) {
                return;
            }
            BlockPos target = safeStand(level, plot, pos);
            boolean hoverInAir = false;
            if (target == null) {
                // 焦点悬在空中或船侧时先向上找两格无碰撞空气，绝不把玩家塞进实心船体里窒息/卡墙。
                BlockPos air = findAirClearance(level, plot, pos);
                if (air != null) {
                    target = air;
                    hoverInAir = true;
                } else {
                    target = safeStand(level, plot, new BlockPos(plot.originX(), plot.originY() + 1, plot.originZ()));
                    if (target == null) {
                        target = new BlockPos(plot.originX(), plot.originY() + 2, plot.originZ());
                        hoverInAir = true;
                    }
                }
            }
            level.getChunkAt(target);
            com.opamb.barotrauma.world.shipyard.ShipyardManager.grantShipyardFlight(player);
            if (hoverInAir) {
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
            }
            float safeYaw = Float.isFinite(yaw) ? yaw : player.getYRot();
            float safePitch = Float.isFinite(pitch) ? net.minecraft.util.Mth.clamp(pitch, -90.0F, 90.0F) : player.getXRot();
            player.teleportTo(level, target.getX() + 0.5D, target.getY(),
                    target.getZ() + 0.5D, safeYaw, safePitch);
        });
        context.setPacketHandled(true);
    }

    private static BlockPos findAirClearance(ServerLevel level, ShipyardSavedData.Plot plot, BlockPos pos) {
        int baseY = Math.max(plot.originY() + 1, pos.getY());
        int maxY = Math.min(baseY + 8, plot.originY() + ShipyardServer.PLOT_RADIUS - 2);
        for (int y = baseY; y <= maxY; y++) {
            BlockPos p = new BlockPos(pos.getX(), y, pos.getZ());
            if (!ShipyardServer.insidePlot(plot, p)) {
                continue;
            }
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                    && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) {
                return p;
            }
        }
        return null;
    }

    /** 从 pos 上方往下找一块有碰撞的地面，返回其上方两格空气的落脚点。 */
    private static BlockPos safeStand(ServerLevel level, ShipyardSavedData.Plot plot, BlockPos pos) {
        int top = Math.min(pos.getY() + 6, plot.originY() + ShipyardServer.PLOT_RADIUS - 1);
        for (int y = top; y >= plot.originY(); y--) {
            BlockPos floor = new BlockPos(pos.getX(), y, pos.getZ());
            if (!ShipyardServer.insidePlot(plot, floor)) {
                continue;
            }
            var state = level.getBlockState(floor);
            if (!state.isAir() && !state.getCollisionShape(level, floor).isEmpty()
                    && level.getBlockState(floor.above()).isAir()
                    && level.getBlockState(floor.above(2)).isAir()) {
                return floor.above();
            }
        }
        return null;
    }
}
