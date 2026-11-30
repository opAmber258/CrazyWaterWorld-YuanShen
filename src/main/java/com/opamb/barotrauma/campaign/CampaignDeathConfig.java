package com.opamb.barotrauma.campaign;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CampaignDeathConfig {
    public enum RespawnMode { MID_ROUND, BETWEEN_ROUNDS, PERMADEATH }

    public static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.EnumValue<RespawnMode> MODE;
    static final ForgeConfigSpec.BooleanValue IRONMAN;
    static final ForgeConfigSpec.DoubleValue MIN_RATIO;
    static final ForgeConfigSpec.IntValue INTERVAL;

    static {
        var builder = new ForgeConfigSpec.Builder();
        builder.push("campaignRespawn");
        MODE = builder.defineEnum("mode", RespawnMode.MID_ROUND);
        IRONMAN = builder.comment("Only applies to campaign permadeath.").define("ironman", false);
        MIN_RATIO = builder.defineInRange("minimumRatio", 0.2, 0.0, 1.0);
        INTERVAL = builder.defineInRange("intervalSeconds", 30, 0, 600);
        builder.pop();
        SPEC = builder.build();
    }

    private CampaignDeathConfig() {}
}
