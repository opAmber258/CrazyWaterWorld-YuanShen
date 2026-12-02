package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.*;
import com.opamb.barotrauma.network.CampaignStatePacket;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class CampaignClient {
    public static final KeyMapping OPEN_MAP = new KeyMapping("key.barotrauma.campaign_map",
            GLFW.GLFW_KEY_GRAVE_ACCENT, "key.categories.barotrauma");
    private static CampaignStatePacket state;
    private CampaignClient() {}
    public static CampaignStatePacket state() { return state; }
    public static void accept(CampaignStatePacket packet) {
        var previous = state;
        state = packet;
        if (packet.map() != null && packet.phase() == RoundPhase.DIVING) {
            var edge = packet.map().edge(packet.current(), packet.destination());
            if (edge != null && edge.type() == com.opamb.barotrauma.world.level.LevelType.COLD_CAVERNS_TRANSITION
                    && (previous == null || previous.phase() != RoundPhase.DIVING
                        || previous.current() != packet.current() || previous.destination() != packet.destination())) {
                BarotraumaMod.LOGGER.info("[border] client route {} -> {} preset={} seed={} bank={}",
                        packet.current(), packet.destination(), edge.type().id(), edge.seed(), packet.credits());
            }
        }
        com.opamb.barotrauma.world.CampaignLevels.setClientMap(packet.map());
        BarotraumaMod.LOGGER.info("[campaign] 客户端状态 node={} phase={}", packet.current(), packet.phase());
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof CampaignMapScreen screen) {
            if (!available()) mc.setScreen(null);
            else screen.onCampaignUpdate();
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        com.opamb.barotrauma.world.CampaignLevels.setClientMap(null);
    }

    static String locationName(int id) {
        MapNode node = state == null ? CampaignMap.node(id) : state.node(id);
        return node == null ? "#" + id : CampaignLocalText.name(node).getString();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof CampaignMapScreen && !available()) {
            mc.setScreen(null);
        }
        while (OPEN_MAP.consumeClick()) {
            if (mc.screen instanceof CampaignMapScreen) mc.setScreen(null);
            else if (mc.screen == null && available()) mc.setScreen(new CampaignMapScreen());
        }
    }
    @SubscribeEvent public static void openCampaignInfo(InputEvent.Key event) {
        var mc = Minecraft.getInstance();
        if (event.getAction() == GLFW.GLFW_PRESS && event.getKey() == GLFW.GLFW_KEY_TAB
                && mc.screen == null && state != null && mc.player != null && mc.player.isAlive()
                && !mc.player.isSpectator() && mc.level != null
                && mc.level.dimension().equals(ModDimensions.THE_DEEP)) {
            mc.setScreen(new CampaignReputationScreen(null));
        }
    }

    public static boolean available() {
        var mc = Minecraft.getInstance();
        return state != null && state.phase() == RoundPhase.AT_NODE
                && mc.player != null && mc.player.isAlive()
                && !mc.player.isSpectator() && mc.level != null && mc.level.dimension().equals(ModDimensions.THE_DEEP);
    }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!available() || mc.options.hideGui || mc.screen != null) return;
        var node = state.node(state.current());
        if (node == null) return;
        Component hint = Component.translatable("campaign.barotrauma.prompt", OPEN_MAP.getTranslatedKeyMessage(),
                CampaignLocalText.name(node));
        var g = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int y = 7;
        var lines = mc.font.split(hint, Math.max(100, w - 20));
        g.fill(6, 3, w - 6, 10 + lines.size() * 10, 0xB80A1820);
        for (var line : lines) { g.drawCenteredString(mc.font, line, w / 2, y, 0xFFD1EBDF); y += 10; }
    }
}
