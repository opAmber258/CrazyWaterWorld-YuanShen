package com.opamb.barotrauma.client;

import com.mojang.math.Axis;
import com.opamb.barotrauma.campaign.CampaignMap;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.network.CampaignStatePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** The viewport owns the common projection for drawing, panning, and hit-testing. */
final class CampaignChart {
    static final int LEFT = 8, TOP = 8, RIGHT = 552, BOTTOM = 312;
    private static final double BASE_SCALE = 0.36;
    private static final int TILE = 512;
    private static final int MINT = 0xFF80CEAF;
    private static final int LOCKED = 0xFFCC7676;
    private static final int INK = 0xFF0C191D;
    private static final ResourceLocation TERRAIN =
            new ResourceLocation("barotrauma", "textures/gui/campaign_relief.png");

    private final Map<Long, List<Point>> paths = new HashMap<>();
    private final Set<Long> revealed = new HashSet<>();
    private final List<Marker> markers = new ArrayList<>();
    private double centerX, centerY, zoom = 1;
    private double mouseX, mouseY;
    private CampaignStatePacket state;

    record Point(double x, double y) {
        double distance(double mx, double my) { return Math.hypot(x - mx, y - my); }
        Point toward(Point other, double amount) {
            return new Point(Mth.lerp(amount, x, other.x), Mth.lerp(amount, y, other.y));
        }
    }

    enum Mark { SUBMARINE, LOCK, MISSION, FACTION, BEACON, HUNTING, PRESSURE }
    record Marker(Mark type, Point point, int target, double radius, int detail) {
        Marker(Mark type, Point point, int target, double radius) {
            this(type, point, target, radius, 0);
        }
    }

    void sync(CampaignStatePacket state, boolean recenter) {
        if (this.state == null || this.state.map() != state.map()) paths.clear();
        this.state = state;
        revealed.clear();
        for (int id : state.visited()) {
            MapNode node = state.node(id);
            reveal(node);
            for (int neighbor : node.neighbors()) reveal(state.node(neighbor));
        }
        MapNode current = state.node(state.current());
        if (current != null) {
            reveal(current);
            for (int neighbor : current.neighbors()) reveal(state.node(neighbor));
            if (recenter) {
                centerX = current.mapX();
                centerY = current.mapY();
                clamp();
            }
        }
    }

    private void reveal(MapNode node) {
        if (node == null) return;
        for (int x = tile(node.mapX() - TILE / 4); x <= tile(node.mapX() + TILE / 4); x++) {
            for (int y = tile(node.mapY() - TILE / 4); y <= tile(node.mapY() + TILE / 4); y++) {
                if (insideWorld(x, y)) revealed.add(tileKey(x, y));
            }
        }
    }

    private static long tileKey(int x, int y) { return ((long) x << 32) | (y & 0xFFFFFFFFL); }
    private static int tile(double value) { return (int) Math.floor(value / TILE); }
    private static boolean insideWorld(int x, int y) { return x >= 0 && x < 16 && y >= 0 && y < 2; }
    private boolean discoveredTile(int x, int y) {
        return insideWorld(x, y) && (state.map() == null || revealed.contains(tileKey(x, y)));
    }

    private boolean visible(MapNode node) {
        return state.visited().contains(node.id()) || node.id() == state.current()
                || discoveredTile(tile(node.mapX()), tile(node.mapY()));
    }

    private double scale() { return BASE_SCALE * zoom; }
    private int worldWidth() { return state.map() == null ? CampaignMap.VIEW_WIDTH : CampaignMap.MAP_WIDTH; }
    double horizontalProgress() {
        double halfWidth = (RIGHT - LEFT) / (2 * scale());
        double minimum = halfWidth - 2 * halfWidth * 0.05;
        double maximum = worldWidth() - minimum;
        return maximum > minimum ? Mth.clamp((centerX - minimum) / (maximum - minimum), 0, 1) : 0;
    }

    private void clamp() {
        double margin = (RIGHT - LEFT) * 0.05 / scale();
        double halfWidth = (RIGHT - LEFT) / (2 * scale());
        double halfHeight = (BOTTOM - TOP) / (2 * scale());
        centerX = clampAxis(centerX, worldWidth(), halfWidth, margin);
        centerY = clampAxis(centerY, CampaignMap.MAP_HEIGHT, halfHeight, margin);
    }

    private static double clampAxis(double value, double extent, double half, double margin) {
        double min = half - margin, max = extent - half + margin;
        return min > max ? extent / 2 : Mth.clamp(value, min, max);
    }

    boolean contains(double x, double y) { return x >= LEFT && x < RIGHT && y >= TOP && y < BOTTOM; }
    private int x(double worldX) { return (int) Math.round((LEFT + RIGHT) / 2.0 + (worldX - centerX) * scale()); }
    private int y(double worldY) { return (int) Math.round((TOP + BOTTOM) / 2.0 + (worldY - centerY) * scale()); }
    Point position(MapNode node) { return new Point(x(node.mapX()), y(node.mapY())); }

    double centerX() { return centerX; }
    double centerY() { return centerY; }

    void pan(double dx, double dy) {
        centerX -= dx / scale();
        centerY -= dy / scale();
        clamp();
    }

    void zoom(double delta) {
        zoom = Mth.clamp(zoom + delta * 0.12, 1, 1.4);
        clamp();
    }

    MapNode nodeAt(double mx, double my) {
        if (!contains(mx, my)) return null;
        MapNode closest = null;
        double best = Double.MAX_VALUE;
        for (MapNode node : state.nodes()) {
            if (!visible(node)) continue;
            Point p = position(node);
            double distance = p.distance(mx, my);
            if (contains(p.x, p.y) && distance <= Math.max(5, nodeRadius(node, false) + 1)
                    && distance < best) {
                best = distance;
                closest = node;
            }
        }
        return closest;
    }

    Marker markerAt(double mx, double my) {
        if (!contains(mx, my)) return null;
        Marker closest = null;
        double best = Double.MAX_VALUE;
        for (Marker marker : markers) {
            double distance = marker.point.distance(mx, my);
            if (distance <= marker.radius + 1 && distance < best) {
                closest = marker;
                best = distance;
            }
        }
        return closest;
    }

    void draw(GuiGraphics g, int selected, int highlighted, double selectionProgress,
              double mouseX, double mouseY, boolean debug) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        markers.clear();
        drawTiles(g);
        for (MapNode node : state.nodes()) {
            boolean visible = visible(node);
            for (int id : node.neighbors()) {
                if (node.id() >= id) continue;
                MapNode other = state.node(id);
                if (visible || visible(other)) drawRoute(g, node, other, selected, highlighted, selectionProgress);
            }
        }
        for (MapNode node : state.nodes()) {
            Point p = position(node);
            if (!visible(node) || !contains(p.x, p.y)) continue;
            boolean current = node.id() == state.current();
            boolean adjacent = state.connects(state.current(), node.id());
            int color = state.visited().contains(node.id()) || current ? MINT : 0xFFE2E8DC;
            if (!current && !adjacent) color = tint(color, 0.54);
            int radius = nodeRadius(node, node.id() == highlighted);
            int px = (int) p.x, py = (int) p.y;
            if (node.id() == selected) reticle(g, px, py, radius + 7, MINT);
            drawStation(g, node.locationType(), px, py, radius, color);
            if (!node.faction().equals("none")) {
                int factionColor = node.faction().equals("coalition") ? 0xFF65BDD1 : 0xFFE2A65F;
                drawMarker(g, new Marker(Mark.FACTION, new Point(px - radius - 4, py + radius + 3),
                        node.id(), 4 * zoom), factionColor);
            }
            if (!current && adjacent && state.open(state.current(), node.id())
                    && !ClientMissionCache.grantedFor(node.id()).isEmpty()) {
                drawMarker(g, new Marker(Mark.MISSION,
                        new Point(px, py - radius - 7), node.id(), 5), MINT);
            }
            if (current) {
                Point ship = new Point(px, py + 35 * scale());
                if (state.phase() == RoundPhase.DIVING && state.node(state.destination()) != null) {
                    Point end = position(state.node(state.destination()));
                    double distance = p.distance(end.x, end.y);
                    if (distance > 0) ship = p.toward(end, Math.min(100 * scale() / distance, 0.2));
                }
                drawMarker(g, new Marker(Mark.SUBMARINE, ship, node.id(), 7 * zoom), MINT);
                if (state.node(selected) != null) {
                    Point target = position(state.node(selected));
                    double bearing = Math.atan2(target.y - ship.y, target.x - ship.x);
                    rotatedBar(g, ship, bearing, 15, 1, MINT);
                }
            }
            if (debug) {
                var font = net.minecraft.client.Minecraft.getInstance().font;
                g.drawString(font, "#" + node.id(), px + radius + 2, py - 4, color, false);
            }
        }
    }

    private void drawTiles(GuiGraphics g) {
        int minX = tile(centerX + (LEFT - (LEFT + RIGHT) / 2.0) / scale());
        int minY = tile(centerY + (TOP - (TOP + BOTTOM) / 2.0) / scale());
        int maxX = tile(centerX + (RIGHT - (LEFT + RIGHT) / 2.0) / scale());
        int maxY = tile(centerY + (BOTTOM - (TOP + BOTTOM) / 2.0) / scale());
        for (int ix = minX; ix <= maxX; ix++) {
            for (int iy = minY; iy <= maxY; iy++) {
                int left = x(ix * TILE), top = y(iy * TILE);
                int right = x((ix + 1) * TILE), bottom = y((iy + 1) * TILE);
                int variant = Math.floorMod(ix + iy * 2, 3);
                g.blit(TERRAIN, left, top, right - left, bottom - top,
                        variant * 256, 0, 256, 256, 768, 256);
                int zone = Math.min(5, Math.max(0, ix * TILE / (CampaignMap.MAP_WIDTH / 6)));
                int tint = switch (zone) {
                    case 1 -> 0x351E4565;
                    case 2 -> 0x4821364B;
                    case 3 -> 0x38152D63;
                    case 4 -> 0x475A331B;
                    case 5 -> 0x493D2561;
                    default -> 0;
                };
                if (tint != 0) g.fill(left, top, right, bottom, tint);
                if (!discoveredTile(ix, iy)) g.fill(left, top, right, bottom, 0x89101622);
                g.fill(left, top, left + 1, bottom, 0x604C656A);
                g.fill(left, top, right, top + 1, 0x604C656A);
                for (int division = 1; division < 4; division++) {
                    int gx = x(ix * TILE + division * TILE / 4);
                    int gy = y(iy * TILE + division * TILE / 4);
                    g.fill(gx, top, gx + 1, bottom, 0x2A648387);
                    g.fill(left, gy, right, gy + 1, 0x2A648387);
                }
            }
        }
    }

    private void drawRoute(GuiGraphics g, MapNode a, MapNode b, int selected, int highlighted,
                           double selectionProgress) {
        long key = CampaignMap.edgeKey(a.id(), b.id());
        List<Point> route = paths.computeIfAbsent(key, ignored -> makePath(a, b, key));
        boolean passed = state.hasPassed(a.id(), b.id());
        boolean fromA = a.id() == state.current(), fromB = b.id() == state.current();
        boolean selectedEdge = fromA && b.id() == selected || fromB && a.id() == selected;
        boolean hoverEdge = fromA && b.id() == highlighted || fromB && a.id() == highlighted;
        boolean activeEdge = state.phase() == RoundPhase.DIVING
                && (fromA && b.id() == state.destination() || fromB && a.id() == state.destination());
        boolean visibleA = visible(a), visibleB = visible(b);
        int start = route.size() > 3 ? 1 : 0;
        int end = route.size() - 1 - start;
        for (int i = start; i < end; i++) {
            Point p = project(route.get(i)), q = project(route.get(i + 1));
            if (Math.max(p.x, q.x) < LEFT || Math.min(p.x, q.x) >= RIGHT
                    || Math.max(p.y, q.y) < TOP || Math.min(p.y, q.y) >= BOTTOM) continue;
            double t = (i - start + 0.5) / (end - start);
            boolean bright = activeEdge || hoverEdge
                    || selectedEdge && (fromA ? t : 1 - t) <= selectionProgress;
            double fade = state.visited().contains(a.id()) || state.visited().contains(b.id()) ? 1
                    : !visibleA ? t : !visibleB ? 1 - t : 1;
            int color = alpha(bright ? 0xDDC0ECDD : passed ? 0xB280CEAF : 0x897D8D8F, fade);
            int thickness = bright ? 3 : 2;
            drawDash(g, p, q, thickness, color, passed || activeEdge);
        }
        if (state.map() == null) return;
        var edge = state.map().edge(a.id(), b.id());
        Point middle = project(route.get(start)).toward(project(route.get(end)), 0.5);
        int warning = edge.survey().pressureWarning(state.crushDepth());
        List<Mark> marks = new ArrayList<>(3);
        if (edge.survey().beacon()) marks.add(Mark.BEACON);
        if (edge.locked()) marks.add(Mark.LOCK);
        if (edge.survey().hunting()) marks.add(Mark.HUNTING);
        if (warning > 0) marks.add(Mark.PRESSURE);
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            Point point = new Point(middle.x + (i - (marks.size() - 1) / 2.0) * 13 * zoom, middle.y);
            int color = switch (mark) {
                case LOCK, HUNTING -> LOCKED;
                case BEACON -> edge.beaconActive() ? MINT : 0xFFE2C571;
                default -> warning == 2 ? LOCKED : 0xFFE2C571;
            };
            int detail = switch (mark) {
                case PRESSURE -> warning;
                case BEACON -> edge.beaconActive() ? 1 : com.opamb.barotrauma.world.BeaconStation.supports(edge) ? 0 : 2;
                default -> 0;
            };
            int target = mark == Mark.LOCK ? (a.mapX() <= b.mapX() ? a.id() : b.id()) : -1;
            drawMarker(g, new Marker(mark, point, target, 5 * zoom, detail), color);
        }
    }

    private Point project(Point point) { return new Point(x(point.x), y(point.y)); }

    /** Stable midpoint displacement keeps the same outline in both travel directions. */
    private static List<Point> makePath(MapNode a, MapNode b, long key) {
        Point start = new Point(a.mapX(), a.mapY()), end = new Point(b.mapX(), b.mapY());
        double length = start.distance(end.x, end.y);
        int iterations = Math.min((int) Math.sqrt(length * 0.07), 5);
        List<Point> result = new ArrayList<>();
        result.add(start);
        split(result, start, end, iterations, length * 0.1, new Random(key));
        return List.copyOf(result);
    }

    private static void split(List<Point> points, Point a, Point b, int remaining,
                              double displacement, Random random) {
        double length = a.distance(b.x, b.y);
        if (remaining <= 0 || length < 1) {
            points.add(b);
            return;
        }
        Point middle = a.toward(b, 0.5);
        double offset = (random.nextDouble() * 2 - 1) * displacement / length;
        Point displaced = new Point(middle.x + (b.y - a.y) * offset, middle.y - (b.x - a.x) * offset);
        split(points, a, displaced, remaining - 1, displacement / 2, random);
        split(points, displaced, b, remaining - 1, displacement / 2, random);
    }

    private static void drawDash(GuiGraphics g, Point start, Point end, int thickness, int color, boolean filled) {
        int length = (int) Math.round(start.distance(end.x, end.y)) - 2;
        if (length < 2) return;
        g.pose().pushPose();
        g.pose().translate(start.x, start.y, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(end.y - start.y, end.x - start.x)));
        int half = thickness / 2;
        if (filled || length < 4) g.fill(1, -half, length + 1, half, color);
        else g.renderOutline(1, -half, length, thickness + 1, color);
        g.pose().popPose();
    }

    private int nodeRadius(MapNode node, boolean hovered) {
        double base = node.locationType().equals("none") ? 5 : 7;
        if (node.id() == state.current()) base *= 1.2;
        if (hovered) base *= 1.2;
        return (int) Math.round(base * zoom);
    }

    static void drawStation(GuiGraphics g, String type, int x, int y, int r, int color) {
        switch (type) {
            case "none" -> {
                ring(g, x, y, r, color);
                g.fill(x - 1, y - 1, x + 2, y + 2, color);
            }
            case "mine" -> {
                diamond(g, x, y - r + 2, 3, color);
                rotatedBar(g, new Point(x - r + 1, y + r - 1), -Math.PI / 3, 2 * r, 2, color);
                rotatedBar(g, new Point(x + r - 1, y + r - 1), -Math.PI * 2 / 3, 2 * r, 2, color);
                g.fill(x - r + 2, y + 1, x + r - 1, y + 3, color);
            }
            case "research" -> {
                diamond(g, x, y - 2, r - 1, color);
                diamond(g, x, y - 2, r - 4, INK);
                g.fill(x - 1, y + 1, x + 2, y + r + 1, color);
                g.fill(x - 4, y + r, x + 5, y + r + 2, color);
            }
            case "military" -> {
                for (int row = 0; row < r * 2; row++) {
                    int half = Math.max(1, Math.min(r - 1, r * 2 - row));
                    g.fill(x - half, y - r + row, x + half + 1, y - r + row + 1, color);
                }
                g.fill(x - 1, y - r + 2, x + 2, y + 2, INK);
                g.fill(x - 4, y - 2, x + 5, y, INK);
            }
            case "city", "uusi-turcu", "newiapetus", "endlocation" -> {
                g.fill(x - r, y - 2, x + r + 1, y + r, color);
                g.fill(x - r + 1, y - r + 2, x - r + 4, y + 1, color);
                g.fill(x - 2, y - r - 1, x + 3, y + 1, color);
                g.fill(x + r - 3, y - r + 2, x + r, y + 1, color);
                g.fill(x - r + 1, y + 1, x + r, y + 2, INK);
                g.fill(x - 1, y + 3, x + 2, y + r, INK);
            }
            default -> {
                diamond(g, x, y - 1, r, color);
                g.fill(x - r, y - 1, x + r + 1, y + 1, INK);
                g.fill(x - r + 2, y + 2, x - r + 4, y + r + 1, color);
                g.fill(x + r - 3, y + 2, x + r - 1, y + r + 1, color);
                if (type.equals("abandoned")) g.fill(x - 1, y - r + 1, x + 1, y + r, INK);
            }
        }
    }

    private void drawMarker(GuiGraphics g, Marker marker, int color) {
        Point p = marker.point;
        if (!contains(p.x, p.y)) return;
        markers.add(marker);
        if (p.distance(mouseX, mouseY) <= marker.radius + 1) {
            color = net.minecraft.util.FastColor.ARGB32.lerp(0.32f, color, 0xFFFFFFFF);
        }
        int x = (int) p.x, y = (int) p.y, r = (int) marker.radius;
        switch (marker.type) {
            case SUBMARINE -> {
                diamond(g, x, y, r, INK);
                ring(g, x, y, r, color);
                g.fill(x - 4, y, x + 5, y + 2, color);
                g.fill(x - 1, y - 2, x + 2, y, color);
                g.fill(x - 5, y - 1, x - 3, y + 1, color);
            }
            case LOCK -> {
                g.fill(x - r, y - r, x + r + 1, y + r + 1, INK);
                g.renderOutline(x - 3, y - 5, 7, 6, color);
                g.fill(x - 4, y - 1, x + 5, y + 5, color);
                g.fill(x, y + 1, x + 1, y + 4, INK);
            }
            case FACTION -> {
                diamond(g, x, y, r, INK);
                if (state.node(marker.target).faction().equals("coalition")) {
                    g.fill(x - 3, y, x + 4, y + 1, color);
                    g.fill(x, y - 3, x + 1, y + 4, color);
                } else {
                    g.renderOutline(x - 2, y - 2, 5, 4, color);
                    g.fill(x - 1, y + 2, x + 2, y + 4, color);
                }
            }
            case BEACON -> {
                diamond(g, x, y, r, INK);
                g.fill(x - 2, y - 4, x + 3, y - 1, color);
                g.fill(x - 1, y - 1, x + 1, y + 4, color);
                g.fill(x - 3, y + 3, x + 3, y + 4, color);
            }
            case HUNTING, PRESSURE, MISSION -> {
                diamond(g, x, y, r, INK);
                g.fill(x - 1, y - 3, x + 1, y + 1, color);
                g.fill(x - 1, y + 2, x + 1, y + 3, color);
            }
        }
    }

    private static void reticle(GuiGraphics g, int x, int y, int r, int color) {
        for (int side : new int[]{-1, 1}) {
            int left = side < 0 ? x - r : x + r - 4;
            g.fill(left, y - r, left + 5, y - r + 1, color);
            g.fill(left, y + r, left + 5, y + r + 1, color);
            int outer = x + side * r;
            g.fill(outer, y - r, outer + 1, y - r + 5, color);
            g.fill(outer, y + r - 4, outer + 1, y + r + 1, color);
        }
    }

    private static void ring(GuiGraphics g, int x, int y, int r, int color) {
        g.renderOutline(x - r, y - r, 2 * r + 1, 2 * r + 1, color);
        g.fill(x - r, y - r, x - r + 2, y - r + 2, INK);
        g.fill(x + r - 1, y - r, x + r + 1, y - r + 2, INK);
        g.fill(x - r, y + r - 1, x - r + 2, y + r + 1, INK);
        g.fill(x + r - 1, y + r - 1, x + r + 1, y + r + 1, INK);
    }

    private static void diamond(GuiGraphics g, int x, int y, int r, int color) {
        for (int dy = -r; dy <= r; dy++) {
            int span = r - Math.abs(dy);
            g.fill(x - span, y + dy, x + span + 1, y + dy + 1, color);
        }
    }

    private static void rotatedBar(GuiGraphics g, Point point, double angle, int length, int width, int color) {
        g.pose().pushPose();
        g.pose().translate(point.x, point.y, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) angle));
        g.fill(0, 0, length, width, color);
        g.pose().popPose();
    }

    private static int tint(int color, double amount) {
        return (color & 0xFF000000)
                | (int) (((color >> 16) & 255) * amount) << 16
                | (int) (((color >> 8) & 255) * amount) << 8 | (int) ((color & 255) * amount);
    }

    private static int alpha(int color, double amount) {
        return (color & 0xFFFFFF) | (int) ((color >>> 24) * amount) << 24;
    }
}
