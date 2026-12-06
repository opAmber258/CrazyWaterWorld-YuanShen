package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.ShipyardClient;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardRepairService;
import com.opamb.barotrauma.world.shipyard.ShipyardSavedData;
import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import com.opamb.barotrauma.world.shipyard.ShipyardValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 双向包：C2S 请求预览/应用诊断一键修复；S2C 回传预览格坐标列表。 */
public record ShipyardRepairPacket(byte action, CompoundTag materialTag, List<BlockPos> cells) {

    public static final byte ACTION_PREVIEW = 0;
    public static final byte ACTION_APPLY = 1;
    public static final byte ACTION_PREVIEW_RESULT = 2;

    public static ShipyardRepairPacket requestPreview() {
        return new ShipyardRepairPacket(ACTION_PREVIEW, new CompoundTag(), List.of());
    }

    public static ShipyardRepairPacket requestApply(BlockState material) {
        return new ShipyardRepairPacket(ACTION_APPLY, NbtUtils.writeBlockState(material), List.of());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeNbt(materialTag == null ? new CompoundTag() : materialTag);
        int cap = Math.min(4096, cells.size());
        buf.writeVarInt(cap);
        for (int i = 0; i < cap; i++) {
            buf.writeBlockPos(cells.get(i));
        }
    }

    public static ShipyardRepairPacket decode(FriendlyByteBuf buf) {
        byte action = buf.readByte();
        CompoundTag tag = buf.readNbt();
        int count = Math.min(4096, Math.max(0, buf.readVarInt()));
        List<BlockPos> cells = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            cells.add(buf.readBlockPos());
        }
        return new ShipyardRepairPacket(action, tag == null ? new CompoundTag() : tag, List.copyOf(cells));
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            if (action == ACTION_PREVIEW_RESULT) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> ShipyardClient.acceptRepairPreview(cells));
                return;
            }
            ServerPlayer player = context.getSender();
            if (player == null || !(player.level() instanceof ServerLevel level)
                    || !level.dimension().equals(ModDimensions.SHIPYARD)) {
                return;
            }
            if (!player.isCreative() && !player.hasPermissions(2)) {
                return;
            }
            // 预览/应用都会在主线程跑一次全量校验与 BFS 补格，必须和编辑包一样限流，
            // 否则客户端刷包可以把服务端卡死。
            if (!ShipyardServer.consumeEditBudget(player, 8.0D)) {
                return;
            }
            ShipyardSavedData data = ShipyardSavedData.get(level);
            ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
            if (plot == null || !plot.canEdit(player.getUUID())) {
                return;
            }
            ShipyardServer.flushDirtyCoresNow();
            ShipyardValidator.Report report = ShipyardValidator.validate(level, plot);
            List<BlockPos> repairCells = ShipyardRepairService.computeRepairCells(level, plot, report);
            if (action == ACTION_PREVIEW) {
                ModNetwork.sendToPlayer(player,
                        new ShipyardRepairPacket(ACTION_PREVIEW_RESULT, new CompoundTag(), repairCells));
                return;
            }
            if (action == ACTION_APPLY) {
                if (repairCells.isEmpty()) {
                    player.displayClientMessage(Component.literal("当前没有可自动修复的连通或漏水格"), true);
                    return;
                }
                BlockState material = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
                if (materialTag != null && !materialTag.isEmpty()) {
                    try {
                        BlockState parsed = NbtUtils.readBlockState(
                                level.holderLookup(net.minecraft.core.registries.Registries.BLOCK), materialTag);
                        if (com.opamb.barotrauma.registry.ModShipBlocks.isShipBlock(parsed)
                                && !parsed.isAir()
                                && com.opamb.barotrauma.world.shipyard.ShipyardShapes.footprintOffsets(parsed).size() <= 1) {
                            material = parsed;
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                ShipyardServer.applyRepairBatch(level, player, plot, repairCells, material);
                ModNetwork.sendToPlayer(player,
                        new ShipyardRepairPacket(ACTION_PREVIEW_RESULT, new CompoundTag(), List.of()));
            }
        });
        context.setPacketHandled(true);
    }
}
