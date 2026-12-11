# 寒冷深穴的获取与门控

核查对象为默认新战役、双人儒艮、普通生存。每次实际备货还要核对起站站型、银行、交付位置、耗材剩余和设备供电。

## 首航库存与替代路径

| 物资 | 现有来源 | 交付与验收缺口 |
|---|---|---|
| 潜水服、氧气瓶 | 儒艮柜内 1 套，内置 1 瓶。瓶架另有 3 瓶。普通哨站潜水服 2–5 套、氧气瓶 10 瓶。起站补给点另见 StarterOutpost | 一人出舱、一人操艇可以轮岗。需要同时出舱时先采购第二套。核交付、瓶余量、换服及两端视角 |
| 扳手、螺丝刀 | 普通哨站铁库存 10。艇上加工台每件消耗 2 份模组铁，两种各造一件共需 4 份。两种工具都用已接入的普通加工台配方 | 从新档实际购买铁并开机各造一件，再修机械和电气故障。两端核材料和工况 |
| 焊接工具、焊料、切割器 | 普通哨站工具各 3–5、焊料 6。另有钢、塑料及艇上工具配方。购买焊接工具时还需核商店初始化的子槽 | 逐件验送艇、换罐、耗尽和空罐回收。在真实航段封堵破口，与预置破口实测衔接 |
| 反应堆与防卫岗位 | 模板含 1 根铀棒、装填器内合计 2 个弹药箱。普通哨站分别 2–5、3–5 | 记录实际初始余量，核出航后承载、失电、轮岗与靠港补充 |
| 绷带、吗啡、盐水 | 普通哨站库存分别 25、12、12。模板物品栈未见药包。广谱抗生素库存 6，现为货运占位 | 用私人购买的绷带验 M5。重连恢复具名绷带的证据只覆盖存档。其余药逐状态验，零库存药不能作为首航必需品 |
| 血袋、纳洛酮、芬太尼、抗生素凝胶 | 四者均有治疗定义，当前全部商店列最大库存为 0。后两者可作合同物资出现。现有艇上制造表缺四者 | 私人供给按原作医疗加工台和合规交易查来源，诊所付费治疗另计。按项目还原基准补私人稳定来源，成功交货时保留私人同名件 |

物品栈按实际内容识别。模板里的多格机器、代理格与方块状态数量不能当作机器台数。可复核 [儒艮模板](../../src/main/resources/data/barotrauma/structures/dugong_starter.nbt)、[站价表](../../src/main/resources/data/barotrauma/stations/primary_store_prices.tsv)、[商品目录](15-commerce.md)和[艇上配方](07-recipes.md)。

## 停用两种 Minecraft 合成入口后的补给

| 物资 | 今天能从哪里取得 | 按批准规则补什么 |
|---|---|---|
| 绷带、吗啡 | 普通哨站有 25 份绷带和 12 份吗啡。M5 用私人物资走正常处置 | 待医疗加工台上线后，1 活性纤维制 2 绷带，2 药用鸦片制 1 吗啡。普通哨站活性纤维库存 4–5。药用鸦片缺已接通的模组材料与供给，采购成药可维持首航 |
| 工具带、背包、耳机 | 三种成品均未查到正库存或艇内预装。买到纤维仍须等对应机器配方 | 加工台用活性纤维分别制工具带与背包。背包需 5 份及助手天赋 bagitup，起站若仅 4 份需再采购。耳机用硅与铜，可分解石英与黄铜矿，或在采矿站查库存 |
| 防弹头盔、防弹衣 | 首站无成品或防弹纤维库存，取消旧方后，两种护具的普通台方待接 | 先在加工台以钛、塑料制防弹纤维，再分别制头盔与护甲。钛可查双矿委托的合法留存矿和分解产出，任务货箱不作私人保底。列中期补给 |
| 焊料、铀棒、弹药箱 | 起站分别可购 6 罐、2–5 根、3–5 箱。艇上另有 1 根铀棒和 2 箱。扳手、螺丝刀仍可用共 4 铁各制一件 | 三种耗材分别补普通加工台首造与回填。焊料先补乙醇来源，铀棒可用铀矿分解出的铀，弹药箱核游戏内材料标签与旧箱状态 |
| 固定设备、潜望镜底座 | 对照儒艮模板的舱内加工台、分解机、反应堆、照明、电力、梯、箱架和观察岗位 | 保留安装与船厂布置。另验旧档装配状态、故障维修及恢复后的供电 |
| 透明潜水服、绑定器、训练设施 | 普通潜水服可买可穿。透明型号无正库存，旧换装退出战役。新造/修订炮位时需处理绑定器来源，已绑设备随艇。训练设施可用既有测试场景 | 透明服、绑定器均缺已核实的私人供给，不列为首航必需。单验旧服内氧瓶和旧艇绑定；自定义工具如需战役交付，再核船厂或工程服务 |

**施工交接。** 正式战役禁用网格合成属于第2批的待实施项。作为替代，起站商人用正库存交付私人绷带；普通加工台已可读取扳手方，需电与两份模组铁。两条都须在将来的禁用构建上重走正常入口。合同箱、创意物品和准备存档的命令不计作私人来源。背包等天赋方待第5批，雷素等后区材料待开放对应航区。[40条处置与守恒工单](07-recipes.md#campaign-crafting-gate) · [逐药交付](08-medical.md#medicine-gates)。

## 材料与循环

对照 174 个物品注册键。艇上 19 条制造、48 条分解的输入和产物均有注册。40 条 Minecraft 旧入口（含透明潜水服自定义换装）全数排除在战役获取计算外。正式供给以已落地的工作站、真实站存和可采资源为准。医疗加工台尚待功能接入。

以各站正最大库存、23 种冷区自然矿和模板物资作种子，对艇上制造/分解反复计算，所有必需投入可得才加入产出。89 个商店目录键中，36 个在至少一类站可能补货，普通哨站有 22 种正最大库存。没有把合同货、外部维度原料及创造物品作为常规供给。此计算验证品种连通性，资金、数量、消耗和概率另验。

| 严格来源集内无法启动的品种 | 可用例外及下一步 |
|---|---|
| [bt.amblygonite](06-materials.md#c-bt-amblygonite) · 磷铝石矿 | 山脊有参考权重，需接区域矿表。 |
| [bt.brockite](06-materials.md#c-bt-brockite) · 水磷钙钍石矿 | 山脊有参考权重，需接区域矿表。 |
| [bt.detonator](01-supplies.md#c-bt-detonator) · 雷管 | 旧货单内件，须核合同清理。 |
| [bt.fulgurium](06-materials.md#c-bt-fulgurium) · 雷素块 | 冷区通用矿表无权重，查高原以后的有效产区。 |
| [bt.fulgurium_battery_cell](01-supplies.md#c-bt-fulgurium-battery-cell) · 雷素电池 | 雷素块原料阻断。 |
| [bt.fulgurium_fuel_rod](01-supplies.md#c-bt-fulgurium-fuel-rod) · 富尔古瑞姆燃料棒 | 首造需要雷素块。第 2 型配方还要旧棒。 |
| [bt.ilmenite](06-materials.md#c-bt-ilmenite) · 钛铁矿 | 有钛铁矿＋鲕绿泥石双矿合同。应按本次应交份额另外验留存。 |
| [bt.scrap](06-materials.md#c-bt-scrap) · 废料 | 核废件、沉船或商店回收入口。 |
| [bt.thorianite](06-materials.md#c-bt-thorianite) · 方钍石矿 | 山脊有参考权重，需接区域矿表。 |
| [bt.titanite](06-materials.md#c-bt-titanite) · 榍石矿 | 山脊有参考权重，需接区域矿表。 |

**机型与原料差异。** 现有普通加工台的手电筒用石英替代光学组件，潜水服用钛铝合金替代钢，氧气瓶还要核制成空瓶和实际充填。当前提取器只遍历 Item/RequiredItem 特定写法并筛普通加工台，漏掉工具带的 Item 原料节点和医疗具名预制体。应读取原作核心包、预制体与适用机型，分别写入普通和医疗配方池。见 [提取脚本](../../tools/gen_fabricator_recipes.py)和[40 条逐项处置](07-recipes.md#craft-disposition)。

**双向回收。** 以下每行是投料到产出的有向图中能互相回到的品种组。一个成品可能需要多种投入，组内可互达不足以证明首份可造或形成增殖。对可回收件分别用满耐久、耗尽和取消加工核数量。

| 参与循环的品种 | 组内可由商店、自然矿或初始艇直接引入 |
|---|---|
| aluminium, ballisticfiber, battery_cell, carbon, diving_knife, diving_suit, flashlight, fulgurium, fulgurium_battery_cell, fulgurium_fuel_rod, iron, lead, lithium, oxygen_tank, plasma_cutter, plastic, quartz, rubber, screwdriver, silicon, steel, thorium, thorium_fuel_rod, titanium, titaniumaluminiumalloy, welding_tool, wrench, zinc | aluminium, battery_cell, carbon, diving_knife, diving_suit, flashlight, iron, lead, lithium, oxygen_tank, plasma_cutter, plastic, quartz, rubber, silicon, steel, thorium_fuel_rod, welding_tool, zinc |
| flashpowder, magnesium, potassium | flashpowder, magnesium, potassium |

两条同型旧棒回填路线为 thorium_fuel_rod#2、fulgurium_fuel_rod#2。核旧棒先入、只产一根，另测零旧棒时能否走首造配方。

## 生物、设施与合同

| 缺口 | 已有事实 | 解锁条件 |
|---|---|---|
| 首遇与讨伐 | Caverns entry / Basic 抽爬行者或无甲泥偶迅猛龙。两者缺注册与自然实体。Advanced / Maze 又需脊针煞。自然普通锤头煞有独立入口、尸体和渲染，旧 Forge 运动测试有失败 | 第 3 批先用合法种子验证出生、移动、规避、伤势、回收及重连，再开相应讨伐合同。killhammerhead 要 Hammerhead_m，killmoloch 要 Moloch_m |
| 区域采集 | 23 种自然矿有权重。纤维植物、弹性植物有冷区参考分布，项目自然矿模型覆盖矿物；植物生长和采收链待接。雷素燃料棒先保留为后区目标 | 固定种子按主路、支路、洞穴各记录自然产物与一次艇上加工。任务矿另验 |
| 待接货物 | 13 个冷区货运目录项中，常规可操作 4 个。cargoclowngear 需服装与喇叭，cargohuskeggs 需卵，军需与派系委托还需完整货单和发布者。sulphuricacid、morbusine、chloralhydrate、volatilecompoundn、detonator 都是货物占位 | 核每个本单实例、送达与损失清理，再验独立物品功能。允许抽到尚未开放模板时无报价 |
| 供氧、照明与信标 | 制氧机、通风口、旧吊灯/应急灯/荧光灯有临时实装记录，氧气瓶架和组合潜水服站使用备用柜体。L01、L02 各有模型与材质，需单独定稿。KeilaJoa 缺异星供电路径。Morko、Jagala 有独立快捷验收 | 第 2 批核艇上供氧与断电。第 4 批核两人入站、重启信标、真实离场与回访。缺少专用电源的模板按门控显示 |
| 首章通关 | 83 项冷区目录含 25 讨伐、13 货运、13 采矿、10 护送、10 废站、6 巢穴、3 信标、2 海盗、1 打捞。旧版核过的 30 个冷区可达模板有各自站点/事件条件，模组已有 4 货运、9 采矿正常流程，信标另算副目标 | 先完成真实双人货运、自然遇险，再在同一新档按 [整章验收](../COLD_CAVERNS_CHAPTER_ACCEPTANCE.md)连续推进到山脊并恢复操舵 |

原作参考池、旧代码和历史实测分别见[冷区核对](../ROUND_5_COLD_CAVERNS.md)、[矿单快捷结算](../ROUND_5_ACCEPTANCE.md)、[信标验收](../ROUND_4_BEACON_ACCEPTANCE.md)、[双人损管](../ROUND_DUO_FLOOD_20261209.md)、[合同与目标逐项表](14-missions.md)。


<a id="batch8-supply"></a>
## 第8批后移后的寒冷深穴供给

| 需求 | 当前工程证据 | 前置与施工 |
|---|---|---|
| 同伴止血 | 普通哨站库存绷带25，活性纤维4–5。盐水12、吗啡12 | M5用已购实物。第2批 I7 医疗台以纤维制作，不需要种植系统 |
| 自制吗啡 | 成药有库存；原包 opium 的商店价与最低货量尚未在模组接通 | 第2批接[药用鸦片](08-medical.md#c-ref-opium)进货，第3批野生水生罂粟→分解，不将W11列为寒冷深穴前置 |
| 工业/医用原料 | 工程普通哨站碳1–5，矿站钠10、钾20、氯20；其他站型看库存表 | 第2批 T3 采购、第3批 I8 回收。种植果实或宠物产物属第8批可选供给 |
| 进阶医疗品 | 血袋、纳洛酮、芬太尼、抗生素凝胶在已查工程商品表最大库存均为0；广谱抗生素有商品但治疗效果另验 | 不用合同货代替私人渠道。原作医疗台方见[来源差集](SOURCE_DELTA_20261211.md)，按对应原料取得批次接入 |
| 初始动力和工具 | 现有普通加工台配方定义含铁料制作扳手/螺丝刀，各需2份；普通哨站可购铁 | 基础供应与第8批无依赖。40条旧 Minecraft 方继续按逐项处置，不充作缺口的备用入口 |
| 制造用电线 | 工程商店目录尚无电线；普通哨站已有钢材7份。普通雷管目前为合同内件 | 第2批接 [plan.trade.wire](15-commerce.md#c-plan-trade-wire)，第3批验 [plan.fabricate.stungundart.1](07-recipes.md#c-plan-fabricate-stungundart-1) 及 [plan.fabricate.timeddetonator.1](07-recipes.md#c-plan-fabricate-timeddetonator-1)。后者还需军站私人雷管或合法上游加工。 |

实际进货以 [工程商店表](../../src/main/resources/data/barotrauma/stations/primary_store_prices.tsv) 和玩家交货路径为准。普通加工台见 [工程加工目录](../../src/main/resources/data/barotrauma/fabricator/recipes.json)。本轮未运行游戏。跨批的逐项前置查[依赖审计](DEPENDENCY_AUDIT.md#batch8)。
