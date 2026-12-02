package com.opamb.barotrauma.world;

import com.opamb.barotrauma.campaign.CampaignMap;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.campaign.NodeType;
import com.opamb.barotrauma.campaign.RoundState;
import com.opamb.barotrauma.world.level.LevelSelector;
import com.opamb.barotrauma.world.level.LevelType;
import com.opamb.barotrauma.world.level.TerrainTemplate;
import net.minecraft.core.BlockPos;

import java.util.List;

/** 战役节点和双向连线在深海维度里的独立关卡。旧版正 X 航次留在原位。 */
public final class CampaignLevels {
    private static final int STATION_X = -4096;
    private static final int STATION_SPACING = 1024;
    private static final int ROUTE_X = -32768;
    private static final int ROUTE_SPACING = 4096;
    private static final int REGION_Z = 2048;
    private static final int GENERATED_STATION_X = -8_000_000;
    private static final int GENERATED_ROUTE_X = -131072;
    private static volatile GeneratedCampaignMap serverMap;
    private static volatile GeneratedCampaignMap clientMap;

    public static void setServerMap(GeneratedCampaignMap map) { serverMap = map; }
    public static void setClientMap(GeneratedCampaignMap map) { clientMap = map; }

    private static GeneratedCampaignMap whoseMap() {
        var active = serverMap;
        return active != null ? active : clientMap;
    }
    // 旧存档的负 X 区域已生成。位置以历史槽位为准，和邻接表的遍历顺序解耦。
    private static final List<Connection> CONNECTIONS = List.of(
            legacyConnection(0, 0, 1),
            legacyConnection(1, 1, 2),
            legacyConnection(2, 1, 3),
            legacyConnection(3, 1, 5),
            legacyConnection(4, 1, 6),
            legacyConnection(5, 2, 4),
            legacyConnection(6, 2, 7),
            legacyConnection(7, 2, 9),
            legacyConnection(8, 3, 4),
            legacyConnection(9, 3, 8),
            legacyConnection(10, 3, 10),
            legacyConnection(11, 4, 11),
            legacyConnection(12, 4, 12),
            legacyConnection(13, 5, 7),
            legacyConnection(14, 6, 8),
            legacyConnection(15, 9, 11),
            legacyConnection(16, 10, 12)
    );

    private CampaignLevels() {}

    private static Connection legacyConnection(int index, int first, int second) {
        return new Connection(first, second, index * 4, ROUTE_X - index * ROUTE_SPACING, null);
    }

    static Connection generatedConnection(GeneratedCampaignMap.Edge edge, int index) {
        return new Connection(edge.first(), edge.second(), (32 + index) * 4,
                GENERATED_ROUTE_X - index * ROUTE_SPACING, edge);
    }

    public record Connection(int first, int second, int slot, int x, GeneratedCampaignMap.Edge edge) {
        public MissionInstance.RouteLevel level(long worldSeed) {
            if (edge != null) {
                LevelType type = edge.type();
                long seed = CampaignRandom.seedHash(edge.seed());
                return new MissionInstance.RouteLevel(slot, type, seed, edge.difficulty(),
                        type.params().terrainRouteLengthForWidth(edge.width()), x, TerrainTemplate.forRoute(type, seed), edge.width());
            }
            boolean tutorial = first == CampaignMap.START_NODE && second == 1;
            int difficulty = LevelSelector.difficulty(CampaignMap.node(second).anchor().getY(), 0);
            long seed = LevelSelector.levelSeed(worldSeed, first * 65536 + second);
            LevelType type = LevelSelector.connectionType(tutorial, difficulty, seed);
            return new MissionInstance.RouteLevel(slot, type, seed, difficulty,
                    type.params().terrainRouteLength(), x, TerrainTemplate.forRoute(type, seed));
        }

        public DockingBay.Site endpoint(MissionInstance.RouteLevel level, int node) {
            return node == first ? MissionInstance.startSite(anchor(level), level.startDistance())
                    : new DockingBay.Site(x, 0);
        }
    }

    public static Connection connection(int a, int b) {
        var map = whoseMap();
        if (map != null) {
            for (int i = 0; i < map.edges().size(); i++) {
                var edge = map.edges().get(i);
                if (edge.navigable() && edge.key() == CampaignMap.edgeKey(a, b)) return generatedConnection(edge, i);
            }
        }
        int first = Math.min(a, b);
        int second = Math.max(a, b);
        for (Connection connection : CONNECTIONS) {
            if (connection.first() == first && connection.second() == second) {
                return connection;
            }
        }
        throw new IllegalArgumentException("没有这条航线：" + a + " → " + b);
    }

    public static Connection regionConnection(int x, int z) {
        if (z < -REGION_Z || z >= REGION_Z) {
            return null;
        }
        int index = Math.floorDiv(ROUTE_X - x + ROUTE_SPACING / 2, ROUTE_SPACING);
        if (index >= 0 && index < CONNECTIONS.size()) return CONNECTIONS.get(index);
        var map = whoseMap();
        int generated = Math.floorDiv(GENERATED_ROUTE_X - x + ROUTE_SPACING / 2, ROUTE_SPACING);
        if (map != null && generated >= 0 && generated < map.edges().size()) {
            var edge = map.edges().get(generated);
            if (edge.type().isConnection()) return generatedConnection(edge, generated);
        }
        return null;
    }

    public static MissionInstance.Anchor anchor(MissionInstance.RouteLevel level) {
        return new MissionInstance.Anchor(level.slot(), level.anchorX(),
                MissionInstance.destinationY(level.terrain()), 0);
    }

    public static boolean hasOutpost(int node) {
        var map = whoseMap();
        MapNode location = map != null && (node == 0 || node >= GeneratedCampaignMap.FIRST_NEW_NODE)
                ? map.node(node) : CampaignMap.node(node);
        return location != null && location.type() == NodeType.OUTPOST;
    }

    public static DockingBay.Site station(int node) {
        if (node == CampaignMap.START_NODE) return DockingBay.Site.MAIN;
        int origin = node >= GeneratedCampaignMap.FIRST_NEW_NODE ? GENERATED_STATION_X : STATION_X;
        return new DockingBay.Site(origin - node * STATION_SPACING, 0);
    }

    static DockingBay.Site regionStation(int x, int z) {
        if (z < -256 || z >= 256) {
            return null;
        }
        int node = Math.floorDiv(STATION_X - x + STATION_SPACING / 2, STATION_SPACING);
        if (node > 0 && node < GeneratedCampaignMap.FIRST_NEW_NODE && hasOutpost(node)) return station(node);
        int generated = Math.floorDiv(GENERATED_STATION_X - x + STATION_SPACING / 2, STATION_SPACING);
        return generated >= GeneratedCampaignMap.FIRST_NEW_NODE && hasOutpost(generated) ? station(generated) : null;
    }

    static boolean isStation(DockingBay.Site site) {
        return site.equals(regionStation(site.x(), site.z()));
    }

    public static boolean isEntrance(DockingBay.Site site) {
        return regionConnection(site.x(), site.z()) != null;
    }

    /** 纯坐标识别供客户端使用。泊位实际存在由中层舱口确认。 */
    static DockingBay.Site nearbySite(int x, int z, int radius) {
        DockingBay.Site station = regionStation(x, z);
        if (near(station, x, z, radius)) {
            return station;
        }
        Connection connection = regionConnection(x, z);
        if (connection == null) {
            return null;
        }
        if (hasOutpost(connection.second())) {
            DockingBay.Site end = new DockingBay.Site(connection.x(), 0);
            if (near(end, x, z, radius)) {
                return end;
            }
        }
        if (hasOutpost(connection.first())) {
            var anchor = new MissionInstance.Anchor(connection.slot(), connection.x(), 0, 0);
            if (connection.edge != null) {
                var start = connection.endpoint(connection.level(0), connection.first());
                return near(start, x, z, radius) ? start : null;
            }
            for (LevelType type : LevelType.values()) {
                if (type.isConnection()) {
                    DockingBay.Site start = MissionInstance.startSite(anchor, type.params().terrainRouteLength());
                    if (near(start, x, z, radius)) {
                        return start;
                    }
                }
            }
        }
        return null;
    }

    private static boolean near(DockingBay.Site site, int x, int z, int radius) {
        return site != null && Math.abs(x - site.x()) <= radius && Math.abs(z - site.z()) <= radius;
    }

    static int stationOffset(DockingBay.Site site) {
        Connection connection = regionConnection(site.x(), site.z());
        return isStation(site) || (connection != null && site.x() == connection.x() && site.z() == 0)
                ? MissionInstance.DESTINATION_OFFSET_Y : 0;
    }

    public static DockingBay.Site origin(RoundState round) {
        MissionInstance.RouteLevel level = MissionInstance.routeLevel();
        if (round.connection()) {
            return connection(round.origin(), round.destination()).endpoint(level, round.origin());
        }
        return MissionInstance.startSite(anchor(level), level.startDistance());
    }

    public static DockingBay.Site destination(RoundState round) {
        if (round.connection()) {
            return connection(round.origin(), round.destination())
                    .endpoint(MissionInstance.routeLevel(), round.destination());
        }
        return new DockingBay.Site(round.instanceX(), round.instanceZ());
    }

    public static BlockPos destinationExit(RoundState round) {
        DockingBay.Site site = destination(round);
        int y = round.connection() ? site.y(MissionInstance.ANCHOR_Y) : MissionInstance.destinationY(round.terrain());
        return new BlockPos(site.x(), y, site.z());
    }
}
