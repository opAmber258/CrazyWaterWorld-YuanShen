package com.opamb.barotrauma.network;

import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：造船厂第一人称交互模式专用操作（旋转、翻转、调参、吸管涂刷、清线）。 */
public record ShipyardInteractPacket(byte action, BlockPos pos, String propName, String propValue,
                                     CompoundTag payload) {

    public static final byte ACTION_ROTATE_CW = 0;
    public static final byte ACTION_ROTATE_CCW = 1;
    public static final byte ACTION_FLIP_PROP = 2;
    public static final byte ACTION_SET_PROPERTY = 3;
    public static final byte ACTION_APPLY_CONFIG = 4;
    public static final byte ACTION_CLEAR_WIRES = 5;

    public static ShipyardInteractPacket rotateCw(BlockPos pos) {
        return new ShipyardInteractPacket(ACTION_ROTATE_CW, pos.immutable(), "", "", new CompoundTag());
    }

    public static ShipyardInteractPacket rotateCcw(BlockPos pos) {
        return new ShipyardInteractPacket(ACTION_ROTATE_CCW, pos.immutable(), "", "", new CompoundTag());
    }

    public static ShipyardInteractPacket flipProp(BlockPos pos) {
        return new ShipyardInteractPacket(ACTION_FLIP_PROP, pos.immutable(), "", "", new CompoundTag());
    }

    public static ShipyardInteractPacket setProperty(BlockPos pos, String propName, String propValue) {
        return new ShipyardInteractPacket(ACTION_SET_PROPERTY, pos.immutable(),
                propName == null ? "" : propName,
                propValue == null ? "" : propValue,
                new CompoundTag());
    }

    public static ShipyardInteractPacket applyConfig(BlockPos pos, CompoundTag payload) {
        return new ShipyardInteractPacket(ACTION_APPLY_CONFIG, pos.immutable(), "", "",
                payload == null ? new CompoundTag() : payload.copy());
    }

    public static ShipyardInteractPacket clearWires(BlockPos pos) {
        return new ShipyardInteractPacket(ACTION_CLEAR_WIRES, pos.immutable(), "", "", new CompoundTag());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeBlockPos(pos);
        buf.writeUtf(propName == null ? "" : propName, 64);
        buf.writeUtf(propValue == null ? "" : propValue, 64);
        buf.writeNbt(payload == null ? new CompoundTag() : payload);
    }

    public static ShipyardInteractPacket decode(FriendlyByteBuf buf) {
        byte action = buf.readByte();
        BlockPos pos = buf.readBlockPos();
        String propName = buf.readUtf(64);
        String propValue = buf.readUtf(64);
        CompoundTag payload = buf.readNbt();
        return new ShipyardInteractPacket(action, pos, propName, propValue,
                payload == null ? new CompoundTag() : payload);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                ShipyardServer.interact(player, this);
            }
        });
        context.setPacketHandled(true);
    }
}
