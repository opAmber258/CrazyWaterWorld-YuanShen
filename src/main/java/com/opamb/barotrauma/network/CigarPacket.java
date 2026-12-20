package com.opamb.barotrauma.network;

import com.opamb.barotrauma.client.CigarClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 仅服务端发送。0 为本人每秒治疗，正数为范围内可见的吐烟时长依据。 */
public record CigarPacket(int playerId, int ticks, InteractionHand hand) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeVarInt(ticks);
        buf.writeEnum(hand);
    }

    public static CigarPacket decode(FriendlyByteBuf buf) {
        return new CigarPacket(buf.readVarInt(), buf.readVarInt(), buf.readEnum(InteractionHand.class));
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> CigarClient.receive(this)));
        context.setPacketHandled(true);
    }
}
