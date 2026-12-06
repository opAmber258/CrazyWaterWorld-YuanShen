package com.opamb.barotrauma.network;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.event.ItemPickupEvents;
import com.opamb.barotrauma.event.WorldInteractionTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public record WorldLabelSelectPacket(@Nullable BlockPos block, int id) {
    public static void encode(WorldLabelSelectPacket message, FriendlyByteBuf buf) {
        buf.writeBoolean(message.block != null);
        if (message.block != null) buf.writeBlockPos(message.block);
        buf.writeVarInt(message.id);
    }

    public static WorldLabelSelectPacket decode(FriendlyByteBuf buf) {
        BlockPos block = buf.readBoolean() ? buf.readBlockPos() : null;
        return new WorldLabelSelectPacket(block, buf.readVarInt());
    }

    public static void handle(WorldLabelSelectPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null || !player.isAlive() || player.isSpectator()
                    || player.containerMenu != player.inventoryMenu) return;
            if (message.block == null) {
                if (player.level().getEntity(message.id) instanceof ItemEntity item
                        && WorldInteractionTargets.loose(player, item)) {
                    String name = item.getItem().getDescriptionId();
                    boolean picked = ItemPickupEvents.pickup(player, item);
                    BarotraumaMod.LOGGER.debug("[world-label] pickup id={} item={} accepted={}", message.id, name, picked);
                } else {
                    BarotraumaMod.LOGGER.debug("[world-label] rejected item id={} (missing, blocked or out of reach)", message.id);
                }
                return;
            }

            BlockPos pos = message.block;
            var level = player.serverLevel();
            if (!level.hasChunkAt(pos) || !level.mayInteract(player, pos)) return;
            var state = level.getBlockState(pos);
            if (BuiltInRegistries.BLOCK.getId(state.getBlock()) != message.id
                    || !WorldInteractionTargets.canSelect(state)) return;
            var target = WorldInteractionTargets.block(player, pos, state);
            if (target == null) {
                BarotraumaMod.LOGGER.debug("[world-label] rejected block pos={} (blocked or out of reach)", pos);
                return;
            }
            // Same block action as an ordinary click. This deliberately cannot place or fire a held item.
            var result = state.use(level, player, InteractionHand.MAIN_HAND, target.hit());
            BarotraumaMod.LOGGER.debug("[world-label] select block={} pos={} result={}",
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()), pos, result);
        });
        context.setPacketHandled(true);
    }
}
