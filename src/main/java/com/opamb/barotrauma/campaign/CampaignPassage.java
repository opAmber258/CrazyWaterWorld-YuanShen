package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.world.level.LevelType;

import java.util.List;

/** 战役海图生成使用的难度和寒冷深穴预设。独立于旧固定图的地形兼容规则。 */
public final class CampaignPassage {
    private static final float[] MIN_DIFFICULTY = {0, 0, 15, 35, 50, 65, 0};
    private static final float[] MAX_DIFFICULTY = {0, 15, 35, 50, 65, 80, 100};
    // 由原作 PrefabCollection 和 IdentifierToUint32Hash 排出的顺序。
    private static final List<LevelType> COLD_CAVERNS = List.of(LevelType.ADVANCED, LevelType.TUTORIAL,
            LevelType.BASIC, LevelType.MAZE);
    private record Preset(LevelType type, int weight, int minDifficulty, int maxDifficulty,
                          int minWidth, int maxWidth) {
        int width(float length) {
            float fraction = Math.max(0, Math.min(1, (length - 100F) / 900F));
            return (int) (minWidth + (maxWidth - minWidth) * fraction) / 2000 * 2000;
        }
    }

    private static final List<List<Preset>> ORDINARY = List.of(List.of(), List.of(), List.of(
            new Preset(LevelType.RIDGE_ADVANCED, 100, 25, 100, 120000, 140000),
            new Preset(LevelType.RIDGE_BASIC, 100, 0, 35, 100000, 120000)), List.of(
            new Preset(LevelType.PLATEAU_BASIC, 100, 0, 100, 180000, 250000),
            new Preset(LevelType.PLATEAU_ADVANCED, 50, 42, 100, 180000, 250000),
            new Preset(LevelType.PLATEAU_GARDEN, 50, 0, 100, 160000, 200000)), List.of(
            new Preset(LevelType.GREAT_SEA_VERTICAL, 20, 0, 100, 80000, 100000),
            new Preset(LevelType.GREAT_SEA_OPEN, 25, 55, 100, 200000, 300000),
            new Preset(LevelType.GREAT_SEA_BASIC, 100, 0, 100, 200000, 300000)), List.of(
            new Preset(LevelType.WASTES_BASIC, 100, 0, 100, 250000, 300000),
            new Preset(LevelType.WASTES_ABYSS, 25, 0, 100, 250000, 300000)), List.of(
            new Preset(LevelType.END_LOCATION_BASIC, 1, 0, 100, 70000, 70000)));
    private static final List<Preset> TRANSITIONS = List.of(
            new Preset(LevelType.COLD_CAVERNS_TRANSITION, 100, 13, 100, 140000, 160000),
            new Preset(LevelType.RIDGE_TRANSITION, 100, 34, 100, 120000, 140000),
            new Preset(LevelType.PLATEAU_TRANSITION, 100, 49, 100, 200000, 280000),
            new Preset(LevelType.GREAT_SEA_TRANSITION, 100, 64, 100, 200000, 300000));

    record Profile(LevelType type, int width) {}

    static Profile profile(String seed, int zone, boolean transition, float difficulty, float length) {
        if (zone == 1) {
            LevelType type = coldCavernsPreset(seed, difficulty);
            return new Profile(type, type.params().connectionWidth(length));
        }
        if (transition && zone < 6) {
            Preset preset = TRANSITIONS.get(zone - 2);
            return new Profile(preset.type, preset.width(length));
        }
        var pool = ORDINARY.get(zone).stream()
                .filter(preset -> difficulty >= preset.minDifficulty && difficulty <= preset.maxDifficulty)
                .toList();
        int total = pool.stream().mapToInt(Preset::weight).sum();
        float remaining = (float) new CampaignRandom(seed).nextDouble() * total;
        for (Preset preset : pool) {
            if (remaining <= preset.weight) return new Profile(preset.type, preset.width(length));
            remaining -= preset.weight;
        }
        throw new IllegalArgumentException("群系 " + zone + " 没有难度 " + difficulty + " 的航段预设");
    }

    static String biomeIdentifier(int zone) {
        return switch (zone) {
            case 2 -> "europanridge";
            case 3 -> "theaphoticplateau";
            case 4 -> "thegreatsea";
            case 5 -> "hydrothermalwastes";
            case 6 -> "endzone";
            default -> "coldcaverns";
        };
    }

    private CampaignPassage() {}

    public enum Hostility {
        LOW(0.6F), MEDIUM(1.0F), HIGH(1.6F), HELLISH(10.0F);

        private final float multiplier;

        Hostility(float multiplier) {
            this.multiplier = multiplier;
        }

        public boolean startsAtZero() {
            return this == LOW || this == MEDIUM;
        }
    }

    public static float difficulty(CampaignMapGeometry.Segment edge, Hostility hostility,
                                   boolean firstCampaign, boolean touchesStart, boolean touchesGate) {
        int biome = Math.max(edge.first().zone(), edge.second().zone());
        float adjustedMax = MAX_DIFFICULTY[biome] - 0.1F;
        if (firstCampaign && touchesStart && hostility.startsAtZero()) {
            return 0;
        }
        if (touchesGate) {
            int earlierBiome = Math.min(edge.first().zone(), edge.second().zone());
            return Math.min(MAX_DIFFICULTY[earlierBiome], adjustedMax);
        }
        float positionDifficulty = edge.midpointX() / CampaignMapGeometry.WIDTH * 100F;
        positionDifficulty *= 1F - (1F - hostility.multiplier) / biome;
        return Math.max(MIN_DIFFICULTY[biome], Math.min(adjustedMax, positionDifficulty));
    }

    public static String outpostSeed(String nameIdentifier, int locationIndex) {
        return nameIdentifier + locationIndex;
    }

    public static String connectionSeed(String firstEndpointSeed, String secondEndpointSeed) {
        return firstEndpointSeed + secondEndpointSeed;
    }

    public static LevelType coldCavernsPreset(String seed, float difficulty) {
        List<LevelType> candidates = COLD_CAVERNS.stream()
                .filter(type -> difficulty >= type.params().minDifficulty() && difficulty <= type.params().maxDifficulty())
                .toList();
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("寒冷深穴难度超出范围: " + difficulty);
        }
        int total = 0;
        for (LevelType type : candidates) {
            total += type.params().commonness();
        }
        float remaining = (float) (new CampaignRandom(seed).nextDouble() * total);
        for (LevelType type : candidates) {
            int weight = type.params().commonness();
            if (remaining <= weight) {
                return type;
            }
            remaining -= weight;
        }
        throw new IllegalStateException("寒冷深穴没有符合抽签结果的预设");
    }
}
