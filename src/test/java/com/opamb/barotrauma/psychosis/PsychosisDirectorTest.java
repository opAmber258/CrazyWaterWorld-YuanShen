package com.opamb.barotrauma.psychosis;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PsychosisDirectorTest {
    @Test
    void belowThresholdNeverStartsAutomaticHallucinations() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(9.99);
        config.setFrequencyMultiplier(4.0);
        PsychosisDirector director = new PsychosisDirector(config, new Random(7));
        for (int i = 0; i < 1000; i++) {
            assertTrue(director.tick().isEmpty());
        }
        assertEquals(0, director.activeCount());
        assertEquals(PsychosisDirector.Stage.LATENT, director.stage());
    }

    @Test
    void strengthStagesMatchDesignBoundaries() {
        assertEquals(PsychosisDirector.Stage.LATENT, PsychosisDirector.Stage.forIntensity(0));
        assertEquals(PsychosisDirector.Stage.LATENT, PsychosisDirector.Stage.forIntensity(9.99));
        assertEquals(PsychosisDirector.Stage.SUSPICION, PsychosisDirector.Stage.forIntensity(10));
        assertEquals(PsychosisDirector.Stage.SUSPICION, PsychosisDirector.Stage.forIntensity(34.99));
        assertEquals(PsychosisDirector.Stage.HALLUCINATION, PsychosisDirector.Stage.forIntensity(35));
        assertEquals(PsychosisDirector.Stage.HALLUCINATION, PsychosisDirector.Stage.forIntensity(69.99));
        assertEquals(PsychosisDirector.Stage.COLLAPSE, PsychosisDirector.Stage.forIntensity(70));
        assertEquals(PsychosisDirector.Stage.COLLAPSE, PsychosisDirector.Stage.forIntensity(100));
    }

    @Test
    void automaticSelectionRespectsChannelUnlockAndFinalExpiry() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(100);
        config.setFrequencyMultiplier(4);
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            config.channel(channel).setEnabled(channel == PsychosisChannel.PERIPHERAL_SHADOW);
            if (channel == PsychosisChannel.PERIPHERAL_SHADOW) {
                config.channel(channel).setDurationTicks(20);
            }
        }
        PsychosisDirector director = new PsychosisDirector(config, new Random(12));
        boolean started = false;
        for (int i = 0; i < 400; i++) {
            started |= !director.tick().isEmpty();
            for (var effect : director.active()) {
                assertEquals(PsychosisChannel.PERIPHERAL_SHADOW, effect.channel());
            }
        }
        assertTrue(started);
        director.clearActive();
        config.setIntensity(69.99);
        for (int i = 0; i < 300; i++) {
            assertTrue(director.tick().isEmpty());
        }
        assertEquals(0, director.activeCount());
    }

    @Test
    void manualTriggerIgnoresThresholdAndCooldownAndRespectsMasterSwitch() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(0);
        PsychosisDirector director = new PsychosisDirector(config, new Random(2));
        int cooldown = director.nextAutoTicks();
        var effect = director.triggerManual(PsychosisChannel.PERIPHERAL_SHADOW);
        assertTrue(effect.isPresent());
        assertEquals(PsychosisChannel.PERIPHERAL_SHADOW, effect.get().channel());
        assertEquals(cooldown, director.nextAutoTicks());
        config.setMasterEnabled(false);
        assertTrue(director.triggerManual(PsychosisChannel.PHANTOM_AUDIO).isEmpty());
    }

    @Test
    void concurrencyIsBoundedAndManualTriggerReplacesOldest() {
        PsychosisConfig config = new PsychosisConfig();
        config.setMaxConcurrent(3);
        PsychosisDirector director = new PsychosisDirector(config, new Random(3));
        var first = director.triggerManual(PsychosisChannel.PHANTOM_AUDIO).orElseThrow();
        director.triggerManual(PsychosisChannel.PHANTOM_FLOOD);
        director.triggerManual(PsychosisChannel.PHANTOM_FIRE_SMOKE);
        director.triggerManual(PsychosisChannel.PHANTOM_SONAR);
        assertEquals(3, director.activeCount());
        assertFalse(director.active().stream().anyMatch(effect -> effect.id() == first.id()));
        config.setMaxConcurrent(6);
        for (int i = 0; i < 20; i++) {
            director.triggerManual(PsychosisChannel.VISUAL_AND_WHISPER);
        }
        assertEquals(6, director.activeCount());
        assertTrue(director.activeCount() <= PsychosisConfig.HARD_ACTIVE_CAP);

        // 降低并发上限后再手动触发：必须一次清理掉全部超额旧效果，不得停留在 6/2 或 3/2
        config.setMaxConcurrent(2);
        var afterLower = director.triggerManual(PsychosisChannel.PHANTOM_ALARM).orElseThrow();
        assertEquals(2, director.activeCount());
        assertTrue(director.active().stream().anyMatch(effect -> effect.id() == afterLower.id()));

        director.clearActive();
        assertTrue(director.active().isEmpty());
    }

    @Test
    void frequencyScalesCooldownAndUnlockedIntensityDecays() {
        PsychosisConfig slowConfig = new PsychosisConfig();
        PsychosisConfig fastConfig = new PsychosisConfig();
        slowConfig.setIntensity(100);
        fastConfig.setIntensity(100);
        fastConfig.setFrequencyMultiplier(4);
        PsychosisDirector slow = new PsychosisDirector(slowConfig, new Random(19));
        PsychosisDirector fast = new PsychosisDirector(fastConfig, new Random(19));
        assertTrue(fast.nextAutoTicks() <= slow.nextAutoTicks() / 3);
        int current = slow.nextAutoTicks();
        slowConfig.setFrequencyMultiplier(2.0);
        slow.tick();
        assertEquals(Math.max(1, Math.round(current / 2.0) - 1), slow.nextAutoTicks());

        slowConfig.setIntensity(10);
        slowConfig.setIntensityLocked(false);
        slowConfig.setNaturalDecayPerSecond(1);
        for (int i = 0; i < 20; i++) {
            slow.tick();
        }
        assertEquals(9, slowConfig.intensity(), 1.0E-8);
        fastConfig.setIntensity(10);
        fastConfig.setIntensityLocked(true);
        for (int i = 0; i < 20; i++) {
            fast.tick();
        }
        assertEquals(10, fastConfig.intensity(), 1.0E-8);
    }

    @Test
    void defaultConfigStartsDormantWithoutAutoTriggering() {
        PsychosisConfig config = new PsychosisConfig();
        assertEquals(0.0, config.intensity());
        PsychosisDirector director = new PsychosisDirector(config, new Random(11));
        for (int i = 0; i < 1000; i++) {
            assertTrue(director.tick().isEmpty());
        }
        assertEquals(0, director.activeCount());
    }

    @Test
    void contextPredicateFiltersChannelsAndDeduplicatesActiveChannel() {
        PsychosisConfig config = new PsychosisConfig();
        config.setIntensity(100.0);
        config.setFrequencyMultiplier(4.0);
        config.setMaxConcurrent(4);
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            config.channel(channel).setEnabled(channel == PsychosisChannel.PHANTOM_SONAR
                    || channel == PsychosisChannel.PHANTOM_FLOOD);
            config.channel(channel).setDurationTicks(200);
        }
        PsychosisDirector director = new PsychosisDirector(config, new Random(23));
        boolean sawFlood = false;
        for (int i = 0; i < 600; i++) {
            for (var started : director.tick(channel -> channel != PsychosisChannel.PHANTOM_SONAR)) {
                assertNotEquals(PsychosisChannel.PHANTOM_SONAR, started.channel());
                sawFlood |= started.channel() == PsychosisChannel.PHANTOM_FLOOD;
            }
            assertTrue(director.activeCount() <= 1, "同一通道不应被自动重复叠层");
        }
        assertTrue(sawFlood);
    }

    @Test
    void clearPresetAllowsResumingAutoTriggerWhenIntensityRaised() {
        PsychosisConfig config = new PsychosisConfig();
        PsychosisPreset.CLEAR.apply(config);
        config.setIntensity(80.0);
        config.setFrequencyMultiplier(4.0);
        PsychosisDirector director = new PsychosisDirector(config, new Random(31));
        boolean started = false;
        for (int i = 0; i < 500; i++) {
            if (!director.tick().isEmpty()) {
                started = true;
                break;
            }
        }
        assertTrue(started, "应用 CLEAR 后再次调高强度应能正常恢复自动触发");
    }

    @Test
    void primeAfterPresetDeliversQuickFirstBeatThenReturnsToNaturalPacing() {
        PsychosisConfig config = new PsychosisConfig();
        PsychosisPreset.SUSPICION.apply(config);
        PsychosisDirector director = new PsychosisDirector(config, new Random(41));
        director.primeAfterPreset();
        int primed = director.nextAutoTicks();
        assertTrue(primed >= 40 && primed <= 70, "预设暖机应在 2.0–3.5 秒内给出第一发反馈: " + primed);
        boolean fired = false;
        for (int i = 0; i < 80; i++) {
            if (!director.tick().isEmpty()) {
                fired = true;
                break;
            }
        }
        assertTrue(fired, "暖机时间内应触发第一发幻觉");
        assertTrue(director.nextAutoTicks() >= 200, "首触发后应恢复自然留白节奏: " + director.nextAutoTicks());

        // 高倍率预设（STRESS_TEST 3.5x）首发暖机同样必须遵守 2.0–3.5 秒（40–70 tick）下限
        PsychosisPreset.STRESS_TEST.apply(config);
        director.clearActive();
        director.primeAfterPreset();
        int stressPrimed = director.nextAutoTicks();
        assertTrue(stressPrimed >= 40 && stressPrimed <= 70,
                "STRESS_TEST 首发暖机不得低于 2 秒下限: " + stressPrimed);
    }
}
