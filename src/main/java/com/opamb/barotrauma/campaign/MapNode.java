package com.opamb.barotrauma.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * 战役地图上的一个节点。
 *
 * <p>{@code anchor} 是它在深海维度里的世界坐标，v1 先用它做抵达判定；
 * 后续里程碑再按这个坐标生成前哨站/航路点建筑。</p>
 */
public record MapNode(int id, NodeType type, String name, BlockPos anchor, List<Integer> neighbors,
                      String locationType, int zone, int nameFormat, String faction) {

    public MapNode(int id, NodeType type, String name, BlockPos anchor, List<Integer> neighbors) {
        this(id, type, name, anchor, neighbors, type == NodeType.OUTPOST ? (id == 4 ? "city" : "outpost") : "none", 0);
    }

    public MapNode(int id, NodeType type, String name, BlockPos anchor, List<Integer> neighbors,
                   String locationType, int zone) {
        this(id, type, name, anchor, neighbors, locationType, zone, -1, "none");
    }

    public MapNode {
        anchor = anchor.immutable();
        neighbors = List.copyOf(neighbors);
    }

    public String biome() { return CampaignPassage.biomeIdentifier(zone); }

    public Component displayName() {
        if (!generated()) return Component.translatable("campaign.barotrauma.node." + id);
        return Component.translatableWithFallback(name.toLowerCase(java.util.Locale.ROOT), name);
    }

    public boolean generated() { return zone > 0; }

    public List<String> services() {
        if (type != NodeType.OUTPOST) return List.of();
        return switch (locationType) {
            case "tutorialoutpost" -> List.of("trade", "missions");
            case "abandoned", "endlocation" -> List.of();
            case "military", "city", "newiapetus" -> List.of("trade", "armory", "clinic", "missions");
            default -> List.of("trade", "clinic", "missions");
        };
    }

    public int mapX() {
        if (generated()) return anchor.getX();
        return switch (id) {
            case 0 -> 105;
            case 1 -> 354;
            case 2 -> 645;
            case 3 -> 622;
            case 4 -> 814;
            case 5 -> 196;
            case 6 -> 417;
            case 7 -> 638;
            case 8 -> 619;
            case 9 -> 831;
            case 10 -> 839;
            case 11 -> 1106;
            default -> 1086;
        };
    }

    public int mapY() {
        if (generated()) return anchor.getZ();
        return switch (id) {
            case 0 -> 524;
            case 1 -> 478;
            case 2 -> 317;
            case 3 -> 686;
            case 4 -> 494;
            case 5 -> 255;
            case 6 -> 667;
            case 7 -> 69;
            case 8 -> 585;
            case 9 -> 199;
            case 10 -> 674;
            case 11 -> 184;
            default -> 620;
        };
    }

    public boolean connectsTo(int other) {
        return neighbors.contains(other);
    }
}
