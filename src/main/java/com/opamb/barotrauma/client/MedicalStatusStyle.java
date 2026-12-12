package com.opamb.barotrauma.client;

import com.opamb.barotrauma.medical.affliction.AfflictionType;

final class MedicalStatusStyle {
    // Content/UI/style.xml in 1.15.38.1. The supported afflictions are debuffs without IconColors overrides.
    private static final int DEBUFF_LOW = 0xFFF3A232;
    private static final int DEBUFF_MEDIUM = 0xFF9B3737;
    private static final int DEBUFF_HIGH = 0xFFE41B1B;

    private MedicalStatusStyle() {}

    static int color(AfflictionType type, double strength) {
        float position = (float) Math.sqrt(Math.max(0, Math.min(strength / type.maxStrength(), 1))) * 2f;
        return position < 1f ? BaroHud.lerpColor(DEBUFF_LOW, DEBUFF_MEDIUM, position)
                : BaroHud.lerpColor(DEBUFF_MEDIUM, DEBUFF_HIGH, position - 1f);
    }

    static boolean visibleInHud(AfflictionType type, double strength) {
        if (type == AfflictionType.STUN || !Double.isFinite(strength)) {
            return false;
        }
        // The pinned XML explicitly sets 50 for overdose. Other supported values use their
        // configured threshold or the original prefab default of max(0.05, ActivationThreshold).
        double threshold = type == AfflictionType.OPIATE_OVERDOSE ? 50
                : Math.max(type.showThreshold(), Math.max(0.05, type.activationThreshold()));
        return strength >= threshold;
    }
}
