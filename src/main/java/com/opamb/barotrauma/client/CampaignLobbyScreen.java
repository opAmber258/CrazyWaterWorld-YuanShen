package com.opamb.barotrauma.client;

import com.opamb.barotrauma.campaign.CampaignLobby;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.CampaignLobbyPacket.RestoreStatus;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket.Action;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;

import java.util.Locale;

final class CampaignLobbyScreen extends ScaledScreen {
    private static final int WIDTH = 360;
    private static final int HEIGHT = 236;
    private static final int PADDING = 18;
    private static final int ROWS = 5;
    private static final int ROW_Y = 84;
    private static final int ROW_HEIGHT = 16;

    private Button action;
    private int crewOffset;

    CampaignLobbyScreen() {
        super(label("title"), WIDTH, HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(PanelStyle.button(Component.translatable("menu.disconnect"), ignored -> {
            if (minecraft.level != null) minecraft.level.disconnect();
            minecraft.clearLevel();
            minecraft.setScreen(new JoinMultiplayerScreen(new TitleScreen()));
        }).bounds(PADDING, HEIGHT - 33, 94, 20));
        action = addRenderableWidget(PanelStyle.button(label("join"), ignored -> activate())
                .bounds(WIDTH - PADDING - 133, HEIGHT - 33, 133, 20));
        updateAction();
    }

    @Override
    public void tick() {
        super.tick();
        updateAction();
    }

    private void updateAction() {
        var status = CampaignLobbyClient.status();
        boolean failed = status.phase() == RoundPhase.FAILED;
        action.visible = !failed || status.canRestore();
        action.active = status.open() && action.visible;
        action.setMessage(label(failed ? "restore" : status.ironmanObserver() ? "observe" : "join"));
    }

    private void activate() {
        var status = CampaignLobbyClient.status();
        if (status.phase() != RoundPhase.FAILED) {
            ModNetwork.sendToServer(new CrewSpectatorActionPacket(Action.JOIN_CAMPAIGN));
        } else if (status.canRestore()) {
            minecraft.setScreen(new ConfirmScreen(confirmed -> {
                minecraft.setScreen(this);
                if (confirmed && CampaignLobbyClient.status().canRestore()) {
                    ModNetwork.sendToServer(new CrewSpectatorActionPacket(Action.RESTORE_CHECKPOINT));
                }
            }, label("restore"), label("confirm")));
        }
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        graphics.fillGradient(0, 0, width, height, 0xFF0A191C, 0xFF04080D);
    }

    @Override
    protected void renderDesign(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var status = CampaignLobbyClient.status();
        boolean failed = status.phase() == RoundPhase.FAILED;
        int accent = failed ? 0xFFDA8B77 : PanelStyle.SERVICE;
        PanelStyle.frame(graphics, 0, 0, WIDTH, HEIGHT, accent);
        graphics.drawString(font, failed ? label("failed") : getTitle(), PADDING, 15, PanelStyle.TEXT);
        Component origin = nodeName(status.origin());
        Component destination = nodeName(status.destination());
        Component route = destination.getString().isBlank()
                ? label("at_node", origin) : label("route", origin, destination);
        graphics.drawString(font, font.substrByWidth(route, WIDTH - 2 * PADDING).getString(),
                PADDING, 33, PanelStyle.DIM, false);
        PanelStyle.divider(graphics, PADDING, 52, WIDTH - 2 * PADDING);
        graphics.drawString(font, label("crew", status.crew().size()), PADDING, 65, PanelStyle.DIM);
        crewOffset = Mth.clamp(crewOffset, 0, Math.max(0, status.crew().size() - ROWS));
        var crew = status.crew().stream().skip(crewOffset).limit(ROWS).toList();
        for (int index = 0; index < crew.size(); index++) {
            var member = crew.get(index);
            int y = ROW_Y + index * ROW_HEIGHT;
            graphics.fill(PADDING, y, WIDTH - PADDING, y + ROW_HEIGHT - 1, 0xFF152227);
            graphics.drawString(font, font.substrByWidth(member.name(), WIDTH - 2 * PADDING - 127).getString(),
                    PADDING + 6, y + 4, PanelStyle.TEXT, false);
            Component role = label("crew." + member.status().name().toLowerCase(Locale.ROOT));
            graphics.drawString(font, role, WIDTH - PADDING - 6 - font.width(role), y + 4, accent, false);
        }
        Component guidance = guidance();
        if (guidance != null) {
            int y = 169;
            for (var line : font.split(guidance, WIDTH - 2 * PADDING)) {
                graphics.drawString(font, line, PADDING, y, PanelStyle.DIM, false);
                y += 11;
            }
        }
    }

    private static Component guidance() {
        var status = CampaignLobbyClient.status();
        if (status.phase() == RoundPhase.FAILED) {
            if (status.restoreStatus() == RestoreStatus.AVAILABLE) {
                return status.canRestore() ? label("restore.available") : label("wait_for_admin");
            }
            return CampaignLobby.statusText(status.restoreStatus());
        }
        if (status.ironmanObserver()) return label("ironman");
        return status.restored() ? label("restored") : null;
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("campaign_lobby.barotrauma." + key, args);
    }

    private static Component nodeName(Component name) {
        if (name.getContents() instanceof TranslatableContents text && text.getKey().startsWith("locationname.")) {
            return CampaignLocalText.localized(text.getKey(), name);
        }
        return name;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (designY(y) < ROW_Y || designY(y) >= ROW_Y + ROWS * ROW_HEIGHT) return false;
        crewOffset = Mth.clamp(crewOffset - (int) Math.signum(delta), 0,
                Math.max(0, CampaignLobbyClient.status().crew().size() - ROWS));
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() { return false; }

    @Override
    public boolean isPauseScreen() { return false; }
}
