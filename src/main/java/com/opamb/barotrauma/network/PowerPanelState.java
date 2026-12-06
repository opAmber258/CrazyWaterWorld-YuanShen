package com.opamb.barotrauma.network;

import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.ship.PowerStorage;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsPilot;
import com.opamb.barotrauma.ship.vs.VsState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 服务端电力面板数据：从一个接线盒出发，收集它附近 16 格内的用电设备和电池。
 *
 * <p>坐标系由调用方显式传入（物理船用装配坐标，普通世界用世界坐标），并且打开
 * 面板时把目标身份（维度 + 坐标 + 坐标系）记在服务端会话里。之后的绑定/刷新只
 * 认这份记录，不再按“这个坐标当前有没有方块实体”重新猜坐标系——否则别人在原
 * 装配位置另放一个接线盒，物理船面板就会被错当成普通世界面板。</p>
 */
public final class PowerPanelState {

    public static final int RANGE = 16;
    /** 玩家必须站在接线盒 8 格内才能打开/改绑定。 */
    private static final double MAX_PLAYER_DISTANCE_SQ = 8.0D * 8.0D;

    /** 一次面板会话的目标身份；方块船记核心坐标，刷新时按它取当前船状态。 */
    private record Panel(ResourceKey<Level> dimension, BlockPos boxCell, boolean physical,
                         @Nullable BlockPos corePos) {
    }

    private static final Map<UUID, Panel> PANELS = new ConcurrentHashMap<>();
    /** 按玩家记录上次发送的面板状态快照（统一按 open=false 归一化），避免无变化时每 20 tick 重复发包。 */
    private static final Map<UUID, PowerStatePacket> LAST_SENT = new ConcurrentHashMap<>();

    private PowerPanelState() {
    }

    /**
     * @param boxCell  接线盒坐标：物理船是装配坐标，普通世界是世界坐标
     * @param physical 是否物理船坐标系（由服务端调用方显式提供）
     * @param ship     这面盒子所属的船（打开请求已经选好，不要在这里重新搜）
     */
    public static PowerStatePacket build(ServerPlayer player, BlockPos boxCell, boolean physical,
                                         ShipState ship, boolean open) {
        ServerLevel level = player.serverLevel();
        BlockPos boxYard = physical ? VsPilot.toYard(boxCell) : boxCell;
        if (boxYard == null || !level.hasChunkAt(boxYard)) {
            // 客户端给的坐标绝不能触发同步区块加载。
            return null;
        }
        BlockEntity raw = level.getBlockEntity(boxYard);
        if (!(raw instanceof JunctionBoxBlockEntity box)) {
            return null;
        }
        if (ship == null) {
            return null;
        }
        List<PowerStatePacket.Device> devices = new ArrayList<>();
        // 列整条船的设备：模组没有实体电线，离盒子远的机器（第二条解构仪在另一头）
        // 也得能在面板里看到并绑定；按距离截断会让远处的设备"识别不出来"。
        for (var info : ship.simulation().consumerInfos()) {
            BlockPos deviceYard = physical ? VsPilot.toYard(info.pos()) : info.pos();
            BlockEntity deviceBe = deviceYard == null || !level.hasChunkAt(deviceYard)
                    ? null : level.getBlockEntity(deviceYard);
            String key = deviceBe == null
                    ? "block.barotrauma.junction_box.unknown"
                    : deviceBe.getBlockState().getBlock().getDescriptionId();
            // 绑定状态直接读方块实体：模拟里的 ConsumerReport 要等设备下一次上报，
            // 点完按钮立刻刷新面板时会是旧值（用户实测“上一项要再点一次才显示绑定”）。
            BlockPos deviceBox = info.box();
            if (deviceBe instanceof PowerConsumer consumer) {
                deviceBox = consumer.powerBox();
            }
            devices.add(new PowerStatePacket.Device(info.pos(), key, info.demandKw(),
                    info.minVoltage(), deviceBox, PowerStatePacket.KIND_CONSUMER,
                    0.0D, 0.0D, 0.0D));
        }
        // 电池也能绑盒子：它不是用电设备，但同样需要归属到某个接线盒。
        for (var info : ship.simulation().storageInfos()) {
            BlockPos deviceYard = physical ? VsPilot.toYard(info.pos()) : info.pos();
            BlockEntity deviceBe = deviceYard == null || !level.hasChunkAt(deviceYard)
                    ? null : level.getBlockEntity(deviceYard);
            String key = deviceBe == null
                    ? "block.barotrauma.junction_box.unknown"
                    : deviceBe.getBlockState().getBlock().getDescriptionId();
            BlockPos deviceBox = info.box();
            if (deviceBe instanceof PowerStorage storage) {
                deviceBox = storage.storageBox();
            }
            double fraction = info.capacityKwm() <= 1.0E-9D ? 0.0D
                    : info.chargeKwm() / info.capacityKwm();
            devices.add(new PowerStatePacket.Device(info.pos(), key, 0.0D,
                    0.0D, deviceBox, PowerStatePacket.KIND_BATTERY,
                    Math.max(0.0D, Math.min(1.0D, fraction)),
                    info.chargeKwm(), info.capacityKwm()));
        }
        devices.sort(Comparator.comparingDouble(d -> d.pos().distSqr(boxCell)));
        // 不能截断：客户端只能滚动收到的列表，没有分页请求；截掉的那部分设备
        // 玩家永远绑不上。面板本来就有滚动条。
        double voltage = ship.simulation().voltage();
        return new PowerStatePacket(boxCell, ship.simulation().supplyKw(),
                ship.simulation().report().powerDemand(), voltage,
                box.condition(), ship.simulation().boxLoad(boxCell), open,
                ship.simulation().batteryOutputKw(), ship.simulation().storedKwm(),
                ship.simulation().storageCapacityKwm(), devices);
    }

    /**
     * 打开面板并记下目标身份。
     *
     * @param boxCell  接线盒坐标：物理船是装配坐标，普通世界是世界坐标
     * @param physical 是否物理船坐标系
     */
    public static void send(ServerPlayer player, BlockPos boxCell, boolean physical) {
        send(player, boxCell, physical,
                corePosFor(player.serverLevel(), boxCell, physical), true);
    }

    /**
     * 打开面板并记下目标身份；船由调用方选定（快捷打开已经按最近接线盒挑好）。
     *
     * @param boxCell  接线盒坐标：物理船是装配坐标，普通世界是世界坐标
     * @param physical 是否物理船坐标系
     * @param corePos  这面盒子所属方块船的船核心；物理船传 null
     */
    public static void send(ServerPlayer player, BlockPos boxCell, boolean physical,
                            @Nullable BlockPos corePos) {
        send(player, boxCell, physical, corePos, true);
    }

    /**
     * @param open true = 响应打开请求（客户端可以显示面板）；false = 绑定后的刷新，
     *             客户端只能更新已经打开的面板，不能把按 Esc 关掉的界面重新弹出来。
     */
    public static void send(ServerPlayer player, BlockPos boxCell, boolean physical,
                            @Nullable BlockPos corePos, boolean open) {
        ShipState ship = stateOf(player.serverLevel(), physical, corePos);
        PowerStatePacket state = build(player, boxCell, physical, ship, open);
        if (state == null) {
            PANELS.remove(player.getUUID());
            LAST_SENT.remove(player.getUUID());
            return;
        }
        PANELS.put(player.getUUID(), new Panel(player.serverLevel().dimension(),
                boxCell.immutable(), physical, corePos == null ? null : corePos.immutable()));
        PowerStatePacket normalized = open ? new PowerStatePacket(state.boxPos(), state.supplyKw(),
                state.demandKw(), state.voltage(), state.condition(), state.boxLoadKw(), false,
                state.batteryOutputKw(), state.storedKwm(), state.storageCapacityKwm(), state.devices())
                : state;
        if (open) {
            BlockPos pos = physical ? VsPilot.toYard(boxCell) : boxCell;
            if (pos == null) return;
            net.minecraftforge.network.NetworkHooks.openScreen(player, new net.minecraft.world.SimpleMenuProvider(
                    (id, inventory, p) -> new com.opamb.barotrauma.menu.JunctionBoxMenu(id, inventory, pos, boxCell),
                    net.minecraft.network.chat.Component.translatable("block.barotrauma.junction_box")),
                    buf -> {
                        buf.writeBlockPos(pos);
                        buf.writeBlockPos(boxCell);
                    });
        } else if (normalized.equals(LAST_SENT.get(player.getUUID()))) {
            return;
        }
        LAST_SENT.put(player.getUUID(), normalized);
        ModNetwork.sendToPlayer(player, state);
    }

    /**
     * 服务端绑定校验：只接受该玩家当前打开面板的目标坐标。
     *
     * <p>坐标系、维度和盒子坐标都取自打开面板时的记录，客户端回传的坐标只有
     * 与记录一致才处理，避免绑定落到原装配位置或普通世界里的其它设备上。</p>
     */
    public static boolean bind(ServerPlayer player, BlockPos boxCell, BlockPos deviceCell, boolean bind) {
        ServerLevel level = player.serverLevel();
        Panel panel = PANELS.get(player.getUUID());
        if (!(player.containerMenu instanceof com.opamb.barotrauma.menu.JunctionBoxMenu open)
                || !open.boxCell().equals(boxCell) || !open.stillValid(player)
                || panel == null
                || !panel.dimension().equals(level.dimension())
                || !panel.boxCell().equals(boxCell)
                || deviceCell == null) {
            return false;
        }
        boolean physical = panel.physical();
        BlockPos boxYard = physical ? VsPilot.toYard(boxCell) : boxCell;
        BlockPos deviceYard = physical ? VsPilot.toYard(deviceCell) : deviceCell;
        if (boxYard == null || deviceYard == null) {
            return false;
        }
        // 先查区块是否已加载，绝不因客户端坐标同步加载区块。
        if (!level.hasChunkAt(boxYard) || !level.hasChunkAt(deviceYard)) {
            return false;
        }
        if (!(level.getBlockEntity(boxYard) instanceof JunctionBoxBlockEntity)) {
            // 面板目标已经不存在，这次会话作废。
            PANELS.remove(player.getUUID());
            LAST_SENT.remove(player.getUUID());
            return false;
        }
        // 不再限制盒子到设备的距离：列表里列的是整条船的设备，远端的设备同样允许绑定。
        Vec3 boxWorld = physical
                ? VsPilot.assemblyToWorld(boxCell)
                : Vec3.atCenterOf(boxCell);
        if (boxWorld == null || player.distanceToSqr(boxWorld) > MAX_PLAYER_DISTANCE_SQ) {
            return false;
        }
        BlockEntity raw = level.getBlockEntity(deviceYard);
        // 设备必须属于面板选中的这艘船，否则会写进一个永远不会被这台盒子供电的绑定。
        ShipState ship = stateOf(level, physical, panel.corePos());
        if (ship == null) {
            return false;
        }
        // 用船体几何判断归属，而不是 consumerInfos/storageInfos：世界重开后设备
        // 还没重新上报时列表是空的，但那台设备仍然属于这艘船，不能因此拒绝绑定。
        // 例外：船核心（导航终端自己就是核心）在扫描时被显式跳过，不属于 hull，
        // 但它必须**是这艘船自己的核心**，否则可以把别的船的核心绑过来。
        boolean coreDevice = raw instanceof com.opamb.barotrauma.blockentity.ShipCoreBlockEntity;
        if (coreDevice) {
            com.opamb.barotrauma.blockentity.ShipCoreBlockEntity core =
                    (com.opamb.barotrauma.blockentity.ShipCoreBlockEntity) raw;
            if (core.state() != ship) {
                return false;
            }
        } else if (!ship.geometry().owns(deviceCell)) {
            return false;
        }
        // PowerBox / StorageBox 与 ShipSimulation 的 boxes/consumers 使用同一套坐标。
        if (raw instanceof PowerConsumer consumer) {
            consumer.setPowerBox(bind ? boxCell : null);
            raw.setChanged();
            return true;
        }
        if (raw instanceof PowerStorage storage) {
            storage.setStorageBox(bind ? boxCell : null);
            raw.setChanged();
            return true;
        }
        return false;
    }

    /** 绑定成功后刷新面板：沿用会话里的船身份重新取当前状态，不重新搜索。 */
    public static void refresh(ServerPlayer player, BlockPos boxCell) {
        Panel panel = PANELS.get(player.getUUID());
        if (panel != null && panel.boxCell().equals(boxCell)) {
            if (!panel.dimension().equals(player.serverLevel().dimension())) {
                // 玩家换了维度：同坐标可能是另一艘船的接线盒，旧会话直接作废。
                PANELS.remove(player.getUUID());
                LAST_SENT.remove(player.getUUID());
                return;
            }
            // 绑定后的刷新：只更新已经打开的面板，不再触发 setScreen。
            send(player, boxCell, panel.physical(), panel.corePos(), false);
        }
    }

    /** 玩家退出时丢掉面板会话。 */
    public static void clear(ServerPlayer player) {
        PANELS.remove(player.getUUID());
        LAST_SENT.remove(player.getUUID());
    }

    /**
     * 船停用/靠泊/重新装配/换世界时清掉所有面板会话。
     *
     * <p>物理面板只记装配坐标；同一坐标上换了另一艘船时，旧会话不能再去
     * 绑定或刷新新船。</p>
     */
    public static void clearAll() {
        PANELS.clear();
        LAST_SENT.clear();
    }

    /**
     * 物理船生命周期变化（装配/靠泊/换船）：只清物理船面板。
     *
     * <p>方块船 B 的面板会话不受影响，玩家不用重新打开面板。</p>
     */
    public static void clearPhysical() {
        PANELS.entrySet().removeIf(entry -> {
            if (entry.getValue().physical()) {
                LAST_SENT.remove(entry.getKey());
                return true;
            }
            return false;
        });
    }

    /** 没有快捷打开请求时自己找船：方块船的核心可能离盒子很远，按 64 格找。 */
    @Nullable
    private static BlockPos corePosFor(ServerLevel level, BlockPos pos, boolean physical) {
        if (physical) {
            return null; // 物理船用 VsState.activeState()，不需要核心坐标
        }
        // 两艘船靠近时最近核心可能属于另一艘：优先按船体几何归属选。
        for (ShipCoreBlockEntity core : ShipCores.coresNear(level, pos, 64.0D)) {
            ShipState state = core.state() != null ? core.state() : core.rescan(level);
            if (state != null && state.tracksHullBlock(pos)) {
                return core.getBlockPos();
            }
        }
        // 盒子还没进船体几何时退回最近核心，保持原来的兜底行为。
        var core = ShipCores.nearestCore(level, pos, 64.0D);
        return core == null ? null : core.getBlockPos();
    }

    /**
     * 按会话里的船身份取“当前”状态：开关门等操作会让核心 rescan 出新对象，
     * 不能一直用打开面板时那个旧引用。
     */
    @Nullable
    private static ShipState stateOf(ServerLevel level, boolean physical, @Nullable BlockPos corePos) {
        if (physical) {
            return VsState.activeState();
        }
        if (corePos == null || !level.hasChunkAt(corePos)) {
            return null;
        }
        if (!(level.getBlockEntity(corePos) instanceof ShipCoreBlockEntity core)) {
            return null;
        }
        // 方块船 state 不存档，重载后要等 rescan 才有。
        return core.state() != null ? core.state() : core.rescan(level);
    }
}
