package com.opamb.barotrauma.world.shipyard;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 造船厂地块区块票据管理：在编辑/清场期间保持地块区块加载，离开或超时（≤60s）后自动释放。
 */
public final class ShipyardChunkTickets {

    private static final TicketType<ChunkPos> PLOT_TICKET =
            TicketType.create("barotrauma_shipyard_plot", (a, b) -> Long.compare(a.toLong(), b.toLong()));
    private static final int MAX_TICKET_CHUNK_RADIUS = 8;
    private static final long EXPIRE_MS = 60_000L;

    private record HeldPlot(ServerLevel level, ChunkPos center, int radius, long lastTouchMs) {
    }

    private static final Map<Integer, HeldPlot> HELD = new HashMap<>();

    private ShipyardChunkTickets() {
    }

    public static void touch(ServerLevel level, ShipyardSavedData.Plot plot) {
        if (level == null || plot == null) {
            return;
        }
        int cx = (plot.originX()) >> 4;
        int cz = (plot.originZ()) >> 4;
        int spanX = Math.max(1, (Math.max(Math.abs(plot.maxX - plot.originX()), Math.abs(plot.originX() - plot.minX)) + 15) >> 4);
        int spanZ = Math.max(1, (Math.max(Math.abs(plot.maxZ - plot.originZ()), Math.abs(plot.originZ() - plot.minZ)) + 15) >> 4);
        int radius = Math.min(MAX_TICKET_CHUNK_RADIUS, Math.max(2, Math.max(spanX, spanZ)));
        ChunkPos center = new ChunkPos(cx, cz);
        long now = System.currentTimeMillis();
        HeldPlot prev = HELD.get(plot.index);
        if (prev == null || prev.level != level || !prev.center.equals(center) || prev.radius != radius) {
            if (prev != null) {
                prev.level.getChunkSource().removeRegionTicket(PLOT_TICKET, prev.center, prev.radius, prev.center);
            }
            level.getChunkSource().addRegionTicket(PLOT_TICKET, center, radius, center);
        }
        HELD.put(plot.index, new HeldPlot(level, center, radius, now));
    }

    public static void release(int plotIndex) {
        HeldPlot prev = HELD.remove(plotIndex);
        if (prev != null) {
            prev.level.getChunkSource().removeRegionTicket(PLOT_TICKET, prev.center, prev.radius, prev.center);
        }
    }

    public static void tickExpire() {
        if (HELD.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Integer, HeldPlot>> it = HELD.entrySet().iterator();
        while (it.hasNext()) {
            HeldPlot held = it.next().getValue();
            if (now - held.lastTouchMs() >= EXPIRE_MS) {
                held.level.getChunkSource().removeRegionTicket(PLOT_TICKET, held.center, held.radius, held.center);
                it.remove();
            }
        }
    }

    public static void clearAll() {
        for (HeldPlot held : HELD.values()) {
            held.level.getChunkSource().removeRegionTicket(PLOT_TICKET, held.center, held.radius, held.center);
        }
        HELD.clear();
    }
}
