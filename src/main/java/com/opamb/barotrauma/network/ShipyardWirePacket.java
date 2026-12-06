package com.opamb.barotrauma.network;

import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.blockentity.TurretBlockEntity;
import com.opamb.barotrauma.blockentity.TurretStationBlockEntity;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardSavedData;
import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import com.opamb.barotrauma.world.shipyard.ShipyardValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：在造船厂编辑器内直接绑定/解绑供电接线盒或炮塔瞄准站。 */
public record ShipyardWirePacket(BlockPos a, BlockPos b, boolean bindOnly) {

    public ShipyardWirePacket(BlockPos a, BlockPos b) {
        this(a, b, false);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(a);
        buf.writeBlockPos(b);
        buf.writeBoolean(bindOnly);
    }

    public static ShipyardWirePacket decode(FriendlyByteBuf buf) {
        return new ShipyardWirePacket(buf.readBlockPos(), buf.readBlockPos(), buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)
                    || !level.dimension().equals(ModDimensions.SHIPYARD)) {
                return;
            }
            if (!player.isCreative() && !player.hasPermissions(2)) {
                return;
            }
            ShipyardSavedData data = ShipyardSavedData.get(level);
            ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
            if (plot == null || !plot.canEdit(player.getUUID())
                    || !ShipyardServer.insidePlot(plot, a)
                    || !ShipyardServer.insidePlot(plot, b) || a.equals(b)) {
                return;
            }
            if (!ShipyardServer.consumeEditBudget(player, 1.0D)) {
                return;
            }
            BlockEntity beA = level.getBlockEntity(a);
            BlockEntity beB = level.getBlockEntity(b);
            boolean changed = tryBindPower(player, beA, a, beB, b, bindOnly)
                    || tryBindPower(player, beB, b, beA, a, bindOnly)
                    || tryBindTurret(player, beA, beB, b, bindOnly)
                    || tryBindTurret(player, beB, beA, a, bindOnly);
            if (changed) {
                data.setDirty(player.getUUID(), true);
                data.setDirty();
                if (bindOnly) {
                    ShipyardServer.schedule(player, level, plot);
                } else {
                    ModNetwork.sendToPlayer(player, ShipyardStatusPacket.of(
                            ShipyardValidator.validate(level, plot)));
                }
            } else if (!bindOnly) {
                player.displayClientMessage(Component.literal("两端不是可绑定的设备（接线盒↔用电器 或 瞄准站↔炮塔）"), true);
            }
        });
        context.setPacketHandled(true);
    }

    private static boolean tryBindPower(ServerPlayer player, BlockEntity boxBe, BlockPos boxPos,
                                        BlockEntity consumerBe, BlockPos consumerPos, boolean bindOnly) {
        if (!(boxBe instanceof JunctionBoxBlockEntity) || !(consumerBe instanceof PowerConsumer consumer)) {
            return false;
        }
        if (boxPos.equals(consumer.powerBox())) {
            if (bindOnly) {
                return false;
            }
            consumer.setPowerBox(null);
            player.displayClientMessage(Component.literal("已解绑供电连接"), true);
        } else {
            consumer.setPowerBox(boxPos.immutable());
            if (!bindOnly) {
                player.displayClientMessage(Component.literal("已绑定到接线盒 " + boxPos.toShortString()), true);
            }
        }
        consumerBe.setChanged();
        return true;
    }

    private static boolean tryBindTurret(ServerPlayer player, BlockEntity stationBe,
                                         BlockEntity turretBe, BlockPos turretPos, boolean bindOnly) {
        if (!(stationBe instanceof TurretStationBlockEntity station)
                || !(turretBe instanceof TurretBlockEntity)) {
            return false;
        }
        if (station.boundTo(turretPos)) {
            if (bindOnly) {
                return false;
            }
            station.clearBinding();
            player.displayClientMessage(Component.literal("已解绑炮塔瞄准站"), true);
        } else {
            station.bindTo(turretPos);
            if (!bindOnly) {
                player.displayClientMessage(Component.literal("已绑定瞄准站 → 炮塔 " + turretPos.toShortString()), true);
            }
        }
        return true;
    }
}
