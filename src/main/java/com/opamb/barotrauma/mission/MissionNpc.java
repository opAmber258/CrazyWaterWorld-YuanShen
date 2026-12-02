package com.opamb.barotrauma.mission;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.CampaignMission;
import com.opamb.barotrauma.campaign.CampaignState;
import com.opamb.barotrauma.campaign.MapNode;
import com.opamb.barotrauma.network.MissionStatePacket;
import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.entity.NpcEntity;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.world.DockingBay;
import com.opamb.barotrauma.world.MissionInstance;
import com.opamb.barotrauma.world.StarterOutpost;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 站务员 NPC：站在哨站里发任务（原作里任务由站点/船员发布，海图上再挑）。
 *
 * <p>生成策略：每 2 秒扫一遍在线玩家，玩家在哪个站的范围内（{@link DockingBay#siteAt}），
 * 就确保那个站的固定位置有一个 NPC；已有就不重复生成。这样第一次进世界、
 * 靠泊、读档都能自动补齐，不需要在世界生成里塞实体。</p>
 */
public final class MissionNpc {

    /**
     * 站务员候选站位（站内局部坐标，y 是站内地板上的那一层）。
     *
     * <p>不能写死一个点：教学站在 |x|=6 有纵向隔墙、研究站在 |z|=7 还有横向隔墙，
     * 写死的点常常正好落在墙里（用户实测"哨兵一个都没有"就是这个）。这里按顺序
     * 找第一个"脚下实心、站位和头顶都是空气"的点。</p>
     */
    private static final int[][] SPOT_CANDIDATES = {
            {4, 3}, {3, 3}, {-4, 3}, {4, -3}, {3, -3}, {-3, 3}, {2, 2}, {-2, 2},
            {6, 0}, {-6, 0}, {0, 4}, {0, -4}, {8, 2}, {-8, -2}, {5, -1}, {-5, 1}};
    /** 站内地面层（{@code OutpostBuilder.INNER_MIN_Y}）。 */
    private static final int SPOT_Y = -62;

    private MissionNpc() {
    }

    /** 这个站能放 NPC 的位置；站还没生成好时返回 null。 */
    @Nullable
    public static BlockPos spotFor(ServerLevel level, DockingBay.Site site) {
        return spotFor(level, site, true);
    }

    /** @param requireFree 是否要求 1.6 格内没有其他 NPC（三个服务 NPC 不能叠在一起） */
    @Nullable
    private static BlockPos spotFor(ServerLevel level, DockingBay.Site site, boolean requireFree) {
        for (int[] candidate : SPOT_CANDIDATES) {
            BlockPos pos = site.at(level, candidate[0], SPOT_Y, candidate[1]);
            if (isStationSpot(level, pos, requireFree)) {
                return pos;
            }
        }
        return null;
    }

    private static boolean isStationSpot(ServerLevel level, BlockPos pos, boolean requireFree) {
        return level.isLoaded(pos)
                && level.getBlockState(pos.below()).isSolid()
                && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                && (!requireFree || level.getEntitiesOfClass(NpcEntity.class, new AABB(pos).inflate(1.6D)).isEmpty());
    }

    /**
     * 每 2 秒调用：玩家所在站补齐三个服务 NPC——站务员（任务）、商人（商店）、
     * 医生（医疗诊所）。各自独立站位/独立界面，不是共用一个终端标签页。
     */
    public static void ensureStations(ServerLevel level) {
        var campaign = CampaignState.wallet(level);
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.serverLevel() != level) {
                continue;
            }
            DockingBay.Site site = DockingBay.siteAt(player.getBlockX(), player.getBlockZ());
            if (site == null || com.opamb.barotrauma.world.CampaignLevels.isEntrance(site)
                    || !MissionInstance.outpostExpected(site)) {
                continue;
            }
            var station = campaign.currentStation(site);
            if (station == null) continue;
            if (campaign.round().phase() == com.opamb.barotrauma.campaign.RoundPhase.AT_NODE
                    && com.opamb.barotrauma.campaign.CampaignBorder.hasLockedExit(campaign.map(), station)) {
                ensureRole(level, site, NpcEntity.ROLE_BORDER);
            }
            if (station.services().contains("missions")) ensureRole(level, site, NpcEntity.ROLE_MISSION);
            if (station.services().contains("trade")) ensureRole(level, site, NpcEntity.ROLE_MERCHANT);
            if (station.services().contains("armory")) ensureRole(level, site, NpcEntity.ROLE_ARMORY);
            if (station.services().contains("clinic")) ensureRole(level, site, NpcEntity.ROLE_DOCTOR);
        }
    }

    private static void ensureRole(ServerLevel level, DockingBay.Site site, String role) {
        BlockPos station = site.at(level, 0, SPOT_Y, 0);
        AABB area = new AABB(station).inflate(32.0D);
        java.util.List<NpcEntity> existing = level.getEntitiesOfClass(NpcEntity.class, area,
                npc -> role.equals(npc.role()));
        if (!existing.isEmpty()) {
            // 旧存档迁移：站务员恢复按站点散列的指定皮肤，商人/医生默认史蒂夫。
            for (NpcEntity npc : existing) {
                applyDefaultAppearance(npc, role, site);
            }
            return;
        }
        BlockPos spot = StarterOutpost.staffSpot(level, site, role);
        if (spot != null && !isStationSpot(level, spot, true)) spot = null;
        if (spot == null && station.getY() != SPOT_Y) {
            BlockPos preferred = switch (role) {
                case NpcEntity.ROLE_MERCHANT -> station.offset(-17, 0, 2);
                case NpcEntity.ROLE_ARMORY -> station.offset(-13, 0, 2);
                case NpcEntity.ROLE_DOCTOR -> station.offset(17, 0, 2);
                case NpcEntity.ROLE_BORDER -> station.offset(8, 0, 3);
                default -> station.offset(4, 0, 3);
            };
            if (isStationSpot(level, preferred, true)) {
                spot = preferred;
            }
        }
        if (spot == null) {
            spot = spotFor(level, site, true);
        }
        if (spot == null) {
            return;
        }
        NpcEntity npc = ModEntities.NPC.get().create(level);
        if (npc == null) {
            return;
        }
        double x = spot.getX() + 0.5D;
        double z = spot.getZ() + 0.5D;
        double faceX = site.x() + 0.5D - x;
        double faceZ = site.z() + 0.5D - z;
        float yaw = (float) (Math.atan2(-faceX, faceZ) * 180.0D / Math.PI);
        npc.moveTo(x, spot.getY(), z, yaw, 0.0F);
        npc.setRole(role);
        applyDefaultAppearance(npc, role, site);
        npc.finalizeSpawn(level, level.getCurrentDifficultyAt(spot),
                MobSpawnType.STRUCTURE, null, null);
        level.addFreshEntity(npc);
        BarotraumaMod.LOGGER.info("[station] {} 已生成：站({}, {}) 位置 {} 皮肤 {} slim={}",
                role, site.x(), site.z(), spot, npc.skin(), npc.slim());
    }

    /** 同一个站永远同一个站务员皮肤（站坐标散列到皮肤表）。 */
    private static String skinFor(DockingBay.Site site) {
        return NpcEntity.SKINS[Math.floorMod(site.x() / 64 + site.z() * 7, NpcEntity.SKINS.length)];
    }

    /**
     * 站务员用原先指定的三张皮肤（按站散列）；商人/医生没指定皮肤，用默认史蒂夫。
     *
     * <p>细手臂按皮肤贴图本身决定：{@code opamber} 是 3px 手臂的 slim 皮肤，
     * 另外两张是标准 4px 皮肤。</p>
     */
    private static void applyDefaultAppearance(NpcEntity npc, String role, DockingBay.Site site) {
        if (NpcEntity.ROLE_MISSION.equals(role)) {
            String skin = skinFor(site);
            npc.setSkin(skin);
            npc.setSlim(NpcEntity.isSlimSkin(skin));
        } else {
            npc.setSkin(NpcEntity.DEFAULT_SKIN);
            npc.setSlim(false);
        }
    }

    /**
     * 右键站务员：先打招呼（对话界面），不直接发任务。
     *
     * <p>照原作：和站务员对话 → 选“有什么活儿”拿到具体委托 → 打开海图选目的地、
     * 勾任务 → 下潜。任务在对话里发放并绑定目的地。</p>
     */
    public static void talk(ServerPlayer player, NpcEntity npc) {
        ServerLevel level = player.serverLevel();
        var campaign = CampaignState.wallet(level);
        var station = campaign.currentStation(DockingBay.siteAt(npc.getBlockX(), npc.getBlockZ()));
        if (station == null || !station.services().contains("missions")) return;
        int node = station.id();
        com.opamb.barotrauma.campaign.CampaignManager.sync(player);
        ModNetwork.sendToPlayer(player,
                com.opamb.barotrauma.network.MissionStatePacket.build(player, level));
        ModNetwork.sendToPlayer(player,
                new com.opamb.barotrauma.network.NpcDialoguePacket(
                        com.opamb.barotrauma.network.NpcDialoguePacket.GREETING, node, new int[0]));
    }

    /** 对话里选“有什么活儿”：本轮第一次访问最多发 3 条报价，之后只回已有的。 */
    public static void askForWork(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        var nearby = level.getEntitiesOfClass(NpcEntity.class, player.getBoundingBox().inflate(8.0D),
                candidate -> NpcEntity.ROLE_MISSION.equals(candidate.role())
                        && player.distanceToSqr(candidate) <= 64.0D);
        if (nearby.isEmpty()) return;
        NpcEntity npc = nearby.get(0);
        var campaign = CampaignState.wallet(level);
        var station = campaign.currentStation(DockingBay.siteAt(npc.getBlockX(), npc.getBlockZ()));
        if (station == null || !station.services().contains("missions")) return;
        int node = station.id();
        MissionSavedData data = MissionSavedData.get(level);
        List<Integer> granted = java.util.List.of();
        if (data.beginVisit(node)) {
            granted = ColdCavernsMissionEvents.publish(level, campaign, station, data,
                    destinationsFor(campaign, node));
            if (!granted.isEmpty()) {
                for (ServerPlayer crew : level.players()) {
                    if (crew != player) ModNetwork.sendToPlayer(crew, MissionStatePacket.build(crew, level));
                }
            }
        }
        List<Integer> offers = data.offerIds(node);
        int phase = !granted.isEmpty()
                ? com.opamb.barotrauma.network.NpcDialoguePacket.GRANTED
                : offers.isEmpty()
                ? com.opamb.barotrauma.network.NpcDialoguePacket.NO_MISSIONS
                : com.opamb.barotrauma.network.NpcDialoguePacket.ALREADY;
        List<Integer> shown = granted.isEmpty() ? offers : granted;
        int[] ids = shown.stream().mapToInt(Integer::intValue).toArray();
        ModNetwork.sendToPlayer(player,
                com.opamb.barotrauma.network.MissionStatePacket.build(player, level));
        ModNetwork.sendToPlayer(player,
                new com.opamb.barotrauma.network.NpcDialoguePacket(phase, node, ids));
    }

    static boolean canPublishOn(Mission mission, MapNode from, MapNode to) {
        if (to == null || !to.services().contains("trade")) return false;
        return switch (mission.type) {
            case DELIVERY -> true;
            // 该模板来自特定的分离主义事件，常规货运事件不会发布。
            case URGENT_DELIVERY, SALVAGE, RECON -> false;
            case MINERAL -> mineralRoute(from.locationType(), to.locationType());
        };
    }

    /** Missions.xml 中 collectminerals_mainpath 的三种矿物共用的站型配对。 */
    private static boolean mineralRoute(String from, String to) {
        return switch (from) {
            case "outpost" -> List.of("city", "outpost", "military", "research", "mine").contains(to);
            case "city", "military", "research" -> to.equals("mine");
            case "mine" -> true;
            default -> false;
        };
    }

    /** 本站可到达的相邻节点。货运的目的地另外按站型过滤。 */
    private static List<Integer> destinationsFor(com.opamb.barotrauma.campaign.CampaignState campaign, int node) {
        return campaign.node(node).neighbors().stream()
                .filter(next -> campaign.connects(node, next)).toList();
    }

    /** 海图勾选的这批报价能不能接（站里挂着 / 目的地一致 / 还没被接走 / 总条数不超 3）。 */
    public static boolean canBook(ServerLevel level, ServerPlayer player,
                                  int origin, int destination, List<Integer> ids) {
        if (ids.size() > CampaignMission.DEFAULT_SELECTION_LIMIT
                || new java.util.HashSet<>(ids).size() != ids.size()) {
            return false;
        }
        MissionSavedData data = MissionSavedData.get(level);
        if (data.activeMissions(player.getUUID()).size() + ids.size()
                > MissionSavedData.MAX_ACTIVE) {
            return false;
        }
        MapNode target = CampaignState.get(level).node(destination);
        if (target == null) return false;
        for (int id : ids) {
            Mission mission = data.missions().get(id);
            if (mission == null || mission.state() != Mission.State.OFFERED
                    || mission.assignedTo() != null
                    || data.offerDestination(origin, id) != destination
                    || ((mission.type == MissionType.DELIVERY || mission.type == MissionType.URGENT_DELIVERY)
                        && !target.services().contains("trade"))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 接取客户端勾选的任务（最多 {@link MissionSavedData#MAX_ACTIVE} 条）。
     * 货运类接取时立刻把货装到船上货架。
     */
    public static void accept(ServerPlayer player, int origin, int destination,
                              List<Integer> ids) {
        ServerLevel level = player.serverLevel();
        MissionSavedData data = MissionSavedData.get(level);
        if (ids.size() > MissionSavedData.MAX_ACTIVE) {
            player.sendSystemMessage(Component.literal("一趟最多接 "
                    + MissionSavedData.MAX_ACTIVE + " 条任务").withStyle(net.minecraft.ChatFormatting.RED));
            return;
        }
        int accepted = 0;
        for (int id : ids) {
            if (!data.accept(player.getUUID(), id, origin, destination, level.getGameTime())) {
                continue;
            }
            Mission mission = data.missions().get(id);
            if (mission == null) {
                continue;
            }
            accepted++;
            if (mission.type == MissionType.DELIVERY || mission.type == MissionType.URGENT_DELIVERY) {
                boolean hasFreeShelf = MissionCargo.hasFreeShelf(level, player);
                int crates = MissionCargo.spawn(level, player, mission);
                if (crates <= 0) {
                    data.abandon(player.getUUID(), id);
                    player.sendSystemMessage(Component.literal(
                                    "任务 #" + id + " 装货失败：船上找不到能放货的箱子货架")
                            .withStyle(net.minecraft.ChatFormatting.RED));
                    continue;
                }
                player.sendSystemMessage(Component.literal(
                                "已接任务 #" + id + "：货物已装船 " + crates + " 箱（每箱 "
                                        + mission.cargoPerCrate() + " 马克），靠泊目的站自动结算"
                                        + (hasFreeShelf ? ""
                                        : "；船上没有空货架格，箱子散放在船上（货架顶或脚边）"))
                        .withStyle(net.minecraft.ChatFormatting.AQUA));
            } else {
                player.sendSystemMessage(Component.literal(
                                "已接任务 #" + id + "：" + describe(mission))
                        .withStyle(net.minecraft.ChatFormatting.GOLD));
            }
        }
        if (accepted == 0) {
            player.sendSystemMessage(Component.literal(
                            "没有接到任务：一趟最多 " + MissionSavedData.MAX_ACTIVE
                                    + " 条，或这几条已经被接走")
                    .withStyle(net.minecraft.ChatFormatting.RED));
        }
        data.setDirty();
        ModNetwork.sendToPlayer(player,
                com.opamb.barotrauma.network.MissionStatePacket.build(player, level));
    }

    private static String describe(Mission mission) {
        return switch (mission.type) {
            case SALVAGE -> "打捞黑匣子（目标 "
                    + mission.target.getX() + ", " + mission.target.getY() + ", "
                    + mission.target.getZ() + "）";
            case RECON -> "前往目标点侦察";
            case DELIVERY, URGENT_DELIVERY -> "货运";
            case MINERAL -> "采集 " + mission.minerals().stream().map(ore ->
                    MissionProgress.mineralName(ore.item()) + " ×" + ore.count())
                    .collect(java.util.stream.Collectors.joining("、")) + "（靠泊后交付实际收集量的 "
                    + Math.round(mission.mineralHandover() * 100) + "%）";
        };
    }
}
