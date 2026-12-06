package com.opamb.barotrauma.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.campaign.CampaignBorder;
import com.opamb.barotrauma.campaign.CampaignFaction;
import com.opamb.barotrauma.campaign.CampaignManager;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.GeneratedCampaignMap;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.campaign.RoundPhase;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.entity.NpcEntity;
import com.opamb.barotrauma.mission.Mission;
import com.opamb.barotrauma.mission.MissionCatalog;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.world.BeaconStation;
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
import java.util.List;

final class CampaignAcceptanceCommand {
    private CampaignAcceptanceCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> teleportNode() {
        return Commands.literal("tp").requires(source -> source.hasPermission(2))
                .then(Commands.literal("beacon")
                        .executes(context -> teleportBeacon(context, null))
                        .then(Commands.argument("destination", IntegerArgumentType.integer(0))
                                .executes(context -> teleportBeacon(context,
                                        IntegerArgumentType.getInteger(context, "destination")))));
    }

    private static int teleportBeacon(CommandContext<CommandSourceStack> context, Integer destination)
            throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        ServerLevel deep = player.serverLevel();
        if (!deep.dimension().equals(ModDimensions.THE_DEEP) || !player.isAlive() || player.isSpectator()) {
            return fail(source, "请在深海战役中使用信标定位");
        }
        var state = CampaignState.get(deep);
        var round = state.round();
        if (round.isDiving()) {
            if (destination != null && destination != round.destination()) {
                return fail(source, "当前已出航。指定的目的节点必须与本航段一致。");
            }
            BlockPos sonar = round.beacon();
            if (sonar == null || !(deep.getBlockEntity(sonar) instanceof ShipCoreBlockEntity core)
                    || !core.isBeaconSonar()) {
                return fail(source, "当前航段没有已加载的信标站");
            }
            if (!standNear(player, sonar, Vec3.atCenterOf(sonar), false, true)) {
                return fail(source, "信标声呐旁没有可安全传送的空位");
            }
            line(source, Component.literal("已到信标声呐旁 #" + round.origin() + " → #" + round.destination()
                    + "。可右键检查声呐，前往站内反应堆供电。"));
            return 1;
        }
        if (round.phase() != RoundPhase.AT_NODE || state.map() == null) {
            return fail(source, "请等战役进入可出航状态");
        }
        var current = state.node(state.currentNode());
        var next = current.neighbors().stream()
                .filter(id -> destination == null || destination.equals(id))
                .filter(id -> eligibleBeacon(state.map().edge(current.id(), id)))
                .findFirst();
        if (next.isEmpty()) {
            return fail(source, "本站没有符合条件的相邻未激活信标。请从海图到相邻航路点后再试。");
        }
        if (!CampaignManager.requestTravel(player, current.id(), next.get(), List.of())) return 0;
        line(source, Component.literal("已请求出航至 #" + next.get()
                + "。出现「全员已登船」后再执行 /barotrauma campaign tp beacon 进入信标站。"));
        return 1;
    }

    private static boolean eligibleBeacon(GeneratedCampaignMap.Edge edge) {
        return edge != null && edge.navigable() && !edge.beaconActive() && BeaconStation.supports(edge);
    }

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        var root = Commands.literal("verify").requires(source -> source.hasPermission(2))
                .executes(CampaignAcceptanceCommand::report)
                .then(Commands.literal("station")
                        .then(Commands.argument("node", IntegerArgumentType.integer(0))
                                .executes(CampaignAcceptanceCommand::inspect)))
                .then(Commands.literal("border").executes(CampaignAcceptanceCommand::border)
                        .then(Commands.literal("jump")
                                .executes(context -> borderJump(context, null, null))
                                .then(Commands.literal("coalition")
                                        .executes(context -> borderJump(context, null, CampaignFaction.COALITION)))
                                .then(Commands.literal("separatists")
                                        .executes(context -> borderJump(context, null, CampaignFaction.SEPARATISTS)))
                                .then(Commands.argument("station", IntegerArgumentType.integer(0))
                                        .executes(context -> borderJump(context,
                                                IntegerArgumentType.getInteger(context, "station"), null))))
                        .then(Commands.literal("reputation")
                                .then(Commands.argument("value", IntegerArgumentType.integer(-100, 100))
                                        .executes(CampaignAcceptanceCommand::borderReputation))))
                .then(Commands.literal("beacon").executes(CampaignAcceptanceCommand::beacon))
                .then(Commands.literal("encounters").executes(CampaignAcceptanceCommand::encounters))
                .then(Commands.literal("helm").executes(CampaignAcceptanceCommand::helm))
                .then(Commands.literal("approach").executes(CampaignAcceptanceCommand::approach));
        var npc = Commands.literal("npc");
        for (String role : new String[]{NpcEntity.ROLE_MISSION, NpcEntity.ROLE_MERCHANT,
                NpcEntity.ROLE_DOCTOR, NpcEntity.ROLE_ARMORY, NpcEntity.ROLE_BORDER}) {
            npc.then(Commands.literal(role).executes(context -> goToNpc(context, role)));
        }
        return root.then(npc);
    }

    private static int borderJump(CommandContext<CommandSourceStack> context, Integer destination,
                                  CampaignFaction faction) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayerOrException();
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var map = CampaignState.get(deep).map();
        if (map == null) return fail(source, "当前存档没有生成海图，请从新战役起始站执行");

        var candidates = map.nodes().stream()
                .filter(node -> CampaignBorder.hasLockedExit(map, node))
                .filter(node -> faction == null || CampaignBorder.faction(node) == faction)
                .toList();
        if (candidates.isEmpty()) return fail(source, "当前海图没有符合条件的待放行关口");
        if (destination != null && candidates.stream().noneMatch(node -> node.id() == destination)) {
            var options = candidates.stream().map(node -> "#" + node.id() + " " + node.faction()).toList();
            return fail(source, "种子 " + map.seed() + " 的待放行关口：" + String.join("、", options)
                    + "。也可直接运行 /barotrauma campaign verify border jump");
        }
        int station = destination == null ? candidates.get(0).id() : destination;
        String error = CampaignManager.requestBorderJump(player, station);
        if (error != null) return fail(source, error);
        line(source, Component.literal("正在装配潜艇并直达边境站 #" + station + "，请等抵达提示。"));
        return 1;
    }

    private static int borderReputation(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        int value = IntegerArgumentType.getInteger(context, "value");
        if (deep == null || !CampaignState.get(deep).setBorderTestReputation(value)) {
            return fail(source, "当前没有待放行的寒冷深穴关口");
        }
        com.opamb.barotrauma.BarotraumaMod.LOGGER.info("[border] acceptance fixture reputation={} by={}",
                value, source.getTextName());
        CampaignManager.syncAll(source.getServer());
        return border(context);
    }

    private static int border(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var state = CampaignState.get(deep);
        var map = state.map();
        if (map == null) return fail(source, "旧固定海图没有边境");
        var round = state.round();
        line(source, Component.literal("种子 " + map.seed() + "，当前位置 #" + state.currentNode()
                + "，阶段 " + round.phase() + "，银行 " + state.credits() + "，声望 " + state.factionReputations()));
        for (var edge : map.edges()) {
            if (edge.type() != com.opamb.barotrauma.world.level.LevelType.COLD_CAVERNS_TRANSITION) continue;
            var first = map.node(edge.first());
            var second = map.node(edge.second());
            var station = first.zone() == 1 ? first : second;
            var far = first.zone() == 2 ? first : second;
            line(source, Component.literal("#" + station.id() + " ↔ #" + far.id() + " " + station.faction()
                    + "，" + (edge.locked() ? "封锁" : "已放行") + "，边种子 " + edge.seed()));
        }
        if (round.isDiving() && source.getEntity() instanceof ServerPlayer player && player.serverLevel() == deep) {
            var loaded = CampaignLevels.regionConnection(player.getBlockX(), player.getBlockZ());
            var sampled = loaded == null ? null : loaded.level(0);
            var edge = loaded == null ? null : loaded.edge();
            var biome = edge == null ? "coldcaverns" : (map.node(edge.first()).mapX() > map.node(edge.second()).mapX()
                    ? map.node(edge.first()).biome() : map.node(edge.second()).biome());
            line(source, Component.literal("航次 #" + round.origin() + " → #" + round.destination()
                    + "，存档预设 " + round.levelType() + " / " + round.levelSeed()
                    + "，玩家实地 " + (sampled == null ? "无航段" : biome + " / " + sampled.type().id() + " / " + sampled.seed())
                    + "，玩家 " + player.position() + "，艇 " + VsPilot.shipPosition()
                    + "，全员在艇 " + CampaignManager.crewAboard(deep)));
        }
        return 1;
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
            var edge = state.map() == null ? null : state.map().edge(current.id(), id);
            String beacon = edge != null && edge.survey().beacon()
                    ? "，信标 " + BeaconStation.selectTemplate(edge.seed(), edge.difficulty())
                            + (edge.beaconActive() ? " 已激活" : " 未激活")
                    : "，无信标";
            line(source, Component.literal("相邻 #" + id + " ").append(neighbor.displayName())
                    .append(Component.literal(" [" + neighbor.locationType() + "] 可见报价 " + count + beacon)));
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

    private static int encounters(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var state = CampaignState.get(deep);
        var round = state.round();
        if (!round.isDiving()) return fail(source, "当前没有航次");
        var edge = state.map() == null ? null : state.map().edge(round.origin(), round.destination());
        line(source, Component.literal(com.opamb.barotrauma.campaign.HammerheadEncounters.describe(round, edge, deep.getGameTime())));
        return 1;
    }

    private static int beacon(CommandContext<CommandSourceStack> context) {
        var source = context.getSource();
        var deep = source.getServer().getLevel(ModDimensions.THE_DEEP);
        if (deep == null) return fail(source, "深海维度未加载");
        var state = CampaignState.get(deep);
        var round = state.round();
        var edge = state.map() == null ? null : state.map().edge(round.origin(), round.destination());
        if (!round.isDiving() || edge == null || !edge.survey().beacon()) {
            return fail(source, "当前航段无信标");
        }
        BlockPos position = round.beacon();
        String detail = "信标 #" + round.origin() + " → #" + round.destination()
                + "，模板 " + BeaconStation.selectTemplate(edge.seed(), edge.difficulty())
                + "，战役已激活=" + edge.beaconActive()
                + "，副目标=" + CampaignManager.hasBeaconObjective(state)
                + "，曾上线=" + round.beaconObjectiveShown() + "，银行=" + state.credits();
        if (position == null) {
            detail += "，设施未加载";
        } else if (deep.hasChunkAt(position)
                && deep.getBlockEntity(position) instanceof com.opamb.barotrauma.blockentity.ShipCoreBlockEntity core) {
            double voltage = core.state() == null ? 0 : core.operatingVoltage(deep, core.state(), false);
            detail += "，声呐=" + position.toShortString() + "，瞬时传输=" + BeaconStation.working(deep, position)
                    + "，模式=" + core.sonarCycle().mode() + "，耐久=" + Math.round(core.condition())
                    + "，电压=" + Math.round(voltage * 100) + "%";
        } else {
            detail += "，声呐=" + position.toShortString() + "，声呐方块实体不可用";
        }
        com.opamb.barotrauma.BarotraumaMod.LOGGER.info("[beacon] {}", detail);
        line(source, Component.literal(detail));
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
        return standNear(player, center, lookAt, outpost, false);
    }

    private static boolean standNear(ServerPlayer player, BlockPos center, Vec3 lookAt, boolean outpost,
                                     boolean beacon) {
        ServerLevel deep = player.serverLevel();
        for (int dy : new int[]{0, -1, 1}) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos feet = center.relative(direction).offset(0, dy, 0);
                Vec3 position = Vec3.atBottomCenterOf(feet);
                if (!deep.hasChunkAt(feet) || !deep.getBlockState(feet.below()).isSolid()
                        || (outpost && !OceanEnvironment.isInOutpostDryZone(deep, position))
                        || (!beacon && OceanEnvironment.isSubmerged(deep, position.add(0, 1.62, 0)))
                        || !deep.noCollision(player, player.getBoundingBox().move(position.subtract(player.position())))) {
                    continue;
                }
                player.stopRiding();
                if (beacon) CampaignManager.detachForBeaconTeleport(player);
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

