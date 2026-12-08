package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

/**
 * 前哨站/主世界战役下水服务：将船库中已认证（connected && sealed）的蓝图直接下水并装配为 VS2 物理潜艇。
 * 与试航服务完全隔离，不触发试航停机拆船与清场锁。
 */
public final class ShipyardCampaignLauncher {

    private ShipyardCampaignLauncher() {
    }

    public static boolean launch(ServerLevel level, ServerPlayer player, String shipId,
                                 BlockPos anchor, boolean forceUnverified) {
        if (level == null || player == null || !ShipLibrary.validId(shipId)) {
            return false;
        }
        if (level.dimension().equals(ModDimensions.SHIPYARD)
                || level.dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            player.displayClientMessage(Component.literal("请先返回战役/主世界或前哨站海域再下水。")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (VsPilot.hasShip()) {
            player.displayClientMessage(Component.literal("当前世界已有活跃潜艇，请先停泊后再下水新船。")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        Path dir = ShipLibrary.directory(shipId);
        Path file = ShipLibrary.structurePath(shipId);
        if (!Files.isRegularFile(file)) {
            player.displayClientMessage(Component.literal("未找到船库蓝图：" + shipId)
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        ShipLibrary.Entry meta = ShipLibrary.readMeta(dir);
        if ((meta == null || !meta.verified()) && !(forceUnverified && player.hasPermissions(2))) {
            player.displayClientMessage(Component.literal("蓝图尚未通过适航认证（需连通且水密），拒绝下水。")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        CompoundTag tag;
        try {
            if (Files.size(file) > 64L * 1024L * 1024L) {
                return false;
            }
            tag = ShipyardStructureIO.readLimited(file);
        } catch (IOException | RuntimeException e) {
            player.displayClientMessage(Component.literal("读取蓝图失败：" + e.getMessage())
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        Vec3i size = ShipyardStructureIO.tagSize(tag);
        if (!ShipyardStructureIO.validSize(size.getX(), size.getY(), size.getZ())) {
            player.displayClientMessage(Component.literal("蓝图尺寸超出限制").withStyle(ChatFormatting.RED), false);
            return false;
        }
        BlockPos origin = new BlockPos(anchor.getX() - size.getX() / 2, anchor.getY(),
                anchor.getZ() - size.getZ() / 2);
        if (!ShipyardStructureIO.validStructureTag(tag, size, origin, null)) {
            player.displayClientMessage(Component.literal("蓝图包含非法方块或越界数据").withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (tag.contains("BaroOrigin", Tag.TAG_INT_ARRAY)) {
            int[] src = tag.getIntArray("BaroOrigin");
            if (src.length == 3) {
                ShipyardStructureIO.rebaseBlockEntityTags(tag,
                        origin.getX() - src[0], origin.getY() - src[1], origin.getZ() - src[2]);
            }
        }
        // 战役下水前按本船专属出厂预设自动配齐燃料、电量、未连线设备与默认仓库物资。
        ShipyardShipPreset preset = ShipyardShipPreset.resolveForShipId(shipId);
        ShipyardShipPresetService.applyToStructureTag(tag, origin, preset, false);
        StructureTemplate template = new StructureTemplate();
        template.load(level.holderLookup(Registries.BLOCK), tag);

        StructureTemplate backup = null;
        if ((long) size.getX() * size.getY() * size.getZ() <= 2_000_000L) {
            backup = new StructureTemplate();
            backup.fillFromWorld(level, origin, size, false, null);
        }
        try {
            boolean placed = template.placeInWorld(level, origin, origin,
                    new StructurePlaceSettings().setIgnoreEntities(true),
                    level.random, Block.UPDATE_ALL);
            if (!placed) {
                throw new IllegalStateException("placeInWorld failed");
            }
            ShipGeometry.Bounds bounds = new ShipGeometry.Bounds(
                    origin.getX(), origin.getY(), origin.getZ(),
                    origin.getX() + size.getX() - 1, origin.getY() + size.getY() - 1,
                    origin.getZ() + size.getZ() - 1);
            BlockPos mid = origin.offset(size.getX() / 2, size.getY() / 2, size.getZ() / 2);
            var cores = ShipCores.coresNear(level, mid, Math.max(96.0D, Math.max(size.getX(), size.getZ())));
            var core = cores.stream()
                    .filter(c -> bounds.contains(c.getBlockPos()))
                    .min(java.util.Comparator.comparingDouble(c -> c.getBlockPos().distSqr(mid)))
                    .orElse(null);
            if (core == null) {
                throw new IllegalStateException("no sonar core found inside blueprint bounds");
            }
            core.setScanBounds(bounds);
            ShipState state = core.rescan(level);
            Set<BlockPos> blocks = state.collectBlocks(level);
            String result = VsPilot.launch(level, blocks, state, core.getBlockPos());
            if (!VsPilot.hasShip()) {
                throw new IllegalStateException(result);
            }
            player.displayClientMessage(Component.literal("✓ 蓝图 " + shipId + " 已下水至战役海域：" + result)
                    .withStyle(ChatFormatting.GREEN), false);
            return true;
        } catch (RuntimeException ex) {
            if (backup != null) {
                backup.placeInWorld(level, origin, origin,
                        new StructurePlaceSettings(), level.random, Block.UPDATE_ALL);
            }
            player.displayClientMessage(Component.literal("下水失败并已原子回滚：" + ex.getMessage())
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
    }
}
