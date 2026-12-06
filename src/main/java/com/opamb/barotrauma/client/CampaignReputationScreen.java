package com.opamb.barotrauma.client;

import com.opamb.barotrauma.campaign.CampaignFaction;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

final class CampaignReputationScreen extends ScaledScreen {
    private static final int WIDTH = 460, HEIGHT = 317;
    private static final int[] TIERS = {0xFFB84B51, 0xFFAD7649, 0xFFBCAC72, 0xFF69A783, 0xFF72C5B3};
    private final CampaignMapScreen parent;
    private boolean reputationVisible;

    CampaignReputationScreen(CampaignMapScreen parent) {
        super(text("info"), WIDTH, HEIGHT);
        this.parent = parent;
        this.reputationVisible = parent != null;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("campaign.barotrauma.reputation." + key, args);
    }

    static Component factionName(CampaignFaction faction) {
        return Component.translatable("campaign.barotrauma.chart.faction." + faction.id());
    }

    static Component formatted(int value) {
        return text("format", text(CampaignFaction.reputationTier(value)), value);
    }

    static void drawBadge(GuiGraphics g, Font font, CampaignFaction faction, int x, int y) {
        int color = switch (faction) {
            case COALITION -> 0xFF65BBC4;
            case SEPARATISTS -> 0xFFD6A364;
            case HUSKCULT -> 0xFFA7AF75;
            case CLOWNS -> 0xFFD58EB1;
        };
        g.renderOutline(x, y, 13, 13, color);
        g.drawCenteredString(font, text("emblem." + faction.id()), x + 6, y + 2, color);
    }

    static void drawGauge(GuiGraphics g, Font font, int value, int x, int y, int width) {
        int segment = width / TIERS.length;
        width = segment * TIERS.length;
        for (int i = 0; i < TIERS.length; i++) {
            int left = x + i * segment;
            g.fill(left, y, left + segment - 1, y + 5, TIERS[i]);
        }
        int pointer = x + (width - 1) * (value + 100) / 200;
        g.fill(pointer, y - 3, pointer + 1, y + 7, 0xFFFFFFFF);
        g.drawString(font, "-100", x, y + 9, PanelStyle.TEXT, false);
        g.drawString(font, "100", x + width - font.width("100"), y + 9, PanelStyle.TEXT, false);
    }

    @Override protected void init() {
        super.init();
        addRenderableWidget(PanelStyle.button(text("title"), button -> reputationVisible = true)
                .bounds(126, 10, 58, 16));
        addRenderableWidget(PanelStyle.button(Component.translatable("gui.back"), button -> onClose())
                .bounds(WIDTH - 70, 10, 57, 16));
    }

    @Override protected void renderDesign(GuiGraphics g, int mx, int my, float partialTick) {
        var state = CampaignClient.state();
        if (state == null) return;
        PanelStyle.frame(g, 0, 0, WIDTH, HEIGHT, PanelStyle.SERVICE);
        g.drawString(font, title, 15, 15, PanelStyle.TEXT, false);
        Component balance = text("bank", state.credits());
        g.drawString(font, balance, WIDTH - 16 - font.width(balance), HEIGHT - 14, PanelStyle.DIM, false);
        if (!reputationVisible) return;
        int y = 34;
        for (CampaignFaction faction : CampaignFaction.values()) {
            PanelStyle.well(g, 13, y, WIDTH - 26, 62);
            drawBadge(g, font, faction, 22, y + 7);
            g.drawString(font, factionName(faction), 43, y + 8, PanelStyle.TEXT, false);
            int value = state.reputation(faction);
            drawGauge(g, font, value, 43, y + 23, 104);
            g.drawString(font, formatted(value), 156, y + 21, PanelStyle.TEXT, false);
            Component intro = CampaignLocalText.localized("faction." + faction.id() + ".shortdescription",
                    text("intro." + faction.id()));
            int textY = y + 44;
            for (var line : font.split(intro, WIDTH - 68)) {
                g.drawString(font, line, 43, textY, PanelStyle.DIM, false);
                if ((textY += 9) >= y + 62) break;
            }
            y += 65;
        }
    }

    @Override protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (!reputationVisible || designX(mouseX) < 43 || designX(mouseX) > WIDTH - 22) return;
        int y = designYi(mouseY) - 34;
        CampaignFaction[] factions = CampaignFaction.values();
        if (y < 0 || y / 65 >= factions.length || y % 65 < 43 || y % 65 >= 61) return;
        var faction = factions[y / 65];
        Component details = CampaignLocalText.localized("faction." + faction.id() + ".description", Component.empty());
        if (!details.getString().isBlank()) {
            graphics.renderTooltip(font, font.split(details, Math.min(260, width - 24)), mouseX, mouseY);
        }
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_TAB) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override public void onClose() {
        if (minecraft != null) minecraft.setScreen(CampaignClient.available() ? parent : null);
    }

    @Override public boolean isPauseScreen() { return false; }
}
