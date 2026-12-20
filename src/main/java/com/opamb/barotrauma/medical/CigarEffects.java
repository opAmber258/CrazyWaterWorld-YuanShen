package com.opamb.barotrauma.medical;

/** 单次连续使用，时间单位为游戏刻。 */
public final class CigarEffects {
    public static final int DURABILITY = 30;
    public static final int RESISTANCE = 25;
    public static final int RELIEF = 5;

    private CigarEffects() {}

    public static double relieve(double intensity) {
        return Math.max(0, intensity - RELIEF);
    }

    public static boolean consumeAt(int ticks) {
        return ticks > 0 && ticks % 20 == 0;
    }

    /** 按出射方向分档，碰墙后不重新分档。 */
    public static double rangeScale(double forwardCosine) {
        return forwardCosine >= Math.sqrt(0.5) - 1.0e-7 ? 2.0 : 1.5;
    }

    public static float tremor(float held) {
        if (held < 20) return 0;
        return 0.10f + 0.90f * Math.min(1, (held - 20) / 80);
    }

    public static float afterTremor(float held, float elapsed) {
        if (held < 20 || elapsed >= 40) return 0;
        return 0.10f + (tremor(held) - 0.10f) * Math.max(0, 1 - elapsed / 20);
    }

    public record Breath(float intensity, int count, int emissionTicks, int totalTicks) {
        public int emitAt(int tick) {
            return (tick + 1) * count / emissionTicks - tick * count / emissionTicks;
        }
    }

    public static Breath breath(int held) {
        float t = Math.max(0, Math.min(1, (held - 40) / 260f));
        return new Breath(t, 2 + Math.round(718 * t * t), 1 + Math.round(59 * t),
                20 + Math.round(140 * t));
    }
}
