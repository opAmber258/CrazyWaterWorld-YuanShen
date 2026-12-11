package com.opamb.barotrauma.psychosis;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.EnumMap;
import java.util.Map;

/** 客户端调试配置；不写入世界存档，也不参与服务端模拟。 */
public final class PsychosisConfig {
    public static final double MAX_INTENSITY = 100.0;
    public static final double AUTO_TRIGGER_THRESHOLD = 10.0;
    public static final int MAX_CONCURRENT = 6;
    public static final int HARD_ACTIVE_CAP = 8;

    private final EnumMap<PsychosisChannel, ChannelSettings> channels =
            new EnumMap<>(PsychosisChannel.class);

    private double intensity;
    private boolean intensityLocked = true;
    private boolean masterEnabled = true;
    private boolean autoCloseEditor = true;
    private double frequencyMultiplier = 1.0;
    private int maxConcurrent = 3;
    private double naturalDecayPerSecond = 0.35;

    public PsychosisConfig() {
        resetDefaults();
    }

    public void resetDefaults() {
        // 默认静默（0%），避免创造模式或管理员进入任意世界时未经操作就自动发作。
        intensity = 0.0;
        intensityLocked = true;
        masterEnabled = true;
        autoCloseEditor = true;
        frequencyMultiplier = 1.0;
        maxConcurrent = 3;
        naturalDecayPerSecond = 0.35;
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            ChannelSettings settings = channels.computeIfAbsent(channel, ignored -> new ChannelSettings());
            settings.enabled = true;
            settings.weight = channel.defaultWeight();
            settings.durationTicks = channel.defaultDurationTicks();
            settings.parameter = channel.defaultParameter();
        }
    }

    public ChannelSettings channel(PsychosisChannel channel) {
        return channels.get(channel);
    }

    public double intensity() {
        return intensity;
    }

    public void setIntensity(double value) {
        intensity = clampFinite(value, 0.0, MAX_INTENSITY);
    }

    public boolean intensityLocked() {
        return intensityLocked;
    }

    public void setIntensityLocked(boolean value) {
        intensityLocked = value;
    }

    public boolean masterEnabled() {
        return masterEnabled;
    }

    public void setMasterEnabled(boolean value) {
        masterEnabled = value;
    }

    public boolean autoCloseEditor() {
        return autoCloseEditor;
    }

    public void setAutoCloseEditor(boolean value) {
        autoCloseEditor = value;
    }

    public double frequencyMultiplier() {
        return frequencyMultiplier;
    }

    public void setFrequencyMultiplier(double value) {
        frequencyMultiplier = clampFinite(value, 0.25, 4.0);
    }

    public int maxConcurrent() {
        return maxConcurrent;
    }

    public void setMaxConcurrent(int value) {
        maxConcurrent = Math.max(1, Math.min(MAX_CONCURRENT, value));
    }

    public double naturalDecayPerSecond() {
        return naturalDecayPerSecond;
    }

    public void setNaturalDecayPerSecond(double value) {
        naturalDecayPerSecond = clampFinite(value, 0.0, 10.0);
    }

    /** 导出为可直接交给外部调参工具阅读的 JSON。 */
    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("schema", 1);
        root.addProperty("intensity", intensity);
        root.addProperty("intensityLocked", intensityLocked);
        root.addProperty("masterEnabled", masterEnabled);
        root.addProperty("autoCloseEditor", autoCloseEditor);
        root.addProperty("frequencyMultiplier", frequencyMultiplier);
        root.addProperty("maxConcurrent", maxConcurrent);
        root.addProperty("naturalDecayPerSecond", naturalDecayPerSecond);
        JsonArray list = new JsonArray();
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            ChannelSettings settings = channel(channel);
            JsonObject entry = new JsonObject();
            entry.addProperty("id", channel.id());
            entry.addProperty("enabled", settings.enabled());
            entry.addProperty("weight", settings.weight());
            entry.addProperty("durationTicks", settings.durationTicks());
            entry.addProperty("parameter", settings.parameter());
            list.add(entry);
        }
        root.add("channels", list);
        return root.toString();
    }

    private static double clampFinite(double value, double min, double max) {
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }

    /** 每条通道共用权重、寿命和一个按通道解释的归一化参数。 */
    public static final class ChannelSettings {
        private boolean enabled = true;
        private double weight = 1.0;
        private int durationTicks = 100;
        private double parameter = 0.5;

        public boolean enabled() {
            return enabled;
        }

        public void setEnabled(boolean value) {
            enabled = value;
        }

        public double weight() {
            return weight;
        }

        public void setWeight(double value) {
            weight = clampFinite(value, 0.0, 4.0);
        }

        public int durationTicks() {
            return durationTicks;
        }

        public void setDurationTicks(int value) {
            durationTicks = Math.max(20, Math.min(400, value));
        }

        public double parameter() {
            return parameter;
        }

        public void setParameter(double value) {
            parameter = clampFinite(value, 0.0, 1.0);
        }

        public double brownoutDepth() {
            return 0.30 + parameter * 0.58;
        }

        public double telemetrySeverity() {
            return 0.35 + parameter * 0.65;
        }

        public double floodHeight() {
            return 0.35 + parameter * 1.65;
        }

        public int sonarTargets() {
            return 1 + Math.min(2, (int) Math.floor(parameter * 3.0));
        }

        public double shadowOffsetDegrees() {
            return 38.0 + parameter * 30.0;
        }

        public int shadowVanishTicks() {
            return PeripheralShadowMath.DEFAULT_VANISH_TICKS;
        }
    }

    /** 给单测和筛选器用的只读视图，避免外部替换 EnumMap。 */
    public Map<PsychosisChannel, ChannelSettings> channels() {
        return java.util.Collections.unmodifiableMap(channels);
    }
}
