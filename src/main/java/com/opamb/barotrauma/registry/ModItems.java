package com.opamb.barotrauma.registry;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.item.BrightnessDebuggerItem;
import com.opamb.barotrauma.item.CthulhuTriggerItem;
import com.opamb.barotrauma.item.DivingKnifeItem;
import com.opamb.barotrauma.item.DivingSuitItem;
import com.opamb.barotrauma.item.GlassDivingSuitItem;
import com.opamb.barotrauma.item.GuitarItem;
import com.opamb.barotrauma.item.InstrumentItem;
import com.opamb.barotrauma.item.MedicalDebuggerItem;
import com.opamb.barotrauma.item.OxygenTankItem;
import com.opamb.barotrauma.item.PsychosisEditorItem;
import com.opamb.barotrauma.item.TurretBinderItem;
import com.opamb.barotrauma.item.WeldingToolItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 物品注册表。
 */
public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, BarotraumaMod.MOD_ID);

    public static final RegistryObject<Item> SWIM_BLADDER = ITEMS.register("swim_bladder",
            () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> ALIEN_BLOOD = ITEMS.register("alien_blood",
            () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> HAMMERHEAD_RIBS = ITEMS.register("hammerhead_ribs",
            () -> new Item(new Item.Properties()));

    /** 氧气瓶：耐久即氧气量，右键补满氧气。 */
    public static final RegistryObject<Item> OXYGEN_TANK = ITEMS.register("oxygen_tank",
            () -> new OxygenTankItem(new Item.Properties().stacksTo(1).durability(300)));

    /** 潜水刀：铁剑档位的近战武器。 */
    public static final RegistryObject<Item> DIVING_KNIFE = ITEMS.register("diving_knife",
            () -> new DivingKnifeItem(Tiers.IRON, 2, -2.2F, new Item.Properties()));

    /** 焊接工具：右键持续修船壳；燃料来自子格里的焊接油箱。 */
    public static final RegistryObject<Item> WELDING_TOOL = ITEMS.register("welding_tool",
            () -> new WeldingToolItem(new Item.Properties().stacksTo(1)));

    /** 焊接油箱：焊接工具的燃料，耐久 200（原作 weldingfueltank 同款）。 */
    public static final RegistryObject<Item> WELDING_FUEL_TANK = ITEMS.register("welding_fuel_tank",
            () -> new Item(new Item.Properties().stacksTo(1).durability(200)));

    /** 螺丝刀：电气维修/打开接线盒面板（原作 screwdriver）。 */
    public static final RegistryObject<Item> SCREWDRIVER = ITEMS.register("screwdriver",
            () -> new Item(new Item.Properties().stacksTo(1)));

    /** 扳手：机械维修，潜行右键拆装设备。 */
    public static final RegistryObject<Item> WRENCH = ITEMS.register("wrench",
            () -> new com.opamb.barotrauma.item.WrenchItem(new Item.Properties().stacksTo(1)));

    /** 耐久调节器：调试工具，右键设备把耐久推到下一个档位（验收修理窗口用）。 */
    public static final RegistryObject<Item> CONDITION_TOOL = ITEMS.register("condition_tool",
            () -> new com.opamb.barotrauma.item.ConditionToolItem(
                    new Item.Properties().stacksTo(1)));

    /** 电池 cell：耐久就是电量，放进电池台面的三个槽充电（原作 batterycell）。 */
    public static final RegistryObject<Item> BATTERY_CELL = ITEMS.register("battery_cell",
            () -> new com.opamb.barotrauma.item.BatteryCellItem(
                    new Item.Properties().stacksTo(8).durability(100)));

    public static final RegistryObject<Item> FULGURIUM_BATTERY_CELL = ITEMS.register("fulgurium_battery_cell",
            () -> new com.opamb.barotrauma.item.BatteryCellItem(new Item.Properties().durability(200)));

    /** 手电筒拿在手上或戴在头部时照明。 */
    public static final RegistryObject<Item> FLASHLIGHT = ITEMS.register("flashlight",
            () -> new com.opamb.barotrauma.item.FlashlightItem(
                    new Item.Properties().stacksTo(1)));

    /**
     * 等离子切割机：切矿脉、切船壳/舱门；燃料同样来自子格里的焊接油箱
     * （原作 plasmacutter 也是 RepairTool，负修复会打坏结构）。
     */
    public static final RegistryObject<Item> PLASMA_CUTTER = ITEMS.register("plasma_cutter",
            () -> new com.opamb.barotrauma.item.PlasmaCutterItem(
                    new Item.Properties().stacksTo(1)));

    /** 岩壁矿脉方块物品（采矿任务用；创造模式里可以摆）。 */
    public static final RegistryObject<Item> QUARTZ_VEIN =
            blockItem("quartz_vein", ModBlocks.QUARTZ_VEIN);
    public static final RegistryObject<Item> PYROMORPHITE_VEIN =
            blockItem("pyromorphite_vein", ModBlocks.PYROMORPHITE_VEIN);
    public static final RegistryObject<Item> URANIUM_VEIN =
            blockItem("uranium_vein", ModBlocks.URANIUM_VEIN);

    /** 潜艇装甲板的方块物品。 */
    public static final RegistryObject<Item> SUBMARINE_PLATING =
            blockItem("submarine_plating", ModBlocks.SUBMARINE_PLATING);

    /** 暗绿马赛克瓷砖墙：装饰方块物品，进原版"建筑方块"页签。 */
    public static final RegistryObject<Item> DARK_GREEN_MOSAIC_TILE_WALL =
            blockItem("dark_green_mosaic_tile_wall", ModBlocks.DARK_GREEN_MOSAIC_TILE_WALL);

    /** 四方白皮墙：装饰方块物品，进原版"建筑方块"页签。 */
    public static final RegistryObject<Item> SQUARE_WHITE_PANEL_WALL =
            blockItem("square_white_panel_wall", ModBlocks.SQUARE_WHITE_PANEL_WALL);

    /** 平滑水泥墙：装饰方块物品，进模组"潜渊症"页签。 */
    public static final RegistryObject<Item> WHITE_SMOOTH_CEMENT_WALL =
            blockItem("smooth_cement_wall", ModBlocks.WHITE_SMOOTH_CEMENT_WALL);
    public static final RegistryObject<Item> GRAY_SMOOTH_CEMENT_WALL =
            blockItem("gray_smooth_cement_wall", ModBlocks.GRAY_SMOOTH_CEMENT_WALL);
    public static final RegistryObject<Item> CEMENT_WALL =
            blockItem("cement_wall", ModBlocks.CEMENT_WALL);
    public static final RegistryObject<Item> WHITE_CEMENT_WALL =
            blockItem("white_cement_wall", ModBlocks.WHITE_CEMENT_WALL);

    // ---- M3 潜艇方块 ----
    public static final RegistryObject<Item> HULL_GLASS = blockItem("hull_glass", ModShipBlocks.HULL_GLASS);
    /** 测试用透明船壳（调试专用）。 */
    public static final RegistryObject<Item> TEST_HULL = blockItem("test_hull", ModShipBlocks.TEST_HULL);
    public static final RegistryObject<Item> SONAR = blockItem("sonar", ModShipBlocks.SONAR);
    /** 导航终端：3×3×1 多方块驾驶台，右键打开声纳界面。 */
    public static final RegistryObject<Item> NAVIGATION_TERMINAL =
            blockItem("navigation_terminal", ModShipBlocks.NAVIGATION_TERMINAL);
    public static final RegistryObject<Item> STATION_PLATING = blockItem("station_plating", ModShipBlocks.STATION_PLATING);
    public static final RegistryObject<Item> HATCH = blockItem("hatch", ModShipBlocks.HATCH);
    /** 带梯舱口：舱口 + 铁梯做进同一个方块，梯子不随开合消失。 */
    public static final RegistryObject<Item> HATCH_LADDER = blockItem("hatch_ladder", ModShipBlocks.HATCH_LADDER);
    public static final RegistryObject<Item> BULKHEAD_DOOR =
            blockItem("bulkhead_door", ModShipBlocks.BULKHEAD_DOOR);

    /** 排水泵方块物品。 */
    public static final RegistryObject<Item> DRAIN_PUMP = blockItem("drain_pump", ModBlocks.DRAIN_PUMP);

    public static final RegistryObject<Item> SMALL_PUMP = blockItem("small_pump", ModBlocks.SMALL_PUMP);

    /** 压载泵方块物品（六格多块，放的时候自动铺满 3×2×1）。 */
    public static final RegistryObject<Item> BALLAST_PUMP = blockItem("ballast_pump", ModBlocks.BALLAST_PUMP);

    /** 反应堆方块物品（18 格多块，放的时候自动铺满 3×3×2）。 */
    public static final RegistryObject<Item> REACTOR = blockItem("reactor", ModBlocks.REACTOR);

    /** 引擎方块物品（18 格多块，放的时候自动铺满 3×2×3）。 */
    public static final RegistryObject<Item> ENGINE = blockItem("engine", ModBlocks.ENGINE);

    /** 接线盒方块物品。 */
    public static final RegistryObject<Item> JUNCTION_BOX = blockItem("junction_box", ModBlocks.JUNCTION_BOX);

    /** 电池（设备）方块物品。 */
    public static final RegistryObject<Item> BATTERY = blockItem("battery", ModBlocks.BATTERY);

    /** 超级电容器方块物品。 */
    public static final RegistryObject<Item> SUPERCAPACITOR =
            blockItem("supercapacitor", ModBlocks.SUPERCAPACITOR);

    /** 潜望镜方块物品。 */
    public static final RegistryObject<Item> PERISCOPE =
            blockItem("periscope", ModBlocks.PERISCOPE);

    /** 潜望镜底座方块物品。 */
    public static final RegistryObject<Item> PERISCOPE_STAND =
            blockItem("periscope_stand", ModBlocks.PERISCOPE_STAND);

    /** 加工台方块物品（3×3×2 多块）。 */
    public static final RegistryObject<Item> FABRICATOR = blockItem("fabricator", ModBlocks.FABRICATOR);

    /** 解构仪方块物品（2×3×2 多块）。 */
    public static final RegistryObject<Item> DECONSTRUCTOR =
            blockItem("deconstructor", ModBlocks.DECONSTRUCTOR);

    /** 制氧机方块物品（临时单格版本）。 */
    public static final RegistryObject<Item> OXYGEN_GENERATOR =
            blockItem("oxygen_generator", ModBlocks.OXYGEN_GENERATOR);

    /** 通风口方块物品（临时单格版本）。 */
    public static final RegistryObject<Item> VENT = blockItem("vent", ModBlocks.VENT);

/** 训练人偶充气台方块物品。 */
    public static final RegistryObject<Item> TRAINING_DUMMY_STATION =
            blockItem("training_dummy_station", ModBlocks.TRAINING_DUMMY_STATION);

    /** 高级训练人偶充气台方块物品（默认 50 血、无受击间隔）。 */
    public static final RegistryObject<Item> ADVANCED_TRAINING_DUMMY_STATION =
            blockItem("advanced_training_dummy_station", ModBlocks.ADVANCED_TRAINING_DUMMY_STATION);

    /** 训练气球充气台方块物品（六向、1 血气球）。 */
    public static final RegistryObject<Item> BALLOON_DUMMY_STATION =
            blockItem("balloon_dummy_station", ModBlocks.BALLOON_DUMMY_STATION);

    /** 高级训练气球充气台方块物品（六向、默认 50 血气球）。 */
    public static final RegistryObject<Item> ADVANCED_BALLOON_DUMMY_STATION =
            blockItem("advanced_balloon_dummy_station", ModBlocks.ADVANCED_BALLOON_DUMMY_STATION);

    // ---- 占位灯具 ----
    public static final RegistryObject<Item> LAMP = blockItem("lamp", ModBlocks.LAMP);
    public static final RegistryObject<Item> EMERGENCY_LIGHT =
            blockItem("emergency_light", ModBlocks.EMERGENCY_LIGHT);
    public static final RegistryObject<Item> FLUORESCENT_LIGHT =
            blockItem("fluorescent_light", ModBlocks.FLUORESCENT_LIGHT);
    public static final RegistryObject<Item> FLUORESCENT_LIGHT_L01 =
            blockItem("fluorescent_light_l01", ModBlocks.FLUORESCENT_LIGHT_L01);
    public static final RegistryObject<Item> FLUORESCENT_LIGHT_L02 =
            blockItem("fluorescent_light_l02", ModBlocks.FLUORESCENT_LIGHT_L02);

    // ---- 潜渊症容器 ----
    public static final RegistryObject<Item> MEDIUM_STEEL_CABINET =
            blockItem("medium_steel_cabinet", ModBlocks.MEDIUM_STEEL_CABINET);
    public static final RegistryObject<Item> MEDIUM_WINDOWED_STEEL_CABINET =
            blockItem("medium_windowed_steel_cabinet", ModBlocks.MEDIUM_WINDOWED_STEEL_CABINET);
    public static final RegistryObject<Item> CRATE_SHELF =
            blockItem("crate_shelf", ModBlocks.CRATE_SHELF);
    public static final RegistryObject<Item> DIVING_SUIT_LOCKER =
            blockItem("diving_suit_locker", ModBlocks.DIVING_SUIT_LOCKER);
    public static final RegistryObject<Item> OXYGEN_TANK_SHELF =
            blockItem("oxygen_tank_shelf", ModBlocks.OXYGEN_TANK_SHELF);
    public static final RegistryObject<Item> DIVING_SUIT_STATION =
            blockItem("diving_suit_station", ModBlocks.DIVING_SUIT_STATION);

    // ---- 核燃料棒（耐久 = 原作 Condition 上限） ----
    /** 铀燃料棒：80 点。 */
    public static final RegistryObject<Item> URANIUM_FUEL_ROD = ITEMS.register("uranium_fuel_rod",
            () -> new Item(new Item.Properties().durability(80)));
    /** 钍燃料棒：100 点。 */
    public static final RegistryObject<Item> THORIUM_FUEL_ROD = ITEMS.register("thorium_fuel_rod",
            () -> new Item(new Item.Properties().durability(100)));
    /** 雷素燃料棒：150 点。 */
    public static final RegistryObject<Item> FULGURIUM_FUEL_ROD = ITEMS.register("fulgurium_fuel_rod",
            () -> new Item(new Item.Properties().durability(150)));
    public static final RegistryObject<Item> VOLATILE_FULGURIUM_FUEL_ROD = ITEMS.register("volatile_fulgurium_fuel_rod",
            () -> new Item(new Item.Properties().durability(400)));
    public static final RegistryObject<Item> EMPTY_FUEL_ROD = ITEMS.register("empty_fuel_rod",
            () -> new Item(new Item.Properties()));

    public static final RegistryObject<Item> DRAIN_OUTLET = blockItem("drain_outlet", ModBlocks.DRAIN_OUTLET);

    public static final RegistryObject<Item> IRON_LADDER = blockItem("iron_ladder", ModBlocks.IRON_LADDER);

    /** 6700X3D 处理器彩蛋方块。 */
    public static final RegistryObject<Item> CPU_6700X3D = blockItem("cpu_6700x3d", ModBlocks.CPU_6700X3D);

    /** 舰载炮塔（原型，开发者工具）：右键进入炮塔视角。 */
    public static final RegistryObject<Item> TURRET = blockItem("turret", ModBlocks.TURRET);

    /** 自由瞄准炮塔（原型，开发者工具）：鼠标拖动准心，视角限速跟随。 */
    public static final RegistryObject<Item> FREE_AIM_TURRET =
            blockItem("free_aim_turret", ModBlocks.FREE_AIM_TURRET);

    /** 跟随炮塔（原型，开发者工具）：视角自由，炮塔准心限速追视角中心。 */
    public static final RegistryObject<Item> TRACKING_TURRET =
            blockItem("tracking_turret", ModBlocks.TRACKING_TURRET);

    /** 电磁炮：炮塔瞄准 + 弹药箱装填 + 船电网。 */
    public static final RegistryObject<Item> COILGUN = blockItem("coilgun", ModBlocks.COILGUN);
    public static final RegistryObject<Item> COILGUN_LOADER = blockItem("coilgun_loader", ModBlocks.COILGUN_LOADER);

    /** 电磁炮弹药箱：一箱 200 发。 */
    public static final RegistryObject<Item> COILGUN_AMMO_BOX = ITEMS.register(
            "coilgun_ammo_box",
            () -> new com.opamb.barotrauma.item.CoilgunAmmoBoxItem(new Item.Properties()));

    /** 炮塔瞄准站（开发者工具）：右键接管已绑定炮塔的瞄准视角。 */
    public static final RegistryObject<Item> TURRET_STATION =
            blockItem("turret_station", ModBlocks.TURRET_STATION);

    /** 炮台绑定器（开发者工具）：右键炮塔与瞄准站两端绑定；手持时显示所有绑定连线。 */
    public static final RegistryObject<Item> TURRET_BINDER = ITEMS.register("turret_binder",
            () -> new TurretBinderItem(new Item.Properties().stacksTo(1)));


    // ---- 任务/经济 ----
    public static final RegistryObject<Item> MISSION_TERMINAL =
            blockItem("mission_terminal", ModBlocks.MISSION_TERMINAL);
    public static final RegistryObject<Item> BLACK_BOX_BLOCK_ITEM =
            blockItem("black_box_block", ModBlocks.BLACK_BOX_BLOCK);
    /** 黑匣子（物品）：打捞任务的交付物，沉船里的 black_box_block 掉落。 */
    public static final RegistryObject<Item> BLACK_BOX = ITEMS.register("black_box",
            () -> new Item(new Item.Properties()));
    // ---- 原作货运箱：全部是双手持（Holdable slots="RightHand+LeftHand"） ----
    /** 金属箱（metalcrate，20 格）。 */
    public static final RegistryObject<Item> METAL_CRATE = crate("metalcrate", 20);
    /** 保险金属箱（securemetalcrate，20 格）。 */
    public static final RegistryObject<Item> SECURE_METAL_CRATE = crate("securemetalcrate", 20);
    /** 医疗箱（mediccrate，12 格）。 */
    public static final RegistryObject<Item> MEDIC_CRATE = crate("mediccrate", 12);
    /** 炸药收纳箱（explosivecrate，12 格）。 */
    public static final RegistryObject<Item> EXPLOSIVE_CRATE = crate("explosivecrate", 12);
    /** 化学药剂箱（chemicalcrate，12 格）。 */
    public static final RegistryObject<Item> CHEMICAL_CRATE = crate("chemicalcrate", 12);
    /** 密封供给箱（sealedsupplycrate）：原作没有容器，只能整箱搬运。 */
    public static final RegistryObject<Item> SEALED_SUPPLY_CRATE = crate("sealedsupplycrate", 0);
    /** 磁悬浮货箱（magneticsuspensioncrate）：11 格物品 + 1 个电池子格（电池格暂未做）。 */
    public static final RegistryObject<Item> MAGNETIC_SUSPENSION_CRATE = crate("magneticsuspensioncrate", 11);

    private static RegistryObject<Item> crate(String id, int capacity) {
        return ITEMS.register(id, () -> new com.opamb.barotrauma.item.CrateItem(
                new Item.Properties().stacksTo(1), capacity));
    }

    /**
     * 补给箱（物品）：旧版 DELIVERY 任务的货物（接任务发一个）。
     *
     * <p>货运改成原版规则后不再发放，保留注册只为兼容旧存档里已经存在的补给箱。</p>
     */
    public static final RegistryObject<Item> SUPPLY_CRATE = ITEMS.register("supply_crate",
            () -> new Item(new Item.Properties()));
    /** 潜水服（潜水服槽）：穿戴后出舱安全深度 300→400m；原作 fireproof，不可堆叠。 */
    public static final RegistryObject<Item> DIVING_SUIT = ITEMS.register("diving_suit",
            () -> new DivingSuitItem(new Item.Properties().stacksTo(1).fireResistant()));
    /** 透明潜水服：v2 半透明面罩美术资产；属性与普通潜水服一致，只是模型不同。 */
    public static final RegistryObject<Item> GLASS_DIVING_SUIT = ITEMS.register("glass_diving_suit",
            () -> new GlassDivingSuitItem(new Item.Properties().stacksTo(1).fireResistant()));
    /** 深潜许可：解锁 320m 以深任务的接取（商店有售，不消耗）。 */
    public static final RegistryObject<Item> DEEP_PERMIT = ITEMS.register("deep_permit",
            () -> new Item(new Item.Properties()));

    /** "67"：彩蛋物品。只能拿在手上，不能放置，没有任何作用（致敬仓库里的 676767）。 */
    public static final RegistryObject<Item> SIXTY_SEVEN = ITEMS.register("67",
            () -> new Item(new Item.Properties()));

    // ---- 物品与材料（新页签） ----
    /** 小丑喇叭：右键吹一声，服务端 1 秒限流（不显示物品冷却 UI）。 */
    public static final RegistryObject<Item> CLOWN_HORN = ITEMS.register("clown_horn",
            () -> new InstrumentItem(new Item.Properties().stacksTo(1),
                    () -> ModSounds.CLOWN_HORN.get(), 20, 1.0F, 0.06F));

    /** 吉他：长按右键持续演奏占位曲目，松手停止。 */
    public static final RegistryObject<Item> GUITAR = ITEMS.register("guitar",
            () -> new GuitarItem(new Item.Properties().stacksTo(1)));

    /** 医疗调试器（开发者工具）：右键打开面板，自由改六部位/全身病症与活力。 */
    public static final RegistryObject<Item> MEDICAL_DEBUGGER = ITEMS.register("medical_debugger",
            () -> new MedicalDebuggerItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> BRIGHTNESS_DEBUGGER = ITEMS.register("brightness_debugger",
            () -> new BrightnessDebuggerItem(new Item.Properties().stacksTo(1)));

    /** 克苏鲁的注视触发器（开发者工具）：右键打开面板，选预设 / 三档 / 时长。 */
    public static final RegistryObject<Item> CTHULHU_TRIGGER = ITEMS.register("cthulhu_trigger",
            () -> new CthulhuTriggerItem(new Item.Properties().stacksTo(1)));

    /** 精神病编辑器：本地幻觉导演与八通道单点测试，不改真实病症或世界状态。 */
    public static final RegistryObject<Item> PSYCHOSIS_EDITOR = ITEMS.register("psychosis_editor",
            () -> new PsychosisEditorItem(new Item.Properties().stacksTo(1)));


    // ---- 潜渊症矿物（独立创造页签） ----

    /** 矿物注册顺序即页签展示顺序；贴图取自游戏原版 Minerals / AlienMaterials 图集。 */
    public static final java.util.List<RegistryObject<Item>> MINERAL_ITEMS = new java.util.ArrayList<>();

    public static final RegistryObject<Item> AMBLYGONITE = mineral("amblygonite");
    public static final RegistryObject<Item> ARAGONITE = mineral("aragonite");
    public static final RegistryObject<Item> BORNITE = mineral("bornite");
    public static final RegistryObject<Item> BROCKITE = mineral("brockite");
    public static final RegistryObject<Item> CASSITERITE = mineral("cassiterite");
    public static final RegistryObject<Item> CHALCOPYRITE = mineral("chalcopyrite");
    public static final RegistryObject<Item> CHAMOSITE = mineral("chamosite");
    public static final RegistryObject<Item> CHRYSOPRASE = mineral("chrysoprase");
    public static final RegistryObject<Item> CRYOLITE = mineral("cryolite");
    public static final RegistryObject<Item> DEMENTONITE = mineral("dementonite");
    public static final RegistryObject<Item> DIAMOND = mineral("diamond");
    public static final RegistryObject<Item> ESPERITE = mineral("esperite");
    public static final RegistryObject<Item> FULGURIUM = mineral("fulgurium");
    public static final RegistryObject<Item> GALENA = mineral("galena");
    public static final RegistryObject<Item> GRAPHITE = mineral("graphite");
    public static final RegistryObject<Item> HYDROXYAPATITE = mineral("hydroxyapatite");
    public static final RegistryObject<Item> ILMENITE = mineral("ilmenite");
    public static final RegistryObject<Item> INCENDIUM = mineral("incendium");
    public static final RegistryObject<Item> IRON_ORE = mineral("ironore");
    public static final RegistryObject<Item> LANGBEINITE = mineral("langbeinite");
    public static final RegistryObject<Item> LAZULITE = mineral("lazulite");
    public static final RegistryObject<Item> PARALYXIS = mineral("paralyxis");
    public static final RegistryObject<Item> PHYSICORIUM = mineral("physicorium");
    public static final RegistryObject<Item> POLYHALITE = mineral("polyhalite");
    public static final RegistryObject<Item> PYROMORPHITE = mineral("pyromorphite");
    public static final RegistryObject<Item> QUARTZ = mineral("quartz");
    public static final RegistryObject<Item> SPHALERITE = mineral("sphalerite");
    public static final RegistryObject<Item> STANNITE = mineral("stannite");
    public static final RegistryObject<Item> SYLVITE = mineral("sylvite");
    public static final RegistryObject<Item> THORIANITE = mineral("thorianite");
    public static final RegistryObject<Item> TITANITE = mineral("titanite");
    public static final RegistryObject<Item> TRIPHYLITE = mineral("triphylite");
    public static final RegistryObject<Item> URANIUM_ORE = mineral("uraniumore");
    public static final RegistryObject<Item> PIEZOCRYSTAL = mineral("piezocrystal");

    // ---- 材料（同页签，铜/铁/铅等） ----

    public static final RegistryObject<Item> CARBON = mineral("carbon");
    public static final RegistryObject<Item> IRON = mineral("iron");
    public static final RegistryObject<Item> TIN = mineral("tin");
    public static final RegistryObject<Item> LEAD = mineral("lead");
    public static final RegistryObject<Item> PHOSPHORUS = mineral("phosphorus");
    public static final RegistryObject<Item> COPPER = mineral("copper");
    public static final RegistryObject<Item> ZINC = mineral("zinc");
    public static final RegistryObject<Item> SODIUM = mineral("sodium");
    public static final RegistryObject<Item> SILICON = mineral("silicon");
    public static final RegistryObject<Item> CALCIUM = mineral("calcium");
    public static final RegistryObject<Item> ALUMINIUM = mineral("aluminium");
    public static final RegistryObject<Item> URANIUM = mineral("uranium");
    public static final RegistryObject<Item> POTASSIUM = mineral("potassium");
    public static final RegistryObject<Item> TITANIUM = mineral("titanium");
    public static final RegistryObject<Item> MAGNESIUM = mineral("magnesium");
    public static final RegistryObject<Item> LITHIUM = mineral("lithium");
    public static final RegistryObject<Item> CHLORINE = mineral("chlorine");
    public static final RegistryObject<Item> THORIUM = mineral("thorium");
    public static final RegistryObject<Item> STEEL = mineral("steel");
    public static final RegistryObject<Item> TITANIUM_ALUMINIUM_ALLOY = mineral("titaniumaluminiumalloy");
    public static final RegistryObject<Item> PLASTIC = mineral("plastic");
    public static final RegistryObject<Item> BALLISTIC_FIBER = mineral("ballisticfiber");
    public static final RegistryObject<Item> ORGANIC_FIBER = mineral("organicfiber");
    public static final RegistryObject<Item> RUBBER = mineral("rubber");
    public static final RegistryObject<Item> FLASH_POWDER = mineral("flashpowder");
    public static final RegistryObject<Item> SCRAP = mineral("scrap");

    // ---- 货运任务占位物品 ----
    // 原版 CargoMission 的箱内清单用到这些化学品/爆炸物：先只做占位（没有任何用途），
    // 保证任务箱内容和原版一致，等以后真正需要时再实现功能。

    /** 硫酸（原作 sulphuricacid）。 */
    public static final RegistryObject<Item> SULPHURIC_ACID = cargoPlaceholder("sulphuricacid");
    /** 窒死毒剂（原作 morbusine）。 */
    public static final RegistryObject<Item> MORBUSINE = cargoPlaceholder("morbusine");
    /** 水合氯醛（原作 chloralhydrate）。 */
    public static final RegistryObject<Item> CHLORAL_HYDRATE = cargoPlaceholder("chloralhydrate");
    /** 挥发性叠氮化合物（原作 volatilecompoundn）。 */
    public static final RegistryObject<Item> VOLATILE_COMPOUND_N =
            cargoPlaceholder("volatilecompoundn");
    /** 雷管（原作 detonator）。 */
    public static final RegistryObject<Item> DETONATOR = cargoPlaceholder("detonator");

    /** 货运占位物品（创造模式"材料"页签用）。 */
    public static final java.util.List<RegistryObject<Item>> CARGO_PLACEHOLDER_ITEMS =
            java.util.List.of(SULPHURIC_ACID, MORBUSINE, CHLORAL_HYDRATE,
                    VOLATILE_COMPOUND_N, DETONATOR);

    /** 注册一个货运占位物品：纯材料，默认堆叠 64，无任何功能。 */
    private static RegistryObject<Item> cargoPlaceholder(String name) {
        return ITEMS.register(name, () -> new Item(new Item.Properties()));
    }

    /** 注册一个矿物物品：纯材料，默认堆叠 64。 */
    private static RegistryObject<Item> mineral(String name) {
        RegistryObject<Item> item = ITEMS.register(name, () -> new Item(new Item.Properties()));
        MINERAL_ITEMS.add(item);
        return item;
    }

    private ModItems() {
    }

    /** 为一个方块生成同名 BlockItem。 */
    private static RegistryObject<Item> blockItem(String name, RegistryObject<? extends Block> block) {
        return ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
