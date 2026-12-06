package com.opamb.barotrauma.network;

import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：编辑器单块放置/删除（支持镜像对称）。 */
public record ShipyardEditPacket(byte action, BlockPos pos, CompoundTag state,
                                 byte mirrorAxis, int mirrorCoord) {

    public static final byte PLACE = 1;
    public static final byte REMOVE = 2;
    public static final byte UNDO = 3;
    public static final byte REDO = 4;
    public static final byte SET_UNDO_LIMIT = 5;
    public static final byte PLACE_APPEND = 6;
    public static final byte UNDO_TO_STEP = 7;
    public static final byte SET_BUILD_LOG = 8;
    public static final byte MARK_ONBOARDED = 9;

    public static ShipyardEditPacket markOnboarded() {
        return new ShipyardEditPacket(MARK_ONBOARDED, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, 0);
    }

    public static ShipyardEditPacket place(BlockPos pos, BlockState state) {
        return place(pos, state, ShipyardShapes.MIRROR_NONE, 0);
    }

    public static ShipyardEditPacket place(BlockPos pos, BlockState state,
                                           byte mirrorAxis, int mirrorCoord) {
        return new ShipyardEditPacket(PLACE, pos.immutable(),
                net.minecraft.nbt.NbtUtils.writeBlockState(state), mirrorAxis, mirrorCoord);
    }

    public static ShipyardEditPacket placeAppend(BlockPos pos, BlockState state,
                                                 byte mirrorAxis, int mirrorCoord) {
        return new ShipyardEditPacket(PLACE_APPEND, pos.immutable(),
                net.minecraft.nbt.NbtUtils.writeBlockState(state), mirrorAxis, mirrorCoord);
    }

    public static ShipyardEditPacket remove(BlockPos pos) {
        return remove(pos, ShipyardShapes.MIRROR_NONE, 0);
    }

    public static ShipyardEditPacket remove(BlockPos pos, byte mirrorAxis, int mirrorCoord) {
        return new ShipyardEditPacket(REMOVE, pos.immutable(), new CompoundTag(),
                mirrorAxis, mirrorCoord);
    }

    public static ShipyardEditPacket undo() {
        return new ShipyardEditPacket(UNDO, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, 0);
    }

    public static ShipyardEditPacket redo() {
        return new ShipyardEditPacket(REDO, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, 0);
    }

    public static ShipyardEditPacket setUndoLimit(int limit) {
        return new ShipyardEditPacket(SET_UNDO_LIMIT, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, limit);
    }

    public static ShipyardEditPacket undoToStep(int stepNo) {
        return new ShipyardEditPacket(UNDO_TO_STEP, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, stepNo);
    }

    public static ShipyardEditPacket setBuildLog(boolean enabled) {
        return new ShipyardEditPacket(SET_BUILD_LOG, BlockPos.ZERO, new CompoundTag(),
                ShipyardShapes.MIRROR_NONE, enabled ? 1 : 0);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeBlockPos(pos);
        buf.writeNbt(state);
        buf.writeByte(mirrorAxis);
        buf.writeVarInt(mirrorCoord);
    }

    public static ShipyardEditPacket decode(FriendlyByteBuf buf) {
        byte action = buf.readByte();
        BlockPos pos = buf.readBlockPos();
        CompoundTag state = buf.readNbt();
        byte mirrorAxis = buf.readByte();
        int mirrorCoord = buf.readVarInt();
        return new ShipyardEditPacket(action, pos, state == null ? new CompoundTag() : state,
                mirrorAxis, mirrorCoord);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                ShipyardServer.edit(player, action, pos, state, mirrorAxis, mirrorCoord);
            }
        });
        context.setPacketHandled(true);
    }
}
