package com.opamb.barotrauma.world.shipyard;

/**
 * 试航剧本与 0-100 综合评分计算。
 */
public enum ShipyardTestScenario {
    FREE("自由试航", "自由驾驶并检验船体与系统"),
    BUOYANCY("静水浮力", "保持航行稳定 30 秒"),
    DIVE_SURFACE("下潜-上浮", "下潜至 -40m 以下再安全上浮"),
    BREACH_DRILL("破口抢险", "触发破口并在 60 秒内完成排水与控制"),
    SPEED_RUN("全速航程", "全速航行 ≥200 格计时验收");

    public final String label;
    public final String objective;

    ShipyardTestScenario(String label, String objective) {
        this.label = label;
        this.objective = objective;
    }

    public static ShipyardTestScenario byOrdinal(int ord) {
        ShipyardTestScenario[] all = values();
        return ord >= 0 && ord < all.length ? all[ord] : FREE;
    }

    public static ShipyardTestScenario byName(String name) {
        if (name == null || name.isBlank()) {
            return FREE;
        }
        for (ShipyardTestScenario s : values()) {
            if (s.name().equalsIgnoreCase(name)) {
                return s;
            }
        }
        return FREE;
    }

    public record ScoreReport(ShipyardTestScenario scenario, int totalScore,
                              int structureScore, int sealingScore, int propulsionScore,
                              long durationMs, double maxSpeed, double minDepth, double distance) {
        public String summaryText() {
            return String.format("%s · 总分 %d/100（结构 %d / 水密 %d / 动力 %d · 耗时 %.1fs · 极速 %.1f m/s · 航程 %.0f m）",
                    scenario.label, totalScore, structureScore, sealingScore, propulsionScore,
                    durationMs / 1000.0D, maxSpeed, distance);
        }
    }

    public static ScoreReport evaluate(ShipyardTestScenario scenario, boolean connected, boolean sealed,
                                       long durationMs, double maxSpeed, double minDepth, double distance) {
        int structure = connected ? 35 : 10;
        int sealing = sealed ? 35 : 15;
        int propulsion = switch (scenario) {
            case BUOYANCY -> durationMs >= 30_000L ? 30 : Math.max(10, (int) (durationMs * 30L / 30_000L));
            case DIVE_SURFACE -> minDepth <= -40.0D ? 30 : Math.max(10, (int) Math.min(30, Math.abs(minDepth) * 0.75D));
            case SPEED_RUN -> distance >= 200.0D ? 30 : Math.max(8, (int) Math.min(30, distance * 30.0D / 200.0D));
            case BREACH_DRILL -> durationMs >= 10_000L ? 28 : 18;
            default -> maxSpeed > 0.5D ? 28 : 20;
        };
        int total = Math.max(0, Math.min(100, structure + sealing + propulsion));
        return new ScoreReport(scenario, total, structure, sealing, propulsion,
                durationMs, maxSpeed, minDepth, distance);
    }
}
