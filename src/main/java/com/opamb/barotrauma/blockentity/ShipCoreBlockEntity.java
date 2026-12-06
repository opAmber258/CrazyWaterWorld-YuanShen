package com.opamb.barotrauma.blockentity;

import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.block.HullBlock;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipHullDamagePacket;
import com.opamb.barotrauma.registry.ModBlockEntities;
import com.opamb.barotrauma.registry.ModShipBlocks;
import com.opamb.barotrauma.ship.ConditionComponent;
import com.opamb.barotrauma.ship.DeviceConditionSmoke;
import com.opamb.barotrauma.ship.HullDamage;
import com.opamb.barotrauma.ship.RepairTarget;
import com.opamb.barotrauma.ship.MachineCount;
import com.opamb.barotrauma.ship.ShipGeometry;
import com.opamb.barotrauma.ship.ShipState;
import com.opamb.barotrauma.sonar.SonarCycle;
import com.opamb.barotrauma.world.DockingBay;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * 船核心方块实体：持有船体扫描结果。
 *
 * <p>扫描半径 24 格——比常见潜艇尺寸（24×20×40）略大，能把整艘船包住。</p>
 */
public class ShipCoreBlockEntity extends BlockEntity implements RepairTarget,
        com.opamb.barotrauma.ship.PowerConsumer {

    /** 扫描半径（格）。 */
    public static final int RADIUS = 24;

    private static final double STEERING_POWER_KW = 10.0D;
    private static final double NAV_TERMINAL_LIGHTS_KW = 10.0D;
    /** 原作 Powered 默认 MinVoltage（导航台低于它就完全不能用）。 */
    public static final double TERMINAL_MIN_VOLTAGE = 0.5D;

    @Nullable
    private ShipState state;
    private final DeviceConditionSmoke smoke;
    /** 导航终端/声纳台的耐久：原作 command 0.125/s，延迟 180–720s，阈值 80%。 */
    private final ConditionComponent condition =
            new ConditionComponent(100.0D, 0.125D, 180, 720, 0.0D, 0.8D);
    /** 绑定的接线盒；null = 默认总线。 */
    @Nullable
    private BlockPos boundBox;
    /** 船厂/蓝图使用的显式扫描范围；null = 旧版核心 ±24。 */
    @Nullable
    private ShipGeometry.Bounds scanBounds;
    /** 世界加载时从 NBT 恢复的耐久；重扫时并入（previous 为空的那条路径）。 */
    @Nullable
    private HullDamage pendingDamage;
    @Nullable
    private Float pendingMultiplier;
    @Nullable
    private Float pendingEngineMultiplier;
    /** 世界加载时从 NBT 恢复的历史舱内格（切破外壁后水面/进水比例兜底用）。 */
    @Nullable
    private long[] pendingKnownInterior;
    /** 世界加载时从 NBT 恢复的逐格水量（第一次重扫后注入新场）。 */
    @Nullable
    private java.util.Map<net.minecraft.core.BlockPos, Double> pendingWater;
    @Nullable
    private Boolean pendingBallastPrimed;
    @Nullable
    private Float pendingBallastNeutral;
    @Nullable
    private Float pendingBallastMax;
    private long lastTickGameTime = Long.MIN_VALUE;
    /** 上次标脏时的存档签名（水量 + 压载标定）；每 40 tick 比一次。 */
    private long lastPersistedSignature = Long.MIN_VALUE;
    /** 上次比较存档签名的 tick。 */
    private long lastPersistCheckGameTime = Long.MIN_VALUE;
    /** 上次检查船体破损（hullIntact）的 tick。 */
    private long lastHullCheckGameTime = Long.MIN_VALUE;
    /** 上次结算海压的 tick。 */
    private long lastPressureGameTime = Long.MIN_VALUE;
    /** 方块船的水面同步计时。 */
    private long lastWaterSyncGameTime = Long.MIN_VALUE;
    /** 船壳耐久同步计时（受击/焊接时立即发，平时低频刷新）。 */
    private long lastHullSyncGameTime = Long.MIN_VALUE;
    private double beaconSonarKw;

    public void configureBeaconSonar(double powerKw, boolean active) {
        beaconSonarKw = powerKw;
        setSonarMode(active ? com.opamb.barotrauma.sonar.SonarScan.Mode.ACTIVE
                : com.opamb.barotrauma.sonar.SonarScan.Mode.PASSIVE,
                sonarCycle.range(), sonarCycle.direction());
    }

    public void setSonarMode(com.opamb.barotrauma.sonar.SonarScan.Mode mode, int range, Vec3 direction) {
        if (beaconSonarKw > 0 && mode != com.opamb.barotrauma.sonar.SonarScan.Mode.PASSIVE) {
            mode = com.opamb.barotrauma.sonar.SonarScan.Mode.ACTIVE;
        }
        sonarCycle.configure(mode, range, direction);
        if (beaconSonarKw > 0) setChanged();
    }

    public boolean isBeaconSonar() { return beaconSonarKw > 0; }

    private SonarCycle sonarCycle = new SonarCycle();

    public SonarCycle sonarCycle() {
        return sonarCycle;
    }

    public void transferSonarFrom(ShipCoreBlockEntity previous) {
        sonarCycle = previous.sonarCycle;
    }

    /**
     * 子类（声纳）用的构造：传入自己真实的方块实体类型。
     *
     * <p>声纳台现在是船脑（{@code SonarBlockEntity extends ShipCoreBlockEntity}），
     * 它原封不动继承这里的扫描、模拟、推进逻辑。{@code BlockEntity} 的类型必须在构造时
     * 给定，而子类的类型不是 SHIP_CORE，所以需要这一层。</p>
     */
    protected ShipCoreBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                  BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
        smoke = new DeviceConditionSmoke(type == ModBlockEntities.NAVIGATION_TERMINAL.get()
                ? DeviceConditionSmoke.Mount.NAVIGATION_TERMINAL : DeviceConditionSmoke.Mount.SONAR);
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
    public int requiredSkill() {
        return 40;
    }

    @Override
    public void applyRepair(double points) {
        condition.repair(points);
        setChanged();
    }

    @Override
    public void damage(double points) {
        if (isBeaconSonar() && com.opamb.barotrauma.world.BeaconStation.protectsDevice(level, worldPosition)) return;
        condition.damage(points);
        setChanged();
    }

    /* ------------------------------------------------------------ 终端耗电 */

    @Override
    public double powerDemandKw() {
        if (condition.broken()) return 0.0D;
        if (isBeaconSonar()) return beaconSonarKw
                * (sonarCycle.mode() == com.opamb.barotrauma.sonar.SonarScan.Mode.PASSIVE ? 0.1D : 1.0D);
        double backlight = getBlockState().is(ModShipBlocks.NAVIGATION_TERMINAL.get()) ? NAV_TERMINAL_LIGHTS_KW : 0.0D;
        return STEERING_POWER_KW + backlight + sonarCycle.sonarPowerKw();
    }

    @Override
    public double minVoltage() {
        return TERMINAL_MIN_VOLTAGE;
    }

    @Override
    public BlockPos powerBox() {
        return boundBox;
    }

    @Override
    public void setPowerBox(BlockPos box) {
        this.boundBox = box == null ? null : box.immutable();
        setChanged();
    }

    /** 物理船上由 {@code VsPilot.tick} 调：终端是耗电设备，方块级 tick 停了也得报。 */
    public void reportTerminalPower(BlockPos cell) {
        if (state == null) {
            return;
        }
        boolean shorePowered = level instanceof ServerLevel server
                && shoreVoltage(server, cell) >= TERMINAL_MIN_VOLTAGE;
        state.simulation().reportTerminal(cell, shorePowered ? 0.0D : powerDemandKw(), TERMINAL_MIN_VOLTAGE, boundBox);
    }

    public double operatingVoltage(ServerLevel level, ShipState ship, boolean physical) {
        BlockPos cell = physical ? com.opamb.barotrauma.ship.vs.VsPilot.toAssembly(worldPosition) : worldPosition;
        if (!physical) {
            double shore = shoreVoltage(level, worldPosition);
            if (shore >= TERMINAL_MIN_VOLTAGE) return shore;
        }
        return cell == null ? 0.0D : ship.simulation().consumerVoltage(cell);
    }

    private double shoreVoltage(ServerLevel level, BlockPos cell) {
        return worldPosition.equals(cell) && !com.opamb.barotrauma.ship.vs.VsState.isPhysical(level, worldPosition)
                ? com.opamb.barotrauma.world.StarterOutpost.terminalShoreVoltage(level, this) : 0.0D;
    }

    /** 服务端 tick：每 2 tick 推进一次模拟（0.1 s，即 10 Hz）。 */
    public static void serverTick(net.minecraft.world.level.Level level, BlockPos pos, BlockState blockState,
                                  ShipCoreBlockEntity be) {
        if (be.isRemoved() || level.dimension().equals(com.opamb.barotrauma.world.ModDimensions.SHIPYARD)) {
            return;
        }
        long now = level.getGameTime();
        if (be.lastTickGameTime != Long.MIN_VALUE && now - be.lastTickGameTime < 2L) {
            return;
        }
        be.lastTickGameTime = now;
        if (level instanceof ServerLevel server) {
            be.smoke.tick(server, pos, blockState, be.conditionFraction(), 2);
        }
        // 导航/声纳核心耐久：船在运行时缓慢劣化；0 时只影响终端，不阻断船体模拟。
        // 定时状态包不能替代存档标脏：自然劣化也要 setChanged。
        boolean physical = level instanceof ServerLevel server
                && com.opamb.barotrauma.ship.vs.VsState.isPhysical(server, pos);
        ShipState runningShip = physical ? com.opamb.barotrauma.ship.vs.VsState.activeState() : be.state;
        boolean powered = level instanceof ServerLevel server && runningShip != null
                && be.operatingVoltage(server, runningShip, physical) >= TERMINAL_MIN_VOLTAGE;
        boolean beaconProtected = be.isBeaconSonar()
                && com.opamb.barotrauma.world.BeaconStation.protectsDevice(level, pos);
        if (be.condition.tick(level, powered && !beaconProtected
                && !com.opamb.barotrauma.world.StarterSub.atFriendlyOutpost(level),
                0.1D)) {
            be.setChanged();
        }
        // 这艘船的方块是不是已经被收进 VS2 刚体了。方块进刚体之后并没有消失，
        // 而是被搬到船坞区块里、**仍然在 tick**——所以这里必须显式停手，否则：
        //   · tickMovement 会把船坞里的方块自己搬来搬去，和物理那套叠在一起
        //     （用户看到的就是"方块移动和物理移动叠加"）；
        //   · applyWater 把水写进船坞里的"船舱"，看起来就是莫名其妙进水；
        //   · hullIntact 在船坞坐标下永远对不上，触发无限重扫 → 舱室被判成"连海" → 灌满。
        if (level instanceof ServerLevel server
                && com.opamb.barotrauma.ship.vs.VsState.isPhysical(server, pos)) {
            // 这个方块实体现在活在船坞区块里。把它的真实坐标报给 VsPilot，
            // 才能算出"原世界坐标 → 船坞坐标"的平移量（破洞/砸方块全靠它）。
            com.opamb.barotrauma.ship.vs.VsState.observePhysicalCore(server, pos);
            return;
        }
        // ShipState 不存档。世界重开后不主动补扫的话，方块船的模拟、水包和客户端
        // 干区都要等玩家碰声纳/水泵才出现；这段时间客户端一个水盒都没有，
        // 整艘船会被当成舱外海水（全船水下滤镜）。
        if (be.state == null) {
            be.rescan(level);
        }
        if (be.state != null) {
            // P3：方块船也吃海压（深度 = 核心所在深度）
            boolean pressureDue = due(now, be.lastPressureGameTime,
                    com.opamb.barotrauma.ship.ShipPressure.INTERVAL_TICKS);
            if (pressureDue) {
                be.lastPressureGameTime = now;
            }
            if (com.opamb.barotrauma.ship.ShipPressure.tick((ServerLevel) level,
                    be.state, -pos.getY(), pressureDue)) {
                be.setChanged();
            }
            // 导航台按主动/被动模式报告负载，
            // 低于 MinVoltage 0.5 时终端完全不能用。
            be.reportTerminalPower(pos);
            be.state.simulation().tick(0.1D);
            // 破口进水：只在破口旁边的格注水，再由逐格场向四周流
            java.util.List<net.minecraft.core.BlockPos> breachCells = new java.util.ArrayList<>();
            for (com.opamb.barotrauma.ship.ShipState.Breach breach : be.state.breaches()) {
                breachCells.add(breach.pos());
            }
            be.state.simulation().tickSeaFlood(0.1D, -pos.getY(), breachCells);
            // 还没破块、但伤害 ≥10%/70% 的船壳渗水
            be.state.tickLeaks(0.1D);
            // 逐格场：重力下落 + 开门/舱口压力流
            be.state.simulation().tickWaterFlow(0.1D);
            // 水量/压载标定变了必须标脏：未标脏的区块可能被存档跳过，
            // 重进世界会把进水清空。每 40 tick 比一次，避免每 tick 写盘。
            if (due(now, be.lastPersistCheckGameTime, 40L)) {
                be.lastPersistCheckGameTime = now;
                long signature = be.persistenceSignature();
                if (signature != be.lastPersistedSignature) {
                    be.lastPersistedSignature = signature;
                    be.setChanged();
                }
            }
            // 方块船移动已关闭（用户实测"方块船太烂：移动时找不到声纳、乱闪"）。
            // 主路径是 VS2 物理船（`/barotrauma ship vs launch`）。代码保留，以后做
            // "服务端整格 + 客户端插值"的自研移动层时再启用。
            // 不再把水位写成 MC 水方块：那会造成"无限水/海绵无效"，
            // 而且物理船体积内被流体拦截挡住也写不进去。水面由客户端自绘。
            // 每 40 tick 检查船体有没有破洞；破了就重新分舱（破口舱室会变成"连海"并灌满）
            if (due(now, be.lastHullCheckGameTime, 40L)) {
                be.lastHullCheckGameTime = now;
                if (!be.state.hullIntact(level)) {
                    be.rescan(level);
                    com.opamb.barotrauma.BarotraumaMod.LOGGER.info(
                            "[ship] 方块船船体破损，已重扫：舱室 {}｜连海 {}｜连海水 {} 单位",
                            be.state.compartments().size(),
                            be.state.geometry().openPockets().size(),
                            Math.round(be.state.simulation().pocketWaterTotal()));
                }
            }
            // 方块船也要把水面状态发给客户端（物理船走 VsPilot 的同步）。
            // 和模拟步进一样每 2 tick（10 Hz）发一次，客户端插值才不会看到台阶。
            // 这里必须用“距上次发送的差值”判断：本 tick 已经被上面的节流固定在
            // 某一奇偶的 tick 上，用 now % 2 == 0 会在奇数会话里永远不成立，
            // 客户端整船收不到水盒（干区失效 → 全船水下滤镜）。
            if (due(now, be.lastWaterSyncGameTime, 2L)) {
                be.lastWaterSyncGameTime = now;
                com.opamb.barotrauma.ship.ShipCores.register(level, be);
                com.opamb.barotrauma.network.ShipWaterStatePacket packet =
                        com.opamb.barotrauma.ship.ShipWaterStateBuilder.build(
                                be.state, pos.asLong(), false, 0.0F, 0.0F, 0.0F,
                                cell -> level.hasChunkAt(cell)
                                        && level.getBlockState(cell).isCollisionShapeFullBlock(level, cell),
                                level.dimension().location().toString());
                be.state.cacheWaterBoxes(now, true, packet);
                boolean changed = be.lastSentWaterPacket == null
                        || !java.util.Arrays.equals(be.lastSentWaterPacket.boxes(), packet.boxes())
                        || !java.util.Arrays.equals(be.lastSentWaterPacket.breaches(), packet.breaches())
                        || !java.util.Arrays.equals(be.lastSentWaterPacket.streams(), packet.streams())
                        || !java.util.Arrays.equals(be.lastSentWaterPacket.sideFlows(), packet.sideFlows());
                if (changed || due(now, be.lastWaterBroadcastGameTime, 20L)) {
                    be.lastSentWaterPacket = packet;
                    be.lastWaterBroadcastGameTime = now;
                    com.opamb.barotrauma.network.ModNetwork.sendToDimension(level, packet);
                }
            }
            // 船壳耐久：没受损时不发；有受损就低频刷新，受击/焊接时 force 立即发。
            // 第一次 tick 必须发一次（哪怕是空包），否则客户端可能留着上一艘船的血条。
            be.sendHullDamage(level, be.lastHullSyncGameTime == Long.MIN_VALUE);
        }
    }

    /**
     * 距上次执行是否已经过了 {@code interval} tick。
     *
     * <p>周期任务不能用 {@code gameTime % interval == 0}：{@link #serverTick} 只在
     * 固定奇偶的 tick 上运行（每 2 tick 一次），落在奇数会话里偶数周期永远不命中，
     * 海压/耐久落盘/水面同步会整局停摆。</p>
     */
    private static boolean due(long now, long last, long interval) {
        return last == Long.MIN_VALUE || now - last >= interval;
    }

    // ------------------------------------------------------------------ 船壳耐久

    /**
     * 左键砸船壳：先扣耐久，只有耐久到 0 才真的破口。
     *
     * @return true 表示这一格属于本船、已经由这里接管（调用方要取消原版破坏）
     */
    public boolean damageBlock(ServerLevel level, BlockPos pos, float amount,
                               @Nullable ServerPlayer player) {
        ShipState current = state;
        if (current == null) {
            return false;
        }
        BlockState block = level.getBlockState(pos);
        float max = current.hullMaxHealth(block);
        if (max <= 0.0F || !current.tracksHullBlock(pos)) {
            return false;
        }
        // 创造模式蹲下 = 建造模式：0% 的 breached 方块直接清掉（否则没有碰撞后
        // 再也挖不掉，只能焊回去）；普通方块仍然一击打到 0%。
        if (player != null && player.isCreative() && player.isShiftKeyDown()
                && HullBlock.isBreached(block)) {
            current.hullDamage().clear(pos);
            current.removeBreach(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            ShipState next = rescan(level);
            next.removeBreach(pos);
            setChanged();
            sendHullDamage(level, true);
            return true;
        }
        // 创造模式蹲下 = 建造模式，一击打到 0%（breached，不会真删除）。
        if (player != null && player.isCreative() && player.isShiftKeyDown()) {
            amount = max * 2.0F;
        }
        float health = current.hullDamage().applyDamage(pos, amount, max);
        if (health <= 0.0F) {
            breachBlock(level, pos, block, player);
        } else {
            hitFeedback(level, pos, player);
            if (player != null) {
                // 创造模式客户端会预测“方块没了”，取消破坏后必须把真实状态发回去。
                player.connection.send(new ClientboundBlockUpdatePacket(level, pos));
            }
            setChanged();
            sendHullDamage(level, true);
        }
        return true;
    }

    /**
     * 焊接工具修一格；如果这格是 0% 的 breached，修到 >0 时恢复实体和碰撞。
     */
    public boolean repairBlock(ServerLevel level, BlockPos pos, float amount,
                               @Nullable ServerPlayer player) {
        ShipState current = state;
        if (current == null) {
            return false;
        }
        BlockState block = level.getBlockState(pos);
        float max = current.hullMaxHealth(block);
        if (max <= 0.0F || !current.tracksHullBlock(pos) || !current.hullDamage().isDamaged(pos)) {
            return false;
        }
        boolean wasBreached = HullBlock.isBreached(block);
        float health = current.hullDamage().repair(pos, amount, max);
        level.sendParticles(ParticleTypes.SMOKE,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                3, 0.25D, 0.25D, 0.25D, 0.01D);
        if (player != null && level.getGameTime() % 10L == 0L) {
            level.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.35F, 1.7F);
        }
        if (wasBreached && health > 0.0F) {
            // 修过 0%：先撤掉破口记录，再恢复实体/碰撞并重扫封口。
            current.removeBreach(pos);
            level.setBlock(pos, block.setValue(HullBlock.BREACHED, false), 3);
            rescan(level);
        }
        setChanged();
        sendHullDamage(level, true);
        return true;
    }

    /**
     * 爆炸：对给定范围内的船体格子按距离衰减扣耐久，最后统一重扫一次。
     * 返回实际受到伤害的格数；调用方应把这些格子从爆炸的破坏列表里移除。
     */
    public int applyExplosion(ServerLevel level, Collection<BlockPos> positions,
                              Vec3 center, double radius, float baseAmount) {
        ShipState current = state;
        if (current == null || positions.isEmpty() || radius <= 0.0D) {
            return 0;
        }
        List<BlockPos> broken = new ArrayList<>();
        int hit = 0;
        for (BlockPos pos : positions) {
            BlockState block = level.getBlockState(pos);
            float max = current.hullMaxHealth(block);
            if (max <= 0.0F || !current.tracksHullBlock(pos)) {
                continue;
            }
            double distance = Math.sqrt(Vec3.atCenterOf(pos).distanceToSqr(center));
            if (distance > radius) {
                continue;
            }
            float amount = (float) (baseAmount * (1.0D - distance / radius));
            if (amount <= 0.0F) {
                continue;
            }
            hit++;
            if (current.hullDamage().applyDamage(pos, amount, max) <= 0.0F) {
                broken.add(pos);
            }
        }
        List<BlockPos> breached = new ArrayList<>();
        for (BlockPos pos : broken) {
            BlockState block = level.getBlockState(pos);
            if (block.getBlock() instanceof HullBlock) {
                current.hullDamage().setHealth(pos, 0.0F);
                level.setBlock(pos, block.setValue(HullBlock.BREACHED, true), 3);
                breached.add(pos);
            } else {
                current.hullDamage().clear(pos);
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        if (hit > 0) {
            if (!breached.isEmpty()) {
                ShipState next = rescan(level);
                next.addBreaches(breached);
            } else if (!broken.isEmpty()) {
                rescan(level);
            }
            setChanged();
            sendHullDamage(level, true);
        }
        return hit;
    }

    /**
     * 耐久到 0：方块不删，切成 {@code breached}（无碰撞、不可见、保留数据）。
     * 重扫后这一格对几何来说就是空气，舱室会变成连海空腔，水/气泡走现有链路。
     */
    private void breachBlock(ServerLevel level, BlockPos pos, BlockState block,
                             @Nullable ServerPlayer player) {
        if (!(block.getBlock() instanceof HullBlock)) {
            // 理论上不会发生；保留一个兜底，避免旧存档里的异常方块卡住 0% 状态。
            if (state != null) {
                state.hullDamage().clear(pos);
            }
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            rescan(level);
            return;
        }
        if (state != null) {
            state.hullDamage().setHealth(pos, 0.0F);
        }
        level.setBlock(pos, block.setValue(HullBlock.BREACHED, true), 3);
        level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_BREAK,
                SoundSource.PLAYERS, 0.8F, 0.9F);
        ShipState next = rescan(level);
        next.addBreaches(List.of(pos));
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.barotrauma.hull_broken")
                    .withStyle(ChatFormatting.RED), true);
        }
        setChanged();
        sendHullDamage(level, true);
    }

    private void hitFeedback(ServerLevel level, BlockPos pos, @Nullable ServerPlayer player) {
        level.sendParticles(ParticleTypes.CRIT,
                pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                6, 0.3D, 0.3D, 0.3D, 0.02D);
        level.playSound(null, pos, SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.PLAYERS, 0.6F, 1.2F);
    }

    /** 受击/焊接时 force=true；平时 10 tick 一次，没受损就不发包。 */
    private void sendHullDamage(Level level, boolean force) {
        if (state == null) {
            return;
        }
        boolean hasDamage = !state.hullDamage().isEmpty();
        if (!hasDamage && !force) {
            return;
        }
        // 修满/打爆后必须发一次空包，客户端才能把条清掉；空包不受节流限制。
        long now = level.getGameTime();
        long interval = hasDamage ? (force ? 2L : 10L) : 0L;
        if (interval > 0L && lastHullSyncGameTime != Long.MIN_VALUE
                && now - lastHullSyncGameTime < interval) {
            return;
        }
        lastHullSyncGameTime = now;
        ModNetwork.sendToDimension(level, ShipHullDamagePacket.build(state, worldPosition.asLong(), false, 0.0F, 0.0F, 0.0F,
                level.dimension().location().toString()));
    }

    private com.opamb.barotrauma.network.ShipWaterStatePacket lastSentWaterPacket;
    private long lastWaterBroadcastGameTime = Long.MIN_VALUE;

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) {
            com.opamb.barotrauma.ship.ShipCores.register(level, this);
        }
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide) {
            com.opamb.barotrauma.ship.ShipCores.unregister(level, this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && !level.isClientSide) {
            com.opamb.barotrauma.ship.ShipCores.unregister(level, this);
        }
    }

    /** 直接接管一份船状态（推进时用平移后的状态，免重扫）。 */
    public void setState(ShipState state) {
        this.state = state;
        // 新核心接管平移后的状态时也要接管扫描范围：否则下次 rescan/save 会
        // 用旧坐标（或 null）而不是这份状态实际使用的范围。
        this.scanBounds = state == null ? null : state.scanBounds();
    }

    /** 设置显式扫描范围；船厂/蓝图加载用它突破核心 ±24。 */
    public void setScanBounds(@Nullable ShipGeometry.Bounds bounds) {
        // 损坏的坐标 / 离核心太远的范围一律不接受：否则 rescan 取并集会扫出
        // 上百万格的包围盒（freeze/OOM），或扫到船搬走前的旧区域。
        if (bounds != null && !ShipGeometry.validScanArea(bounds, worldPosition)) {
            bounds = null;
        }
        this.scanBounds = bounds;
        setChanged();
    }

    @Nullable
    public ShipGeometry.Bounds scanBounds() {
        return scanBounds;
    }

    /** NBT 用的相对坐标标记：旧档没有这个标记，仍按绝对坐标读。 */
    private static final String SCAN_RELATIVE_KEY = "ScanBoundsRelative";
    private static final String[] SCAN_KEYS = {"ScanMinX", "ScanMinY", "ScanMinZ",
            "ScanMaxX", "ScanMaxY", "ScanMaxZ"};

    /**
     * 把 bounds 存成<b>相对核心</b>的偏移。
     *
     * <p>船体被 VS2 搬走 / 跨维度还原时方块实体 NBT 会被整份带到新位置：绝对坐标
     * 会指向旧世界，和核心取并集后就是一张上百万格的扫描区；相对偏移无论怎么搬
     * 都还指着同一艘船。</p>
     */
    static void saveScanBounds(CompoundTag tag, BlockPos corePos,
                               @Nullable ShipGeometry.Bounds bounds) {
        for (String key : SCAN_KEYS) {
            tag.remove(key);
        }
        tag.remove(SCAN_RELATIVE_KEY);
        if (!ShipGeometry.validBounds(bounds)) {
            return;
        }
        tag.putBoolean(SCAN_RELATIVE_KEY, true);
        tag.putInt(SCAN_KEYS[0], bounds.minX() - corePos.getX());
        tag.putInt(SCAN_KEYS[1], bounds.minY() - corePos.getY());
        tag.putInt(SCAN_KEYS[2], bounds.minZ() - corePos.getZ());
        tag.putInt(SCAN_KEYS[3], bounds.maxX() - corePos.getX());
        tag.putInt(SCAN_KEYS[4], bounds.maxY() - corePos.getY());
        tag.putInt(SCAN_KEYS[5], bounds.maxZ() - corePos.getZ());
    }

    /** 读回扫描范围；新格式按当前核心位置还原，旧档绝对坐标仅在与核心相邻时保留。 */
    @Nullable
    static ShipGeometry.Bounds loadScanBounds(CompoundTag tag, BlockPos corePos) {
        for (String key : SCAN_KEYS) {
            if (!tag.contains(key, Tag.TAG_INT)) {
                return null;
            }
        }
        long[] values = new long[SCAN_KEYS.length];
        for (int i = 0; i < SCAN_KEYS.length; i++) {
            values[i] = tag.getInt(SCAN_KEYS[i]);
        }
        if (tag.getBoolean(SCAN_RELATIVE_KEY)) {
            int[] origin = {corePos.getX(), corePos.getY(), corePos.getZ()};
            for (int i = 0; i < values.length; i++) {
                values[i] += origin[i % 3];
            }
        }
        for (long value : values) {
            if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
                return null;
            }
        }
        ShipGeometry.Bounds bounds = new ShipGeometry.Bounds(
                (int) values[0], (int) values[1], (int) values[2],
                (int) values[3], (int) values[4], (int) values[5]);
        return ShipGeometry.validScanArea(bounds, corePos) ? bounds : null;
    }

    /**
     * rescan 统一走这里选扫描范围：显式 bounds 非法时忽略它、回退核心 ±RADIUS。
     * 抽成静态方法便于纯逻辑单测（真正的 rescan 需要 ServerLevel）。
     */
    public static ShipGeometry.Result scanGeometry(@Nullable ShipGeometry.Bounds scanBounds, BlockPos core,
                                                   Predicate<BlockPos> isShipBlock, ShipGeometry.Probe probe,
                                                   int padUp, @Nullable Predicate<BlockPos> isShell,
                                                   Predicate<BlockPos> isEquipment) {
        if (!ShipGeometry.validScanArea(scanBounds, core)) {
            scanBounds = null;
        }
        return scanBounds != null
                ? ShipGeometry.scanShip(scanBounds, core, isShipBlock, probe, padUp, isShell, isEquipment)
                : ShipGeometry.scanShip(core, RADIUS, isShipBlock, probe, padUp, isShell, isEquipment);
    }

    /** 重新扫描船体几何与机器，返回最新的船状态。 */
    public ShipState rescan(Level level) {
        // 世界重开 / 船被搬走后，NBT 里可能还是旧绝对坐标：先丢掉失效的范围，
        // 否则下面的并集会把扫描区拉到上百万格。
        if (scanBounds != null && !ShipGeometry.validScanArea(scanBounds, worldPosition)) {
            setScanBounds(null);
        }
        // 这艘船的方块已经进了 VS2 刚体：按船坞坐标扫出来的是船坞里的几何，全是垃圾。
        // 直接代理到装配时那份船状态（同一个对象），声纳面板 / 操舵就都还是对的。
        if (level instanceof net.minecraft.server.level.ServerLevel server
                && com.opamb.barotrauma.ship.vs.VsState.isPhysical(server, worldPosition)) {
            ShipState active = com.opamb.barotrauma.ship.vs.VsState.activeState();
            if (active != null) {
                this.state = active;
                return active;
            }
        }
        // 先记下旧船体里已经消失的格子：新几何扫完后它们不再是 hull，
        // 但客户端需要这些坐标在洞口画水束/气泡。
        List<BlockPos> broken = new ArrayList<>();
        ShipState previous = this.state;
        if (previous != null) {
            for (BlockPos pos : previous.geometry().hull()) {
                if (!ModShipBlocks.isShipBlock(level.getBlockState(pos))) {
                    broken.add(pos);
                }
            }
        }
        BlockPos corePos = worldPosition;
        boolean docked = DockingBay.isDockedCore(corePos);
        Predicate<BlockPos> dockCap = pos -> docked && DockingBay.isDockCapRow(pos)
                && level.getBlockState(pos).getBlock() instanceof HatchBlock;
        ShipGeometry.Probe probe = new ShipGeometry.Probe() {
            @Override
            public boolean isSolid(BlockPos pos) {
                if (pos.equals(corePos)) {
                    // 核心自身占一格，不能把自己当成墙，否则洪水填充从起点就走不动
                    return false;
                }
                if (dockCap.test(pos)) {
                    // 站侧舱口把这条实际对接缝和外海隔开。
                    return true;
                }
                BlockState state = level.getBlockState(pos);
                return ModShipBlocks.isSolidForShip(state);
            }

            @Override
            public boolean isWater(BlockPos pos) {
                return level.getBlockState(pos).getFluidState().is(FluidTags.WATER);
            }

            @Override
            public boolean isDoorway(BlockPos pos) {
                if (dockCap.test(pos)) {
                    return false;
                }
                return ModShipBlocks.isDoorway(level.getBlockState(pos));
            }

            @Override
            public boolean isOpenDoorway(BlockPos pos) {
                if (dockCap.test(pos)) {
                    return false;
                }
                return ModShipBlocks.isOpenDoorway(level.getBlockState(pos));
            }

            @Override
            public Direction.Axis doorwayAxis(BlockPos pos) {
                return ModShipBlocks.doorwayAxis(level.getBlockState(pos));
            }
        };
        java.util.function.Predicate<BlockPos> isShipBlock = pos ->
                ModShipBlocks.isShipBlock(level.getBlockState(pos))
                        && !com.opamb.barotrauma.world.DockingBay.isStationSideDoor(pos)
                        && !com.opamb.barotrauma.world.DockingBay.isStationDockHatch(pos);
        // 船壳当墙：区分舱内空气和包围盒四角的船外海水（圆角船体）。
        java.util.function.Predicate<BlockPos> isShell = pos -> {
            if (pos.equals(corePos)) {
                return false;
            }
            if (dockCap.test(pos)) {
                return true;
            }
            BlockState shell = level.getBlockState(pos);
            return ModShipBlocks.sealsHull(shell);
        };
        java.util.function.Predicate<BlockPos> isEquipment = pos ->
                ModShipBlocks.isEquipment(level.getBlockState(pos));
        ShipGeometry.Result geometry = scanGeometry(scanBounds, corePos, isShipBlock, probe,
                docked ? 1 : 0, isShell, isEquipment);

        int sonar = 0;
        if (geometry.hullBlocks() > 0) {
            ShipGeometry.Bounds bounds = geometry.bounds();
            for (BlockPos pos : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(),
                    bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
                if (ModShipBlocks.machineOf(level.getBlockState(pos)) == ModShipBlocks.Machine.SONAR) {
                    sonar++;
                }
            }
        }

        // 机器方块已全部删除，MachineCount 里只有声纳还有意义（保持信号接口不变）
        state = new ShipState(geometry, new MachineCount(0, 0, 0, 0, 0, 0, sonar));
        // 让 collectBlocks() 也按这份显式范围收方块：船壳包围盒外的散落船方块
        // 否则不会被搬走，发射后会留在原地。
        state.setScanBounds(scanBounds);
        // 船壳耐久是逐格记录：重扫换了 ShipState 对象，必须把旧记录迁过来，
        // 再把已经打没/拆掉的格子清掉，否则修船进度会凭空重置。
        if (previous != null) {
            state.hullDamage().copyFrom(previous.hullDamage());
            state.setHullHealthMultiplier(previous.hullHealthMultiplier());
            // 重扫会换一个新的 ShipState 对象；不迁走引擎倍率的话，
            // 开关一次门或拆一次船，买过的引擎升级就回到 1.0。
            state.setEngineMultiplier(previous.engineMultiplier());
            // 航行控制（油门、功率、自动驾驶）同样属于旧实例，重扫不能重置。
            state.inheritControlFrom(previous);
            state.hullDamage().retain(pos -> ModShipBlocks.isRepairableHull(level.getBlockState(pos)));
            // 切掉外壁舱口后空腔 interior 会变空：先把历史确认过的舱内格带过来，
            // 再建水场/搬水，否则逐格场会把整间舱当成船外空气。
            state.inheritInteriorFrom(previous);
            // 开合门也会重扫：水量必须按格子搬过来，否则一关门水就全跑到漏水侧。
            state.inheritWaterFrom(previous);
        } else if (pendingDamage != null) {
            // 世界重开后的第一次重扫：把区块 NBT 里存下来的耐久接回来，
            // 否则 10%~90% 的部分损伤会全部凭空满血。
            state.hullDamage().copyFrom(pendingDamage);
            state.setHullHealthMultiplier(pendingMultiplier != null ? pendingMultiplier : 1.0F);
            state.setEngineMultiplier(pendingEngineMultiplier != null ? pendingEngineMultiplier : 1.0F);
            state.hullDamage().retain(pos -> ModShipBlocks.isRepairableHull(level.getBlockState(pos)));
        }
        if (previous == null) {
            // 世界重开后第一次重扫没有 previous：历史舱内格从 NBT 恢复。
            // 即使没有耐久记录（比如只是舱里有水/压载），也要恢复。
            state.restoreKnownInterior(pendingKnownInterior);
        }
        pendingDamage = null;
        pendingMultiplier = null;
        pendingEngineMultiplier = null;
        pendingKnownInterior = null;
        // 世界重开后的第一次重扫：把 NBT 里的逐格水位注回新场。
        // 有 previous 时（开关门/破洞重扫）水已经按格继承，不能再拿旧存档覆盖。
        if (previous == null && pendingWater != null) {
            state.simulation().seedWaterByCell(pendingWater, geometry);
            if (pendingBallastPrimed != null && pendingBallastPrimed) {
                state.simulation().restoreBallastState(true,
                        pendingBallastNeutral == null ? 0.5D : pendingBallastNeutral,
                        pendingBallastMax == null ? 1.0D : pendingBallastMax);
            }
        }
        pendingWater = null;
        pendingBallastPrimed = null;
        pendingBallastNeutral = null;
        pendingBallastMax = null;
        // breached 方块仍然是 ship block（hull 集合里有它），但不再实心；
        // 重新加载后耐久表是空的，必须按 blockstate 补回 0%，否则焊不回去。
        List<BlockPos> breached = new ArrayList<>();
        for (BlockPos hullPos : geometry.hull()) {
            if (HullBlock.isBreached(level.getBlockState(hullPos))) {
                state.hullDamage().setHealth(hullPos, 0.0F);
                breached.add(hullPos);
            }
        }
        // 旧破口要带过来：新扫描的 hull 已经不包含它们，只靠 broken 会丢掉之前的洞。
        if (previous != null) {
            List<BlockPos> oldBreaches = new ArrayList<>(previous.breaches().size());
            for (ShipState.Breach breach : previous.breaches()) {
                oldBreaches.add(breach.pos());
            }
            state.addBreaches(oldBreaches);
        }
        state.addBreaches(broken);
        state.addBreaches(breached);
        // 洞越多进水越快：被删掉的格 + 0% breached 格。
        state.simulation().setBreachSize(Math.max(1, broken.size() + breached.size()));
        // 重扫可能把“已经被别的东西弄没的方块”从耐久表里清掉；必须发一次，
        // 否则客户端会在空气位置继续画旧血条。
        setChanged();
        sendHullDamage(level, true);
        return state;
    }

    @Nullable
    public ShipState state() {
        return state;
    }

    // ------------------------------------------------------------------ 持久化

    /**
     * 存档相关状态的粗签名：逐格水量 + 压载标定。
     *
     * <p>只用来判断“这 40 tick 里需不需要标脏”，不做精确比较：水量按 0.5 单位、
     * 标定按 1% 取整。</p>
     */
    private long persistenceSignature() {
        if (state == null) {
            return 0L;
        }
        long signature = Math.round(state.simulation().waterTotal() * 2.0D);
        signature = signature * 31L + (state.simulation().ballastPrimed() ? 1L : 0L);
        signature = signature * 31L + Math.round(state.simulation().ballastNeutral() * 100.0D);
        signature = signature * 31L + Math.round(state.simulation().ballastMaxPercent() * 100.0D);
        return signature;
    }

    /** 方块船的耐久随区块存档：世界重开后 partial damage 不再清零。 */
    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (state != null) {
            tag.put("BarotraumaHullDamage", state.hullDamage().saveNbt());
            tag.putFloat("BarotraumaHullMultiplier", state.hullHealthMultiplier());
            tag.putFloat("BarotraumaEngineMultiplier", state.engineMultiplier());
            tag.putLongArray("BarotraumaKnownInterior", state.knownInteriorArray());
            // 水位也存档：逐格场不再依赖世界里的真实水方块，重进世界不能把进水清空。
            tag.put("BarotraumaWater", state.simulation().saveWaterNbt());
            tag.putBoolean("BarotraumaBallastPrimed", state.simulation().ballastPrimed());
            tag.putFloat("BarotraumaBallastNeutral", (float) state.simulation().ballastNeutral());
            tag.putFloat("BarotraumaBallastMax", (float) state.simulation().ballastMaxPercent());
        } else if (pendingWater != null) {
            // 首次重扫之前就被写盘：把 load 读进来的待恢复水量/压载标定原样写回，
            // 否则这一轮存档之后这些值就永久丢了。
            net.minecraft.nbt.ListTag water = new net.minecraft.nbt.ListTag();
            for (java.util.Map.Entry<BlockPos, Double> entry : pendingWater.entrySet()) {
                double units = entry.getValue() == null ? 0.0D : entry.getValue();
                if (units <= 0.005D) {
                    continue;
                }
                CompoundTag item = new CompoundTag();
                item.putLong("Pos", entry.getKey().asLong());
                item.putFloat("Units", (float) Math.min(
                        com.opamb.barotrauma.ship.water.ShipFluidField.MAX_CELL_WATER, units));
                water.add(item);
            }
            tag.put("BarotraumaWater", water);
            if (pendingBallastPrimed != null) {
                tag.putBoolean("BarotraumaBallastPrimed", pendingBallastPrimed);
            }
            if (pendingBallastNeutral != null) {
                tag.putFloat("BarotraumaBallastNeutral", pendingBallastNeutral);
            }
            if (pendingBallastMax != null) {
                tag.putFloat("BarotraumaBallastMax", pendingBallastMax);
            }
        }
        condition.save(tag, "Condition");
        if (boundBox != null) {
            tag.putLong("PowerBox", boundBox.asLong());
        }
        saveScanBounds(tag, worldPosition, scanBounds);
        if (isBeaconSonar()) {
            tag.putDouble("BeaconSonarKw", beaconSonarKw);
            tag.putBoolean("BeaconSonarActive",
                    sonarCycle.mode() != com.opamb.barotrauma.sonar.SonarScan.Mode.PASSIVE);
        }
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("BarotraumaHullDamage", Tag.TAG_LIST)) {
            HullDamage restored = new HullDamage();
            restored.loadNbt(tag.getList("BarotraumaHullDamage", Tag.TAG_COMPOUND));
            pendingDamage = restored;
        }
        pendingMultiplier = tag.contains("BarotraumaHullMultiplier")
                ? tag.getFloat("BarotraumaHullMultiplier") : null;
        pendingEngineMultiplier = tag.contains("BarotraumaEngineMultiplier")
                ? tag.getFloat("BarotraumaEngineMultiplier") : null;
        pendingKnownInterior = tag.contains("BarotraumaKnownInterior", Tag.TAG_LONG_ARRAY)
                ? tag.getLongArray("BarotraumaKnownInterior") : null;
        pendingWater = tag.contains("BarotraumaWater", Tag.TAG_LIST)
                ? com.opamb.barotrauma.ship.ShipSimulation.readWaterNbt(
                        tag.getList("BarotraumaWater", Tag.TAG_COMPOUND)) : null;
        pendingBallastPrimed = tag.contains("BarotraumaBallastPrimed")
                ? tag.getBoolean("BarotraumaBallastPrimed") : null;
        pendingBallastNeutral = tag.contains("BarotraumaBallastNeutral")
                ? tag.getFloat("BarotraumaBallastNeutral") : null;
        pendingBallastMax = tag.contains("BarotraumaBallastMax")
                ? tag.getFloat("BarotraumaBallastMax") : null;
        condition.load(tag, "Condition");
        boundBox = tag.contains("PowerBox") ? BlockPos.of(tag.getLong("PowerBox")) : null;
        scanBounds = loadScanBounds(tag, worldPosition);
        beaconSonarKw = tag.getDouble("BeaconSonarKw");
        if (isBeaconSonar()) {
            sonarCycle.configure(tag.getBoolean("BeaconSonarActive")
                            ? com.opamb.barotrauma.sonar.SonarScan.Mode.ACTIVE
                            : com.opamb.barotrauma.sonar.SonarScan.Mode.PASSIVE,
                    sonarCycle.range(), sonarCycle.direction());
        }
    }
}
