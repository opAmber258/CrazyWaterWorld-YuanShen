package com.opamb.barotrauma.ship.vs;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Matrix4d;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ShipPhysicsListener;
import org.valkyrienskies.core.internal.ShipTeleportData;
import org.valkyrienskies.core.internal.VsiCore;
import org.valkyrienskies.core.internal.world.VsiServerShipWorld;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.ValkyrienSkiesMod;
import org.valkyrienskies.mod.common.assembly.ShipAssembler;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * VS2 的薄封装：只管"装船 / 拆船 / 读变换"，不掺业务。
 *
 * <p><b>这个类只能在 VS2 已加载时碰</b>——它的方法签名里有 VS2 的类型。调用方必须先问
 * {@link VsSupport#available()}，否则没装 VS2 的整合包会在类加载阶段就炸。</p>
 */
public final class VsBridge {

    private VsBridge() {
    }

    /**
     * 装配进行中。VS2 的装配循环会先 {@code removeBlockEntity} 再 {@code removeBlock}，
     * 而且不保证先处理主方块；柜体的 {@code onRemove} 如果在装配途中掉库存，
     * 装配快照恢复后又有一份，就会复制物品。装配期间必须跳过拆除副作用。
     */
    private static boolean assembling;

    /** 当前是否在 {@link #assemble} 里（柜体 onRemove 用）。 */
    public static boolean isAssembling() {
        return assembling;
    }

    /** 把一批方块收成一艘 VS2 刚体船。返回的船在世界的中心由 VS2 自己算。 */
    public static ServerShip assemble(ServerLevel level, Collection<BlockPos> blocks) {
        Set<BlockPos> set = new LinkedHashSet<>(blocks);
        assembling = true;
        try {
            return ShipAssembler.assembleToShip(level, set, 1.0D);
        } finally {
            assembling = false;
        }
    }

    /**
     * 把船从 VS2 船世界里删掉，<strong>不碰世界方块</strong>。
     *
     * <p>注意 {@code deleteShip(level, ship, deleteBlocks, dropBlocks)} 的第三个参数不是
     * "铺回方块"：<code>deleteBlocks=false</code> 是"世界一格不动，只删船对象"，
     * <code>true</code> 是把船的世界包围盒**挖成空气**（{@code /vs delete <ship> true} 那个）。
     * VS2 里根本没有"把刚体还原成方块"的 API —— 所以还原方块是我们自己用装配快照做的，
     * 见 {@code VsPilot.dock}。</p>
     */
    public static void discard(ServerLevel level, ServerShip ship) {
        ShipAssembler.INSTANCE.deleteShip(level, ship, false, false);
    }

    /**
     * 清理指定维度里残留的所有 VS2 刚体船（含未加载的数据船）。
     *
     * <p>用于造船厂编辑维度（{@code barotrauma:shipyard}）清除历史遗留的孤儿物理船：
     * 物理船方块存在 VS2 船坞坐标，普通地块编辑和清场均无法触及它们。</p>
     */
    public static int purgeShipsInLevel(ServerLevel level) {
        if (level == null) {
            return 0;
        }
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return 0;
            }
            String dim = VSGameUtilsKt.getDimensionId(level);
            List<ServerShip> targets = new ArrayList<>();
            for (ServerShip candidate : world.getAllShips()) {
                if (dim.equals(candidate.getChunkClaimDimension())) {
                    targets.add(candidate);
                }
            }
            int deleted = 0;
            for (ServerShip target : targets) {
                try {
                    loadShipChunks(level, target);
                    ShipAssembler.INSTANCE.deleteShip(level, target, true, false);
                    deleted++;
                } catch (Throwable ignored) {
                    try {
                        ShipAssembler.INSTANCE.deleteShip(level, target, false, false);
                        deleted++;
                    } catch (Throwable ignoredFallback) {
                    }
                }
            }
            return deleted;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /**
     * 这个方块位置归哪艘 VS2 船管（不在任何船里返回 null）。
     *
     * <p>方块进了刚体之后并没有从世界上消失，而是被搬到船坞区块里——所以
     * "这个方块是不是物理船的一部分"可以直接问 VS2 的船坞归属，不用自己记坐标。</p>
     */
    public static ServerShip managingShip(ServerLevel level, BlockPos pos) {
        try {
            org.valkyrienskies.core.api.ships.Ship found =
                    VSGameUtilsKt.getShipManagingPos(level, pos);
            return found instanceof ServerShip server ? server : null;
        } catch (Throwable ignored) {
            // 没装 VS2 / 版本对不上都当作"不在船里"
            return null;
        }
    }

    public static UnaryOperator<Vec3> collisionTransform(Level level, BlockPos pos) {
        var ship = VSGameUtilsKt.getShipManagingPos(level, pos);
        if (ship == null) return UnaryOperator.identity();
        var matrix = ship.getTransform().getShipToWorld();
        return point -> {
            var result = matrix.transformPosition(new Vector3d(point.x, point.y, point.z));
            return new Vec3(result.x, result.y, result.z);
        };
    }

    /** Maps a world-space collision probe to each intersecting ship's block coordinates. */
    public static List<Matrix4d> collisionSpaces(ServerLevel level, AABB bounds) {
        var world = VSGameUtilsKt.getShipObjectWorld(level);
        if (world == null) return List.of();
        List<Matrix4d> transforms = new ArrayList<>();
        Vec3 center = bounds.getCenter();
        String dimension = VSGameUtilsKt.getDimensionId(level);
        for (ServerShip ship : world.getLoadedShips()) {
            if (!dimension.equals(ship.getChunkClaimDimension())) continue;
            var inverse = ship.getTransform().getWorldToShip();
            var local = inverse.transformPosition(new Vector3d(center.x, center.y, center.z));
            double rx = (bounds.getXsize() * Math.abs(inverse.m00()) + bounds.getYsize() * Math.abs(inverse.m10())
                    + bounds.getZsize() * Math.abs(inverse.m20())) / 2;
            double rz = (bounds.getXsize() * Math.abs(inverse.m02()) + bounds.getYsize() * Math.abs(inverse.m12())
                    + bounds.getZsize() * Math.abs(inverse.m22())) / 2;
            if (intersectsShipChunks(ship, local, rx, rz)) transforms.add(new Matrix4d(inverse));
        }
        return transforms;
    }

    private static boolean intersectsShipChunks(ServerShip ship, Vector3d center, double rx, double rz) {
        var active = ship.getActiveChunksSet();
        int minX = BlockPos.containing(center.x - rx, 0, center.z - rz).getX() >> 4;
        int maxX = BlockPos.containing(center.x + rx, 0, center.z + rz).getX() >> 4;
        int minZ = BlockPos.containing(center.x - rx, 0, center.z - rz).getZ() >> 4;
        int maxZ = BlockPos.containing(center.x + rx, 0, center.z + rz).getZ() >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (active.contains(x, z)) return true;
            }
        }
        return false;
    }

    public static Vec3 position(ServerShip ship) {
        Vector3dc p = ship.getTransform().getPositionInWorld();
        return new Vec3(p.x(), p.y(), p.z());
    }

    public static Vec3 velocity(ServerShip ship) {
        Vector3dc v = ship.getVelocity();
        return new Vec3(v.x(), v.y(), v.z());
    }

    public static double mass(ServerShip ship) {
        return ship.getInertiaData().getShipMass();
    }

    /**
     * 船坞区块坐标：装配时 VS2 把船的方块搬到哪去了。
     *
     * <p>VS2 不是把船存在别的维度，而是存在<b>同一个维度的预留远处区块</b>里
     * （{@code chunkClaim} 指向的那一片）。知道这个坐标才能判断"方块到底搬没搬过去"。</p>
     */
    public static String claim(ServerShip ship) {
        try {
            org.valkyrienskies.core.api.ships.properties.ChunkClaim claim = ship.getChunkClaim();
            if (claim == null) {
                return "船坞=无";
            }
            return String.format(java.util.Locale.ROOT, "船坞=chunk[%d..%d, %d..%d] 中心(%d,%d) 维度=%s",
                    claim.getXStart(), claim.getXEnd(), claim.getZStart(), claim.getZEnd(),
                    claim.getXMiddle(), claim.getZMiddle(), ship.getChunkClaimDimension());
        } catch (Throwable error) {
            return "船坞=?（" + error + "）";
        }
    }

    /**
     * 这个方块状态在 VS2 里的质量（kg）；VS2 不认这个方块返回 0。
     *
     * <p>装配前用它算出"这艘船应该有多重"，装配后跟真实质量对比——
     * 这是判断"方块到底有没有全部进刚体"的唯一可靠标准。</p>
     */
    public static double blockMass(net.minecraft.world.level.block.state.BlockState state) {
        try {
            kotlin.Pair<Double, org.valkyrienskies.core.internal.world.chunks.VsiBlockType> info =
                    org.valkyrienskies.mod.common.BlockStateInfo.INSTANCE.get(state);
            return info == null ? 0.0D : info.getFirst();
        } catch (Throwable ignored) {
            return 0.0D;
        }
    }

    /**
     * 取"已加载"的船。
     *
     * <p>{@code assembleToShip} 返回的只是 {@code ServerShip} 句柄；能挂附件、能被物理回调的是
     * {@link LoadedServerShip}。装配刚完成时按位置查还不一定能命中（船的区块claim 还没生效），
     * 所以按 id 在 {@code getLoadedShips()} 里查，查不到再退回位置查询。</p>
     */
    public static LoadedServerShip loaded(ServerLevel level, ServerShip ship) {
        if (ship instanceof LoadedServerShip direct) {
            return direct;
        }
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world != null) {
                LoadedServerShip byId = world.getLoadedShips().getById(ship.getId());
                if (byId != null) {
                    return byId;
                }
            }
        } catch (Throwable ignored) {
            // 退回到位置查询
        }
        try {
            Vector3dc center = ship.getTransform().getPositionInWorld();
            Object found = VSGameUtilsKt.getLoadedShipManagingPos(level, center);
            return found instanceof LoadedServerShip loaded ? loaded : null;
        } catch (Throwable error) {
            return null;
        }
    }

    /**
     * 挂推进器。
     *
     * <p>VS2 的附件是<strong>按类型注册</strong>的：不先 {@code registerAttachment} 就
     * {@code setAttachment} 会抛 "unregistered class"。注册一次即可，存的是运行时状态，
     * 用 transient 序列化（不写存档）。</p>
     */
    public static VsThruster attach(ServerLevel level, ServerShip ship, VsThruster thruster) {
        ensureRegistered();
        // 先直接挂在装配返回的句柄上：VS2 的附件存储是共用的，早一个 tick 挂上，
        // 物理实体构建 listener 列表时才不会漏掉我们
        attachToHandle(ship, thruster);
        LoadedServerShip loaded = loaded(level, ship);
        if (loaded == null) {
            return null;
        }
        loaded.setAttachment(thruster);
        return loaded.getAttachment(VsThruster.class);
    }

    /**
     * 对 {@code ServerShip} 句柄直接挂附件。
     *
     * <p>{@code ServerShip#saveAttachment} 在字节码里是编译器合成的桥方法，源码里写不出来
     * （javac 会报 "cannot find symbol"），只能反射调。</p>
     */
    private static void attachToHandle(ServerShip ship, VsThruster thruster) {
        try {
            java.lang.reflect.Method method = ship.getClass()
                    .getMethod("saveAttachment", Class.class, Object.class);
            method.invoke(ship, VsThruster.class, thruster);
        } catch (Throwable ignored) {
            // 拿不到就走 loaded 那条路
        }
    }

    /** 上次成功注册时的 VS2 core 实例；服务器/核心重建后会重新注册。 */
    private static Object registeredCore;

    /**
     * 在 VS2 <strong>读档反序列化船附件之前</strong>注册推进器附件。
     *
     * <p>必须由模组初始化阶段（{@code FMLCommonSetupEvent}）调一次：以前是懒注册，
     * 第一次 attach 时才注册，但 VS2 在读档加载船时就会反序列化存档里的
     * {@code VsThruster} 附件，此时 key 还没注册 → VS2 永久锁存该附件 key，
     * 之后每次 {@code setAttachment} 都抛
     * "we tried to deserialize it earlier, and the deserialization failed"，
     * 读档后的船就再也没有推进/姿态稳定器（用户日志实测）。</p>
     *
     * <p>附件只是运行时控制状态，本来就不该进存档，所以用 transient 序列化器，
     * 旧存档里的同 key 载荷会被 VS2 直接丢弃。</p>
     */
    public static void registerAttachments() {
        ensureRegistered();
    }

    private static void ensureRegistered() {
        try {
            Object core = ValkyrienSkiesMod.getVsCore();
            if (core == null || core == registeredCore) {
                return;
            }
            org.valkyrienskies.core.internal.VsiCore vsCore =
                    (org.valkyrienskies.core.internal.VsiCore) core;
            vsCore.registerAttachment(VsThruster.class, builder -> {
                builder.useTransientSerializer();
                return kotlin.Unit.INSTANCE;
            });
            registeredCore = core;
        } catch (Throwable ignored) {
            // VS2 还没初始化：服务器启动阶段会再试（registerAttachments 幂等）。
        }
    }

    /** 诊断：这艘船在 VS2 船世界里到底算不算"已加载"。 */
    public static String diagnose(ServerLevel level, ServerShip ship) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return "船世界为空";
            }
            return "allShips=" + world.getAllShips().size()
                    + " loadedShips=" + world.getLoadedShips().size()
                    + " byId=" + (world.getLoadedShips().getById(ship.getId()) != null)
                    + " 句柄类型=" + ship.getClass().getSimpleName();
        } catch (Throwable error) {
            return "诊断失败：" + error;
        }
    }

    /**
     * 这艘船在服务端物理世界里到底有没有 {@code PhysicsEntityServer}。
     *
     * <p>这是"刚体进没进求解器"的直接证据。船存在、附件挂上了、{@code physTick} 每秒
     * 回调 60 次、力也算得出来——这些全都可能是真的，但只要对应位置没有物理实体，
     * 重力和力就作用不到任何东西上，表现就是速度恒为 0、位置一格不动。</p>
     */
    public static String physicsEntity(ServerLevel level, ServerShip ship) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return "物理实体=?（船世界为空）";
            }
            java.util.Map<Long, ?> entities = world.retrieveLoadedPhysicsEntities();
            boolean present = entities.containsKey(Long.valueOf(ship.getId()));
            return "物理实体=" + (present ? "有" : "无") + "（总数 " + entities.size() + "）";
        } catch (Throwable error) {
            return "物理实体=?（查询失败：" + error + "）";
        }
    }

    /**
     * 全局统计：这个维度的船世界里，船、已加载船、物理实体各有多少。
     *
     * <p>没有物理实体 = 这艘船根本没进求解器，重力和推力都作用不到任何东西上。
     * 没有物理船时也要能查，所以单独开一个不依赖 {@link ServerShip} 的入口。</p>
     */
    public static String worldStats(ServerLevel level) {
        if (level == null) {
            return "船世界=未记录维度";
        }
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return "船世界=空";
            }
            int entities = 0;
            try {
                entities = world.retrieveLoadedPhysicsEntities().size();
            } catch (Throwable ignored) {
                entities = -1;
            }
            return "船世界：all=" + world.getAllShips().size()
                    + " loaded=" + world.getLoadedShips().size()
                    + " 物理实体=" + entities;
        } catch (Throwable error) {
            return "船世界查询失败：" + error;
        }
    }

    public static VsThruster thruster(ServerLevel level, ServerShip ship) {
        LoadedServerShip loaded = loaded(level, ship);
        return loaded == null ? null : loaded.getAttachment(VsThruster.class);
    }

    // ------------------------------------------------------------------ 认领（P1.2）

    /**
     * 按 id 找已加载的刚体；找不到返回 null。
     *
     * <p>世界刚加载时 VS2 可能还没把船放进 loaded 集合（懒加载），调用方要容忍
     * 暂时为空并重试，不能一次找不到就判定船丢了。</p>
     */
    public static ServerShip shipById(ServerLevel level, long id) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            return world == null ? null : world.getLoadedShips().getById(id);
        } catch (Throwable error) {
            return null;
        }
    }

    /**
     * 认领路径专用：按 id 从**存档数据**里找船（不管物理加载没有），找到就顺手把
     * 船坞区块 sync 加载出来（VS2 靠区块加载事件把船放进 loaded 集合）。
     *
     * <p>返回值：null = 存档里也没有这条 id（真丢了）；非 null = 数据存在，
     * 可能已经加载（直接可用），也可能刚把船坞区块拉起来、下一 tick 才进 loaded。</p>
     */
    public static ServerShip ensureShipDataLoaded(ServerLevel level, long id) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return null;
            }
            ServerShip loaded = world.getLoadedShips().getById(id);
            if (loaded != null) {
                return loaded;
            }
            ServerShip data = world.getAllShips().getById(id);
            if (data == null) {
                return null;
            }
            var claim = data.getChunkClaim();
            if (claim != null) {
                int cx = claim.getXMiddle() >> 4;
                int cz = claim.getZMiddle() >> 4;
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        level.getChunk(cx + dx, cz + dz);
                    }
                }
            }
            return data;
        } catch (Throwable error) {
            return null;
        }
    }

    /** 位置最近的刚体（id 跨存档不稳定时的退路）；maxDistance 米内没有返回 null。 */
    public static ServerShip nearestShip(ServerLevel level, double x, double y, double z,
                                         double maxDistance) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return null;
            }
            ServerShip best = null;
            double bestDist = maxDistance * maxDistance;
            for (ServerShip candidate : world.getLoadedShips()) {
                Vector3dc p = candidate.getTransform().getPositionInWorld();
                double dist = (p.x() - x) * (p.x() - x)
                        + (p.y() - y) * (p.y() - y) + (p.z() - z) * (p.z() - z);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = candidate;
                }
            }
            return best;
        } catch (Throwable error) {
            return null;
        }
    }

    /**
     * 终检三态：这条认领记录对应的船是否"确认彻底不存在"——超时兜底铺方块前调用。
     *
     * <p>铺回快照是不可逆动作：如果 VS2 里其实还有这艘船，铺了就是
     * "世界方块 + 幽灵刚体"两份船。所以只有<strong>双条件都确认</strong>才返回
     * {@code true}：</p>
     * <ul>
     *   <li>按存档 id 查（含未加载数据船）不存在；</li>
     *   <li>全量船里没有任何一艘停在最后已知位置附近——VS2 若以别的 id 恢复了
     *       这艘船（存档修复/版本迁移），按 id 查会漏，位置兜底。</li>
     * </ul>
     *
     * <p>返回 {@code false} = 疑似仍在（继续等待）；{@code null} = 查询不可用
     * （<strong>无法判定</strong>，同样继续等待——铺错不可逆，拒绝铺可逆）。</p>
     */
    @Nullable
    public static Boolean shipDefinitelyGone(ServerLevel level, long id,
                                             double lastX, double lastY, double lastZ,
                                             double positionTolerance) {
        try {
            VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
            if (world == null) {
                return null;
            }
            if (world.getAllShips().getById(id) != null) {
                return false;
            }
            double radiusSq = positionTolerance * positionTolerance;
            for (ServerShip candidate : world.getAllShips()) {
                Vector3dc p = candidate.getTransform().getPositionInWorld();
                double dx = p.x() - lastX;
                double dy = p.y() - lastY;
                double dz = p.z() - lastZ;
                if (dx * dx + dy * dy + dz * dz < radiusSq) {
                    return false;
                }
            }
            return true;
        } catch (Throwable error) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 任务海域实例：区块预加载 + 整船传送
    // ------------------------------------------------------------------

    /**
     * 把船坞里这艘船<strong>实际占用</strong>的区块同步加载出来。
     *
     * <p>注意不能遍历 {@code getChunkClaim()}：一个 claim 是 256×256 个区块
     * （{@code ChunkClaimImpl} 里 xStart = xIndex &lt;&lt; 8），全加载会卡死。
     * 船的 activeChunks 集合里只有它真正压到的几十个区块，正好是 VS2 判定
     * "撞到未加载的船"时要检查的那批。</p>
     */
    public static void loadShipChunks(ServerLevel level, ServerShip ship) {
        try {
            ship.getActiveChunksSet().forEach((cx, cz) -> level.getChunk(cx, cz));
        } catch (Throwable ignored) {
            // 拿不到 activeChunks 就交给 VS2 自己的 chunk watch 流程
        }
    }

    /**
     * 把整艘船传送到目标世界坐标（同维度，保留朝向，速度清零）。
     *
     * <p>走的是 VS2 {@code /vs teleport} 命令同一条官方路径：
     * {@link VsiCore#newShipTeleportData} + {@link VsiCore#teleportShip}，
     * 不直接改 transform，避免物理实体和区块跟踪对不上。</p>
     */
    public static void teleport(ServerLevel level, ServerShip ship, Vec3 target) {
        VsiCore core = ValkyrienSkiesMod.getVsCore();
        VsiServerShipWorld world = VSGameUtilsKt.getShipObjectWorld(level);
        if (core == null || world == null) {
            throw new IllegalStateException("VS2 船世界不可用");
        }
        ShipTeleportData data = core.newShipTeleportData(
                new Vector3d(target.x, target.y, target.z),
                ship.getTransform().getRotation(),
                new Vector3d(),
                new Vector3d(),
                VSGameUtilsKt.getDimensionId(level),
                null,
                null);
        core.teleportShip(world, ship, data);
    }
}
