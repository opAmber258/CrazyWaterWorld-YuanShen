package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.world.level.LevelType;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 新战役的持久海图。节点 0 共用起始站，其余坐标与旧图隔离。 */
public final class GeneratedCampaignMap {
    public static final int FIRST_NEW_NODE = 13;
    public static final int VIEW_WIDTH = 1700;
    private static final int[] GATE_COUNT = {0, 2, 2, 2, 2, 2, 1};

    public record Edge(int first, int second, float difficulty, String seed, LevelType type, boolean locked, int width,
                       CampaignRouteSurvey survey, boolean beaconActive) {
        public long key() { return CampaignMap.edgeKey(first, second); }
        public boolean navigable() { return !locked && type.isConnection(); }
    }

    private record Link(int first, int second, float length) {
        int other(int id) { return first == id ? second : first; }
    }

    private final String seed;
    private final List<MapNode> nodes;
    private final List<Edge> edges;
    private final Map<Integer, MapNode> byId;
    private final Map<Long, Edge> byPair;

    private GeneratedCampaignMap(String seed, List<MapNode> nodes, List<Edge> edges) {
        this.seed = seed;
        this.nodes = List.copyOf(nodes);
        this.edges = List.copyOf(edges);
        Map<Integer, MapNode> ids = new HashMap<>();
        for (MapNode node : nodes) ids.put(node.id(), node);
        byId = Map.copyOf(ids);
        Map<Long, Edge> pairs = new HashMap<>();
        for (Edge edge : edges) pairs.put(edge.key(), edge);
        byPair = Map.copyOf(pairs);
    }

    public String seed() { return seed; }
    public List<MapNode> nodes() { return nodes; }
    public List<Edge> edges() { return edges; }
    public MapNode node(int id) { return byId.get(id); }
    public Edge edge(int from, int to) { return byPair.get(CampaignMap.edgeKey(from, to)); }

    GeneratedCampaignMap unlockAt(MapNode station) {
        var updated = new ArrayList<>(edges);
        for (int i = 0; i < edges.size(); i++) {
            var edge = edges.get(i);
            if (edge.locked() && (edge.first() == station.id() || edge.second() == station.id())) {
                updated.set(i, new Edge(edge.first(), edge.second(), edge.difficulty(), edge.seed(),
                        edge.type(), false, edge.width(), edge.survey(), edge.beaconActive()));
            }
        }
        return new GeneratedCampaignMap(seed, nodes, updated);
    }

    GeneratedCampaignMap activateBeacon(Edge target) {
        if (target.beaconActive() || !target.survey().beacon()) return this;
        return updateBeacon(target, target.survey(), true);
    }

    GeneratedCampaignMap removeBeacon(Edge target) {
        var survey = target.survey();
        return updateBeacon(target, new CampaignRouteSurvey(survey.entryDepth(), survey.deepest(), false,
                survey.hunting()), false);
    }

    private GeneratedCampaignMap updateBeacon(Edge target, CampaignRouteSurvey survey, boolean active) {
        var updated = new ArrayList<>(edges);
        updated.set(edges.indexOf(target), new Edge(target.first(), target.second(), target.difficulty(),
                target.seed(), target.type(), target.locked(), target.width(), survey, active));
        return new GeneratedCampaignMap(seed, nodes, updated);
    }

    GeneratedCampaignMap establishOutpost(MapNode target, String faction) {
        var updated = new ArrayList<>(nodes);
        updated.set(nodes.indexOf(target), new MapNode(target.id(), NodeType.OUTPOST, target.name(),
                target.anchor(), target.neighbors(), "outpost", target.zone(), target.nameFormat(), faction));
        return new GeneratedCampaignMap(seed, updated, edges);
    }

    public static GeneratedCampaignMap generate(String seed) {
        return generate(seed, CampaignPassage.Hostility.MEDIUM);
    }

    static GeneratedCampaignMap generate(String seed, CampaignPassage.Hostility hostility) {
        List<CampaignMapGeometry.Point> points = new ArrayList<>();
        Map<CampaignMapGeometry.Point, Integer> ids = new LinkedHashMap<>();
        List<Link> links = new ArrayList<>();
        CampaignRandom random = new CampaignRandom(seed);
        var candidates = CampaignMapGeometry.candidates(random);
        // 三条带固定数量的地点规则在构造 MapLocationTypeGenerator 时各取一次随机数。
        for (int i = 0; i < 3; i++) random.nextDouble();
        for (var segment : candidates) {
            int first = index(segment.first(), ids, points);
            int second = index(segment.second(), ids, points);
            // Map.Generate reuses the earliest existing location before creating an endpoint.
            links.add(new Link(Math.min(first, second), Math.max(first, second),
                    (float) Math.sqrt(distanceSquared(segment.first(), segment.second()))));
        }

        Map<Integer, String> types = new LinkedHashMap<>();
        Map<Integer, String> nameIds = new LinkedHashMap<>();
        Map<Integer, Integer> nameFormats = new HashMap<>();
        Set<String> usedNames = new HashSet<>();
        for (int id = 0; id < points.size(); id++) {
            random.nextDouble(); // Map.Generate chooses an endpoint using Rand.Int(1).
            String type = locationType(random.nextDouble(), points.get(id).zone());
            types.put(id, type);
            nameIds.put(id, assignName(type, random, usedNames, nameFormats, id));
        }

        int[] shortLinks = identity(points.size());
        collapseShortLinks(points, links, shortLinks);
        int[] neighboringPoints = identity(points.size());
        mergeNearbyPoints(points, neighboringPoints);
        links = uniqueLinks(links, shortLinks, neighboringPoints);

        Set<Link> gates = selectGates(points, links, random);
        links.removeIf(link -> {
            int a = points.get(link.first).zone(), b = points.get(link.second).zone();
            return a != b && Math.max(a, b) < CampaignMapGeometry.ZONES && !gates.contains(link);
        });
        reconnectGateExits(points, links, gates);
        List<Integer> originalLocations = linkedLocations(links);
        var ending = finishEndZone(points, links, originalLocations);
        List<Integer> locations = originalLocations.stream()
                .filter(id -> points.get(id).zone() != CampaignMapGeometry.ZONES || ending.locations.contains(id))
                .toList();
        int start = locations.stream().min(Comparator.comparingDouble(id -> points.get(id).x())).orElseThrow();
        Map<Integer, Integer> savedIds = new HashMap<>();
        int nextSavedId = FIRST_NEW_NODE;
        for (int id : locations) savedIds.put(id, id == start ? 0 : nextSavedId++);
        Set<Integer> startNeighbors = new HashSet<>();
        Set<Integer> gateNodes = new HashSet<>();
        Map<Integer, List<Integer>> neighbors = new HashMap<>();
        for (Link link : links) {
            neighbors.computeIfAbsent(link.first, ignored -> new ArrayList<>()).add(savedIds.get(link.second));
            neighbors.computeIfAbsent(link.second, ignored -> new ArrayList<>()).add(savedIds.get(link.first));
            if (link.first == start || link.second == start) startNeighbors.add(link.other(start));
            if (gates.contains(link)) gateNodes.add(leftEndpoint(points, link));
        }

        Map<Integer, String> gateFactions = new HashMap<>();
        Map<Integer, Integer> gatesInZone = new HashMap<>();
        for (Link gate : gates) {
            int left = leftEndpoint(points, gate);
            int order = gatesInZone.merge(points.get(left).zone(), 1, Integer::sum);
            gateFactions.put(left, order % 2 == 1 ? "coalition" : "separatists");
        }
        List<MapNode> nodes = new ArrayList<>();
        Map<Integer, String> levelSeeds = new HashMap<>();
        // AssignBiomes draws for every remaining location, even when its zone has just one biome.
        for (int i = 0; i < originalLocations.size(); i++) random.nextInt();
        for (int i = links.size() - 1; i >= 0; i--) {
            Link gate = links.get(i);
            if (!gates.contains(gate)) continue;
            int id = leftEndpoint(points, gate);
            String type = types.get(id);
            if (!type.equals("none") && !type.equals("abandoned")) continue;
            int zone = points.get(id).zone();
            List<String> allowed = List.of("outpost", "research", "mine", "military", "city").stream()
                    .filter(candidate -> WEIGHTS[java.util.Arrays.asList(TYPES).indexOf(candidate)][zone - 1] > 0)
                    .toList();
            types.put(id, allowed.get((int) (random.nextDouble() * allowed.size())));
        }
        types.put(start, "outpost");
        Set<String> remainingNames = new HashSet<>();
        for (int id : originalLocations) remainingNames.add(nameIds.get(id));
        nameIds.put(start, assignName("outpost", random, remainingNames, nameFormats, start));
        int fixedCity = assignNamedLocation(points, locations, start, gateNodes, types, nameIds,
                1, 0.7F, "uusi-turcu", "locationname.uusi-turcu");
        assignNamedLocation(points, locations, start, gateNodes, types, nameIds,
                2, 0.5F, "newiapetus", "locationname.newiapetus");
        for (int i = 0; i < originalLocations.size(); i++) {
            int id = originalLocations.get(i);
            levelSeeds.put(id, CampaignPassage.outpostSeed(nameIds.get(id), i));
        }

        // AssignLocationTypesBasedOnCount begins from the synced stream left by the last outpost.
        int last = originalLocations.get(originalLocations.size() - 1);
        CampaignRandom countRandom = new CampaignRandom(levelSeeds.get(last));
        countRandom.nextDouble();
        if (!List.of("endlocation", "none", "abandoned").contains(types.get(last))) {
            if (!gateNodes.contains(last) && !types.get(last).equals("newiapetus")) countRandom.nextDouble();
            countRandom.nextDouble();
        }
        List<Integer> shuffled = new ArrayList<>(originalLocations);
        shuffled.remove(Integer.valueOf(ending.approach));
        shuffle(shuffled, countRandom);
        shuffled.stream().filter(id -> id != start && id != fixedCity && points.get(id).zone() == 1)
                .findFirst().ifPresent(city -> {
                    types.put(city, "city");
                    Set<String> names = new HashSet<>();
                    for (int id : originalLocations) names.add(nameIds.get(id));
                    nameIds.put(city, assignName("city", countRandom, names, nameFormats, city));
                });
        for (int id : startNeighbors) {
            if (types.get(id).equals("none")) types.put(id, "outpost");
        }
        types.put(ending.approach, "none");
        if (hostility.startsAtZero()) {
            // The starting outpost is rebuilt after surplus end-zone locations have been removed.
            levelSeeds.put(start, CampaignPassage.outpostSeed(nameIds.get(start), locations.indexOf(start)));
        }

        for (int id : locations) {
            int savedId = savedIds.get(id);
            var point = points.get(id);
            String type = types.get(id);
            String nameId = nameIds.get(id);
            nodes.add(new MapNode(savedId, type.equals("none") ? NodeType.WAYPOINT : NodeType.OUTPOST,
                    nameId, new BlockPos((int) point.x(), -62, (int) point.y()),
                    neighbors.getOrDefault(id, List.of()), type, point.zone(),
                    nameId.toLowerCase(java.util.Locale.ROOT).matches("locationname\\.(generic|city|alien)\\.\\d+")
                            ? nameFormats.getOrDefault(id, -1) : -1,
                    gateFactions.getOrDefault(id, initialFaction(seed, savedId, type,
                            startNeighbors.contains(id)))));
        }

        Map<Integer, MapNode> byId = new HashMap<>();
        for (MapNode node : nodes) byId.put(node.id(), node);
        List<Edge> edges = new ArrayList<>();
        for (Link link : links) {
            var segment = new CampaignMapGeometry.Segment(points.get(link.first), points.get(link.second));
            boolean terminal = ending.connections.contains(link);
            float difficulty = terminal ? 100F : CampaignPassage.difficulty(segment, hostility, true,
                    link.first == start || link.second == start,
                    gateNodes.contains(link.first) || gateNodes.contains(link.second));
            String levelSeed = CampaignPassage.connectionSeed(levelSeeds.get(link.first), levelSeeds.get(link.second));
            int zone = terminal ? CampaignMapGeometry.ZONES : Math.max(segment.first().zone(), segment.second().zone());
            var profile = CampaignPassage.profile(levelSeed, zone,
                    segment.first().zone() != segment.second().zone(), difficulty, link.length);
            edges.add(new Edge(savedIds.get(link.first), savedIds.get(link.second),
                    difficulty, levelSeed, profile.type(), gates.contains(link), profile.width(),
                    CampaignRouteSurvey.generate(levelSeed, profile.type(), difficulty,
                            byId.get(savedIds.get(link.first)), byId.get(savedIds.get(link.second))), false));
        }
        return new GeneratedCampaignMap(seed, nodes, edges);
    }

    private static String initialFaction(String seed, int id, String type, boolean startsAdjacent) {
        if (id == 0 || type.equals("uusi-turcu") || type.equals("newiapetus")) return "coalition";
        if (type.equals("none") || type.equals("abandoned") || type.equals("endlocation")) return "none";
        if (startsAdjacent) return "coalition";
        // Keep affiliation rolls separate from the existing saved map's layout and names.
        return new CampaignRandom(seed + ":outpost:" + id).nextDouble() < 0.6 ? "coalition" : "separatists";
    }

    private static int assignNamedLocation(List<CampaignMapGeometry.Point> points, List<Integer> locations,
                                            int start, Set<Integer> gates, Map<Integer, String> types,
                                            Map<Integer, String> names, int zone, float fraction,
                                            String type, String name) {
        var candidates = locations.stream()
                .filter(id -> !gates.contains(id) && points.get(id).zone() == zone).toList();
        float min = candidates.stream().map(points::get).min(Comparator.comparingDouble(CampaignMapGeometry.Point::x))
                .orElseThrow().x();
        float max = candidates.stream().map(points::get).max(Comparator.comparingDouble(CampaignMapGeometry.Point::x))
                .orElseThrow().x();
        float desired = min + (max - min) * fraction;
        int selected = candidates.stream().filter(id -> id != start)
                .min(Comparator.comparingDouble(id -> Math.abs(points.get(id).x() - desired))).orElseThrow();
        types.put(selected, type);
        names.put(selected, name);
        return selected;
    }

    private record Ending(int approach, List<Integer> locations, List<Link> connections) {}

    private static Ending finishEndZone(List<CampaignMapGeometry.Point> points, List<Link> links,
                                        List<Integer> locations) {
        int lastZone = CampaignMapGeometry.ZONES;
        var target = new CampaignMapGeometry.Point(CampaignMapGeometry.WIDTH
                - (CampaignMapGeometry.WIDTH / lastZone) * 0.7F, CampaignMapGeometry.HEIGHT / 2F);
        int end = locations.stream().filter(id -> points.get(id).zone() == lastZone)
                .min(Comparator.comparingDouble(id -> distanceSquared(target, points.get(id)))).orElseThrow();
        int approach = locations.stream().filter(id -> points.get(id).zone() != lastZone)
                .max(Comparator.comparingDouble(id -> points.get(id).x())).orElseThrow();
        List<Integer> ending = new ArrayList<>();
        ending.add(end);
        for (Link link : links) {
            if (link.first != end && link.second != end) continue;
            int other = link.other(end);
            if (points.get(other).zone() == lastZone) {
                ending.add(other);
                break;
            }
        }
        links.removeIf(link -> points.get(link.first).zone() == lastZone || points.get(link.second).zone() == lastZone);
        List<Link> terminal = new ArrayList<>();
        if (links.stream().noneMatch(link -> link.first == approach || link.second == approach)) {
            int previous = locations.stream().filter(id -> id != approach && points.get(id).zone() != lastZone)
                    .max(Comparator.comparingDouble(id -> points.get(id).x())).orElseThrow();
            terminal.add(newLink(points, approach, previous));
        }
        terminal.add(newLink(points, approach, end));
        links.addAll(terminal);
        return new Ending(approach, ending, terminal);
    }

    private static List<Integer> linkedLocations(List<Link> links) {
        return links.stream().flatMap(link -> java.util.stream.Stream.of(link.first, link.second))
                .distinct().sorted().toList();
    }

    private static Link newLink(List<CampaignMapGeometry.Point> points, int first, int second) {
        return new Link(first, second, (float) Math.sqrt(distanceSquared(points.get(first), points.get(second))));
    }

    private static int leftEndpoint(List<CampaignMapGeometry.Point> points, Link link) {
        return points.get(link.first).x() < points.get(link.second).x() ? link.first : link.second;
    }

    private static void reconnectGateExits(List<CampaignMapGeometry.Point> points, List<Link> links, Set<Link> gates) {
        for (Link gate : List.copyOf(links)) {
            if (!gates.contains(gate)) continue;
            int right = gate.other(leftEndpoint(points, gate));
            float x = points.get(right).x();
            boolean continues = links.stream().anyMatch(link -> (link.first == right || link.second == right)
                    && points.get(link.other(right)).x() >= x);
            if (continues) continue;
            int nearest = -1;
            float best = Float.POSITIVE_INFINITY;
            for (int other = 0; other < points.size(); other++) {
                if (other == right || points.get(other).x() < x) continue;
                float distance = distanceSquared(points.get(right), points.get(other));
                if (distance < best) {
                    nearest = other;
                    best = distance;
                }
            }
            if (nearest >= 0) links.add(newLink(points, right, nearest));
        }
    }

    // Ordered by the unsigned prefab hashes. Columns are difficulty zones, starting at one.
    private static final String[] TYPES = {"outpost", "research", "mine", "military", "none", "abandoned", "city"};
    private static final float[][] WEIGHTS = {
            {1.5F, 2.5F, 1, 0.75F, 0},
            {0, 1.75F, 1, 0.75F, 0},
            {0.6F, 1.75F, 1, 0.75F, 0},
            {0.6F, 1.75F, 1, 0.75F, 0},
            {1.5F, 3, 4, 5, 5},
            {0, 0.8F, 0.8F, 0.5F, 0.5F},
            {0, 0.5F, 0, 0, 0}
    };

    private static String locationType(double roll, int zone) {
        if (zone == 6) return "endlocation";
        int column = zone - 1;
        float total = 0;
        for (float[] weights : WEIGHTS) total += weights[column];
        float remaining = (float) (roll * total);
        for (int i = 0; i < TYPES.length; i++) {
            if (remaining <= WEIGHTS[i][column]) return TYPES[i];
            remaining -= WEIGHTS[i][column];
        }
        throw new IllegalStateException("地点类型抽取超出权重区间");
    }

    private static String assignName(String locationType, CampaignRandom random, Set<String> used,
                                     Map<Integer, Integer> formats, int id) {
        if (locationType.equals("endlocation")) return "eyeofeuropa";
        List<String> pool = new ArrayList<>();
        if (!locationType.equals("city") && !locationType.equals("military") && !locationType.equals("abandoned")) {
            addNames(pool, "generic", 101);
        }
        if (locationType.equals("none") || locationType.equals("abandoned")) addNames(pool, "alien", 51);
        else addNames(pool, "city", 62);
        var free = pool.stream().filter(name -> !used.contains(name)).toList();
        List<String> candidates = free.isEmpty() ? pool : free;
        String name = candidates.get(random.nextInt() % candidates.size());
        formats.put(id, random.nextInt()); // 取模使用显示语言的格式数量。
        used.add(name);
        return name;
    }

    private static void addNames(List<String> names, String group, int count) {
        for (int i = 0; i < count; i++) names.add("LocationName." + group + "." + i);
    }

    private static int[] identity(int size) {
        int[] parent = new int[size];
        for (int i = 0; i < size; i++) parent[i] = i;
        return parent;
    }

    private static int index(CampaignMapGeometry.Point point, Map<CampaignMapGeometry.Point, Integer> ids,
                             List<CampaignMapGeometry.Point> points) {
        return ids.computeIfAbsent(point, key -> {
            points.add(key);
            return points.size() - 1;
        });
    }

    private static void collapseShortLinks(List<CampaignMapGeometry.Point> points, List<Link> links, int[] parent) {
        for (int i = links.size() - 1; i >= 0; i--) {
            Link link = links.get(i);
            int first = root(parent, link.first), second = root(parent, link.second);
            if (distanceSquared(points.get(first), points.get(second)) <= 60 * 60) {
                parent[first] = second;
                links.remove(i);
            }
        }
    }

    private static void mergeNearbyPoints(List<CampaignMapGeometry.Point> points, int[] parent) {
        for (int i = points.size() - 1; i >= 0; i--) {
            for (int j = points.size() - 1; j > i; j--) {
                if (parent[j] == j && distanceSquared(points.get(i), points.get(j)) <= 80 * 80) parent[j] = i;
            }
        }
    }

    private static List<Link> uniqueLinks(List<Link> links, int[] shortLinks, int[] neighboringPoints) {
        Set<Long> pairs = new HashSet<>();
        List<Link> unique = new ArrayList<>();
        for (int i = links.size() - 1; i >= 0; i--) {
            Link link = links.get(i);
            int first = root(neighboringPoints, root(shortLinks, link.first));
            int second = root(neighboringPoints, root(shortLinks, link.second));
            if (first != second && pairs.add(CampaignMap.edgeKey(first, second))) {
                unique.add(new Link(first, second, link.length));
            }
        }
        Collections.reverse(unique);
        return unique;
    }

    private static int root(int[] parent, int id) {
        while (parent[id] != id) id = parent[id];
        return id;
    }

    private static float distanceSquared(CampaignMapGeometry.Point a, CampaignMapGeometry.Point b) {
        float x = a.x() - b.x(), y = a.y() - b.y();
        return x * x + y * y;
    }

    private static Set<Link> selectGates(List<CampaignMapGeometry.Point> points, List<Link> links,
                                         CampaignRandom random) {
        List<Link> order = new ArrayList<>(links);
        shuffle(order, random);
        Map<Integer, List<Link>> selected = new HashMap<>();
        for (Link link : order) {
            int left = points.get(link.first).x() <= points.get(link.second).x() ? link.first : link.second;
            int right = link.other(left);
            int zone = points.get(left).zone();
            if (zone == points.get(right).zone() || points.get(right).zone() == CampaignMapGeometry.ZONES) continue;
            if (!continues(points, links, left, false) || !continues(points, links, right, true)) continue;
            List<Link> existing = selected.computeIfAbsent(zone, ignored -> new ArrayList<>());
            if (existing.size() < GATE_COUNT[zone] && existing.stream().noneMatch(old ->
                    old.first == link.first || old.first == link.second || old.second == link.first || old.second == link.second)) {
                existing.add(link);
            }
        }
        Set<Link> result = new java.util.LinkedHashSet<>();
        for (var group : selected.values()) result.addAll(group);
        return result;
    }

    private static <T> void shuffle(List<T> values, CampaignRandom random) {
        for (int i = values.size() - 1; i > 0; i--) {
            Collections.swap(values, i, (int) (random.nextDouble() * (i + 1)));
        }
    }

    private static boolean continues(List<CampaignMapGeometry.Point> points, List<Link> links, int id, boolean right) {
        float x = points.get(id).x();
        for (Link link : links) {
            if (link.first != id && link.second != id) continue;
            float other = points.get(link.other(id)).x();
            if (right ? other > x : other < x) return true;
        }
        return false;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("seed", seed);
        ListTag locations = new ListTag();
        for (MapNode node : nodes) {
            CompoundTag value = new CompoundTag();
            value.putInt("id", node.id());
            value.putInt("x", node.mapX());
            value.putInt("y", node.mapY());
            value.putInt("zone", node.zone());
            value.putString("name", node.name());
            value.putInt("nameFormat", node.nameFormat());
            value.putString("faction", node.faction());
            value.putString("type", node.locationType());
            value.putIntArray("neighbors", node.neighbors().stream().mapToInt(Integer::intValue).toArray());
            locations.add(value);
        }
        tag.put("locations", locations);
        ListTag connections = new ListTag();
        for (Edge edge : edges) {
            CompoundTag value = new CompoundTag();
            value.putInt("first", edge.first);
            value.putInt("second", edge.second);
            value.putFloat("difficulty", edge.difficulty);
            value.putString("seed", edge.seed);
            value.putString("type", edge.type.id());
            value.putBoolean("locked", edge.locked);
            value.putInt("width", edge.width);
            value.putInt("entryDepth", edge.survey.entryDepth());
            value.putInt("deepest", edge.survey.deepest());
            value.putBoolean("beacon", edge.survey.beacon());
            value.putBoolean("hunting", edge.survey.hunting());
            value.putBoolean("beaconActive", edge.beaconActive);
            connections.add(value);
        }
        tag.put("connections", connections);
        return tag;
    }

    public static GeneratedCampaignMap load(CompoundTag tag) {
        List<MapNode> nodes = new ArrayList<>();
        for (Tag element : tag.getList("locations", Tag.TAG_COMPOUND)) {
            CompoundTag value = (CompoundTag) element;
            String type = value.getString("type");
            nodes.add(new MapNode(value.getInt("id"), type.equals("none") ? NodeType.WAYPOINT : NodeType.OUTPOST,
                    value.getString("name"), new BlockPos(value.getInt("x"), -62, value.getInt("y")),
                    java.util.Arrays.stream(value.getIntArray("neighbors")).boxed().toList(), type, value.getInt("zone"),
                    value.contains("nameFormat") ? value.getInt("nameFormat") : -1,
                    value.contains("faction") ? value.getString("faction")
                            : value.getInt("id") == CampaignMap.START_NODE ? CampaignFaction.COALITION.id() : "none"));
        }
        Map<Integer, MapNode> byId = new HashMap<>();
        for (MapNode node : nodes) byId.put(node.id(), node);
        List<Edge> edges = new ArrayList<>();
        for (Tag element : tag.getList("connections", Tag.TAG_COMPOUND)) {
            CompoundTag value = (CompoundTag) element;
            int first = value.getInt("first"), second = value.getInt("second");
            LevelType type = LevelType.fromId(value.getString("type"));
            String edgeSeed = value.getString("seed");
            float difficulty = value.getFloat("difficulty");
            CampaignRouteSurvey survey = value.contains("entryDepth")
                    ? new CampaignRouteSurvey(value.getInt("entryDepth"), value.getInt("deepest"),
                            value.getBoolean("beacon"), value.getBoolean("hunting"))
                    : CampaignRouteSurvey.generate(edgeSeed, type, difficulty, byId.get(first), byId.get(second));
            edges.add(new Edge(first, second, difficulty, edgeSeed, type, value.getBoolean("locked"),
                    value.getInt("width"), survey, value.getBoolean("beaconActive")));
        }
        return new GeneratedCampaignMap(tag.getString("seed"), nodes, edges);
    }
}
