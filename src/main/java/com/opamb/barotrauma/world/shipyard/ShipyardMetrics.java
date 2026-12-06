package com.opamb.barotrauma.world.shipyard;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 造船厂统一性能指标与轻量级滑动窗口统计（零字符串拼接热路径，供 /barotrauma shipyard stats 与压测读取）。
 */
public final class ShipyardMetrics {

    public static final TimingSeries RESCAN = new TimingSeries("rescan");
    public static final TimingSeries VALIDATE = new TimingSeries("validate");
    public static final TimingSeries SAVE = new TimingSeries("save");
    public static final TimingSeries CLEAR = new TimingSeries("clear");
    public static final TimingSeries FILL = new TimingSeries("fill");
    public static final TimingSeries UNDO = new TimingSeries("undo");

    public static final AtomicLong RESCAN_CALLS = new AtomicLong();
    public static final AtomicLong BATCH_COPIES = new AtomicLong();
    public static final AtomicLong LOG_PACKETS_SENT = new AtomicLong();
    public static final AtomicLong SNAPSHOT_CELLS = new AtomicLong();
    public static final AtomicInteger LAST_SAVE_MAIN_MS = new AtomicInteger();

    private ShipyardMetrics() {
    }

    public static void resetCounters() {
        RESCAN.reset();
        VALIDATE.reset();
        SAVE.reset();
        CLEAR.reset();
        FILL.reset();
        UNDO.reset();
        RESCAN_CALLS.set(0);
        BATCH_COPIES.set(0);
        LOG_PACKETS_SENT.set(0);
        SNAPSHOT_CELLS.set(0);
        LAST_SAVE_MAIN_MS.set(0);
    }

    public static String formatStatsReport(int clearQueueDepth, int pendingValidations, int dirtyCores) {
        return String.format(
                "[Shipyard Stats] rescan=%d(p50=%.2fms,p95=%.2fms) validate=%d(p50=%.2fms,p95=%.2fms) "
                        + "save=%d(p50=%.2fms,p95=%.2fms) clear=%d(p50=%.2fms,p95=%.2fms) "
                        + "fill=%d(p50=%.2fms,p95=%.2fms) undo=%d(p50=%.2fms,p95=%.2fms) | "
                        + "queues[clear=%d,pending=%d,dirtyCores=%d] | copies=%d logPkts=%d snapCells=%d",
                RESCAN.count(), RESCAN.p50Ms(), RESCAN.p95Ms(),
                VALIDATE.count(), VALIDATE.p50Ms(), VALIDATE.p95Ms(),
                SAVE.count(), SAVE.p50Ms(), SAVE.p95Ms(),
                CLEAR.count(), CLEAR.p50Ms(), CLEAR.p95Ms(),
                FILL.count(), FILL.p50Ms(), FILL.p95Ms(),
                UNDO.count(), UNDO.p50Ms(), UNDO.p95Ms(),
                clearQueueDepth, pendingValidations, dirtyCores,
                BATCH_COPIES.get(), LOG_PACKETS_SENT.get(), SNAPSHOT_CELLS.get());
    }

    public static final class TimingSeries {
        private static final int CAP = 128;
        private final String name;
        private final long[] samples = new long[CAP];
        private int cursor;
        private int size;
        private long totalCount;

        public TimingSeries(String name) {
            this.name = name;
        }

        public synchronized void record(long nanos) {
            samples[cursor] = Math.max(0L, nanos);
            cursor = (cursor + 1) % CAP;
            if (size < CAP) {
                size++;
            }
            totalCount++;
        }

        public synchronized void reset() {
            Arrays.fill(samples, 0L);
            cursor = 0;
            size = 0;
            totalCount = 0L;
        }

        public synchronized long count() {
            return totalCount;
        }

        public synchronized double p50Ms() {
            return percentileMs(0.50D);
        }

        public synchronized double p95Ms() {
            return percentileMs(0.95D);
        }

        public String name() {
            return name;
        }

        private double percentileMs(double q) {
            if (size == 0) {
                return 0.0D;
            }
            long[] copy = Arrays.copyOf(samples, size);
            Arrays.sort(copy);
            int idx = Math.min(size - 1, Math.max(0, (int) Math.ceil(q * size) - 1));
            return copy[idx] / 1_000_000.0D;
        }
    }
}
