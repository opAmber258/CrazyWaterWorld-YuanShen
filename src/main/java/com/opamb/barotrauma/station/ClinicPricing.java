package com.opamb.barotrauma.station;

import java.util.Map;

/**
 * 医疗诊所收费。原作公式：
 * {@code (1 - Reputation/100 * 0.1) * (BaseHealCost + Strength * HealCostMultiplier)}。
 *
 * 病症倍率见 {@link #MULTIPLIERS}，地点费用使用统治派系声望。
 */
public final class ClinicPricing {

    /** 原作 Afflictions.xml 的 healcostmultiplier；未列出的默认 1.0。 */
    private static final Map<String, Double> MULTIPLIERS = Map.of(
            "bleeding", 2.5D,
            "burn", 2.25D,
            "oxygenlow", 0.5D,
            "bloodloss", 1.5D,
            "opiateoverdose", 1.25D,
            "opiateaddiction", 2.85D,
            "radiationsickness", 4.0D);

    private ClinicPricing() {
    }

    public static double multiplier(String afflictionId) {
        return MULTIPLIERS.getOrDefault(afflictionId, 1.0D);
    }

    /** 治疗一条病症的价格：强度 × 倍率，再应用地点费用修正；强度 ≤0 返回 0。 */
    public static int healCost(String afflictionId, double strength) {
        return healCost(afflictionId, strength, 0);
    }

    public static int healCost(String afflictionId, double strength, int reputation) {
        if (!Double.isFinite(strength) || strength <= 0.0D) {
            return 0;
        }
        int price = (int) (strength * multiplier(afflictionId));
        float factor = 1.0F - Math.max(-100, Math.min(100, reputation)) / 100.0F * 0.1F;
        return (int) Math.ceil(factor * price);
    }
}
