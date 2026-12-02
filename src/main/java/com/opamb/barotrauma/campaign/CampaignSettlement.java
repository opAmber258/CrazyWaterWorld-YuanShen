package com.opamb.barotrauma.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;

/** 1.15.33.2 locationTypes.xml: None → Outpost. */
final class CampaignSettlement {
    private record Progress(int citySteps, int beaconSteps, int remaining) {}
    private static final Progress INITIAL = new Progress(0, 0, 0);
    private final Map<Integer, Progress> pending = new HashMap<>();
    private final Set<Integer> settled = new HashSet<>();

    boolean wasSettled(int node) { return settled.contains(node); }

    // 原作在待建期间每个适用世界步重判概率，概率 <= 0 时取消。
    // 当前延迟固定为 1 步，所以只需在最后一步重判。
    GeneratedCampaignMap progress(GeneratedCampaignMap map, Set<Integer> discovered, int current, int selected,
                                  DoubleSupplier rolls) {
        int frontier = discovered.stream().map(map::node).filter(java.util.Objects::nonNull)
                .mapToInt(MapNode::mapX).max().orElse(Integer.MIN_VALUE);
        for (MapNode node : map.nodes()) {
            if (!node.locationType().equals("none") || node.id() == current || node.id() == selected
                    || node.mapX() > frontier || isGate(map, node)) continue;
            int city = distance(map, node, 3, n -> n.locationType().equals("city"), e -> false);
            int beacon = distance(map, node, 3, n -> false, e -> e.survey().beacon() && e.beaconActive());
            boolean blocked = distance(map, node, 1, n -> n.locationType().equals("lair"), e -> false) <= 1
                    || distance(map, node, 0, n -> false, e -> e.survey().hunting()) == 0;
            Progress old = pending.getOrDefault(node.id(), INITIAL);
            float chance = probability(city, beacon, blocked, old.citySteps(), old.beaconSteps());
            Progress next;
            if (old.remaining() > 0) {
                if (chance > 0 && old.remaining() == 1) {
                    String faction = rolls.getAsDouble() < 0.6 ? "coalition" : "separatists";
                    map = map.establishOutpost(node, faction);
                    pending.remove(node.id());
                    settled.add(node.id());
                    continue;
                }
                next = new Progress(old.citySteps(), old.beaconSteps(), 0);
            } else if (chance > 0 && rolls.getAsDouble() < chance) {
                // 原版整数 Rand.Range(1, 2) 的上限不含 2。
                next = new Progress(old.citySteps(), old.beaconSteps(), 1);
            } else {
                next = new Progress(city <= 2 ? old.citySteps() + 1 : 0,
                        beacon <= 3 ? old.beaconSteps() + 1 : 0, 0);
            }
            if (next.equals(INITIAL)) pending.remove(node.id());
            else pending.put(node.id(), next);
        }
        return map;
    }

    static float probability(int city, int beacon, boolean blocked, int citySteps, int beaconSteps) {
        if (blocked) return 0;
        float chance = city <= 3 ? 0.2F : 0;
        if (city <= 2) chance += 0.1F * citySteps;
        if (beacon <= 2) chance += 0.1F;
        if (beacon <= 3) chance += 0.1F * beaconSteps;
        return chance;
    }

    private static boolean isGate(GeneratedCampaignMap map, MapNode node) {
        for (int neighbor : node.neighbors()) {
            var edge = map.edge(node.id(), neighbor);
            if (edge != null && edge.locked() && node.mapX() <= map.node(neighbor).mapX()) return true;
        }
        return false;
    }

    private record Visit(int node, int depth) {}

    private static int distance(GeneratedCampaignMap map, MapNode start, int limit,
                                Predicate<MapNode> location, Predicate<GeneratedCampaignMap.Edge> connection) {
        var queue = new ArrayDeque<Visit>();
        var seen = new HashSet<Integer>();
        queue.add(new Visit(start.id(), 0));
        seen.add(start.id());
        while (!queue.isEmpty()) {
            Visit visit = queue.remove();
            MapNode node = map.node(visit.node());
            if (location.test(node)) return visit.depth();
            for (int neighbor : node.neighbors()) {
                var edge = map.edge(node.id(), neighbor);
                if (edge != null && connection.test(edge)) return visit.depth();
                if (visit.depth() < limit && map.node(neighbor) != null && seen.add(neighbor)) {
                    queue.add(new Visit(neighbor, visit.depth() + 1));
                }
            }
        }
        return Integer.MAX_VALUE;
    }

    ListTag save() {
        var list = new ListTag();
        pending.forEach((id, progress) -> {
            var tag = new CompoundTag();
            tag.putInt("node", id);
            tag.putInt("city", progress.citySteps());
            tag.putInt("beacon", progress.beaconSteps());
            tag.putInt("remaining", progress.remaining());
            list.add(tag);
        });
        for (int id : settled) {
            var tag = new CompoundTag();
            tag.putInt("node", id);
            tag.putBoolean("outpost", true);
            list.add(tag);
        }
        return list;
    }

    void load(ListTag list) {
        pending.clear();
        settled.clear();
        for (int i = 0; i < list.size(); i++) {
            var tag = list.getCompound(i);
            if (tag.getBoolean("outpost")) {
                settled.add(tag.getInt("node"));
            } else {
                pending.put(tag.getInt("node"), new Progress(Math.max(0, tag.getInt("city")),
                        Math.max(0, tag.getInt("beacon")), Math.min(1, Math.max(0, tag.getInt("remaining")))));
            }
        }
    }
}
