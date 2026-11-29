package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.registry.ModShipBlocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 船厂编辑包的服务端校验与落方块。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID)
public final class ShipyardServer {

    public static final int PLOT_RADIUS = ModDimensions.SHIPYARD_PLOT_RADIUS;
    private static final int UNDO_LIMIT = 64;
    /** 撤销历史同时限制总格数，避免一次 4096 格填充把整船历史挤掉。 */
    private static final int UNDO_CELL_LIMIT = 8192;
    private static final Map<UUID, Deque<Batch>> UNDO = new HashMap<>();
    private static final Map<UUID, Deque<Batch>> REDO = new HashMap<>();
    private static final Map<UUID, PendingValidation> PENDING = new HashMap<>();
    private static final Map<Integer, Set<BlockPos>> SCAFFOLDS = new HashMap<>();
    private static final int SYNC_SCAN_LIMIT = 65_536;
    private static final int PLOT_CLEAR_BUDGET = 8192;
    private static final int MAX_CLEAR_QUEUE = 16;
    private static final int MAX_PASTE_MULTIPART = 64;
    private static final int MAX_PASTE_CHANGES = 8192;
    public static final String PASTE_BE_KEY = "__baro_be";
    private static final java.util.Queue<PlotClearTask> PLOT_CLEAR_QUEUE = new ArrayDeque<>();
    private static final Map<Integer, Long> PLOT_GENERATION = new HashMap<>();

    /** 取消指定地块的全部后台清场任务并递增代次，防止新开工程或载入蓝图后旧任务继续误删新方块。 */
    public static void cancelPlotClears(int plotIndex) {
        PLOT_GENERATION.merge(plotIndex, 1L, Long::sum);
        PLOT_CLEAR_QUEUE.removeIf(t -> t.plot.index == plotIndex);
    }

    /** 收集并取消指定地块尚未完成的非脚手架清场外接盒，便于新载入合并旧清理范围而非静默丢弃。 */
    public static int[] takePendingClearBounds(int plotIndex) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (PlotClearTask t : PLOT_CLEAR_QUEUE) {
            if (t.plot.index == plotIndex && !t.scaffoldsOnly && !t.done()) {
                minX = Math.min(minX, t.minX);
                minY = Math.min(minY, t.minY);
                minZ = Math.min(minZ, t.minZ);
                maxX = Math.max(maxX, t.maxX);
                maxY = Math.max(maxY, t.maxY);
                maxZ = Math.max(maxZ, t.maxZ);
                found = true;
            }
        }
        cancelPlotClears(plotIndex);
        return found ? new int[]{minX, minY, minZ, maxX, maxY, maxZ} : null;
    }

    public static boolean hasClearQueueCapacity(int needed) {
        return PLOT_CLEAR_QUEUE.size() + needed <= MAX_CLEAR_QUEUE;
    }

    /** 将大范围地块清理/脚手架清理切分到每 tick 8192 格预算，防止单包阻塞主线程。 */
    public static boolean enqueuePlotClear(ServerLevel level, ShipyardSavedData.Plot plot,
                                           int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                                           int skipMinX, int skipMinY, int skipMinZ,
                                           int skipMaxX, int skipMaxY, int skipMaxZ,
                                           boolean scaffoldsOnly) {
        if (level == null || plot == null) {
            return false;
        }
        // 裁剪到地块合法边界，避免镜像大框构造越界/永不结束任务。
        int cMinX = Math.max(plot.originX() - PLOT_RADIUS, minX);
        int cMaxX = Math.min(plot.originX() + PLOT_RADIUS, maxX);
        int cMinY = Math.max(plot.originY() - 8, minY);
        int cMaxY = Math.min(plot.originY() + PLOT_RADIUS, maxY);
        int cMinZ = Math.max(plot.originZ() - PLOT_RADIUS, minZ);
        int cMaxZ = Math.min(plot.originZ() + PLOT_RADIUS, maxZ);
        if (cMinX > cMaxX || cMinY > cMaxY || cMinZ > cMaxZ) {
            return true;
        }
        // 绝不驱逐已接受的同地块清理任务；队列满时直接返回 false 由调用方拒绝并提示重试。
        if (PLOT_CLEAR_QUEUE.size() >= MAX_CLEAR_QUEUE) {
            return false;
        }
        long gen = PLOT_GENERATION.getOrDefault(plot.index, 0L);
        PLOT_CLEAR_QUEUE.add(new PlotClearTask(level, plot, gen, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ,
                skipMinX, skipMinY, skipMinZ, skipMaxX, skipMaxY, skipMaxZ, scaffoldsOnly));
        return true;
    }

    static void protectPosFromActiveClears(int plotIndex, BlockPos pos) {
        if (PLOT_CLEAR_QUEUE.isEmpty()) {
            return;
        }
        for (PlotClearTask task : PLOT_CLEAR_QUEUE) {
            if (task.plot.index == plotIndex) {
                task.protectedPos.add(pos.immutable());
            }
        }
    }

    private static void tickPlotClears() {
        int budget = PLOT_CLEAR_BUDGET;
        while (budget > 0 && !PLOT_CLEAR_QUEUE.isEmpty()) {
            PlotClearTask task = PLOT_CLEAR_QUEUE.peek();
            long curGen = PLOT_GENERATION.getOrDefault(task.plot.index, 0L);
            if (task.generation != curGen) {
                PLOT_CLEAR_QUEUE.poll();
                continue;
            }
            budget -= task.step(budget);
            if (task.done()) {
                PLOT_CLEAR_QUEUE.poll();
            }
        }
    }

    private static final class PlotClearTask {
        private final ServerLevel level;
        private final ShipyardSavedData.Plot plot;
        private final long generation;
        private final Set<BlockPos> protectedPos = new HashSet<>();
        private final int minX, minY, minZ, maxX, maxY, maxZ;
        private final int skipMinX, skipMinY, skipMinZ, skipMaxX, skipMaxY, skipMaxZ;
        private final boolean scaffoldsOnly;
        private int x, y, z;
        private boolean done;

        PlotClearTask(ServerLevel level, ShipyardSavedData.Plot plot, long generation,
                      int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                      int skipMinX, int skipMinY, int skipMinZ,
                      int skipMaxX, int skipMaxY, int skipMaxZ,
                      boolean scaffoldsOnly) {
            this.level = level;
            this.plot = plot;
            this.generation = generation;
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
            this.skipMinX = skipMinX;
            this.skipMinY = skipMinY;
            this.skipMinZ = skipMinZ;
            this.skipMaxX = skipMaxX;
            this.skipMaxY = skipMaxY;
            this.skipMaxZ = skipMaxZ;
            this.scaffoldsOnly = scaffoldsOnly;
            this.x = minX;
            this.y = minY;
            this.z = minZ;
            this.done = minX > maxX || minY > maxY || minZ > maxZ;
        }

        int step(int limit) {
            int count = 0;
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            while (!done && count < limit) {
                if (!(x >= skipMinX && x <= skipMaxX && y >= skipMinY && y <= skipMaxY && z >= skipMinZ && z <= skipMaxZ)) {
                    cursor.set(x, y, z);
                    if (!protectedPos.contains(cursor) && insidePlot(plot, cursor)) {
                        // 分 tick 清场按需加载未加载区块，避免旧船外围在卸载区块中残留。
                        if (!level.hasChunkAt(cursor)) {
                            level.getChunk(x >> 4, z >> 4);
                        }
                        BlockState cur = level.getBlockState(cursor);
                        if (!cur.isAir()) {
                            boolean shouldClear = scaffoldsOnly
                                    ? isScaffold(cur)
                                    : (ModShipBlocks.isShipBlock(cur) || ModShipBlocks.isEquipment(cur) || isScaffold(cur));
                            if (shouldClear) {
                                level.setBlock(cursor, Blocks.AIR.defaultBlockState(),
                                        Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                                Set<BlockPos> tracked = SCAFFOLDS.get(plot.index);
                                if (tracked != null) {
                                    tracked.remove(cursor);
                                }
                            }
                        }
                    }
                }
                count++;
                if (++x > maxX) {
                    x = minX;
                    if (++z > maxZ) {
                        z = minZ;
                        if (++y > maxY) {
                            done = true;
                        }
                    }
                }
            }
            return count;
        }

        boolean done() {
            return done;
        }
    }

    public static boolean isScaffold(BlockState state) {
        return state != null && state.is(Blocks.YELLOW_STAINED_GLASS);
    }

    public static void clearPlotScaffolds(int plotIndex) {
        SCAFFOLDS.remove(plotIndex);
    }

    private record PendingValidation(ServerLevel level, ShipyardSavedData.Plot plot, int ticks) {
    }

    /** 一次用户操作（单块、填充、状态恢复）对应一个撤销单元。 */
    private record Batch(List<Change> changes) {
    }

    private record Change(BlockPos pos, BlockState oldState, CompoundTag oldBe,
                          BlockState newState, CompoundTag newBe) {
    }

    private ShipyardServer() {
    }

    public static void edit(ServerPlayer player, byte action, BlockPos pos, CompoundTag stateTag) {
        edit(player, action, pos, stateTag, ShipyardShapes.MIRROR_NONE, 0);
    }

    public static void edit(ServerPlayer player, byte action, BlockPos pos, CompoundTag stateTag,
                            byte mirrorAxis, int mirrorCoord) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        if (!player.isCreative() && !player.hasPermissions(2)) {
            reject(player, "not allowed");
            return;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (action == 3) {
            undo(level, player);
            return;
        }
        if (action == 4) {
            redo(level, player);
            return;
        }
        if (plot == null || !insidePlot(plot, pos)) {
            reject(player, "outside plot " + pos.toShortString());
            return;
        }
        if (action == 1) {
            BlockState state;
            try {
                state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), stateTag);
            } catch (RuntimeException e) {
                reject(player, "bad block state");
                return;
            }
            if (!allowed(state)) {
                reject(player, "block not allowed: " + state);
                return;
            }
            state = normalizeMasterPart(state);
            BlockState oldState = level.getBlockState(pos);
            if (!oldState.canBeReplaced()) {
                reject(player, "target not replaceable: " + pos.toShortString());
                return;
            }
            List<Change> placed = placeWithParts(level, player, plot, pos, state);
            if (placed == null) {
                reject(player, "placement overlaps or leaves plot: " + pos.toShortString());
                return;
            }
            List<Change> allChanges = new ArrayList<>(placed);
            if (mirrorAxis == ShipyardShapes.MIRROR_X || mirrorAxis == ShipyardShapes.MIRROR_Z) {
                BlockPos mPos = ShipyardShapes.mirrorPos(pos, mirrorAxis, mirrorCoord);
                if (!mPos.equals(pos) && insidePlot(plot, mPos)
                        && level.getBlockState(mPos).canBeReplaced()) {
                    BlockState mState = ShipyardShapes.mirrorState(state, mirrorAxis);
                    List<Change> mirrored = placeWithParts(level, player, plot, mPos, mState);
                    if (mirrored != null) {
                        allChanges.addAll(mirrored);
                    }
                }
            }
            push(player, allChanges);
            BarotraumaMod.LOGGER.info("[shipyard] place {} at {}", state, pos.toShortString());
            trackChanges(level, plot, allChanges);
        } else if (action == 2) {
            BlockState current = level.getBlockState(pos);
            if (!ModShipBlocks.isShipBlock(current) && !ModShipBlocks.isEquipment(current)
                    && !isScaffold(current)) {
                reject(player, "not a ship block: " + current);
                return;
            }
            Set<BlockPos> targets = new LinkedHashSet<>();
            collectRemovalTargets(level, pos, current, targets);
            if (mirrorAxis == ShipyardShapes.MIRROR_X || mirrorAxis == ShipyardShapes.MIRROR_Z) {
                BlockPos mPos = ShipyardShapes.mirrorPos(pos, mirrorAxis, mirrorCoord);
                if (!mPos.equals(pos) && insidePlot(plot, mPos)) {
                    BlockState mCurrent = level.getBlockState(mPos);
                    if (ModShipBlocks.isShipBlock(mCurrent) || ModShipBlocks.isEquipment(mCurrent)
                            || isScaffold(mCurrent)) {
                        collectRemovalTargets(level, mPos, mCurrent, targets);
                    }
                }
            }
            List<Change> removed = removeTargets(level, targets);
            if (removed.isEmpty()) {
                return;
            }
            push(player, removed);
            trackChanges(level, plot, removed);
            BarotraumaMod.LOGGER.info("[shipyard] remove at {}", pos.toShortString());
        } else {
            return;
        }
        // 大船的核心可能离编辑点超过 64 格；trackChanges 已按实际变化范围重扫。
        data.setDirty(player.getUUID(), true);
        data.setDirty();
        schedule(player, level, plot);
    }

    private static void collectRemovalTargets(ServerLevel level, BlockPos pos, BlockState current,
                                              Set<BlockPos> out) {
        if (hasPartProperty(current)) {
            out.addAll(partGroup(level, pos, current));
        } else {
            out.add(pos.immutable());
        }
    }

    /**
     * 两遍拆除：第一遍在任何方块被删前完整快照所有分片的 BlockState 与 BE NBT，
     * 第二遍统一以 UPDATE_SUPPRESS_DROPS 移除，防止多方块 onRemove 级联清空导致撤销只恢复一段或复制掉落物。
     */
    private static List<Change> removeTargets(ServerLevel level, Set<BlockPos> targets) {
        List<Change> removed = new ArrayList<>(targets.size());
        for (BlockPos target : targets) {
            BlockState old = level.getBlockState(target);
            if (old.isAir()) {
                continue;
            }
            CompoundTag oldBe = blockEntityTag(level, target);
            removed.add(new Change(target.immutable(), old, oldBe,
                    Blocks.AIR.defaultBlockState(), null));
        }
        for (Change c : removed) {
            level.removeBlockEntity(c.pos());
            level.setBlock(c.pos(), Blocks.AIR.defaultBlockState(),
                    Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
        }
        return removed;
    }

    public static boolean insidePlot(ShipyardSavedData.Plot plot, BlockPos pos) {
        return Math.abs(pos.getX() - plot.originX()) <= PLOT_RADIUS
                && Math.abs(pos.getZ() - plot.originZ()) <= PLOT_RADIUS
                && pos.getY() >= plot.originY() - 8
                && pos.getY() <= plot.originY() + PLOT_RADIUS;
    }

    public static ShipGeometry.Bounds plotBounds(ShipyardSavedData.Plot plot) {
        return new ShipGeometry.Bounds(
                plot.originX() - PLOT_RADIUS, plot.originY() - 8, plot.originZ() - PLOT_RADIUS,
                plot.originX() + PLOT_RADIUS, plot.originY() + PLOT_RADIUS, plot.originZ() + PLOT_RADIUS);
    }

    public static void fill(ServerPlayer player, BlockPos min, BlockPos max, CompoundTag stateTag) {
        fill(player, min, max, ShipyardShapes.MODE_FILL_SOLID, ShipyardShapes.MIRROR_NONE, 0, stateTag);
    }

    public static void fill(ServerPlayer player, BlockPos a, BlockPos b, byte mode,
                            byte mirrorAxis, int mirrorCoord, CompoundTag stateTag) {
        fill(player, a, b, mode, mirrorAxis, mirrorCoord, stateTag, new CompoundTag());
    }

    public static void fill(ServerPlayer player, BlockPos a, BlockPos b, byte mode,
                            byte mirrorAxis, int mirrorCoord,
                            CompoundTag stateTag, CompoundTag filterTag) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        if (!player.isCreative() && !player.hasPermissions(2)) {
            reject(player, "not allowed");
            return;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot == null || !insidePlot(plot, a) || !insidePlot(plot, b)) {
            reject(player, "fill outside plot");
            return;
        }
        // 一键清除脚手架专用通道：MODE_REPLACE + 目标 AIR + 过滤 YELLOW_STAINED_GLASS，不走 4096 体积上限。
        if (mode == ShipyardShapes.MODE_REPLACE && filterTag != null && !filterTag.isEmpty()) {
            try {
                BlockState filterState = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), filterTag);
                BlockState targetState = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), stateTag);
                if (isScaffold(filterState) && targetState.isAir()) {
                    clearAllScaffolds(level, player, plot);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
        long estimate = ShipyardShapes.estimateCount(a, b, mode);
        boolean hasMirror = mirrorAxis == ShipyardShapes.MIRROR_X
                || mirrorAxis == ShipyardShapes.MIRROR_Z;

        // 框选删除流式扫描：<= 65,536 格同步执行并支持撤销；更大外接盒（最大 524,288）入队分 tick 清理防主线程卡死。
        if (mode == ShipyardShapes.MODE_CLEAR) {
            if (estimate <= 0 || estimate > ShipyardShapes.MAX_CLEAR_VOLUME) {
                reject(player, "clear volume " + estimate + " (max " + ShipyardShapes.MAX_CLEAR_VOLUME + ")");
                return;
            }
            int minX = Math.min(a.getX(), b.getX());
            int minY = Math.min(a.getY(), b.getY());
            int minZ = Math.min(a.getZ(), b.getZ());
            int maxX = Math.max(a.getX(), b.getX());
            int maxY = Math.max(a.getY(), b.getY());
            int maxZ = Math.max(a.getZ(), b.getZ());
            if (estimate > SYNC_SCAN_LIMIT) {
                int needed = hasMirror ? 2 : 1;
                if (!hasClearQueueCapacity(needed)) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                            "后台清理队列繁忙，请稍候再试"), true);
                    return;
                }
                enqueuePlotClear(level, plot, minX, minY, minZ, maxX, maxY, maxZ,
                        1, 1, 1, 0, 0, 0, false);
                if (hasMirror) {
                    BlockPos ma = ShipyardShapes.mirrorPos(new BlockPos(minX, minY, minZ), mirrorAxis, mirrorCoord);
                    BlockPos mb = ShipyardShapes.mirrorPos(new BlockPos(maxX, maxY, maxZ), mirrorAxis, mirrorCoord);
                    enqueuePlotClear(level, plot,
                            Math.min(ma.getX(), mb.getX()), Math.min(ma.getY(), mb.getY()), Math.min(ma.getZ(), mb.getZ()),
                            Math.max(ma.getX(), mb.getX()), Math.max(ma.getY(), mb.getY()), Math.max(ma.getZ(), mb.getZ()),
                            1, 1, 1, 0, 0, 0, false);
                }
                data.setDirty(player.getUUID(), true);
                data.setDirty();
                schedule(player, level, plot);
                player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "大范围框选拆除（" + estimate + " 格）已分批排队执行"), true);
                return;
            }
            Set<BlockPos> targets = new LinkedHashSet<>();
            for (BlockPos cursor : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                if (insidePlot(plot, cursor) && level.hasChunkAt(cursor)) {
                    BlockState current = level.getBlockState(cursor);
                    if (!current.isAir() && (ModShipBlocks.isShipBlock(current)
                            || ModShipBlocks.isEquipment(current)
                            || isScaffold(current))) {
                        collectRemovalTargets(level, cursor, current, targets);
                    }
                }
                if (hasMirror) {
                    BlockPos mPos = ShipyardShapes.mirrorPos(cursor, mirrorAxis, mirrorCoord);
                    if (!mPos.equals(cursor) && insidePlot(plot, mPos) && level.hasChunkAt(mPos)) {
                        BlockState mState = level.getBlockState(mPos);
                        if (!mState.isAir() && (ModShipBlocks.isShipBlock(mState)
                                || ModShipBlocks.isEquipment(mState)
                                || isScaffold(mState))) {
                            collectRemovalTargets(level, mPos, mState, targets);
                        }
                    }
                }
                if (targets.size() >= 16_384) {
                    break;
                }
            }
            List<Change> removed = removeTargets(level, targets);
            if (removed.isEmpty()) {
                return;
            }
            push(player, removed);
            trackChanges(level, plot, removed);
            data.setDirty(player.getUUID(), true);
            data.setDirty();
            schedule(player, level, plot);
            BarotraumaMod.LOGGER.info("[shipyard] clear {} blocks {} -> {}", removed.size(),
                    a.toShortString(), b.toShortString());
            return;
        }

        int modeLimit = ShipyardShapes.maxVolumeForMode(mode);
        if (estimate <= 0 || (mode != ShipyardShapes.MODE_ELLIPSOID && estimate > modeLimit)) {
            reject(player, "fill volume " + estimate + " (max " + modeLimit + ")");
            return;
        }
        List<BlockPos> cells = ShipyardShapes.collectCells(a, b, mode,
                mode == ShipyardShapes.MODE_REPLACE ? modeLimit : ShipyardShapes.MAX_VOLUME);
        if (cells.isEmpty()) {
            if (mode == ShipyardShapes.MODE_ELLIPSOID) {
                reject(player, "ellipsoid shell exceeds " + ShipyardShapes.MAX_VOLUME + " blocks");
            }
            return;
        }

        BlockState state;
        try {
            state = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), stateTag);
        } catch (RuntimeException e) {
            reject(player, "bad block state");
            return;
        }
        if (!allowed(state)) {
            reject(player, "block not allowed: " + state);
            return;
        }
        state = normalizeMasterPart(state);
        // 多方块设备每个主格会额外写 10+ 个副段；大批填充既卡服又难以校验。
        if (hasPartProperty(state) && cells.size() > 64) {
            reject(player, "multipart fill volume " + cells.size() + " (max 64)");
            return;
        }
        if (mode == ShipyardShapes.MODE_REPLACE) {
            if (hasPartProperty(state)) {
                reject(player, "cannot batch-replace with multipart block");
                return;
            }
            Block filterBlock = null;
            if (filterTag != null && !filterTag.isEmpty()) {
                try {
                    BlockState filterState = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), filterTag);
                    if (!filterState.isAir()) {
                        filterBlock = filterState.getBlock();
                    }
                } catch (RuntimeException ignored) {
                }
            }
            Map<BlockPos, BlockState> replacePlan = new LinkedHashMap<>();
            for (BlockPos cell : cells) {
                if (insidePlot(plot, cell)) {
                    replacePlan.put(cell, state);
                }
            }
            if (hasMirror) {
                BlockState mirroredState = ShipyardShapes.mirrorState(state, mirrorAxis);
                for (BlockPos cell : cells) {
                    BlockPos mCell = ShipyardShapes.mirrorPos(cell, mirrorAxis, mirrorCoord);
                    if (!replacePlan.containsKey(mCell) && insidePlot(plot, mCell)) {
                        replacePlan.put(mCell, mirroredState);
                    }
                }
            }
            List<Change> changes = new ArrayList<>();
            for (Map.Entry<BlockPos, BlockState> entry : replacePlan.entrySet()) {
                BlockPos pos = entry.getKey();
                BlockState old = level.getBlockState(pos);
                if (old.isAir() || hasPartProperty(old)
                        || (!ModShipBlocks.isShipBlock(old) && !ModShipBlocks.isEquipment(old))) {
                    continue;
                }
                if (filterBlock != null && !old.is(filterBlock)) {
                    continue;
                }
                BlockState next = entry.getValue();
                if (old == next) {
                    continue;
                }
                CompoundTag oldBe = blockEntityTag(level, pos);
                level.setBlockAndUpdate(pos, next);
                changes.add(new Change(pos.immutable(), old, oldBe, next, blockEntityTag(level, pos)));
                if (changes.size() >= ShipyardShapes.MAX_VOLUME) {
                    break;
                }
            }
            if (changes.isEmpty()) {
                return;
            }
            push(player, changes);
            trackChanges(level, plot, changes);
            data.setDirty(player.getUUID(), true);
            data.setDirty();
            schedule(player, level, plot);
            BarotraumaMod.LOGGER.info("[shipyard] replace {} blocks {} -> {}", changes.size(),
                    a.toShortString(), b.toShortString());
            return;
        }
        Map<BlockPos, BlockState> planned = new LinkedHashMap<>();
        for (BlockPos cell : cells) {
            if (insidePlot(plot, cell)) {
                planned.put(cell, state);
            }
        }
        if (hasMirror) {
            BlockState mirroredState = ShipyardShapes.mirrorState(state, mirrorAxis);
            for (BlockPos cell : cells) {
                BlockPos mCell = ShipyardShapes.mirrorPos(cell, mirrorAxis, mirrorCoord);
                if (!planned.containsKey(mCell) && insidePlot(plot, mCell)) {
                    planned.put(mCell, mirroredState);
                }
            }
        }
        int placed = 0;
        List<Change> changes = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : planned.entrySet()) {
            BlockPos pos = entry.getKey();
            if (!level.getBlockState(pos).canBeReplaced()) {
                continue;
            }
            List<Change> cellChanges = placeWithParts(level, player, plot, pos, entry.getValue());
            if (cellChanges == null) {
                continue;
            }
            changes.addAll(cellChanges);
            placed++;
        }
        if (placed == 0) {
            return;
        }
        // 整个 fill 是一个撤销单元，而不是每格一条历史。
        push(player, changes);
        trackChanges(level, plot, changes);
        data.setDirty(player.getUUID(), true);
        data.setDirty();
        schedule(player, level, plot);
        BarotraumaMod.LOGGER.info("[shipyard] fill(mode={}) {} blocks {} -> {}", mode, placed,
                a.toShortString(), b.toShortString());
    }

    public static void paste(ServerPlayer player, BlockPos anchor,
                             List<com.opamb.barotrauma.network.ShipyardPastePacket.Entry> entries,
                             byte mirrorAxis, int mirrorCoord) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return;
        }
        if (!player.isCreative() && !player.hasPermissions(2)) {
            reject(player, "not allowed");
            return;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot == null || entries == null || entries.isEmpty()) {
            return;
        }
        if (entries.size() > ShipyardShapes.MAX_VOLUME) {
            reject(player, "paste volume " + entries.size() + " (max " + ShipyardShapes.MAX_VOLUME + ")");
            return;
        }
        boolean hasMirror = mirrorAxis == ShipyardShapes.MIRROR_X
                || mirrorAxis == ShipyardShapes.MIRROR_Z;
        int multipartCount = 0;
        var lookup = level.holderLookup(Registries.BLOCK);
        Map<BlockPos, BlockState> planned = new LinkedHashMap<>();
        Map<BlockPos, CompoundTag> plannedBe = new HashMap<>();
        for (var entry : entries) {
            CompoundTag rawTag = entry.state();
            CompoundTag beTag = null;
            CompoundTag stateTag = rawTag;
            if (rawTag != null && rawTag.contains(PASTE_BE_KEY, net.minecraft.nbt.Tag.TAG_COMPOUND)) {
                beTag = rawTag.getCompound(PASTE_BE_KEY).copy();
                stateTag = rawTag.copy();
                stateTag.remove(PASTE_BE_KEY);
            }
            BlockState state;
            try {
                state = NbtUtils.readBlockState(lookup, stateTag);
            } catch (RuntimeException e) {
                continue;
            }
            if (!allowed(state)) {
                continue;
            }
            state = normalizeMasterPart(state);
            if (hasPartProperty(state) && ++multipartCount > MAX_PASTE_MULTIPART) {
                reject(player, "multipart paste volume exceeds " + MAX_PASTE_MULTIPART);
                return;
            }
            BlockPos pos = anchor.offset(entry.rel()).immutable();
            if (insidePlot(plot, pos)) {
                planned.put(pos, state);
                if (beTag != null && !beTag.isEmpty()) {
                    plannedBe.put(pos, beTag);
                }
            }
        }
        if (hasMirror) {
            Map<BlockPos, BlockState> mirrored = new LinkedHashMap<>();
            for (Map.Entry<BlockPos, BlockState> entry : planned.entrySet()) {
                BlockPos mPos = ShipyardShapes.mirrorPos(entry.getKey(), mirrorAxis, mirrorCoord);
                if (!planned.containsKey(mPos) && insidePlot(plot, mPos)) {
                    BlockState mState = ShipyardShapes.mirrorState(entry.getValue(), mirrorAxis);
                    if (hasPartProperty(mState) && ++multipartCount > MAX_PASTE_MULTIPART) {
                        reject(player, "multipart paste volume exceeds " + MAX_PASTE_MULTIPART);
                        return;
                    }
                    mirrored.put(mPos, mState);
                    CompoundTag srcBe = plannedBe.get(entry.getKey());
                    if (srcBe != null) {
                        plannedBe.put(mPos, srcBe.copy());
                    }
                }
            }
            planned.putAll(mirrored);
        }
        int placed = 0;
        List<Change> changes = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : planned.entrySet()) {
            if (changes.size() >= MAX_PASTE_CHANGES) {
                break;
            }
            BlockPos pos = entry.getKey();
            if (!level.getBlockState(pos).canBeReplaced()) {
                continue;
            }
            List<Change> cellChanges = placeWithParts(level, player, plot, pos, entry.getValue());
            if (cellChanges == null) {
                continue;
            }
            CompoundTag beTag = plannedBe.get(pos);
            if (beTag != null) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) {
                    try {
                        be.load(beTag);
                        be.setChanged();
                        CompoundTag updatedTag = blockEntityTag(level, pos);
                        for (int i = 0; i < cellChanges.size(); i++) {
                            Change ch = cellChanges.get(i);
                            if (ch.pos().equals(pos)) {
                                cellChanges.set(i, new Change(ch.pos(), ch.oldState(), ch.oldBe(),
                                        ch.newState(), updatedTag));
                                break;
                            }
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
            }
            changes.addAll(cellChanges);
            placed++;
        }
        if (placed == 0) {
            return;
        }
        push(player, changes);
        trackChanges(level, plot, changes);
        data.setDirty(player.getUUID(), true);
        data.setDirty();
        schedule(player, level, plot);
        BarotraumaMod.LOGGER.info("[shipyard] paste {} blocks at {}", placed, anchor.toShortString());
    }

    /** 把一组方块变化的实际范围并入地块/核心扫描范围（含多方块副段）。 */
    private static void trackChanges(ServerLevel level, ShipyardSavedData.Plot plot,
                                     List<Change> changes) {
        trackChanges(level, plot, changes, true);
    }

    private static void trackChanges(ServerLevel level, ShipyardSavedData.Plot plot,
                                     List<Change> changes, boolean forward) {
        if (changes.isEmpty()) {
            return;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (Change change : changes) {
            BlockPos pos = change.pos();
            BlockState applied = forward ? change.newState() : change.oldState();
            BlockState previous = forward ? change.oldState() : change.newState();
            if (!applied.isAir()) {
                protectPosFromActiveClears(plot.index, pos);
            }
            if (isScaffold(applied)) {
                SCAFFOLDS.computeIfAbsent(plot.index, k -> new HashSet<>()).add(pos.immutable());
            } else if (isScaffold(previous)) {
                Set<BlockPos> set = SCAFFOLDS.get(plot.index);
                if (set != null) {
                    set.remove(pos);
                }
            }
            plot.expand(pos);
            minX = Math.min(minX, pos.getX());
            minY = Math.min(minY, pos.getY());
            minZ = Math.min(minZ, pos.getZ());
            maxX = Math.max(maxX, pos.getX());
            maxY = Math.max(maxY, pos.getY());
            maxZ = Math.max(maxZ, pos.getZ());
        }
        refreshCore(level, plot, new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ));
    }

    private static void clearAllScaffolds(ServerLevel level, ServerPlayer player, ShipyardSavedData.Plot plot) {
        Set<BlockPos> targets = new LinkedHashSet<>();
        Set<BlockPos> tracked = SCAFFOLDS.get(plot.index);
        if (tracked != null) {
            for (BlockPos p : tracked) {
                if (insidePlot(plot, p) && isScaffold(level.getBlockState(p))) {
                    targets.add(p.immutable());
                }
            }
            tracked.clear();
        }
        int minX = Math.max(plot.originX() - PLOT_RADIUS, Math.min(plot.minX, plot.originX() - 48));
        int maxX = Math.min(plot.originX() + PLOT_RADIUS, Math.max(plot.maxX, plot.originX() + 48));
        int minY = Math.max(plot.originY() - 8, Math.min(plot.minY, plot.originY() - 4));
        int maxY = Math.min(plot.originY() + PLOT_RADIUS, Math.max(plot.maxY, plot.originY() + 48));
        int minZ = Math.max(plot.originZ() - PLOT_RADIUS, Math.min(plot.minZ, plot.originZ() - 48));
        int maxZ = Math.min(plot.originZ() + PLOT_RADIUS, Math.max(plot.maxZ, plot.originZ() + 48));
        long vol = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (vol <= SYNC_SCAN_LIMIT) {
            for (BlockPos p : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
                if (level.hasChunkAt(p) && isScaffold(level.getBlockState(p))) {
                    targets.add(p.immutable());
                }
            }
        } else {
            // 超大范围脚手架交由分 tick 队列清理，同时立即清除已登记的缓存格。
            enqueuePlotClear(level, plot, minX, minY, minZ, maxX, maxY, maxZ,
                    1, 1, 1, 0, 0, 0, true);
            if (targets.isEmpty()) {
                player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                        "正在分批扫描并清除地块内的临时脚手架…"), true);
                return;
            }
        }
        List<Change> removed = removeTargets(level, targets);
        if (removed.isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("当前地块没有临时脚手架"), true);
            return;
        }
        push(player, removed);
        ShipyardSavedData data = ShipyardSavedData.get(level);
        data.setDirty(player.getUUID(), true);
        data.setDirty();
        schedule(player, level, plot);
        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                "已一键清除 " + removed.size() + " 格临时脚手架（可 Ctrl+Z 撤销）"), true);
    }

    private static boolean allowed(BlockState state) {
        return !state.isAir() && (ModShipBlocks.isShipBlock(state) || ModShipBlocks.isEquipment(state)
                || isScaffold(state));
    }

    private static boolean hasPartProperty(BlockState state) {
        for (var property : state.getProperties()) {
            if ("part".equals(property.getName())) {
                return true;
            }
        }
        return false;
    }

    /** 将客户端发来的多方块状态强制归一化为主段（default part），防止伪造副段生成孤儿方块。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState normalizeMasterPart(BlockState state) {
        if (state == null) {
            return null;
        }
        BlockState def = state.getBlock().defaultBlockState();
        for (var prop : state.getProperties()) {
            if ("part".equals(prop.getName())) {
                Comparable masterVal = def.getValue(prop);
                return state.setValue((net.minecraft.world.level.block.state.properties.Property) prop, masterVal);
            }
        }
        return state;
    }

    /**
     * 精确解析当前多方块设备的同一实例全部分片（按各设备的 masterPos 严格归属），
     * 避免并排或批量摆放多台同类设备时，拆除其中一台通过连通扩散误删整排相邻设备。
     */
    private static Set<BlockPos> partGroup(ServerLevel level, BlockPos start, BlockState current) {
        Block block = current.getBlock();
        Set<BlockPos> out = new LinkedHashSet<>();
        out.add(start.immutable());

        if (block instanceof com.opamb.barotrauma.block.BulkheadDoorBlock) {
            BlockPos master = com.opamb.barotrauma.block.BulkheadDoorBlock.masterPos(start, current);
            addIfSameMaster(level, out, block, master,
                    p -> com.opamb.barotrauma.block.BulkheadDoorBlock.masterPos(p, level.getBlockState(p)),
                    master, master.above());
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.HatchBlock) {
            BlockPos master = com.opamb.barotrauma.block.HatchBlock.masterPos(start, current);
            net.minecraft.core.Direction axis = current.getValue(com.opamb.barotrauma.block.HatchBlock.FACING).getClockWise();
            addIfSameMaster(level, out, block, master,
                    p -> com.opamb.barotrauma.block.HatchBlock.masterPos(p, level.getBlockState(p)),
                    master.relative(axis, -1), master, master.relative(axis, 1));
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.CabinetBlock cab) {
            BlockPos master = com.opamb.barotrauma.block.CabinetBlock.masterPos(start, current);
            int cells = cab.kind().cells();
            for (int i = 0; i < cells; i++) {
                BlockPos cell = com.opamb.barotrauma.block.CabinetBlock.partPos(master, i);
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.CabinetBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.BallastPumpBlock) {
            BlockPos master = com.opamb.barotrauma.block.BallastPumpBlock.masterPos(start, current);
            net.minecraft.core.Direction axis = current.getValue(com.opamb.barotrauma.block.BallastPumpBlock.FACING).getClockWise();
            for (var part : com.opamb.barotrauma.block.BallastPumpBlock.Part.values()) {
                BlockPos cell = master.relative(axis, part.column() - 1).above(part.row());
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.BallastPumpBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.ReactorBlock) {
            BlockPos master = com.opamb.barotrauma.block.ReactorBlock.masterPos(start, current);
            net.minecraft.core.Direction facing = current.getValue(com.opamb.barotrauma.block.ReactorBlock.FACING);
            for (var part : com.opamb.barotrauma.block.ReactorBlock.Part.values()) {
                BlockPos cell = com.opamb.barotrauma.block.ReactorBlock.partPos(master, facing, part);
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.ReactorBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.EngineBlock) {
            BlockPos master = com.opamb.barotrauma.block.EngineBlock.masterPos(start, current);
            net.minecraft.core.Direction facing = current.getValue(com.opamb.barotrauma.block.EngineBlock.FACING);
            for (var part : com.opamb.barotrauma.block.EngineBlock.Part.values()) {
                BlockPos cell = com.opamb.barotrauma.block.EngineBlock.partPos(master, facing, part);
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.EngineBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.NavigationTerminalBlock) {
            BlockPos master = com.opamb.barotrauma.block.NavigationTerminalBlock.masterPos(start, current);
            net.minecraft.core.Direction facing = current.getValue(com.opamb.barotrauma.block.NavigationTerminalBlock.FACING);
            for (BlockPos cell : com.opamb.barotrauma.block.NavigationTerminalBlock.footprint(master, facing).values()) {
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.NavigationTerminalBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.FabricatorBlock) {
            BlockPos master = com.opamb.barotrauma.block.FabricatorBlock.masterPos(start, current);
            net.minecraft.core.Direction facing = current.getValue(com.opamb.barotrauma.block.FabricatorBlock.FACING);
            for (var part : com.opamb.barotrauma.block.FabricatorBlock.Part.values()) {
                BlockPos cell = com.opamb.barotrauma.block.FabricatorBlock.partPos(master, facing, part);
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.FabricatorBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.DeconstructorBlock) {
            BlockPos master = com.opamb.barotrauma.block.DeconstructorBlock.masterPos(start, current);
            net.minecraft.core.Direction facing = current.getValue(com.opamb.barotrauma.block.DeconstructorBlock.FACING);
            for (var part : com.opamb.barotrauma.block.DeconstructorBlock.Part.values()) {
                BlockPos cell = com.opamb.barotrauma.block.DeconstructorBlock.partPos(master, facing, part);
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.DeconstructorBlock.masterPos(cell, s).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        if (block instanceof com.opamb.barotrauma.block.CoilgunBlock) {
            BlockPos master = com.opamb.barotrauma.block.CoilgunBlock.masterPos(current, start);
            for (BlockPos cell : BlockPos.betweenClosed(master.offset(-2, 0, -2), master.offset(2, 0, 2))) {
                BlockState s = level.getBlockState(cell);
                if (s.is(block) && com.opamb.barotrauma.block.CoilgunBlock.masterPos(s, cell).equals(master)) {
                    out.add(cell.immutable());
                }
            }
            return out;
        }
        return out;
    }

    private static void addIfSameMaster(ServerLevel level, Set<BlockPos> out, Block block, BlockPos master,
                                        java.util.function.Function<BlockPos, BlockPos> masterResolver,
                                        BlockPos... candidates) {
        for (BlockPos cell : candidates) {
            BlockState s = level.getBlockState(cell);
            if (s.is(block) && masterResolver.apply(cell).equals(master)) {
                out.add(cell.immutable());
            }
        }
    }

    /**
     * 放置主方块并捕获 setPlacedBy 写出的所有多方块副段。
     *
     * <p>副段也必须落在自己地块内、不能覆盖不可替换的方块，并且全部进入同一个
     * 撤销单元；否则拆掉主块后副段会永久残留。</p>
     */
    private static List<Change> placeWithParts(ServerLevel level, ServerPlayer player,
                                                ShipyardSavedData.Plot plot, BlockPos pos,
                                                BlockState state) {
        int radius = hasPartProperty(state) ? 4 : 0;
        if (!level.getBlockState(pos).canBeReplaced()) {
            return null;
        }
        Map<BlockPos, BlockState> before = new HashMap<>();
        Map<BlockPos, CompoundTag> beforeBe = new HashMap<>();
        for (BlockPos cursor : BlockPos.betweenClosed(
                pos.offset(-radius, -radius, -radius), pos.offset(radius, radius, radius))) {
            BlockPos immutable = cursor.immutable();
            before.put(immutable, level.getBlockState(immutable));
            CompoundTag tag = blockEntityTag(level, immutable);
            if (tag != null) {
                beforeBe.put(immutable, tag);
            }
        }
        level.setBlockAndUpdate(pos, state);
        Block block = state.getBlock();
        block.setPlacedBy(level, pos, state, player, new ItemStack(block.asItem()));
        List<Change> changes = new java.util.ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : before.entrySet()) {
            BlockPos changedPos = entry.getKey();
            BlockState old = entry.getValue();
            BlockState now = level.getBlockState(changedPos);
            CompoundTag oldBe = beforeBe.get(changedPos);
            CompoundTag nowBe = blockEntityTag(level, changedPos);
            if (old == now && java.util.Objects.equals(oldBe, nowBe)) {
                continue;
            }
            boolean main = changedPos.equals(pos);
            if (!insidePlot(plot, changedPos) || (!main && !old.canBeReplaced())) {
                restore(level, before, beforeBe);
                return null;
            }
            changes.add(new Change(changedPos, old, oldBe, now, nowBe));
        }
        return changes;
    }

    private static void restore(ServerLevel level, Map<BlockPos, BlockState> states,
                                Map<BlockPos, CompoundTag> tags) {
        for (Map.Entry<BlockPos, BlockState> entry : states.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            if (state.isAir()) {
                level.removeBlock(pos, false);
            } else {
                level.setBlockAndUpdate(pos, state);
                CompoundTag tag = tags.get(pos);
                BlockEntity be = level.getBlockEntity(pos);
                if (tag != null && be != null) {
                    be.load(tag);
                    be.setChanged();
                }
            }
        }
    }

    public static void schedule(ServerPlayer player, ServerLevel level, ShipyardSavedData.Plot plot) {
        int area = Math.max(1, plot.maxX - plot.minX + 1) * Math.max(1, plot.maxZ - plot.minZ + 1);
        int delay = area > 2500 ? 16 : 10;
        PENDING.put(player.getUUID(), new PendingValidation(level, plot, delay));
    }

    /** 登出时清掉会话级历史，避免换存档后旧坐标的撤销作用到新世界。 */
    public static void clearPlayer(UUID player) {
        UNDO.remove(player);
        REDO.remove(player);
        PENDING.remove(player);
    }

    public static void clearAllSessions() {
        UNDO.clear();
        REDO.clear();
        PENDING.clear();
        SCAFFOLDS.clear();
        PLOT_CLEAR_QUEUE.clear();
        PLOT_GENERATION.clear();
        ShipyardTestService.clearPendingCleanups();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAllSessions();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        ShipyardTestService.tickCleanup();
        tickPlotClears();
        if (PENDING.isEmpty()) {
            return;
        }
        var iterator = PENDING.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            PendingValidation pending = entry.getValue();
            if (pending.ticks() > 1) {
                entry.setValue(new PendingValidation(pending.level(), pending.plot(), pending.ticks() - 1));
                continue;
            }
            iterator.remove();
            ServerPlayer player = pending.level().getServer() == null ? null
                    : pending.level().getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                continue;
            }
            com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                    com.opamb.barotrauma.network.ShipyardStatePacket.of(pending.plot()));
            com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                    com.opamb.barotrauma.network.ShipyardStatusPacket.of(
                            ShipyardValidator.validate(pending.level(), pending.plot())));
        }
    }

    private static CompoundTag blockEntityTag(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        return be == null ? null : be.saveWithoutMetadata();
    }

    private static void push(ServerPlayer player, List<Change> changes) {
        if (changes.isEmpty()) {
            return;
        }
        Deque<Batch> undo = UNDO.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>());
        undo.addFirst(new Batch(List.copyOf(changes)));
        while (undo.size() > 1 && (undo.size() > UNDO_LIMIT || cellCount(undo) > UNDO_CELL_LIMIT)) {
            undo.removeLast();
        }
        REDO.remove(player.getUUID());
    }

    private static int cellCount(Deque<Batch> batches) {
        int count = 0;
        for (Batch batch : batches) {
            count += batch.changes().size();
        }
        return count;
    }

    private static void undo(ServerLevel level, ServerPlayer player) {
        Deque<Batch> undo = UNDO.get(player.getUUID());
        if (undo == null || undo.isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("没有可撤销的编辑"), true);
            return;
        }
        Batch batch = undo.removeFirst();
        List<Change> changes = batch.changes();
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).plot(player.getUUID());
        for (int i = changes.size() - 1; i >= 0; i--) {
            Change c = changes.get(i);
            apply(level, c, false);
            syncScaffoldTracking(plot, c.pos(), c.oldState());
        }
        REDO.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>()).addFirst(batch);
        refresh(player, level, changes, false);
    }

    private static void redo(ServerLevel level, ServerPlayer player) {
        Deque<Batch> redo = REDO.get(player.getUUID());
        if (redo == null || redo.isEmpty()) {
            player.displayClientMessage(net.minecraft.network.chat.Component.literal("没有可重做的编辑"), true);
            return;
        }
        Batch batch = redo.removeFirst();
        List<Change> changes = batch.changes();
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).plot(player.getUUID());
        for (Change change : changes) {
            apply(level, change, true);
            syncScaffoldTracking(plot, change.pos(), change.newState());
        }
        Deque<Batch> undo = UNDO.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>());
        undo.addFirst(batch);
        while (undo.size() > 1 && (undo.size() > UNDO_LIMIT || cellCount(undo) > UNDO_CELL_LIMIT)) {
            undo.removeLast();
        }
        refresh(player, level, changes, true);
    }

    private static void syncScaffoldTracking(ShipyardSavedData.Plot plot, BlockPos pos, BlockState resulting) {
        if (plot == null) {
            return;
        }
        if (isScaffold(resulting)) {
            SCAFFOLDS.computeIfAbsent(plot.index, k -> new HashSet<>()).add(pos.immutable());
        } else {
            Set<BlockPos> set = SCAFFOLDS.get(plot.index);
            if (set != null) {
                set.remove(pos);
            }
        }
    }

    private static void apply(ServerLevel level, Change change, boolean forward) {
        BlockState state = forward ? change.newState() : change.oldState();
        CompoundTag tag = forward ? change.newBe() : change.oldBe();
        if (state.isAir()) {
            level.removeBlock(change.pos(), false);
        } else {
            level.setBlockAndUpdate(change.pos(), state);
            if (tag != null) {
                BlockEntity be = level.getBlockEntity(change.pos());
                if (be != null) {
                    be.load(tag);
                    be.setChanged();
                }
            }
        }
    }

    private static void refresh(ServerPlayer player, ServerLevel level, List<Change> changes, boolean forward) {
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot != null) {
            trackChanges(level, plot, changes, forward);
            data.setDirty(player.getUUID(), true);
            data.setDirty();
            schedule(player, level, plot);
        }
    }

    /**
     * 把编辑点并入最近核心的扫描范围后再重扫。
     *
     * <p>不能把整个 plot bounds 写进核心：plot bounds 只增不减，一次远距离误点
     * 会让之后每次编辑都按历史最大包围盒全量扫描。这里的范围只随真实编辑增长。</p>
     */
    public static void refreshCore(ServerLevel level, ShipyardSavedData.Plot plot, BlockPos pos) {
        refreshCore(level, plot, pos, pos);
    }

    /** 用编辑影响范围（多方块副段/批量填充）一次性扩展核心扫描范围后重扫。 */
    public static void refreshCore(ServerLevel level, ShipyardSavedData.Plot plot,
                                   BlockPos minPos, BlockPos maxPos) {
        List<ShipCoreBlockEntity> cores = ShipCores.coresNear(level, minPos, 96.0D);
        if (cores.isEmpty()) {
            cores = ShipCores.coresNear(level,
                    new BlockPos(plot.originX(), plot.originY(), plot.originZ()), 256.0D);
        }
        for (ShipCoreBlockEntity core : cores) {
            ShipGeometry.Bounds current = core.scanBounds();
            ShipGeometry.Bounds base = current != null ? current : new ShipGeometry.Bounds(
                    core.getBlockPos().getX() - 24, core.getBlockPos().getY() - 24,
                    core.getBlockPos().getZ() - 24,
                    core.getBlockPos().getX() + 24, core.getBlockPos().getY() + 24,
                    core.getBlockPos().getZ() + 24);
            // 多包一格，保证新方块的相邻船壳也在洪水填充范围内。
            int minX = Math.min(base.minX(), minPos.getX() - 1);
            int minY = Math.min(base.minY(), minPos.getY() - 1);
            int minZ = Math.min(base.minZ(), minPos.getZ() - 1);
            int maxX = Math.max(base.maxX(), maxPos.getX() + 1);
            int maxY = Math.max(base.maxY(), maxPos.getY() + 1);
            int maxZ = Math.max(base.maxZ(), maxPos.getZ() + 1);
            ShipGeometry.Bounds expanded = new ShipGeometry.Bounds(minX, minY, minZ, maxX, maxY, maxZ);
            if (!expanded.equals(current)) {
                core.setScanBounds(expanded);
            }
            core.rescan(level);
        }
    }

    private static void reject(ServerPlayer player, String reason) {
        BarotraumaMod.LOGGER.warn("[shipyard] reject edit for {}: {}", player.getGameProfile().getName(), reason);
        player.displayClientMessage(net.minecraft.network.chat.Component.literal(
                "船厂编辑被拒绝：" + reason), true);
    }
}
