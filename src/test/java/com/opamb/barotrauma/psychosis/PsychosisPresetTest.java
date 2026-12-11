package com.opamb.barotrauma.psychosis;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PsychosisPresetTest {
    @Test
    void allTenPresetsProduceBoundedValidConfigurations() {
        assertEquals(10, PsychosisPreset.values().length);
        for (PsychosisPreset preset : PsychosisPreset.values()) {
            PsychosisConfig config = new PsychosisConfig();
            preset.apply(config);
            assertTrue(config.intensity() >= 0 && config.intensity() <= 100);
            assertTrue(config.frequencyMultiplier() >= 0.25 && config.frequencyMultiplier() <= 4);
            assertTrue(config.maxConcurrent() >= 1 && config.maxConcurrent() <= 6);
            assertEquals(10, config.channels().size());
            for (var entry : config.channels().entrySet()) {
                var settings = entry.getValue();
                assertTrue(settings.weight() >= 0 && settings.weight() <= 4);
                assertTrue(settings.durationTicks() >= 20 && settings.durationTicks() <= 400);
                assertTrue(settings.parameter() >= 0 && settings.parameter() <= 1);
                if (preset != PsychosisPreset.CLEAR && settings.enabled() && settings.weight() > 0) {
                    assertTrue(config.intensity() + 1.0E-6 >= entry.getKey().unlockIntensity(),
                            () -> preset + " enables locked channel " + entry.getKey());
                }
            }
        }
    }

    @Test
    void clearSuspicionAndStressPresetsHaveDistinctSemantics() {
        PsychosisConfig config = new PsychosisConfig();
        PsychosisPreset.CLEAR.apply(config);
        assertEquals(0, config.intensity());
        assertTrue(config.channels().values().stream().allMatch(settings -> settings.enabled() && settings.weight() > 0));

        PsychosisPreset.SUSPICION.apply(config);
        assertEquals(28, config.intensity());
        assertEnabled(config, 3, PsychosisChannel.PHANTOM_AUDIO,
                PsychosisChannel.PHANTOM_TELEMETRY, PsychosisChannel.VISUAL_AND_WHISPER);

        PsychosisPreset.STRESS_TEST.apply(config);
        assertEquals(100, config.intensity());
        assertEquals(3.5, config.frequencyMultiplier());
        assertEquals(5, config.maxConcurrent());
        assertEquals(10, config.channels().values().stream().filter(PsychosisConfig.ChannelSettings::enabled).count());
    }

    @Test
    void newPresetsHaveDistinctChannelSemantics() {
        PsychosisConfig config = new PsychosisConfig();
        PsychosisPreset.INSTRUMENT_DRIFT.apply(config);
        assertEnabled(config, 3, PsychosisChannel.PHANTOM_TELEMETRY,
                PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_AUDIO);
        assertFalse(config.channel(PsychosisChannel.PERIPHERAL_SHADOW).enabled());
        assertFalse(config.channel(PsychosisChannel.VISUAL_AND_WHISPER).enabled());

        PsychosisPreset.ELECTRICAL_FAULT.apply(config);
        assertEnabled(config, 5, PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_FIRE_SMOKE,
                PsychosisChannel.PHANTOM_TELEMETRY, PsychosisChannel.PHANTOM_ALARM,
                PsychosisChannel.PHANTOM_AUDIO);
        assertFalse(config.channel(PsychosisChannel.VISUAL_AND_WHISPER).enabled());

        PsychosisPreset.SONAR_CONTACTS.apply(config);
        assertEnabled(config, 3, PsychosisChannel.PHANTOM_SONAR,
                PsychosisChannel.PHANTOM_TELEMETRY, PsychosisChannel.PHANTOM_AUDIO);
        assertEquals(220, config.channel(PsychosisChannel.PHANTOM_SONAR).durationTicks());
        assertEquals(3, config.channel(PsychosisChannel.PHANTOM_SONAR).sonarTargets());

        PsychosisPreset.GHOST_FLOOD.apply(config);
        assertEnabled(config, 4, PsychosisChannel.PHANTOM_FLOOD, PsychosisChannel.PHANTOM_BREACH,
                PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_AUDIO);
        assertFalse(config.channel(PsychosisChannel.PHANTOM_SONAR).enabled());

        PsychosisPreset.CASCADE_DRILL.apply(config);
        assertEnabled(config, 7, PsychosisChannel.PHANTOM_BROWNOUT, PsychosisChannel.PHANTOM_TELEMETRY,
                PsychosisChannel.PHANTOM_FLOOD, PsychosisChannel.PHANTOM_FIRE_SMOKE,
                PsychosisChannel.PHANTOM_ALARM, PsychosisChannel.PHANTOM_BREACH,
                PsychosisChannel.PHANTOM_AUDIO);
        assertEquals(4, config.maxConcurrent());
        assertEquals(1.75, config.frequencyMultiplier());

        PsychosisPreset.ABYSSAL_GAZE.apply(config);
        assertEnabled(config, 4, PsychosisChannel.PERIPHERAL_SHADOW, PsychosisChannel.PHANTOM_BROWNOUT,
                PsychosisChannel.VISUAL_AND_WHISPER, PsychosisChannel.PHANTOM_AUDIO);
        assertEquals(3, config.maxConcurrent());

        PsychosisPreset.DECAY_CYCLE.apply(config);
        assertEquals(88, config.intensity());
        assertFalse(config.intensityLocked());
        assertEquals(1.2, config.naturalDecayPerSecond(), 1.0E-8);
        assertEquals(10, config.channels().values().stream().filter(PsychosisConfig.ChannelSettings::enabled).count());
    }

    @Test
    void presetPagesAreStableAndClamped() {
        assertEquals(2, PsychosisPreset.pageCount());
        assertEquals(10, java.util.Arrays.stream(PsychosisPreset.values()).map(PsychosisPreset::id).distinct().count());
        assertEquals(PsychosisPreset.CLEAR, PsychosisPreset.at(0, 0));
        assertEquals(PsychosisPreset.GHOST_FLOOD, PsychosisPreset.at(1, 0));
        assertEquals(PsychosisPreset.STRESS_TEST, PsychosisPreset.at(1, 4));
        assertEquals(PsychosisPreset.CLEAR, PsychosisPreset.at(-10, 0));
        assertEquals(PsychosisPreset.STRESS_TEST, PsychosisPreset.at(99, 4));
        assertEquals(0, PsychosisPreset.clampPage(-1));
        assertEquals(1, PsychosisPreset.clampPage(9));
        assertThrows(IndexOutOfBoundsException.class, () -> PsychosisPreset.at(0, 5));
    }

    private static void assertEnabled(PsychosisConfig config, int count, PsychosisChannel... channels) {
        assertEquals(count, config.channels().values().stream()
                .filter(PsychosisConfig.ChannelSettings::enabled).count());
        for (PsychosisChannel channel : channels) {
            assertTrue(config.channel(channel).enabled());
        }
    }

    @Test
    void jsonExportContainsGlobalsAndAllChannels() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(62);
        config.channel(PsychosisChannel.PHANTOM_FLOOD).setParameter(0.8);
        JsonObject root = JsonParser.parseString(config.toJson()).getAsJsonObject();
        assertEquals(1, root.get("schema").getAsInt());
        assertEquals(62, root.get("intensity").getAsDouble());
        assertEquals(3, root.get("maxConcurrent").getAsInt());
        assertEquals(10, root.getAsJsonArray("channels").size());
        assertEquals("phantom_audio", root.getAsJsonArray("channels").get(0).getAsJsonObject().get("id").getAsString());
    }

    @Test
    void resetDefaultsRestoresEveryGlobalAndChannelSetting() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(100);
        config.setFrequencyMultiplier(4);
        config.setMaxConcurrent(6);
        config.setMasterEnabled(false);
        config.channel(PsychosisChannel.PHANTOM_AUDIO).setEnabled(false);
        config.channel(PsychosisChannel.PHANTOM_AUDIO).setWeight(0);
        config.resetDefaults();
        assertEquals(0, config.intensity());
        assertEquals(1, config.frequencyMultiplier());
        assertEquals(3, config.maxConcurrent());
        assertTrue(config.masterEnabled());
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            assertTrue(config.channel(channel).enabled());
            assertEquals(channel.defaultWeight(), config.channel(channel).weight());
            assertEquals(channel.defaultDurationTicks(), config.channel(channel).durationTicks());
            assertEquals(channel.defaultParameter(), config.channel(channel).parameter());
        }
    }
}
