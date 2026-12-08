package com.opamb.barotrauma.world.shipyard;

import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardLibraryListPacket;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 船库 UI 的服务端动作。 */
public final class ShipyardLibraryServer {

    private ShipyardLibraryServer() {
    }

    public static void handle(ServerPlayer player, byte action, String id, String name) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)
                || (!player.isCreative() && !player.hasPermissions(2))) {
            return;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
        if (plot == null) {
            return;
        }
        switch (action) {
            case 1 -> sendList(player);
            case 2 -> {
                // saveAsync 完成后回调会自动 sendList(player)，此处不再立刻读 meta.json 与后台写线程竞态。
                if (!save(player, name)) {
                    sendList(player);
                }
            }
            case 3 -> {
                if (!plot.canEdit(player.getUUID())) {
                    player.displayClientMessage(Component.translatable("shipyard.library.load_failed", id), false);
                    return;
                }
                boolean ok;
                synchronized (ShipyardStructureIO.lockFor(id)) {
                    ok = ShipLibrary.validId(id) && ShipyardStructureIO.load(level, plot, id);
                }
                if (ok) {
                    plot.projectEpoch++;
                    ShipyardServer.clearPlayer(player.getUUID());
                    data.setDirty(player.getUUID(), false);
                    data.setDirty();
                    ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
                    ModNetwork.sendToPlayer(player, ShipyardStatusPacket.of(
                            ShipyardValidator.validate(level, plot)));
                }
                player.displayClientMessage(Component.translatable(ok
                        ? "shipyard.library.loaded" : "shipyard.library.load_failed", id), false);
                sendList(player);
            }
            case 4 -> {
                boolean ok;
                synchronized (ShipyardStructureIO.lockFor(id)) {
                    ok = ShipLibrary.validId(id) && ShipyardStructureIO.export(id);
                }
                player.displayClientMessage(Component.translatable(ok
                        ? "shipyard.library.exported" : "shipyard.library.export_failed", id), false);
            }
            case 5 -> {
                boolean ok;
                synchronized (ShipyardStructureIO.lockFor(id)) {
                    ok = delete(player, id);
                }
                if (ok && id != null && id.equals(plot.shipId)) {
                    data.setShipId(player.getUUID(), "");
                    ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
                }
                player.displayClientMessage(Component.translatable(ok
                        ? "shipyard.library.deleted" : "shipyard.library.delete_failed", id), false);
                sendList(player);
            }
            case 6 -> {
                startNewProject(player, level, data, plot, id, name);
                sendList(player);
            }
            case 7 -> {
                if (!saveInternal(player, name, true)) {
                    sendList(player);
                }
            }
            case 8 -> {
                synchronized (ShipyardStructureIO.lockFor(id)) {
                    duplicate(player, id, name);
                }
                sendList(player);
            }
            case 9 -> {
                synchronized (ShipyardStructureIO.lockFor(id)) {
                    rename(player, id, name);
                }
                sendList(player);
            }
            default -> {
            }
        }
    }

    public static boolean save(ServerPlayer player, String name) {
        return saveInternal(player, name, false);
    }

    private static boolean saveInternal(ServerPlayer player, String name, boolean forceNewId) {
        if (!(player.level() instanceof ServerLevel level)
                || !level.dimension().equals(ModDimensions.SHIPYARD)) {
            return false;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
        if (plot == null || !plot.canEdit(player.getUUID())) {
            return false;
        }
        String shipName = ShipLibrary.clip(name == null || name.isBlank()
                ? "ship_" + plot.index : name);
        if (!forceNewId && ShipLibrary.validId(plot.shipId)
                && (name == null || name.isBlank() || name.equals(plot.shipId))) {
            ShipLibrary.Entry existing = ShipLibrary.readMeta(ShipLibrary.directory(plot.shipId));
            if (existing != null && !existing.name().isBlank()) {
                shipName = existing.name();
            }
        }
        // 普通保存优先复用当前绑定的有效档案 ID（避免另存/改名后每次保存又派生新 ID），仅另存或未绑定时分配新 ID。
        boolean reuseExisting = !forceNewId && ShipLibrary.validId(plot.shipId)
                && Files.isDirectory(ShipLibrary.directory(plot.shipId));
        String shipId = reuseExisting
                ? plot.shipId
                : uniqueId(slug(shipName), shipName, forceNewId ? "" : plot.shipId);
        if (!reuseExisting) {
            try {
                Files.createDirectories(ShipLibrary.directory(shipId));
            } catch (java.io.IOException ignored) {
            }
        }
        if (!canModify(player, shipId)) {
            player.displayClientMessage(Component.translatable("shipyard.library.save_failed", shipId), false);
            return false;
        }
        ShipyardServer.flushDirtyCoresNow();
        ShipyardValidator.Report report = ShipyardValidator.validate(level, plot);
        boolean verified = report.connected() && report.sealed();
        final int expectedEpoch = plot.projectEpoch;
        player.displayClientMessage(Component.literal("正在后台保存蓝图…").withStyle(net.minecraft.ChatFormatting.AQUA), true);
        ShipyardStructureIO.saveAsync(level, plot, shipId, shipName,
                player.getUUID().toString(), player.getGameProfile().getName(), verified, ok -> {
                    if (ok && plot.projectEpoch == expectedEpoch) {
                        plot.shipId = shipId;
                        plot.dirty = false;
                        data.setDirty();
                    }
                    if (player.hasDisconnected() || player.isRemoved()) {
                        return;
                    }
                    if (ok && plot.projectEpoch == expectedEpoch) {
                        ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
                    }
                    if (ok) {
                        sendList(player);
                    }
                    player.displayClientMessage(Component.translatable(ok
                            ? "shipyard.library.saved" : "shipyard.library.save_failed", shipId), false);
                });
        return true;
    }

    private static void startNewProject(ServerPlayer player, ServerLevel level,
                                        ShipyardSavedData data, ShipyardSavedData.Plot plot,
                                        String mode, String saveName) {
        String m = mode == null ? "starter" : mode;
        boolean saveFirst = m.startsWith("save_");
        boolean withStarter = !m.endsWith("blank");
        if (saveFirst && ShipyardStructureIO.countShipBlocks(level, plot) > 0) {
            String autoName = (saveName == null || saveName.isBlank())
                    ? (!plot.shipId.isEmpty() ? plot.shipId : "ship_" + (ShipLibrary.list().size() + 1))
                    : saveName;
            if (!saveInternal(player, autoName, false)) {
                return;
            }
        }
        ShipyardServer.cancelPlotClears(plot.index);
        ShipyardTestService.cancelPendingLaunch(player.getUUID());
        // 清场前先把玩家移到船台中心上方安全位置，避免生存 OP 在脚下清空时坠落或卡进新起手板。
        net.minecraft.core.BlockPos safeCenter = ShipyardPlot.center(plot);
        player.teleportTo(level, safeCenter.getX() + 0.5D, safeCenter.getY() + 3.0D,
                safeCenter.getZ() + 0.5D, player.getYRot(), player.getXRot());
        ShipyardPlot.resetToNewShip(level, plot, withStarter);
        ShipyardServer.clearPlayer(player.getUUID());
        ShipyardServer.clearPlotScaffolds(plot.index);
        plot.resetForNewProject();
        data.setDirty();
        ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
        ModNetwork.sendToPlayer(player, ShipyardStatusPacket.of(
                ShipyardValidator.validate(level, plot)));
        player.displayClientMessage(Component.literal(withStarter
                ? "已新开标准造船厂工程（含 5×5 起手底板与潜艇核心）"
                : "已新开纯空白造船厂船台（0 方块全空）"), false);
    }

    private static void duplicate(ServerPlayer player, String srcId, String customName) {
        if (!ShipLibrary.validId(srcId)) {
            player.displayClientMessage(Component.literal("克隆蓝图失败：无效条目"), false);
            return;
        }
        Path srcDir = ShipLibrary.directory(srcId);
        ShipLibrary.Entry existing = ShipLibrary.readMeta(srcDir);
        Path srcNbt = ShipLibrary.structurePath(srcId);
        if (existing == null || !Files.isRegularFile(srcNbt)) {
            player.displayClientMessage(Component.literal("克隆蓝图失败：找不到源结构"), false);
            return;
        }
        String newName = ShipLibrary.clip((customName == null || customName.isBlank())
                ? existing.name() + " 副本" : customName);
        String newId = uniqueId(slug(newName), newName, "");
        try {
            Path dstDir = ShipLibrary.directory(newId);
            Files.createDirectories(dstDir.getParent());
            // 独占创建目标目录，绝不覆盖已有蓝图条目。
            Files.createDirectory(dstDir);
            Files.copy(srcNbt, ShipLibrary.structurePath(newId));
            Path srcPreset = ShipLibrary.presetPath(srcId);
            if (Files.isRegularFile(srcPreset)) {
                Files.copy(srcPreset, ShipLibrary.presetPath(newId));
            }
            ShipLibrary.Entry copy = new ShipLibrary.Entry(
                    newId, newName, existing.sizeX(), existing.sizeY(), existing.sizeZ(),
                    existing.blocks(), existing.devices(), System.currentTimeMillis(), dstDir,
                    player.getUUID().toString(), player.getGameProfile().getName(), false);
            boolean ok = ShipLibrary.writeMeta(dstDir, copy);
            player.displayClientMessage(Component.literal(ok
                    ? "已克隆潜艇蓝图：" + newName + " (" + newId + ")"
                    : "克隆蓝图写入失败"), false);
        } catch (IOException ignored) {
            player.displayClientMessage(Component.literal("克隆蓝图失败：文件读写异常"), false);
        }
    }

    private static void rename(ServerPlayer player, String id, String newName) {
        if (!ShipLibrary.validId(id) || !canModify(player, id) || newName == null || newName.isBlank()) {
            player.displayClientMessage(Component.literal("重命名失败：无权限或名称为空"), false);
            return;
        }
        Path dir = ShipLibrary.directory(id);
        ShipLibrary.Entry existing = ShipLibrary.readMeta(dir);
        if (existing == null) {
            return;
        }
        String clipped = ShipLibrary.clip(newName.trim());
        ShipLibrary.Entry updated = new ShipLibrary.Entry(
                existing.id(), clipped, existing.sizeX(), existing.sizeY(), existing.sizeZ(),
                existing.blocks(), existing.devices(), System.currentTimeMillis(), dir,
                existing.ownerUuid(), existing.ownerName(), existing.verified());
        boolean ok = ShipLibrary.writeMeta(dir, updated);
        player.displayClientMessage(Component.literal(ok
                ? "已重命名为：" + clipped : "重命名保存失败"), false);
    }

    private static void sendList(ServerPlayer player) {
        if (player.level() instanceof ServerLevel level && level.dimension().equals(ModDimensions.SHIPYARD)) {
            ShipyardSavedData.Plot plot = ShipyardSavedData.get(level).plot(player.getUUID());
            if (plot != null) {
                ModNetwork.sendToPlayer(player, ShipyardStatePacket.of(plot));
            }
        }
        List<ShipLibrary.Entry> entries = ShipLibrary.list();
        ModNetwork.sendToPlayer(player, ShipyardLibraryListPacket.of(entries));
    }

    /** 供 UI 与命令共用：ASCII 前缀 + 原文 CRC，中文名也不会塌缩成同一个 id。 */
    public static String slug(String name) {
        String normalized = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);
        String ascii = normalized.replaceAll("[^a-z0-9_-]+", "_")
                .replaceAll("^_+|_+$", "");
        boolean nonAscii = !normalized.matches("[a-z0-9_-]+");
        if (ascii.isEmpty()) {
            ascii = "ship";
        }
        String id = ascii;
        if (nonAscii) {
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            String hash = Long.toHexString(crc.getValue());
            int keep = Math.max(1, 64 - hash.length() - 1);
            id = (ascii.length() > keep ? ascii.substring(0, keep) : ascii) + "_" + hash;
        }
        if (id.length() > 64) {
            id = id.substring(0, 64);
        }
        if (!Character.isLetterOrDigit(id.charAt(0))) {
            id = "ship_" + id;
        }
        if ("exports".equals(id)) {
            id = "ship_exports";
        }
        return id;
    }

    /** 同名船重复保存时覆盖自己的条目；不同船撞名则追加序号，绝不静默覆盖别人的船。 */
    public static String uniqueId(String base, String name, String currentId) {
        Path dir = ShipLibrary.directory(base);
        if (!Files.isDirectory(dir) || base.equals(currentId)) {
            return base;
        }
        for (int i = 2; i < 1000; i++) {
            String suffix = "_" + i;
            String candidate = (base.length() + suffix.length() > 64
                    ? base.substring(0, 64 - suffix.length()) : base) + suffix;
            if (!Files.isDirectory(ShipLibrary.directory(candidate))) {
                return candidate;
            }
        }
        for (int attempt = 0; attempt < 64; attempt++) {
            String suffix = "_" + java.util.UUID.randomUUID().toString().substring(0, 8);
            String candidate = (base.length() + suffix.length() > 64
                    ? base.substring(0, 64 - suffix.length()) : base) + suffix;
            if (!Files.exists(ShipLibrary.directory(candidate))) {
                return candidate;
            }
        }
        return (base.length() + 14 > 64 ? base.substring(0, 50) : base)
                + "_" + Long.toHexString(System.nanoTime());
    }

    private static boolean canModify(ServerPlayer player, String id) {
        if (!ShipLibrary.validId(id)) {
            return false;
        }
        Path dir = ShipLibrary.directory(id);
        if (!Files.isDirectory(dir)) {
            return true;
        }
        ShipLibrary.Entry existing = ShipLibrary.readMeta(dir);
        if (existing != null && existing.sample()) {
            return false;
        }
        if (existing == null || existing.ownerUuid().isEmpty()) {
            return player.hasPermissions(2);
        }
        return existing.ownerUuid().equals(player.getUUID().toString()) || player.hasPermissions(2);
    }

    private static boolean delete(ServerPlayer player, String id) {
        if (!ShipLibrary.validId(id) || "exports".equals(id) || !canModify(player, id)) {
            return false;
        }
        Path dir = ShipLibrary.directory(id);
        // 只删真正的船库条目，避免把外部放进来的任意目录递归清空。
        if (!Files.isDirectory(dir)
                || (!Files.isRegularFile(dir.resolve(ShipLibrary.META_FILE))
                && !Files.isRegularFile(dir.resolve(ShipLibrary.STRUCTURE_FILE)))) {
            return false;
        }
        boolean[] failed = {false};
        try (var stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    failed[0] = true;
                }
            });
            return !failed[0];
        } catch (IOException ignored) {
            return false;
        }
    }
}
