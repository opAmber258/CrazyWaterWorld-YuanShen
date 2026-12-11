package com.opamb.barotrauma.psychosis;

/**
 * 假电压跌落（Brownout）与假仪表读数（Telemetry）的纯数学曲线，零 Minecraft 依赖。
 */
public final class PsychosisEffectsMath {
    private static final String[] PHANTOM_STATUS_IDS = {
            "oxygenlow",
            "bleeding",
            "radiationsickness"
    };

    private PsychosisEffectsMath() {
    }

    /**
     * 模拟潜艇荧光灯欠压频闪：起跳双闪跌落 -> 欠压微抖维持 -> 启辉器闪亮恢复。
     * 返回值位于 {@code [0, 0.90]}，表示光图压暗比例（0 = 正常，0.88 = 近乎停电）。
     */
    public static float brownoutDim(float progress, double maxDepth, long seed) {
        if (progress <= 0.0F || progress >= 1.0F || !Double.isFinite(maxDepth) || maxDepth <= 0.0) {
            return 0.0F;
        }
        double clampedDepth = Math.max(0.0, Math.min(0.90, maxDepth));
        double phase = (seed & 255L) * 0.07;
        double shape;
        if (progress < 0.05F) {
            // 第一下瞬间电压骤降
            shape = (progress / 0.05F) * 0.82;
        } else if (progress < 0.09F) {
            // 镇流器短暂回闪
            double t = (progress - 0.05F) / 0.04F;
            shape = 0.82 - Math.sin(t * Math.PI) * 0.52;
        } else if (progress < 0.14F) {
            // 彻底跌入欠压谷底
            double t = (progress - 0.09F) / 0.05F;
            shape = 0.82 + t * 0.18;
        } else if (progress < 0.78F) {
            // 欠压维持段：叠加高频微弱电流颤动
            double ripple = Math.sin(progress * 44.0 + phase) * 0.055
                    + Math.sin(progress * 113.0 + phase * 1.7) * 0.025;
            shape = Math.max(0.45, Math.min(1.0, 0.95 + ripple));
        } else if (progress < 0.88F) {
            // 启辉器尝试重启：闪回一半又暗一下
            double t = (progress - 0.78F) / 0.10F;
            shape = 0.92 * (1.0 - t) + Math.sin(t * Math.PI * 2.0) * 0.22;
        } else {
            // 平滑回满
            double t = (progress - 0.88F) / 0.12F;
            shape = (1.0 - t) * 0.35;
        }
        return (float) Math.max(0.0, Math.min(0.90, shape * clampedDepth));
    }

    /** 反应堆假温度漂移（面板 0–100 量程）：足以把正常 45–55 读数推过 70 点亮临界热量，同时保留表条可见抖动。 */
    public static double phantomReactorTempOffset(float envelope, double severity, long seed, double seconds) {
        if (envelope <= 0.0F || severity <= 0.0) {
            return 0.0;
        }
        double sev = clampUnit(severity);
        double jitter = 0.84 + 0.16 * Math.sin(seconds * 5.2 + (seed & 63L));
        return (20.0 + 24.0 * sev) * envelope * jitter;
    }

    /** 反应堆裂变速率假指针抖动（百分比点）。 */
    public static double phantomFissionOffset(float envelope, double severity, double seconds) {
        if (envelope <= 0.0F || severity <= 0.0) {
            return 0.0;
        }
        double sev = clampUnit(severity);
        return (14.0 + 22.0 * sev) * envelope * (0.75 + 0.25 * Math.sin(seconds * 6.8));
    }

    /** 声纳/导航终端假深度虚报（米，正值代表显得更深）。 */
    public static int phantomDepthOffsetMeters(float envelope, double severity, long seed) {
        if (envelope <= 0.0F || severity <= 0.0) {
            return 0;
        }
        double sev = clampUnit(severity);
        double variance = 0.85 + ((seed & 31L) / 31.0) * 0.30;
        return (int) Math.round((200.0 + 340.0 * sev) * envelope * variance);
    }

    /** 右下角潜渊症 HUD 的假活力跌落值（0..44），只改显示不改真实生命值。 */
    public static float phantomVitalityDrop(float envelope, double severity) {
        if (envelope <= 0.0F || severity <= 0.0) {
            return 0.0F;
        }
        double sev = clampUnit(severity);
        return (float) ((16.0 + 26.0 * sev) * envelope);
    }

    /** 假状态图标 ID（复用 BaroHud 既有真实图标样式）。 */
    public static String phantomStatusId(long seed) {
        return PHANTOM_STATUS_IDS[Math.floorMod((int) seed, PHANTOM_STATUS_IDS.length)];
    }

    private static double clampUnit(double value) {
        return Double.isFinite(value) ? Math.max(0.0, Math.min(1.0, value)) : 0.0;
    }
}
