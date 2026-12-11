package com.opamb.barotrauma.psychosis;

/**
 * 十套用于实机调参的潜艇情景预设，不保存到世界。
 * 第一页（0–4）：清空与日常/中度情景；第二页（5–9）：重度/病程回落/全开压测。
 */
public enum PsychosisPreset {
    CLEAR("clear", 0.0, 1.00, 2),
    SUSPICION("suspicion", 28.0, 1.00, 2),
    INSTRUMENT_DRIFT("instrument_drift", 45.0, 1.10, 2),
    ELECTRICAL_FAULT("electrical_fault", 50.0, 1.15, 3),
    SONAR_CONTACTS("sonar_contacts", 58.0, 1.25, 2),
    GHOST_FLOOD("ghost_flood", 70.0, 1.25, 3),
    CASCADE_DRILL("cascade_drill", 82.0, 1.75, 4),
    ABYSSAL_GAZE("abyssal_gaze", 88.0, 1.35, 3),
    DECAY_CYCLE("decay_cycle", 88.0, 1.30, 3),
    STRESS_TEST("stress_test", 100.0, 3.50, 5);

    public static final int PAGE_SIZE = 5;

    public static int pageCount() {
        return (values().length + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    public static PsychosisPreset at(int page, int slot) {
        if (slot < 0 || slot >= PAGE_SIZE) {
            throw new IndexOutOfBoundsException("preset slot " + slot);
        }
        int index = Math.max(0, Math.min(pageCount() - 1, page)) * PAGE_SIZE + slot;
        return index < values().length ? values()[index] : null;
    }

    public static int clampPage(int page) {
        return Math.max(0, Math.min(pageCount() - 1, page));
    }

    private final String id;
    private final double intensity;
    private final double frequency;
    private final int maxConcurrent;

    PsychosisPreset(String id, double intensity, double frequency, int maxConcurrent) {
        this.id = id;
        this.intensity = intensity;
        this.frequency = frequency;
        this.maxConcurrent = maxConcurrent;
    }

    public String id() {
        return id;
    }

    public String translationKey() {
        return "psychosis.preset." + id;
    }

    public String descriptionKey() {
        return "psychosis.preset." + id + ".desc";
    }

    public void apply(PsychosisConfig config) {
        config.resetDefaults();
        config.setIntensity(intensity);
        config.setFrequencyMultiplier(frequency);
        config.setMaxConcurrent(maxConcurrent);
        switch (this) {
            case CLEAR -> {
                // 只把强度归零并保持默认通道权重，避免点完“清空”再拉高强度滑块后永久哑火。
                config.setMasterEnabled(true);
            }
            case SUSPICION -> {
                only(config, PsychosisChannel.PHANTOM_AUDIO, PsychosisChannel.PHANTOM_TELEMETRY,
                        PsychosisChannel.VISUAL_AND_WHISPER);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(2.2);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setWeight(0.55);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setParameter(0.35);
                config.channel(PsychosisChannel.VISUAL_AND_WHISPER).setWeight(0.65);
                config.channel(PsychosisChannel.VISUAL_AND_WHISPER).setParameter(0.35);
            }
            case INSTRUMENT_DRIFT -> {
                // 纯硬核工业、零灵异黑影与独白字幕：聚焦仪表漂移、轻度压暗与异响。
                only(config, PsychosisChannel.PHANTOM_TELEMETRY, PsychosisChannel.PHANTOM_BROWNOUT,
                        PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setWeight(2.6);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setParameter(0.78);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setWeight(1.2);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setParameter(0.55);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.7);
            }
            case ELECTRICAL_FAULT -> {
                only(config, PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_FIRE_SMOKE,
                        PsychosisChannel.PHANTOM_TELEMETRY, PsychosisChannel.PHANTOM_ALARM,
                        PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setWeight(2.6);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setParameter(0.80);
                config.channel(PsychosisChannel.PHANTOM_FIRE_SMOKE).setWeight(2.2);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setWeight(1.5);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setParameter(0.75);
                config.channel(PsychosisChannel.PHANTOM_ALARM).setWeight(1.0);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.6);
            }
            case SONAR_CONTACTS -> {
                only(config, PsychosisChannel.PHANTOM_SONAR, PsychosisChannel.PHANTOM_TELEMETRY,
                        PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PHANTOM_SONAR).setWeight(3.0);
                config.channel(PsychosisChannel.PHANTOM_SONAR).setParameter(0.80);
                config.channel(PsychosisChannel.PHANTOM_SONAR).setDurationTicks(220);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setWeight(1.8);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setParameter(0.80);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.8);
            }
            case GHOST_FLOOD -> {
                // 沉船三位一体错觉：假裂纹 + 假进水 + 假电压跌落 + 门/水压声。
                only(config, PsychosisChannel.PHANTOM_FLOOD, PsychosisChannel.PHANTOM_BREACH,
                        PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PHANTOM_FLOOD).setWeight(2.6);
                config.channel(PsychosisChannel.PHANTOM_FLOOD).setParameter(0.78);
                config.channel(PsychosisChannel.PHANTOM_FLOOD).setDurationTicks(200);
                config.channel(PsychosisChannel.PHANTOM_BREACH).setWeight(1.6);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setWeight(1.2);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.8);
            }
            case CASCADE_DRILL -> {
                // 高烈度全船工业危机：停电/仪表/进水/烟火/警报/裂纹复合演练，不开黑影与独白。
                only(config, PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_TELEMETRY,
                        PsychosisChannel.PHANTOM_FLOOD, PsychosisChannel.PHANTOM_FIRE_SMOKE,
                        PsychosisChannel.PHANTOM_ALARM, PsychosisChannel.PHANTOM_BREACH,
                        PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setWeight(1.5);
                config.channel(PsychosisChannel.PHANTOM_TELEMETRY).setWeight(1.4);
                config.channel(PsychosisChannel.PHANTOM_FLOOD).setWeight(1.5);
                config.channel(PsychosisChannel.PHANTOM_FIRE_SMOKE).setWeight(1.3);
                config.channel(PsychosisChannel.PHANTOM_ALARM).setWeight(1.2);
                config.channel(PsychosisChannel.PHANTOM_BREACH).setWeight(1.2);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.8);
            }
            case ABYSSAL_GAZE -> {
                // 昏暗压迫感：重度停电压暗 + 余光黑影 + 轻度幻听与异响。
                only(config, PsychosisChannel.PERIPHERAL_SHADOW, PsychosisChannel.PHANTOM_BROWNOUT,
                        PsychosisChannel.VISUAL_AND_WHISPER, PsychosisChannel.PHANTOM_AUDIO);
                config.channel(PsychosisChannel.PERIPHERAL_SHADOW).setWeight(2.5);
                config.channel(PsychosisChannel.PERIPHERAL_SHADOW).setDurationTicks(160);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setWeight(1.4);
                config.channel(PsychosisChannel.PHANTOM_BROWNOUT).setParameter(0.84);
                config.channel(PsychosisChannel.VISUAL_AND_WHISPER).setWeight(1.4);
                config.channel(PsychosisChannel.VISUAL_AND_WHISPER).setParameter(0.82);
                config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0.9);
            }
            case DECAY_CYCLE -> {
                // 自然病程回落：从 88% 重度按 1.2%/s 自然退潮至 0%，约 73 秒走完四阶段自动退场。
                config.setIntensityLocked(false);
                config.setNaturalDecayPerSecond(1.20);
            }
            case STRESS_TEST -> {
                // 保留 resetDefaults 打开的十个通道，只提高并发和导演频率。
            }
        }
    }

    private static void only(PsychosisConfig config, PsychosisChannel... enabled) {
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            config.channel(channel).setEnabled(false);
        }
        for (PsychosisChannel channel : enabled) {
            config.channel(channel).setEnabled(true);
        }
    }
}
