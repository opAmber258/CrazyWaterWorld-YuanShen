package com.opamb.barotrauma.registry;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.block.BulkheadDoorBlock;
import com.opamb.barotrauma.block.HatchBlock;
import com.opamb.barotrauma.block.CementWallBlock;
import com.opamb.barotrauma.block.HullBlock;
import com.opamb.barotrauma.block.NavigationTerminalBlock;
import com.opamb.barotrauma.block.PumpProxyBlock;
import com.opamb.barotrauma.block.SonarBlock;
import com.opamb.barotrauma.block.SonarProxyBlock;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 潜艇方块注册表：船体 + 声纳台（船脑）。
 *
 * <p>2026-11-02 按用户要求清理：五台机器（反应堆 / 制氧机 / 引擎 / 压载舱 / 水泵）
 * 和舱门 / 舱口全部删除——它们除了"被模拟计数"之外没有任何实现，放在船上纯属装饰。
 * 现在船上只有船壳、舷窗和声纳台；开船靠 VS2 物理刚体。</p>
 */
public final class ModShipBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, BarotraumaMod.MOD_ID);

    // ---- 船体 ----
    public static final RegistryObject<Block> HULL_GLASS = BLOCKS.register("hull_glass",
            () -> new HullBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(0.3F)
                    .sound(SoundType.GLASS)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos) -> !HullBlock.isBreached(state))
                    .isSuffocating((state, level, pos) -> !HullBlock.isBreached(state))));

    /**
     * 测试用透明船壳（调试专用）。
     *
     * <p>改物理船的时候看不见船里面，只能靠 `/barotrauma ship vs status` 猜。
     * 这块方块就是"玻璃装甲板"：和装甲板一样算船体、能被 VS2 收进刚体，
     * 但渲染成全透明，站在船里也能直接看到船壳和方块边界。
     * 初始潜艇的船壳用它造，方便肉眼验证"船和声纳是不是一体的"。</p>
     */
    public static final RegistryObject<Block> TEST_HULL = BLOCKS.register("test_hull",
            () -> new HullBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(2.0F)
                    .sound(SoundType.GLASS)
                    .noOcclusion()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 声纳：带 3D 全息投影的方块实体。**同时兼任船核心**（见 SonarBlockEntity）。 */
    public static final RegistryObject<SonarBlock> SONAR = BLOCKS.register("sonar",
            () -> new SonarBlock(machine()));

    /**
     * 导航终端：按三格宽 Blockbench 资产实现的新驾驶台（3×3×1 多方块）。
     *
     * <p>和声纳台一样自带 3D 点云全息，方块实体继承船核心；旧 {@code sonar}
     * 方块保留不动，给旧存档和儒艮号模板用。</p>
     */
    public static final RegistryObject<NavigationTerminalBlock> NAVIGATION_TERMINAL =
            BLOCKS.register("navigation_terminal", () -> new NavigationTerminalBlock(
                    BlockBehaviour.Properties.of()
                            .mapColor(MapColor.COLOR_GRAY)
                            .strength(12.0F, 600.0F)
                            .sound(SoundType.METAL)
                            .requiresCorrectToolForDrops()
                            .noOcclusion()
                            .isViewBlocking((state, level, pos) -> false)
                            .isSuffocating((state, level, pos) -> false)));

    /**
     * 物理船声纳的交互锚点（不可见 / 不碰撞 / 不可破坏）。
     *
     * <p>VS2 2.4.11 船上不能右键方块，而声纳又必须能点开。装配后把这块方块放在
     * 声纳原来的位置（跟着船整格移动），右键它直接打开声纳界面。不属于船体方块，
     * 不会被船体扫描或二次装配收走。</p>
     */
    public static final RegistryObject<Block> SONAR_PROXY = BLOCKS.register("sonar_proxy",
            () -> new SonarProxyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .noCollission()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 物理船排水泵的交互锚点；泵方块被 VS2 收走后靠它打开泵菜单。 */
    public static final RegistryObject<Block> PUMP_PROXY = BLOCKS.register("pump_proxy",
            () -> new PumpProxyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .noCollission()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 物理船反应堆的交互锚点；18 格机器被 VS2 收走后靠它打开反应堆面板。 */
    public static final RegistryObject<Block> REACTOR_PROXY = BLOCKS.register("reactor_proxy",
            () -> new com.opamb.barotrauma.block.ReactorProxyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .noCollission()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 物理船引擎的交互锚点；3×2×3 机器被 VS2 收走后靠它打开只读引擎面板。 */
    public static final RegistryObject<Block> ENGINE_PROXY = BLOCKS.register("engine_proxy",
            () -> new com.opamb.barotrauma.block.EngineProxyBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.NONE)
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .noOcclusion()
                    .noCollission()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    public static final RegistryObject<Block> STATION_PLATING = BLOCKS.register("station_plating",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(40.0F, 2400.0F)
                    .sound(SoundType.NETHERITE_BLOCK)
                    .requiresCorrectToolForDrops()));

    /** 横向舱口：地板/天花板上的双滑板舱门，右键开合。 */
    public static final RegistryObject<Block> HATCH = BLOCKS.register("hatch",
            () -> new HatchBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(8.0F, 400.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    // 舱口只是 1px 盖板，不是实心方块：镜头可以合法地站在舱口格里，
                    // 不能触发“人在方块内”的整屏贴图叠层（关着时看起来像糊了一脸黑）。
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 带梯舱口：舱口 + 铁梯做进同一个方块；梯子常驻，不受开合状态影响。 */
    public static final RegistryObject<Block> HATCH_LADDER = BLOCKS.register("hatch_ladder",
            () -> new com.opamb.barotrauma.block.HatchLadderBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(8.0F, 400.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    /** 竖向舱壁门：墙上的双滑板金属门，右键开合。 */
    public static final RegistryObject<Block> BULKHEAD_DOOR = BLOCKS.register("bulkhead_door",
            () -> new BulkheadDoorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(10.0F, 600.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    // 同样是贴面薄板，镜头和门板同格时不叠整屏贴图。
                    .isViewBlocking((state, level, pos) -> false)
                    .isSuffocating((state, level, pos) -> false)));

    private ModShipBlocks() {
    }

    /** 机器类型，用于船体扫描统计（声纳台/导航终端都算声纳）。 */
    public enum Machine {
        NONE, SONAR
    }

    public static Machine machineOf(BlockState state) {
        Block block = state.getBlock();
        if (block == SONAR.get()) {
            return Machine.SONAR;
        }
        // 导航终端是 9 段多方块：只有主方块（下排中列）算一台声纳。
        // 按段计数会把功耗需求放大 9 倍（ShipCoreBlockEntity.rescan 逐格统计）。
        if (block == NAVIGATION_TERMINAL.get()
                && state.getValue(NavigationTerminalBlock.PART)
                == com.opamb.barotrauma.block.NavigationTerminalLayout.Part.LOWER_MIDDLE) {
            return Machine.SONAR;
        }
        return Machine.NONE;
    }

    /** 对"分舱"而言是否算墙：breached 的船壳是洞，必须让扫描把它当空气。 */
    public static boolean isSolidForShip(BlockState state) {
        if (state.getBlock() instanceof HullBlock && HullBlock.isBreached(state)) {
            return false;
        }
        // 铁梯是 2px 薄板，水/空气都应该能绕过去。如果把它当墙，立在舱口正下方
        // 的那一列梯子会把中间那块舱口格从主舱室里隔出来（单格"舱室"，客户端
        // 会多画一个水面盒；用户实测的对接舱口异常就来自这里）。
        if (state.getBlock() == ModBlocks.IRON_LADDER.get()) {
            return false;
        }
        // 小型泵是贴在甲板上的小设备（碰撞只有 12px 高），分舱/进水时不该占整格：
        // 让它算可进水格，水位才能漫过泵体（用户实测泵格永远不淹）。
        if (state.getBlock() == ModBlocks.SMALL_PUMP.get()) {
            return false;
        }
        // 灯具是舱顶薄板（无碰撞），不能把舱室隔开，也不能挡水。
        if (state.getBlock() instanceof com.opamb.barotrauma.block.LightBlock) {
            return false;
        }
        // 手电筒的隐形光源只是临时放的一格空气灯，不能隔舱/挡水。
        if (state.getBlock() instanceof com.opamb.barotrauma.block.FlashlightLightBlock) {
            return false;
        }
        // 接线盒是墙挂小盒（0.625×1×0.55），不该占满整格挡水/分舱。
        if (state.getBlock() == ModBlocks.JUNCTION_BOX.get()) {
            return false;
        }
        // 电池也是墙挂小盒（0.625×0.97×0.375），同样不占整格。
        if (state.getBlock() == ModBlocks.BATTERY.get()) {
            return false;
        }
        // 超级电容器同样是墙挂设备（1.5×1.4×0.81），不能隔舱。
        if (state.getBlock() == ModBlocks.SUPERCAPACITOR.get()
                || state.getBlock() == ModBlocks.COILGUN.get()
                || state.getBlock() == ModBlocks.COILGUN_LOADER.get()
                || state.getBlock() == ModBlocks.PERISCOPE.get()
                || state.getBlock() == ModBlocks.PERISCOPE_STAND.get()) {
            return false;
        }
        // 通风口是墙挂小设备（临时单格占位）：如果算整格墙，分舱扫描会跳过
        // 它所在的格，bodyOf(通风口) 永远是 -1，通风口就永远不工作。
        if (state.getBlock() == ModBlocks.VENT.get()) {
            return false;
        }
        // 门/舱口永远算"水密"：门板只有 1px 厚，但按格子算隔断。开着的门不靠
        // 洪水填充连通两侧（那样一开门水就瞬间均摊），而是由 ShipGeometry.DoorLink
        // 按限速流量慢慢补平。
        return !state.isAir() && state.getFluidState().isEmpty();
    }

    /** 是不是门/舱口格：算舱内（能站人、算干燥区），但水不能穿过去。 */
    public static boolean isDoorway(BlockState state) {
        return state.getBlock() instanceof HatchBlock
                || state.getBlock() instanceof BulkheadDoorBlock
                // 排水口 = 原版 duct block：地板上的通水格栅，水可以穿过去
                || state.getBlock() == ModBlocks.DRAIN_OUTLET.get();
    }

    public static Direction.Axis doorwayAxis(BlockState state) {
        return state.getBlock() instanceof BulkheadDoorBlock
                ? state.getValue(BulkheadDoorBlock.FACING).getAxis() : Direction.Axis.Y;
    }

    /** 门格当前是不是开着（只有开着的门才有两侧水流）。 */
    public static boolean isOpenDoorway(BlockState state) {
        if (state.getBlock() instanceof HatchBlock) {
            return state.getValue(HatchBlock.OPEN);
        }
        if (state.getBlock() instanceof BulkheadDoorBlock) {
            return state.getValue(BulkheadDoorBlock.OPEN);
        }
        // 排水口（duct block）是常开格栅，没有开关状态
        return state.getBlock() == ModBlocks.DRAIN_OUTLET.get();
    }

    /** 纯设备格：单独放在房间里时不能当作"船体连通块"的起点。 */
    public static boolean isEquipment(BlockState state) {
        // 舱内独立设备/家具（接线盒、各种泵、电池、加工台、解构仪、反应堆、
        // 引擎、声纳、导航台、柜子）：单独成块且离核心更近时，不能抢走真正的
        // 船壳连通块；它们仍在船壳包围盒内时记进 equipment。
        Block block = state.getBlock();
        return block == ModBlocks.JUNCTION_BOX.get()
                || block == ModBlocks.SMALL_PUMP.get()
                || block == ModBlocks.DRAIN_PUMP.get()
                || block == ModBlocks.BALLAST_PUMP.get()
                || block == ModBlocks.BATTERY.get()
                || block == ModBlocks.SUPERCAPACITOR.get()
                || block == ModBlocks.COILGUN.get()
                || block == ModBlocks.COILGUN_LOADER.get()
                || block == ModBlocks.TURRET.get()
                || block == ModBlocks.FREE_AIM_TURRET.get()
                || block == ModBlocks.TRACKING_TURRET.get()
                || block == ModBlocks.TURRET_STATION.get()
                || block == ModBlocks.TRAINING_DUMMY_STATION.get()
                || block == ModBlocks.ADVANCED_TRAINING_DUMMY_STATION.get()
                || block == ModBlocks.BALLOON_DUMMY_STATION.get()
                || block == ModBlocks.ADVANCED_BALLOON_DUMMY_STATION.get()
                || block == ModBlocks.MISSION_TERMINAL.get()
                || block == ModBlocks.CPU_6700X3D.get()
                || block == ModBlocks.PERISCOPE.get()
                || block == ModBlocks.PERISCOPE_STAND.get()
                || block == ModBlocks.FABRICATOR.get()
                || block == ModBlocks.DECONSTRUCTOR.get()
                || block == ModBlocks.OXYGEN_GENERATOR.get()
                || block == ModBlocks.VENT.get()
                || block instanceof com.opamb.barotrauma.block.LightBlock
                || block == ModBlocks.REACTOR.get()
                || block == ModBlocks.ENGINE.get()
                || block == SONAR.get()
                || block == NAVIGATION_TERMINAL.get()
                || block == ModBlocks.MEDIUM_STEEL_CABINET.get()
                || block == ModBlocks.MEDIUM_WINDOWED_STEEL_CABINET.get()
                || block == ModBlocks.CRATE_SHELF.get()
                || block == ModBlocks.DIVING_SUIT_LOCKER.get()
                || block == ModBlocks.OXYGEN_TANK_SHELF.get()
                || block == ModBlocks.DIVING_SUIT_STATION.get();
    }

    /** 判定一个方块是否属于"船体结构"（用于识别船的范围）。核心不算，站体也不算。 */
    public static boolean isShipBlock(BlockState state) {
        Block block = state.getBlock();
        return block == HULL_GLASS.get()
                || block == TEST_HULL.get()
                || block == SONAR.get()
                || block == NAVIGATION_TERMINAL.get()
                || block == STATION_PLATING.get()
                || block == ModBlocks.SUBMARINE_PLATING.get()
                // 两面潜渊症风格装饰墙视为舱壁（用户要求 2026-11-28）：不收进
                // isShipBlock 的话装配/范围识别会把它们留在原地，耐久系统也够不到。
                || block == ModBlocks.DARK_GREEN_MOSAIC_TILE_WALL.get()
                || block == ModBlocks.SQUARE_WHITE_PANEL_WALL.get()
                || block instanceof CementWallBlock
                // 排水泵是船上设备：必须被扫描当作船体方块收进刚体，否则装船后泵会
                // 留在世界原地不跟船走（用户实测"水泵不会受到物理效果影响"）。
                || block == ModBlocks.DRAIN_PUMP.get()
                || block == ModBlocks.SMALL_PUMP.get()
                || block == ModBlocks.BALLAST_PUMP.get()
                || block == ModBlocks.REACTOR.get()
                || block == ModBlocks.ENGINE.get()
                || block == ModBlocks.JUNCTION_BOX.get()
                || block == ModBlocks.BATTERY.get()
                || block == ModBlocks.SUPERCAPACITOR.get()
                || block == ModBlocks.COILGUN.get()
                || block == ModBlocks.COILGUN_LOADER.get()
                || block == ModBlocks.TURRET.get()
                || block == ModBlocks.FREE_AIM_TURRET.get()
                || block == ModBlocks.TRACKING_TURRET.get()
                || block == ModBlocks.TURRET_STATION.get()
                || block == ModBlocks.TRAINING_DUMMY_STATION.get()
                || block == ModBlocks.ADVANCED_TRAINING_DUMMY_STATION.get()
                || block == ModBlocks.BALLOON_DUMMY_STATION.get()
                || block == ModBlocks.ADVANCED_BALLOON_DUMMY_STATION.get()
                || block == ModBlocks.MISSION_TERMINAL.get()
                || block == ModBlocks.CPU_6700X3D.get()
                || block == ModBlocks.PERISCOPE.get()
                || block == ModBlocks.PERISCOPE_STAND.get()
                || block == ModBlocks.FABRICATOR.get()
                || block == ModBlocks.DECONSTRUCTOR.get()
                || block == ModBlocks.OXYGEN_GENERATOR.get()
                || block == ModBlocks.VENT.get()
                || block instanceof com.opamb.barotrauma.block.LightBlock
                // 容器家具也要跟船走，否则装配后钢柜/货架留在码头原地。
                || block == ModBlocks.MEDIUM_STEEL_CABINET.get()
                || block == ModBlocks.MEDIUM_WINDOWED_STEEL_CABINET.get()
                || block == ModBlocks.CRATE_SHELF.get()
                || block == ModBlocks.DIVING_SUIT_LOCKER.get()
                || block == ModBlocks.OXYGEN_TANK_SHELF.get()
                || block == ModBlocks.DIVING_SUIT_STATION.get()
                || block == ModBlocks.DRAIN_OUTLET.get()
                || block == HATCH.get()
                || block == HATCH_LADDER.get()
                // 铁梯是船内结构：不收集的话装配时会留在原地，副本里的船就没有梯子。
                || block == ModBlocks.IRON_LADDER.get()
                || block == BULKHEAD_DOOR.get()
                // 床与常用原版船舱结构/内饰件：支持在造船厂建造并随船装配下水。
                || block instanceof net.minecraft.world.level.block.BedBlock
                || block instanceof net.minecraft.world.level.block.StairBlock
                || block instanceof net.minecraft.world.level.block.SlabBlock
                || block instanceof net.minecraft.world.level.block.SignBlock
                || block == net.minecraft.world.level.block.Blocks.IRON_BARS
                || block == net.minecraft.world.level.block.Blocks.IRON_TRAPDOOR
                || block == net.minecraft.world.level.block.Blocks.CHAIN
                || block == net.minecraft.world.level.block.Blocks.BARREL
                || block == net.minecraft.world.level.block.Blocks.CHEST
                || block == net.minecraft.world.level.block.Blocks.REDSTONE_LAMP
                || block == net.minecraft.world.level.block.Blocks.LEVER
                || block == net.minecraft.world.level.block.Blocks.STONE_BUTTON;
    }

    /**
     * 可受损船壳的基础最大血量（原版：外壳 200 / 舷窗 100）。
     *
     * <p>声纳是船脑，不参与船壳耐久；装饰墙（暗绿马赛克瓷砖墙 / 四方白皮墙）
     * 按 2026-11-28 用户要求视为舱壁，与外壳（潜艇装甲板）同值。
     * T1/T2/T3 本身不改变这个值，只限制“船体加固”升级等级（每级 +20%）。</p>
     */
    public static float maxHealth(BlockState state) {
        if (state.is(HULL_GLASS.get())) {
            return com.opamb.barotrauma.ship.HullDamage.GLASS_MAX_HEALTH;
        }
        if (state.is(TEST_HULL.get())) {
            return com.opamb.barotrauma.ship.HullDamage.TEST_HULL_MAX_HEALTH;
        }
        if (state.is(ModBlocks.SUBMARINE_PLATING.get())) {
            return com.opamb.barotrauma.ship.HullDamage.PLATING_MAX_HEALTH;
        }
        // 装饰墙 = 舱壁：与潜艇装甲板同耐久（否则 maxHealth 返回 0，
        // 伤害/修复系统会直接跳过它们，表现成普通原版方块——用户实测问题）。
        if (state.is(ModBlocks.DARK_GREEN_MOSAIC_TILE_WALL.get())) {
            return com.opamb.barotrauma.ship.HullDamage.PLATING_MAX_HEALTH;
        }
        if (state.is(ModBlocks.SQUARE_WHITE_PANEL_WALL.get())) {
            return com.opamb.barotrauma.ship.HullDamage.PLATING_MAX_HEALTH;
        }
        if (state.getBlock() instanceof CementWallBlock) {
            return com.opamb.barotrauma.ship.HullDamage.PLATING_MAX_HEALTH;
        }
        return 0.0F;
    }

    /** 能不能被砸、被焊：声纳和普通方块都不行。 */
    public static boolean isRepairableHull(BlockState state) {
        return maxHealth(state) > 0.0F;
    }

    /**
     * 划分“船壳以内 / 船外空气”时算不算壳体。
     *
     * <p>除了可修理船壳和门/舱口，<b>引擎也算</b>：3×2×3 的引擎后两排本身就是
     * 船尾船壳，如果只把船壳板当墙，外海会从引擎格“穿”进引擎舱，把这间舱
     * 标成船外空气（进水比例/破口方向都会跟着错）。</p>
     */
    public static boolean sealsHull(BlockState state) {
        return isRepairableHull(state)
                || isDoorway(state)
                || state.is(ModBlocks.ENGINE.get());
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(20.0F, 600.0F)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties machine() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(10.0F, 300.0F)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops()
                .noOcclusion();
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
