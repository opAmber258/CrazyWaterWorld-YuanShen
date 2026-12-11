package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.network.CampaignLobbyPacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class CampaignLobbyClient {
    private static CampaignLobbyPacket status = CampaignLobbyPacket.close();

    private CampaignLobbyClient() {}

    public static void accept(CampaignLobbyPacket packet) {
        var mc = Minecraft.getInstance();
        boolean wasOpen = status.open();
        status = packet;
        if (packet.open() && !wasOpen) {
            mc.setScreen(new CampaignLobbyScreen());
        } else if (!packet.open() && mc.screen instanceof CampaignLobbyScreen) {
            mc.setScreen(null);
        }
    }

    static CampaignLobbyPacket status() { return status; }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        status = CampaignLobbyPacket.close();
    }
}
