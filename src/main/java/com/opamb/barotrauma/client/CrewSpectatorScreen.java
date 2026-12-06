package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.CampaignCheckpoint;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket.Action;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket.Decision;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

final class CrewSpectatorScreen extends ScaledScreen {
    enum View { MULTIPLAYER_DEATH, SOLO_SUMMARY, MULTIPLAYER_SUMMARY, CREW }

    private static final int PANEL_WIDTH = 294;
    private static final int PANEL_HEIGHT = 146;
    private static final int BUTTON_WIDTH = 124;
    private static final int PADDING = 17;
    private static final int VISIBLE_CREW = 5;
    private static final float SOLO_SUMMARY_FADE = 1.0F;
    private static final float SUMMARY_ROW_INTERVAL = 0.25F;
    private static final float SUMMARY_ROW_FADE = 0.15F;

    private final View view;
    private final Component cause;
    private final int x;
    private final int y;
    private final long openedAt = Util.getMillis();
    private Button leftButton;
    private Button rightButton;
    private boolean loading;
    private int crewOffset;

    CrewSpectatorScreen(View view, @Nullable Component cause) {
        super(switch (view) {
            case MULTIPLAYER_DEATH -> Component.translatable("crew.barotrauma.death");
            case SOLO_SUMMARY, MULTIPLAYER_SUMMARY -> Component.translatable("crew.barotrauma.game_over",
                    Component.translatable(CrewSpectatorClient.status().dugong()
                            ? "crew.barotrauma.dugong" : "crew.barotrauma.submarine"));
            case CREW -> Component.translatable("crew.barotrauma.crew_status");
        }, view == View.MULTIPLAYER_DEATH ? 980 : 695, view == View.MULTIPLAYER_DEATH ? 486 : 292);
        this.view = view;
        this.cause = cause;
        x = (designWidth() - PANEL_WIDTH) / 2;
        y = (designHeight() - PANEL_HEIGHT) / 2;
    }

    boolean isSummary() {
        return view == View.SOLO_SUMMARY || view == View.MULTIPLAYER_SUMMARY;
    }

    @Override
    protected void init() {
        super.init();
        if (view == View.MULTIPLAYER_DEATH) {
            var status = CrewSpectatorClient.status();
            leftButton = addButton(status.ironman() ? "crew.barotrauma.spectate" : "crew.barotrauma.wait",
                    x + PADDING, 108, BUTTON_WIDTH, () -> choose(false));
            if (!status.permanent()) {
                rightButton = addButton("crew.barotrauma.respawn", x + PANEL_WIDTH - PADDING - BUTTON_WIDTH,
                        108, BUTTON_WIDTH, () -> choose(true));
                if (!status.canRespawn()) {
                    rightButton.setTooltip(Tooltip.create(Component.translatable("crew.barotrauma.no_respawn")));
                }
            }
            updateButtons();
        } else if (isSummary()) {
            leftButton = addButton("crew.barotrauma.quit", x + PADDING, 108, BUTTON_WIDTH, this::leave);
            rightButton = addButton(view == View.SOLO_SUMMARY ? "crew.barotrauma.load" : "crew.barotrauma.start",
                    x + PANEL_WIDTH - PADDING - BUTTON_WIDTH, 108, BUTTON_WIDTH, this::restore);
            updateButtons();
            if (!CrewSpectatorClient.status().canLoad()) {
                rightButton.setTooltip(Tooltip.create(Component.translatable(view == View.SOLO_SUMMARY
                        ? "crew.barotrauma.no_checkpoint" : "crew.barotrauma.host_load")));
            }
        } else {
            initCrew();
        }
    }

    private void initCrew() {
        int row = 32;
        if (minecraft != null && minecraft.level != null) {
            for (var player : CrewSpectatorClient.status().crew().stream().filter(p -> !p.dead())
                    .skip(crewOffset).limit(VISIBLE_CREW).toList()) {
                addRenderableWidget(PanelStyle.button(player.name(), button -> {
                    ModNetwork.sendToServer(new CrewSpectatorActionPacket(Action.LOOK_AT_CREW, player.entityId()));
                    onClose();
                }).bounds(x + PADDING, y + row, PANEL_WIDTH - 2 * PADDING, 15));
                row += 16;
            }
        }
        var status = CrewSpectatorClient.status();
        leftButton = addButton("crew.barotrauma.follow_sub", x + PADDING, 114, PANEL_WIDTH - 2 * PADDING, () -> {
            CrewSpectatorClient.toggleFollowSub();
            updateCrewButtons();
        });
        if (status.canRespawn()) {
            rightButton = addButton("crew.barotrauma.respawn", x + PADDING, 136,
                    PANEL_WIDTH - 2 * PADDING, () -> CrewSpectatorClient.choose(
                            CrewSpectatorClient.status().decision() != Decision.RESPAWN));
        }
        updateCrewButtons();
    }

    private void updateCrewButtons() {
        leftButton.setMessage(check(CrewSpectatorClient.followSub(), "crew.barotrauma.follow_sub"));
        if (rightButton != null) {
            rightButton.setMessage(check(CrewSpectatorClient.status().decision() == Decision.RESPAWN,
                    "crew.barotrauma.respawn"));
        }
    }

    private static Component check(boolean checked, String label) {
        return Component.literal(checked ? "☑  " : "☐  ").append(Component.translatable(label));
    }

    private Button addButton(String label, int left, int dy, int width, Runnable action) {
        return addRenderableWidget(PanelStyle.button(Component.translatable(label), button -> action.run())
                .bounds(left, y + dy, width, 20));
    }

    private void choose(boolean respawn) {
        CrewSpectatorClient.choose(respawn);
        onClose();
    }

    private void leave() {
        if (minecraft == null || minecraft.level == null || loading) return;
        minecraft.level.disconnect();
        minecraft.clearLevel(new GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
        minecraft.setScreen(new TitleScreen());
    }

    private void restore() {
        if (minecraft == null || minecraft.level == null || loading || !CrewSpectatorClient.status().canLoad()) return;
        var server = minecraft.getSingleplayerServer();
        if (server == null) return;
        Path world = CampaignCheckpoint.worldDirectory(server);
        Thread thread = server.getRunningThread();
        int lanPort = server.isPublished() ? server.getPort() : -1;
        var lanMode = server.getForcedGameType();
        boolean lanCommands = server.getWorldData().getAllowCommands();
        loading = true;
        updateButtons();
        CompletableFuture.supplyAsync(() -> {
            try {
                return CampaignCheckpoint.prepareRestore(world);
            } catch (IOException e) {
                throw new CompletionException(e);
            }
        }, Util.ioPool()).whenComplete((staged, problem) -> minecraft.execute(() -> {
            if (problem != null) {
                loading = false;
                updateButtons();
                showError(problem, this);
                return;
            }
            minecraft.level.disconnect();
            minecraft.clearLevel(new GenericDirtMessageScreen(Component.translatable("menu.savingLevel")));
            CompletableFuture.runAsync(() -> install(thread, world, staged), Util.ioPool())
                    .whenComplete((unused, error) -> minecraft.execute(() -> {
                        var title = new TitleScreen();
                        if (error != null) {
                            showError(error, title);
                        } else {
                            CrewSpectatorClient.republishAfterLoad(lanPort, lanMode, lanCommands);
                            minecraft.createWorldOpenFlows().loadLevel(title, world.getFileName().toString());
                        }
                    }));
        }));
    }

    private static void install(Thread thread, Path world, Path staged) {
        try {
            thread.join(30_000);
            if (thread.isAlive()) throw new IOException("Integrated server did not stop");
            CampaignCheckpoint.installRestore(world, staged);
        } catch (IOException | InterruptedException | RuntimeException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            try {
                CampaignCheckpoint.discardStage(staged);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw new CompletionException(e);
        }
    }

    private void showError(Throwable error, net.minecraft.client.gui.screens.Screen parent) {
        BarotraumaMod.LOGGER.error("[campaign] Could not restore checkpoint", error);
        minecraft.setScreen(new AlertScreen(() -> minecraft.setScreen(parent),
                getTitle(), Component.translatable("crew.barotrauma.checkpoint_error")));
    }

    private float time() {
        return (Util.getMillis() - openedAt) / 1000.0F;
    }

    private static float fade(float time, float start, float duration) {
        return Mth.clamp((time - start) / duration, 0.0F, 1.0F);
    }

    private static int opacity(int color, float opacity) {
        return (color & 0xFFFFFF) | (Math.round((color >>> 24) * opacity) << 24);
    }

    private void updateButtons() {
        if (view == View.CREW) {
            updateCrewButtons();
            return;
        }
        float seconds = time();
        float alpha = view == View.MULTIPLAYER_DEATH ? fade(seconds, 4, 1) : summaryOpacity(seconds);
        updateActionButtons(alpha);
    }

    private void updateActionButtons(float alpha) {
        setButtonProgress(leftButton, alpha, !loading);
        setButtonProgress(rightButton, alpha, !loading && (isSummary() ? CrewSpectatorClient.status().canLoad()
                : CrewSpectatorClient.status().canRespawn()));
    }

    private static void setButtonProgress(@Nullable Button button, float alpha, boolean enabled) {
        if (button == null) return;
        button.visible = alpha >= 0.02F;
        button.active = enabled && alpha >= 0.5F;
        button.setAlpha(alpha);
    }

    @Override
    public void tick() {
        super.tick();
        if (CrewSpectatorClient.status() != null) updateButtons();
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        if (view != View.MULTIPLAYER_DEATH) {
            if (isSummary()) {
                graphics.fill(0, 0, width, height, opacity(0xA0071015, summaryOpacity(time())));
            }
            return;
        }
        float seconds = time();
        float alpha = fade(seconds, 0, 5);
        float pulse = 0.90F + 0.10F * Mth.cos(seconds * Mth.TWO_PI / 25);
        int horizon = Math.round(height * (0.66F + 0.05F * (1 - pulse)));
        graphics.fillGradient(0, 0, width, height, opacity(0xCE090D12, alpha), opacity(0xE7081013, alpha));
        graphics.fillGradient(0, horizon, width, height, 0x000B383B, opacity(0x9612484D, alpha * pulse));
    }

    @Override
    protected void renderDesign(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float seconds = time();
        float alpha = view == View.MULTIPLAYER_DEATH ? fade(seconds, 0, 1) : summaryOpacity(seconds);
        if (view == View.SOLO_SUMMARY) updateActionButtons(alpha);
        if (alpha < 0.02F) return;
        int edge = isSummary() ? 0xFF86504A : PanelStyle.EDGE;
        int bottom = y + (view == View.CREW ? 163 : PANEL_HEIGHT);
        graphics.fill(x + 2, y + 3, x + PANEL_WIDTH + 2, bottom + 3, opacity(0x88000000, alpha));
        graphics.fill(x, y, x + PANEL_WIDTH, bottom, opacity(edge, alpha));
        graphics.fillGradient(x + 1, y + 1, x + PANEL_WIDTH - 1, bottom - 1,
                opacity(0xFF202D33, alpha), opacity(0xFF0C1419, alpha));
        graphics.drawCenteredString(font, getTitle(), x + PANEL_WIDTH / 2, y + 15, opacity(PanelStyle.TEXT, alpha));
        graphics.fill(x + PADDING, y + 28, x + PANEL_WIDTH - PADDING, y + 29, opacity(edge, alpha));
        if (view == View.MULTIPLAYER_DEATH) drawCause(graphics, 50, fade(seconds, 2, 1));
        if (isSummary()) drawSummary(graphics, seconds, alpha);
    }

    private float summaryOpacity(float seconds) {
        return view == View.SOLO_SUMMARY ? fade(seconds, 0, SOLO_SUMMARY_FADE) : 1;
    }

    private void drawSummary(GuiGraphics graphics, float seconds, float panelAlpha) {
        graphics.drawString(font, Component.translatable("crew.barotrauma.crew_status"),
                x + PADDING, y + 37, opacity(PanelStyle.DIM, panelAlpha));
        Component status = Component.translatable("crew.barotrauma.deceased");
        int statusX = x + PANEL_WIDTH - PADDING - 8 - font.width(status);
        var visible = CrewSpectatorClient.status().crew().stream().skip(crewOffset).limit(3).toList();
        for (int i = 0; i < visible.size(); i++) {
            float alpha = Math.min(panelAlpha, summaryRowAlpha(seconds, crewOffset + i));
            if (alpha < 0.02F) continue;
            var member = visible.get(i);
            int dy = 51 + i * 16;
            graphics.fill(x + PADDING, y + dy, x + PANEL_WIDTH - PADDING, y + dy + 15,
                    opacity(PanelStyle.RECESS, alpha));
            var name = font.substrByWidth(member.name(), statusX - x - PADDING - 16);
            graphics.drawString(font, name.getString(), x + PADDING + 8, y + dy + 4,
                    opacity(PanelStyle.TEXT, alpha));
            if (member.dead()) {
                graphics.drawString(font, status, statusX, y + dy + 4, opacity(0xFFD98C81, alpha));
            }
        }
        if (view == View.SOLO_SUMMARY) drawCause(graphics, 79, Math.min(panelAlpha, summaryRowAlpha(seconds, 0)));
    }

    private static float summaryRowAlpha(float seconds, int index) {
        return fade(seconds, (index + 1) * SUMMARY_ROW_INTERVAL, SUMMARY_ROW_FADE);
    }

    private void drawCause(GuiGraphics graphics, int dy, float alpha) {
        if (cause == null || alpha < 0.02F) return;
        var lines = font.split(cause, PANEL_WIDTH - 2 * PADDING - 10);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            graphics.drawCenteredString(font, lines.get(i), x + PANEL_WIDTH / 2, y + dy + i * 10,
                    opacity(PanelStyle.DIM, alpha));
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (view == View.CREW && CrewSpectatorClient.CREW.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if ((view != View.CREW && !isSummary()) || CrewSpectatorClient.status() == null) return false;
        int count = view == View.CREW ? (int) CrewSpectatorClient.status().crew().stream().filter(p -> !p.dead()).count()
                : CrewSpectatorClient.status().crew().size();
        int height = isSummary() ? 3 : VISIBLE_CREW;
        int position = Mth.clamp(crewOffset - (int) Math.signum(delta), 0, Math.max(0, count - height));
        if (position == crewOffset) return false;
        crewOffset = position;
        if (view == View.CREW) rebuildWidgets();
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return view == View.CREW;
    }

    @Override
    public boolean isPauseScreen() {
        return view == View.SOLO_SUMMARY;
    }
}
