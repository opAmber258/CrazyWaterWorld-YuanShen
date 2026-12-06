package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.level.CampaignRandom;
import com.opamb.barotrauma.world.level.LevelType;

/** Survey calculated from the connection seed and the 1.15.33.2 level parameters. */
public record CampaignRouteSurvey(int entryDepth, int deepest, boolean beacon, boolean hunting) {
    private record Limits(int min, int max, int height, float exitFraction) {}

    static CampaignRouteSurvey generate(String seed, LevelType type, float difficulty, MapNode first, MapNode second) {
        Limits limits = switch (type) {
            case TUTORIAL -> new Limits(100000, 200000, 30000, 0.1F);
            case BASIC -> new Limits(100000, 200000, 60000, 0.1F);
            case ADVANCED -> new Limits(100000, 200000, 70000, 0.5F);
            case MAZE -> new Limits(100000, 200000, 100000, 0.5F);
            case OUTPOST -> new Limits(100000, 200000, 30000, 0.3F);
            case COLD_CAVERNS_TRANSITION -> new Limits(100000, 200000, 70000, 0.7F);
            case RIDGE_BASIC -> new Limits(200000, 300000, 60000, 0.5F);
            case RIDGE_ADVANCED -> new Limits(200000, 300000, 60000, 0.5F);
            case RIDGE_TRANSITION -> new Limits(280000, 300000, 60000, 0.9F);
            case PLATEAU_BASIC -> new Limits(300000, 400000, 60000, 0.5F);
            case PLATEAU_ADVANCED -> new Limits(300000, 400000, 90000, 0.5F);
            case PLATEAU_GARDEN -> new Limits(300000, 400000, 60000, 0.5F);
            case PLATEAU_TRANSITION -> new Limits(360000, 420000, 60000, 0.5F);
            case GREAT_SEA_BASIC -> new Limits(360000, 450000, 70000, 0.5F);
            case GREAT_SEA_VERTICAL -> new Limits(320000, 380000, 140000, 0.9F);
            case GREAT_SEA_OPEN -> new Limits(360000, 450000, 70000, 0.5F);
            case GREAT_SEA_TRANSITION -> new Limits(420000, 500000, 70000, 0.5F);
            case WASTES_BASIC -> new Limits(450000, 550000, 80000, 0.5F);
            case WASTES_ABYSS -> new Limits(450000, 500000, 30000, 0.5F);
            case END_LOCATION_BASIC -> new Limits(500000, 500000, 60000, 0.9F);
        };
        CampaignRandom random = new CampaignRandom(seed);
        int initial = (int) (limits.min + (limits.max - limits.min) * (float) random.nextDouble());
        float entry = (initial + limits.height * limits.exitFraction) * 0.01F;
        boolean end = Math.max(first.zone(), second.zone()) >= CampaignMapGeometry.ZONES;
        float huntingChance = Math.min(1F, Math.max(0F, (difficulty - 25F) / 75F)) * 0.3F;
        boolean hunting = !end && random.nextDouble() < huntingChance;
        float beaconChance = first.locationType().equals("none") || second.locationType().equals("none") ? 0.5F : 0F;
        boolean beacon = !end && !hunting && random.nextDouble() < beaconChance;
        return new CampaignRouteSurvey((int) Math.ceil(entry),
                (int) Math.ceil(entry + limits.height * 0.01F), beacon, hunting);
    }

    public int pressureWarning(int rating) {
        if (rating <= 0 || deepest <= rating) return 0;
        return entryDepth > rating ? 2 : 1;
    }
}
