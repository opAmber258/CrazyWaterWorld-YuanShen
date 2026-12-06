package com.opamb.barotrauma.mixin;

import com.opamb.barotrauma.campaign.CampaignSpectating;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CampaignSpectatorPacketsMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleTeleportToEntityPacket", at = @At("HEAD"), cancellable = true)
    private void barotrauma$blockVanillaSpectatorJump(ServerboundTeleportToEntityPacket packet, CallbackInfo ci) {
        if (player.server.isSameThread() && CampaignSpectating.isCampaignObserver(player)) ci.cancel();
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void barotrauma$blockVanillaSpectatorFollow(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (player.server.isSameThread() && CampaignSpectating.isCampaignObserver(player)) ci.cancel();
    }
}
