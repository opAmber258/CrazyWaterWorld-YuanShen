package com.opamb.barotrauma.psychosis;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PsychosisEffectsMathTest {
    @Test
    void brownoutDimCurveStartsAndEndsCleanlyAndStaysBounded() {
        assertEquals(0.0F, PsychosisEffectsMath.brownoutDim(0.0F, 0.8, 123L));
        assertEquals(0.0F, PsychosisEffectsMath.brownoutDim(1.0F, 0.8, 123L));
        assertEquals(0.0F, PsychosisEffectsMath.brownoutDim(0.5F, 0.0, 123L));

        float mid = PsychosisEffectsMath.brownoutDim(0.45F, 0.80, 42L);
        assertTrue(mid > 0.55F && mid <= 0.90F, "欠压维持段应显著压暗且不超过上限: " + mid);

        // 镇流器回闪（progress ≈ 0.07）应明显浅于深谷（progress ≈ 0.45）
        float rebound = PsychosisEffectsMath.brownoutDim(0.07F, 0.80, 42L);
        assertTrue(rebound < mid, "起跳应具备荧光灯镇流器双闪回弹");

        // 全程任何采样点都不得越界或为 NaN
        for (int i = 0; i <= 100; i++) {
            float dim = PsychosisEffectsMath.brownoutDim(i / 100.0F, 1.5, 999L);
            assertTrue(Float.isFinite(dim) && dim >= 0.0F && dim <= 0.90F);
        }
    }

    @Test
    void telemetryOffsetsScaleWithSeverityAndEnvelopeAndStayZeroWhenInactive() {
        assertEquals(0.0, PsychosisEffectsMath.phantomReactorTempOffset(0.0F, 1.0, 5L, 1.0));
        assertEquals(0.0, PsychosisEffectsMath.phantomFissionOffset(0.0F, 1.0, 1.0));
        assertEquals(0, PsychosisEffectsMath.phantomDepthOffsetMeters(0.0F, 1.0, 5L));
        assertEquals(0.0F, PsychosisEffectsMath.phantomVitalityDrop(0.0F, 1.0));

        double tempLow = PsychosisEffectsMath.phantomReactorTempOffset(1.0F, 0.35, 10L, 0.0);
        double tempHigh = PsychosisEffectsMath.phantomReactorTempOffset(1.0F, 1.0, 10L, 0.0);
        double tempJittered = PsychosisEffectsMath.phantomReactorTempOffset(1.0F, 0.75, 10L, 0.45);
        double tempBase = PsychosisEffectsMath.phantomReactorTempOffset(1.0F, 0.75, 10L, 0.0);
        assertTrue(tempHigh > tempLow && tempLow >= 18.0 && tempHigh <= 50.0,
                "假反应堆温度偏移应贴合 0–100 面板量程: low=" + tempLow + ", high=" + tempHigh);
        double normalReactorTemp = 50.0;
        assertTrue(normalReactorTemp + tempLow > 70.0 && normalReactorTemp + tempHigh < 100.0,
                "普通读数叠加偏移后应越过 70 临界热量且保留表条余量");
        assertNotEquals(tempBase, tempJittered, "包络满载时仍应保留可见指针抖动");

        int depth = PsychosisEffectsMath.phantomDepthOffsetMeters(1.0F, 0.8, 17L);
        assertTrue(depth >= 300 && depth <= 650, "假深度漂移应明显推高深度感: " + depth);

        float vitalityDrop = PsychosisEffectsMath.phantomVitalityDrop(1.0F, 0.8);
        assertTrue(vitalityDrop >= 30.0F && vitalityDrop <= 45.0F);
    }

    @Test
    void phantomStatusIdAlwaysMapsToKnownBaroHudStatus() {
        Set<String> valid = Set.of("oxygenlow", "bleeding", "radiationsickness");
        for (long seed = -50; seed < 50; seed++) {
            assertTrue(valid.contains(PsychosisEffectsMath.phantomStatusId(seed)));
        }
    }
}
