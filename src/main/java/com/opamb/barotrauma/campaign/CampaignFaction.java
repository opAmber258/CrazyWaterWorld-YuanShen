package com.opamb.barotrauma.campaign;

/** Vanilla factions.xml (1.15.33.2), in menu order. */
public enum CampaignFaction {
    COALITION("coalition", 5),
    SEPARATISTS("separatists", 0),
    HUSKCULT("huskcult", -5),
    CLOWNS("clowns", -5);

    private final String id;
    private final int initialReputation;

    CampaignFaction(String id, int initialReputation) {
        this.id = id;
        this.initialReputation = initialReputation;
    }

    public String id() { return id; }
    public int initialReputation() { return initialReputation; }

    public CampaignFaction opposing() {
        return switch (this) {
            case COALITION -> SEPARATISTS;
            case SEPARATISTS -> COALITION;
            case HUSKCULT -> CLOWNS;
            case CLOWNS -> HUSKCULT;
        };
    }

    public static CampaignFaction fromId(String id) {
        for (CampaignFaction faction : values()) {
            if (faction.id.equals(id)) return faction;
        }
        return null;
    }

    public static int clampReputation(int value) {
        return Math.max(-100, Math.min(100, value));
    }

    public static String reputationTier(int value) {
        if (value < -60) return "verylow";
        if (value < -20) return "low";
        if (value < 20) return "neutral";
        if (value < 60) return "high";
        return "veryhigh";
    }
}
