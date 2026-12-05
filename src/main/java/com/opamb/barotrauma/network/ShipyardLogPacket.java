package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.ShipyardClient;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 服务端 → 客户端：造船厂当前撤销/重做编辑历史日志。 */
public record ShipyardLogPacket(int undoLimit, List<Entry> entries) {

    public record Entry(int stepNo, String action, String blockId, int distinctBlocks,
                        int changedCells, BlockPos minPos, BlockPos maxPos,
                        boolean undone, boolean mirrored) {
        public BlockPos centerPos() {
            return new BlockPos(
                    (minPos.getX() + maxPos.getX()) / 2,
                    (minPos.getY() + maxPos.getY()) / 2,
                    (minPos.getZ() + maxPos.getZ()) / 2);
        }
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(undoLimit);
        int count = Math.min(512, entries.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            Entry e = entries.get(i);
            buf.writeVarInt(e.stepNo());
            buf.writeUtf(e.action(), 32);
            buf.writeUtf(e.blockId(), 96);
            buf.writeVarInt(e.distinctBlocks());
            buf.writeVarInt(e.changedCells());
            buf.writeBlockPos(e.minPos());
            buf.writeBlockPos(e.maxPos());
            buf.writeBoolean(e.undone());
            buf.writeBoolean(e.mirrored());
        }
    }

    public static ShipyardLogPacket decode(FriendlyByteBuf buf) {
        int undoLimit = buf.readVarInt();
        int count = Math.max(0, Math.min(512, buf.readVarInt()));
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int stepNo = buf.readVarInt();
            String action = buf.readUtf(32);
            String blockId = buf.readUtf(96);
            int distinctBlocks = buf.readVarInt();
            int changedCells = buf.readVarInt();
            BlockPos minPos = buf.readBlockPos();
            BlockPos maxPos = buf.readBlockPos();
            boolean undone = buf.readBoolean();
            boolean mirrored = buf.readBoolean();
            entries.add(new Entry(stepNo, action, blockId, distinctBlocks, changedCells,
                    minPos, maxPos, undone, mirrored));
        }
        return new ShipyardLogPacket(undoLimit, entries);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ShipyardClient.updateBuildLog(this)));
        context.setPacketHandled(true);
    }
}
