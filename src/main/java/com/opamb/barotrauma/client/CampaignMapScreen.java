package com.opamb.barotrauma.client;

import com.opamb.barotrauma.campaign.CampaignFaction;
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
    private static final net.minecraft.resources.ResourceLocation PORTRAITS =
            new net.minecraft.resources.ResourceLocation("barotrauma", "textures/gui/campaign_portraits.png");
    private static final int BODY_TOP = CARD_Y + 123, BODY_BOTTOM = CARD_Y + CARD_H - 31;
    private static final int PALE = 0xFFCBDEDB, MINT = 0xFF80CEAF;
    private static final net.minecraft.world.level.levelgen.synth.ImprovedNoise FLUX_NOISE =
            new net.minecraft.world.level.levelgen.synth.ImprovedNoise(net.minecraft.util.RandomSource.create(0));
    private final CampaignChart chart = new CampaignChart();
    private final CampaignNews news = new CampaignNews();
    private final Set<Integer> checked = new LinkedHashSet<>();
    private int selected = -1, origin = -1, scroll;
    private int hovered = -1;
    private long hoverSince, selectedSince;
    private Button dive, close;
    private boolean panning, pending;

    public CampaignMapScreen() { super(tr("title"), WIDTH, HEIGHT); }

    public static void openFromNpc() {
        if (!CampaignClient.available()) return;
        Minecraft.getInstance().setScreen(new CampaignMapScreen());
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("campaign.barotrauma." + key, args);
    }

    private static Component typeName(MapNode node) {
        return CampaignLocalText.localized("locationname." + node.locationType(), tr("type." + node.locationType()));
    }

    private static Component nodeName(MapNode node) {
        return CampaignLocalText.name(node);
    }

    @Override protected void init() {
        super.init();
        if (!CampaignClient.available() || CampaignClient.state().node(CampaignClient.state().current()) == null) {
            onClose();
            return;
        }
        onCampaignUpdate();
        dive = addRenderableWidget(PanelStyle.button(tr("chart.depart"), button -> depart())
                .bounds(CARD_X + CARD_W - 79, BODY_BOTTOM + 6, 70, 18));
        close = addRenderableWidget(PanelStyle.button(tr("close"), button -> onClose())
                .bounds(WIDTH - 34, 10, 24, 13));
        close.setMessage(Component.literal("×"));
        close.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("close")));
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
                && state.open(origin, selected) && checked.size() <= CampaignMission.DEFAULT_SELECTION_LIMIT;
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
        drawInstrument(g, now);
        g.disableScissor();

        drawReadouts(g, now);
        enableDesignScissor(g, CampaignChart.LEFT, CampaignNews.TOP, CampaignChart.RIGHT, CampaignChart.BOTTOM);
        news.draw(g, font, now);
        g.disableScissor();
        if (selected >= 0) drawSelection(g, state);
        if (!chartInput) return;
        CampaignChart.Marker marker = chart.markerAt(mx, my);
        if (marker != null && hover == null) {
            drawTooltip(g, (int) marker.point().x(), (int) marker.point().y(), markerText(marker));
        } else if (hover != null && now - hoverSince >= 500) {
            drawStationTooltip(g, hover);
        }
    }

    private void drawReadouts(GuiGraphics g, long now) {
        int color = 0xFF7BA597;
        g.drawString(font, String.format(java.util.Locale.ROOT, "LAT %.2f   LON %.2f",
                chart.centerY() / 100, chart.centerX() / 100), 15, 13, color, false);
        double t = (now % 25_600_000L) / 100_000.0;
        double jitter = java.util.concurrent.ThreadLocalRandom.current().nextDouble(-0.02, 0.02);
        double flux = ((FLUX_NOISE.noise(t, t * 0.5, t * 0.2) + 1) * 0.5 + jitter) * 500;
        String readout = String.format(java.util.Locale.ROOT, "JOVIAN FLUX %.2f", flux);
        g.drawString(font, readout, WIDTH - 39 - font.width(readout), 13, color, false);
        int left = WIDTH / 2 - 44;
        g.fill(left, 12, left + 88, 17, 0xAA071316);
        g.renderOutline(left, 12, 88, 5, 0x80617C70);
        int marker = left + 1 + (int) (chart.horizontalProgress() * 84);
        g.fill(marker, 13, marker + 2, 16, color);
    }

    private void drawInstrument(GuiGraphics g, long now) {
        int left = CampaignChart.LEFT + 7, top = CampaignNews.TOP - 23;
        int frame = (int) (now / 200 % 12);
        g.fill(left, top, left + 46, top + 19, 0xB00B181B);
        g.renderOutline(left, top, 46, 19, 0x80617C70);
        g.fill(left + 3, top + 13, left + 43, top + 14, 0x70617C70);
        for (int sample = 0; sample < 13; sample++) {
            int height = 2 + (int) Math.abs(Math.sin((sample + frame) * 0.64) * 9);
            int x = left + 4 + sample * 3;
            g.fill(x, top + 12 - height, x + 1, top + 12,
                    sample == frame ? 0xFFDCCA92 : 0xFF70938A);
        }
    }

    private boolean isChartInput(double x, double y) {
        return y < CampaignNews.TOP && chart.contains(x, y) && !overCard(x, y)
                && (close == null || !close.isMouseOver(x, y));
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
        drawPortrait(g, target, x);
        var edge = state.map() == null ? null : state.map().edge(origin, selected);
        CampaignFaction faction = CampaignFaction.fromId(target.faction());
        int y = CARD_Y + 39;
        if (faction != null) {
            drawRouteField(g, "faction_label", CampaignReputationScreen.factionName(faction), x, y, MINT);
            y += 12;
        }
        MapNode start = state.node(origin);
        String biome = start.zone() > target.zone() ? start.biome() : target.biome();
        drawRouteField(g, "biome_label", tr("biome." + biome), x, y, PALE);
        y += 12;
        if (edge != null) {
            drawRouteField(g, "difficulty_label", Component.literal((int) edge.difficulty() + "%"), x, y, PALE);
            y += 13;
            var survey = edge.survey();
            if (survey != null && survey.beacon()) {
                g.drawString(font, tr("chart.beacon_label"), x + 4, y, PanelStyle.AMBER, false);
            } else if (survey != null && survey.hunting()) {
                g.drawString(font, tr("chart.hunting_label"), x + 4, y, PanelStyle.AMBER, false);
            }
        }
        g.drawString(font, tr("chart.missions_count", checked.size(), CampaignMission.DEFAULT_SELECTION_LIMIT),
                x, BODY_BOTTOM + 11, PALE, false);
        PanelStyle.well(g, x, BODY_TOP - 4, CARD_W - 18, BODY_BOTTOM - BODY_TOP + 4);
        enableDesignScissor(g, CARD_X + 3, BODY_TOP, CARD_X + CARD_W - 3, BODY_BOTTOM);
        if (!state.open(origin, selected)) {
            wrapped(g, tr("route_unavailable"), x, BODY_TOP + 2, CARD_W - 18, PALE);
        } else {
            List<MissionRow> rows = missionRows();
            if (rows.isEmpty()) g.drawString(font, tr("chart.no_missions"), x + 5, BODY_TOP + 2, PALE, false);
            for (MissionRow row : rows) {
                int rowY = row.y() - scroll;
                g.renderOutline(x, rowY, 9, 9, MINT);
                if (checked.contains(row.mission().id)) g.fill(x + 2, rowY + 2, x + 7, rowY + 7, MINT);
                int next = wrapped(g, row.title(), x + 14, rowY, CARD_W - 61, PALE);
                for (int level = 0; level < row.difficulty(); level++) {
                    int left = x + CARD_W - 33 + level * 5;
                    g.fill(left, rowY + 2, left + 3, rowY + 7, PanelStyle.AMBER);
                }
                next = wrapped(g, row.payout(), x + 14, next, CARD_W - 32, PALE);
                for (Component reward : row.reputation()) {
                    next = wrapped(g, reward, x + 14, next, CARD_W - 32, MINT);
                }
                if (!row.description().getString().isBlank()) {
                    wrapped(g, row.description(), x + 14, next, CARD_W - 32, PanelStyle.DIM);
                }
            }
        }
        g.disableScissor();
    }

    private void drawRouteField(GuiGraphics g, String label, Component value, int x, int y, int color) {
        g.drawString(font, tr("chart." + label), x + 4, y, PALE, false);
        g.drawString(font, value, x + CARD_W - 22 - font.width(value), y, color, false);
    }

    private void drawPortrait(GuiGraphics g, MapNode node, int x) {
        int tile = switch (node.locationType()) {
            case "military" -> 1;
            case "mine" -> 2;
            case "research" -> 3;
            case "city", "uusi-turcu", "newiapetus" -> 4;
            case "none", "endlocation" -> 5;
            default -> 0;
        };
        int y = CARD_Y + 34;
        int width = CARD_W - 18;
        g.blit(PORTRAITS, x, y, width, 80, tile % 3 * 256, tile / 3 * 128 + 5,
                256, 116, 768, 256);
        g.fillGradient(x, y, x + width, y + 80, 0xC10A1619, 0x90121A1C);
    }

    private record MissionRow(Mission mission, Component title, int difficulty, Component payout,
                              List<Component> reputation, Component description, int y, int height) {}

    private List<MissionRow> missionRows() {
        List<MissionRow> rows = new ArrayList<>();
        int y = BODY_TOP + 3;
        MapNode source = CampaignClient.state().node(origin);
        for (Mission mission : available()) {
            Component title = Component.literal(missionName(mission));
            Component payout = Component.literal(missionReward(mission));
            List<Component> reputation = new ArrayList<>();
            MissionSpec spec = MissionCatalog.offer(mission.id);
            int difficulty = spec == null ? 0 : Mth.clamp(spec.difficulty(), 0, 4);
            Component description = missionDescription(spec, mission, source, CampaignClient.state().node(selected));
            if (spec != null && spec.reputation() != null) {
                var reward = spec.reputation();
                var faction = reward.resolve(source.faction());
                if (faction != null) {
                    if (reward.amount() != 0) reputation.add(reputationReward(faction, reward.amount()));
                    if (reward.opposing() != 0) reputation.add(reputationReward(faction.opposing(), reward.opposing()));
                }
            }
            int lines = font.split(title, CARD_W - 61).size() + font.split(payout, CARD_W - 32).size();
            for (Component line : reputation) lines += font.split(line, CARD_W - 32).size();
            if (!description.getString().isBlank()) lines += font.split(description, CARD_W - 32).size();
            int height = lines * 10 + 6;
            rows.add(new MissionRow(mission, title, difficulty, payout, reputation, description, y, height));
            y += height;
        }
        return rows;
    }

    private static Component missionDescription(MissionSpec spec, Mission mission, MapNode source, MapNode target) {
        if (spec == null || spec.text().isBlank() || source == null || target == null) return Component.empty();
        String description = CampaignLocalText.localized("missiondescription." + spec.text(), Component.empty()).getString();
        // Some templates promise a total payout. A cargo contract only knows that total once loaded.
        if (description.contains("[reward]") && CargoManifest.forMission(spec.id()) != null
                && mission.cargoTotal() == 0) return Component.empty();
        description = description.replace("[location1]", nodeName(source).getString())
                .replace("[location2]", nodeName(target).getString())
                .replace("[reward]", Integer.toString(mission.isCargo() ? mission.cargoPayout() : mission.reward))
                .replace("[amount]", Integer.toString(mission.mineralCount()))
                .replace("\\n", "\n");
        return description.indexOf('[') < 0 ? Component.literal(description) : Component.empty();
    }

    private static Component reputationReward(CampaignFaction faction, int amount) {
        return CampaignReputationScreen.text("reward", amount > 0 ? "+" + amount : Integer.toString(amount),
                CampaignReputationScreen.factionName(faction));
    }

    private List<Component> markerText(CampaignChart.Marker marker) {
        return switch (marker.type()) {
            case FACTION -> List.of(tr("chart.faction." + CampaignClient.state().node(marker.target()).faction()));
            case BEACON -> List.of(tr(switch (marker.detail()) {
                case 1 -> "chart.beacon_active";
                case 2 -> "chart.beacon_survey";
                default -> "chart.beacon_inactive";
            }));
            case HUNTING -> List.of(tr("chart.hunting_survey"));
            case PRESSURE -> List.of(tr(marker.detail() == 2 ? "chart.pressure_high" : "chart.pressure_low",
                    CampaignClient.state().crushDepth()));
            case LOCK -> {
                var state = CampaignClient.state();
                var faction = com.opamb.barotrauma.campaign.CampaignBorder.faction(state.node(marker.target()));
                if (faction == null) yield List.of(tr("chart.locked_title"), tr("chart.locked_info"));
                yield List.of(tr("chart.locked_title"), tr("chart.locked_info"),
                        tr("chart.border_reputation", tr("chart.faction." + faction.id()),
                                com.opamb.barotrauma.campaign.CampaignBorder.REQUIRED_REPUTATION, state.reputation(faction)));
            }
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
        int width = 144;
        Component heading = nodeName(node);
        Component description = stationDescription(node);
        CampaignFaction faction = CampaignFaction.fromId(node.faction());
        var services = node.services().stream().map(service -> tr("service." + service)).toList();
        int serviceRows = services.stream().mapToInt(service -> font.split(service, width - 12).size()).sum();
        int height = 34 + (font.split(description, width - 24).size() + serviceRows) * 10
                + (faction == null ? 0 : 34);
        CampaignChart.Point p = chart.position(node);
        int x = (int) p.x() + 13;
        if (x + width > (selected >= 0 ? CARD_X : CampaignChart.RIGHT)) x = (int) p.x() - width - 13;
        x = Mth.clamp(x, CampaignChart.LEFT + 3, CampaignChart.RIGHT - width - 3);
        int y = Mth.clamp((int) p.y() + 11, 13, CampaignNews.TOP - height - 2);
        g.pose().pushPose();
        g.pose().translate(0, 0, 25);
        PanelStyle.well(g, x, y, width, height);
        g.drawString(font, font.plainSubstrByWidth(heading.getString(), width - 12),
                x + 6, y + 6, MINT, false);
        g.drawString(font, typeName(node), x + 6, y + 17, PALE, false);
        int introY = y + 29;
        if (!description.getString().isEmpty()) {
            CampaignChart.drawStation(g, node.locationType(), x + 10, introY + 4, 4, PALE);
            introY = wrapped(g, description, x + 19, introY, width - 24, PALE);
        }
        if (faction != null) {
            int value = CampaignClient.state().reputation(faction);
            Component label = CampaignReputationScreen.text("station",
                    CampaignReputationScreen.factionName(faction));
            CampaignReputationScreen.drawBadge(g, font, faction, x + width - 19, introY + 1);
            g.drawString(font, label, x + 6, introY + 4, MINT, false);
            CampaignReputationScreen.drawGauge(g, font, value, x + 6, introY + 19, 70);
            g.drawString(font, CampaignReputationScreen.formatted(value), x + 81, introY + 18, PALE, false);
        }
        if (faction != null) introY += 33;
        for (Component service : services) {
            introY = wrapped(g, service, x + 6, introY, width - 12, PALE);
        }
        g.pose().popPose();
    }

    private static Component stationDescription(MapNode node) {
        String key = "description." + node.locationType();
        Component fallback = I18n.exists("campaign.barotrauma." + key) ? tr(key) : Component.empty();
        return CampaignLocalText.localized("locationdescription." + node.locationType(), fallback);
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
        if (button == 1) { onClose(); return true; }
        if (button == 0 && overCard(x, y) && y >= BODY_TOP && y < BODY_BOTTOM && canDive()) {
            for (MissionRow row : missionRows()) {
                if (y + scroll >= row.y() && y + scroll < row.y() + row.height()) {
                    if (!checked.remove(row.mission().id) && checked.size() < CampaignMission.DEFAULT_SELECTION_LIMIT) {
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
        if (key == GLFW.GLFW_KEY_TAB) {
            minecraft.setScreen(new CampaignReputationScreen(this));
            return true;
        }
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
