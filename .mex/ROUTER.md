---
name: router
description: Session bootstrap and navigation hub. Read at the start of every session before any task. Contains project state, routing table, and behavioural contract.
edges:
  - target: context/architecture.md
    condition: when working on system design, integrations, or understanding how components connect
  - target: context/stack.md
    condition: when working with specific technologies, libraries, or making tech decisions
  - target: context/conventions.md
    condition: when writing new code, reviewing code, or unsure about project patterns
  - target: context/decisions.md
    condition: when making architectural choices or understanding why something is built a certain way
  - target: context/setup.md
    condition: when setting up the dev environment or running the project for the first time
  - target: patterns/INDEX.md
    condition: when starting a task — check the pattern index for a matching pattern file
  - target: patterns/add-ship-block.md
    condition: when adding a new submarine hull block
  - target: patterns/blockbench-modeling.md
    condition: when building a `java_block`-format model in Blockbench, or debugging an existing Java block model (purple-black textures, UV out of 0–16, item icon showing a block projection)
  - target: patterns/build-submarine.md
    condition: when designing, redesigning, visually inspecting, or verifying built-in or procedural submarines using ShipyardBlueprintDsl, ShipyardBlueprintVerifier, and tools/shipyard_blueprint_render.py
  - target: patterns/deliver-model-asset.md
    condition: when delivering a Bedrock-format asset that ships a .geo.json (prop / item / creature / GeckoLib block)
  - target: patterns/cthulhu-post-processing.md
    condition: when adding or tuning a Cthulhu-gaze visual preset or its shader
  - target: patterns/developer-tools.md
    condition: when adding a creative-tab debug item, screen, or server-validated edit packet
  - target: patterns/debug-ship-water.md
    condition: when a ship is dry, flooding incorrectly, or missing water visuals
  - target: patterns/ship-fluid-field.md
    condition: when changing in-ship flooding, water-box generation, pump auto thresholds, or debugging water inside hull walls / dry room treated as ocean
  - target: patterns/debug-hull-damage.md
    condition: when hull durability, damage bars, welding, or breach-on-zero-HP behavior looks wrong
  - target: patterns/run-tests.md
    condition: when building or running the verification layers
  - target: patterns/training-dummy.md
    condition: when working on the training dummy / balloon inflation stations, their respawn lifecycle, advanced HP variants, or the right-click settings panel
  - target: patterns/turret-aim-modes.md
    condition: when changing turret aiming modes, turret camera/input mixins, muzzle-based ballistics, tracer particles, the aiming station / turret binder remote takeover, turret model/spec modularity, or the impact reticle HUD
  - target: patterns/original-fidelity.md
    condition: when restoring a gameplay rule from the original Barotrauma — pinning the reference version, reading original data/source, listing differences from the mod's player entry point, three-tier acceptance, or deciding whether a deviation needs approval
  - target: patterns/publish.md
    condition: when publishing changes (走流程 / /publish) — art-only checks and direct main push, or general MEX bookkeeping and PR
  - target: patterns/psychosis.md
    condition: when tuning the Psychosis Editor, local hallucination director, ten client-only effects, or their lifecycle/render seams
  - target: patterns/vs2-physical-ship.md
    condition: when launching, docking, or debugging a VS2 physical ship
last_updated: 2026-12-11
---

架构/内容入口：[系统施工](../docs/COOP_SYSTEM_CONSTRUCTION.md) · [内容计划](../docs/CONTENT_IMPLEMENTATION_PLAN.md) · [批准决定](../docs/APPROVED_DECISIONS.md) · [2026-12-11 缺口与排期审计](../docs/content/DEPENDENCY_AUDIT.md)。当前近期顺序 N4 → R4 → M5；种植 W11、宠物 Z7 在第7批整体验收后进入第8批。


# Session Bootstrap

If you haven't already read `AGENTS.md`, read it now — it contains the project identity, non-negotiables, and commands.

General code/shared-tool tasks read this file fully. Art-only tasks use the entry below and need not load the unrelated handoff, module roadmap, architecture or Current Project State sections.

## 美术任务入口

先运行 `python tools/asset_delivery.py status <资产目录>` 获取短状态，再按任务读 `.mex/patterns/deliver-model-asset.md` 或 `publish.md` 的相应分流。规则见 `docs/ASSET_DELIVERY_CONVENTION.md`，建档/迁移才查 `docs/ASSET_VALIDATION.md`。事实从资产提取，validation 是唯一验证摘要；无需默认加载详细审计、内嵌图片、其他资产或历史版本。

## 交接快照（2026-11-16）

仓库根 `STATUS.md` 顶部是最近的舱室水体交接。以下是「2026-11-15」的 PR #61 交接：
哨站服务 + 关卡洞窟网络 + 电力/采矿/装备批次在 PR #61
（`feat/outpost-batch-20261115`）等 CodeRabbit 复审；PR 的修复在独立 worktree
`barotrauma-pr61` 完成，主工作区还有未验收的电池/修理改动，**本地 `main` 还没 pull**。
本文件以下只保留长期项目状态。

## 合作者下次开工提醒：先读模块还原路线

开工前请阅读 [潜渊症八大模块协作路线](../docs/BAROTRAUMA_MODULE_ROADMAP.md)。它结合官方 Wiki 与仓库现状，包含白话职责、完整子步骤、首轮交付、接口边界及夜间 `/goal` 模板。

先与人类确认认领的大模块和共同基线，再开始实现；路线不是已分配任务，也不是已完成功能清单。不同模块使用独立工作目录，先约定公共接口，避免各自重造或同时覆盖船、水、供电、伤病等核心系统。方案内精确原作数值仍须逐项核实。

这是随 Git 分享的开工阅读入口，不是自动通知；合作者获取包含本提醒的提交后才能看到。

## Current Project State

- **雷素燃料棒与携带辐射**。普通棒保留 ID。挥发性棒耐久 400、额定燃料值 150，剩余 1～40 点可回填。铀、钍、雷素和挥发性雷素燃料棒正常燃尽后均在原槽位留下无辐射的空燃料棒。造船厂不把空棒计为燃料，保护模式保留空棒并只向空闲槽补给。空棒可加工、拆解或装填四种燃料棒，装填挥发性棒需要 1 空棒、1 钍和 1 雷素块。服务端按 `barotrauma:radioactive` 标签每件每秒对携带者施加 1 点辐射病，受装备减免。见[配方与复测说明](../docs/VOLATILE_FULGURIUM.md)。
- **精神错乱 M1+M2 本地十通道幻觉切片（2026-12-11，零协议变更，协议保持 79）**：新增开发者物品 `psychosis_editor`、580×350 `ScaledScreen` 编辑器（选中高亮 + 悬停摘要）、十套零撞车情景预设（含 `INSTRUMENT_DRIFT` 与不锁自衰的 `DECAY_CYCLE`，切预设 2–3.5s 暖机首触发）、十通道语境导演器（含 `phantom_brownout` 假灯光电压跌落与 `phantom_telemetry` 假仪表读数）与 25 项定向测试。所有幻觉只在本机运行、零真实状态写入、不抢 `PostChain`、默认强度 0% 静默启动。M3 医疗病症与联机同步待后续展开。详见 [计划](../docs/PSYCHOSIS_PLAN.md) 和 [工作流](patterns/psychosis.md)。
- **N4 实船航点保持（2026-12-09，协议 78）**。控制器持续用引擎制动，按固定质心目标分离平移和偏航，并用船核心实际位置判定保持。儒艮专服双端验证正前方接近、越点制动及单独调深各 30 秒，乙接舵能改变实船航速。见 [N4 双端验收](../docs/N4_STATION_KEEPING_20261209.md)。

- **双人航行抢修（2026-12-09，协议 78）**。儒艮生存副本从驾驶台出航，专服双端核对门流、命中顶甲、格栅、供电排水及两次在途重连。战役按航次和船 ID 恢复安全的舱内落点，并在登录时接上随船拖拽。焊接发生在乙离线期间时，重登同步的破口为零。见 [双人实机验收](../docs/ROUND_DUO_FLOOD_20261209.md)。

- **舱水结算（2026-12-07，协议 78）**。破口按实际海侧状态进水，舱门压差和满舱溢流共用门格预算，泵按本步电网结算。逐舱水量变更标脏，破口气泡读取同步的实际强度。沿用 #117 的分层水量缓存与水包按需发送。见 [舱水验收](../docs/ROUND_SHIP_WATER_FLOW_20261207.md)。
- **舱内水效与补洞（2026-12-07）**。通海外门沿开口平面合成海色，舱水快照以 100 ms 过渡，水花按落水路径和接收水面生成。焊枪按命中方块的船体归属修理。见 [水色与门洞](../docs/water-visual-20261206/README.md) 和 [水花与气泡](../docs/water-particles-20261207/README.md)。
- **全模组性能与优化缺陷全面审计及修复（2026-12-06，任务分支 `perf/optimization-audit-fixes-20261206`，协议升至 **73**）**：
  - **新增诊断工具**：静态审计脚本 `tools/audit_optimizations.py`（7 类高发隐患自动扫描）与 JUnit 5 压测/缺陷回归套件 `OptimizationAuditBenchmarkTest`。
  - **高危缺陷修复**：修复 `SonarBlockEntity`/`NavigationTerminalBlockEntity` `Long.MIN_VALUE` 溢出永久跳过扫描、`UnderwaterSurvival` 多人共享 `pressureAccumulator`、`ShipWaterRenderer` 视锥外未拦水流 FBO 抓帧、`ShipWaterMaterial`/`FlashlightRenderer` 未排空前置 GL 错误锁死后处理与异常泄漏 FBO、4 类机器 BE 缓存废弃 `ShipState` 引用、`HullDamageRenderer` 高帧率/暂停粒子爆炸与资源重载 Sprite 失效、`ShipyardStructureIO`/`ShipyardLibraryServer` 并发写竞态、`ShipState.waterBoxesFor` 缓存跨重载投毒、`ShipFluidField` 抽干零漂移、`DeepSeaChunkGenerator.cachedWorldSeed` 与 `ShipyardClient` 跨线程非 `volatile`，以及全部跨世界/登出/停服静态引用与集合泄漏（`UnderwaterEffects`/`CratePreviewOverlay`/`ItemSubSlotOverlay`/`ClientVesselCache`/`InstrumentItem`/`BagManager`/`MedicalEvents`/`ShipyardTestService`/`PowerPanelState`/`ItemBuoyancyEvents` 等）。
  - **核心热路径实测收益**：`ShipState.buoyancyWaterRatio` 3×/tick `4.36 -> 0.005 ms`（**871×**）、`ShipFluidField.tick` `5.32 -> 0.30 ms`（**17.7×**）、`CoilgunHitbox.collisionShapes` `1.37 -> 0.15 ms/门`（**9.1×**，无炮塔维度 O(1) 短路）、`ShipWaterStateBuilder.build` 儒艮 `8.14 -> 1.18 ms`（**6.9×**）且大船降级 `28.39 -> 4.91 ms` 并消除 `12,640` 次无效 `fullCube` 查表、`ShipGeometry.scanShip` `23.08 -> 6.40 ms`（**3.6×**）、`RouteTerrain.column` `0.99 -> 0.38 ms/区块`（**2.6×**）、`ShipWaterMesh.update` `connects` 回调 `1,316 -> 219/帧`（**6×**）；同步将 `ShipCores` 改为按维弱引用注册表、`MineralVeins` 改为 `ChunkEvent.Load` 延迟落块（消除起航同步生成区块）、`MissionInstance` 改为无锁 `volatile RouteSnapshot`、`DeepSeaChunkGenerator` 跳过纯水域段三重写入、`HammerheadCollision` 增加段级纯空气粗筛、`LightTextureMixin` 提升 `dimCabin` 出 256 循环、`ItemEntityRendererMixin` 缓存模型 `minZ`、`VesselPalettePacket` 调色板去重与上限校验（协议 73）、`TurretBlockEntity`/`PowerPanelState`/水面包脏检查与维度收敛。
- **造船厂交互重构与全面审查加固（2026-12-05，任务分支 `feat/shipyard-interact-polish-20261205`，协议升至 **68**）**：在协议 67 基础上合入造船厂全新入口与交互体系（`ShipyardTitleMenu` / `ShipyardLaunchOverlay` / `ShipyardTransitionOverlay` / `ShipyardInteractPacket` / `ShipyardCampaignLauncher`）、诊断修复预览与执行（`ShipyardRepairService` / `ShipyardRepairPacket`）、结构日志与分步回滚（`ShipyardLogPacket` / `ShipyardEditPacket` action 5–8）、多方块属性面板（`ShipyardBlockPropertyScreen`）、教程演示与动画（`ShipyardManualDemo` / `ShipyardAnim` / `ShipyardBuiltins` / `ShipyardMetrics` / `ShipyardTestScenario`）及区块票据管理（`ShipyardChunkTickets`）；同步完成三轮深层审查全部 P1/P2/P3 修复（主控 BE 快照无损旋转、批次/异步保存代次隔离、10 分钟过期写锁、防刷掉落与预算节流、单格修复与空气覆盖安全校验等）。详见 [docs/SHIPYARD.md](../docs/SHIPYARD.md) 与 [docs/MULTI_HARNESS.md](../docs/MULTI_HARNESS.md)。
- **基础交互 6.2（儒艮箱架已实机复测）**。箱子货架右键优先取命中层，空层取最近的有箱层。双手持栏被占用时箱子留原层。儒艮生存样本已验证取箱、打开取出有损耗的工具、放回和再取。柜子继续使用 Minecraft 槽位操作。双手栏采用方案 A。E 背包空光标右键直接开箱，使用按下时的原版槽位命中。协议 68 修复物理船同一按键收到原版和模组两次货架交互，以及世界高度误判货架层号；出航存档副本通过第 1、4 层取放和邻架落地箱拾取。见 [基础交互盘点](../docs/ROUND_6_2_INTERACTIONS.md)。
- **工具耗材 6.3**。氧气瓶与焊接油箱使用手绘 16×16 贴图和标准物品模型。旧脚本 tools/gen_textures.py 会覆盖氧气瓶贴图，重新生成时需保留手绘版本。耗尽保留罐；每秒喷射扣 1 点，即使对空。儒艮生存副本已验证具名罐保存重登和完整更换，切割机空氧气瓶可取回。生存 E 背包按住拖动可合成同种半满罐，供给罐回原位。焊枪及切割机的占用耗材格单击交换整罐，旧罐回光标。原作 1.15.34.1／27058199，模组协议 69。见 [工具耗材验收](../docs/ROUND_6_3_TOOL_CONSUMABLES.md)。
- **物品提示与随身箱**。物品提示显示名称、说明、耐久和适用箱包的文字汇总。生存 E 背包的随身箱默认在左侧显示真实槽位，可拖动标题栏，右键可复位。被面板部分盖住的格只裁剪重叠部分。耐久合成支持箱内拖放和箱子／快捷栏之间的双向拖放。生存抱箱对空气右键打开 E 背包，协议 70。原作 1.15.34.1／27058199。见 [随身箱实装](../docs/ITEM_TOOLTIPS.md#当前交互物品栏左侧的随身箱)。
- **扳手维修与损坏泵冒烟 6.4**。协议 71。儒艮小型泵生存客户端走通提示、丢掉最后一把扳手、拾回续修和修满。人工快捷验收确认小型泵和压载泵均从 1% 修到 100%，小型泵三次中断都从原值继续。泵在 15–50% 发普通烟、0–15% 发浓烟，端点包含。客户端烟团宽高放大至 1.6 倍，玩家已确认调整后的烟效。原作 1.15.34.1／27058199 的配置、实机证据及待验证项见 [第 6.4 轮验收](../docs/ROUND_6_4_WRENCH_REPAIR.md)。
- **机械损坏冒烟补齐**。协议 72。共 14 种现有设备按原作各自阈值与粒子类别配置。引擎在 80% 开始发黑烟，反应堆在 50% 发黑烟，电气设备在 50% 发细烟和另外一类灰烟，制造机等沿用 15% 和 50% 两个端点。制氧机接入外力扣耐久。原作带供电和耐久的潜水装备架在当前模组仍是普通储物容器。见 [机械覆盖与人工复验](../docs/ROUND_6_4_WRENCH_REPAIR.md#现有机械的冒烟覆盖)。
- **世界互动标签 6.5**。协议 75。按住左 Alt 释放鼠标并显示带连线的物件名称。距离按用户批准的 Minecraft 规则，生存默认方块 4.5 格、实体 3 格。服务端用同一规则重算点击目标的距离与遮挡。原作参考 1.15.34.1／27058199。见 [原作依据和人工验收流程](../docs/ROUND_6_5_WORLD_INTERACTION_LABELS.md)。
- **潜水服取用与归架 6.6**。协议 76。新儒艮气闸旁提供一套潜水服及备用氧气。用 `2H` 携带、`DS` 穿戴，单击占用的 O₂ 子格换瓶。供氧与报警读取实际内瓶，耗尽留瓶。生存客户端快捷复验确认具名瓶换出后回光标，断电归架余量不变，恢复供电后同一只内瓶增加余量。原作参考 1.15.34.1／27058199。见 [潜水服验收步骤](../docs/ROUND_6_6_DIVING_SUIT.md#人工验收)。
- **双手占用与潜水服反馈 6.7**。协议 77。抱箱时选中快捷格仍保存原工具，实际主手由 `2H` 占用。柜前空隙跟随舱水位，关闭门和舱内门不再被算成船壳破口。O₂ 子格按实际瓶容量显示向下取整的百分比。头灯在舱内和水下都随视线左右及上下转动，平视水平向前。光束按原作贴图前沿换算为 3.8 格，实机可辨认距离待复测。新潜水服模型尚未推送。见 [第 6.7 轮实测与复测步骤](../docs/ROUND_6_7_DIVING_EQUIPMENT.md)。

- **寒冷深穴边境（第 6 轮，已实测单人快捷到站后付费及跨界加载）**。协议 67，联盟与分离派均在本派声望达到 20 或船员银行支付 2,000 后开放本站锁边。第一条跨界边直接加载山脊群系的冷区过渡预设。见 [边境机制](../docs/ROUND_6_BORDER.md) 与 [整章连续性](../docs/COLD_CAVERNS_CHAPTER_ACCEPTANCE.md)。

- **寒冷深穴任务与遭遇（第 5 轮，已复核人工快捷结算）**。协议 65 的普通站发布按事件分支抽取。四个货运模板按实例交付物件，九个采矿模板按航次来源和实际量结算。实机 #259 交付 344/344 件、到账 960，#1033 交付 287/328 件、零报酬，均使用快捷靠泊。已确认 #776 放置 4 个主路铀矿。完整正常航程和进阶自然生成仍待核对。详见 [第 5 轮验收](../docs/ROUND_5_ACCEPTANCE.md)与[原作查证](../docs/ROUND_5_COLD_CAVERNS.md)。

- **寒冷深穴信标站（第 4 轮，已实机局部验收）**。协议 64 分开缓存固定设施与物理船的水面和耐久。已有海图连接接入冷区反应堆模板、途中副目标、离场时实际传输结算和世界步发展。固定样例种子 20261130 的 #63↔#76 为 Morko，#0↔#49 为无信标对照。原作 1.15.33.2，Steam build 26920098。覆盖范围、日志和实机步骤见 [第 4 轮验收](../docs/ROUND_4_BEACON_ACCEPTANCE.md)。

- **站点服务与合同（第 3 轮，阶段通过，待补正常航程、重登和联机验收）**。站型与统治派系用于海图、服务 NPC、商人价格和合同条件。新合同独立保存模板和目的节点，历史数字 ID 兼容。协议 61。单人快捷对接已实测，76 马克差额已定位到恢复采购前的检查点。原作 1.15.33.2 核对及账目见 [本轮记录](../docs/ROUND_3_STATIONS_SERVICES_MISSIONS.md)，剩余实机验收见 [双客户端步骤](../docs/ROUND_3_ACCEPTANCE.md#双客户端正常航程与重登)。

- **普通锤头煞撞船**。用船芯定位船，只要正前方有可达外板即可起冲。起冲前用整身扫掠确认至船板的路线，再在最多 12 格的助跑距离内逐刻加速；近板找角度时按慢游处理。撞上完整板时卸去朝板的速度，保留沿板余速，躯干领转时游速方向每刻最多转 6°，沿弧线向外退开，击穿残板后可继续顶入破口，受阻当刻即可接入撤退。结构撞击由同一冷却门控制，脱困后接续新的撤退方向，读档恢复冷却中的撤退方向。冷却期间撤退和脱困路线受离船方向约束，VS2 船用当前船位更新。普通追船的前行和转向同时被船板挡住时直接脱困。起冲与命中共用同一个头部接触扫掠。撞前受阻时保持朝向，横移或倒游找空间。三节尾骨随实移距离摆动。四根爪臂各有两节受限关节，服务端按加速度、转身和撞击更新并同步给渲染器。船边有障碍时使用扫掠和脱困。见[原作与实测](../PLAN.md#2026-11-28-普通锤头煞撞船行为复核)。
- **锤头煞尸体**。死亡后保留实体和四格物品栏，右键打开，默认 G 键抓放（可改键，松手时无需对准尸体，协议 52）。拖拽从点到的身体部位拉动尸体，死亡时保留余速，头尾短暂反向屈动后松弛，四根爪臂继续按惯性衰减；尸体保留贴图原色。沉降和拖拽使用整身地形与船壳碰撞。尸体物品随存档保存，旧尸体的 `CorpseLoot` 自动迁移。任务锤头煞随远征结束清理。
- **自带维度的实验提示**。深海、造船厂和试航维度按稳定条目注册，创建和打开常规模组世界时不会因这三个维度弹出实验设置提示。其他维度与实验功能继续走 Minecraft 自身的生命周期判断。

- **造船厂增量迭代与全面审计修复（2026-11-29，任务分支 `feat/shipyard-20261129`；协议升至 **51**）**：在上一条基线之上完成实机试玩反馈迭代、第一人称建筑工具套件与全量 P0/P1/P2/P3 审查修复：
  - **编辑器 UI**：`ShipyardEditorScreen` 改为贴边悬浮 HUD（`PANEL 740×416`），四个工作页签（建造/组件/校验/设置），主题（墨绿/雾幕/深铁）、透明度、网格强度/半径、标尺/接线/诊断/舱室着色等偏好落盘 `config/barotrauma-shipyard-settings.properties`（`ShipyardSettings`）。组件页支持滚动与删除自定义预设；底栏「舱室预设 / 剪贴板」独立切换；Alt 连绘在切工具或悬停 UI 时自动停止。
  - **视角（2026-11-29 互换）**：**左键拖动 = 1:1 平移，中键拖动 = 轨道旋转**（Shift+中键仍可平移；左键/中键短按仍分别是拆除/吸取），右下角 XYZ 轴球旋转不变；拉近下限 1.5 格。`ShipyardClient.orbit` 从任意正交视图自动切回透视再旋转；镜像中心改 `Math.floorDiv` 对齐负坐标，剖面区块刷新覆盖实际船体包围盒（限 `±10` 区块），粘贴预览越界标红。
  - **第一人称建筑工具套件**：`ShipyardFirstPersonController` + `ShipyardFpToolWheelScreen`（自适应 `G` 键 8 扇区圆形工具轮盘：单块/魔杖延展/替换刷/直线/实心框/空心框/框删/连线，支持 `Ctrl+滚轮` 参数调节、射程 `6/12/20/32`、空中放置）+ `ShipyardInventoryScreen`（原版式鼠标抓放/交换，`E` 键打开）+ 双套 9 格快捷栏（`Alt` 轻按/滚轮切换与平滑滑轨）。造船厂内 `mayfly`（旁观模式自动切回并在离场/登出/重生时恢复）。
  - **校验、脚手架与船只管理**：校验跟踪琥珀呼吸高亮；`ShipyardManualScreen` + `ShipyardKeybinds`（拒绝保留键与冲突互换）；临时脚手架（`YELLOW_STAINED_GLASS`，保存自动过滤，不计入船体/校验）；`ShipyardLibraryScreen` + `ShipyardLibraryActionPacket` 新增 action `6–9`（`NEW_PROJECT`/`SAVE_AS_NEW`/`DUPLICATE`/`RENAME`，协议升至 **51**），导出目录移至 `barotrauma/shipyard-exports/`，加载校验剥离外部 `blocks[].nbt` 危险字段并限制单格 NBT 体积。
  - **服务端安全与试航加固**：按 `masterPos` 精确解析多方块归属（修复单格拆除误删相邻批量多方块），两阶段删除修复多方块撤销；大面积清场走 `PlotClearTask`（8192 格/tick + `PLOT_GENERATION` 代次取消）；试航改为 `PendingLaunch` 两阶段发射、登出/停服自动停泊清理、重登滞留自动送回船厂，`/barotrauma ship vs dock` 在试航维联动 `ShipyardTestService.stop`；`/barotrauma shipyard leave|plot|status` 对非 OP 玩家开放。
  - **去怪与去雨**：`shipyard.json` 群系改 `minecraft:the_void`；`ShipyardChunkGenerator.getMobsAt` 返回空；`ShipyardManager` 拦截并清理非训练人偶/NPC 的 `Mob`；`LevelFluidGuardMixin` 在造船厂/试航维度恒定无天气。
  - **验证状态**：新增 `ShipyardValidatorTest` 与 `ShipyardShapesTest` 边界用例，全量 L1 单测与 `build -x test` 通过。详情见 `docs/SHIPYARD.md`。
- **水泥墙（2026-12-04）**：四款水泥墙使用加权放置差分、装甲板耐久和混凝土破坏音效。白平滑水泥墙沿用旧注册 ID `smooth_cement_wall`，灰色平滑款使用 `gray_smooth_cement_wall`。见 [装饰墙方块约定](../docs/DECOR_WALL_BLOCKS.md)。
- **独立造船厂系统（2026-11-27，任务分支 `feat/shipyard-20261126`）**：
  新增独立编辑维度 `barotrauma:shipyard` 与试航海水维度 `barotrauma:shipyard_test`（`ModDimensions`、`ShipyardChunkGenerator`），每玩家独立地块（`ShipyardSavedData`、`ShipyardPlot`、`ShipyardManager`、`ShipyardCommand`）。客户端编辑器 `ShipyardEditorScreen`（`640×360` `ScaledScreen` 悬浮 HUD）提供 12 种建模/连线工具（单块/`Alt` 连绘、填充、方壳、椭球艇壳、舱壁、直线、替换、框删、复制、剪切、旋转翻转微调粘贴、编辑器内连线绑定）、舱室预制件、分类方块库、Y 轴剖面（`ShipyardSliceMixin`）、舱室分区 3D 着色、多方块虚影与朝向箭头、问题优先校验卡（含压载%/发电负载/引擎预算与点击定位）、Gizmo 轴向视角。服务端支持原子撤销/重做、镜像对称、大船防抖校验（16 tick）、跨存档船库 `ShipLibrary`（`SCHEMA=2` 记录 `ownerUuid`/`ownerName`/`verified`）及试航分批清场（`>16384` 格每 tick 8192 格），`ModNetwork.PROTOCOL` 升至 **49**。详情见 `docs/SHIPYARD.md`。
- **舱内微光、儒艮供电与玩家界面复核（2026-11-26）**：舱内中性光图混合调整至 0.105（名义 20/255）。儒艮引擎 600 kW、堆 3000 kW，导航终端含两颗 5 kW 背光。电池按可用输出并联分担，最后 1 kW·min 按余量降充电速率。电池面板显示实际有功流量和断线，配电箱面板区分本地电压与全船读数。已装配物理船允许从单台引擎直接设置正反推力，舵台接管会清掉本机设定；水泵有独立启停。协议 **41–42**。玩家界面按机电仪表、物资与战役服务、人体诊断重新布局，维修段保留在设备面板下方。详细证据见 [PLAN.md](../PLAN.md)。

- **电磁枪实体碰撞与直连储能（2026-11-26）**：复用炮管分段形状阻挡角色移动；实体碰撞根据炮管与船体姿态生成。电池和电容可混接到原作的五个输入位置，检查瞬时输出再分摊单发耗电。旧单电容连接迁移。见 [炮塔实现](patterns/turret-aim-modes.md#电磁枪炮管选取)。
- **电磁枪炮管选取与亮度工具清雾（2026-11-26）**：炮座维护随炮身运动的交互实体，船体遮挡与距离由服务端复核。炮台绑定器可直接点炮管。亮度调节器普通右键开面板，Shift/Ctrl + 右键直接切海雾。见 [炮塔实现](patterns/turret-aim-modes.md#电磁枪炮管选取) 与 [开发者工具](patterns/developer-tools.md)。
- **电磁枪实装（2026-11-26）**：用户确认保留 R9 原尺寸。装弹器、电容、潜望镜通过炮台绑定器分别连至炮身，VS2 装配迁移用相对坐标。独立弹体、确认后坐/枪口特效，潜望镜 HUD 显示实际电量和弹箱，协议 43。入口见 [炮塔实现](patterns/turret-aim-modes.md#实装电磁枪-barotraumacoilgun)。
- **电磁炮俯仰射界**。R9 电磁炮加大朝安装面的俯仰角，甲板装可向下瞄 20°，吊装可向上瞄 20°。服务端炮角与客户端潜望镜共用同一规格。
- **深海亮度面板 + 无限夜视 + 训练设施图标（2026-11-26，任务分支 `feat/vanilla-lighting-toggle-20261126`）**：
  F7 与原亮度调试器合并为右键面板：模组/原版光照模式、模组环境底光 0..100%、原版环境底光 0.00..0.20、
  原版模式是否还原雾与水体、单独关闭海雾、一键无限夜视（`NightVisionPacket`，协议 40，服务端只认创造/权限 ≥ 2）。
  原版模式放行原版光图并补回 0.1 环境底光，跳过手电后处理、黑雾与深海水体绘制。四个训练设施 item 模型
  追加 8×8 dummy/balloon 牌匾，亮度调节器换专有 16×16 图标；block 模型不变，贴图由 `tools/gen_item_icons.py` 生成。
  420 项单测全绿；面板与图标已实机确认。细节见 `patterns/debug-lighting.md`、`patterns/training-dummy.md`。
- **训练人偶/气球充气台 + 炮塔命中反馈（2026-11-25，任务分支 `feat/training-dummy-advanced-20261125`）**：
  新增 `training_dummy_station` / `advanced_training_dummy_station`（台座 1 格 + 人偶 1.5 格 = 2.5 格；
  普通 1 血、高级默认 50 血且无 10 tick 受击间隔）与六向吊挂、沿朝向占 2 格的 `balloon_dummy_station` /
  `advanced_balloon_dummy_station`。BE 用 UUID 认领 + NBT 重生计时，拆台才删实体；高级台右键设置面板
  调血量 1..200 / 自发光 / 重生间隔 0..10 秒（保存即关闭 + 动作栏确认，设置落 NBT；只改间隔/自发光不回血，
  死亡中的实体不套设置，倒计时中改间隔按死亡时刻重排）。炮塔命中反馈改由服务端 `TurretHitPacket` 确认
  伤害后才播（普通命中白色随机角指针、击杀黄色 45° X，独立图层、连段升双线），不再由客户端弹道预测触发。
  协议 33→36（34 = TurretHitPacket、35 = DummySettingsPacket、36 = 设置版本）。`tools/gen_training_dummy_texture.py`
  生成 4 张 64×64 实体贴图。细节见 `patterns/training-dummy.md`。全量单测通过；面板改版后的实机复核待用户。
- **水流可视化 + 泳姿/门/流体审查修复（2026-11-22，任务分支 `feat/water-flow-visuals-20261122`，PR #81）**：
  水面改 `ShipWaterMesh`/`ShipWaterFlowMesh`/`ShipWaterMaterial` + `shaders/core/ship_water`，
  `ShipWaterStreams` 按实际流量画下落/侧门溢流（协议 26/27）；`AirOceanSwimmer` + `EntitySwimmingMixin`
  拆分浸没与疾游，`VsPlayerCollision` 用 VS2 实际碰撞形状测试站立姿态。CodeRabbit 20 条审查全部处理：
  门 `WATERTIGHT` 改为“运动 + 水密”（水只关不开、手动关门清 `motionHold`、门洞通行轴过滤、
  记录所有关闭门格）；`ShipClearance` 泳姿迟滞（测量与状态解耦）；破口进水去掉重复除洞数、
  溢流按出口平分守恒、粗化水盒按“舱+层”拆、多船干湿遍历所有候选核心、方块船水包带源维度
  （协议 29）、视锥外不重建网格、粒子共用预算、`bodyWater` 增量更新。全量 **414 项测试全绿**。
  参考 `patterns/ship-fluid-field.md`。已知遗留：#3 无折射时无浸水提示、#5 `client/` 直接引用 VS2
  `ShipTransform`、#9 飞溅/冲击点未共用网格落点。

- **逐格流体场水系统 + 潜望镜/超级电容器（2026-11-21，任务分支 `feat/water-fluid-field-20261120`，PR #80）**：
  新增 `ship/water/ShipFluidField` 逐格流体场（密封舱室优先成 body、连海空腔单列、门走 `DoorLink` 限速、
  整舱归平），删除旧的 `ShipPocketWater`；船内水盒改由流体场生成，`ShipWaterStateBuilder` 用整格方块判定
  跳过墙/地板（水盒不再画进舱壁），并给没有水盒覆盖的舱内格补干燥 bbox（货舱不再被当海里）。薄水层波幅
  同时受天花板净空与水深限制，贴地水面不再干湿闪；排水泵自动模式改滞回阈值（≥0.1 起抽、≤0.02 停）。
  新增 `periscope`（+ `periscope_stand`）与 `supercapacitor` 三件 GeckoLib 设备：潜望镜右键接管 48 格内最近
  炮塔、必须有底座；超级电容器未绑定接线盒时不出力也不充电。炮塔镜头改由服务端下发世界坐标锚点
  （船坞坐标 `VsPilot.assemblyToWorld` 换算），修复潜望镜里只有深海/方块内部。与 PR #78 合并后
  `TurretStatePacket` 同时带 `fromStation` 与 `controllerPos`/`cameraAnchor`，`TurretBlockEntity` 同时保留
  `operatorAnchor`（站台）与 `controllerPos`（潜望镜），`PROTOCOL` 升到 **25**。386 项单测全绿；
  细节见 `patterns/ship-fluid-field.md`。实机验收进行中（用户已报 8 条新现象待修）。

- **炮塔瞄准站 + 炮台绑定器 + 模块化（2026-11-20，任务分支 `feat/turret-station-20261120`）**：
  新增 `turret_station` 瞄准站（BE 存 `TurretPos`、NBT/客户端同步、右键由服务端校验后 `enterFromStation`）
  与 `turret_binder` 炮台绑定器（两端绑定/潜行解绑；手持时扫站台 BE 画连线，准星 64 格指向已绑定方块时
  用 no-depth 脉冲描边另一端）。炮塔 BE 新增临时 `operatorAnchor`：站台接管不限距离但每 tick 校验站台仍绑定，
  站台拆除/改绑立即退出；进入/强制退出状态包直发占用者（128 格外也能激活）。`TurretStatePacket` 新增
  `fromStation`（协议 18→19），客户端据此决定命中预判是否包含操作者本体。玩家伤害改为所有存活玩家候选：
  直连炮塔排除自己、站台接管包含站台身体；创造模式原版免疫时走 `MedicalEvents.applyDirectDamage`
  按近战通用规则注入病症（12 HP → 躯干钝器伤 36 + 50% 出血 60）。模块化：`TurretSpec` 统一
  尺寸/轴心/炮口/相机/俯仰窗口，`TurretModels` 统一图集/cube/UV，`TurretRenderer` 只做旋转/后坐/淡出；
  `masterPos()/at()` 为 2×2/3×3 预留主方块解析，当前 1×1 为 no-op。`TurretSpecTest` 锁死旧几何，
  全量 344 测试通过。参考 `patterns/turret-aim-modes.md`。已知限制：绑定距离名义不限，但相机在炮塔本体位，
  客户端炮塔区块未加载时会退出；瞄准站只支持落地放置；换模型/2×2/3×3 需同步方块形状/放置。

- **炮塔水下炮弹特效 + 右键瞄准 + 三段式模型（2026-11-18/19，已合并 `628589f`）**：新增 `TurretShotFx` 八槽位弹道状态机（连发不互相覆盖，低帧率兜底）、水下能量核心 + 气泡尾迹、跨水面气泡、按 `HitKind` 分支的命中特效（生物血雾/金属碎屑/破口吸泡/舷窗碎片/船内结构碎屑/海床冲击环 + 地波/打空）、`TurretHud` 命中标记与中心点删除；控制改为**右键瞄准（FOV ×0.55、灵敏度 ×0.35）+ 左键开火**，跟随炮塔瞄准时鼠标十字 alpha 降至 35%。协议号仍为 18（无新包）。2026-11-19 重做三段式模型：固定底座走方块模型，水平旋转基座与俯仰炮管由 BER 绘制；512×256 瓦片图集每个 cube 独占一块，三套涂装共用几何（`art/models/turret_20261119/`）。支持地板/吊顶/四面墙挂载：墙面贴墙法兰 + 竖向短颈、吊顶贴顶法兰 + 细主轴，世界 yaw/pitch 与操作保持一致；BER 按组做近处淡出，固定底座不参与。参考 `patterns/turret-aim-modes.md`。已知限制：命中特效与 hitmarker 仍是客户端预测，服务端没有瞄准散布；服务端 aim() 每 tick 6° 滞后、`TurretFirePacket` 不带开火角度；粒子仅操作者可见。

- **炮塔原型三模式（2026-11-17，已合并 `44c3eec`）**：`feat/turret-prototypes-20261117` 新增 `turret` / `free_aim_turret` / `tracking_turret` 三个独立方块（共用 `TurretBlockEntity`、四个网络包、`TurretRenderer`、`TurretHud`，放在开发者工具页签）。服务端权威限速瞄准（120°/s）+ **以炮口为起点**的 hitscan（`PIVOT_Y=0.75`、`MUZZLE_LENGTH=1.14`，射程 48、10 tick 冷却、12 伤害）；客户端本地落点预判与自定义细粒子曳光 `barotrauma:turret_tracer`（`quadSize=0.03`，去掉火焰/烟/炮口闪光）；跟随模式的落点括号按被命中物体的屏幕投影尺寸缩放（上下短、左右长）。协议号 17→18。参考 `patterns/turret-aim-modes.md`。已实机调过三轮手感；L1 与实机结论见 PR。已知限制：粒子束仅操作者可见；原型无弹药与音效资产；自由瞄准光标仍是屏幕像素直控。

- **哨站服务 + 关卡洞窟网络 + 电力/采矿/装备批次（2026-11-15，PR 待审）**：工作区累积的未提交改动一次性提交到 `feat/outpost-batch-20261115` 并开 PR，已于 2026-11-17 合并（`1a5b2af`）。内容：① 哨站服务——商人/医生/站务员三个独立 NPC，商店真实库存/商人余额 5000/±5%/补货、三标签（购买/出售/潜艇）、购物车数量选择、购买确认两个交付选项（立即获得 / 起航时送至潜艇，`StoreDeliverySavedData`）、医疗诊所原作收费公式；② 关卡地形——`RoutePath` 大洞窟网络（主航道随机上下+左右游走、侧隧道可挂侧隧道、洞室、`distanceToNetwork`）、`LevelType/LevelParams/LevelSelector`、`RoundState` 持久化；③ 电力——`PowerGrid`/接线盒/配电界面/螺丝刀；④ 采矿与装备——`MineralVeins`、矿脉方块、等离子切割机、玻璃潜水服、物品浮力；⑤ 配套任务/船只/渲染修正。`./gradlew test --offline` 272 项 0 失败（47 个测试类）；客户端未起，实机验收待用户。细节见 `docs/OUTPOST_SERVICES.md`。本地 `main` 仍在 `77009a7`，`origin/main` 已到 `7de2fc5`（多个美术提交）；本地 `feat/outpost-batch-20261115` 还停在 `6a07c48`，主工作区有未提交的电池/修理改动，**还没 pull/ff**；要拉需先提交或暂存那批改动。

  **第四轮 CodeRabbit 修复（`6a07c48` 之后）**：电力面板改为服务端按玩家记录目标身份（维度 + 盒子坐标 + 坐标系），`bind`/`refresh` 不再按“坐标处有没有方块实体”重猜坐标系；`build`/`bind` 查询前先 `hasChunkAt`，客户端坐标不会触发同步区块加载；快捷打开面板同时扫描活动物理船和附近方块船，取最近的有效接线盒（物理船不再全局屏蔽方块船）；玩家退出时清面板会话。因并行电池任务正在改 `PowerPanelState.java`，本轮修复在独立 worktree `barotrauma-pr61` 里完成，主工作区未动。

  **第五轮（`64985dd`）**：`ShipCores.coresNear` 列出附近所有核心，快捷面板遍历每艘方块船（跳过已装配物理船，含 yardOffset 已换算但 probe 未就绪的兜底），不再只认最近核心；`core.state()` 为空时先 `rescan(level)` 再取接线盒，避免读档后打开面板 NPE。

  **outside-diff 补修（审核暂停期间）**：`VsPilot.toWorld` 改读已加载船句柄（`view`），不再用装配快照坐标；`PowerPanelState.build/send` 接收打开请求已选中的船并记进会话（`refresh` 复用），方块船找船半径统一 64 格；矿脉切割进度条不再因船壳映射失败被吞。**仍欠**：靠泊位移后 `PowerBox` 绝对坐标换算（Heavy lift；`PowerBox` 存的是装配坐标，靠泊后 yardOffset 重置，旧绑定会失配，尚未改）。

  **第六轮（`04dc30d`）**：面板会话改存船核心坐标，`refresh` 按核心取当前 `ShipState`（rescan 出新对象后不再显示旧设备表）；`fixtureCut` 按装配生命周期清空（launch/dock/dropStale/reset）；靠泊吸附只搬真正在舱内的玩家和 `TAG_PINNED` 任务货（世界坐标逆变换回装配坐标查 `interiorCells`）。

  **full review 批次（`361011b` 之后，20 条）**：诊所包区分首次打开/刷新（协议 14）；接线盒操作文字本地化 + 面板高度自适应 240 高窗口；接线盒宽限 setChanged、按盒高判泡水；`ShipMover` 平移保留重绑定（坐标随位移）；水密门/舱口遇 `SEA_BODY` 连线保持关闭；切割按整套拆三格舱口、只掉一次、射线跳过 `BREACHED` 船壳；`interiorCells` 改查真正船内格、靠泊乘员不再用 32 格球预筛；全船负载跳过断开支路；门/舱口自动化按船身份换算坐标；商店车行数上限统一 64 并提示；快捷面板只认同维度物理船；面板绑定后直接读 BE 绑定显示；物品浮力用完整干湿链；`LevelSelector` 改读 `LevelParams`。

  **第二次 full review（`a802289` 之后，11 条 + outside-diff + nitpick）**：旧存档关卡锚点/间距持久化（`RouteLevel.anchorX`、`RoundState.levelSpacing`，旧档回退 192/1024）；`CampaignManager.restoreRoute` 统一读档/启动/tick 三处恢复；接线盒 tick 用 `VsState.isPhysical` 判归属、方块船用原始坐标；矿脉密度改 `floorMod` 模数（不再用不连续位掩码），邻列矿脉用邻列 `floorY`；旧焊接购买价对齐商店 150 防套利；切割射线穿过打开的舱门/舱口、并加 `player.mayBuild` 权限检查；`ShipMover` 保留接线盒耐久 NBT；反应堆警报用 `effectCenter` 世界坐标；声纳矿脉点可作自动驾驶目标。

  **第三次 full review（`b08b508` 之后，3 条 + nitpick）**：声纳目标选择套用 `drawCloud` 的 `depth >= camDistance`，相机背后的矿脉不再能被点成自动驾驶目标；切割器在矿脉/舱门分支前调用 `ForgeHooks.onBlockBreakEvent` + `blockActionRestricted`（只在换目标后的第一次应用触发，拒绝时清进度）；旧存档活动槽位改按保存的 `anchorX` 认站（`siteSlot`/`siteXAt` 精确匹配活动锚点与出发站，`inRouteZone`/`inMiningZone` 强制包含活动槽位），补 1024 间距槽位 2/3 单测；`LevelParamsTest` 删恒真断言并补 `veinModulus` 边界（零概率 baseline×4、极大概率 128）。

  **第四次 full review（`f3a07ff` 之后，3 条）**：`onUseTick` 改看三态 `CutResult`（CUT/MISS/DENIED），拒绝目标保留 `allowed=false` 记录到换目标，按住被拒方块不再每 2 tick 重发 `BreakEvent`；`inRouteZone`/`inMiningZone` 保持 base±1 候选、活动槽位单独补查并去重（旧槽位 100 时不会遍历 50 个中间槽位）；`siteXAt` 先认活动锚点/出发站再套默认 `|z| <= 64` 过滤，南北出发站（z 可到 ±1600）也能识别，补对应断言。

  **第五次 full review（`fc8e028` 之后，10 条 + outside-diff）**：舱口水密判定取左/中/右三段最大水量（三格下可能是两个舱）；接线盒按船体几何归属选核心（不再只认最近核心）；反应堆 `effectCenter` 先判 `VsState.isPhysical` 再换算警报/烟雾坐标；诊所与商店界面文字全部改 `Component.translatable` 并补 `zh_cn`/`en_us` 键；`resetShipRuntime` 先清 `MissionInstance.routeLevel`（单人换世界不重启 JVM）；切割器只在命中格真属于物理船时走 `VsState.tryCut`，三格舱口整套拆除且只掉一个；`maxWaterFraction` 只看直接相邻水体（不再经 `pumpBody` 穿墙，新增 `AutomationWaterTest`）；`StoreService.sellCart` 拒绝任务货箱；`ROUTER.md` 交接入口指到 STATUS 顶部的 2026-11-15 节。

  **第六次 full review（`8ae8635` 之后，10 条 + 10 条 minor）**：`resolveShip` 改按 `isPhysical` + 船体几何归属选核心（泵/门/舱口/反应堆共用）；泵欠压停转；舱口外海连线三段都查；接线盒面板 `PowerStatePacket.open` 区分打开/刷新（协议 15）；诊所 7 行不压按钮、零价治疗不再误报余额；商店出售行带物品 ID 并由服务端校验、提交后锁定到下一快照、减号 0 也消费；物理船切割补映射后世界坐标的 `BreakEvent`/`blockActionRestricted`（拒绝保留记录）；三格舱口/两格舱门整套拆除只掉一个；声纳矿脉去重只让本次可见邻居抑制并先查区块；矿脉进度 6 tick 超时；`OceanEnvironment` 用物理船实时逆变换判断舱内；`terrainSeed(level)` 从 `RandomState` 补算；采矿需求累加、预加载按航线长度采样；`RoutePath.distanceToNetworkExcluding` 修正测试；透明潜水服改自定义配方 `ModRecipes` 保留子格氧气瓶。跳过物理船靠泊 `PowerBox` 平移（用户明确先不动电力）和 `openAt` 同列分离区间（需改生成器单区间 API）。

  **第七次 full review（`64c7c4e` 之后，16 条 inline + 2 条 outside-diff）**：接线盒按缓存的归属核心取当前 `ShipState`；`CampaignManager.startTravel` 用深海维度 + 出发站船核心调 `StoreService.deliverPending`；船壳血条先按距离截断，再与矿脉血条合并；`StoreStatePacket.open`（协议 16）区分首开/交易刷新；潜艇出售单行上限 64；诊所 `ClinicActionPacket.maxPrice`（协议 16）校验玩家确认价；切割器舱口逐格查类型、拒绝窗口按住续期、物理船权限缓存带玩家 UUID；`ShipMover` 保留舱口自动模式 NBT；`MissionInstance` 航道缓存用关卡快照锚点、相同关卡提前返回；矿脉候选深度 `ceiling-floor` 修正（旧公式恒负，中间候选从未生成）+ 簇数按需求量下限；`PowerPanelState.bind` 校验设备在 `consumerInfos()`；`DrainPump.assemblyPos`/反应堆上报坐标按 `isPhysical`；声呐 section 先按 Y 区间剪枝。

  **第八次 full review（`2afa0ec` 之后，9 条 + 1 条 outside-diff）**：`HatchBlock`/`BulkheadDoorBlock` 开合改用 `DrainPumpBlockEntity.resolveCore` 重扫归属核心（不再固定 16 格扫描）；接线盒面板每行显示设备坐标；`MineralVeinClient` 只接受本地玩家写入/复位；`PowerPanelState.corePosFor` 按船体几何选核心；`ShipMover` 同时搬舱壁门自动模式 NBT；`ShipState.tickMovement` 用 `engineSupplyFactor()`（每台引擎按实际电压，8 台上限）；物理船熔毁判定改 `VsState.isPhysical`；海底矿脉要求 `touchesAir`。**跳过**：物品浮力在物理船上的方块查询坐标 —— 需实机确认 VS2 世界方块可查性，且当前没有已验证的世界→装配逆变换 API，留待客户端验收。

  **第九次 full review（`c07454e` 之后，13 条 + 1 条 nitpick）**：`docs/OUTPOST_SERVICES.md` 协议更新到 16 并注明出售只收主背包 0–35；`PowerBindPacket` 成功/失败都回刷新，接线盒按钮不会永久禁用；商店提交 3 秒超时解锁；`PlayerSneakEdgeMixin` 改用只判物理船的 `isInsidePhysicalShipCompartment`；`SonarPingPacket` 按声纳/玩家归属解析物理船；`ShipGeometry.collectHull` 增加设备谓词，孤立接线盒不再抢走最近船体（新增回归用例）；靠泊搬人/货改用 `dx - (now - assembledPos)` 的完整位移；`sellCart` 限主背包槽、`resolveItem` 拒绝 AIR；商店/诊所提示全部 `Component.translatable` 并补双语键；`RoutePathTest` 增加中心线高度断言。**跳过**：出生站矿脉预加载耗时（需实机 profile）、旧区块矿脉产量保证（需产品层提示方案）。

  **第十次 full review（`5240cb0` 之后，11 条 + 1 条 outside-diff）**：商店出售列表按 `Inventory.INVENTORY_SIZE` 截断；服务器重置同时复位 `routeOutposts`；切割 `canBreak` 后补发 `ClientboundBlockUpdatePacket`（创造模式不再把矿脉显示成空气）；采矿 READY 后矿物不足退回 ACTIVE（新增 `MissionSavedData.markActive`）；`SonarPingPacket` 物理船判定补舱室/船心距离并排除附近方块船；`VsPilot.adopt` 的 `scanShip` 补 `isShell` 谓词；`shipContainers` 要求柜子落在 `bodyOf >= 0` 的舱室/连海空腔；`LevelParams` 槽位注释改 1024；客户端潜行保护用 `VsPilot.isInsideCompartment` 同步水面盒兜底；`SonarScan` 采样网格向上取整覆盖射程边缘。**跳过**：`fillFromNoise` 已提交任务在 `setRouteLevel` 切换后仍可能读新关卡 —— 需要把 RouteLevel/RoutePath 快照穿透 SeaTerrain 与生成器整条调用链，属结构改造，留待下一轮。

  **第十一次 full review（`07f394f` 之后，11 条 + 1 条 outside-diff）**：舱壁门水密判定同时查上下两格通海与水量；`JunctionBoxScreen` 宽度按窗口收缩、设备坐标单独一行；商店提交超时保持锁定并显示“结果未知”（避免重复交易）；`ItemBuoyancyEvents` 记录接管物品，离开扫描范围恢复重力；切割器在船壳每次扣耐久前和设施完成时复查 `canBreak`，整套设施任一格被拒就不拆；`SonarPingPacket` 的 `physical` 解析结果贯穿 `hullForSonar`/`coreWorld`/`geometryCore`/数据包标志，附近核心只参与距离兜底消歧；商店货柜改用 `tracksHullBlock` 判定；`DockingBay.sitesNear/siteAt` 单独补查旧布局活动槽位（旧槽位 5 锚点 25120 可查），新增 `legacySlotFiveSiteLookup` 回归。**跳过**：矿脉批量预加载（需异步/分 tick 改造）、`fillFromNoise` 关卡快照穿透（结构改造）。

  **第十二次 full review（`ee432c1` 之后，7 条）**：`MissionInstance.paramsForColumn` 先按保存锚点 + `SeaTerrain.levelInfluence` 认领活动关卡，生成器矿脉密度不再因旧间距反推错槽位（新增 `legacyAnchorColumnParams`）；`VsPilot.launch` 的 `clearFixtureCut`/`PowerPanelState.clearAll` 移到“已有物理船”拒绝之后；`ModShipBlocks.isEquipment` 纳入 `SMALL_PUMP`（接线盒+小型泵设备块不再抢船壳，新增回归用例）；`SonarPingPacket` 物理船只用 `VsPilot.state()`，不再接受附近方块船核心；切割器船壳分支在 `startingCut` 前补 `denied()`，拒绝窗口内不扣耐久；`ItemBuoyancyEvents` 用 `hold/release` 精确跟踪接管物品，修复 `CONTROLLED` 永为空；`HullDamageEvents` 按爆炸所属船分流（`VsState.isPhysicalWorld` 装配包围盒 + 核心身份），旁边方块船熔毁仍走船壳耐久。**跳过**：矿脉批量预加载、`fillFromNoise` 关卡快照穿透。

  **第十三次 full review（`d71d2fc` 之后，8 条）**：商店分类下发稳定 id（`medical/diving/tools/fuel/container`），客户端按 `store.category.*` 双语显示；物理船三格舱口删除前逐格查 `BreakEvent`+`blockActionRestricted`，任一格被拒整套保留并留进度；`VsPilot` 新增只增不减的 `knownInteriorCells`，切掉外壁舱口后靠泊吸附仍认得房里的人/任务货（几何重扫会把破洞舱的 interior 清空）；三种矿脉加入 `mineable/pickaxe`；`OceanEnvironment.isInsidePhysicalShipCompartment` 先查 `VsSupport.available()`，未装 VS2 不加载 `VsPilot`；物品浮力接管标记写入掉落物持久 NBT，`EntityJoinLevelEvent` 重建跟踪，且只还原自己打的标；`HullDamageEvents` 改为物理船按空间相交独立结算后再处理方块船（最近核心不再能否定物理船伤害）；`StoreScreen` 补键盘焦点（Tab/方向键/Enter/空格的标签、行、提交三层）与旁白，购买确认弹窗支持左右+Enter。**跳过**：矿脉批量预加载、`fillFromNoise` 关卡快照穿透。

  **第十四次 full review（`fc6648` 之后，7 条）**：`SonarScan` 地形点预留 `VEIN_POINT_RESERVE=512`，地形表面点 ≥4096 时矿脉金点不再整批丢失；`MissionProgress.itemById` 改 `BuiltInRegistries.ITEM.getOptional`（DefaultedRegistry 的 `get` 对未知 ID 返回 AIR）；`ItemBuoyancyEvents` 跳过没有本处理器标记的无重力物品，`release` 只还原带标记的；`HullDamageEvents` 去掉只含平移的装配包围盒粗筛，恢复 `VsState.active()`（旋转后的船首爆炸不再漏结算，`damageExplosion` 内部按 `shipToWorld` 判命中），同时删除 `VsState.isPhysicalWorld`/`Probe.coversWorld`/`VsPilot.PROBE`；商店旁白焦点行读实际已选数量；`MedicalClinicScreen` 补键盘焦点（Tab/方向键/Enter）与旁白；`HatchBlock`/`BulkheadDoorBlock.setPlacedBy` 调 `ShipCores.refreshNearby`（重扫附近核心 + 物理船几何，新门格不再漏出舱室/水量）。**跳过**：矿脉批量预加载、`fillFromNoise` 关卡快照穿透。

  **第十五次 full review（`8aa5843` 之后，8 条 + 1 条 nitpick）**：商店出售列表过滤任务箱（空箱也带任务标记，服务端整单会拒，普通商品会被连坐）；`StoreScreen` 面板宽/高/可见行按 GUI 尺寸收缩（320 宽窄屏不再把左半边画到屏幕外），数量 −/+ 控件改按面板右边对齐、绘制与命中共用 `quantityMinusX/quantityPlusX`；等离子切割机氧气改按成功应用次数结算（每 10 次扣 1 点，MISS/暂停不清零，堵住“在扣氧 tick 前移开准星”的免费切割）；`canBreak` 补 `level.mayInteract`（出生点保护，安全审查 Major）；潜行防掉边的物理船分支在客户端改读同步水盒 + 客户端船逆变换（专用服务器客户端也生效，方块船显式排除，新增 `ShipWaterRenderer.isInsidePhysicalCompartment`）；`ShipGeometry.Result` 增加 `equipment` 集合与 `owns()`：船壳选择仍排除设备块，但船内独立接线盒/小型泵仍被 `tracksHullBlock` 认领（新增两条回归）；靠泊搬人/货改用船体逆变换映射（偏航非零不再把人放到错误舷侧，`dockRestorePoint`）；`MissionInstance.publishRoute` 一次写锁原子发布 RouteLevel + 两端哨站标记（`restoreRoute`/`startTravel`/服务器复位都改走它）；`DockingBay.activeSites` 用保存的槽位间距/出发距离；`RoundStateTest` 补实例锚点迁移与往返。**跳过**：`restoreBlocks` 的 PowerBox 坐标平移（用户明确先不动电力）、矿脉批量预加载、`fillFromNoise` 关卡快照穿透。

  **第十六次 full review（`994bde4` 之后，13 条）**：`JunctionBoxBlock.setPlacedBy` 调 `ShipCores.refreshNearby`（新盒子不在旧几何里时 `tracksHullBlock` 会一直拒绝，设备拿不到供电）；从无人航路点续航时“送至潜艇”的交付锚点改取活动物理船的船坞核心（`VsPilot.corePos`→`toYard`），否则 `shipContainers` 扫不到货柜；VS2 船查询/逆变换移到 `ship/vs/VsClientCompartments`（`client` 包不再直接引用 `ClientShip`/`ShipTransform`）；`StoreScreen` 窄面板隐藏分类/库存/槽位次要列并截断商品名，`submitCart`/`sendLines` 统一挡 `awaitingState`（键盘连按 Enter 不会重复下单）；`HullDamageEvents` 按“命中格归属哪艘船”逐格匹配附近所有核心（A 船熔毁打到 B 船时，更近的 C 船不再把 B 的船壳挤进原版删除列表）；`MissionScreen` 焊枪报价改 150 与服务端 `COST_WELDER` 一致；`PowerPanelState.refresh` 先核对会话维度（换维度后旧会话作废）；`AutomationUtil.opensToSea` 把包围盒内的连海空腔（openPocket，编号 ≥ compartments().size()）也算外海（凹进式外门不再被水密模式自动打开，新增 2 条纯逻辑测试）；`VsPilot.removeFixture` 对舱壁门按上下两格整套删除、只掉一次（不再刷两个门物品）；`StoreService` 消息参数改传 `Component`（专用服务器不再把物品名固定成英文）；`DockingBay.anchorsNear` 按 x 去重并优先活动槽位（旧槽位 4 的 24096 与新布局槽位 2 重合时不再认虚构出发站 24288，新增回归）；`OceanEnvironment.isInsidePhysicalShipCompartment` 删掉实时查询未命中后的纯平移回退（`queryPlayerInDryCompartment` 非 null 即代表在舱内）。**跳过**：`restoreBlocks` 的 PowerBox 坐标平移（用户明确先不动电力）、矿脉批量预加载、`fillFromNoise` 关卡快照穿透。

  **第十七次 full review（`94eeede` 之后，2 条）**：`ShipSavedData.AssembledShip` 新增 `knownInterior`（历史舱内格，LongArray 落盘）：`recordAssembled`（含 `shipState` 几何里的 interior）、每 5 秒 `syncAssembledRecord`、认领 `adopt` 三处都带上它——切掉外壁舱口后几何 interior 会被外部洪泛裁空，存档/重启后靠泊吸附仍能认出房里的人/任务货（新增 `ShipSavedDataTest` 2 条 NBT 往返/旧档回退）；起航交付改 `StoreService.deliverPendingOnDeparture` + `StoreDeliverySavedData.takeAll()`，按待交付订单 UUID 遍历（含已下线玩家），货柜交付不需要玩家对象、只有背包回退才要在线玩家，离线送不出去的继续留待下次起航（新增 `StoreDeliverySavedDataTest` 2 条）。**跳过**：`restoreBlocks` 的 PowerBox 坐标平移、矿脉批量预加载、`fillFromNoise` 关卡快照穿透；两条端到端回归（切舱口→重载→靠泊、A 下单退出→B 起航）需活的 ServerLevel/VS2 运行时，留待实机验收。

  **第十八次 full review（`7f07a3e` 之后，6 条）**：`VsPilot.rebuildGeometry` 增加维度守卫（`lastLevel != level` 直接返回）：主世界开关/放置门不再用那边方块当船坞重扫，深海活动船的几何/水量/耐久记录不会被清空；`MedicalClinicScreen.mouseScrolled` 把焦点行夹回可视区（滚出屏幕后 Enter 不会误治不可见行）；`StoreScreen.keyPressed` 在 `awaitingState` 期间只放行 Esc（等待交易响应时键盘不能改购物车）；`VsPilot.dock` 的任务散箱搜索框中心改用 `toWorld(corePos)` 的当前变换位置（偏航后不再整体偏出舱室）；`ShipSimulation.engineSupplyFactor` 只取系数最高的 `MAX_ENGINES=8` 台（9 台引擎额定电压不再多出一台推力；`VsThruster.setEngineCount` 共用常量，新增 `EngineSupplyFactorTest` 3 条）；`MissionInstance.paramsForColumn` 负槽位返回 null（`BASE_X` 以西的列不再误用槽位 0 的活动参数，新增回归）。**跳过**：`restoreBlocks` 的 PowerBox 坐标平移、矿脉批量预加载、`fillFromNoise` 关卡快照穿透；跨维度/靠泊搜索框两条端到端回归需活的 ServerLevel/VS2，留待实机验收。

- **资产记录分工（2026-11-15，维护者确认）**：采用唯一验证摘要与按需上下文；公共入口为 `tools/asset_delivery.py`，数据格式与命令见 `docs/ASSET_VALIDATION.md`。这里只保留规则入口，不逐件复制规格和验收。

- **美术发布规则（2026-11-15，维护者确认）**：用户要求发布指定纯美术资产时，默认交付自查后直接推送上游 `main`，不创建 PR、不等待 CodeRabbit 或 PR 门禁；资产 README、validation 与 Discussion #39 登记承担本轮记账。代码、运行时资源、共享工具及规则变更仍走通用 PR 流程。范围与步骤见 `docs/ASSET_DELIVERY_CONVENTION.md` §7、`patterns/publish.md`。

- **大型钢柜 LargeSteelCabinet 候选 A（2026-11-13）**：`art/models/large_steel_cabinet_20261113/` 收录按用户授权直推 main 的低多边形静态设备（制作来源：人工 + AI，用户修订几何/贴图，GPT-6 Codex + Blockbench 5.2.2 完成初稿与交付）。103 cubes / 10 bones / 618 声明面，512² RGBA，3×2.5×0.8753125 格；三列五门、八边形观察窗，五门独立分组并预留铰链轴心，X 居中、Y 贴地；保留用户背部伸出导致的 Z 中点 -0.1 BB。内嵌贴图工程、Bedrock 原生几何、四向 1200×900 原生预览、可重跑脚本和验证记录齐备；最终工程重开后原生导出完全一致，独立几何、UV、贴图检查通过。Discussion #39 登记候选 A；本地按用户要求归入 curated，不代表上游评选通过。仅美术归档，无开门动画和交互，未接入游戏、客户端未测试。

- **引擎 Engine（2026-11-15 实体检修板与三条动画版，取代 2026-11-13 候选 C）**：`art/models/engine_20261115/`（制作来源：人工 + AI，TakaraMiyuki + GPT-6 / Codex + Blockbench 5.2.2）。200 cubes / 35 bones / 1200 声明面，512² RGBA 映射 256² 逻辑 UV，约 5.377×2.75×2.259 格；在用户手改候选 C 的基础上补实体检修板与背板电机结构、把转子改四叶并新增双活塞，删除此前新增的 76 组螺钉与垫片。新增 `engine.animation.json` 三条 clip：`animation.engine.running`（2.4 s 组合，默认）、`rotor_spin`（0.8 s）、`pistons`（1.2 s）。四向 1200×900 原生预览 + 三条 GIF。本版是仓库首件 schema 2 验证记录（`validation.json`），三项验收均有实际操作证据；工程重开与原生重导出的 geo 逐字节一致。**原 `art/models/engine_20261113/` 已删除**，候选 A（扁平 `engine.*`）与候选 B（`engine_20261111_v2`）保留。仅美术交付，未改 `src/main/resources`、未接入游戏、客户端未测试；尚待评选。

- **高级注射器枪 AdvancedSyringeGun 美术资产（2026-11-14 最终人工调整版）**：按用户授权直接覆盖 `art/models/advanced_syringe_gun_20261113/` 原候选（人工 + AI：TakaraMiyuki + GPT-6 / Codex + Blockbench 5.2.2）。82 cubes / 8 bones / 492 声明面，256² 单贴图、64² 逻辑 UV，约 1.054×0.531×0.161 格；完整保留人工几何、UV、骨骼语义及内嵌 PNG，仅清理外部路径与编辑器选择标记。原生重开、重新导出严格一致，六向 1200×900 预览与离线检查齐备；同路径替换旧 69-cube 版本，更新 Discussion #39 已有候选 A，仍待评审，不新增候选。本地 curated 同步当前版本，不代表上游评审通过；未接入游戏、客户端未测试。

- **注射器枪 SyringeGun 美术资产（2026-11-14 人工调整版）**：按用户授权原路径覆盖 `art/models/syringe_gun_20261113/` 候选 A（人工 + AI：TakaraMiyuki + GPT-6 / Codex + Blockbench 5.2.2）。64 cubes / 7 bones / 384 声明面，128² RGBA 单贴图、32² 逻辑 UV，约 1.023×0.413×0.128 格；完整保留人工几何、UV、骨骼语义和有效 PNG 字节，移除未使用旧贴图并清除外部路径。原生保存重开与重导出严格一致，六向 1200×900 预览和离线检查齐备；更新 Discussion #39 原候选 A，保持待评审，不新增候选。本地 curated 同步当前版本，不代表上游评选通过。未重排人工 UV，未宣称原生重排往返通过；未接入游戏、客户端未测试。

- **潜水服 v2 半透明面罩资产（2026-11-12）**：`art/models/diving_suit_v2_glass_r4_20261112/` 收录已由用户验收的 v2 最终 r4（人工 + AI：TakaraMiyuki + GPT-6 / Codex）。217 导出 cubes / 9 bones / 1198 quads，256² 单贴图；八边形视窗、独立半透明玻璃、中空头壳及贴合封角。保留玩家骨架和人工基线；预览与原生导出对应，发布包含可重跑的封角像素足迹与交付检查。按当次用户要求直推 main，并在 Discussion #39 添加候选 B；旧版保留。壳体需双面 cutout、玻璃需独立 translucent 通道；仅美术交付，未接入游戏、客户端未测试。

- **潜水服护甲美术资产（2026-11-12）**：`art/models/diving_suit_20261112/` 收录人工微调后的潜水服 DivingSuit（人工 + AI：TakaraMiyuki + Codex / GPT-6.1 Sol）。104 cubes / 8 bones / 610 faces，256² 单贴图；几何与四张 1200×900 预览由 Blockbench 5.2.2 原生重出。已通过离线结构、内嵌贴图一致性、工程重开与导出一致性检查；按用户明确要求直推 main。仅美术交付，未接入游戏，客户端未测试；待资产评选。详细来源、尺寸与验证见资产 README/validation。

- **小型泵 SmallPump 4.0 美术资产（2026-11-12）**：`art/models/small_pump_20261112/` 收录人工重制的 4.0 版（纯人工：Han-xing-official，无 AI 参与）。18 bones / 38 cubes / 228 面，64² 单贴图；`art/models/small_pump_20261112/small_pump.geo.json` 为 Bedrock Entity `geometry.small_pump`，`visible_bounds` 2 / 2.5 / offset 0.75，工程 `visible_box` 已统一为 `[2, 2.5, 0.75]`，导出可复现；四张 1200×900 预览。仅美术交付，未接入游戏、客户端未测试。**验收已完成（2026-11-12）**：已在 Blockbench 5.2.2 内重开（18 骨骼 / 38 cube / 1 张 64² 内嵌贴图 / Visible box 2·2.5·0.75，无报错），并用原生 Export Bedrock Geometry 重出与仓库 geo 逐字段 0 差异（仓库 geo 即原生导出原件，sha256 `2a9fc222…`）；`validation.json` 为 `complete`，26 项全通过，PR #56 待合并。注意：本工程为 5.x 工程格式（骨骼存于独立 `groups` 表），用 4.x 打开会静默丢失骨骼名与 pivot，验收须 5.2.x 及以上。

**Working:**
- **解构仪 Deconstructor 双轴工作动画（2026-11-15，11:26 版 → 16:09 人工手调版）**：[资产说明](../art/models/deconstructor_20261115/README.md) 对应 `art/models/deconstructor_20261115/`。制作来源：人工 + AI（用户完成外形与材质手调，Codex / GPT-6 在 Blockbench 5.2.2 制作工作循环）。170 cubes / 10 bones，512² PNG 映射 256² 逻辑 UV，静止姿态约 2.0×2.519×1.569 格，X 轴居中 `centerX = 0`。`deconstructor.geo.json` 为 Bedrock Entity `geometry.deconstructor`；`deconstructor.animation.json` 的 clip `animation.deconstructor.work` 长 1 s、双刀轴各每秒一圈且方向相反、线性关键帧、首尾姿态一致。四张 1200×900 预览 + 50 帧 1 s 实速 GIF。**2026-11-15 16:09 用户手调**（`feed_hopper` 料斗静态前倾 5°、位置与深度微调），手调版外框曾偏到 −9…+23（`centerX = 7`），按项目惯例平移 −7 归中，平移量记入 `validation.json` 的 `recenter_dx`，`reference/recenter_x.py` 可复现；手调原稿随 `reference/manual_handedit_20261115_1609.bbmodel` 入库。间隙检测已改为计入父级分组旋转（刀组是料斗子级），重算结果：刀组之间约 0.61 单位，与同侧料斗侧板重叠最多约 0.97 单位，齿尖进入底板约 0.66、侧唇约 0.29，轴端与挡板相交（均未修）。仅美术交付，未改 `src/main/resources`、未接入游戏、客户端未测试；尚待评选。
- **加工台 Fabricator 人工修订美术资产（2026-11-14）**：[资产说明](../art/models/fabricator_20261114/README.md) 对应 `art/models/fabricator_20261114/`，按用户授权直推 main，并在 Discussion #39 登记候选 A。制作来源：人工 + AI（TakaraMiyuki + GPT-6 / Codex）；108 cubes / 11 bones / 648 声明面，512² PNG、256² 逻辑 UV，约 2.75×3.28125×1.4609375 格，X/Z 居中、Y 贴地。完整保留人工几何、UV、骨骼层级及 PNG 字节；重出原生几何和四向 1200×900 预览，工程重开与几何导入重出一致。保留逻辑 UV 与图像尺寸口径、纹素密度差异警告。仅静态美术归档，尚待评选，未接入游戏、客户端未测试；本地仍为 production。
- 1.20.1 Forge mod builds and loads; air-ocean deep dimension, outposts, and starter submarine generate.
- VS2 physical ships: launch, dock, thruster control, breach reconciliation, sonar proxy, and water-state sync.
- **Minimum gameplay loop:** credits + shop (repair/oxygen/welder/hull upgrade), deterministic POI wrecks, sonar-screen「下潜/靠泊」buttons, first-login guidance + objective HUD, pressure/collision threats. **Missions (2026-11-13):** station-clerk NPC (`MissionNpc`/`NpcEntity`) dialogue grants up to 3 offers per visit, each bound to an adjacent destination; offers persist at the station, refresh after undocking/redocking, and completed contracts are reset for re-issue. The campaign map lists only offers for the selected destination; cargo fills ship `crate_shelf` slots (fallback: one loose crate at the player's feet after boarding) and settles at 98% on docking. The navigation terminal's mission tab and `mission_terminal` are deprecated.
- **Persistence:** `data/ShipSavedData` (assembled snapshot + hull damage + shipId + proxy), block-ship hull damage in block-entity NBT, VS2 world-load adoption (`VsPilot.adoptFromSave` + shipyard chunk force-load). `.smoketest-persist` PASS (`船=true 耐久记录=2`), `.smoketest-mission` PASS.
- Per-compartment scalar water simulation, breach inflow splash/bubbles, ballast, pumps, reactor, and `/barotrauma ship flood` diagnostics.
- Per-block hull durability (plating 200 / glass 100), melee + explosion + block-ship collision damage, welding-tool repair, camera-facing billboard bars (readable at any view angle), vanilla-style cracks (all 6 faces, outside-visible), damage-scaled leak splashes, and `ShipHullDamagePacket` sync.
- Sonar screen/hologram, depth HUD, underwater fog, movement drag, and oxygen/drowning survival.
- **Minerals creative tab (2026-11-10):** `barotrauma:minerals` tab with 60 items — 34 ores/minerals (incl. the four alien materials and paralyxis) + 26 materials (copper/iron/lead/etc.). Textures are cropped from the game's `Minerals.png` / `AlienMaterials.png` / `Crystal.png` at 64×64; names come from the official zh/en `entityname.*` texts.
- **Hatch/door fixes (2026-11-10):** hatch `isViewBlocking`/`isSuffocating` are always false (the 1px lid used to trigger the in-block fullscreen overlay), hatch models render single-sided, the deck hatch sits mid-block again, the bulkhead door keeps a full-width 1px collision plate (no sideways squeeze), and `hatch_ladder` keeps the middle ladder collision when closed. Small pump gained `FACING`; the welding-tool item model dropped its `item/handheld` parent (generated-model flattening produced 0 quads).
- **Mission catalog (2026-11-13):** `data/barotrauma/missions/cold_caverns.json` registers all 83 original Cold Caverns missions; `MissionFeature` gates offers, currently 4 cargo entries. `MissionSavedData` stores per-station offers (template → destination) plus active missions; `MissionCargo` creates real crates (contents tagged illegitimate), counts delivered crates in shelves/inventories/loose crates near the ship, and clears all mission cargo at settlement. Network protocol 8 adds `NpcTalkPacket`/`NpcDialoguePacket` and sends per-station offers in `MissionStatePacket`. L1 226 tests pass.
- **Bulkhead door (`barotrauma:bulkhead_door`, 1×2) and deck hatch (`barotrauma:hatch`, 3×1)**, GeckoLib
  rendered, toggled by right-clicking the fixed frame (the open state's pick shape is frame-only, so
  the doorway does not block attacks). The door was redrawn 2026-11-04: 15 axis-aligned cuboids,
  6×8 real window opening with cutout glass, panel slides 16px into the side wall (`open` 0.6 s).
  Pick shapes are cached per `FACING` via `DoorShapes.slab`; a fixed north-facing shape previously
  left east/west doors clickable only at a 1px centre overlap. Toggle sounds are the original
  Barotrauma `Door1..4.ogg`.
- L1 unit tests (46, including `HullDamageNbtTest`) pass; 3 GameTests and L3 `.smoketest-vs` passed earlier.
- **医疗系统（PR #28 已合并 2026-11-07，含 17 条复审修复）**：病症即血量模型（取消原版玩家伤害/回血，vitality=100−Σ病症消耗，原作 CalculateVitality 语义源码核对）；部位鉴定按伤害来源（摔=腿、投射物=命中高度、近战=躯干；头部不做外伤）；六药（绷带/凝胶/吗啡/血袋/盐水/纳洛酮）+芬太尼，数值对照原作 XML；双界面（E 背包=窄条辅助健康栏+拖拽/双击用药，右键药品=治疗面板点选部位+对症方框）；重伤倒地状态机（≤0 倒地可救、≤−100 真死、自然流失同伤势挂钩）；饱食度机制移除。M0 底表 `docs/medical/vanilla-baseline.md`（§8 vitality 语义源码核对）。L1 医疗测试 29 个全绿、L3 任务链冒烟 PASS；合并后 main 复跑 L1 全绿（2026-11-08）。
  - **出血来源已接通（2026-11-08 方案 A）**：近战 +出血 5×HP×50%、投射物 +2.5×HP×100%、爆炸 ≥8HP 时 5% 概率 40 固定强度、摔落 ≥6HP 双腿各 10；失血由出血推进自动产生（原作 AfflictionBleeding 语义）。设计文档 `docs/medical/bleeding-sources.md`（原作 XML 行号索引）。**downedDrain 已按原版语义移除**（0 以下无额外流失，原 CharacterHealth.cs 复核）。
  - **M5 同伴包扎**（2026-12-11，协议 80）功能通过，待本人体验复验。普通权限双端已复测摔伤、同伴指定部位用药、药尽、越距和重连。本人初验后将开窗入口改为可重绑的 H，空手对准队友可查看其伤势，自查入口为 E。世界提示与开窗共用患者选择，显示实际绑定和目标姓名。E 和 H 共用加高的背包右侧医疗栏，人体为六块方形轮廓，活力条复用右下角 HUD，职业徽章待职业接入。E 看本人，H 从准星打开队友，同屏使用操作者自己的背包；旧 H 独立窗已撤。新版双人体验待本人复验。其余伤源、盐水和全身药效对照各按原批次验证。[M5 验收记录](../docs/M5_PARTNER_BANDAGING_20261211.md)
  - **M5 界面补项**（2026-12-11）：扫描区左侧列当前部位病症，悬停可读名称、档位、说明和实际治疗状态。推荐只显示持有的药品。新版双端包扎、健康部位切换、同连接 H 开合与越距刷新已实测，待本人体验确认。[逐项对照与实机记录](../docs/M5_MEDICAL_UI_PARITY_20261211.md)
  - **医疗 HUD 图标**（2026-12-11）：头像上方改用本地原作图集。HUD 在合并同类伤势前按单处强度筛选。HUD 与医疗侧栏按伤势占上限的平方根取色，已在单人生存副本以三个测试强度核对，并通过 601 项 JUnit。[HUD 补项记录](../docs/M5_MEDICAL_UI_PARITY_20261211.md#右下角状态图标与伤势颜色)
  - **准星角色提示**（2026-12-11，协议 81）：复用 H 治疗、G 拖拽的目标解析，按原作姓名、拖拽、治疗的顺序排列，Alt 期间让位。H 自查依 [D12](../docs/APPROVED_DECISIONS.md#d12) 移除。[准星提示验收](../docs/TARGET_INTERACTION_HINTS_20261211.md)
  - **历史未决**：L2 医疗用例缺 gameteststructures 模板（环境基建）；缺氧第二来源（舱内 O2）依赖氧气模块 issue #24。
- **开发者工具（PR #37/#38/#40，2026-11-08）**：创造模式独立页签 `itemGroup.barotrauma.dev`（图标医疗调试器）。内容：`medical_debugger`（右键开面板，六部位+全身逐病症 ±1/±10/±100、活力覆盖可设负数；`MedicalDebugPacket` 服务端校验创造/权限≥2；`AfflictionContainer.vitalityOverride` 以 `v|值` 行持久化）、`67`（从主页签挪来）、`cpu_6700x3d`（Blockbench 建模的 2-element 方块，128×64 双贴图 + 32×32 物品栏图标）、`cthulhu_trigger`（一个物品选全部预设/档位/时长）。**坑**：创造模式每秒清空病况的上帝模式要对携带调试器的玩家豁免；`PostChain.passes` 在正式包是 SRG `f_110009_`，反射必须走 `ObfuscationReflectionHelper`。详见 `patterns/developer-tools.md`、`patterns/cthulhu-post-processing.md`、`patterns/blockbench-modeling.md`。
- **物品与材料页签（2026-11-09）**：创造模式新增 `itemGroup.barotrauma.materials`「潜渊症-物品与材料」，首批两个乐器：`clown_horn`（右键一声，服务端 tick 限流，不使用物品冷却 UI）与 `guitar`（长按右键持续演奏 C–Am–F–G 琶音占位曲目，松手停止）。贴图与音效全部程序化生成（`tools/gen_instrument_textures.py`、`tools/gen_instrument_sounds.py`），**不复制原版/维基素材**；6700X3D 放置时不弹提示，右键已放置的方块显示 CPU/GPU/内存面板。
- **克苏鲁的注视（PR #38/#40，2026-11-08；2026-11-09 加平面凝视/万花筒）**：8 个纯视觉 MobEffect 预设（鱼眼/深渊低语/星之彩/时间涟漪/静电噪点/梦境漂移/平面凝视/万花筒），共用一套后处理 `shaders/post/cthulhu_gaze.json`（`Mode` 0–7 + `Strength` uniform）；客户端按 amplifier 换算 0.35/0.65/1.0 强度，按 0.05/tick 淡入、0.028/tick 淡出（中档约 0.7s / 1.2s，满档约 1.0s / 1.8s），叠加 FOV 呼吸与镜头滚转；8 张 18×18 `textures/mob_effect/cthulhu_*.png` 统一暗紫眼图标。静电是 3 像素细行带 + 16Hz 重掷 + 3% 概率错位；梦境是 6×4 网格规则透视错位（阈限空间感）。**平面凝视走投影矩阵**：`CameraProjectionMixin` 把透视与正交按 `FLAT_BASE 0.28 ± FLAT_WOBBLE 0.09` 混合，第四档「满」（仅该预设，amplifier 3）= 完全正交。**万花筒走核心顶点着色器**：`tools/gen_kaleido_shaders.py` 生成 5 个 `assets/minecraft/shaders/core/*.vsh` 覆盖（地形 4 + 粒子；**不覆盖 entity 系列**，否则背包/快捷栏图标和掉落物会被一起折），`ShaderUniformMixin` 用实例字段缓存 location 直传 `Kaleido`；形变是连续径向折返 + 六瓣角向调制（不要用无条件镜像，最弱档也会不可玩），强度 `strength × 0.5 × 呼吸`。详见 `patterns/cthulhu-post-processing.md`。
- **舱室进水、压载与泳姿（2026-11-22）**。门洞按两舱水头限速均压。水面包协议 28 同步沿实际舱壁和甲板的路径。强流沿开口铺展，弱流和落点以飞溅表现，淹没后冒泡。喷溅和气泡随世界刻发射。压载和自动泵按本舱容量或水量调整。服务端用躯干浸没、实际地板和净高决定游泳，浅水可直立涉水。疾游沿用原版疾跑绑定的按住或切换状态。见 [船内逐格流体场](patterns/ship-fluid-field.md)。
- **舱内水面渲染（2026-11-22）**。同一格列的湿区间合并，邻列只扣实际覆盖的边段。同舱多格设备的模型空隙接上同一水线。相连水面的顶边共享采样，落水和侧流驱动衰减涟漪。可见水界面按法向厚度控制折射，水下直视地板按水程着色。实机验收方法见 [水面排查](patterns/debug-ship-water.md)。
- **寒冷深穴和对接干区（2026-11-22）**。人物外海水雾从约 7.4 格过渡至 18.7 格，取原作寒冷深穴调色。对接封盖只认站侧 3×1 开口，整船外接包围盒里的船外格仍是海。见 [水面排查](patterns/debug-ship-water.md)。
- **寒冷深穴站距和声纳标记（2026-11-25）**。新生成的首航强制教程，水平站距 420 格。次航因目的地难度和种子选型为 601 或 1422 格。驾驶台直接在目的地标记旁绘制站名。见 [驾驶台架构](context/architecture.md#key-components) 和 [站距核对](../PLAN.md#哨站站距声纳标记与灯光复查)。
- **起始哨站（2026-11-27）**。主站与首航出发端由码头通廊、工程、潜水设备、行政、补给和生活舱段组成。站内干区贴合舱段。柜组缺 GeckoLib 模型时仍显示备用外形。见 [舱体与柜组排查](../PLAN.md#起始站舱体重做与柜组缺模型)。
- **阵亡与观战（2026-11-30）**。多人可立即复活或继续观战，默认 F8 打开观战面板并返回潜艇，协议 53。
- **生成海图（2026-11-30）**。默认新档按种子生成六带海图、初始锁边及终局连接。寒冷深穴可出航，其他群系已记录预设但尚无三维地形。固定图旧档和早期生成档从保存的槽位恢复。1.15.33.2 低敌意样本 126 个地点、196 条边经原作存档对照。见[海图生成任务记录](../docs/CAMPAIGN_MAP_GENERATION.md)。
- **战役首航 0→1**。固化货运、随船补给、离线结算及重启继续。死亡与复活由服务端根据轮次模式、队列及存活玩家判定。单人团灭约 5 秒后显示船员结算，可加载上一战役存档。见[首航回归](../docs/FIRST_VOYAGE.md)。
- **专服战役大厅与团灭恢复 R4**。协议 79。登录先进入大厅，主动加入才恢复角色控制。团灭时由 4 级 OP 或本地控制台确认恢复，正常停机后使用原启动方式，专服在取得世界锁前一次性装入检查点。硬核禁用，铁人阵亡记录保留。双端实测和存档对照见 [R4 验收记录](../docs/R4_DEDICATED_CHECKPOINT_RECOVERY.md)。
- **航行关对接入口贴岩（2026-11-27）**。两端入口上方岩壁降到顶盖，旧航段读档或离港时补齐。见 [入口地形与迁移](../PLAN.md#2026-11-27-航行关的对接入口贴合岩壁)。
- **寒冷深穴关卡转场（2026-11-27）**。站区与航行关分开，同一海图连线双向复用地形。到站前检查船体落位，再迁移设备、乘员及散货并结算。返港与无人出口按各自端点结束航程。见 [战役关卡核对](../PLAN.md#2026-11-27-战役关卡转场实装)。
- **靠泊后人在远海（2026-11-27）**。测试存档已在 B 站恢复船体，玩家却被旧船的移动状态带离泊位。靠泊时先清理两端随船状态，再传送乘员。见 [排查和验证](../PLAN.md#2026-11-27-对接乘员定位与驾驶台重绘)。
- **声纳回退、站区水域与垂向定点（2026-11-27）**。恢复上版声纳面板。独立站区换成带缓坡的宽水域，旧站区按区块迁移。物理船自动升沉按原作的速度外推控制压载。见 [源码核对与验证](../PLAN.md#2026-11-27-导航终端回退站区地形与沉浮复核)。
- **起始站通道与接线盒（2026-11-27）**。封合多余出舱口，清理梯口两侧并恢复上层隔墙。已有模块站按原生成的方块做局部迁移。接线盒运行时切换为候选 C，按一格高度等比放置。见 [核对与验证](../PLAN.md#2026-11-27-起步哨站通道校正与接线盒候选-c)。
- **自动制动与海雾调试（2026-11-25）**。制动估算共享物理推进器的轴力换算，按可接通引擎和供电估算制动余量，位置与速度连续稳定后显示保持。深海亮度调试器 Ctrl + 右键单独切换海雾（2026-11-26 起并入亮度面板的“关闭海雾”开关）。见 [驾驶台架构](context/architecture.md#key-components) 和 [开发者工具](patterns/developer-tools.md)。
- **声纳余辉、儒艮航速、舱室底光（2026-11-25）**。物理船每帧更新声纳姿态，体素回波用原作色阶和分点余辉，站点显示米数且跟随水平罗盘。横推按儒艮 21.6 km/h 标定。舱内无灯恢复极暗的原作底光。见 [驾驶台架构](context/architecture.md#key-components) 和 [灯光排查](patterns/debug-lighting.md)。
- **新世界初始儒艮（2026-11-27）**。默认 `dugong_starter.nbt` 包含工坊分解机、18 盏灯、原厂馈线和两座炮。新增高度只容纳船底倒装炮，塔顶舱口、驾驶核心及旧存档泊位坐标沿用现值。见 [新初始模板验收](../PLAN.md#启用儒艮号初始模板)。
- **儒艮供电与维修界面（2026-11-26）**。原厂引擎 600 kW / 270，反应堆 3000 kW，电池 500 kW·min。自然损耗按运行状态生效。设备下方显示服务端驱动的维修组件，电气与机械临时固定 40。舱室的极暗亮度改由中性光图提供。见 [本轮依据和复查](../PLAN.md#儒艮号供电极低亮度与维修界面2026-11-26)。
- **制氧机和接线盒损耗（2026-11-27）**。每个航段重新抽取自然磨损宽限。制氧机取消模组额外的泡水损耗，接线盒发生过压伤害时记录电压、供电、负载和耐久。见 [损耗复查](../PLAN.md#2026-11-27-制氧机和接线盒损耗复查)。
- **手电筒和固定舱灯（2026-11-24）**。手电筒按客户端帧照明，从场景深度重建可见表面和遮挡。服务端消耗电池，只同步亮灯位置和低电标志。固定灯按电网和 RGBA 设置发光，彩色传播只处理有变化的颜色。单人深海可用开发者页签的亮度调试器临时补光。见 [灯光排查](patterns/debug-lighting.md) 和 [开发者工具](patterns/developer-tools.md)。
- **悬停物品子槽（2026-11-29）**。装备子槽和双手箱子弹窗消费完整按键手势，阻止松手点到底下的背包格；创造物品栏按其客户端光标操作，服务端按模式和槽位校验。箱子弹窗同时校验容器 id。协议 52。
- **锤头煞运动存档（2026-11-29）**。冲撞进行中记录朝向、剩余冲锋时间和冲刺状态；撞击后记录斜向退场方向与破壳穿行时间。尸体记录漂移速度。GameTest 在破壳接触时重建实体，并检查尸体读档后继续漂移。
- **第 5 轮实机回报修复（2026-12-02）**。驾驶台新增服务端下发的任务矿簇标签（协议 66），任务专用坐标与普通矿回波各走原有入口。物理船到点后水平回中与压载分开，侧向纠偏保留同一转向。基础航段不含自然锤头煞，进阶和迷宫航段才纳入候选。见[验收记录](../docs/ROUND_5_ACCEPTANCE.md#2026-12-02-任务矿点与到点转向复测)。
- **采矿航次结算和切割目标（2026-11-29）**。新航次持久化独立标记，仅当轮航线生成的标本可计入当轮委托；升级时已在航程中的旧任务沿用采矿标记。切割进度比较维度、方块坐标及状态，确认方块成功拆除后才发矿物。锤头煞转向回归采样延长至 22 tick，容纳首帧跳过后仍在刹车的最后几帧。
- **战役关卡矿物（2026-11-29）**。寒冷洞穴按原作主航道与洞穴的间隔、概率和矿种权重生成附岩标本，当前三条采矿任务在主航道的一段岩面另放所需数量。每条双向航线出航时用固定的关卡种子重建当轮矿簇，存档记录生成坐标以清理旧轮矿簇且保留改建方块。深渊权重用在目前地形的最低海床。见 `MineralVeins` 和 `MineralVeinGameTests`。
- **感应门与舱口手动开门（2026-11-29）**。手动开门的 80 tick 优先期和感应保持同时计时，感应范围无人时约 4 秒自动关闭。自动关闭仍受手动优先期约束，水密模式保留原有水位判定。回归用例位于 `ShipInteractionGameTests`。
- **舱门、支路闪灯和外海炮灯（2026-11-27）**。重扫保留仍在船上的设备电网状态。关门分侧取光，自动门按门洞范围和实体遮挡感应，手动关闭保持到玩家离开感应区。炮灯复用手电筒的白光和场景深度遮挡，原作光锥沿轴的绘制上限换算为 50 格。见 [灯光排查](patterns/debug-lighting.md#炮灯复用手电筒)。
- **电磁枪灯光、准星与外海滤镜（2026-11-26）**。炮灯随管转且独立于发射储能，炮膛视点消除中央指向的固定高度差。外海用原作水色和双层波纹折射。见 [灯光排查](patterns/debug-lighting.md) 和 [水体排查](patterns/debug-ship-water.md)。
- **外海滤镜与潜水头盔视窗（2026-11-26）**。外海增添距离相关的蓝绿散射，滤镜切换写日志。普通与透明潜水服依据同步装备状态绘制各自的第一人称八边形视窗，遥控或第三人称不画。见 [水体排查](patterns/debug-ship-water.md) 和 [设计及验收](../PLAN.md#2026-11-26-外海滤镜可见性与潜水头盔视窗)。
- **深海照明与炮台灵敏度（2026-11-26）**。中性微光保留材质明暗次序，船舱底光降低，炮灯用世界遮挡并按受光面逐射线比较，避免斜照船壳时出现放射状暗条。潜望镜保留海雾并只显示受照亮的外海怪物。鼠标设置提供炮台输入倍率。见 [灯光排查](patterns/debug-lighting.md)。
- **扳手拆装设备（2026-11-27）**。主手持握并潜行右键。服务器核对整台设备的分片和破坏权限，生存回收设备并保留磨损，创造直接移除，两种模式都退回库存。物理船同步移除靠港快照和设备锚点。见 [船体架构](context/architecture.md#key-components)。
- **电磁炮阴影和连发（2026-11-27）**。炮灯按当帧姿态从真实方块碰撞面画出阴影，移动的 VS2 船按插值变换。协议 44 由服务端按住扳机每 5 tick 射击，有弹有电时首发没有预热。见 [客户端转炮验收](../PLAN.md#2026-11-27-炮灯连续转动阴影复查) 和 [计时验收](../PLAN.md#2026-11-27-炮灯门框阴影与开火节拍)。
- **CodeRabbit 审查（2026-11-24）**。普通 PR 保留首轮审查，只处理测试证实的问题。后续优先复跑用例和 CI，审查规则见 [通用发布](patterns/publish.md#coderabbit-审查)。

**Not yet built:**
- Multi-ship support (one `VsPilot` singleton manages one physical ship).
- Per-block water surface geometry (compartments are sent as greedy rectangular prisms; no per-cell fluid surface).
- Physical-ship collision → hull damage via a VS2 collision callback (currently an AABB sampling fallback).
- Tier/upgrade system beyond the shop's flat +20%/level `hullHealthMultiplier` (no T1/T2/T3 caps yet).
- Compartment water volume / ship oxygen persistence across reload (hull damage and upgrade level persist; water does not).
- Migration of old saves containing real water or removed `hull_plug` blocks.

**Known issues:**
- **Mission catalog entries beyond cargo/salvage have no completion check.** Flipping a `MissionFeature` makes those missions appear in the terminal, but only CARGO and SALVAGE settle; `MissionCatalog.offers()` ids are list-order based (`1..n`), so reordering invalidates mission ids already stored in saves.
- **OPEN (not yet confirmed in game): east/west-facing bulkhead doors close by right-clicking the frame.** Shapes now rotate with `FACING`; the old symptom was "only the door centre reacts".
- **OPEN: the drain pump still empties a whole connected compartment** ("只要在一个房间都会抽" per user). The `[pump]` log (every 20 ticks) in `ShipSimulation` is intentionally kept for this.
- **Do not read "cannot sink inside the ship" as a swim bug.** 2026-11-04: the player stood on the cabin floor while the breached ship sank (world y falling, assembly coordinates constant). On VS2 physical ships `getBlockState` at the ship's world position is always air and `getBlockCollisions` does not see the hull; map back with `pos - VsState.offset*` before concluding anything.
- **OPEN: compartment water surface still shows visible seams/boundary lines** after multiple fix rounds (2026-11-04 user test). Current renderer uses per-corner surface averaging + waves + no step faces; still not clean. Next step: run `-Dbarotrauma.waterDebug=true` in a real flooded scene (assembled physical ship + breaches) and dump the `[water-diag]` log before changing geometry again. See `patterns/debug-ship-water.md`.
- Without any `ShipWaterStatePacket` (fresh world, ship not assembled: `ship=-1 boxes=0`), the water renderer does nothing and the underwater filter tints ship interiors — do not misread that as a water-rendering bug. Check `[water] 画水面` box counts first.
- The current MEX code graph indexes only the 3 files under `tools/`; Java sources are not in the graph. Use Grep/Read for Java.
- `ShipWaterRenderer` draws compartment water client-side by default (10 Hz packet + per-frame interpolation); the air ocean still has no real water blocks. Disable with `-Dbarotrauma.renderWater=false` when isolating data vs render issues.
- The existing `run/world` predates the air-ocean change; L3 `.smoketest-vs` currently stops with “找不到 9×9×9 空气空腔” until `run/world` is deleted and regenerated.
- `docs/IMPLEMENTATION.md` still describes the older water-column world; prefer the code and `.mex/context/architecture.md` when they conflict.
- **Local MVP work is uncommitted** on top of upstream `8751a00` (46 files); commit/push need explicit human authorization. The running `run-client` is still the pre-merge build.
- Full manual playthrough of the 7-step loop (terminal → dive → salvage → dock → turn in → upgrade → quit/reload) has not been done on the merged build; automated coverage is `.smoketest-mission` + `.smoketest-persist`, and a 73-minute idle-render soak showed 0 OOM.
- The hull damage bar is a world-space billboard (not a block texture); if it is missing, load `patterns/debug-hull-damage.md` before touching the water renderer.

## Routing Table

Load the relevant file based on the current task. Always load `context/architecture.md` first if not already in context this session.

| Task type | Load |
|-----------|------|
| Understanding how the system works | `context/architecture.md` |
| Working with a specific technology | `context/stack.md` |
| Writing or reviewing code | `context/conventions.md` |
| Making a design decision | `context/decisions.md` |
| Setting up or running the project | `context/setup.md` |
| Changing dev scripts, textures, or GameTest templates | `context/tools.md` |
| Debugging hull damage, durability bars, or welding | `patterns/debug-hull-damage.md` |
| Debugging swim poses, opening flow, water occlusion, or open-ocean visuals | `patterns/debug-ship-water.md`, `patterns/ship-fluid-field.md` |
| Debugging flashlight lag, post-login stalls, or lamp color | `patterns/debug-lighting.md` |
| Building or debugging a `java_block` Java block model in Blockbench | `patterns/blockbench-modeling.md` |
| Delivering a Bedrock-format asset that ships a geo.json | `patterns/deliver-model-asset.md` |
| Adding/tuning a Cthulhu-gaze preset | `patterns/cthulhu-post-processing.md` |
| Adding a creative-tab debug item or panel | `patterns/developer-tools.md` |
| Publishing changes (走流程 / `/publish`) | `patterns/publish.md` |
| Any specific task | Check `patterns/INDEX.md` for a matching pattern |

## Behavioural Contract

For every task, follow this loop:

纯美术资产发布的 VERIFY 使用对应格式的交付检查，GROW 以资产 README、validation 与 Discussion 登记完成，不为每个资产重复更新全局 ROUTER。共享约定、工具或项目能力变化仍执行下方完整流程。

还原类任务（按原作核对玩法、数值、触发条件）先按 `patterns/original-fidelity.md`：锚定参考版本并写进任务记录，同一次任务全程用同一版本；证据顺序是游戏数据 `Content/**/*.xml` → 反编译 `Barotrauma.dll` → Wiki 交叉验证；差异从模组玩家入口往下读到执行点；验收分「代码核对 / 自动测试 / 实机玩家入口走通」三档，占位要标出来。原作规则明确就直接做，只有证据冲突会改变玩法、或必须引入批准决定表尚未覆盖的新改编时才把具体分歧拿出来问。

1. **CONTEXT** — Load the relevant context file(s) from the routing table above. Check `patterns/INDEX.md` for a matching pattern. If one exists, follow it.
2. **BUILD** — Do the work. If a pattern exists, follow its Steps. If you are about to deviate from an established pattern, say so before writing any code — state the deviation and why.
3. **VERIFY** — Load `context/conventions.md` and run the Verify Checklist item by item. State each item and whether the output passes. Do not summarise — enumerate explicitly.
4. **DEBUG** — If verification fails or something breaks, check `patterns/INDEX.md` for a debug pattern. Follow it. Fix the issue and re-run VERIFY.
5. **GROW** — After meaningful work, run this binary checklist:
   - **Ground:** What changed in reality? Name the changed behavior, system, command, dependency, or workflow.
   - **Record:** If project state changed, update the "Current Project State" section above. If documented facts changed, update the relevant `context/` file surgically. Record a new behavioral claim about specific code as its own entity (`mex wiki apply` with a `create-entry` operation), grounded to every symbol whose change could make it false and naming the identifiers and literals it depends on. Ground with node ids only; MEX records the fingerprints. Give the entity 3 to 6 `aliases` (short plain-word phrases a developer would type for the symptom or outcome it covers, written from the claim itself, not its title or identifiers).
   - **Connect:** Link section entities to their enclosing knowledge with `refines` using existing ids. Preview missing structural links with `mex wiki link-sections`, then apply explicitly. Review semantic relationships from evidence; do not connect records just because they share keywords or code groundings.
   - **Orient:** If this task can recur and no pattern exists, create one in `patterns/` using `patterns/README.md`, then add it to `patterns/INDEX.md`. If a pattern exists but you learned a gotcha, update it.
   - **Write:** Bump `last_updated` in every scaffold file you changed. Read `mex logging --json` before optional `mex log` notes: `significant` records material rationale, `checkpoints` batches useful notes at task/session boundaries, and `manual` avoids unsolicited notes. Honor explicit user log requests in every mode; mandatory workflow Activity and recovery audits remain required.

发布时走 `.zcode/commands/publish.md`（`/publish`，或用户说「走流程」）：先分流，纯美术资产按交付约定 §7 自查后直推 `main`，以资产文档和 Discussion 登记记账；通用发布仍做 MEX 记账并走 PR。PR 阶段的 `.github/workflows/mex-guard.yml` 只统计 `src/` 与 `tools/`：改这两处却不补 `.mex/` 或 `docs/` 会失败，豁免方式是加 `mex-skip` 并说明原因。`mex check` 需要 CLI 在 PATH 里；若提示 `command not found`，先按 `AGENTS.md` 的"新机器"一节处理。
