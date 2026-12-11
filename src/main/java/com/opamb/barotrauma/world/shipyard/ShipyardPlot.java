package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * 船厂地块：每个玩家一块固定坐标的虚空平台。
 *
 * <p>首版提供空白与平台两种起始布局；模板布局在船库接入后由
 * {@link ShipyardStructureIO} 放置。</p>
 */
public final class ShipyardPlot {

    public enum Preset {
        BLANK,
        PLATFORM
    }

    private static final int CLEAR_RADIUS = 40;
    private static final int CLEAR_HEIGHT = 24;
    private static final int PLATFORM_HALF = 32;

    private ShipyardPlot() {
    }

    public static BlockPos center(ShipyardSavedData.Plot plot) {
        return new BlockPos(plot.originX(), plot.originY(), plot.originZ());
    }

    public static void prepare(ServerLevel level, ShipyardSavedData.Plot plot, Preset preset) {
        BlockPos center = center(plot);
        // 新地块在虚空里本来就是空气，不需要逐格清空；只预载平台覆盖的区块。
        int half = preset == Preset.PLATFORM ? PLATFORM_HALF : 4;
        loadChunks(level, center, half + 1);
        int y = center.getY();
        // 平台本身用原版石头，不会被船体扫描收走。
        for (int x = -half; x <= half; x++) {
            for (int z = -half; z <= half; z++) {
                boolean border = preset == Preset.PLATFORM
                        && (Math.abs(x) == half || Math.abs(z) == half);
                Block block = border ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
                set(level, center.offset(x, -1, z), block.defaultBlockState());
            }
        }
        // 5×5 船体板 + 声纳核心，给编辑器一个可立即扫描的起点。
        if (preset == Preset.PLATFORM) {
            placeStarterPad(level, center);
        }
        refreshPlatformLight(level, center, half);
    }

    /**
     * 清空当前地块上的全部船体、脚手架与关联实体，重建完整石质船台，开启全新造船工程。
     *
     * @param withStarterCore true 放置 5×5 起手底板 + 导航核心；false 保持纯空船台。
     */
    public static void resetToNewShip(ServerLevel level, ShipyardSavedData.Plot plot, boolean withStarterCore) {
        BlockPos center = center(plot);
        int clearMinX = Math.min(plot.minX - 2, center.getX() - PLATFORM_HALF);
        int clearMaxX = Math.max(plot.maxX + 2, center.getX() + PLATFORM_HALF);
        int clearMinZ = Math.min(plot.minZ - 2, center.getZ() - PLATFORM_HALF);
        int clearMaxZ = Math.max(plot.maxZ + 2, center.getZ() + PLATFORM_HALF);
        int clearMinY = Math.max(center.getY(), Math.min(plot.minY, center.getY()));
        int clearMaxY = Math.max(plot.maxY + 2, center.getY() + 12);

        // 只同步预载 65×65 石台覆盖区块，不再为历史极大包围盒同步加载数百区块。
        loadChunks(level, center, PLATFORM_HALF + 1);

        int coreMinX = center.getX() - PLATFORM_HALF;
        int coreMaxX = center.getX() + PLATFORM_HALF;
        int coreMinZ = center.getZ() - PLATFORM_HALF;
        int coreMaxZ = center.getZ() + PLATFORM_HALF;
        int coreMinY = center.getY();
        int coreMaxY = Math.min(clearMaxY, center.getY() + 24);

        long totalVol = (long) (clearMaxX - clearMinX + 1)
                * (clearMaxY - clearMinY + 1)
                * (clearMaxZ - clearMinZ + 1);
        if (totalVol <= 131_072L) {
            for (BlockPos pos : BlockPos.betweenClosed(clearMinX, clearMinY, clearMinZ,
                    clearMaxX, clearMaxY, clearMaxZ)) {
                if (pos.getY() == center.getY() - 1
                        && Math.abs(pos.getX() - center.getX()) <= PLATFORM_HALF
                        && Math.abs(pos.getZ() - center.getZ()) <= PLATFORM_HALF) {
                    continue;
                }
                if (!level.hasChunkAt(pos)) {
                    level.getChunk(pos.getX() >> 4, pos.getZ() >> 4);
                }
                if (!level.getBlockState(pos).isAir()) {
                    level.removeBlock(pos, false);
                }
            }
        } else {
            // 立即清空石台核心区，外围历史区域交由服务端分 tick 队列清理，杜绝主线程卡死。
            for (BlockPos pos : BlockPos.betweenClosed(coreMinX, coreMinY, coreMinZ,
                    coreMaxX, coreMaxY, coreMaxZ)) {
                if (level.hasChunkAt(pos) && !level.getBlockState(pos).isAir()) {
                    level.removeBlock(pos, false);
                }
            }
            ShipyardServer.enqueuePlotClear(level, plot,
                    clearMinX, clearMinY, clearMinZ, clearMaxX, clearMaxY, clearMaxZ,
                    coreMinX, center.getY() - 1, coreMinZ, coreMaxX, coreMaxY, coreMaxZ, false);
        }

        // 重铺完整 65×65 船坞石台（修补可能被误改动的边缘）
        for (int dx = -PLATFORM_HALF; dx <= PLATFORM_HALF; dx++) {
            for (int dz = -PLATFORM_HALF; dz <= PLATFORM_HALF; dz++) {
                boolean border = Math.abs(dx) == PLATFORM_HALF || Math.abs(dz) == PLATFORM_HALF;
                Block block = border ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
                BlockPos p = center.offset(dx, -1, dz);
                if (!level.getBlockState(p).is(block)) {
                    set(level, p, block.defaultBlockState());
                }
            }
        }

        // 清理旧工程残留的训练人偶/炮台交互盒/掉落物实体与孤儿 VS2 物理船
        ShipyardManager.purgeStrayPhysicsShips(level);
        net.minecraft.world.phys.AABB plotBox = new net.minecraft.world.phys.AABB(
                clearMinX - 2, clearMinY - 2, clearMinZ - 2,
                clearMaxX + 3, clearMaxY + 3, clearMaxZ + 3);
        for (net.minecraft.world.entity.Entity e : level.getEntities(
                (net.minecraft.world.entity.Entity) null, plotBox,
                ent -> !(ent instanceof net.minecraft.world.entity.player.Player))) {
            e.discard();
        }

        if (withStarterCore) {
            placeStarterPad(level, center);
        } else {
            set(level, center, Blocks.AIR.defaultBlockState());
        }
        refreshPlatformLight(level, center, PLATFORM_HALF);
    }

    private static void placeStarterPad(ServerLevel level, BlockPos center) {
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                set(level, center.offset(x, 0, z),
                        ModBlocks.SUBMARINE_PLATING.get().defaultBlockState());
            }
        }
        set(level, center.offset(0, 1, 0), ModShipBlocks.SONAR.get().defaultBlockState());
        set(level, center.offset(0, 2, 0), Blocks.AIR.defaultBlockState());
    }

    /** 虚空维度批量铺平台时激活天光分区并入队异步重算，避免个别 16×16 区块残留全黑阴影。 */
    public static void refreshPlatformLight(ServerLevel level, BlockPos center, int radius) {
        ThreadedLevelLightEngine light = level.getChunkSource().getLightEngine();
        int minCx = (center.getX() - radius) >> 4;
        int maxCx = (center.getX() + radius) >> 4;
        int minCz = (center.getZ() - radius) >> 4;
        int maxCz = (center.getZ() + radius) >> 4;
        int secLow = (center.getY() - 1) >> 4;
        int secHigh = center.getY() >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                ChunkPos cp = new ChunkPos(cx, cz);
                light.setLightEnabled(cp, true);
                light.updateSectionStatus(SectionPos.of(cx, secLow, cz), false);
                if (secHigh != secLow) {
                    light.updateSectionStatus(SectionPos.of(cx, secHigh, cz), false);
                }
                int bx = (cx << 4) + 8;
                int bz = (cz << 4) + 8;
                light.checkBlock(new BlockPos(bx, center.getY(), bz));
                light.checkBlock(new BlockPos(bx, center.getY() - 1, bz));
            }
        }
        light.tryScheduleUpdate();
    }

    private static void clear(ServerLevel level, BlockPos center) {
        for (int x = -CLEAR_RADIUS; x <= CLEAR_RADIUS; x++) {
            for (int z = -CLEAR_RADIUS; z <= CLEAR_RADIUS; z++) {
                for (int y = -2; y <= CLEAR_HEIGHT; y++) {
                    set(level, center.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void loadChunks(ServerLevel level, BlockPos center, int radius) {
        int minChunkX = (center.getX() - radius) >> 4;
        int maxChunkX = (center.getX() + radius) >> 4;
        int minChunkZ = (center.getZ() - radius) >> 4;
        int maxChunkZ = (center.getZ() + radius) >> 4;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                level.getChunkAt(new BlockPos(cx << 4, center.getY(), cz << 4));
            }
        }
    }

    private static void set(ServerLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    public static int plotIndexAt(int x) {
        return Math.floorDiv(x - ModDimensions.SHIPYARD_ORIGIN_X, ModDimensions.SHIPYARD_PLOT_SPACING);
    }
}
