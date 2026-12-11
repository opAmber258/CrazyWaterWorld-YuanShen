package com.opamb.barotrauma.world.shipyard;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * `/barotrauma shipyard [leave|plot]`：编辑器 UI 接入前的命令兜底。
 */
public final class ShipyardCommand {

    private ShipyardCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("shipyard")
                .executes(ctx -> {
                    if (!ctx.getSource().hasPermission(2)) {
                        ctx.getSource().sendFailure(Component.translatable("commands.help.failed"));
                        return 0;
                    }
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    return ShipyardManager.enter(player) ? 1 : 0;
                })
                // leave / plot / status 对非 OP 玩家开放，确保被带入船厂的普通玩家随时可安全离开和查询地块。
                .then(Commands.literal("leave").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    return ShipyardManager.leave(player) ? 1 : 0;
                }))
                .then(Commands.literal("plot").executes(ctx -> {
                    ShipyardManager.report(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.translatable("shipyard.message.status"), false);
                    return 1;
                }))
                .then(Commands.literal("stats").executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(ShipyardServer.statsReport()), false);
                    return 1;
                }))
                .then(Commands.literal("invite")
                        .then(Commands.argument("target", net.minecraft.commands.arguments.EntityArgument.player())
                                .executes(ctx -> invite(ctx.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "target"),
                                        ShipyardSavedData.Plot.Role.BUILDER))
                                .then(Commands.literal("visitor").executes(ctx -> invite(
                                        ctx.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "target"),
                                        ShipyardSavedData.Plot.Role.VISITOR)))))
                .then(Commands.literal("kick")
                        .then(Commands.argument("target", net.minecraft.commands.arguments.EntityArgument.player())
                                .executes(ctx -> kickMember(ctx.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "target")))))
                .then(Commands.literal("visit")
                        .then(Commands.argument("owner", net.minecraft.commands.arguments.EntityArgument.player())
                                .executes(ctx -> visitPlot(ctx.getSource().getPlayerOrException(),
                                        net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "owner")))))
                .then(Commands.literal("lock").executes(ctx -> toggleLock(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("test")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> ShipyardTestService.start(
                                ctx.getSource().getPlayerOrException()) ? 1 : 0)
                        .then(Commands.argument("scenario", StringArgumentType.word())
                                .executes(ctx -> ShipyardTestService.start(
                                        ctx.getSource().getPlayerOrException(),
                                        ShipyardTestScenario.byName(StringArgumentType.getString(ctx, "scenario"))) ? 1 : 0))
                        .then(Commands.literal("stop").executes(ctx -> ShipyardTestService.stop(
                                ctx.getSource().getPlayerOrException()) ? 1 : 0)))
                .then(Commands.literal("launch")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                                    return ShipyardCampaignLauncher.launch(player.serverLevel(), player,
                                            StringArgumentType.getString(ctx, "id"),
                                            player.blockPosition().offset(0, -1, 0), false) ? 1 : 0;
                                })
                                .then(Commands.literal("force")
                                        .requires(source -> source.hasPermission(2))
                                        .executes(ctx -> {
                                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                                            return ShipyardCampaignLauncher.launch(player.serverLevel(), player,
                                                    StringArgumentType.getString(ctx, "id"),
                                                    player.blockPosition().offset(0, -1, 0), true) ? 1 : 0;
                                        }))))
                .then(Commands.literal("preset")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("info").executes(ctx -> presetInfo(ctx.getSource().getPlayerOrException())))
                        .then(Commands.literal("capture").executes(ctx -> presetCapture(ctx.getSource().getPlayerOrException())))
                        .then(Commands.literal("apply")
                                .executes(ctx -> presetApply(ctx.getSource().getPlayerOrException(), null, false))
                                .then(Commands.argument("profile", StringArgumentType.word())
                                        .executes(ctx -> presetApply(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "profile"), false))
                                        .then(Commands.literal("overwrite")
                                                .executes(ctx -> presetApply(ctx.getSource().getPlayerOrException(),
                                                        StringArgumentType.getString(ctx, "profile"), true))))))
                .then(Commands.literal("save")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                .executes(ctx -> save(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("load")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> load(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("export")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> export(ctx.getSource().getPlayerOrException(),
                                        StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("library")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    List<ShipLibrary.Entry> entries = ShipLibrary.list();
                    if (entries.isEmpty()) {
                        player.displayClientMessage(Component.translatable("shipyard.library.empty"), false);
                    } else {
                        for (ShipLibrary.Entry entry : entries) {
                            player.displayClientMessage(Component.literal(entry.id() + " · "
                                    + entry.name() + " · " + entry.sizeText()), false);
                        }
                    }
                    return 1;
                }));
    }

    private static int presetInfo(ServerPlayer player) {
        ServerLevel shipyard = player.getServer() == null ? null : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            return 0;
        }
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(shipyard).activePlot(player.getUUID());
        if (plot == null) {
            player.displayClientMessage(Component.literal("请先进入造船厂地块。"), false);
            return 0;
        }
        ShipyardShipPreset preset = ShipyardShipPreset.resolveForShipId(plot.shipId);
        String label = plot.shipId == null || plot.shipId.isBlank() ? "未保存工程（默认）" : plot.shipId;
        player.displayClientMessage(Component.literal("[出厂预设 · " + label + "] " + preset.describeShort()), false);
        return 1;
    }

    private static int presetApply(ServerPlayer player, String profileOrShip, boolean overwrite) {
        ServerLevel shipyard = player.getServer() == null ? null : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null || !player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            player.displayClientMessage(Component.literal("请在造船厂编辑维度内执行此命令。"), false);
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
        if (plot == null || !plot.canEdit(player.getUUID())) {
            player.displayClientMessage(Component.literal("当前无权编辑该造船厂地块。"), false);
            return 0;
        }
        ShipyardShipPreset preset;
        if (profileOrShip == null || profileOrShip.isBlank()) {
            preset = ShipyardShipPreset.resolveForShipId(plot.shipId);
        } else {
            ShipyardShipPreset byProfile = ShipyardShipPreset.byProfileName(profileOrShip);
            if (byProfile != null) {
                preset = byProfile;
            } else if (ShipLibrary.validId(profileOrShip)
                    && java.nio.file.Files.isDirectory(ShipLibrary.directory(profileOrShip))) {
                preset = ShipyardShipPreset.resolveForShipId(profileOrShip);
            } else {
                player.displayClientMessage(Component.literal(
                        "未知的预设档位或船库 ID：" + profileOrShip
                                + "（已知档位：cruiser / scout / cargo / gunboat / minimal）"), false);
                return 0;
            }
        }
        ShipyardShipPresetService.ApplySummary summary =
                ShipyardShipPresetService.applyToPlotInWorld(shipyard, plot, preset, overwrite);
        plot.dirty = true;
        data.setDirty();
        ShipyardServer.schedule(player, shipyard, plot);
        player.displayClientMessage(Component.literal("✓ 已应用出厂状态预设（" + preset.profile()
                + (overwrite ? " · 覆盖模式" : " · 保护已有物资") + "）：" + summary.describe()), false);
        return 1;
    }

    private static int presetCapture(ServerPlayer player) {
        ServerLevel shipyard = player.getServer() == null ? null : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null || !player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            player.displayClientMessage(Component.literal("请在造船厂编辑维度内执行此命令。"), false);
            return 0;
        }
        ShipyardSavedData.Plot plot = ShipyardSavedData.get(shipyard).activePlot(player.getUUID());
        if (plot == null || !plot.canEdit(player.getUUID())) {
            player.displayClientMessage(Component.literal("当前无权编辑该造船厂地块。"), false);
            return 0;
        }
        if (plot.shipId == null || plot.shipId.isBlank() || !ShipLibrary.validId(plot.shipId)) {
            player.displayClientMessage(Component.literal("请先将当前潜艇保存到船库，再捕获为该船专属出厂预设。"), false);
            return 0;
        }
        java.nio.file.Path dir = ShipLibrary.directory(plot.shipId);
        ShipLibrary.Entry existing = java.nio.file.Files.isDirectory(dir) ? ShipLibrary.readMeta(dir) : null;
        if (existing == null) {
            player.displayClientMessage(Component.literal("船库中未找到条目 " + plot.shipId + "，请先保存后再捕获预设。"), false);
            return 0;
        }
        if (existing.sample()) {
            player.displayClientMessage(Component.literal("系统只读模板不允许覆盖出厂预设，请先在船库中克隆为个人船只再捕获。"), false);
            return 0;
        }
        boolean isOwner = !existing.ownerUuid().isEmpty()
                && existing.ownerUuid().equals(player.getUUID().toString());
        if (!isOwner && !player.hasPermissions(2)) {
            player.displayClientMessage(Component.literal("无权修改他人船库条目的出厂预设。"), false);
            return 0;
        }
        ShipyardShipPreset captured = ShipyardShipPresetService.captureFromPlotInWorld(
                shipyard, plot, "custom:" + plot.shipId);
        boolean ok = ShipyardShipPreset.writeToDir(dir, captured);
        player.displayClientMessage(Component.literal(ok
                ? "✓ 已捕获当前船的燃料/电力/仓库状态为专属预设（" + plot.shipId + "/state-preset.json）：" + captured.describeShort()
                : "写入出厂预设失败。"), false);
        return ok ? 1 : 0;
    }

    private static int invite(ServerPlayer owner, ServerPlayer target, ShipyardSavedData.Plot.Role role) {
        ServerLevel shipyard = owner.getServer() == null ? null : owner.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        ShipyardSavedData.Plot plot = data.plot(owner.getUUID());
        if (plot == null || target.getUUID().equals(owner.getUUID())) {
            return 0;
        }
        plot.members.put(target.getUUID(), role);
        data.setDirty();
        owner.displayClientMessage(Component.literal("已授予 " + target.getGameProfile().getName() + " 地块权限：" + role.name()), false);
        target.displayClientMessage(Component.literal(owner.getGameProfile().getName() + " 邀请你协作造船（" + role.name() + "），输入 /barotrauma shipyard visit " + owner.getGameProfile().getName() + " 进入"), false);
        return 1;
    }

    private static int kickMember(ServerPlayer owner, ServerPlayer target) {
        ServerLevel shipyard = owner.getServer() == null ? null : owner.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        ShipyardSavedData.Plot plot = data.plot(owner.getUUID());
        if (plot == null) {
            return 0;
        }
        plot.members.remove(target.getUUID());
        if (target.getUUID().equals(plot.writeLockOwner)) {
            plot.writeLockOwner = null;
        }
        data.leaveSharedPlot(target.getUUID());
        ShipyardServer.clearPlayer(target.getUUID());
        data.setDirty();
        owner.displayClientMessage(Component.literal("已移除成员 " + target.getGameProfile().getName()), false);
        return 1;
    }

    private static int visitPlot(ServerPlayer player, ServerPlayer owner) {
        ServerLevel shipyard = player.getServer() == null ? null : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            return 0;
        }
        if (player.level().dimension().equals(ModDimensions.SHIPYARD_TEST)) {
            player.displayClientMessage(Component.literal("请先结束试航后再前往他人地块").withStyle(net.minecraft.ChatFormatting.RED), false);
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        if (!player.level().dimension().equals(ModDimensions.SHIPYARD)) {
            data.allocate(player.getUUID());
            data.recordReturn(player.getUUID(), player.level().dimension().location(),
                    player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        }
        if (!data.joinPlot(player.getUUID(), owner.getUUID())) {
            player.displayClientMessage(Component.literal("你没有该地块的访问权限").withStyle(net.minecraft.ChatFormatting.RED), false);
            return 0;
        }
        ShipyardSavedData.Plot plot = data.activePlot(player.getUUID());
        BlockPos center = ShipyardPlot.center(plot);
        player.teleportTo(shipyard, center.getX() + 0.5D, center.getY() + 2.0D, center.getZ() + 0.5D, 0.0F, 15.0F);
        com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player, com.opamb.barotrauma.network.ShipyardStatePacket.of(plot));
        return 1;
    }

    private static int toggleLock(ServerPlayer owner) {
        ServerLevel shipyard = owner.getServer() == null ? null : owner.getServer().getLevel(ModDimensions.SHIPYARD);
        if (shipyard == null) {
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(shipyard);
        ShipyardSavedData.Plot plot = data.plot(owner.getUUID());
        if (plot == null) {
            return 0;
        }
        plot.writeLockOwner = plot.writeLockOwner == null ? owner.getUUID() : null;
        plot.writeLockAtMs = plot.writeLockOwner != null ? System.currentTimeMillis() : 0L;
        data.setDirty();
        owner.displayClientMessage(Component.literal(plot.writeLockOwner != null ? "已开启独占写锁" : "已释放独占写锁"), false);
        return 1;
    }

    private static int save(ServerPlayer player, String name) {
        ServerLevel level = player.getServer() == null ? null
                : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (level == null) {
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot == null) {
            return 0;
        }
        return ShipyardLibraryServer.save(player, name) ? 1 : 0;
    }

    private static int load(ServerPlayer player, String id) {
        ServerLevel level = player.getServer() == null ? null
                : player.getServer().getLevel(ModDimensions.SHIPYARD);
        if (level == null) {
            return 0;
        }
        ShipyardSavedData data = ShipyardSavedData.get(level);
        ShipyardSavedData.Plot plot = data.plot(player.getUUID());
        if (plot == null) {
            return 0;
        }
        boolean ok = ShipyardStructureIO.load(level, plot, id);
        if (ok) {
            // 旧船的撤销栈不能作用到刚加载的新船坐标上。
            ShipyardServer.clearPlayer(player.getUUID());
            data.setDirty(player.getUUID(), false);
            data.setDirty();
            com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                    com.opamb.barotrauma.network.ShipyardStatePacket.of(plot));
            com.opamb.barotrauma.network.ModNetwork.sendToPlayer(player,
                    com.opamb.barotrauma.network.ShipyardStatusPacket.of(
                            ShipyardValidator.validate(level, plot)));
        }
        player.displayClientMessage(Component.translatable(ok ? "shipyard.library.loaded"
                : "shipyard.library.load_failed", id), ok);
        return ok ? 1 : 0;
    }

    private static int export(ServerPlayer player, String id) {
        boolean ok = ShipyardStructureIO.export(id);
        player.displayClientMessage(Component.translatable(ok ? "shipyard.library.exported"
                : "shipyard.library.export_failed", id), ok);
        return ok ? 1 : 0;
    }
}
