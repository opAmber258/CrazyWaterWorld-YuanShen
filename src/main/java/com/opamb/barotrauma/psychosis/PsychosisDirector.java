package com.opamb.barotrauma.psychosis;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;

/**
 * 客户端幻觉导演：只决定何时出现幻觉，不读取或改写任何世界状态。
 * 所有时间单位为客户端 tick（20 tick = 1 秒）。
 */
public final class PsychosisDirector {
    private final PsychosisConfig config;
    private final Random random;
    private final List<ActiveHallucination> active = new ArrayList<>();
    private int nextAutoTicks = 60;
    private int nextId = 1;
    private double lastFrequencyMultiplier;

    public PsychosisDirector(PsychosisConfig config) {
        this(config, new Random(0x50535943484F5349L));
    }

    public PsychosisDirector(PsychosisConfig config, Random random) {
        this.config = config;
        this.random = random;
        this.lastFrequencyMultiplier = config.frequencyMultiplier();
        scheduleNextAuto();
    }

    /** 推进一 tick（无语境过滤，保留给纯逻辑测试）。 */
    public List<ActiveHallucination> tick() {
        return tick(channel -> true);
    }

    /** 推进一 tick，按实时语境过滤候选通道并做同通道去重，返回本次新开始的自动幻觉。 */
    public List<ActiveHallucination> tick(Predicate<PsychosisChannel> contextEligible) {
        if (Double.compare(lastFrequencyMultiplier, config.frequencyMultiplier()) != 0) {
            nextAutoTicks = Math.max(1, (int) Math.round(
                    nextAutoTicks * lastFrequencyMultiplier / config.frequencyMultiplier()));
            lastFrequencyMultiplier = config.frequencyMultiplier();
        }
        Iterator<ActiveHallucination> iterator = active.iterator();
        while (iterator.hasNext()) {
            ActiveHallucination effect = iterator.next();
            if (effect.remainingTicks() <= 1) {
                iterator.remove();
            } else {
                effect.remainingTicks--;
            }
        }

        if (!config.intensityLocked() && config.intensity() > 0.0) {
            config.setIntensity(config.intensity() - config.naturalDecayPerSecond() / 20.0);
        }
        if (!config.masterEnabled() || config.intensity() < PsychosisConfig.AUTO_TRIGGER_THRESHOLD) {
            return List.of();
        }
        if (active.size() >= config.maxConcurrent()) {
            return List.of();
        }
        if (--nextAutoTicks > 0) {
            return List.of();
        }
        Optional<ActiveHallucination> started = startRandom(contextEligible);
        if (started.isPresent()) {
            scheduleNextAuto();
            return List.of(started.get());
        }
        // 当前语境下暂无合适候选时短间隔复查，避免空等一整轮长冷却。
        nextAutoTicks = Math.max(10, (int) Math.round(40.0 / config.frequencyMultiplier()));
        lastFrequencyMultiplier = config.frequencyMultiplier();
        return List.of();
    }

    /** 单点测试不受随机冷却、强度阶段和通道启用状态限制，但仍受总开关与有界并发约束。 */
    public Optional<ActiveHallucination> triggerManual(PsychosisChannel channel) {
        if (!config.masterEnabled()) {
            return Optional.empty();
        }
        if (active.size() >= config.maxConcurrent()) {
            active.remove(0);
        }
        ActiveHallucination effect = create(channel);
        active.add(effect);
        return Optional.of(effect);
    }

    public void clearActive() {
        active.clear();
        scheduleNextAuto();
    }

    /**
     * 切换非空预设后的短暖机（约 2–3.5 秒），避免切完预设干等半分钟才有第一发反馈；
     * 首轮触发后自动恢复该预设正常的留白冷却节奏。
     */
    public void primeAfterPreset() {
        double warmup = 40.0 + random.nextInt(31);
        double scale = Math.max(1.0, config.frequencyMultiplier() * 0.75);
        nextAutoTicks = Math.max(15, (int) Math.round(warmup / scale));
        lastFrequencyMultiplier = config.frequencyMultiplier();
    }

    public boolean cancel(int id) {
        return active.removeIf(effect -> effect.id() == id);
    }

    public int cancelChannel(PsychosisChannel channel) {
        int before = active.size();
        active.removeIf(effect -> effect.channel() == channel);
        return before - active.size();
    }

    public List<ActiveHallucination> active() {
        return List.copyOf(active);
    }

    public int activeCount() {
        return active.size();
    }

    public int nextAutoTicks() {
        return nextAutoTicks;
    }

    public Stage stage() {
        return Stage.forIntensity(config.intensity());
    }

    private Optional<ActiveHallucination> startRandom(Predicate<PsychosisChannel> contextEligible) {
        double totalWeight = 0.0;
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            if (isAutoCandidate(channel, contextEligible)) {
                totalWeight += config.channel(channel).weight();
            }
        }
        if (totalWeight <= 0.0) {
            return Optional.empty();
        }
        double roll = random.nextDouble() * totalWeight;
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            if (!isAutoCandidate(channel, contextEligible)) {
                continue;
            }
            roll -= config.channel(channel).weight();
            if (roll <= 0.0) {
                active.add(create(channel));
                return Optional.of(active.get(active.size() - 1));
            }
        }
        return Optional.empty();
    }

    private boolean isAutoCandidate(PsychosisChannel channel, Predicate<PsychosisChannel> contextEligible) {
        return isUnlocked(channel)
                && !hasActive(channel)
                && (contextEligible == null || contextEligible.test(channel));
    }

    private boolean hasActive(PsychosisChannel channel) {
        for (ActiveHallucination effect : active) {
            if (effect.channel() == channel) {
                return true;
            }
        }
        return false;
    }

    private boolean isUnlocked(PsychosisChannel channel) {
        return config.channel(channel).enabled()
                && config.intensity() + 1.0E-6 >= channel.unlockIntensity()
                && config.channel(channel).weight() > 0.0;
    }

    private ActiveHallucination create(PsychosisChannel channel) {
        int duration = config.channel(channel).durationTicks();
        return new ActiveHallucination(nextId++, channel, duration, random.nextLong());
    }

    private void scheduleNextAuto() {
        // 拉开留白：10% 约 22–45s，55% 约 15–30s，100% 约 8–16s；编辑器可调 4x 加速测试。
        double intensityFactor = 1.50 - Math.min(1.0, config.intensity() / 100.0) * 1.00;
        double base = (320.0 + random.nextInt(320)) * intensityFactor;
        nextAutoTicks = Math.max(10, (int) Math.round(base / config.frequencyMultiplier()));
        lastFrequencyMultiplier = config.frequencyMultiplier();
    }

    public enum Stage {
        LATENT,
        SUSPICION,
        HALLUCINATION,
        COLLAPSE;

        public static Stage forIntensity(double intensity) {
            if (intensity < 10.0) {
                return LATENT;
            }
            if (intensity < 35.0) {
                return SUSPICION;
            }
            if (intensity < 70.0) {
                return HALLUCINATION;
            }
            return COLLAPSE;
        }
    }

    /** 运行时仅保留有界的小值对象；世界坐标由客户端效果层按 id 关联。 */
    public static final class ActiveHallucination {
        private final int id;
        private final PsychosisChannel channel;
        private final int totalTicks;
        private final long seed;
        private int remainingTicks;

        private ActiveHallucination(int id, PsychosisChannel channel, int totalTicks, long seed) {
            this.id = id;
            this.channel = channel;
            this.totalTicks = totalTicks;
            this.remainingTicks = totalTicks;
            this.seed = seed;
        }

        public int id() {
            return id;
        }

        public PsychosisChannel channel() {
            return channel;
        }

        public int totalTicks() {
            return totalTicks;
        }

        public int remainingTicks() {
            return remainingTicks;
        }

        public float progress() {
            return 1.0F - remainingTicks / (float) totalTicks;
        }

        public float envelope() {
            float fadeIn = Math.min(1.0F, progress() * 6.0F);
            float fadeOut = Math.min(1.0F, remainingTicks / 20.0F);
            return Math.min(fadeIn, fadeOut);
        }

        public long seed() {
            return seed;
        }
    }
}
