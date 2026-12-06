package com.opamb.barotrauma.network;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.client.ClientVesselCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：下发船体调色板（按 BlockState 去重编码并限制解码上限）。
 */
public record VesselPalettePacket(int entityId, List<BlockState> palette, List<BlockPos> offsets,
                                  int sizeX, int sizeY, int sizeZ) {

    /** 单个船体调色板包的方块上限，防止畸形包在解码期 OOM。 */
    public static final int MAX_ENTRIES = 65536;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        int count = Math.min(MAX_ENTRIES, Math.min(palette.size(), offsets.size()));
        List<BlockState> uniqueStates = new ArrayList<>();
        Map<BlockState, Integer> indexByState = new HashMap<>();
        int[] indices = new int[count];
        for (int i = 0; i < count; i++) {
            BlockState state = palette.get(i);
            Integer idx = indexByState.get(state);
            if (idx == null) {
                idx = uniqueStates.size();
                indexByState.put(state, idx);
                uniqueStates.add(state);
            }
            indices[i] = idx;
        }
        buf.writeVarInt(uniqueStates.size());
        for (BlockState state : uniqueStates) {
            buf.writeNbt(NbtUtils.writeBlockState(state));
        }
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeVarInt(indices[i]);
            buf.writeBlockPos(offsets.get(i));
        }
        buf.writeVarInt(sizeX);
        buf.writeVarInt(sizeY);
        buf.writeVarInt(sizeZ);
    }

    public static VesselPalettePacket decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        int uniqueCount = Math.min(MAX_ENTRIES, Math.max(0, buf.readVarInt()));
        List<BlockState> uniqueStates = new ArrayList<>(uniqueCount);
        var blockLookup = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
        for (int i = 0; i < uniqueCount; i++) {
            CompoundTag tag = buf.readNbt();
            uniqueStates.add(tag == null ? Blocks.AIR.defaultBlockState()
                    : NbtUtils.readBlockState(blockLookup, tag));
        }
        int count = Math.min(MAX_ENTRIES, Math.max(0, buf.readVarInt()));
        List<BlockState> states = new ArrayList<>(count);
        List<BlockPos> offsets = new ArrayList<>(count);
        BlockState fallback = Blocks.AIR.defaultBlockState();
        for (int i = 0; i < count; i++) {
            int stateIdx = buf.readVarInt();
            states.add(stateIdx >= 0 && stateIdx < uniqueStates.size() ? uniqueStates.get(stateIdx) : fallback);
            offsets.add(buf.readBlockPos());
        }
        return new VesselPalettePacket(entityId, states, offsets,
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientVesselCache.put(entityId, palette, offsets, sizeX, sizeY, sizeZ)));
        context.setPacketHandled(true);
    }
}
