package com.opamb.barotrauma.blockentity;

import com.opamb.barotrauma.registry.ModBlockEntities;
import com.opamb.barotrauma.ship.ConditionComponent;
import com.opamb.barotrauma.ship.DeviceConditionSmoke;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.ship.PowerGrid;
import com.opamb.barotrauma.ship.RepairTarget;
import com.opamb.barotrauma.ship.ShipCores;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.ship.vs.VsState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 排水泵方块实体：保存流量设置，并每 tick 把设置推给所在船的 {@link ShipState}。
 *
 * <p>状态模型对照原版 {@code pump + water detector} 的组合：原版水泵读水传感器的
 * {@code FlowPercentage}（-100% 全速泵出、0% 停机、100% 全速泵入）。这里把水传感器
 * 直接并进泵里，所以只有两个状态：</p>
 * <ul>
 *   <li>{@link #auto()}：自动控制。本舱有水就 -100% 泵出，没水就停机。</li>
 *   <li>手动：{@link #flow()} 是 -100..100 的百分比，负值泵出、正值泵入。</li>
 * </ul>
 *
 * <p>船状态解析：物理船激活时用 {@link VsState#activeState()}（方块在船坞里，
 * 找不到正常的核心）；方块船只找 32 格内的船核心。找不到船就空转。</p>
 */
public class DrainPumpBlockEntity extends BlockEntity implements PowerConsumer, RepairTarget {

    /**
     * 普通泵满流量（单位/秒）：1 格 = 100 单位。
     *
     * <p>对齐原版本机数据 {@code Content/Items/Pump/pump.xml}：MaxFlow=600、功率 300；
     * 小型泵 {@code smallpump}：MaxFlow=100、功率 60。</p>
     *
     * <p><b>为什么不是 600：</b>反编译 {@code Pump.Update} 里是
     * {@code WaterVolume += flowPercent/100 * MaxFlow * voltage * deltaTime * 60}，
     * 游戏固定 1/60 秒一帧，等于每帧 600、每秒 600×60 = 36000 水体单位。
     * 原版一格是 16×16 = 256 水体单位，我们一格 = 100 单位，
     * 换算后：600 × 60 × (100/256) ≈ 14062（每秒约 140 格³）。
     * 之前直接按 600 用（每秒 6 格³）比原版慢约 23 倍，实测就是
     * "泵入泵出太慢、沉浮延迟高"。</p>
     */
    public static final int MAX_FLOW = 14_062;

    /** 小型泵满流量（原版 MaxFlow=100 → 100×60×100/256 ≈ 2344，每秒约 23 格³）。 */
    public static final int SMALL_MAX_FLOW = 2_344;

    /** 排水口固定流量（模组简化件，原版没有独立方块；按小泵的 1/4 取整）。 */
    public static final int OUTLET_RATE = 586;

    private boolean auto = true;
    private boolean enabled = true;
    private boolean gridPowered;
    /** 手动流量百分比：-100..100。 */
    private int flow = -100;
    /** 自动控制的当前判定结果（服务端每 tick 更新，供菜单显示）。 */
    private boolean autoWet;
    /** 绑定的接线盒（装配/世界坐标）；null = 直接挂全船默认总线。 */
    @Nullable
    private BlockPos boundBox;
    /** 耐久：普通泵 0.125/s、小泵 0.2/s，宽限 60–270/240 秒（原作 pump.xml）。 */
    private final ConditionComponent condition;
    private final DeviceConditionSmoke smoke;

    public DrainPumpBlockEntity(BlockPos pos, BlockState state) {
        this(ModBlockEntities.DRAIN_PUMP.get(), pos, state);
    }

    protected DrainPumpBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        boolean small = state.is(com.opamb.barotrauma.registry.ModBlocks.SMALL_PUMP.get());
        this.condition = new ConditionComponent(100.0D,
                small ? 0.2D : 0.125D, 60, small ? 240 : 270, 0.0D, 0.8D);
        smoke = new DeviceConditionSmoke(small ? DeviceConditionSmoke.Mount.SMALL
                : type == ModBlockEntities.BALLAST_PUMP.get() ? DeviceConditionSmoke.Mount.BALLAST
                : DeviceConditionSmoke.Mount.DRAIN);
    }

    /** 不同泵的满流量。 */
    public static int maxFlow(BlockState state) {
        if (state.is(com.opamb.barotrauma.registry.ModBlocks.SMALL_PUMP.get())) {
            return SMALL_MAX_FLOW;
        }
        return MAX_FLOW;
    }

    public boolean enabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        enabled = value;
        setChanged();
    }

    public boolean gridPowered() {
        return gridPowered;
    }

    public boolean auto() {
        return auto;
    }

    /** 手动设置的百分比（自动控制关闭时生效）。 */
    public int flow() {
        return flow;
    }

    public boolean autoWet() {
        return autoWet;
    }

    /** 当前实际生效的百分比：自动控制时由水传感器逻辑给出。 */
    public int effectiveFlow() {
        if (auto) {
            return autoWet ? -100 : 0;
        }
        return flow;
    }

    /**
     * 当前流量（单位/秒），**正值泵出、负值泵入**（{@link ShipSimulation} 的约定）。
     *
     * <p>注意 flow 的约定相反（负值泵出、正值泵入），这里必须取负。之前漏了这个
     * 负号，自动/手动泵出实际会往舱里注水。</p>
     */
    public double signedRate(BlockState state) {
        return -maxFlow(state) * effectiveFlow() / 100.0D;
    }

    /** 是否是小型泵（小型泵用 GeckoLib 模型，其它泵仍是普通方块模型）。 */
    public boolean small() {
        return getBlockState().is(com.opamb.barotrauma.registry.ModBlocks.SMALL_PUMP.get());
    }

    /** 原版额定功率：普通泵 300 kW，小泵 60 kW。 */
    public double powerKw() {
        return small() ? 60.0D : 300.0D;
    }

    @Override
    public double powerDemandKw() {
        // 原作 Pump.GetCurrentPowerConsumption：按流量百分比缩放，停机不吃电；
        // 低耐久时按 Repairable 的规则更费电。
        if (!enabled || condition.broken()) return 0.0D;
        return powerKw() * Math.abs(effectiveFlow()) / 100.0D * condition.powerPenalty();
    }

    @Override
    public double minVoltage() {
        return 0.3D;
    }

    @Override
    @Nullable
    public BlockPos powerBox() {
        return boundBox;
    }

    @Override
    public void setPowerBox(@Nullable BlockPos box) {
        this.boundBox = box == null ? null : box.immutable();
        setChanged();
    }

    @Override
    public double condition() {
        return condition.condition();
    }

    @Override
    public double maxCondition() {
        return condition.maxCondition();
    }

    @Override
    public void applyRepair(double points) {
        condition.repair(points);
        setChanged();
    }

    @Override
    public void damage(double points) {
        condition.damage(points);
        setChanged();
    }

    @Override
    public RepairTarget.Tool requiredTool() {
        return RepairTarget.Tool.WRENCH;
    }

    public void setAuto(boolean auto) {
        this.auto = auto;
        setChanged();
    }

    /** 手动流量百分比，夹到 -100..100。 */
    public void setFlow(int flow) {
        this.flow = Mth.clamp(flow, -100, 100);
        setChanged();
    }

    /** 服务端每 tick：把泵设置上报给所在船的模拟器（含归属校验）。 */
    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                  DrainPumpBlockEntity be) {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        be.smoke.tick(server, pos, state, be.conditionFraction());
        be.gridPowered = false;
        ShipState ship = resolveShip(server, pos);
        if (ship == null) {
            return;
        }
        // 每台泵每 tick 上报一次；同舱多台泵由 ShipSimulation 汇总。
        // 物理船的方块实体活在船坞里，要换算成装配坐标。
        BlockPos cell = assemblyPos(server, pos);
        // 归属校验：哨站对接区的小型泵不属于任何船，不能上报流量，
        // 否则会被 toAssembly 转换坐标后登记进活动船（issue #22）。
        if (!ship.tracksHullBlock(cell)) {
            return;
        }
        // 子类钩子：压载泵在这里读舵台垂直指令（下潜泵入 / 上浮泵出）。
        be.beforeReport(ship, cell);
        // 硬核供电：实际流量按设备拿到的电压缩放（原作 Pump.Update 用 min(Voltage, 2)）；
        // 请求值单独上报，负载按请求流量算。
        double requested = be.enabled ? be.signedRate(state) : 0.0D;
        ship.simulation().reportConsumer(cell, be.powerDemandKw(), be.minVoltage(), be.boundBox);
        double voltage = ship.simulation().consumerVoltage(cell);
        // 欠压直接停转：effectiveFactor 会把 0.5 也当成可运行，泵会在门槛附近振荡。
        be.gridPowered = PowerGrid.canRun(voltage, be.minVoltage());
        double factor = be.gridPowered
                ? PowerGrid.effectiveFactor(voltage) : 0.0D;
        double actual = requested * factor;
        // 耐久：只有泵真正在抽/注水（有电、流量非零）时才自然劣化；
        // 不能按请求流量算，否则停电时没转的泵也会掉耐久。
        if (be.condition.tick(server, Math.abs(actual) > 0.1D)
                && (server.getGameTime() % 20L == 0L || be.condition.broken())) {
            be.setChanged();
        }
        if (be.condition.broken()) {
            ship.simulation().reportConsumer(cell, 0.0D, be.minVoltage(), be.boundBox);
            ship.simulation().reportPump(cell, 0.0D, be.ballast(), 0.0D,
                    be.keepBelowDoor(), be.ballastTarget());
            return;
        }
        if (be.auto) {
            // 泵格子本身是实心方块，要用邻格解析出它服务的舱室（水传感器语义）。
            int body = ship.simulation().pumpBody(cell);
            // 回差：以前用 bodyIsWet（整舱 ≥5 units，相当于 5% 格）当开关，
            // 地板上一层薄水（几 units）永远检测不到；而大流量泵一抽就低于 5，
            // 下一 tick 水又漫回来，界面就会 0%/100% 反复跳。
            // 0.1 units 起抽、0.02 units 停，薄水也认，且不会被一步抽干后反复重启。
            double water = ship.simulation().bodyWater(body);
            if (be.autoWet) {
                if (water <= 0.02D) {
                    be.autoWet = false;
                }
            } else if (water >= 0.1D) {
                be.autoWet = true;
            }
        }
        ship.simulation().reportPoweredPump(cell, requested, be.minVoltage(), be.ballast(),
                be.keepBelowDoor(), be.ballastTarget());
    }

    /** 上报前钩子：默认什么也不做；压载泵用它读取舵台垂直指令。 */
    protected void beforeReport(ShipState ship, BlockPos cell) {
    }

    /** 自动压载泵的目标水位，占所在舱可注水容积的比例；手动和普通泵返回 -1。 */
    protected double ballastTarget() {
        return -1.0D;
    }

    /**
     * 注水时是否只注到"最近的舱门/舱口下方那一格"。
     *
     * <p>压载泵打开：压载舱注水不能漫过通往上层的舱门，否则一开门水就灌进
     * 驾驶室。普通排水泵没有这个限制。</p>
     */
    protected boolean keepBelowDoor() {
        return false;
    }

    /** 这台泵是否属于压载系统（true 时船体模拟会把它所在舱算作压载舱）。 */
    public boolean ballast() {
        return false;
    }

    /** 物理船的方块实体在船坞坐标里；转成船状态用的装配坐标。 */
    private static BlockPos assemblyPos(ServerLevel level, BlockPos pos) {
        // 只有这台泵真属于物理船时才换算；普通方块船保留世界坐标。
        if (!VsState.isPhysical(level, pos)) {
            return pos;
        }
        return com.opamb.barotrauma.ship.vs.VsPilot.toAssembly(pos);
    }

    @Nullable
    public static ShipState resolveShip(ServerLevel level, BlockPos pos) {
        // 物理船 A 活动时，方块船 B 的泵/门/舱口/反应堆不能套 A 的船坞坐标。
        if (VsState.isPhysical(level, pos)) {
            return VsState.activeState();
        }
        ShipCoreBlockEntity core = resolveCore(level, pos);
        if (core == null) {
            return null;
        }
        return core.state() != null ? core.state() : core.rescan(level);
    }

    /**
     * 按船体几何归属找这个方块所属的核心；门/舱口开合后要直接 rescan 它。
     *
     * <p>同时负责"世界重开后第一次 tick 自动补扫"：船状态不存档，
     * {@code core.state()} 为空时这里会先 {@code rescan}，不用等玩家开电力面板。</p>
     */
    @Nullable
    public static ShipCoreBlockEntity resolveCore(ServerLevel level, BlockPos pos) {
        for (ShipCoreBlockEntity core : ShipCores.coresNear(level, pos, 64.0D)) {
            ShipState state = core.state() != null ? core.state() : core.rescan(level);
            if (state != null && state.tracksHullBlock(pos)) {
                return core;
            }
        }
        return null;
    }

    @Override
    /** 保存自动/手动流量设置。 */
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("PumpAuto", auto);
        tag.putBoolean("PumpOn", enabled);
        tag.putInt("PumpFlow", flow);
        condition.save(tag, "Condition");
        if (boundBox != null) {
            tag.putLong("PowerBox", boundBox.asLong());
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        enabled = tag.contains("PumpOn") ? tag.getBoolean("PumpOn")
                : !tag.contains("PumpEnabled") || tag.getBoolean("PumpEnabled");
        int[] migrated = migrateLegacy(
                tag.contains("PumpEnabled"), tag.getBoolean("PumpEnabled"),
                tag.contains("PumpAuto"), tag.getBoolean("PumpAuto"),
                tag.contains("PumpFlow"), tag.getInt("PumpFlow"),
                tag.contains("PumpRate"), tag.getInt("PumpRate"),
                maxFlow(getBlockState()));
        auto = migrated[0] != 0;
        flow = migrated[1];
        condition.load(tag, "Condition");
        boundBox = tag.contains("PowerBox") ? BlockPos.of(tag.getLong("PowerBox")) : null;
    }

    /**
     * 旧档/新档统一迁移策略（纯函数，可单测）：返回 {@code [auto, flow]}。
     *
     * <p>旧档明确关掉的泵保持停机——{@code PumpEnabled=false} + 正档位不能
     * 迁移成继续抽水（issue #22）；有 {@code PumpFlow} 走新格式；
     * 只有 {@code PumpRate} 的旧档位换算成负百分比并切手动。</p>
     */
    static int[] migrateLegacy(boolean hasEnabled, boolean enabled,
                               boolean hasAuto, boolean auto,
                               boolean hasFlow, int flow,
                               boolean hasRate, int rate, int maxFlow) {
        if (hasEnabled && !enabled) {
            return new int[] {0, 0};
        }
        if (hasFlow) {
            return new int[] {hasAuto && auto ? 1 : 0, Mth.clamp(flow, -100, 100)};
        }
        if (hasRate) {
            return new int[] {0,
                    -Mth.clamp(Math.round(rate * 100.0F / Math.max(1, maxFlow)), 0, 100)};
        }
        return new int[] {1, -100};
    }
}
