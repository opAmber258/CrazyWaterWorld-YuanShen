# 潜艇合作生存模组系统架构与施工规划

每次派工先写一句本轮要本人走通的操作，按[开工、首次交付与复测](PLAYER_INTERACTION_PLAN.md#round-workflow)执行。下表保留系统依赖与批次。

[全项目玩家交互与能力反查](PLAYER_INTERACTION_PLAN.md#coverage) · [分批本人试玩](PLAYER_INTERACTION_PLAN.md#trials) · [当前 M5 单页卡](M5_PLAYER_TRIAL.md)

本地主线 `83317ce`（2026-12-09，协议 78）。设计对象是一艘可步行、可损坏、可修复的物理潜艇，以及能跨多个港口、多人掉线和存档重启继续运行的合作战役。首个试玩版本由两名真人轮岗，船员 AI 后接。下文的责任边界也适用于同一个 Java 类内的多个职责；可以沿用已有类实现，无须为边界各建一个新框架。

**施工单元是一个可单独造出、测坏、修好和复用的能力。** 例如“泵排水”只写泵所在舱的水量，取电压的规则归设备系统，决定人是否缺氧的规则归生存与医疗。即使整趟航程还没验完，已经验证的泵也能交给下一位开发者使用。九轮试玩表只在文末作为端到端验收索引。[原九轮试玩表](COOP_CAMPAIGN_ARCHITECTURE.md)

## 一级系统图

箭头代表向下游提供数据或动作结果。图突出通往玩家玩法的主路径；表中列出各系统的状态归属和其他消费者。反馈回路按服务端步进或事务分解，施工依赖在能力表中逐项列出。

```mermaid
flowchart TD
  B[运行底座与内容注册] --> W[海域与关卡]
  B --> I[物品装备与物流]
  B --> G[海图与世界变化]
  B --> R[持久化与恢复]
  W --> H[船体与实船]
  H --> F[舱室与生命保障]
  H --> E[设备与能源]
  E --> F
  F --> N[驾驶与探测]
  E --> N
  I --> K[武器与命中]
  E --> K
  W --> Z[生物与遭遇]
  K --> Z
  Z --> M[伤病与医疗]
  F --> M
  I --> M
  G --> T[港站交易与船产]
  H --> Y[船厂与蓝图]
  Y --> T
  T --> Q[合同与设施目标]
  Z --> Q
  N --> V[战役航次与转场]
  Q --> V
  R --> V
  C[角色职业与船员] --> V
  M --> C
  V --> U[玩家界面与通信]
  M --> U
  N --> U
```

| 系统 | 负责的状态 | 上游输入 | 给下游的结果 |
|---|---|---|---|
| **B 运行底座与内容注册** | 服务端时钟、注册表、协议与构建版本；各领域拥有自己数据 | Forge、VS2 运行环境，验证使用各域观测点 | 全域取得对象 ID、权威操作通道和兼容版本 |
| **W 海域与关卡生成** | 海域介质、三维地形、通路、端点与设施位置；W11 单独持有船载植株生命周期 | 运行底座，设施读取船结构和生态规格 | 导航取可扫描地形，战役取端点，生态与任务取真实挂点 |
| **H 船体结构与实船生命周期** | 船 ID、结构归属、刚体姿态、壳板耐久与占位 | 运行底座、关卡空间、工具输入 | 舱室取拓扑，驾驶取姿态，武器取命中格，恢复取局部安全点 |
| **F 舱室流体与生命保障** | 舱拓扑、逐格水量、开口流量、舱气和火源 | 船体、外海、设备电压与人物装备 | 驾驶取浮力，医疗取可用氧/暴露，渲染取同源水盒与流路 |
| **E 船用设备与能源** | 机器身份、供电绑定、燃料、储能、负载、电压、耐久和模式 | 船体、物品；按步读取负载需求 | 泵、驾驶、炮台、照明和生产获得这一步可用功率 |
| **N 驾驶与探测** | 驾驶权与舵令、航点、稳船状态、声呐扫描和端点判定；N6 持有服务端瞬态声源 | 实船、关卡、压载、电源 | 物理船收推进请求，船员看航标，战役收转场请求 |
| **I 物品实例、装备与物流** | 物品实例、数量、容器位置、装备位、耗材和在制品 | 注册与服务端动作，设备和船坐标；高级配方读取角色 | 医疗与炮台消费实物，物流盘点，合同核对任务物 |
| **M 伤病与医疗** | 部位/全身伤势、强度、剩余药效、活力及行动能力 | 角色、物品、氧与伤源；诊所读取经济授权 | 船员界面显示伤情，战役收死亡事件，AI 读取救护需求 |
| **K 武器与命中** | 武器占用、瞄准、装填、发射节奏、弹道与命中 | 船姿、装备、电容、壳板和医疗接口 | 船壳及生物收到命中，任务取得后续击杀事实 |
| **Z 生物、遭遇与战利品** | 候选事件、出生实例、感知/运动、攻击、死亡和尸体；Z7 持有随艇宠物身份及生命周期 | 海域、设施、角色和船体；使用命中/伤害规则 | 任务收特定目标死亡，战役收事件完成，物品系统接战利品 |
| **G 世界地图与长期变化** | 地图节点/边、探索、派系、世界步、解锁与剧情标志 | 注册、任务结果、服务或支付事实 | 战役取得合法连接，站务取得站型，关卡按边生成，UI 读取已知情报 |
| **T 港站、交易与船产** | 服务名单、商店库存、订单、钱包和船产交易；T9 持有站内归属政策、违规事实及响应 | 世界地图、人物、船、货物；换艇用已认证蓝图 | 任务可付酬，玩家可采购或就医，开局和换船获得合法船产 |
| **Q 合同、设施目标与结算** | 报价、合同实例、目标归属、进展、成功/失败/放弃结果 | 站务、地图、航次、物资、设施、生态和乘客 | 战役提交结算，银行按结果支付，世界和成长读取已确认结果 |
| **V 战役航次与人员转场** | 当前航次、起终点、阶段、登艇记录、重生队列与团灭判定 | 地图、实船、合同、人员及持久化 | 关卡获得本次上下文，客户端获得场景，恢复系统取得安全保存边界 |
| **R 持久化、迁移与恢复** | 各域持久化格式、迁移边界、检查点、恢复请求和世界身份 | 底座及各域的序列化/重新认领接口 | 战役及各域获得一致的续航/回档版本，客户端按当前状态重新同步 |
| **C 角色、职业与船员协作** | 角色身份、职业技能、天赋、名册、订单/岗位和控制归属 | 运行底座；成长读取实际操作，AI 使用船拓扑与设备动作 | 驾驶/维修/制造查技能，战役查可接管角色，任务查乘客 |
| **Y 船厂与蓝图** | 编辑地块、权限、编辑动作、认证、蓝图目录与试航生命周期 | 结构、舱室校验、设备、实船、持久化 | 玩家得到可定位的建造反馈；交易与战役取得被认证的艇 |
| **U 玩家界面、通信与视听资源** | 客户端焦点、布局、观察缓存、视听资源与消息呈现 | 所有提供快照的领域、输入协议和资源目录 | 所有玩家入口输出意图；故障、结果、位置和可操作范围对玩家可读 |

若按一次服务端操作找责任人，可先看以下四个交接点。

- **舱水和压载**。设备只报告启停、支路和请求排量，供电结算给出电压，舱水按本步有效排量记账，驾驶从总水量取得浮力。修泵、加电、改水面和改舵控分别有独立的反例。
- **一次受击**。武器或生物提供命中对象和伤源；船壳按格扣耐久，人物由医疗计算部位伤势与活力。任务只订阅被绑定目标的死亡事实，不直接改血量。
- **一次离港与一次抵港**。地点和连接长期存在，航次与合同实例分别有身份。站务的采购订单和合同货单独记账。战役决定转场，任务判断成败，经济记钱，世界推进，最后保存。玩家暂时离线不会变更合同归属。
- **一次重进**。角色身份、船 ID、船内局部坐标、连接、航次、合同均有不同寿命。普通登录恢复当前场景，运行中停服恢复同航次，团灭恢复选定检查点。快照同时涵盖船、人、货、钱和世界，避免用单个玩家的位置触发整队回退。

## 当前基线与证据读法

- 基础运行环境为 Minecraft 1.20.1、Forge 47.4.0、JDK 17、VS2 2.4.11。空气海域、VS2 物理船、服务端权威与 MEX 已记录的在途局部落点可直接复用。批准范围统一查 [决定登记表](APPROVED_DECISIONS.md)，含原四项适配、Alt 标签交互、正式战役合成限制及最后批次。[项目约定](../AGENTS.md) · [MEX 入口](../.mex/ROUTER.md)
- 还原轮次开工时锁定正式版，以同版数据和程序核对。工程最近船务记录参照 1.15.34.1（build 27058199），站务与边境记录参照 1.15.33.2，医疗底表参照 1.13.5.0。历史确认的出血接入、死亡分支、烟效和物品操作继续作为依据；若新旧数据影响玩法，在具体能力单上记录差异。[医疗底表](medical/vanilla-baseline.md) · [出血来源决定](medical/bleeding-sources.md) · [死亡分支](FIRST_VOYAGE.md) · [维修验收](ROUND_6_4_WRENCH_REPAIR.md)
- **接口**代表存在数据类型、占位或消费者。**部分规则**代表能走一段。**规则**限定于本行写明的行为。**入口**单列“直接、随玩法、局部、工具、待接”等结论，这是代码可达性。**测**后的测试类已核对本地 JUnit XML，类内通过仅证明用例断言覆盖的分支；GameTest 文件只证明有用例，历史通过或失败另引运行记录。**单机、双端、快捷、预置**只覆盖记录注明的场景。行内未列某一档证据，即该档待证。内部基础能力可以由正常玩法触发，不要求单独给它做按钮。
- 12 月 9 日对应构建的 JUnit XML 合计 577 项，无失败、错误或跳过；12 月 6 日的一次 Forge GameTest 为 29/39，两套结果分别记。12 月 9 日两端为真实客户端，由脚本通过界面操作，预置工具、破口和呼吸效果。12 月 7 日封闭舱 73 次采样总水量 4500。真实客户端走过某个动作、维护者亲自验收、两人同场完成整趟，证据范围各不相同。本次只读核查，未重跑游戏。[双端与构建](ROUND_DUO_FLOOD_20261209.md) · [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) · [独立 GameTest 记录](ROUND_6_7_DIVING_EQUIPMENT.md)

## 逐项能力与完成条件

共 18 个一级系统、134 个独立编号（保留原130项，追加 W11、N6、Z7、T9）。每行的完成条件是该能力的交付边界。“具体开发内容”也描述从零需要建设的部分，今天开工时优先处理“缺口”列。编号用于跨表查依赖，包含前置能力的最小已用切面。例如 E2 可以用已知供电输入单测负载，整船交付再接 E3 的真实电源。写有多种内容变体的行按同一能力逐变体验收。

### B　运行底座与内容注册

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **B1** 如何让客户与专服加载同一内容 | — | 固定依赖、注册 ID 与两端启动入口 | 入口：由玩法或运行时触发。规则 [BarotraumaMod](../src/main/java/com/opamb/barotrauma/BarotraumaMod.java) [ModNetwork](../src/main/java/com/opamb/barotrauma/network/ModNetwork.java)；双端见 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 每次发行核对依赖兼容 | 干净专服和两个客户端以同包进服，版本不符在握手时退出 |
| **B2** 谁可以更改游戏状态 | B1 | 客户端发意图，服务端按身份、维度、距离、阶段校验后广播 | 入口：由玩法或运行时触发。规则 [ModNetwork](../src/main/java/com/opamb/barotrauma/network/ModNetwork.java)；入 [ShipUseBlockPacket](../src/main/java/com/opamb/barotrauma/network/ShipUseBlockPacket.java)；双端限船上交互 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 各新增动作仍需自己的校验 | 对同设备请求分别测合法、越距、失效目标，只有合法请求改变服务端状态 |
| **B3** 内容条目如何落到注册对象 | B1 | 校验配方、任务模板、物品和资源引用，给旧 ID 保留解释<br>**补充职责：**预制体继承、别名与 ID/标签解析；机型配方过滤；数量/耐久/质量条件；原料获取 AND/OR 图。 | 入口：由玩法或运行时触发。规则 [FabricatorData](../src/main/java/com/opamb/barotrauma/fabricator/FabricatorData.java) [MissionCatalog](../src/main/java/com/opamb/barotrauma/mission/MissionCatalog.java)；测 [FabricatorCatalogTest](../src/test/java/com/opamb/barotrauma/fabricator/FabricatorCatalogTest.java) [MissionCatalogTest](../src/test/java/com/opamb/barotrauma/mission/MissionCatalogTest.java) | 目录间孤立引用和旧 ID 的覆盖程度待审<br>第2批校验无 ID、空标签、仅收购不出售及无首件自循环；第5批接技能/品质；第8批接种植/宠物引用。 | 有效配置能解析，缺材料或目标的条目报告原因并停止开放<br>对每个开放配方给出至少一条不依赖自身产物的合法首份路径；无法满足则不开放并报告具体依赖。 |
| **B4** 如何区分模拟错、网络错或画面错 | B2 | 同刻关联船、玩家、动作、状态摘要和两端采样 | 入口：验证工具。工具 [CampaignAcceptanceCommand](../src/main/java/com/opamb/barotrauma/command/CampaignAcceptanceCommand.java)；双端取样 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 货物、治疗等域需可对应采样 | 只读观察能重建一例差异；取样器不进入正式发行包 |
| **B5** 常规大船多人能否稳定运行 | B1 B4 | 按船/区块控制扫描、同步范围与更新频率，记录帧时、服务端刻时和包量 | 入口：验证工具。规则 [ShipWaterStateBuilder](../src/main/java/com/opamb/barotrauma/ship/ShipWaterStateBuilder.java)；测 [OptimizationAuditBenchmarkTest](../src/test/java/com/opamb/barotrauma/perf/OptimizationAuditBenchmarkTest.java)；优化曾合入 #117 | 微基准以外的组合负载和旧档基线 | 同硬件同档比较干船、进水、遭遇及双端一小时；记录长帧、刻时和内存，按回归前基线解释差值 |
| **B6** 正式构建、专服和旧档如何复现同一版本 | B1 R1 | 锁定 Forge/VS2/JDK，校验包内资源和协议，给测试存档记录版本、种子和证据 | 入口：验证工具。规则 [ModNetwork](../src/main/java/com/opamb/barotrauma/network/ModNetwork.java)；构建与验收探针隔离 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 跨版迁移样本、干净专服安装及资源加载回归 | 发布包在干净客户端/专服进旧档，玩法不依赖开发探针，协议冲突有清楚反馈 |

### W　海域与关卡生成

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **W1** 世界中的哪里算海 | B1 | 空气海域、维度、海面和浸水查询与区块生成 | 入口：由玩法或运行时触发。规则 [OceanEnvironment](../src/main/java/com/opamb/barotrauma/world/OceanEnvironment.java) [DeepSeaChunkGenerator](../src/main/java/com/opamb/barotrauma/world/DeepSeaChunkGenerator.java)；测 [DeepSeaTerrainTest](../src/test/java/com/opamb/barotrauma/world/DeepSeaTerrainTest.java) | 水面、设施干区与移动船交界回归 | 同一坐标在海面两侧、干舱内外返回正确环境 |
| **W2** 谁决定一条边生成哪段关卡 | W1 | 以连接种子、区段和难度选预设，保留起终端身份 | 入口：由玩法或运行时触发。规则 [CampaignPassage](../src/main/java/com/opamb/barotrauma/campaign/CampaignPassage.java) [LevelSelector](../src/main/java/com/opamb/barotrauma/world/level/LevelSelector.java)；测 [LevelSelectorTest](../src/test/java/com/opamb/barotrauma/world/level/LevelSelectorTest.java)；单机快捷 [边境](ROUND_6_BORDER.md) | 后续区段预设逐项核对 | 同种同边去返可关联同一连接，跨界取正确过渡预设 |
| **W3** 三维航道是否实际可通过 | W2 | 生成主路、支路、洞穴、净空和声呐可扫描的岩体 | 入口：由玩法或运行时触发。规则 [RoutePath](../src/main/java/com/opamb/barotrauma/world/RoutePath.java) [RouteTerrain](../src/main/java/com/opamb/barotrauma/world/RouteTerrain.java)；测 [RoutePathTest](../src/test/java/com/opamb/barotrauma/world/RoutePathTest.java) [RouteTerrainTest](../src/test/java/com/opamb/barotrauma/world/RouteTerrainTest.java)；入随出航 | 窄口、大船、迷宫和航标遮挡覆盖 | 从两个方向验主路连通，支路汇合，不把站口埋进岩壁 |
| **W4** 两端能否放置实际泊位或无人出口 | W3 | 按端点锚定港口、泊位净空和无人出口区域 | 入口：由玩法或运行时触发。规则 [DockingBay](../src/main/java/com/opamb/barotrauma/world/DockingBay.java) [CampaignLevels](../src/main/java/com/opamb/barotrauma/world/CampaignLevels.java)；测 [DockingBayTest](../src/test/java/com/opamb/barotrauma/world/DockingBayTest.java)；旧版局部 [首航与死亡](FIRST_VOYAGE.md) | 更多种子及阻塞后复用 | 泊位能进、堵塞拒绝且保留原船，无人点只给驶出入口 |
| **W5** 矿物生成在哪里 | W3 | 按矿种和地形生成矿簇，区分自然矿和任务生成批次 | 入口：由玩法或运行时触发。规则 [MineralVeins](../src/main/java/com/opamb/barotrauma/world/MineralVeins.java)；测 [MineralRulesTest](../src/test/java/com/opamb/barotrauma/mission/MineralRulesTest.java)；单机快捷 [冷区任务](ROUND_5_ACCEPTANCE.md) | 双矿种、旧矿簇及标记撤销时机 | 同种子能定位真实矿块；普通矿与指定任务批次按规则计入 |
| **W6** 设施如何真正落地 | W3 H1 | 检查空间并放置信标、入口与独立设施核心，记录生成结果 | 入口：部分路径。部分规则 [BeaconStation](../src/main/java/com/opamb/barotrauma/world/BeaconStation.java)；单机快捷 [信标](ROUND_4_BEACON_ACCEPTANCE.md) | 支持的模板范围、无空间回退和实际往返 | 对有设施与无设施边各验一次，站标、可进入的实物、核心一致 |
| **W7** 沉船结构怎样生成并留有回收路径 | W3 W6 | 按关卡条件摆放沉船、入口、内部空间、任务挂点及船体身份 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java)；沉船等依赖关闭；[整章差距](COLD_CAVERNS_CHAPTER_ACCEPTANCE.md) | 缺正常战役沉船生成与进入、回收、清理证据 | 在合规航段进入同一沉船，找到任务挂点；返航和回访的状态可解释 |
| **W8** 遗迹怎样有可探索的内部结构 | W3 W6 | 生成入口、房间连接、装置与扫描挂点；设施 ID 传给探索目标 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 RUINS 关闭 | 布局、可达性和真实扫描点 | 同种子可从真入口走到目标并返回，封死或缺目标时不发委托 |
| **W9** 深渊、冰体和各区特殊障碍怎样构成导航风险 | W2 W3 | 为特定预设布置危险层、岛屿与障碍，向声呐和生态暴露实物位置 | 入口：部分路径。部分规则 [LevelType](../src/main/java/com/opamb/barotrauma/world/level/LevelType.java) 有区域预设；[整章差距](COLD_CAVERNS_CHAPTER_ACCEPTANCE.md) 列出深渊、冰体差距 | 危险分布、跨界区段与安全通道 | 合规地区遇到一处可测深度的特殊地形，普通冷区不误生，绕行能通 |
| **W10** 巢穴如何成为真实出生与清理地点 | W3 Z2 | 生成巢穴入口、内部产卵或守卫挂点，向事件提供设施和实体归属 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 NEST 关闭 | 实体和巢穴实例联合持久化 | 清理指定巢后该实例不再计数，相邻普通生物不受影响 |
| **W11** 船载植物如何持续生长、产出与保存 | B3 I1 I2 I3 H3 R1 | 持有植株实例、种类、种植槽、阶段、生命/养护状态、生长计时、可收获产物、采收轮次；读取环境和设备，原子交付果实/种子；野生一次性资源仍属 W5 | 尚无独立植物生命周期证据。已有野生资源表及 I8 回收不能证明种植已建；见 [植物依赖](content/DEPENDENCY_AUDIT.md#batch8) | 第8批，在第7批整体签收后施工；离线时间规则按锁定版本核定，不能自行增加离线收益 | 从合法种子/种植器开始，经历生长、条件不足暂停或衰败、产出、两人争抢采收、再次生长；转场/重启阶段与数量一致，回档不重复产物 |

### H　船体结构与实船生命周期

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **H1** 船由哪些格和设备组成 | B1 | 从船核识别船壳、甲板、设备和扫描范围，维护结构归属 | 入口：由玩法或运行时触发。规则 [ShipCoreBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/ShipCoreBlockEntity.java) [ShipAssembler](../src/main/java/com/opamb/barotrauma/ship/ShipAssembler.java)；测 [ShipCoreScanBoundsNbtTest](../src/test/java/com/opamb/barotrauma/blockentity/ShipCoreScanBoundsNbtTest.java) | 大型、旧船核与结构编辑的回归 | 新建、拆一格、读旧档重扫，内外格和设备归属一致 |
| **H2** 怎样把方块船变成运动刚体再停靠 | H1 W1 | 装配、认领、拆回并正确搬移设备 NBT 和局部位置 | 入口：由玩法或运行时触发。规则 [VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java) [VsState](../src/main/java/com/opamb/barotrauma/ship/vs/VsState.java)；驾驶台可触发；双端出航 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 中断装配、旧船认领及跨停服 | 装配→行驶→停靠→再装配，唯一船体、设备方向与库存一致 |
| **H3** 走路、准星和物理船如何共用坐标 | H2 B2 | 提供船坞格、局部格、世界点变换，处理随船拖拽与碰撞 | 入口：由玩法或运行时触发。规则 [VsBlockHit](../src/main/java/com/opamb/barotrauma/ship/vs/VsBlockHit.java) [VsServerDrag](../src/main/java/com/opamb/barotrauma/ship/vs/VsServerDrag.java)；双端移动中焊接命中 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 高速急转、边界和舱外负例 | 两端看见同一局部点；移动中焊到所指壳板，舱外人不被拖走 |
| **H4** 壳板如何受损、漏水并焊回 | H1 I2 | 按命中格累计耐久，发布破口和修复变化，保存损伤 | 入口：由玩法或运行时触发。规则 [HullDamage](../src/main/java/com/opamb/barotrauma/ship/HullDamage.java) [WeldingToolItem](../src/main/java/com/opamb/barotrauma/item/WeldingToolItem.java)；测 [HullDamageNbtTest](../src/test/java/com/opamb/barotrauma/ship/HullDamageNbtTest.java)；双端 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 自然碰撞致损和多伤源叠加的范围 | 只伤所中壳板；焊封停止新来水，已有舱水保留；重载损伤一致 |
| **H5** 乘员如何通过隔断 | H1 | 门、舱口、梯子按开闭与占位改变通行，输出开口状态 | 入口：直接操作。实现见 [BulkheadDoorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/BulkheadDoorBlockEntity.java) [HatchBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/HatchBlockEntity.java)；测 [DockingHatchWatertightTest](../src/test/java/com/opamb/barotrauma/ship/DockingHatchWatertightTest.java)；双端门 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 梯道、气闸带装备互让待同航复验 | 占门时处理合理；两端能通过开口、被关闭的门挡住 |
| **H6** 两艘实船如何同时存在 | H2 H3 R1 | 按船 ID 管理控制器、快照、区块票、渲染源和登艇者 | 入口：目标入口待接。接口基础 [VsState](../src/main/java/com/opamb/barotrauma/ship/vs/VsState.java)；[VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java) 仅一个活动船引用；[ShipyardCampaignLauncher](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java) 已有活跃船时拒绝 | 主艇与次艇的独立装配、归属和恢复 | 两艇同时移动、单独损伤和重启，乘员、输入和水包各回本艇 |

### F　舱室流体与生命保障

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **F1** 哪里是一间舱、一个开口 | H1 H5 | 识别封闭体、门两侧、格栅、舱外海，建立舱与开口连接 | 入口：由玩法或运行时触发。规则 [ShipGeometry](../src/main/java/com/opamb/barotrauma/ship/ShipGeometry.java)；测 [ShipGeometryTest](../src/test/java/com/opamb/barotrauma/ship/ShipGeometryTest.java)；单、双端局部 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 异形结构改建回归 | 两舱、一扇门、一个格栅能分别列出两条通道，封口后拓扑正确 |
| **F2** 每间舱有多少水、水面在哪 | F1 | 保存逐格水量，按各层可用容积求水面，封补时守恒 | 入口：由玩法或运行时触发。规则 [ShipFluidField](../src/main/java/com/opamb/barotrauma/ship/water/ShipFluidField.java)；测 [ShipFluidFieldTest](../src/test/java/com/opamb/barotrauma/ship/water/ShipFluidFieldTest.java)；单 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) | 几何重扫和满舱边界持续回归 | 封闭双舱转移前后总量一致，焊接不吞水，读档恢复各舱水面 |
| **F3** 破口在何时从外海进水 | F2 H4 W1 | 按实际孔位、浸没和接水舱计算流量，沿旋转船体换算海侧 | 入口：由玩法或运行时触发。规则 [ShipSimulation](../src/main/java/com/opamb/barotrauma/ship/ShipSimulation.java)；测 [ShipOpeningWaterTest](../src/test/java/com/opamb/barotrauma/ship/ShipOpeningWaterTest.java)；单 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md)；双端预置损伤 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 旋转水线扫孔、多远端孔同时进水待实船 | 露出水面与浸没分别测；各孔只给对应舱供水，闭合后归零 |
| **F4** 水如何从一舱进另一舱 | F2 H5 | 共享门格流量预算，按压差、门槛溢流和格栅交换 | 入口：由玩法或运行时触发。规则 [ShipFluidField](../src/main/java/com/opamb/barotrauma/ship/water/ShipFluidField.java)；测 [ShipFluidDoorTest](../src/test/java/com/opamb/barotrauma/ship/ShipFluidDoorTest.java)；单、双 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 保留该场景作回归 | 开门高侧减低侧等量增；关门门流归零，独立格栅仍可过水 |
| **F5** 水泵能抽走哪一舱的水 | F2 E2 | 泵绑定服务舱，按控制设定和实际供电结算排量 | 入口：由玩法或运行时触发。规则 [DrainPumpBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/DrainPumpBlockEntity.java) [ShipSimulation](../src/main/java/com/opamb/barotrauma/ship/ShipSimulation.java)；测 [ShipDrainPumpTest](../src/test/java/com/opamb/barotrauma/ship/ShipDrainPumpTest.java)；单机及双端 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 重绑、自动阈值、断电重启组合 | 给甲泵断电停排，恢复后按供电续排，隔离乙舱不变 |
| **F6** 多人如何看到一致的水 | F3 F4 F5 B2 | 按船/设施同步水盒和流路，渲染水面、水花，重连发当前快照 | 入口：由玩法或运行时触发。规则 [ShipWaterStateBuilder](../src/main/java/com/opamb/barotrauma/ship/ShipWaterStateBuilder.java) [ShipWaterSnapshots](../src/main/java/com/opamb/barotrauma/client/ShipWaterSnapshots.java)；测 [ShipWaterSnapshotsTest](../src/test/java/com/opamb/barotrauma/client/ShipWaterSnapshotsTest.java)；双 [双端抢修](ROUND_DUO_FLOOD_20261209.md)；设施 [信标](ROUND_4_BEACON_ACCEPTANCE.md) | 多来源过期和大船兜底回归 | 移动船重连时见当前门流水位，已焊破口无新喷水；远处设施水盒不覆盖船 |
| **F7** 舱气从哪里来、到哪里去 | F1 E2 | 制氧机报告产量，通风口按服务舱配给，累计舱氧和耗氧 | 入口：由玩法或运行时触发。规则 [OxygenGeneratorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/OxygenGeneratorBlockEntity.java) [VentBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/VentBlockEntity.java) [ShipSimulation](../src/main/java/com/opamb/barotrauma/ship/ShipSimulation.java)；测 [OxygenSimulationTest](../src/test/java/com/opamb/barotrauma/ship/OxygenSimulationTest.java)；入设备面板 | 舱间气体交换规则逐项核对、双人耗氧待证 | 实测两个不同通风条件的舱，停机、恢复、开关连通口各有可解释读数 |
| **F8** 船员实际呼吸哪种氧 | F7 F2 I5 | 按眼睛所在介质、服和瓶选择供氧，向医疗输出可用氧 | 入口：由玩法或运行时触发。规则 [ShipBreathing](../src/main/java/com/opamb/barotrauma/ship/ShipBreathing.java) [UnderwaterSurvival](../src/main/java/com/opamb/barotrauma/event/UnderwaterSurvival.java)；测 [DivingSuitOxygenTimingTest](../src/test/java/com/opamb/barotrauma/equipment/DivingSuitOxygenTimingTest.java)；单局部 [潜水装备](ROUND_6_7_DIVING_EQUIPMENT.md) | 满瓶、空瓶、干舱、淹舱双端交界 | 四种场景对照，供氧来源、瓶耗和缺氧方向一致，脱离危险后恢复 |
| **F9** 水深与压力如何作用于人和船 | W1 H4 I5 | 计算暴露深度、保护能力、船壳极限，将伤害交船体或医疗 | 入口：由玩法或运行时触发。规则 [ShipPressure](../src/main/java/com/opamb/barotrauma/ship/ShipPressure.java) [UnderwaterSurvival](../src/main/java/com/opamb/barotrauma/event/UnderwaterSurvival.java)；测 [ShipPressureTest](../src/test/java/com/opamb/barotrauma/ship/ShipPressureTest.java) | 压差致害、耐压升级、多人舱门边界 | 同深度比较裸身、适用防护和干舱，越过已核阈值才产生相应后果 |
| **F10** 火如何改变舱内环境 | F1 F7 E3 | 把火源绑定舱室与局部位置，联动耗氧、扩散、浸水、扑救和烧伤 | 入口：部分路径。部分规则 [ReactorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/ReactorBlockEntity.java) 处理过热起火；[DamageConversions](../src/main/java/com/opamb/barotrauma/medical/affliction/DamageConversions.java) 可转烧伤 | 缺整套舱火传播、熄灭和存储证据 | 一处正常火源经历传播、隔离与灭火，复访无幽灵火，伤员可治疗 |

### E　船用设备与能源

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **E1** 设备怎样安装并被识别为一台 | H1 B1 | 验证主副方块、朝向和端口，提供统一可操作位置 | 入口：直接操作。实现见 [PlacementRules](../src/main/java/com/opamb/barotrauma/block/PlacementRules.java) [NavigationTerminalLayout](../src/main/java/com/opamb/barotrauma/block/NavigationTerminalLayout.java)；测 [NavigationTerminalBlockTest](../src/test/java/com/opamb/barotrauma/ship/NavigationTerminalBlockTest.java)；[机器安装](MACHINE_PLACEMENT.md) | 逐型确认旋转、拆除和副段命中 | 从副段操作只打开所属机器，拆装不残留第二台 |
| **E2** 谁得到多少电 | E1 | 绑定支路，汇总需求与供给，回传负载电压和最低工作条件 | 入口：直接操作。规则 [PowerGrid](../src/main/java/com/opamb/barotrauma/ship/PowerGrid.java) [PowerConsumer](../src/main/java/com/opamb/barotrauma/ship/PowerConsumer.java)；测 [PowerGridTest](../src/test/java/com/opamb/barotrauma/ship/PowerGridTest.java)；入螺丝刀/接线盒；单断电停泵 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md)，双端启用有电泵 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 多支路过载与维修后电压的整艇覆盖 | 切断一条支路只影响其负载，重绑后按实际电源恢复 |
| **E3** 反应堆怎样供电及故障 | E1 I2 | 装燃料、裂变/涡轮调节、温度、自动模式、过热起火和熔毁事件<br>**补充职责：**按实际运行/输出向 N6 发布发电设备声源。 | 入口：直接操作。实现见 [ReactorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/ReactorBlockEntity.java) [ReactorState](../src/main/java/com/opamb/barotrauma/reactor/ReactorState.java)；测 [ReactorStateTest](../src/test/java/com/opamb/barotrauma/reactor/ReactorStateTest.java) | 儒艮特例、过载与现场反馈逐项复核<br>第2批断电/停机/损坏与噪声输出对照。 | 负载变化可手动和自动稳住；过热按同版阈值告警或损坏，停机有代价<br>关闭后生物和被动探测同时失去该来源，不能只停止客户端声音。 |
| **E4** 储能、充电和脉冲负载如何结算 | E2 | 电池记录充放电、超级电容提供炮击瞬时能量 | 入口：直接操作。实现见 [BatteryBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/BatteryBlockEntity.java) [SupercapacitorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/SupercapacitorBlockEntity.java)；测 [CoilgunPowerTest](../src/test/java/com/opamb/barotrauma/ship/CoilgunPowerTest.java) | 多电容分摊、断电留存和低电提示 | 两次耗能对得上储量；电量不足拒绝动作，重启不免费充满 |
| **E5** 设备何时损坏、如何修复 | E1 I2 | 耐久与降效、冒烟，按扳手/螺丝刀和会话处理维修与中断 | 入口：直接操作。实现见 [ConditionComponent](../src/main/java/com/opamb/barotrauma/ship/ConditionComponent.java) [RepairSession](../src/main/java/com/opamb/barotrauma/menu/RepairSession.java)；测 [RepairSessionTest](../src/test/java/com/opamb/barotrauma/menu/RepairSessionTest.java)；单含维护者确认 [维修](ROUND_6_4_WRENCH_REPAIR.md) | 固定技能 40 待人物系统接入；逐设备故障表待扩 | 丢工具时停在原耐久，恢复后续修，阈值上下烟效和设备产出一致 |
| **E6** 设备控制、报警与本地自动化如何共存 | E2 E5 | 机器内部解释启停、手动/自动输入和故障状态，外供可读状态<br>**补充职责：**按设备实得功率、转速/节流、耐久向 N6 发布或撤销引擎等噪声。 | 入口：直接操作。部分规则 [AutomationUtil](../src/main/java/com/opamb/barotrauma/ship/AutomationUtil.java) [PowerPanelState](../src/main/java/com/opamb/barotrauma/network/PowerPanelState.java)；测 [AutomationUtilTest](../src/test/java/com/opamb/barotrauma/ship/AutomationUtilTest.java)；入机器面板 | 多人同时操作、断电后模式和警报一致性<br>第2批噪声生产者，第3批遭遇集成。 | 两端看到相同模式，低电能区分关机与故障，恢复设置可复现<br>同艇多个设备保留可识别来源及正确位置。 |
| **E7** 支路归属在换绑、拆装后怎样保持 | E1 H2 R1 | 由接线盒登记负载，设备存本地绑定，搬艇或移除机器时重定位或失联 | 入口：直接操作。实现见 [PowerBindPacket](../src/main/java/com/opamb/barotrauma/network/PowerBindPacket.java) [PowerConnection](../src/main/java/com/opamb/barotrauma/ship/PowerConnection.java)；单断绑读盘 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md)；测 [DrainPumpMigrationTest](../src/test/java/com/opamb/barotrauma/blockentity/DrainPumpMigrationTest.java) | 旧艇、供电源拆除和多格副段发请求 | 方块艇装配、停靠后原支路仍工作，拆盒只让所属设备失电 |
| **E8** 舱灯与随身照明怎样响应供能 | E2 I4 | 固定灯读船电，手电读电池，头灯跟随朝向；同步光源位置与故障 | 入口：直接操作。实现见 [LightBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/LightBlockEntity.java) [FlashlightState](../src/main/java/com/opamb/barotrauma/item/FlashlightState.java) [FlashlightRenderer](../src/main/java/com/opamb/barotrauma/client/FlashlightRenderer.java)；单头灯局部 [潜水装备](ROUND_6_7_DIVING_EQUIPMENT.md) | 停电、干湿区和远端船员视角 | 舱灯断电熄灭；有电随身灯仍可用，两端光源附着正确 |

### N　驾驶与探测

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **N1** 驾驶输入怎样变成实际推力 | H2 E2 | 读取驾驶台/机旁控制、引擎力与朝向，通过 VS2 驱动刚体 | 入口：直接操作。实现见 [ShipState](../src/main/java/com/opamb/barotrauma/ship/ShipState.java) [VsThruster](../src/main/java/com/opamb/barotrauma/ship/vs/VsThruster.java)；测 [EngineForceTest](../src/test/java/com/opamb/barotrauma/ship/EngineForceTest.java)；双端航行 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 手操交班时输入归属及断电反例 | 甲停手乙接舵，实船按新输入运动；无电时不给额外推力 |
| **N2** 压载与升沉怎样闭环 | F5 H2 | 计算全艇浮力与本舱压载目标，联动泵和垂直指令 | 入口：直接操作。规则 [ShipPhysics](../src/main/java/com/opamb/barotrauma/ship/ShipPhysics.java) [BallastPumpBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/BallastPumpBlockEntity.java)；测 [ShipPhysicsTest](../src/test/java/com/opamb/barotrauma/ship/ShipPhysicsTest.java) [AutomationWaterTest](../src/test/java/com/opamb/barotrauma/ship/AutomationWaterTest.java)；历史单机 [项目实测记录](../STATUS.md) | 进水突变、压载不足时的稳态范围 | 相同载荷比较排水与注水运动，失电后不再追随泵目标 |
| **N3** 声呐如何发现地形、设施和任务物 | W3 H3 E2 | 主动/被动扫描、脉冲、范围、方位投影和目标标签<br>**补充职责：**读取 N6 声源快照；主动回波几何和被动噪声分别处理。 | 入口：直接操作。实现见 [SonarScan](../src/main/java/com/opamb/barotrauma/sonar/SonarScan.java) [SonarScope](../src/main/java/com/opamb/barotrauma/client/SonarScope.java)；测 [SonarCycleTest](../src/test/java/com/opamb/barotrauma/sonar/SonarCycleTest.java) [SonarPacketTest](../src/test/java/com/opamb/barotrauma/network/SonarPacketTest.java)；旧版单机 [冷区任务](ROUND_5_ACCEPTANCE.md) | 矿标拾取撤标、岩柱下站标和两端投影<br>第2批与 N6 联调，不把客户端音量当探测强度。 | 对照可见回波、边缘目标和无目标，声呐与实际对象使用同一位置<br>动船的声源按同一时刻姿态转换，强弱及脉冲到期与实际供电一致。 |
| **N4** 自动驾驶能否在指定点稳住 | N1 N2 N3 | 统一设点、制动、转向和垂向保持，回传真实到点状态 | 入口：直接操作。[N4 双端实船验收](N4_STATION_KEEPING_20261209.md)记录正前方接近、越点回位和独立调深各连续保持 30 秒，含接舵与断电。实现见 [NavigationMotion](../src/main/java/com/opamb/barotrauma/ship/NavigationMotion.java) [ShipState](../src/main/java/com/opamb/barotrauma/ship/ShipState.java) [VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java)；测 [NavigationTest](../src/test/java/com/opamb/barotrauma/ship/NavigationTest.java) | 儒艮开阔航道通过。更长时间无人值守与其他船体待测 | 船体达到位置、速度和舵令判据后显示保持，可交班或改设航点 |
| **N5** 靠泊或驶出的按钮何时合法 | N1 W4 H3 | 以实船位置、航向/范围与船员条件识别候选端点，提交转场请求 | 入口：直接操作。实现见 [DockingBay](../src/main/java/com/opamb/barotrauma/world/DockingBay.java) [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)；测 [DockingBayTest](../src/test/java/com/opamb/barotrauma/world/DockingBayTest.java)；旧版单机/旧双局部 [首航与死亡](FIRST_VOYAGE.md) | 当前版正常驾驶进范围及场外船员反例 | 距离外无结算；入范围后正确区分对接、驶出和折返 |
| **N6** 机器声源如何被探测和生物共同读取 | B4 E1 H3 | 服务端持有声源 ID、船/设备 ID、局部及世界位置、类型、实际强度/有效半径、生成时刻、到期时刻；E 域发布实测运行状态，N3/Z3 读取同一快照 | [SonarCycle](../src/main/java/com/opamb/barotrauma/sonar/SonarCycle.java) 有主动脉冲及汇总噪声；[SonarScan](../src/main/java/com/opamb/barotrauma/sonar/SonarScan.java) 有局部 AudibleSource；[HammerheadEntity](../src/main/java/com/opamb/barotrauma/entity/HammerheadEntity.java) 有独立听觉计算。属于分散规则，未见统一契约或相应双端验收 | 第2批统一声源契约/设备生产者/主动被动读者，第3批 Z3 消费者；第7批各物种阈值回归 | 引擎启停、供电变化、主动脉冲/被动静默产生正确位置强度；两端看到同一来源；生物发现、追踪、丢失分别有记录，过期声源不残留 |

### I　物品实例、装备与物流

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **I1** 如何保存某一件物品的状态 | B3 | 以物品栈记录类型、数量、耐久、余量和任务标记，定义移动时保留哪些字段<br>**补充职责：**物品实例保存来源站、归属、允许取用/出售、违法持有等分离字段；不是“在站内就算偷窃”。 | 入口：由玩法或运行时触发。规则 [ToolConsumable](../src/main/java/com/opamb/barotrauma/item/ToolConsumable.java) [CrateContainer](../src/main/java/com/opamb/barotrauma/equipment/CrateContainer.java) [CargoManifest](../src/main/java/com/opamb/barotrauma/mission/CargoManifest.java)；单 [耗材](ROUND_6_3_TOOL_CONSUMABLES.md) | 特殊内件独立耐久与第三方容器<br>第4批接 T9 归属切面，交易 I2 原子迁移嵌套物来源。 | 带名称、部分耗损的物品转移和重载后字段一致<br>玩家自有、合法购入、站属、紧急允许取用四组物品跨槽/转手/重登来源不被抹掉。 |
| **I2** 物品如何在手、背包和容器间移动 | I1 B2 | 执行拿放、拆分、快移、数字键交换与两手占位 | 入口：直接操作。实现见 [HandsSlot](../src/main/java/com/opamb/barotrauma/equipment/HandsSlot.java) [BagManager](../src/main/java/com/opamb/barotrauma/equipment/BagManager.java) [CrateMenu](../src/main/java/com/opamb/barotrauma/menu/CrateMenu.java)；测 [BagLayoutTest](../src/test/java/com/opamb/barotrauma/equipment/BagLayoutTest.java)；单 [容器](ROUND_6_2_INTERACTIONS.md) | 双人同取、满包退回及断线游标 | 一件物品被两人同时操作仍只到一个位置，失败保留原物 |
| **I3** 船上怎样储运整箱和散件 | I2 H3 | 柜、货架、箱中物、抱箱、掉落及随船行为；暴露按位置盘点接口 | 入口：直接操作。实现见 [CabinetBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/CabinetBlockEntity.java) [CargoFollowEvents](../src/main/java/com/opamb/barotrauma/event/CargoFollowEvents.java) [MissionShipInventory](../src/main/java/com/opamb/barotrauma/mission/MissionShipInventory.java)；单含实船 [容器](ROUND_6_2_INTERACTIONS.md) | 跨卸载与离线持箱的归属 | 从架上取箱移舱再存回，库存、箱内物和箱本身均可核对 |
| **I4** 工具如何更换和消耗燃料、电池或氧瓶 | I2 | 按槽验证耗材类型，保留旧罐属性，持续操作逐步耗用 | 入口：直接操作。实现见 [ItemSubSlotPacket](../src/main/java/com/opamb/barotrauma/network/ItemSubSlotPacket.java) [ToolConsumable](../src/main/java/com/opamb/barotrauma/item/ToolConsumable.java)；测 [ToolConsumableTest](../src/test/java/com/opamb/barotrauma/item/ToolConsumableTest.java)；单 [耗材](ROUND_6_3_TOOL_CONSUMABLES.md) | 两端同时查看、最后一单位耗尽时停工 | 错罐不可装；部分罐换回余量正确；空罐不能再焊或切 |
| **I5** 防护装备怎样穿戴并决定防护 | I2 | 服柜取还、装备位、防护修正、装瓶、余量和视觉反馈<br>**补充职责：**基因拼接器穿戴槽及内部槽容量（普通1/高级2）归此项；样本效果属于 M8。 | 入口：直接操作。实现见 [DivingSuitState](../src/main/java/com/opamb/barotrauma/equipment/DivingSuitState.java) [ArmorModifiers](../src/main/java/com/opamb/barotrauma/equipment/ArmorModifiers.java) [DivingRackBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/DivingRackBlockEntity.java)；测 [ArmorModifierTableTest](../src/test/java/com/opamb/barotrauma/equipment/ArmorModifierTableTest.java)；单局部 [潜水装备](ROUND_6_7_DIVING_EQUIPMENT.md) | 动态实船出舱、空瓶及旧档复核<br>第5批空载装备/样本槽契约，第6批 M8 效果，第7批全来源覆盖后最终签收。 | 服在架、手、身三处互斥，穿脱改变防护和头灯，氧瓶可替换<br>换持有人旧效果解除、新效果施加各一次；I3/R2 保存子槽，M8 保存质量/污染及生效关系。 |
| **I6** 离艇人员怎样游动和返回 | W1 H3 I5 | 实际湿区泳姿、速度、气闸边界、随船拖拽解除与再登艇<br>**补充职责：**追加主动水下推进器：服务端持用/输入校验，读取 I4 电芯与余量，推力、载荷与速度、掉电停推；不重造独立游泳系统。 | 入口：直接操作。实现见 [AirOceanSwimmer](../src/main/java/com/opamb/barotrauma/world/AirOceanSwimmer.java) [UnderwaterSurvival](../src/main/java/com/opamb/barotrauma/event/UnderwaterSurvival.java)；测 [SwimClearanceTest](../src/test/java/com/opamb/barotrauma/world/SwimClearanceTest.java)；旧版单机 [项目实测记录](../STATUS.md) | 服柜到回艇的双人连续操作<br>第2批基础推进/断电，第3批实船出舱、满载与双人移交，第5批品质容量。 | 甲守船，乙从干舱入水再返艇；跨界无卡姿态、穿层或强拽<br>两人交接同一推进器只推动当前合法持用者；掉电/松开停推，同一电芯跨设备余量一致，载货型独验。 |
| **I7** 怎样用材料制造一件成品 | I2 E2 | 筛选配方、扣料、加工进度、断电暂停与取消退料，交付一个有用途的成品<br>**补充职责：**普通/医疗加工台、售货机、生物燃料加工设备按机型分流；B3 解析继承，I7 扣料与进度；带耐久旧燃料棒回填区分首造。 | 入口：直接操作。实现见 [FabricatorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/FabricatorBlockEntity.java) [DeconstructorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/DeconstructorBlockEntity.java)；测 [FabricatorCatalogTest](../src/test/java/com/opamb/barotrauma/fabricator/FabricatorCatalogTest.java) | 多人共用、加工中停服、职业配方门槛<br>第2批普通及医疗机型，第5批 I9 解锁与品质，专属第8批方随 W11/Z7。 | 一份料只得到一次成品；中断和取消可复算；产出能用于服药、维修或装备<br>相同标签的材料替代、混合输入、模具不消耗、满输出和断电保存逐方核；售货机货币入口不得伪装成医疗配方。 |
| **I8** 分解回收如何避免材料复制 | I2 E2 | 按输入实物锁定批次，检查回收输出空间及供电，保存进度<br>**补充职责：**负责分解与随机回收、样本鉴定的机器事务；M8 决定鉴定/精炼/合并的领域规则。 | 入口：直接操作。实现见 [DeconstructorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/DeconstructorBlockEntity.java) [DeconstructorMenu](../src/main/java/com/opamb/barotrauma/menu/DeconstructorMenu.java)；物料目录 [FabricatorData](../src/main/java/com/opamb/barotrauma/fabricator/FabricatorData.java) | 两人共用、满输出槽、停服中断<br>第3批物料回收，第6批鉴定/质量/污染，第8批种植宠物产物。 | 放入一件后在不同刻断电和读档，得到一次规则内产物<br>旧件条件、概率候选与实际一次输出分开；不能把互斥随机结果当同时产出；重启不重抽以复制收益。 |
| **I9** 生产知识与品质如何作用于成品 | I7 C3 | 按角色知识和合格材料决定可选配方、时间与成品属性；限定配方显式拒绝 | 入口：目标入口待接。部分规则 [FabricatorCatalog](../src/main/java/com/opamb/barotrauma/fabricator/FabricatorCatalog.java) [FabricatorBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/FabricatorBlockEntity.java)；未见天赋授予链 | 真实角色查询、成品品质及配方变体 | 同配方不同资格显示和生效一致，原料、品质和产量可追溯 |

### M　伤病与医疗

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **M1** 伤势记在什么部位、如何演变 | B1 | 维护全身与部位病症、强度段、自然变化和出血至失血 | 入口：由玩法或运行时触发。规则 [AfflictionType](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionType.java) [AfflictionContainer](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionContainer.java)；测 [AfflictionProgressionTest](../src/test/java/com/opamb/barotrauma/medical/AfflictionProgressionTest.java)；历史底表 [医疗底表](medical/vanilla-baseline.md) | 基础表版本落后，感染、中毒等按病种逐批对齐 | 用同版数据验证一轻一重两档、两处出血叠加及自然消退 |
| **M2** 环境和命中如何成为实际伤势 | M1 I5 F8 | 唯一伤害入口处理护甲、方向、部位与伤型，防止 MC 和医疗重复扣血 | 入口：由玩法或运行时触发。入随伤害 [MedicalEvents](../src/main/java/com/opamb/barotrauma/medical/bridge/MedicalEvents.java) [DamageConversions](../src/main/java/com/opamb/barotrauma/medical/affliction/DamageConversions.java)；测 [DamageConversionsTest](../src/test/java/com/opamb/barotrauma/medical/DamageConversionsTest.java) | 不同伤源与现版本原作逐项复核 | 同一次跌伤、攻击、缺氧各有唯一结果，护甲只修正适用伤源 |
| **M3** 活力何时使人失能、恢复或死亡 | M1 | 按病症计算活力，控制倒地行动、治疗资格和死亡通知 | 入口：由玩法或运行时触发。规则 [MedicalEvents](../src/main/java/com/opamb/barotrauma/medical/bridge/MedicalEvents.java) [AfflictionContainer](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionContainer.java)；测 [AfflictionContainerTest](../src/test/java/com/opamb/barotrauma/medical/AfflictionContainerTest.java)；入随玩家受伤 | 普通救回与跨死亡阈值的双端证据 | 依次跨过倒地、救起、死亡条件；每次状态变化只触发相应事件一次 |
| **M4** 施救者如何看对人和部位 | M1 B2 | 按维度、距离、目标 UUID 请求快照，显示部位、病症、自身/他人 | 入口：直接操作。实现见 [MedicalRequestPacket](../src/main/java/com/opamb/barotrauma/network/MedicalRequestPacket.java) [MedicalScreen](../src/main/java/com/opamb/barotrauma/client/MedicalScreen.java) [ClientMedicalCache](../src/main/java/com/opamb/barotrauma/client/ClientMedicalCache.java) | 面板持续查看队友时的新鲜度及目标切换待证 | 两名不同伤情船员互查，目标和部位可辨，越距不得取最新现场状态 |
| **M5** 治疗操作如何只影响所选患者 | M2 M3 M4 I2 | 校验施救者、药品位置及目标，登记持续药效并扣药，刷新双方 | **功能通过，待本人体验复验。** [双端证据与试玩记录](M5_PARTNER_BANDAGING_20261211.md) · [治疗请求](../src/main/java/com/opamb/barotrauma/network/MedicalTreatPacket.java) | 等本人反馈目标辨识、部位选择、操作、布局与治疗反馈。生理盐水及全身药效对照进入第 2 批 | 本人从正常入口完成同伴包扎并确认体验 |
| **M6** 伤势和剩余药效如何跨登录 | M1 R1 | 序列化强度、治疗剩余和倒地，区别换维度与死亡克隆 | 入口：由玩法或运行时触发。规则 [MedicalProvider](../src/main/java/com/opamb/barotrauma/medical/MedicalProvider.java) [MedicalEvents](../src/main/java/com/opamb/barotrauma/medical/bridge/MedicalEvents.java)；测 [AfflictionContainerTest](../src/test/java/com/opamb/barotrauma/medical/AfflictionContainerTest.java) | 持续治疗中断线、停服及重生清理待实测 | 重连原患者续当前药效；死亡克隆走对应清理规则，不转移给旁人 |
| **M7** 诊所如何报价并治疗指定患者 | M5 T2 | 读取症状、服务资格、阵营价和所选治疗，由经济确认付款 | 入口：直接操作。实现见 [MedicalClinicService](../src/main/java/com/opamb/barotrauma/station/MedicalClinicService.java) [ClinicPricing](../src/main/java/com/opamb/barotrauma/station/ClinicPricing.java)；测 [ClinicPricingTest](../src/test/java/com/opamb/barotrauma/station/ClinicPricingTest.java) [ClinicFocusTest](../src/test/java/com/opamb/barotrauma/client/gui/ClinicFocusTest.java) | 目标改变、两人同时付款和疗后刷新 | 同伤不同声望报价可解释，确认一次扣一次，余额不足保留原伤 |
| **M8** 高级病症及其治疗链怎样扩展 | M1 M2 M5 | 逐个增加感染、毒性、药物副作用的来源、阶段、传播条件、逆转和死因<br>**补充职责：**追加遗传材料鉴定、质量、精炼、合并、污染、效果与持有者绑定；I5 管穿戴，I3 管槽，I8 管加工，R2 管恢复协议。 | 入口：部分路径。部分规则 [AfflictionType](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionType.java) [ModMedicalItems](../src/main/java/com/opamb/barotrauma/medical/ModMedicalItems.java) 有部分病症和药品；[医疗底表](medical/vanilla-baseline.md) | 每种病症的来源、药效与传播条件覆盖不齐<br>第6批逐药及基因效果；来源在第7批的留该批补签；仅种植/宠物专属获取或效果第8批。 | 每个开放病种分别验正常获得、恶化、正确/错误处置、保存与终态<br>每药每个部位/目标/时效/副作用与其病症逐项签收；样本移交、移除、换装、死亡及重登不残留或叠加，获取另列证据。 |

### K　武器与命中

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **K1** 谁拥有炮位、怎样瞄准 | E1 H3 B2 | 连接潜望镜、炮座、炮塔，校验操作者与射界，归还镜头 | 入口：直接操作。实现见 [PeriscopeBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/PeriscopeBlockEntity.java) [TurretAimPacket](../src/main/java/com/opamb/barotrauma/network/TurretAimPacket.java) [TurretClient](../src/main/java/com/opamb/barotrauma/client/TurretClient.java)；测 [TurretSpecTest](../src/test/java/com/opamb/barotrauma/block/TurretSpecTest.java) | 两人争用、移动和离席归还 | 甲操作时乙不能抢写同次瞄准，解绑或离开恢复各自视角 |
| **K2** 能否完成一次合法射击 | K1 E4 I3 K5 | 装填、供能、冷却与触发条件，由炮位扣弹和电 | 入口：直接操作。实现见 [TurretBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/TurretBlockEntity.java) [CoilgunLoaderBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/CoilgunLoaderBlockEntity.java)；测 [CoilgunTriggerTest](../src/test/java/com/opamb/barotrauma/ship/CoilgunTriggerTest.java) [CoilgunPowerTest](../src/test/java/com/opamb/barotrauma/ship/CoilgunPowerTest.java) | 低电、空弹和连续触发的真实战斗 | 足量时只发一发；缺弹或电时拒绝并给出对应反馈 |
| **K3** 弹丸实际击中什么 | K2 H4 M2 | 枪口坐标转世界射线，区分壳、实体、伤害与命中特效 | 入口：由玩法或运行时触发。规则 [CoilgunBolt](../src/main/java/com/opamb/barotrauma/entity/CoilgunBolt.java) [CoilgunHitbox](../src/main/java/com/opamb/barotrauma/block/CoilgunHitbox.java)；测 [CoilgunHitboxTest](../src/test/java/com/opamb/barotrauma/block/CoilgunHitboxTest.java)；[CoilgunGameTests](../src/main/java/com/opamb/barotrauma/gametest/CoilgunGameTests.java) 为场景用例 | 运动船与运动目标之间的双端命中 | 可见命中点与服务端目标一致，遮挡有效，弹丸只产生一次有效伤害 |
| **K4** 舱内或舱外人员如何自卫 | I2 M2 | 近战触距、伤型、弹药/耗材、护甲及手持反馈逐武器接入 | 入口：直接操作。实现见 [DivingKnifeItem](../src/main/java/com/opamb/barotrauma/item/DivingKnifeItem.java)；[ModItems](../src/main/java/com/opamb/barotrauma/registry/ModItems.java) 可核对登记；医疗有武器伤型转换 | 完整手持武器、投掷及弹药族逐类建档 | 每个开放武器有正常获取、使用、命中与不能使用的对照 |
| **K5** 弹药箱、弹种与装填器如何匹配 | I3 E1 | 校验弹药箱和炮型、剩余发数、换箱回收、装填器连到正确炮座 | 入口：直接操作。实现见 [CoilgunAmmoBoxItem](../src/main/java/com/opamb/barotrauma/item/CoilgunAmmoBoxItem.java) [CoilgunLoaderBlockEntity](../src/main/java/com/opamb/barotrauma/blockentity/CoilgunLoaderBlockEntity.java)；测 [CoilgunTriggerTest](../src/test/java/com/opamb/barotrauma/ship/CoilgunTriggerTest.java) 仅触发规则 | 不同装填器、空箱与弹种变体覆盖 | 换箱保留余量，错弹拒绝，两门炮不共扣同一发 |

### Z　生物、遭遇与战利品

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **Z1** 什么时候有资格出现哪一种生物 | W2 B3 | 按难度、地形、时间、强度和事件历史选择候选槽 | 入口：由玩法或运行时触发。规则 [HammerheadEncounters](../src/main/java/com/opamb/barotrauma/campaign/HammerheadEncounters.java)；测 [HammerheadEncountersTest](../src/test/java/com/opamb/barotrauma/campaign/HammerheadEncountersTest.java)；单抽到爬行者 [冷区任务](ROUND_5_ACCEPTANCE.md) | 多个候选暂无出生实现；事件目录覆盖有限 | 固定种子能解释适格与不适格，已解决事件重登不重复抽 |
| **Z2** 候选怎样成为真实可活动实体 | Z1 W3 | 为物种注册实体和游泳条件，选合法水域、距离、避泊位并跟踪归属 | 入口：部分路径。部分规则 [ModEntities](../src/main/java/com/opamb/barotrauma/registry/ModEntities.java) [HammerheadEncounters](../src/main/java/com/opamb/barotrauma/campaign/HammerheadEncounters.java)；单 CRAWLER 的 spawn=null [冷区任务](ROUND_5_ACCEPTANCE.md) | 基础段候选缺实例；进阶段普通锤头煞自然实测暂缓记录 | 每个开放候选能在合法地形实际出现，堵塞时按规则退出或重试 |
| **Z3** 生物如何感知、移动、撞击与脱离 | Z2 H3 | 服从海域、视线和障碍约束，接近目标、转身、撤离<br>**补充职责：**从 N6 读取声源并与视觉/物种门槛组合；Z3 持有当前目标、最后感知位置、追踪/搜索计时与丢失状态。 | 入口：部分路径。部分规则 [HammerheadEntity](../src/main/java/com/opamb/barotrauma/entity/HammerheadEntity.java) [HammerheadCollision](../src/main/java/com/opamb/barotrauma/entity/HammerheadCollision.java)；测 [HammerheadClawMotionTest](../src/test/java/com/opamb/barotrauma/entity/HammerheadClawMotionTest.java)；旧 Forge 八项运动失败 [冷区任务](ROUND_5_ACCEPTANCE.md) | 先定位真实 tick、可游判定和测试世界，区分测试夹具与实体缺陷<br>第3批爬行者/锤头煞追声，后区第7批逐物种。 | 开阔、狭窄、隔墙场景分别运动、脱离、拒绝隔墙攻击，重跑同名失败项<br>无声无视野、脉冲吸引、转向跟踪、停机/离距丢失分别验；感知成功与实际运动成功分记。 |
| **Z4** 攻击如何造成损管和人员后果 | Z3 H4 M2 | 生物攻击投递到实际壳格或人物部位，按条件触发破损、受伤和撤退 | 入口：部分路径。部分规则 [HammerheadEntity](../src/main/java/com/opamb/barotrauma/entity/HammerheadEntity.java) [HullDamage](../src/main/java/com/opamb/barotrauma/ship/HullDamage.java)；有 [HammerheadGameTests](../src/main/java/com/opamb/barotrauma/gametest/HammerheadGameTests.java)；旧失败 [冷区任务](ROUND_5_ACCEPTANCE.md) | 基础种入舱攻击、队友救援及同次伤害去重 | 同版物种完成一次适用攻击，队友可发现、避开或处理，接收方只扣一次 |
| **Z5** 死亡、尸体和战利品何时归谁 | Z2 I2 | 记录死亡原因、尸体姿态、可拖拽与取物、清理并输出击杀事件 | 入口：部分路径。部分规则 [HammerheadCorpseScreen](../src/main/java/com/opamb/barotrauma/client/HammerheadCorpseScreen.java) [CorpseDragPacket](../src/main/java/com/opamb/barotrauma/network/CorpseDragPacket.java)；旧 Forge 尸体类结果依构建 [冷区任务](ROUND_5_ACCEPTANCE.md) [潜水装备](ROUND_6_7_DIVING_EQUIPMENT.md) | 多玩家取物、航段清场及真实归属 | 同一尸体两人只取一份掉落，清理后不再计击杀或刷新战利品 |
| **Z6** 不同群系能否形成不同生态 | Z2 Z3 W9 W10 | 按物种配置群体活动、巢穴、环境、资源与难度，校验种群预算 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 和 [CampaignRouteSurvey](../src/main/java/com/opamb/barotrauma/campaign/CampaignRouteSurvey.java) 可表示巢穴或狩猎线索；生物内容实例见 [HammerheadEntity](../src/main/java/com/opamb/barotrauma/entity/HammerheadEntity.java) | 多数物种的感知、行动与群系注册待建 | 每种开放生态单独验出现和不出现的地区、有意义的互动及上限 |
| **Z7** 随艇宠物怎样取得、成长和跨航段携带 | B3 Z2 Z3 Z5 I2 I3 H6 R2 V3 | 持有宠物 UUID、物种/变体、卵孵化/成长阶段、饥饿/心情等原作状态、名字、所属船/战役、携带方式、死亡/移除状态。归属用于唯一认领与转艇，不擅增私人认主系统 | 现有宠物卵及5种生物仅内容规划；普通野生实体与船员名册不负责其生命周期。1.15.38.1 PetBehavior 作为新版复核线索，见审计 | 第8批。逐物种核取得、孵化或成长、喂食/行为/产物；是否有原作个人主人字段待核，不能用玩家 UUID 自创排他规则 | 从合法取得到孵化/成长，能移动、进食、玩家互动、产物或死亡；两人交接，离港/抵港/换艇/重启/检查点恢复仍唯一且状态正确 |

### G　世界地图与长期变化

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **G1** 整张海图如何生成和复现 | B3 | 种子、节点、边、群系、派系初值、地点名与锁边 | 入口：由玩法或运行时触发。规则 [GeneratedCampaignMap](../src/main/java/com/opamb/barotrauma/campaign/GeneratedCampaignMap.java) [CampaignMapGeometry](../src/main/java/com/opamb/barotrauma/campaign/CampaignMapGeometry.java)；测 [CampaignMapGenerationTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignMapGenerationTest.java)；旧版单机 [海图](CAMPAIGN_CHART_UI.md) | 稀有拓扑、后续群系内容与同版规则差异 | 同种重开稳定，关键节点可达，锁边有效，旧图读回保持身份 |
| **G2** 地图如何揭示与勘测 | G1 | 保存已访、迷雾、连接情报并按玩家可见范围绘制 | 入口：直接操作。实现见 [CampaignMapScreen](../src/main/java/com/opamb/barotrauma/client/CampaignMapScreen.java) [CampaignRouteSurvey](../src/main/java/com/opamb/barotrauma/campaign/CampaignRouteSurvey.java)；测 [CampaignSelectionTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignSelectionTest.java)；旧版单机 [海图](CAMPAIGN_CHART_UI.md) | 已勘测、实际生成、已完成的图例区别 | 初访/回访同线信息一致，未探区域不泄露目标，重登恢复揭示 |
| **G3** 世界一步怎样改变地点与势力 | G1 | 推进站点发展、派系声望、访问前沿及事件过期，留持久变化 | 入口：由玩法或运行时触发。部分规则 [CampaignSettlement](../src/main/java/com/opamb/barotrauma/campaign/CampaignSettlement.java) [CampaignState](../src/main/java/com/opamb/barotrauma/campaign/CampaignState.java)；测 [CampaignBeaconTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignBeaconTest.java)；旧局部 [信标](ROUND_4_BEACON_ACCEPTANCE.md) | 更多站型演化、辐射和派系事件；世界步与回航边界 | 同一推进步产生一次变化；返回已发展站，实体服务与地图一致 |
| **G4** 边境放行怎样影响后续航线 | G1 T2 | 根据派系与声望/费用改变特定连接的锁，传给选线与关卡入口 | 入口：直接操作。实现见 [CampaignBorder](../src/main/java/com/opamb/barotrauma/campaign/CampaignBorder.java)；旧版单机快捷 [边境](ROUND_6_BORDER.md)；有跨界地形回归 [整章差距](COLD_CAVERNS_CHAPTER_ACCEPTANCE.md) | 整章累积到关口及跨界复舵待证 | 拒绝、免费、付款三分支分别记账；另一关口独立，读档不回锁 |
| **G5** 剧情怎样推进到终局 | G3 G4 Q2 V3 | 定义事件条件、选项、持久标志、目标站及结局继续入口<br>**补充职责：**明确发布条件、分支互斥、步骤状态、任务历史、取消/作废及再入；Q1/Q8 提供合同事实，G5 是持久剧情真相。 | 入口：部分路径。部分规则 [CampaignBorder](../src/main/java/com/opamb/barotrauma/campaign/CampaignBorder.java) 有单一关口剧情；[CampaignNews](../src/main/java/com/opamb/barotrauma/client/CampaignNews.java) 有信息展示；[整章差距](COLD_CAVERNS_CHAPTER_ACCEPTANCE.md) | 派系长线、地区战略压力与终局状态<br>第7批用同站两条互斥分支和中途离场/重进回归；第8批专属植物宠物事件另收尾。 | 同档触发一个有分支的后果并在后续读出；最终开放地区有可达结局与存档<br>同一剧情步骤只触发一次；未满足前置不可发布，回访读取选择后果，已作废分支不能借重登复活。 |
| **G6** 废弃站与重建怎样反映到世界 | G3 W6 Z2 | 按站型切换布局、敌对占据、人口与可用服务，记录解放后的新状态 | 入口：部分路径。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 ABANDONED 关闭；部分规则 [CampaignSettlement](../src/main/java/com/opamb/barotrauma/campaign/CampaignSettlement.java) 有无人点建站 | 废弃站布局、清理及回访服务 | 同一节点从占据到恢复后，居民、商店和海图同步改变，反复进站不重复奖励 |

### T　港站、交易与船产

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **T1** 一座站有哪些人和服务 | G1 W4 | 从站型、派系、设施和人口生成岗位，关联地图服务和真实 NPC | 入口：直接操作。实现见 [MissionNpc](../src/main/java/com/opamb/barotrauma/mission/MissionNpc.java) [NpcEntity](../src/main/java/com/opamb/barotrauma/entity/NpcEntity.java) [MapNode](../src/main/java/com/opamb/barotrauma/campaign/MapNode.java)；旧版单机含无军械商反例 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 次要派系、人口补员和特殊商人 | 两种站型地图、现场与交互一致，缺岗位不能从菜单绕过 |
| **T2** 商店报价、库存与共享银行如何交易 | T1 I2 | 按声望等因素报价，校验库存、商人资金、买卖物，扣款与交付 | 入口：直接操作。实现见 [StoreService](../src/main/java/com/opamb/barotrauma/station/StoreService.java) [MerchantStock](../src/main/java/com/opamb/barotrauma/station/MerchantStock.java) [StorePricing](../src/main/java/com/opamb/barotrauma/station/StorePricing.java)；测 [StorePricingTest](../src/test/java/com/opamb/barotrauma/station/StorePricingTest.java)；单机快捷 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 多人抢购最后一件、旧存档、特殊品类 | 同时购买最后一件只成交一次，拒绝不改任何一方账 |
| **T3** 送艇与即时交付由谁兑现 | T2 I3 | 按购买人保存待配送；随出航优先装货架上的箱，按在线和容量走生成箱、落地或保留未送部分 | 入口：直接操作。实现见 [StoreDeliverySavedData](../src/main/java/com/opamb/barotrauma/station/StoreDeliverySavedData.java) [StoreService](../src/main/java/com/opamb/barotrauma/station/StoreService.java)；测 [StoreDeliverySavedDataTest](../src/test/java/com/opamb/barotrauma/station/StoreDeliverySavedDataTest.java)；旧版单机送艇 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 订货者离线、柜满和停服重试 | 核对已购总数等于已送加待送，重试后不重复，任务物与采购物可区分 |
| **T4** 个人、船款和报酬怎样分账 | T2 C1 | 建立个人余额、银行、工资分配、角色权限，迁移现有共享资金 | 入口：部分路径。部分规则 [CampaignState](../src/main/java/com/opamb/barotrauma/campaign/CampaignState.java) 共享银行；[MissionSavedData](../src/main/java/com/opamb/barotrauma/data/MissionSavedData.java) 有旧余额迁移线索 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 个人钱包、权限和工资发放入口待建 | 无权限者不能越权花银行；同单结算一次，两个人及银行的账能复算 |
| **T5** 维护或升级如何改变一艘船 | T2 H2 | 站务订单绑定船身份，修船、船壳/引擎升级与生效状态保存 | 入口：部分路径。部分规则 [MissionActionPacket](../src/main/java/com/opamb/barotrauma/network/MissionActionPacket.java) 有购买处理；测 [EngineUpgradeTest](../src/test/java/com/opamb/barotrauma/ship/EngineUpgradeTest.java)；[StationRepairSavedData](../src/main/java/com/opamb/barotrauma/world/StationRepairSavedData.java) | 正常站务可达性、跨换船升级归属待核 | 普通玩家付费后同条件测出效果，余额不足无变化，读档仍属原艇 |
| **T6** 开局购艇、以后换艇怎样交割 | T2 Y4 H2 | 选择起始艇与资金，停港比较和换艇，划转库存、成员、产权与费用 | 入口：部分路径。部分规则 [StarterSub](../src/main/java/com/opamb/barotrauma/world/StarterSub.java) 固定儒艮；命令 [ShipyardCampaignLauncher](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java)；[站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 正常开局选艇、售艇和交易失败回退 | 买得起才可成交；换艇成功且不同船资产有去向，失败仍能开原艇 |
| **T7** 库存、特价与站点经济怎样跨航次更新 | T1 G3 | 记录各商人货架、余额、价格修正与促销，按世界步更新并保存 | 入口：部分路径。部分规则 [StationStoreSavedData](../src/main/java/com/opamb/barotrauma/world/StationStoreSavedData.java) [StorePricing](../src/main/java/com/opamb/barotrauma/station/StorePricing.java)；测 [MerchantStockTest](../src/test/java/com/opamb/barotrauma/station/MerchantStockTest.java)；[站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 特价与需求品、重访差异及长期收支 | 同站不离港重复开店不补货，世界步后按条件恢复，另一站库存独立 |
| **T8** 战役声望如何改变准入与服务价格 | G1 T1 | 按派系和任务来源更新声望，让商人、诊所、关口读取同一事实 | 入口：部分路径。部分规则 [CampaignFaction](../src/main/java/com/opamb/barotrauma/campaign/CampaignFaction.java) [CampaignState](../src/main/java/com/opamb/barotrauma/campaign/CampaignState.java) [ClinicPricing](../src/main/java/com/opamb/barotrauma/station/ClinicPricing.java)；单机快捷声望与站点 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 次要派系和专属商人门槛的完整接入 | 相同商品在已知声望变更前后按配置计价，同派系站一致，重登保留 |
| **T9** 站内物资归属与违规后果由谁记账 | I1 I2 T1 T8 C5 M2 R1 | T9 持有站/派系归属政策、取用许可、违规事件 ID、见证者、反应阶段及结算去重；I1 持有来源/所有权/赃物属性，M2 提供伤害事实，C5 执行警告、查找/收缴/拘捕或战斗，T8 记声望 | [NpcEntity](../src/main/java/com/opamb/barotrauma/entity/NpcEntity.java) 当前站员不接受正常伤害且无完整移动响应；[StoreService](../src/main/java/com/opamb/barotrauma/station/StoreService.java) 的声望价格不等于盗窃后果；旧 Item.cs 及新版 HumanAIController 的边界见审计 | 第4批 I1/T1 先标归属与许可；第5批 T8 后果接口；第6批 C5/T9 完整响应，区域专属反应第7批。摄像头语义未核清时单列分支待核 | 私人采购可自由移动，站内受限物资按实际见证/许可触发；嵌套容器、转手、归还、重复点击不洗来源不重复扣声望；攻击站员有正确伤害与响应；离场/重登保留应持久部分 |

### Q　合同、设施目标与结算

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **Q1** 谁能在本站发布哪一单 | T1 G1 B3 | 从事件池筛可达路线和完整目标，生成独立报价和过期时间 | 入口：直接操作。实现见 [ColdCavernsMissionEvents](../src/main/java/com/opamb/barotrauma/mission/ColdCavernsMissionEvents.java) [MissionNpc](../src/main/java/com/opamb/barotrauma/mission/MissionNpc.java)；测 [MissionGrantTest](../src/test/java/com/opamb/barotrauma/data/MissionGrantTest.java)；旧版单机 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 未接目标可能使抽中事件无报价；完整事件树待补 | 同站重复对话不复制，切路线只显示目的地相符的有效报价 |
| **Q2** 如何从报价得到有身份的一次任务 | Q1 | 保存合同实例、模板、发站、目的站、持单人和进展，限制勾选数量 | 入口：直接操作。实现见 [MissionSavedData](../src/main/java/com/opamb/barotrauma/data/MissionSavedData.java) [MissionStatePacket](../src/main/java/com/opamb/barotrauma/network/MissionStatePacket.java)；测 [MissionStatePacketTest](../src/test/java/com/opamb/barotrauma/network/MissionStatePacketTest.java)；旧版单机快捷 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 旧 ID、持单人离线和多人同时选择 | 两人争同一实例只接受一次；旧档能找到原目的地，过期报价拒绝 |
| **Q3** 货物交了多少、能否付钱 | Q2 I3 V8 | 生成合同箱与内件清单，按本航次实际货物和有效状况判定、消费、清理 | 入口：直接操作。实现见 [CargoManifest](../src/main/java/com/opamb/barotrauma/mission/CargoManifest.java) [MissionShipInventory](../src/main/java/com/opamb/barotrauma/mission/MissionShipInventory.java) [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)；测 [CargoManifestTest](../src/test/java/com/opamb/barotrauma/mission/CargoManifestTest.java)；单机快捷 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) [冷区任务](ROUND_5_ACCEPTANCE.md) | 缺独立内件耐久、卸载散件及同航次双人复验 | 完整、缺货、持单人离线三例按配置判成败和报酬，残件不用于下次 |
| **Q4** 采矿怎样从切割算到交付 | Q2 W5 I4 V8 | 生成或识别本航次合格矿，切取、拾取、声呐指引和比例上交 | 入口：直接操作。实现见 [PlasmaCutterItem](../src/main/java/com/opamb/barotrauma/item/PlasmaCutterItem.java) [MineralVeins](../src/main/java/com/opamb/barotrauma/world/MineralVeins.java) [MissionProgress](../src/main/java/com/opamb/barotrauma/mission/MissionProgress.java)；测 [MineralRulesTest](../src/test/java/com/opamb/barotrauma/mission/MineralRulesTest.java)；单机快捷 [冷区任务](ROUND_5_ACCEPTANCE.md) | 撤标当前按切空，与拾取语义有差；离线持有待核 | 切掉但未拿、已上艇、旧矿三例分别处理；结算实交、留存可复算 |
| **Q5** 修信标怎样变为长期激活 | W6 E2 N3 G3 V3 | 采集设施电压和主动声呐，分开记录此刻工作、曾上线、离场判定与地图激活 | 入口：直接操作。实现见 [BeaconStation](../src/main/java/com/opamb/barotrauma/world/BeaconStation.java) [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)；测 [CampaignBeaconTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignBeaconTest.java)；单机及双端端局部、快捷离场 [信标](ROUND_4_BEACON_ACCEPTANCE.md) | 双端同航新激活、不同设施和回访 | 关闭发射再离场和维持发射离场分别核账；重访已激活边不重复领奖 |
| **Q6** 讨伐如何确认目标已被消灭 | Q2 Z5 | 按实例登记目标或目标群，订阅死亡和逃失，处理全数/部分完成与清场 | 入口：目标入口待接。接口 [MissionKind](../src/main/java/com/opamb/barotrauma/mission/MissionKind.java) [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java)；生物合同门控关闭 | 真实目标绑定、死亡计数及离场清理 | 目标和同种野怪同场，只给指定目标记击杀，退出重进不重复 |
| **Q7** 沉船打捞怎样交出指定目标物 | Q2 W7 I3 | 在本次沉船实例生成唯一目标物，追踪持有者、回收与交付 | 入口：目标入口待接。部分规则 [MissionProgress](../src/main/java/com/opamb/barotrauma/mission/MissionProgress.java) 有旧黑匣子等路径；[MissionNpc](../src/main/java/com/opamb/barotrauma/mission/MissionNpc.java) 限制普通发布；[站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md)；丘脑依赖亦未开 | 沉船专件、正常发布与回收链 | 从实际发布者领单，在指定沉船取得实物，旧黑匣子和他船物不能代交 |
| **Q8** 结算如何与航次结束对齐 | Q2 V3 T2 | 按实例判成功/失败/放弃，记钱包与声望，处理离线持有人；保存本次结果 | 入口：由玩法或运行时触发。实现见 [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java) 的 settleMissions / settleOffline；测 [MissionSavedDataWalletTest](../src/test/java/com/opamb/barotrauma/data/MissionSavedDataWalletTest.java)；单机快捷 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 重复靠泊、结算途中停服和多合同混合须系统验证 | 同航两份合同可一成一败；重试不会付第二次，银行、货和声望同一结果 |
| **Q9** 护送如何判定乘客是否抵港 | Q2 C4 V3 | 记录乘客、所属艇、存活和目的地，离场时移交或报失 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 ESCORT 关闭；[ColdCavernsMissionEvents](../src/main/java/com/opamb/barotrauma/mission/ColdCavernsMissionEvents.java) 有候选 | 乘客生成、跟随、救援及报酬条件 | 活着到指定站与途中死亡结果不同，乘客重连或重载不增员 |
| **Q10** 遗迹扫描怎样判定目标装置 | Q2 W8 | 绑定设施与装置，验证玩家使用正确工具，按扫描进度完成或失败 | 入口：目标入口待接。接口 [MissionKind](../src/main/java/com/opamb/barotrauma/mission/MissionKind.java) 的 RUIN/NEST；[MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 依赖未开 | 玩家工具、装置状态、扫描进度及离场清理 | 普通玩家到真实遗迹扫描，错装置不计，重访已交任务不重发 |
| **Q11** 清巢怎样核对指定巢穴的目标 | Q2 W10 Z5 | 登记巢穴须清理的目标实例，接收死亡/销毁事件，清点并结算 | 入口：待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 NEST 尚未开放，候选与设施条件见[冷区](ROUND_5_COLD_CAVERNS.md) | 实际生成物的身份与清场条件待接 | 清掉相邻巢无进度；指定目标全部清除才完成一次 |

### V　战役航次与人员转场

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **V1** 谁进入哪一次战役 | G1 W4 H1 C1 | 初次驻站、创建战役/船、生成落点、关联成员，区分老角色重登 | 入口：由玩法或运行时触发。实现见 [CampaignEvents](../src/main/java/com/opamb/barotrauma/campaign/CampaignEvents.java) [StarterSub](../src/main/java/com/opamb/barotrauma/world/StarterSub.java)；测 [CampaignStateTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignStateTest.java)；旧版单机起站 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 晚加入或缺船时与普通新人的差异 | 新档两人都在可达干舱，旧档人员和原有船不被重新初始化 |
| **V2** 怎样从泊位合法开出一个航次 | V1 H2 W4 | 检查原站、路线、成员与泊位，创建航次 ID，移动船体和在线乘员，发布在途状态 | 入口：直接操作。实现见 [CampaignActionPacket](../src/main/java/com/opamb/barotrauma/network/CampaignActionPacket.java) [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)；测 [CampaignSelectionTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignSelectionTest.java)；双预置出航 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 多人同时出航、装配失败与待送单边界 | 空载出航可单独成立；重复点击只创建一趟；装配失败保留原船和港口状态 |
| **V3** 到站、经过无人点和折返怎样分流 | V2 N5 | 只让合法端点结束在途态，移船和人，按结果调用目标结算、世界步和保存 | 入口：直接操作。实现见 [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java) 的 finishTravel；测 [RoundStateTest](../src/test/java/com/opamb/barotrauma/campaign/RoundStateTest.java)；旧 Forge 和旧实机局部 [首航与死亡](FIRST_VOYAGE.md) | 普通权限双人同档连续抵港与折返 | 三类端点各只发生一次对应转场；失败靠泊仍在原航次 |
| **V4** 掉线或晚加入怎样找回场景 | V2 H3 R1 | 保存登艇身份和同船局部落点，检查航次、可站立空间并提供安全回退 | 入口：由玩法或运行时触发。入随登录 [CampaignEvents](../src/main/java/com/opamb/barotrauma/campaign/CampaignEvents.java) [VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java)；双端同航两次重连 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 换航次、高速转向、旧位置封堵和重启分支 | 原舱安全则返回；旧航次或被堵时去当前合法落点，保持当前船和合同 |
| **V5** 死者、旁观者与团灭由谁裁定 | V1 M3 | 区分单人最后一人、多人尚有幸存者、等待/重生队列和全灭超时 | 入口：部分路径。实现见 [CampaignSpectating](../src/main/java/com/opamb/barotrauma/campaign/CampaignSpectating.java) [CampaignDeathTiming](../src/main/java/com/opamb/barotrauma/campaign/CampaignDeathTiming.java) [CrewSpectatorScreen](../src/main/java/com/opamb/barotrauma/client/CrewSpectatorScreen.java)；测 [CampaignDeathTimingTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignDeathTimingTest.java)；旧局部 [首航与死亡](FIRST_VOYAGE.md) | 专服恢复见 R4，多艇增援见 C7；永久死亡角色替换待接 | 分别验一人死、最后一人死、取消排队、轮次间复活；旁观不会产生交付 |
| **V6** 新战役设置怎样与开档相连 | V1 C2 T6 | 将模式、起始资金、艇型、重生设置和船员身份用于创建一次战役 | 入口：部分路径。部分规则 [CampaignDeathConfig](../src/main/java/com/opamb/barotrauma/campaign/CampaignDeathConfig.java) [StarterSub](../src/main/java/com/opamb/barotrauma/world/StarterSub.java)；固定艇及余额 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 可选项和权限未形成完整开局流程 | 两种合法开局各生成一次，读旧档沿用旧参数；非管理者无法另建覆盖 |
| **V7** 海盗或敌艇如何成为可交互对手 | H6 Z2 C5 K3 | 按阵营区分主艇/敌艇，生成敌对艇员、武装和登临目标，结束时分别回收 | 入口：目标入口待接。接口 [MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 PIRATES 关闭；单活动艇 [VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java) | 敌艇控制、敌我识别、靠近登艇与结算 | 两船互相作用仍各自保存，击毁或撤离只清理对应敌方实例 |
| **V8** 带单离港何时装货并接受已选合同 | V2 Q2 T3 | 为成功开始的航次兑现采购，接受已订实例，触发本航矿簇或货箱生成；失败需可重试 | 入口：直接操作。正常驾驶台经 [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java) 调用送货及领单；旧版单机送艇与快捷交货见[站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 在线成员与订货人不同、出航开始后有步骤失败的联合验证 | 空载、不带合同有采购、携合同及采购三例分别对账；重复请求不复制货或合同 |

### R　持久化、迁移与恢复

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **R1** 状态存在哪里、身份怎样保存 | B1 | 战役 SavedData、船核和刚体记录、玩家能力与物品 NBT 分域读写，稳定引用 | 入口：由玩法或运行时触发。规则 [ShipSavedData](../src/main/java/com/opamb/barotrauma/data/ShipSavedData.java) [CampaignState](../src/main/java/com/opamb/barotrauma/campaign/CampaignState.java) [EquipmentProvider](../src/main/java/com/opamb/barotrauma/equipment/EquipmentProvider.java)；测 [ShipSavedDataTest](../src/test/java/com/opamb/barotrauma/data/ShipSavedDataTest.java)；舱水单 [舱水](ROUND_SHIP_WATER_FLOW_20261207.md) | 全域字段与旧档样本覆盖不齐 | 旧档只读副本载入、保存再开后关键身份与数量不变 |
| **R2** 正常停服如何接回运行中的航次 | R1 V2 | 加载航段、船和设备状态，重新接上玩家和未完成合同，不触发结算 | 入口：由玩法或运行时触发。规则 [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java) [VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java)；旧专服重启回归 [首航与死亡](FIRST_VOYAGE.md)；双端在线重连另见 [双端抢修](ROUND_DUO_FLOOD_20261209.md) | 当前版同航中途停服再加入的联合证据 | 在途停服与仅退出客户端分别验，启动后同船同合同继续，无额外付款 |
| **R3** 如何得到可验证的战役检查点 | R1 | 在安全边界保存世界，生成归属该世界的副本，校验、暂存和备份替换 | 入口：由玩法或运行时触发。规则 [CampaignCheckpoint](../src/main/java/com/opamb/barotrauma/campaign/CampaignCheckpoint.java)；测 [CampaignCheckpointTest](../src/test/java/com/opamb/barotrauma/campaign/CampaignCheckpointTest.java)；单/LAN 路径 [首航与死亡](FIRST_VOYAGE.md)；单旧账 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 专服如何发起恢复另列；损坏/无快照明确反馈 | 合法快照可还原，坏档拒绝，保留恢复前副本及既有铁人约束 |
| **R4** 专服团灭后怎样恢复可玩的战役 | R3 V5 | 在专服结算接入授权恢复、退出世界、释放锁、安全替换与重新开放 | 入口：直接操作。专服登录先到战役大厅，4 级 OP 或本地控制台可在团灭后发起恢复，服主或现有启动器重启后，两名船员经大厅重新加入。双客户端通过正常停服续航、团灭、拒绝越权、拒绝坏档或缺档及有效回档。[实现与验收](R4_DEDICATED_CHECKPOINT_RECOVERY.md) | 中断恢复有文件系统测试，真实进程强杀留给 R5 | 船、人、货、任务、钱包和声望回到同一检查点，恢复一次，失败航次零奖励 |
| **R5** 更新或异常中断如何避免账物分叉 | R1 V3 Q8 | 按存档版本验证迁移和跨域提交边界，定位需要重试保护的写入 | 入口：由玩法或运行时触发。部分规则 [MissionSavedData](../src/main/java/com/opamb/barotrauma/data/MissionSavedData.java) [StoreDeliverySavedData](../src/main/java/com/opamb/barotrauma/station/StoreDeliverySavedData.java) [CampaignManager](../src/main/java/com/opamb/barotrauma/campaign/CampaignManager.java)；测 [DrainPumpMigrationTest](../src/test/java/com/opamb/barotrauma/blockentity/DrainPumpMigrationTest.java)；旧账 [站务](ROUND_3_STATIONS_SERVICES_MISSIONS.md) | 转场任一步中断、旧协议字段及重复请求的联合结果 | 旧存档和中断副本各恢复一次；只出现完整前态或已提交后态，奖励、实例与物品守恒 |

### C　角色、职业与船员协作

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **C1** 怎样识别同一个船员 | B1 | 稳定标识玩家、战役角色与本轮受控实体，挂接装备、伤病和登艇信息 | 入口：部分路径。部分规则 [CampaignEvents](../src/main/java/com/opamb/barotrauma/campaign/CampaignEvents.java) [EquipmentCapabilities](../src/main/java/com/opamb/barotrauma/equipment/EquipmentCapabilities.java) [MedicalCapabilities](../src/main/java/com/opamb/barotrauma/medical/MedicalCapabilities.java)；双端原人重连 [双端抢修](ROUND_DUO_FLOOD_20261209.md)；[首航与死亡](FIRST_VOYAGE.md) | 长期角色档与账户 UUID 的分离，供新角色/AI 使用 | 同一人重连能认回角色，死亡换人不继承旧人的临时控制 |
| **C2** 职业与技能怎样影响一次真实操作 | C1 | 生成职业和初始技能，统一查询单个角色能力，接维修、驾驶和加工 | 入口：目标入口待接。接口消费点 [RepairSession](../src/main/java/com/opamb/barotrauma/menu/RepairSession.java) 用固定 40；[VsPilot](../src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java) 写默认驾驶技能 | 缺正常选职、个人技能数据与效果接入 | 两名不同技能者在相同设备条件下有同版规则允许的差异，换人即更新 |
| **C3** 经验、天赋与解锁如何长期保存 | C2 R1 | 按有效行动/任务记经验，授予升级、天赋与配方资格，处理死亡损失 | 入口：目标入口待接。缺；[FabricatorCatalog](../src/main/java/com/opamb/barotrauma/fabricator/FabricatorCatalog.java) 与 [MissionProgress](../src/main/java/com/opamb/barotrauma/mission/MissionProgress.java) 是可接结果，未见完整天赋授予入口 | 进度来源、上限、天赋树、旧角色迁移 | 有效操作只记一次；未解锁者不能使用限定配方，已解锁者重登仍可用 |
| **C4** 人员名册、招募与乘客归属 | C1 T1 | 区分站员、临时护送目标、受雇船员、存活状态与所属艇 | 入口：目标入口待接。部分规则 [NpcEntity](../src/main/java/com/opamb/barotrauma/entity/NpcEntity.java) 为站务；[MissionFeature](../src/main/java/com/opamb/barotrauma/mission/MissionFeature.java) 的 ESCORT 未启用 | 永久名册、招募/解雇与临时乘客生命周期 | 招募一次仅增一员，临时乘客到站离队，死亡及薪酬归正确身份 |
| **C5** 船员能否找到可用工具并到达岗位 | C4 H3 H5 I3 | 生成可通行舱内路径，考虑门梯、积水、防护、目标移动与工具位置<br>**补充职责：**供 T9 调用站员/安保见证与反应动作，沿用真实船/站拓扑；不以商店菜单响应代替 NPC 行为。 | 入口：目标入口待接。接口 [ShipGeometry](../src/main/java/com/opamb/barotrauma/ship/ShipGeometry.java) [ShipBreathing](../src/main/java/com/opamb/barotrauma/ship/ShipBreathing.java) 可提供环境；未找到船员寻路执行链 | 危险回避、不可达诊断、移动船内重规划<br>第6批站员普通、安保、非见证者对照。 | 运动中跨舱取工具；门被封堵时改路或报告，行动不穿壳<br>警告、撤退/追踪、拘捕或交战按锁定规则，受伤及死亡通过 M2，后果仅 T9/T8 提交一次。 |
| **C6** 命令如何变成可接替的工作 | C5 E5 M5 | 建工作队列、岗位占用与取消，调用真人相同的修理/治疗动作 | 入口：目标入口待接。缺；[RepairSession](../src/main/java/com/opamb/barotrauma/menu/RepairSession.java) [MedicalTreatPacket](../src/main/java/com/opamb/barotrauma/network/MedicalTreatPacket.java) 是玩家动作，需抽出授权执行规则 | 命令入口、行为调度、同伴救援与真人接手 | 指派、取消、改派各验一次，真人接手后 AI 停止，耗材只扣一次 |
| **C7** 单人死亡怎样接管存活船员 | V5 C4 | 按模式及名册找可接管角色，转移玩家控制，保留角色自己的装备、病症和身份 | 入口：目标入口待接。部分规则 [CampaignSpectating](../src/main/java/com/opamb/barotrauma/campaign/CampaignSpectating.java) 已有队列；[首航与死亡](FIRST_VOYAGE.md) 载明 AI 接管/穿梭艇延期 | 缺实际切换受控角色的入口 | 尚有合格船员时取得其控制，最后一人死亡时走单人结算/读档 |
| **C8** 多人阵亡者如何乘复活艇增援 | V5 H6 | 按设置和队列生成次艇、分配乘员，接近主艇后归队并清理次艇 | 入口：队列已接，乘艇待接。部分规则 [CampaignSpectating](../src/main/java/com/opamb/barotrauma/campaign/CampaignSpectating.java) 有排队与轮次复活；穿梭艇延期见[首航](FIRST_VOYAGE.md) | 复活队列之后尚无完整穿梭艇运行及回收 | 队友守主艇，阵亡者按配置乘副艇归队；复活和重登不发目的地奖励 |

### Y　船厂与蓝图

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **Y1** 在哪里编辑、谁有权改 | B2 W1 | 隔离船厂维度、地块、所有者、建造者、访客与锁定状态 | 入口：部分路径。实现见 [ShipyardManager](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java) [ShipyardCommand](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java) 已有 invite/visit/lock；测 [ShipyardPlotTest](../src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardPlotTest.java) | 旧船厂说明落后于命令；双人并发权限待证 | 访客可看，建造者按授权改，锁后请求生效范围与角色一致 |
| **Y2** 如何构造、旋转、布置一台设备 | Y1 E1 | 方块/区域编辑、镜像、多格设备、机器内连线、撤销与冲突反馈 | 入口：直接操作。实现见 [ShipyardServer](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java) [ShipyardEditorScreen](../src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java)；测 [ShipyardInteractTest](../src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardInteractTest.java) [ShipyardShapesTest](../src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardShapesTest.java) | 多人覆盖与多方块部分失败 | 一次撤销还原一次逻辑动作，冲突时原结构完整，双方预览与实物一致 |
| **Y3** 何为适航、如何找出错误 | Y2 F1 | 检查连通、水密、设备与体积，形成可定位的认证结果 | 入口：直接操作。实现见 [ShipyardValidator](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardValidator.java)；测 [ShipyardValidatorTest](../src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardValidatorTest.java)；[船厂](SHIPYARD.md) | 大艇扫描开销和“结构认证/设备可开动”的含义须一致 | 故意留洞、缺设备、修好三组分别定位；认证状态随编辑失效或更新 |
| **Y4** 蓝图怎样跨会话保存与加载 | Y3 R1 | 导出结构、校验大小与内部引用、记录版本、作者权限和认证 | 入口：直接操作。实现见 [ShipLibrary](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipLibrary.java) [ShipyardStructureIO](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)；测 [ShipLibraryTest](../src/test/java/com/opamb/barotrauma/world/shipyard/ShipLibraryTest.java) | 旧蓝图、异构设备和导入回滚 | 移位加载后绑定指向新艇，损坏文件保留原地块，无越权覆盖 |
| **Y5** 试航后如何回到船厂 | Y4 H2 | 独立试航场、下水、测试、回泊和中断清理，向战役交付认证蓝图 | 入口：部分路径。部分规则 [ShipyardTestService](../src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java)；命令/船厂面板 [船厂](SHIPYARD.md)；战役入口见 T6 | 异常退出残留和试航资产串入战役待验 | 断线、停服、主动结束后回厂，试航物品不进入战役账 |

### U　玩家界面、通信与视听资源

| 能力项与要解决的问题 | 前置依赖 | 具体开发内容 | 当前实现及证据 | 缺口 | 完成条件 |
|---|---|---|---|---|---|
| **U1** 各分辨率如何准确操作界面 | B1 | 按设计坐标缩放窗口与鼠标，容器继续走 MC 交互 | 入口：直接操作。实现见 [ScaledScreen](../src/main/java/com/opamb/barotrauma/client/gui/ScaledScreen.java) [ScaledContainerScreen](../src/main/java/com/opamb/barotrauma/client/gui/ScaledContainerScreen.java)；测 [GuiScaleTest](../src/test/java/com/opamb/barotrauma/client/gui/GuiScaleTest.java)；单槽位 [容器](ROUND_6_2_INTERACTIONS.md) | 逐面板小屏、不同 GUI 比例及改键 | 改比例后可点中同一控件，关键文字与输入焦点可见 |
| **U2** 玩家怎样选中真正的物件或设备 | U1 H3 B2 | 世界标签、遮挡/距离、目标高亮、服务器二次判定 | 入口：直接操作。实现见 [WorldLabelClient](../src/main/java/com/opamb/barotrauma/client/WorldLabelClient.java) [WorldInteractionTargets](../src/main/java/com/opamb/barotrauma/event/WorldInteractionTargets.java)；测 [WorldLabelLayoutTest](../src/test/java/com/opamb/barotrauma/client/WorldLabelLayoutTest.java)；单局部 [世界标签](ROUND_6_5_WORLD_INTERACTION_LABELS.md) | 运动实船双端、改键与相邻目标误选 | 相邻工具/柜可各自选中，隔墙或远处拒绝，退出后恢复镜头 |
| **U3** 船员如何看见风险、任务和处理结果 | U1 B2 | 按观察者显示目标、氧量、伤情、深度与设备故障，处理优先级和遮挡<br>**补充职责：**呈现来源/受限取用及违规反馈，服务端决定许可。 | 入口：由玩法或运行时触发。实现见 [ObjectiveOverlay](../src/main/java/com/opamb/barotrauma/client/ObjectiveOverlay.java) [BaroHud](../src/main/java/com/opamb/barotrauma/client/BaroHud.java) [CrewSpectatorScreen](../src/main/java/com/opamb/barotrauma/client/CrewSpectatorScreen.java)；死亡 HUD 有旧玩家反馈 [首航与死亡](FIRST_VOYAGE.md) | 跨舱警报、目标去重、初次上船引导<br>第4批归属标签，第6批警告/响应。 | 陌生船员凭画面指出事故舱、缺哪类物资和下一个目标；聊天时仍能读关键计时<br>界面明确区分已购自有、站属受限与紧急例外，拒绝与后果均来自服务端。 |
| **U4** 如何向同伴发出地点和岗位情报 | U3 C1 | 定义消息目标、作用范围、岗位指令与确认；若实现无线电则接装备与电源 | 入口：部分路径。接口 [CrewSpectatorStatePacket](../src/main/java/com/opamb/barotrauma/network/CrewSpectatorStatePacket.java) 有观察名册；MC 聊天可用；未见完整岗位通信 | 船员报告、就近/无线电及条件按原作核查，后续复用命令显示 | 两名分舱玩家分别送达/收不到符合条件的信息，能辨来源和位置 |
| **U5** 模型、音效和翻译怎样接到真实状态 | B3 U1 | 模型/碰撞/骨骼映射、动画与音效触发、照明水雾、文本与缺失资源回退<br>**补充职责：**读取设备/生物权威事件播放声音；音量、距离衰减、静音设置仅影响呈现，不写 N6 感知强度。 | 入口：由玩法或运行时触发。规则 [ModSounds](../src/main/java/com/opamb/barotrauma/registry/ModSounds.java) [TurretRenderer](../src/main/java/com/opamb/barotrauma/client/TurretRenderer.java) [ShipWaterRenderer](../src/main/java/com/opamb/barotrauma/client/ShipWaterRenderer.java)；水效双端 [双端抢修](ROUND_DUO_FLOOD_20261209.md)；维修烟效获确认 [维修](ROUND_6_4_WRENCH_REPAIR.md)；资产约定 [资产交付](ASSET_DELIVERY_CONVENTION.md) | 候选模型的制作、入包、实船方向和最终验收分别追踪<br>第2/3批分验有声源但静音客户端仍被生物听见。 | 每种入包资产在正式入口检验方向、命中、声音/动作时机与本地化，低能见度仍可读<br>双端音效、声呐与 AI 对同源事件一致，不用音效文件存在证明发现逻辑。 |
| **U6** 设备模型怎样参与一次真实交互 | B3 E1 H3 | 把模型朝向、活动骨骼、副段碰撞与可点击部件绑定到同一安装原点 | 入口：由玩法或运行时触发。实现见 [NavigationTerminalRenderer](../src/main/java/com/opamb/barotrauma/client/NavigationTerminalRenderer.java) [JunctionBoxRenderer](../src/main/java/com/opamb/barotrauma/client/JunctionBoxRenderer.java)；资产入包约定 [资产交付](ASSET_DELIVERY_CONVENTION.md) | 逐件核对候选版本、四向放置与移动船命中 | 一个设备四向安装和实船运动均能对准可见部件操作，模型、碰撞、面板指同一台 |

## 从零建设的依赖顺序

下表由每项的直接前置计算。前一层具备最小可调用行为即可启动下一层，同一层没有彼此必须先完成的项目。它回答从空工程先造什么；项目实际已有的能力见下一节。跨层的回归继续运行，例如有真实电源后重测泵和舵，有真实乘员后重测舱氧。

| 层 | 施工范围 | 能力项 |
|---|---|---|
| 1 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | B1 |
| 2 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | B2、B3、W1、H1、M1、R1、C1、U1 |
| 3 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | B4、B6、W2、H2、H5、E1、I1、M3、M4、M6、G1、R3、C2、Y1、U3、U5 |
| 4 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | B5、W3、H3、F1、E2、E7、I2、Z1、G2、G3、C3、Y2、U4 |
| 5 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | W4、W5、W6、W9、H4、H6、F2、F7、E3、E4、E5、N1、N3、N6、I3、I4、I5、I7、I8、K1、Z2、Y3、U2、U6 |
| 6 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | W7、W8、W10、W11、F3、F4、F5、F8、F9、F10、E6、E8、N5、I6、I9、K5、Z3、Z5、G6、T1、V1、Y4 |
| 7 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | F6、N2、M2、K2、Z6、T2、T7、T8、Q1、V2、V5、C4、Y5 |
| 8 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | N4、M5、K3、K4、Z4、G4、T3、T4、T5、T6、Q2、V3、V4、R2、R4、C5、C7、C8 |
| 9 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | M7、M8、Z7、G5、T9、Q5、Q6、Q7、Q8、Q9、Q10、Q11、V6、V7、V8、C6 |
| 10 | 取得这些能力表列明的最小前置；完整入口按实际批次补签 | Q3、Q4、R5 |

一个可单独运行的最小切面是 B1 → W1/H1 → H2 → H3。随后 F1–2 能用静止双舱独验，E2 能用给定电源独验，二者接起来才验带电排水。战役同理：V2 可以空载出航，V8 才把采购和已选合同接到出航；Q3 的送货回归应在存在真实箱子后接入。表中的早层能力可以先验证数据与规则，行内要求正常入口的部分在其真实消费者接入时复验。

## 从今天主线开始的施工顺序

**前三项依次为 N4 实船定点保持、R4 专服检查点恢复、M5 对队友指定部位用药。** 第一项有玩家可感知的漂移历史和当前证据缺口，直接影响船外工作。第二项是可以从代码确认的专服续局断点，影响之后每一种危险。第三项可以在现有伤病、耗材和面板上建立所有救援玩法共用的操作。三者已有最小前置，人员足够时可分别开工。

以下按当前实现分配主责批次。第 0 批表示提取已有接口和回归基线，表中待验边界随消费它的批次复核；它不构成整个系统已完成的判断。其他批次可在直接前置具备后穿插推进，不必等无关领域清单清零。

| 批次 | 主要施工与交付边界 | 主责能力项 |
|---|---|---|
| 0 | 直接复用并固定证据。保留现有干湿舱、焊补、开关门、泵、真实出航和重连记录，先读现有 NBT、包和测试再加调用方 | B1、B2、B3、W1、W2、W3、W4、H1、H2、H3、H4、H5、F1、F2、F3、F4、F5、F6、E1、E2、E5、N1、N2、N3、I1、I2、I3、I4、G1、G2、T1、T2、Q1、Q2、V1、V2、V4、R1、R3、C1、Y1、Y2、Y3、Y4、U1 |
| 1 | 先处理三处明确断点，独立交付；见下节开工单 | N4、R4、M5 |
| 2 | N6 统一声源接入；补通用船上操作与正常出入港：支路、电源、呼吸、装备、医疗上游、物流、普通合同和重启。可先挂试玩 1；试玩 2、3 按文末依赖补齐压力与回收后验 | B4、B6、W5、F7、F8、E3、E4、E6、E7、E8、N5、I5、I6、I7、M1、M2、M3、M4、M6、T3、Q3、Q4、Q8、V3、V5、V8、R2、U2、U3、U5、U6、N6 |
| 3 | 实现首个可信危险：先复现旧 Forge 运动失败，修真实出生/运动，再验伤害与物资消耗，最后接讨伐和中断回归。挂试玩 4 | B5、F9、I8、K1、K2、K3、K4、K5、Z1、Z2、Z3、Z4、Z5、Q6、R5 |
| 4 | 设施与世界步：补站内风险、信标跨人/跨航次状态与边境正常跨界。挂试玩 5 | W6、F10、G3、G4、Q5 |
| 5 | 个人长期状态、经济及信息：接职业、技能、解锁、商人与船款，检验升级效果。挂试玩 6 | I9、M7、T4、T5、T7、T8、C2、C3、U4 |
| 6 | 船产与多人生命周期：先试航和先后换艇，再补双艇、乘客、招募、寻路、命令和增援。分别挂试玩 7、8 | H6、M8、T6、Q9、V6、C4、C5、C6、C7、C8、Y5、T9 |
| 7 | 分区域接入设施和后期生态，放开对应任务与派系剧情，再接终局。挂试玩 9 | W7、W8、W9、W10、Z6、G5、G6、Q7、Q10、Q11、V7 |
| 8 | **第7批及整体验收完成后**，建设种植和宠物、专属获取链与相关天赋/剧情。逐型完成采收或孵化/行为，再验离港、换艇、多人重登、检查点恢复；详见内容批8集合 | W11、Z7 |

今天最早可以并行验证的是单一能力，例如 N4 只需已有驾驶台、动力和声呐。综合出航依赖更多状态，不能用一次快进抵港替代。反之，如果两人货运提前通过，也只给本次实际使用的能力补“正常双人航程”证据，专服团灭、敌人自然生成和职业成长仍有各自的开工单。

## 可分别派发的前三张施工单

以下三项的基础前置在本地主线已有实现，可独立开工。排序依据是玩家影响和已知缺口，不按人天估算。三单均基于 `83317ce`，沿用同一套 Forge、VS2 和协议基线。每单交付差异与代码入口、针对变化的回归结果、正常入口实机证据以及仍未覆盖的分支。若复测表明当前实现正确，验收记录就是有效交付。

每一单可单独转给开发者；稳定接口和正常入口直接复用。排期编号表示此计划的建议，30 秒等观察窗口是验证取样选择，游戏参数仍由同版本机制决定。

### 施工单一　N4　运动中的实船在航点定点保持

[玩家从哪里进入、怎样操作及何时交本人](PLAYER_INTERACTION_PLAN.md#s-hold)

**2026-12-09 双客户端技术验证通过。** 同版专服与两个客户端实测，含航点坐标、刚体速度、保持时刻和乙接舵。结果见 [N4 双端实船验收](N4_STATION_KEEPING_20261209.md)。

**交付目的。** 船长可以把艇停在安全水域，交给队友值守或离开舵位。这个动作被靠近设施、采矿、返艇和驻守复用。旧版有“锁位后仍漂到 20.6 格”的实测，后续协议 66 加入了控制器回归，但只有“正在稳船”的现场记录。12 月 9 日自动航点驱动艇移动的证据保留。[历史实船现象](../PLAN.md) · [后续复测](ROUND_5_ACCEPTANCE.md) · [近期航行](ROUND_DUO_FLOOD_20261209.md)

**给开发者。** 从有电的儒艮驾驶台设一个就近、可通行的静止航点。沿声呐输入、`ShipState.autopilotStep`、`NavigationMotion.physical`、`VsPilot`、`VsThruster` 和客户端模式显示查一轮。同步采样局部/世界目标、核心到目标的水平及垂向误差、刚体平移与偏航角速度、推进与压载输出，以及进入/退出保持的刻。正前方靠近、错过航点需制动和横向已稳但压载仍在调节分开测。若失败，从最早不符的输入、控制、执行或显示层修复；不预设需要换控制算法。[控制器](../src/main/java/com/opamb/barotrauma/ship/NavigationMotion.java) · [驾驶状态](../src/main/java/com/opamb/barotrauma/ship/ShipState.java)

**完成条件。** 两个客户端在同一运行艇上，甲设点、乙观察，取独立服务端位姿。先记下该构建的水平/垂向容差、速度阈值，以及 ShipState 对推进加速度和偏航角速度的附加判断，再对照客户端宣告保持的时刻。达到这些判据后，留一段连续读数与画面，建议观察 30 秒作为测试窗口。确认无持续绕圈和模式虚报，乙能切手动并改变实船运动。另验未供电时界面与实际推进相符。只读日志可记录，传送艇体不能证明定点。交源码/测试/实船三档结果，交给 N5 靠泊、I6 返艇、Q4 采矿和 Q5 信标复用。

### 施工单二　R4　专服团灭后的检查点恢复入口

[玩家从哪里进入、怎样操作及何时交本人](PLAYER_INTERACTION_PLAN.md#s-restore)

**2026-12-09 双客户端技术验证通过。** 上线先进入战役大厅。团灭后管理员在结算处发起恢复，专服安全关闭，重启后两人重新加入。单人和局域网原有路径也通过回归。测试场景、数据对照、模式限制和仍待验证的分支见 [R4 独立验收记录](R4_DEDICATED_CHECKPOINT_RECOVERY.md)。

**交付目的。** 一次全灭后，两名船员有清楚的续局路径。有幸存者时可继续当前航次。专服以 [CampaignLobby](../src/main/java/com/opamb/barotrauma/campaign/CampaignLobby.java) 处理加入与恢复资格，以 [DedicatedCheckpointRestore](../src/main/java/com/opamb/barotrauma/campaign/DedicatedCheckpointRestore.java) 在下次启动时安全替换整份存档。

**给开发者。** 在可丢弃的专服副本，用可识别的船货、钱包、成员和合同创建检查点，然后产生与快照不同的在途状态并全灭。在结算处提供适合专服的授权恢复动作及普通船员等待提示，沿用服务器已有管理权限。先核对专服能够安全释放世界锁的启动/关闭时点，优先复用现有 prepare/install。若必须重启，明确由服主或现有进程管理器重启，以及恢复请求怎样在下次开放玩家加入前一次性完成。为请求绑定世界身份和检查点，处理重复点击、中途重启及失败后的可恢复性。

**完成条件。** 分别测有效快照、无/损坏快照、未授权请求、重复请求，以及世界仍持锁。成功时两名普通船员能重新加入并控制角色，节点、船、货、钱与任务等于同一检查点，团灭航次零奖励。失败时保留可启动的原世界，输出能指导服主行动的原因。正常停服续航与单人/LAN 恢复各做一个回归；已设铁人死亡及硬核限制继续生效。交专服启动方式、两端画面、快照前后字段对照和恢复失败记录。解锁 V5 专服团灭续局、R5 中断验证以及后续高风险遭遇试玩。[既有分支](FIRST_VOYAGE.md)

### 施工单三　M5　同伴针对指定部位用药

[玩家从哪里进入、怎样操作及何时交本人](PLAYER_INTERACTION_PLAN.md#medical-flow)

[最新医疗侧栏的逐项核对、双端实测与本人验收单](M5_MEDICAL_UI_PARITY_20261211.md)

**功能通过，待本人体验复验。** 普通权限双端已实测私有绷带采购、真实摔伤、指定部位包扎、距离、患者切换、最后一份连点、重连及倒地自用拒绝。本人初验反馈需按原作使用 H 打开医疗面板，其余操作正常。入口已改为默认 H，开窗前显示当前绑定和准星所指患者。待本人复验 E 自查及 H 队友包扎，经本人确认后结单。[准星目标提示](TARGET_INTERACTION_HINTS_20261211.md)生理盐水及全身药效对照进入第 2 批基础药品验收。[M5 实机验收](M5_PARTNER_BANDAGING_20261211.md)

**交付目的。** 两人都受伤时，乙能识别甲的伤处、用自己的绷带止甲的出血，知道接下来是否仍需处理失血。它是工程事故、舱外受伤和战斗救援的共同前置。现有包已检查距离、维度、目标存活、施救者行动能力和药品来源；已有部位药效与治疗单测。首要工作是把实际伤源、患者、部位、消耗者及两个视角接成可复验的一次操作。[治疗请求](../src/main/java/com/opamb/barotrauma/network/MedicalTreatPacket.java) · [诊断请求](../src/main/java/com/opamb/barotrauma/network/MedicalRequestPacket.java) · [药效状态](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionContainer.java)

**给开发者。** 先锁本轮原作版本，只复核本例用到的出血、失血和绷带规则。复用一种普通生存伤源，从 `MedicalEvents.onLivingDamage` 跟到患者部位、强度变化和原版伤害处理；再从正常医疗面板跟到 `MedicalRequestPacket`、`MedicalTreatPacket`、治疗条目、施救者物品扣除和双方快照。使用两名普通船员，给自己与队友制造可区分的伤势；由乙选甲、选部位、使用一份药。记录服务端患者 UUID、部位、时间、药前后强度和药数。场景若用调试造伤，只能佐证分支，另留一次正常伤源的操作。[现有伤源规则](medical/bleeding-sources.md) · [医疗桥接](../src/main/java/com/opamb/barotrauma/medical/bridge/MedicalEvents.java)

**完成条件。** 药只从乙扣一次，作用在甲选中的部位。用相同伤源的未治疗对照或逐刻服务端记录，区分自然衰减、止血和既有失血；另一部位及乙自己的伤势按原规则演变。再验越距请求、倒地者不能自行用药、换目标时不沿用旧患者画面。若上游部位映射或病症演进确有差异，限定修复到阻断本例的最早一步并补对应回归。交两端正常操作、服务端记录和旧底表差异。后续倒地救回、港口诊疗、战斗急救、AI 救护可直接引用这条能力；本单无需先实现全部高级病症。

## 九轮试玩如何挂接到能力之后

以下保留上一版编号。若某行依赖缺实现，先派对应能力单；若依赖具备，只补缺失的综合实测。联调出现差异时回到最早写错状态的能力项。

| 试玩验收 | 先具备或复核的能力 | 综合观察 |
|---|---|---|
| 1 双人货运 | T1–3、I3、Q1–3、Q8、V8、V1–4、N1/3/5、R1–2 | 甲领单乙订货，A→B 正常靠泊、实账、重启后乙接舵。空载无任务、重复靠泊和离线持单分别作反例。手动驾驶即可验本轮 |
| 2 遇险后继续 | H3–5、F1–9、E2/5、M2–6、V4–5、R2–4 | 关门、补洞、抽水和同舱重连引用已验结果；新证据集中在发现危险、救人、专服团灭恢复。幸存者抵港与全员团灭分开计账 |
| 3 守船与出舱作业 | N3–4、I4–8、F8–9、W5、Q4、U2–3 | 甲真实守位，乙取装备、出气闸、取矿、返艇；留存、交矿及用于加工的部分能盘点 |
| 4 真实威胁 | Z1–5、K1–5、H4、M2–5、R4 | 合法自然遭遇的预警、规避或反击、伤损处理和离场。观察同一事件再次登录的状态；不开讨伐单也能验自然遭遇 |
| 5 完成寒冷深穴 | G1–4、W2–6、Q5/8、V2–4、N1/5、T2–3 | 同档获得财力或声望、激活信标、入关，跨界后恢复操舵；已有快捷结算与跨界记录只补其跨过的步骤 |
| 6 人和船的成长 | C1–3、T4–5/7–8、I9、M7、R5 | 跨多个航次对比两名角色的真实操作效果、钱归谁、船的升级和低资金时的恢复能力 |
| 7 造船、换船与经营 | Y1–5、E1/7、T5–6、V6、R1–2/5 | 编辑、校验、试航、购换后带队跑一单，对账旧艇、新艇和船员；先后换艇可独立于双艇同场能力交付 |
| 8 招募、下令与增援 | C4–8、H6、M3/5、V5、R2 | 运动船内 AI 能领工作、找工具、被真人接替；单人失去角色和多人复活艇回归走各自配置 |
| 9 深海、剧情与结局 | W7–10、G5–6、Q6–7/9–11、Z6、V7、R5 | 后续群系逐个见到独有地形、危险、收益和剧情后果；单档能走到终局并在目标版本恢复 |

验收材料沿用项目已有格式：记录构建、种子、角色、船与航次身份，给出正常玩家操作、服务端权威值、自动化覆盖和实际看到的两端表现。只有在生效规则、网络边界或目标体验发生变化时，才扩大已通过部分的重测范围。


## 2026-12-11 职责补齐与跨系统验收

六个旧遗漏分别落到 W11、I6、B3/I7/I8/I9、M5/M8、Z7、G5。新增 N6/T9 解决跨域状态无人持有的问题。所有新增职责是施工计划，既有证据只复用原来明确的场景，本轮未运行游戏、编译或自动验收。

- **声音链**：E3/E6 发布设备状态 → N6 保存权威瞬态声源 → N3 主动/被动探测与 Z3 物种感知分别读取 → Z2 生成、Z3 运动/Z4 攻击执行 → U5/U3 呈现。声呐主动脉冲由 N3 发布 N6，N6 不依赖 N3 的实现；Z3 的最后目标记忆不写回声源。读档后根据实际运行设备重建瞬态声源，不能恢复过期脉冲。
- **站内链**：I1 保留物品来源 → I2 转移事件 → T9 许可、见证、违规事件及去重 → C5 人形行为/M2 伤害 → T8 派系/站点声望 → T2/M7/G4 读取后果。合法买卖由 T2/I2 改权属，单纯搬动或嵌套不会洗白。允许取用、违法持有、当轮被取走是不同状态。
- **第8批**：W11 持有植株，Z7 持有宠物；I 域持有种子/卵/食物等实物，H/V 交付随艇局部位置与转场上下文，R 复核唯一恢复。第7批整体验收不要求它们通过；全项目全部范围验收则必须等第8批完成。
- **具体反例、来源差集及排期原因**：[内容依赖审计](content/DEPENDENCY_AUDIT.md)。各内容必须同时满足全部适用功能、合法来源、必要同步/保存；类别不能仅按主体机制的早批次宣告完成。
