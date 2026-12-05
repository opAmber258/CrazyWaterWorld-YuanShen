package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipGeometry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * 造船厂诊断一键修复：计算未连通分量到主船体的 6 邻接最短补格路径，以及漏水口 3 格内的补壳候选。
 */
public final class ShipyardRepairService {

    private static final int MAX_REPAIR_CELLS = 4096;
    private static final int MAX_BFS_NODES = 32_768;

    private ShipyardRepairService() {
    }

    public static List<BlockPos> computeRepairCells(ServerLevel level, ShipyardSavedData.Plot plot,
                                                    ShipyardValidator.Report report) {
        if (level == null || plot == null || report == null) {
            return List.of();
        }
        Set<BlockPos> mainHull = collectMainHull(level, plot);
        Set<BlockPos> result = new LinkedHashSet<>();

        // 1. 未连通分量：BFS 寻路连回主船体/核心
        if (!mainHull.isEmpty() && !report.disconnectedPos().isEmpty()) {
            Set<BlockPos> visitedDisconnected = new HashSet<>();
            int attempts = 0;
            for (BlockPos start : report.disconnectedPos()) {
                if (visitedDisconnected.contains(start) || result.size() >= MAX_REPAIR_CELLS) {
                    continue;
                }
                if (++attempts > 8) {
                    break;
                }
                List<BlockPos> path = shortestBridge(level, plot, start, mainHull, MAX_REPAIR_CELLS - result.size());
                if (!path.isEmpty()) {
                    result.addAll(path);
                    mainHull.addAll(path);
                }
                visitedDisconnected.add(start);
            }
        }

        // 2. 漏水口补壳：仅在存在未水密舱室/破口时，在漏水格 6 邻接中寻找最紧邻空气缺口作为候选补壳格
        if (!report.sealed() && report.openPockets() > 0) {
            for (BlockPos leak : report.leakPos()) {
                if (result.size() >= MAX_REPAIR_CELLS) {
                    break;
                }
                for (Direction dir : Direction.values()) {
                    BlockPos adj = leak.relative(dir);
                    if (!ShipyardServer.insidePlot(plot, adj) || !level.hasChunkAt(adj)) {
                        continue;
                    }
                    if (level.getBlockState(adj).canBeReplaced() && hasAdjacentHull(level, adj)) {
                        result.add(adj.immutable());
                        break;
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    /** 纯坐标版最短桥接路径（供 L1 单测直接调用）。 */
    public static List<BlockPos> shortestBridge(Set<BlockPos> existingHull, Set<BlockPos> targets,
                                                BlockPos start, int minX, int minY, int minZ,
                                                int maxX, int maxY, int maxZ, int maxResult) {
        if (start == null || targets.isEmpty() || maxResult <= 0) {
            return List.of();
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        queue.add(start);
        parent.put(start, start);
        int visited = 0;
        BlockPos hit = null;
        while (!queue.isEmpty() && visited < MAX_BFS_NODES) {
            BlockPos cur = queue.poll();
            visited++;
            if (targets.contains(cur) && !cur.equals(start)) {
                hit = cur;
                break;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (next.getX() < minX || next.getX() > maxX
                        || next.getY() < minY || next.getY() > maxY
                        || next.getZ() < minZ || next.getZ() > maxZ) {
                    continue;
                }
                if (parent.containsKey(next)) {
                    continue;
                }
                if (!targets.contains(next) && existingHull.contains(next)) {
                    continue;
                }
                parent.put(next, cur);
                queue.add(next);
            }
        }
        if (hit == null) {
            return List.of();
        }
        List<BlockPos> path = new ArrayList<>();
        BlockPos step = parent.get(hit);
        while (step != null && !step.equals(start)) {
            if (!existingHull.contains(step)) {
                path.add(step.immutable());
            }
            step = parent.get(step);
        }
        return path.size() > maxResult ? List.of() : path;
    }

    private static List<BlockPos> shortestBridge(ServerLevel level, ShipyardSavedData.Plot plot,
                                                 BlockPos start, Set<BlockPos> mainHull, int maxResult) {
        int r = ShipyardServer.PLOT_RADIUS;
        int minX = plot.originX() - r;
        int maxX = plot.originX() + r;
        int minY = plot.originY();
        int maxY = plot.originY() + r;
        int minZ = plot.originZ() - r;
        int maxZ = plot.originZ() + r;

        Queue<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        queue.add(start);
        parent.put(start, start);
        int visited = 0;
        BlockPos hit = null;
        while (!queue.isEmpty() && visited < MAX_BFS_NODES) {
            BlockPos cur = queue.poll();
            visited++;
            if (mainHull.contains(cur) && !cur.equals(start)) {
                hit = cur;
                break;
            }
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (next.getX() < minX || next.getX() > maxX
                        || next.getY() < minY || next.getY() > maxY
                        || next.getZ() < minZ || next.getZ() > maxZ) {
                    continue;
                }
                if (parent.containsKey(next) || !level.hasChunkAt(next)) {
                    continue;
                }
                BlockState st = level.getBlockState(next);
                if (!mainHull.contains(next) && !st.canBeReplaced() && !ModShipBlocks.isShipBlock(st)) {
                    continue;
                }
                parent.put(next, cur);
                queue.add(next);
            }
        }
        if (hit == null) {
            return List.of();
        }
        List<BlockPos> path = new ArrayList<>();
        BlockPos step = parent.get(hit);
        while (step != null && !step.equals(start)) {
            if (level.getBlockState(step).canBeReplaced()) {
                path.add(step.immutable());
            }
            step = parent.get(step);
        }
        return path.size() > maxResult ? List.of() : path;
    }

    private static Set<BlockPos> collectMainHull(ServerLevel level, ShipyardSavedData.Plot plot) {
        Set<BlockPos> main = new HashSet<>();
        BlockPos origin = new BlockPos(plot.originX(), plot.originY(), plot.originZ());
        var cores = ShipCores.coresNear(level, origin, 256.0D);
        if (cores.isEmpty()) {
            return main;
        }
        var core = cores.stream()
                .min(java.util.Comparator.comparingDouble(c -> c.getBlockPos().distSqr(origin)))
                .orElse(cores.get(0));
        main.add(core.getBlockPos().immutable());
        var shipState = core.state();
        if (shipState == null) {
            shipState = core.rescan(level);
        }
        ShipGeometry.Result geo = shipState.geometry();
        if (geo != null) {
            for (BlockPos p : geo.hull()) {
                main.add(p.immutable());
            }
        }
        return main;
    }

    private static boolean hasAdjacentHull(ServerLevel level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            BlockState st = level.getBlockState(pos.relative(dir));
            if (ModShipBlocks.isShipBlock(st) && !ModShipBlocks.isEquipment(st)) {
                return true;
            }
        }
        return false;
    }
}
