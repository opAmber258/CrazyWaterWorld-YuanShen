package com.opamb.barotrauma.psychosis;

import java.util.Locale;

/** 十类只在本地玩家面前成立的幻觉。 */
public enum PsychosisChannel {
    PHANTOM_AUDIO("phantom_audio", 10.0, 60, 1.00, 0.65),
    PHANTOM_TELEMETRY("phantom_telemetry", 25.0, 140, 0.95, 0.70),
    PHANTOM_BROWNOUT("phantom_brownout", 35.0, 65, 0.90, 0.72),
    PHANTOM_FLOOD("phantom_flood", 35.0, 160, 0.85, 0.62),
    PHANTOM_FIRE_SMOKE("phantom_fire_smoke", 35.0, 150, 0.80, 0.68),
    PHANTOM_SONAR("phantom_sonar", 35.0, 200, 0.55, 0.50),
    PHANTOM_ALARM("phantom_alarm", 35.0, 70, 0.48, 0.70),
    PERIPHERAL_SHADOW("peripheral_shadow", 70.0, 140, 0.70, 0.35),
    PHANTOM_BREACH("phantom_breach", 70.0, 180, 0.58, 0.70),
    VISUAL_AND_WHISPER("visual_and_whisper", 10.0, 120, 0.90, 0.55);

    private final String id;
    private final double unlockIntensity;
    private final int defaultDurationTicks;
    private final double defaultWeight;
    private final double defaultParameter;

    PsychosisChannel(String id, double unlockIntensity, int defaultDurationTicks,
                     double defaultWeight, double defaultParameter) {
        this.id = id;
        this.unlockIntensity = unlockIntensity;
        this.defaultDurationTicks = defaultDurationTicks;
        this.defaultWeight = defaultWeight;
        this.defaultParameter = defaultParameter;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "psychosis.channel." + id;
    }

    public double unlockIntensity() {
        return unlockIntensity;
    }

    public int defaultDurationTicks() {
        return defaultDurationTicks;
    }

    public double defaultWeight() {
        return defaultWeight;
    }

    public double defaultParameter() {
        return defaultParameter;
    }

    public static PsychosisChannel byId(String id) {
        if (id != null) {
            for (PsychosisChannel channel : values()) {
                if (channel.id.equals(id.toLowerCase(Locale.ROOT))) {
                    return channel;
                }
            }
        }
        return null;
    }
}
