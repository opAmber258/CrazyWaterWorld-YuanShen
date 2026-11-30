package com.opamb.barotrauma.client;

import com.opamb.barotrauma.campaign.CampaignMission;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.client.gui.PanelStyle;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.mission.CargoManifest;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionCatalog;
import com.opamb.barotrauma.mission.MissionSpec;
import com.opamb.barotrauma.network.CampaignActionPacket;
import com.opamb.barotrauma.network.CampaignStatePacket;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class CampaignMapScreen extends ScaledScreen {
    private static final int WIDTH = 560, HEIGHT = 320;
    private static final int CARD_X = 350, CARD_Y = 49, CARD_W = 193, CARD_H = 225;
    private static final int BODY_TOP = CARD_Y + 61, BODY_BOTTOM = CARD_Y + CARD_H - 31;
    private static final int PALE = 0xFFCBDEDB, MINT = 0xFF80CEAF;
    private final CampaignChart chart = new CampaignChart();
    private final Set<Integer> checked = new LinkedHashSet<>();
    private int selected = -1, origin = -1, scroll;
    private int hovered = -1;
    private long hoverSince, selectedSince;
    private Button dive;
    private boolean panning, pending;

    public CampaignMapScreen() { super(tr("title"), WIDTH, HEIGHT); }

    public static void openFromNpc() {
        if (!CampaignClient.available()) return;
        Minecraft.getInstance().setScreen(new CampaignMapScreen());
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("campaign.barotrauma." + key, args);
    }

    private static Component typeName(MapNode node) { return tr("type." + node.locationType()); }

    private static Component nodeName(MapNode node) {
        String key = node.name().toLowerCase(java.util.Locale.ROOT);
        if (node.generated() && I18n.exists(key)) return Component.translatable(key);
        if (node.generated() && !key.startsWith("locationname.")) return typeName(node);
        return node.displayName();
    }

    @Override protected void init() {
        super.init();
        if (!CampaignClient.available() || CampaignClient.state().node(CampaignClient.state().current()) == null) {
            onClose();
            return;
        }
        onCampaignUpdate();
        dive = addRenderableWidget(PanelStyle.button(tr("chart.depart"), button -> depart())
                .bounds(CARD_X + 9, BODY_BOTTOM + 6, CARD_W - 18, 18));
        addRenderableWidget(PanelStyle.button(tr("close"), button -> onClose())
                .bounds(WIDTH - 51, 10, 40, 14));
        updateButton();
    }

    public void onCampaignUpdate() {
        CampaignStatePacket state = CampaignClient.state();
        if (state == null || state.node(state.current()) == null) { onClose(); return; }
        boolean moved = state.current() != origin;
        if (moved || state.phase() != RoundPhase.AT_NODE) {
            origin = state.current();
            selected = -1;
            checked.clear();
            scroll = 0;
        }
        chart.sync(state, moved);
        onMissionUpdate();
    }

    public void onMissionUpdate() {
        List<Mission> available = available();
        checked.removeIf(id -> available.stream().noneMatch(mission -> mission.id == id));
        updateButton();
    }

    private List<Mission> available() {
        return selected < 0 ? List.of() : ClientMissionCache.grantedFor(selected);
    }

    private boolean canDive() {
        CampaignStatePacket state = CampaignClient.state();
        return !pending && state != null && CampaignClient.available() && state.current() == origin
                && state.open(origin, selected) && checked.size() <= CampaignMission.LIMIT;
    }

    private void updateButton() {
        if (dive == null) return;
        dive.visible = selected >= 0;
        dive.active = canDive();
    }

    private void depart() {
        if (!canDive()) return;
        if (checked.isEmpty() && !available().isEmpty()) {
            minecraft.setScreen(new ConfirmScreen(confirmed -> {
                if (confirmed && canDive()) sendDeparture();
                else minecraft.setScreen(this);
            }, tr("chart.depart"), tr("chart.no_mission")));
            return;
        }
        sendDeparture();
    }

    private void sendDeparture() {
        pending = true;
        updateButton();
        ModNetwork.CHANNEL.sendToServer(new CampaignActionPacket(origin, selected,
                checked.stream().map(String::valueOf).toList()));
        onClose();
    }

    @Override protected void renderDesign(GuiGraphics g, int mx, int my, float partialTick) {
        CampaignStatePacket state = CampaignClient.state();
        if (state == null) return;
        long now = Util.getMillis();
        boolean chartInput = isChartInput(mx, my) && !panning;
        MapNode hover = chartInput ? chart.nodeAt(mx, my) : null;
        int nextHover = hover == null ? -1 : hover.id();
        if (nextHover != hovered) {
            hovered = nextHover;
            hoverSince = now;
        }

        PanelStyle.frame(g, 0, 0, WIDTH, HEIGHT, PanelStyle.SERVICE);
        enableDesignScissor(g, CampaignChart.LEFT, CampaignChart.TOP, CampaignChart.RIGHT, CampaignChart.BOTTOM);
        chart.draw(g, selected, hovered, Math.min(1, (now - selectedSince) / 1000.0),
                chartInput ? mx : -1, chartInput ? my : -1,
                Minecraft.getInstance().options.renderDebug);
        g.disableScissor();

        g.fill(8, 8, 552, 26, 0xDB102128);
        g.fill(8, 25, 552, 26, 0xA4507579);
        g.drawString(font, title, 15, 13, PALE, false);
        g.drawCenteredString(font, tr("biome." + state.node(origin).biome()), WIDTH / 2, 13, MINT);
        if (selected >= 0) drawSelection(g, state);
        if (!chartInput) return;
        CampaignChart.Marker marker = chart.markerAt(mx, my);
        if (marker != null && hover == null) {
            drawTooltip(g, (int) marker.point().x(), (int) marker.point().y(), markerText(marker));
        } else if (hover != null && now - hoverSince >= 500) {
            drawStationTooltip(g, hover);
        }
    }

    private boolean isChartInput(double x, double y) {
        return y >= 26 && chart.contains(x, y) && !overCard(x, y);
    }

    private boolean overCard(double x, double y) {
        return selected >= 0 && x >= CARD_X && x < CARD_X + CARD_W && y >= CARD_Y && y < CARD_Y + CARD_H;
    }

    private void drawSelection(GuiGraphics g, CampaignStatePacket state) {
        MapNode target = state.node(selected);
        if (target == null) return;
        PanelStyle.well(g, CARD_X, CARD_Y, CARD_W, CARD_H);
        int x = CARD_X + 9;
        g.drawString(font, font.plainSubstrByWidth(nodeName(target).getString(), CARD_W - 18),
                x, CARD_Y + 8, PanelStyle.TEXT, false);
        g.drawString(font, typeName(target), x, CARD_Y + 21, PALE, false);
        var edge = state.map() == null ? null : state.map().edge(origin, selected);
        if (edge != null) {
            MapNode start = state.node(origin);
            String biome = start.zone() > target.zone() ? start.biome() : target.biome();
            g.drawString(font, tr("chart.profile", tr("biome." + biome), (int) edge.difficulty()),
                    x, CARD_Y + 35, MINT, false);
        }
        Component summary = edge != null && Minecraft.getInstance().options.renderDebug
                ? Component.literal(edge.type().id()) : tr("wallet", state.credits());
        g.drawString(font, summary, x, CARD_Y + 47, PanelStyle.AMBER, false);
        PanelStyle.divider(g, x, BODY_TOP - 4, CARD_W - 18);
        enableDesignScissor(g, CARD_X + 3, BODY_TOP, CARD_X + CARD_W - 3, BODY_BOTTOM);
        if (!state.open(origin, selected)) {
            wrapped(g, tr("route_unavailable"), x, BODY_TOP + 2, CARD_W - 18, PALE);
        } else {
            g.drawString(font, tr("missions_accepted", checked.size(), CampaignMission.LIMIT),
                    x, BODY_TOP + 2 - scroll, MINT, false);
            List<MissionRow> rows = missionRows();
            if (rows.isEmpty()) {
                wrapped(g, tr("missions_hint"), x, BODY_TOP + 16, CARD_W - 18, PALE);
            }
            for (MissionRow row : rows) {
                int y = row.y() - scroll;
                g.renderOutline(x, y, 9, 9, MINT);
                if (checked.contains(row.mission().id)) g.fill(x + 2, y + 2, x + 7, y + 7, MINT);
                wrapped(g, row.text(), x + 14, y, CARD_W - 32, PALE);
            }
        }
        g.disableScissor();
    }

    private record MissionRow(Mission mission, Component text, int y, int height) {}

    private List<MissionRow> missionRows() {
        List<MissionRow> rows = new ArrayList<>();
        int y = BODY_TOP + 16;
        for (Mission mission : available()) {
            Component label = tr("chart.mission", missionName(mission), missionReward(mission));
            int height = font.split(label, CARD_W - 32).size() * 10 + 6;
            rows.add(new MissionRow(mission, label, y, height));
            y += height;
        }
        return rows;
    }

    private List<Component> markerText(CampaignChart.Marker marker) {
        return switch (marker.type()) {
            case LOCK -> List.of(tr("chart.locked_title"), tr("chart.locked_info"));
            case SUBMARINE -> List.of(tr("chart.submarine"),
                    nodeName(CampaignClient.state().node(marker.target())));
            case MISSION -> {
                List<Component> lines = new ArrayList<>();
                lines.add(tr("chart.mission_title"));
                for (Mission mission : ClientMissionCache.grantedFor(marker.target())) {
                    lines.add(Component.literal(missionName(mission)));
                }
                yield lines;
            }
        };
    }

    private void drawStationTooltip(GuiGraphics g, MapNode node) {
        List<Component> lines = new ArrayList<>();
        lines.add(nodeName(node));
        if (!lines.get(0).getString().equals(typeName(node).getString())) lines.add(typeName(node));
        String key = "description." + node.locationType();
        if (I18n.exists("campaign.barotrauma." + key)) lines.add(tr(key));
        CampaignChart.Point p = chart.position(node);
        drawTooltip(g, (int) p.x() + 4, (int) p.y() - 3, lines);
    }

    private void drawTooltip(GuiGraphics g, int mx, int my, List<Component> lines) {
        int width = Math.min(143, lines.stream().mapToInt(font::width).max().orElse(20));
        int height = 9 + lines.stream().mapToInt(line -> font.split(line, width).size() * 10).sum();
        int x = mx + 12;
        if (x + width + 12 > (selected >= 0 ? CARD_X : CampaignChart.RIGHT)) x = mx - width - 16;
        x = Mth.clamp(x, CampaignChart.LEFT + 3, CampaignChart.RIGHT - width - 11);
        int y = Mth.clamp(my - 3, 27, CampaignChart.BOTTOM - height - 3);
        g.pose().pushPose();
        g.pose().translate(0, 0, 25);
        g.fill(x, y, x + width + 10, y + height, 0xF019272D);
        g.renderOutline(x, y, width + 10, height, 0xFF597C7E);
        int lineY = y + 5;
        for (int i = 0; i < lines.size(); i++) {
            lineY = wrapped(g, lines.get(i), x + 5, lineY, width, i == 0 ? MINT : PALE);
        }
        g.pose().popPose();
    }

    private int wrapped(GuiGraphics g, Component text, int x, int y, int width, int color) {
        for (var line : font.split(text, width)) {
            g.drawString(font, line, x, y, color, false);
            y += 10;
        }
        return y;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double x = designX(mouseX), y = designY(mouseY);
        CampaignStatePacket state = CampaignClient.state();
        if (state == null) return super.mouseClicked(mouseX, mouseY, button);
        if (button == 0 && overCard(x, y) && y >= BODY_TOP && y < BODY_BOTTOM && canDive()) {
            for (MissionRow row : missionRows()) {
                if (y + scroll >= row.y() && y + scroll < row.y() + row.height()) {
                    if (!checked.remove(row.mission().id) && checked.size() < CampaignMission.LIMIT) {
                        checked.add(row.mission().id);
                    }
                    updateButton();
                    return true;
                }
            }
        }
        if (isChartInput(x, y) && (button == 0 || button == 2)) {
            MapNode node = chart.nodeAt(x, y);
            panning = button == 2 || node == null;
            if (button != 0 || node == null || selected == node.id() || pending
                    || state.phase() != RoundPhase.AT_NODE || !state.connects(origin, node.id())) return true;
            if (state.map() != null && state.map().edge(origin, node.id()).locked()) {
                minecraft.setScreen(new AlertScreen(() -> minecraft.setScreen(this),
                        tr("chart.locked_title"), tr("chart.locked_info")));
                return true;
            }
            selected = node.id();
            selectedSince = Util.getMillis();
            checked.clear();
            scroll = 0;
            updateButton();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (panning && (button == 0 || button == 2)) {
            chart.pan(dx / uiScale, dy / uiScale);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (panning && (button == 0 || button == 2)) {
            panning = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        double x = designX(mouseX), y = designY(mouseY);
        if (overCard(x, y)) {
            List<MissionRow> rows = missionRows();
            if (!rows.isEmpty()) {
                MissionRow last = rows.get(rows.size() - 1);
                scroll = Mth.clamp(scroll - (int) (delta * 20), 0,
                        Math.max(0, last.y() + last.height() - BODY_BOTTOM));
            }
            return true;
        }
        if (isChartInput(x, y)) {
            chart.zoom(delta);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (CampaignClient.OPEN_MAP.matches(key, scan)) { onClose(); return true; }
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> chart.pan(30, 0);
            case GLFW.GLFW_KEY_RIGHT -> chart.pan(-30, 0);
            case GLFW.GLFW_KEY_UP -> chart.pan(0, 30);
            case GLFW.GLFW_KEY_DOWN -> chart.pan(0, -30);
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }

    static String missionName(Mission mission) {
        MissionSpec spec = MissionCatalog.offer(mission.id);
        if (spec != null) {
            String name = Component.translatable(spec.nameKey()).getString();
            if (!name.contains(".barotrauma.") && !name.isBlank()) {
                return name;
            }
        }
        return switch (mission.type) {
            case SALVAGE -> "打捞";
            case RECON -> "侦察";
            case DELIVERY -> "货运";
            case URGENT_DELIVERY -> "紧急货运";
            case MINERAL -> "采矿";
        };
    }

    static String missionReward(Mission mission) {
        MissionSpec spec = MissionCatalog.offer(mission.id);
        CargoManifest manifest = spec == null ? null : CargoManifest.forMission(spec.id());
        if (manifest != null) {
            return Component.translatable("campaign.barotrauma.reward_per_crate",
                    manifest.rewardPerCrate()).getString();
        }
        return Component.translatable("campaign.barotrauma.reward_flat", mission.reward).getString();
    }

}
