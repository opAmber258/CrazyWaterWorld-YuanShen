package com.opamb.barotrauma.mixin;

import com.opamb.barotrauma.campaign.CampaignSpectating;
import com.opamb.barotrauma.campaign.CampaignLobby;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.network.protocol.PacketUtils;
import net.minecraft.network.protocol.game.ServerboundCustomPayloadPacket;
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
        if (player.server.isSameThread()
                && (CampaignLobby.waiting(player) || CampaignSpectating.isCampaignObserver(player))) ci.cancel();
    }

    @Inject(method = "handleInteract", at = @At("HEAD"), cancellable = true)
    private void barotrauma$blockVanillaSpectatorFollow(ServerboundInteractPacket packet, CallbackInfo ci) {
        if (player.server.isSameThread()
                && (CampaignLobby.waiting(player) || CampaignSpectating.isCampaignObserver(player))) ci.cancel();
    }

    @Inject(method = {"handleMovePlayer", "handleUseItemOn", "handleUseItem", "handlePlayerAction", "handleClientCommand",
            "handleContainerClick"}, at = @At("HEAD"), cancellable = true)
    private void barotrauma$holdPlayerInCampaignLobby(CallbackInfo ci) {
        if (player.server.isSameThread() && CampaignLobby.waiting(player)) ci.cancel();
    }

    @Inject(method = "handleCustomPayload", at = @At("HEAD"), cancellable = true)
    private void barotrauma$restrictLobbyPayload(ServerboundCustomPayloadPacket packet, CallbackInfo ci) {
        if (!player.server.isDedicatedServer() || !ModNetwork.isMainChannel(packet.getIdentifier())) return;
        var listener = (ServerGamePacketListenerImpl) (Object) this;
        PacketUtils.ensureRunningOnSameThread(packet, listener, player.serverLevel());
        if (CampaignLobby.waiting(player) && !ModNetwork.isCrewAction(packet.getData())) ci.cancel();
    }
}
