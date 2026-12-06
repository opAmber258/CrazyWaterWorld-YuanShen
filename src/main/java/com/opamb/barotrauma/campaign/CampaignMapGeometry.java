package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.level.CampaignRandom;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 原作战役图的站点几何。输出待分配地点类型、关口和航段预设的候选线段。 */
public final class CampaignMapGeometry {
    public static final int WIDTH = 8000;
    public static final int HEIGHT = 800;
    public static final int ZONES = 6;
    private static final int ZONE_WIDTH = WIDTH / ZONES;
    private static final int MARGIN = 10;
    private static final double EPSILON = 1e-8;

    private CampaignMapGeometry() {}

    public record Point(float x, float y) {
        public int zone() {
            return Math.max(1, Math.min(ZONES, (int) Math.floor(x / ZONE_WIDTH) + 1));
        }
    }

    public record Segment(Point first, Point second) {
        public float midpointX() {
            return (first.x + second.x) * 0.5F;
        }
    }

    private record Vertex(double x, double y, double eventY) {}

    private record Candidate(Segment edge, Vertex finished, double approachSlope) {}

    public static List<Segment> candidates(String mapSeed) {
        return candidates(new CampaignRandom(mapSeed));
    }

    static List<Segment> candidates(CampaignRandom random) {
        List<Point> sites = sites(random);
        List<Candidate> edges = new ArrayList<>();
        for (int i = 0; i < sites.size(); i++) {
            for (int j = i + 1; j < sites.size(); j++) {
                Candidate candidate = edgeBetween(i, j, sites);
                if (candidate == null) continue;
                Segment edge = candidate.edge;
                if (!edge.first.equals(edge.second)) {
                    edges.add(candidate);
                }
            }
        }
        edges.sort(Comparator.comparingDouble((Candidate edge) -> edge.finished.eventY)
                .thenComparingDouble(edge -> edge.finished.x)
                .thenComparing(Comparator.comparingDouble(Candidate::approachSlope).reversed()));
        return edges.stream().map(Candidate::edge).toList();
    }

    static List<Point> sites(String mapSeed) {
        return sites(new CampaignRandom(mapSeed));
    }

    private static List<Point> sites(CampaignRandom random) {
        List<Point> sites = new ArrayList<>();
        for (int x = 10; x < WIDTH - 10; x += 300) {
            for (int y = 10; y < HEIGHT - 10; y += 150) {
                sites.add(new Point(x + 200 * (float) (random.nextDouble() - 0.5),
                        y + 10 * (float) (random.nextDouble() - 0.5)));
            }
        }
        for (int zone = 1; zone <= ZONES; zone++) {
            for (int y = 10; y < HEIGHT - 10; y += 300) {
                sites.add(new Point(zone * ZONE_WIDTH, y));
            }
        }
        return List.copyOf(sites);
    }

    /** 沿两点的中垂线裁剪 Voronoi 公共边。两端落在地图边沿的边由调用方裁掉。 */
    private static Candidate edgeBetween(int firstIndex, int secondIndex, List<Point> sites) {
        Point first = sites.get(firstIndex), second = sites.get(secondIndex);
        double dx = (double) second.x - first.x;
        double dy = (double) second.y - first.y;
        double lengthSquared = dx * dx + dy * dy;
        if (lengthSquared < 0.25) {
            return null;
        }
        double mx = ((double) first.x + second.x) / 2;
        double my = ((double) first.y + second.y) / 2;
        double lower = Double.NEGATIVE_INFINITY;
        double upper = Double.POSITIVE_INFINITY;
        int lowerSite = -1, upperSite = -1;
        for (int i = 0; i < sites.size(); i++) {
            if (i == firstIndex || i == secondIndex) continue;
            Point other = sites.get(i);
            double ox = (double) other.x - mx;
            double oy = (double) other.y - my;
            double limit = (ox * ox + oy * oy - lengthSquared / 4) / 2;
            double coefficient = -dy * ox + dx * oy;
            if (Math.abs(coefficient) < EPSILON) {
                if (limit < 0) {
                    return null;
                }
            } else if (coefficient > 0 && limit / coefficient < upper) {
                upper = limit / coefficient;
                upperSite = i;
            } else if (coefficient < 0 && limit / coefficient > lower) {
                lower = limit / coefficient;
                lowerSite = i;
            }
            if (upper - lower < EPSILON) {
                return null;
            }
        }
        if (lowerSite < 0 || upperSite < 0) return null;
        Point low = new Point((float) (mx - dy * lower), (float) (my + dx * lower));
        Point high = new Point((float) (mx - dy * upper), (float) (my + dx * upper));
        if (!insideMargin(low) || !insideMargin(high)) return null;
        boolean forward = Math.abs(dx) >= Math.abs(dy) ? low.y <= high.y : low.x <= high.x;
        Segment edge = forward ? new Segment(low, high) : new Segment(high, low);

        Vertex a = vertex(firstIndex, secondIndex, lowerSite, sites);
        Vertex b = vertex(firstIndex, secondIndex, upperSite, sites);
        Vertex end = a.eventY > b.eventY || a.eventY == b.eventY && a.x > b.x ? a : b;
        // 原作扫线在两端都封闭时输出边。两条边同一时刻封闭时先处理左半边。
        double da = 1 / (first.y - end.eventY), db = 1 / (second.y - end.eventY);
        double slope = (end.eventY - end.y) * (da - db)
                / ((end.x - first.x) * da - (end.x - second.x) * db);
        return new Candidate(edge, end, slope);
    }

    private static Vertex vertex(int i, int j, int k, List<Point> sites) {
        int[] order = {i, j, k};
        java.util.Arrays.sort(order);
        Point a = sites.get(order[0]), b = sites.get(order[1]), c = sites.get(order[2]);
        double bx = (double) b.x - a.x, by = (double) b.y - a.y;
        double cx = (double) c.x - a.x, cy = (double) c.y - a.y;
        double bb = bx * bx + by * by, cc = cx * cx + cy * cy;
        double cross = 2 * (bx * cy - by * cx);
        double x = (bb * cy - cc * by) / cross;
        double y = (bx * cc - cx * bb) / cross;
        return new Vertex(a.x + x, a.y + y, a.y + y + Math.sqrt(x * x + y * y));
    }

    private static boolean insideMargin(Point point) {
        return point.x >= MARGIN && point.x <= WIDTH - MARGIN
                && point.y >= MARGIN && point.y <= HEIGHT - MARGIN;
    }
}
