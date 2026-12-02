package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.data.MissionSavedData;
import com.opamb.barotrauma.world.DockingBay;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 战役的世界存档：当前节点、共享资金、已访问节点、当前巡回、回档快照。
 *
 * <p>共享钱包是 v1 唯一的经济来源；旧版 {@link MissionSavedData} 里按玩家存的
 * credits 会在第一次访问钱包时一次性迁移进来（见 {@link #wallet}）。</p>
 */
public final class CampaignState extends SavedData {

    public static final String NAME = "barotrauma_campaign";
    /** 1.15.33.2 中等启动资金减去现有起始艇儒艮号的船价。 */
    private static final int INITIAL_CREDITS = 8500 - 5000;

    private int currentNode = CampaignMap.START_NODE;
    private int credits = INITIAL_CREDITS;
    private int roundsCompleted;
    private int worldSteps;
    private final CampaignSettlement settlement = new CampaignSettlement();
    private long roundSerial;
    private java.util.List<String> selectedMissions = java.util.List.of();
    private final Set<Integer> visited = new LinkedHashSet<>();
    private final Set<Long> passed = new LinkedHashSet<>();
    private GeneratedCampaignMap map;
    private boolean initializedMap;
    private final RoundState round = new RoundState();
    @Nullable
    private CompoundTag snapshot;
    private final java.util.EnumMap<CampaignFaction, Integer> reputation =
            new java.util.EnumMap<>(CampaignFaction.class);
    /** 旧版按玩家余额是否已迁入；标记放在战役存档顶层，不参与回档快照。 */
    private boolean legacyCreditsMigrated;
    /**
     * 下一个可用的副本 slot。只增不减，**不参与回档快照**：失败/回滚后重试会换新 slot，
     * 避免复用一个已经按“无人航路点”生成过（没有站）的区块。
     */
    private int nextInstanceSlot;

    public CampaignState() {
        visited.add(currentNode);
    }

    public static CampaignState get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                CampaignState::load, CampaignState::new, NAME);
    }

    /**
     * 共享钱包入口：读取战役状态，并顺带把旧版按玩家余额迁入（一次性）。
     *
     * <p>只应在 {@code barotrauma:the_deep} 维度调用——钱包固定挂在这个维度。</p>
     */
    public static CampaignState wallet(ServerLevel level) {
        CampaignState state = get(level);
        MissionSavedData.get(level).migrateLegacyCreditsTo(state);
        return state;
    }

    public java.util.List<String> selectedMissions() { return selectedMissions; }

    public void selectMissions(java.util.List<String> ids) {
        selectedMissions = java.util.List.copyOf(ids);
        setDirty();
    }

    public void initializeMap(long worldSeed, boolean legacyFixture) {
        if (initializedMap) return;
        if (!legacyFixture) map = GeneratedCampaignMap.generate(Long.toString(worldSeed));
        initializedMap = true;
        setDirty();
    }

    public GeneratedCampaignMap map() { return map; }

    CampaignBorder.Result requestPassage(boolean pay) {
        var station = node(currentNode);
        var faction = CampaignBorder.faction(station);
        if (round.phase() != RoundPhase.AT_NODE || faction == null
                || !CampaignBorder.hasLockedExit(map, station)) return CampaignBorder.Result.UNAVAILABLE;

        boolean free = reputation(faction) >= CampaignBorder.REQUIRED_REPUTATION;
        if (!free && !pay) return CampaignBorder.Result.OFFER;
        if (!free && credits < CampaignBorder.PRICE) return CampaignBorder.Result.INSUFFICIENT;

        var updated = map.unlockAt(station);
        if (!free) credits -= CampaignBorder.PRICE;
        map = updated;
        setDirty();
        return free ? CampaignBorder.Result.REPUTATION : CampaignBorder.Result.PAID;
    }

    boolean settleBeacon(int from, int to, boolean transmitting) {
        if (!transmitting) return false;
        var edge = map == null ? null : map.edge(from, to);
        if (edge == null || !edge.survey().beacon() || edge.beaconActive()) return false;
        map = map.activateBeacon(edge);
        addCredits(1500);
        return true;
    }

    void removeUnplacedBeacon(int from, int to) {
        var edge = map == null ? null : map.edge(from, to);
        if (edge == null || !edge.survey().beacon() || edge.beaconActive()) return;
        map = map.removeBeacon(edge);
        setDirty();
    }

    public MapNode node(int node) {
        return map == null ? CampaignMap.node(node) : map.node(node);
    }

    public boolean connects(int from, int to) {
        if (map == null) return CampaignMap.connects(from, to);
        var edge = map.edge(from, to);
        return edge != null && edge.navigable();
    }

    public int currentNode() {
        return currentNode;
    }

    public int credits() {
        return credits;
    }

    public int reputation(CampaignFaction faction) {
        return reputation.getOrDefault(faction, faction.initialReputation());
    }

    /** 地点声望读取当前统治派系，和 1.15.33.2 的 Location.Reputation 一致。 */
    public int locationReputation(MapNode location) {
        CampaignFaction faction = CampaignFaction.fromId(location.faction());
        return faction == null ? 0 : reputation(faction);
    }

    @Nullable
    public MapNode currentStation(DockingBay.Site site) {
        MapNode location = node(currentNode);
        return location != null && location.type() == NodeType.OUTPOST
                && site != null && site.equals(CampaignManager.currentSite(this)) ? location : null;
    }

    public java.util.Map<CampaignFaction, Integer> factionReputations() {
        var values = new java.util.EnumMap<CampaignFaction, Integer>(CampaignFaction.class);
        for (CampaignFaction faction : CampaignFaction.values()) values.put(faction, reputation(faction));
        return java.util.Map.copyOf(values);
    }

    void rewardMissionReputation(com.opamb.barotrauma.mission.Mission mission) {
        var spec = com.opamb.barotrauma.mission.MissionCatalog.offer(mission.id);
        if (spec == null || spec.reputation() == null) return;
        MapNode origin = node(mission.originNode());
        var reward = spec.reputation();
        CampaignFaction faction = reward.resolve(origin == null ? "" : origin.faction());
        if (faction == null) return;
        if (reward.amount() != 0) changeReputation(faction, reward.amount());
        if (reward.opposing() != 0) changeReputation(faction.opposing(), reward.opposing());
    }

    /** OP acceptance fixture at the current, still locked Cold Caverns checkpoint. */
    public boolean setBorderTestReputation(int value) {
        var station = node(currentNode);
        if (round.phase() != RoundPhase.AT_NODE || !CampaignBorder.hasLockedExit(map, station)) return false;
        reputation.put(CampaignBorder.faction(station), CampaignFaction.clampReputation(value));
        setDirty();
        return true;
    }

    private void changeReputation(CampaignFaction faction, int delta) {
        reputation.put(faction, CampaignFaction.clampReputation(reputation(faction) + delta));
        setDirty();
    }

    public int roundsCompleted() {
        return roundsCompleted;
    }

    public int worldSteps() { return worldSteps; }

    boolean wasSettled(int node) { return settlement.wasSettled(node); }

    void progressWorld(int steps) {
        if (steps <= 0) return;
        if (map != null) {
            for (int step = 0; step < steps; step++) {
                map = settlement.progress(map, visited, currentNode, round.destination(),
                        () -> java.util.concurrent.ThreadLocalRandom.current().nextDouble());
            }
        }
        worldSteps = saturatedAdd(worldSteps, steps);
        for (CampaignFaction faction : CampaignFaction.values()) {
            int value = reputation(faction);
            if (value < -50) changeReputation(faction, Math.min(steps, -50 - value));
        }
        setDirty();
    }

    long roundSerial() { return roundSerial; }

    public Set<Integer> visited() {
        return Set.copyOf(visited);
    }

    public Set<Long> passed() {
        return Set.copyOf(passed);
    }

    public RoundState round() {
        return round;
    }

    /**
     * 取一个未使用过的副本 slot（至少是已完成轮数）。失败重试不会复用旧 slot，
     * 已经按另一种站点类型生成过的区块不会被错误沿用。
     */
    public int takeInstanceSlot() {
        int slot = Math.max(roundsCompleted, nextInstanceSlot);
        nextInstanceSlot = slot + 1;
        setDirty();
        return slot;
    }

    public boolean hasSnapshot() {
        return snapshot != null;
    }

    /** 旧版按玩家余额是否已经迁入共享钱包。 */
    public boolean legacyCreditsMigrated() {
        return legacyCreditsMigrated;
    }

    /**
     * 把旧版按玩家余额并入钱包，并同步更新已有的回档快照。
     *
     * <p>只执行一次：标记和余额都在战役存档里，迁移源保持只读，避免两个
     * {@link SavedData} 分别落盘时中断导致旧余额丢失或重复迁入。</p>
     */
    public void applyLegacyMigration(int amount) {
        if (legacyCreditsMigrated) {
            return;
        }
        if (amount > 0) {
            credits = saturatedAdd(credits, amount);
            if (snapshot != null) {
                // 快照直接存的就是 saveCore()（credits 在顶层），不能再套一层 "core"。
                CompoundTag updated = snapshot.copy();
                updated.putInt("credits", saturatedAdd(updated.getInt("credits"), amount));
                snapshot = updated;
            }
        }
        legacyCreditsMigrated = true;
        setDirty();
    }

    private static int saturatedAdd(int value, int amount) {
        long sum = (long) value + amount;
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, sum));
    }

    /** 增加共享钱包余额（饱和到 int 上限）。 */
    public void addCredits(int amount) {
        credits = saturatedAdd(credits, amount);
        setDirty();
    }

    public boolean spendCredits(int amount) {
        if (amount <= 0 || credits < amount) {
            return false;
        }
        credits -= amount;
        setDirty();
        return true;
    }

    public void beginTravel(int destination, long gameTime) {
        beginTravel(destination, gameTime, true, true);
    }

    public void beginTravel(int destination, long gameTime,
                            boolean startHasOutpost, boolean endHasOutpost) {
        initializedMap = true;
        round.beginTravel(currentNode, destination, gameTime, startHasOutpost, endHasOutpost);
        roundSerial++;
        setDirty();
    }

    /** 记录本轮任务海域实例锚点；跟巡回一起写进 core，回档时一起恢复。 */
    public void setInstance(int x, int y, int z) {
        round.setInstance(x, y, z);
        setDirty();
    }

    /** 抵达目的地：推进节点、记一轮、清空终点。 */
    public void arrive() {
        finishTravel(round.destination(), false);
    }

    void finishTravel(int node, boolean station) {
        if (node != currentNode && node(node) != null) {
            if (connects(currentNode, node)) {
                passed.add(CampaignMap.edgeKey(currentNode, node));
            }
            currentNode = node;
            visited.add(node);
            roundsCompleted++;
        }
        if (station) {
            round.enterStation(currentNode);
        }
        selectedMissions = java.util.List.of();
        round.arrive(currentNode);
        roundSerial++;
        // 抵达已经提交，出发前快照失效——不清掉的话 rollback() 还能撤销一次已完成的抵达。
        snapshot = null;
        setDirty();
    }

    public void failRound() {
        round.fail();
        setDirty();
    }

    /** 出发前拍快照；回档时恢复到这一刻。 */
    public void takeSnapshot() {
        snapshot = saveCore();
        setDirty();
    }

    /** 回到出发前。成功后快照清空，下一次出发会重新拍。 */
    public boolean rollback() {
        if (snapshot == null) {
            return false;
        }
        loadCore(snapshot.copy());
        snapshot = null;
        setDirty();
        return true;
    }

    private CompoundTag saveCore() {
        CompoundTag tag = new CompoundTag();
        net.minecraft.nbt.ListTag missions = new net.minecraft.nbt.ListTag();
        for (String id : selectedMissions) missions.add(net.minecraft.nbt.StringTag.valueOf(id));
        tag.put("selectedMissions", missions);
        tag.putInt("currentNode", currentNode);
        tag.putInt("credits", credits);
        tag.putInt("roundsCompleted", roundsCompleted);
        tag.putInt("worldSteps", worldSteps);
        tag.put("settlement", settlement.save());
        tag.putLong("roundSerial", roundSerial);
        tag.putIntArray("visited", visited.stream().mapToInt(Integer::intValue).toArray());
        tag.putLongArray("passed", passed.stream().mapToLong(Long::longValue).toArray());
        tag.put("round", round.save());
        CompoundTag factions = new CompoundTag();
        reputation.forEach((faction, value) -> factions.putInt(faction.id(), value));
        tag.put("factionReputation", factions);
        return tag;
    }

    private void loadCore(CompoundTag tag) {
        currentNode = node(tag.getInt("currentNode")) != null
                ? tag.getInt("currentNode") : CampaignMap.START_NODE;
        credits = Math.max(0, tag.getInt("credits"));
        roundsCompleted = Math.max(0, tag.getInt("roundsCompleted"));
        worldSteps = tag.contains("worldSteps") ? Math.max(0, tag.getInt("worldSteps")) : roundsCompleted;
        settlement.load(tag.getList("settlement", net.minecraft.nbt.Tag.TAG_COMPOUND));
        roundSerial = tag.getLong("roundSerial");
        visited.clear();
        for (int id : tag.getIntArray("visited")) {
            if (node(id) != null) {
                visited.add(id);
            }
        }
        visited.add(currentNode);
        passed.clear();
        for (long edge : tag.getLongArray("passed")) {
            int first = (int) (edge >>> 32);
            int second = (int) edge;
            if (first < second && connects(first, second)) passed.add(edge);
        }
        round.load(tag.getCompound("round"), id -> node(id) != null);
        reputation.clear();
        CompoundTag factions = tag.getCompound("factionReputation");
        for (CampaignFaction faction : CampaignFaction.values()) {
            if (factions.contains(faction.id(), net.minecraft.nbt.Tag.TAG_INT)) {
                reputation.put(faction, CampaignFaction.clampReputation(factions.getInt(faction.id())));
            }
        }
        selectedMissions = java.util.List.of();
        // 旧版名单可能是占位任务。新航次只恢复展示用的已勾选名单，任务仍由 MissionSavedData 持有。
        if (round.connection() && round.isDiving()) {
            var missions = tag.getList("selectedMissions", net.minecraft.nbt.Tag.TAG_STRING);
            var ids = new java.util.ArrayList<String>();
            for (int i = 0; i < Math.min(missions.size(), CampaignMission.LIMIT); i++) {
                ids.add(missions.getString(i));
            }
            selectedMissions = java.util.List.copyOf(ids);
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.put("core", saveCore());
        tag.putBoolean("initializedMap", initializedMap);
        if (map != null) tag.put("map", map.save());
        tag.putBoolean("legacyCreditsMigrated", legacyCreditsMigrated);
        tag.putInt("nextInstanceSlot", nextInstanceSlot);
        if (snapshot != null) {
            tag.put("snapshot", snapshot.copy());
        }
        return tag;
    }

    static CampaignState load(CompoundTag tag) {
        CampaignState state = new CampaignState();
        if (tag.contains("map")) state.map = GeneratedCampaignMap.load(tag.getCompound("map"));
        // 旧档没有此标记，保持原地图。先于首登自动保存的新档会显式保留未初始化标记。
        state.initializedMap = !tag.contains("initializedMap") || tag.getBoolean("initializedMap");
        if (tag.contains("core")) {
            state.loadCore(tag.getCompound("core"));
        }
        if (tag.contains("snapshot")) {
            state.snapshot = tag.getCompound("snapshot").copy();
        }
        state.legacyCreditsMigrated = tag.getBoolean("legacyCreditsMigrated");
        state.nextInstanceSlot = Math.max(0, tag.getInt("nextInstanceSlot"));
        return state;
    }
}
