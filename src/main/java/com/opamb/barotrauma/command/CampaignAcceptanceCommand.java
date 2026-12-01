package com.opamb.barotrauma.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.opamb.barotrauma.campaign.CampaignManager;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.entity.NpcEntity;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionCatalog;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.CampaignLevels;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.OceanEnvironment;
import com.opamb.barotrauma.world.StarterSub;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

final class CampaignAcceptanceCommand {
    private CampaignAcceptanceCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        var root = Commands.literal("verify").requires(source -> source.hasPermission(2))
                .executes(CampaignAcceptanceCommand::report)
                .then(Commands.literal("station")
                        .then(Commands.argument("node", IntegerArgumentType.integer(0))
                                .executes(CampaignAcceptanceCommand::inspect)))
                .then(Commands.literal("helm").executes(CampaignAcceptanceCommand::helm))
                .then(Commands.literal("approach").executes(CampaignAcceptanceCommand::approach));
        var npc = Commands.literal("npc");
        for (String role : new String[]{NpcEntity.ROLE_MISSION, NpcEntity.ROLE_MERCHANT,
                NpcEntity.ROLE_DOCTOR, NpcEntity.ROLE_ARMORY}) {
            npc.then(Commands.literal(role).executes(context -> goToNpc(context, role)));
        }
        return root.then(npc);
    }

    private static int report(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        ServerLevel deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var state = CampaignState.get(deep);
        MapNode current = state.node(state.currentNode());
        if (current == null) return fail(source, "当前站点不存在");
        var data = MissionSavedData.get(deep);
        var offers = data.offerIds(current.id());
        line(source, Component.literal("共享资金 " + state.credits() + " 马克，阶段 " + state.round().phase()
                + "，目的节点 " + state.round().destination() + "，世界步 " + state.worldSteps()));
        stationInfo(source, state, current);
        line(source, Component.literal("派系声望 " + state.factionReputations()));
        line(source, Component.literal("本站还可接 " + offers.size() + " 份，已选 " + state.selectedMissions()));
        for (int id : offers) {
            int dest = data.offerDestination(current.id(), id);
            line(source, Component.literal("报价 #" + id + " " + template(id) + " → #" + dest));
        }
        for (int id : current.neighbors()) {
            var neighbor = state.node(id);
            if (neighbor == null || !state.connects(current.id(), id)) continue;
            long count = offers.stream().filter(offer -> data.offerDestination(current.id(), offer) == id).count();
            line(source, Component.literal("相邻 #" + id + " ").append(neighbor.displayName())
                    .append(Component.literal(" [" + neighbor.locationType() + "] 可见报价 " + count)));
        }
        if (source.getEntity() instanceof ServerPlayer player) {
            for (Mission mission : data.activeMissions(player.getUUID())) {
                line(source, Component.literal("进行中 #" + mission.id + " " + template(mission.id)
                        + " " + mission.state() + " #" + mission.originNode() + " → #" + mission.destinationNode()
                        + "，起航装箱 " + mission.cargoTotal()));
            }
        }
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        ServerLevel deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var state = CampaignState.get(deep);
        var node = state.node(IntegerArgumentType.getInteger(context, "node"));
        if (node == null) return fail(source, "地图里没有该节点");
        stationInfo(source, state, node);
        return 1;
    }

    private static void stationInfo(CommandSourceStack source, CampaignState state, MapNode node) {
        line(source, Component.literal("#" + node.id() + " ").append(node.displayName())
                .append(Component.literal(" [" + node.locationType() + "] 派系 " + node.faction()
                        + "，地点声望 " + state.locationReputation(node) + "，服务 " + node.services())));
    }

    private static String template(int id) {
        var spec = MissionCatalog.offer(id);
        return spec == null ? "未知模板" : spec.nameZh() + " (" + spec.id() + ")";
    }

    private static int goToNpc(CommandContext<CommandSourceStack> context, String role) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        ServerLevel deep = player.serverLevel();
        DockingBay.Site site = currentSite(player);
        if (site == null) return fail(source, "请先在当前战役哨站停泊");
        var area = new AABB(site.at(0, -62, 0)).inflate(40, 20, 40);
        var npc = deep.getEntitiesOfClass(NpcEntity.class, area,
                        candidate -> candidate.isAlive() && role.equals(candidate.role())).stream()
                .min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        if (npc == null) return fail(source, "当前站未找到已生成的 " + role + "。进站稍等，再用 verify 核对服务。");
        if (!standNear(player, npc.blockPosition(), npc.getEyePosition(), true)) {
            return fail(source, "NPC 周围没有可站立的干燥空位");
        }
        line(source, Component.literal("已到 ").append(npc.getDisplayName()).append(Component.literal(" 身边。请右键交互。")));
        return 1;
    }

    private static int helm(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        DockingBay.Site site = currentSite(player);
        if (site == null) return fail(source, "请先在当前战役哨站停泊");
        ServerLevel deep = player.serverLevel();
        BlockPos core = DockingBay.dockCore(site, StarterSub.layout(deep));
        if (!(deep.getBlockEntity(core) instanceof com.opamb.barotrauma.blockentity.ShipCoreBlockEntity)) {
            return fail(source, "此泊位未找到已停靠的导航终端");
        }
        if (!standNear(player, core, Vec3.atCenterOf(core), false)) {
            return fail(source, "导航终端周围没有可站立的干燥空位");
        }
        line(source, Component.literal("已到艇内导航终端旁。请用导航终端或海图出航。"));
        return 1;
    }

    private static DockingBay.Site currentSite(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !player.serverLevel().dimension().equals(ModDimensions.THE_DEEP)) {
            return null;
        }
        var state = CampaignState.get(player.serverLevel());
        return state.round().phase() == RoundPhase.AT_NODE ? CampaignManager.currentSite(state) : null;
    }

    private static boolean standNear(ServerPlayer player, BlockPos center, Vec3 lookAt, boolean outpost) {
        ServerLevel deep = player.serverLevel();
        for (int dy : new int[]{0, -1, 1}) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos feet = center.relative(direction).offset(0, dy, 0);
                Vec3 position = Vec3.atBottomCenterOf(feet);
                if (!deep.hasChunkAt(feet) || !deep.getBlockState(feet.below()).isSolid()
                        || (outpost && !OceanEnvironment.isInOutpostDryZone(deep, position))
                        || OceanEnvironment.isSubmerged(deep, position.add(0, 1.62, 0))
                        || !deep.noCollision(player, player.getBoundingBox().move(position.subtract(player.position())))) {
                    continue;
                }
                player.stopRiding();
                player.teleportTo(deep, position.x, position.y, position.z, player.getYRot(), 0);
                player.setDeltaMovement(Vec3.ZERO);
                player.fallDistance = 0;
                player.lookAt(EntityAnchorArgument.Anchor.EYES, lookAt);
                return true;
            }
        }
        return false;
    }

    private static int approach(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        ServerLevel deep = player.serverLevel();
        if (!deep.dimension().equals(ModDimensions.THE_DEEP) || !player.isAlive() || player.isSpectator()
                || VsPilot.activeLevel() != deep || !VsPilot.isAboard(deep, player)) {
            return fail(source, "请在已经出航的战役潜艇内执行");
        }
        var round = CampaignState.get(deep).round();
        if (!round.isDiving() || !round.connection() || !round.endHasOutpost()) {
            return fail(source, "当前没有前往哨站的航程");
        }
        var end = CampaignLevels.destination(round);
        if (end == null) return fail(source, "当前航程没有目标入口");
        int destination = round.destination();
        String message = VsPilot.dockAtCampaignEntrance(deep, end);
        if (VsPilot.hasShip()) return fail(source, message);
        line(source, Component.literal("已对接目的站 #" + destination + "。" + message));
        return 1;
    }

    private static void line(CommandSourceStack source, Component text) {
        source.sendSuccess(() -> text, false);
    }

    private static int fail(CommandSourceStack source, String text) {
        source.sendFailure(Component.literal(text));
        return 0;
    }
}

