package com.opamb.barotrauma.campaign;

import com.opamb.barotrauma.world.level.TerrainTemplate;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** 一轮出勤的运行时状态：从出发到抵达/失败。 */
public final class RoundState {

    private RoundPhase phase = RoundPhase.AT_NODE;
    private int origin = CampaignMap.START_NODE;
    private int destination = -1;
    private long startedAtGameTime;
    private net.minecraft.core.BlockPos beacon;
    private boolean beaconObjectiveShown;

    public net.minecraft.core.BlockPos beacon() { return beacon; }
    public boolean beaconObjectiveShown() { return beaconObjectiveShown; }
    void placeBeacon(net.minecraft.core.BlockPos position) { beacon = position; }
    void showBeaconObjectiveComplete() { beaconObjectiveShown = true; }
    private UUID mineralHarvestRound;
    /** 本轮任务海域实例的锚点；没出发过就是 MIN_VALUE。 */
    private int instanceX = Integer.MIN_VALUE;
    private int instanceY = Integer.MIN_VALUE;
    private int instanceZ = Integer.MIN_VALUE;
    /** 本轮起点/终点有没有哨站（原作 Location.Type.HasOutpost；无人航路点两端都不建站）。 */
    private boolean startHasOutpost = true;
    private boolean endHasOutpost = true;
    /** 本轮航行关卡类型/种子/难度；旧存档没有就是 basic/0。 */
    private String levelType = "coldcavernsbasic";
    private long levelSeed;
    private float levelDifficulty;
    /**
     * 本轮出发站到目的站的实际距离。存下来是为了读档/改代码后不会把已经生成的
     * 航道端点挪走；旧存档没有这个字段（0）时回退到关卡参数的 routeLength。
     */
    private int levelDistance;
    /**
     * 写这轮实例时用的槽位间距。旧存档没有（0）：按 1024 的旧布局还原，
     * 否则 instanceX 会被新间距算到别的槽位，航道和已生成的站点错开。
     */
    private int levelSpacing;
    private TerrainTemplate terrain = TerrainTemplate.LEGACY;
    private boolean connection;
    private int stationNode = -1;
    private int resolvedHammerheadEvents;
    private long nextHammerheadEvent;
    private net.minecraft.world.phys.Vec3 hammerheadSpawn;
    private long encountersResumeAt;

    net.minecraft.world.phys.Vec3 hammerheadSpawn() { return hammerheadSpawn; }
    void setHammerheadSpawn(net.minecraft.world.phys.Vec3 position) { hammerheadSpawn = position; }
    long encountersResumeAt() { return encountersResumeAt; }
    void delayEncountersForAwayCrew(long until) { encountersResumeAt = until; }

    public boolean hammerheadEventResolved(int slot) {
        return (resolvedHammerheadEvents & (1 << slot)) != 0;
    }

    public long nextHammerheadEvent() {
        return nextHammerheadEvent;
    }

    public void resolveHammerheadEvent(int slot, long cooldownUntil) {
        resolvedHammerheadEvents |= 1 << slot;
        nextHammerheadEvent = Math.max(nextHammerheadEvent, cooldownUntil);
    }

    /** 独立航行关的坐标和预设按海图连线的固定顺序保存。 */
    public boolean connection() {
        return connection;
    }

    public int stationNode() {
        return stationNode;
    }

    void enterStation(int node) {
        stationNode = node;
        connection = false;
        setInstance(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE);
    }

    void updateConnection(boolean value) {
        connection = value;
        stationNode = -1;
    }

    public RoundPhase phase() {
        return phase;
    }

    public int origin() {
        return origin;
    }

    public int destination() {
        return destination;
    }

    public long startedAtGameTime() {
        return startedAtGameTime;
    }

    public UUID mineralHarvestRound() {
        return mineralHarvestRound;
    }

    UUID voyageId() {
        return mineralHarvestRound;
    }

    public boolean isDiving() {
        return phase == RoundPhase.DIVING;
    }

    public boolean hasInstance() {
        return instanceX != Integer.MIN_VALUE;
    }

    public int instanceX() {
        return instanceX;
    }

    public int instanceY() {
        return instanceY;
    }

    public int instanceZ() {
        return instanceZ;
    }

    public boolean startHasOutpost() {
        return startHasOutpost;
    }

    public boolean endHasOutpost() {
        return endHasOutpost;
    }

    public String levelType() {
        return levelType;
    }

    public long levelSeed() {
        return levelSeed;
    }

    public float levelDifficulty() {
        return levelDifficulty;
    }

    public int levelDistance() {
        return levelDistance;
    }

    public int levelSpacing() {
        return levelSpacing;
    }

    public TerrainTemplate terrain() {
        return terrain;
    }

    /** 记录本轮关卡类型/种子/难度（在 beginTravel 之后调用，失败回滚会恢复上一轮）。 */
    public void setLevel(String typeId, long seed, float difficulty) {
        setLevel(typeId, seed, difficulty, 0);
    }

    /** 记录本轮关卡类型/种子/难度/实际路线距离。 */
    public void setLevel(String typeId, long seed, float difficulty, int distance) {
        setLevel(typeId, seed, difficulty, distance, 0);
    }

    /** 记录本轮关卡类型/种子/难度/实际路线距离/槽位间距。 */
    public void setLevel(String typeId, long seed, float difficulty, int distance, int spacing) {
        setLevel(typeId, seed, difficulty, distance, spacing, TerrainTemplate.LEGACY);
    }

    public void setLevel(String typeId, long seed, float difficulty, int distance, int spacing,
                         TerrainTemplate terrain) {
        this.levelType = typeId == null || typeId.isBlank() ? "coldcavernsbasic" : typeId;
        this.levelSeed = seed;
        this.levelDifficulty = Math.max(0, difficulty);
        this.levelDistance = Math.max(0, distance);
        this.levelSpacing = Math.max(0, spacing);
        this.terrain = terrain;
    }

    /** 记录本轮任务海域实例锚点（同一轮内不变）。 */
    public void setInstance(int x, int y, int z) {
        instanceX = x;
        instanceY = y;
        instanceZ = z;
    }

    public void beginTravel(int from, int to, long gameTime) {
        beginTravel(from, to, gameTime, true, true);
    }

    public void beginTravel(int from, int to, long gameTime,
                            boolean startOutpost, boolean endOutpost) {
        beacon = null;
        beaconObjectiveShown = false;
        phase = RoundPhase.DIVING;
        origin = from;
        destination = to;
        startedAtGameTime = gameTime;
        mineralHarvestRound = UUID.randomUUID();
        resolvedHammerheadEvents = 0;
        nextHammerheadEvent = 0;
        hammerheadSpawn = null;
        encountersResumeAt = 0;
        startHasOutpost = startOutpost;
        endHasOutpost = endOutpost;
    }

    /** 抵达：回到节点状态，终点清空。保留本轮的哨站标记，供重启后恢复关卡配置。 */
    public void arrive(int node) {
        beacon = null;
        beaconObjectiveShown = false;
        phase = RoundPhase.AT_NODE;
        origin = node;
        destination = -1;
        startedAtGameTime = 0L;
        mineralHarvestRound = null;
    }

    public void fail() {
        phase = RoundPhase.FAILED;
        mineralHarvestRound = null;
    }

    public void resetAt(int node, long gameTime) {
        phase = RoundPhase.AT_NODE;
        origin = node;
        destination = -1;
        startedAtGameTime = gameTime;
        mineralHarvestRound = null;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("phase", phase.name());
        tag.putInt("origin", origin);
        tag.putInt("destination", destination);
        tag.putLong("startedAt", startedAtGameTime);
        if (beacon != null) tag.putLong("beacon", beacon.asLong());
        tag.putBoolean("beaconObjectiveShown", beaconObjectiveShown);
        if (mineralHarvestRound != null) tag.putUUID("mineralHarvestRound", mineralHarvestRound);
        tag.putInt("instanceX", instanceX);
        tag.putInt("instanceY", instanceY);
        tag.putInt("instanceZ", instanceZ);
        tag.putBoolean("startHasOutpost", startHasOutpost);
        tag.putBoolean("endHasOutpost", endHasOutpost);
        tag.putString("levelType", levelType);
        tag.putLong("levelSeed", levelSeed);
        tag.putFloat("levelDifficulty", levelDifficulty);
        tag.putInt("levelDistance", levelDistance);
        tag.putInt("levelSpacing", levelSpacing);
        tag.putString("terrain", terrain.id());
        tag.putBoolean("connection", connection);
        tag.putInt("stationNode", stationNode);
        tag.putInt("resolvedHammerheadEvents", resolvedHammerheadEvents);
        tag.putLong("nextHammerheadEvent", nextHammerheadEvent);
        tag.putLong("encountersResumeAt", encountersResumeAt);
        if (hammerheadSpawn != null) {
            CompoundTag spawn = new CompoundTag();
            spawn.putDouble("x", hammerheadSpawn.x);
            spawn.putDouble("y", hammerheadSpawn.y);
            spawn.putDouble("z", hammerheadSpawn.z);
            tag.put("hammerheadSpawn", spawn);
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        load(tag, CampaignMap::isValid);
    }

    void load(CompoundTag tag, java.util.function.IntPredicate validNode) {
        try {
            phase = RoundPhase.valueOf(tag.getString("phase"));
        } catch (IllegalArgumentException e) {
            // 旧存档/空 tag：按停在节点处理
            phase = RoundPhase.AT_NODE;
        }
        origin = tag.getInt("origin");
        destination = tag.getInt("destination");
        startedAtGameTime = tag.getLong("startedAt");
        beacon = tag.contains("beacon") ? net.minecraft.core.BlockPos.of(tag.getLong("beacon")) : null;
        beaconObjectiveShown = tag.getBoolean("beaconObjectiveShown");
        mineralHarvestRound = tag.hasUUID("mineralHarvestRound") ? tag.getUUID("mineralHarvestRound") : null;
        resolvedHammerheadEvents = tag.getInt("resolvedHammerheadEvents");
        nextHammerheadEvent = tag.getLong("nextHammerheadEvent");
        encountersResumeAt = tag.getLong("encountersResumeAt");
        CompoundTag spawn = tag.getCompound("hammerheadSpawn");
        hammerheadSpawn = spawn.isEmpty() ? null : new net.minecraft.world.phys.Vec3(
                spawn.getDouble("x"), spawn.getDouble("y"), spawn.getDouble("z"));
        instanceX = tag.contains("instanceX") ? tag.getInt("instanceX") : Integer.MIN_VALUE;
        instanceY = tag.contains("instanceY") ? tag.getInt("instanceY") : Integer.MIN_VALUE;
        instanceZ = tag.contains("instanceZ") ? tag.getInt("instanceZ") : Integer.MIN_VALUE;
        if (instanceX == Integer.MIN_VALUE || instanceY == Integer.MIN_VALUE || instanceZ == Integer.MIN_VALUE) {
            instanceX = Integer.MIN_VALUE;
            instanceY = Integer.MIN_VALUE;
            instanceZ = Integer.MIN_VALUE;
        }
        startHasOutpost = !tag.contains("startHasOutpost") || tag.getBoolean("startHasOutpost");
        endHasOutpost = !tag.contains("endHasOutpost") || tag.getBoolean("endHasOutpost");
        levelType = com.opamb.barotrauma.world.level.LevelType
                .fromId(tag.contains("levelType") ? tag.getString("levelType") : null).id();
        levelSeed = tag.contains("levelSeed") ? tag.getLong("levelSeed") : 0L;
        levelDifficulty = tag.contains("levelDifficulty")
                ? Math.max(0, tag.getFloat("levelDifficulty")) : 0;
        boolean hadDistance = tag.contains("levelDistance");
        boolean hadSpacing = tag.contains("levelSpacing");
        levelDistance = hadDistance ? Math.max(0, tag.getInt("levelDistance")) : 0;
        levelSpacing = hadSpacing ? Math.max(0, tag.getInt("levelSpacing")) : 0;
        terrain = TerrainTemplate.fromId(tag.getString("terrain"));
        connection = hasInstance() && tag.getBoolean("connection");
        stationNode = tag.contains("stationNode") ? tag.getInt("stationNode") : -1;
        if (!validNode.test(stationNode) || phase != RoundPhase.AT_NODE || hasInstance()) {
            stationNode = -1;
        }
        if (hasInstance()) {
            // 旧存档没有字段：当时固定出发距离 192、槽位间距 1024。
            // 只迁移“字段缺失”；显式写入的 0 表示“按关卡默认值恢复”，
            // 不能在这里被改成旧布局，否则保存/加载往返会改变槽位和出发站。
            if (!hadDistance) {
                levelDistance = 192;
            }
            if (!hadSpacing) {
                levelSpacing = 1024;
            }
        }
        if (!validNode.test(origin)) {
            origin = CampaignMap.START_NODE;
        }
        if (!validNode.test(destination)) {
            destination = -1;
        }
        if (phase == RoundPhase.AT_NODE) {
            destination = -1;
            startedAtGameTime = 0L;
        } else if (phase == RoundPhase.DIVING && destination < 0) {
            // 存档里的目的地丢了：不能卡在下潜态
            phase = RoundPhase.AT_NODE;
            startedAtGameTime = 0L;
        }
    }
}
