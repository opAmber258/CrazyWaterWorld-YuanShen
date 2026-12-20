# Multi-Harness：近期改动与代码审查摘要

- 2026-12-21 精神抗性与雪茄使用协议 83。按[试玩步骤](PSYCHOSIS_PLAN.md)复核抗性上限、衰减、编辑器读数、左右手姿势、余颤和烟雾。雪茄治疗只发给使用者，吐烟同步给附近观察者。HUD 按病症类型去重假状态图标。

> **更新日期**：2026-12-11  
> **主线基线**：`main` @ `c359d81`（PR #126），网络协议 **`PROTOCOL = "79"`**（[ModNetwork.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ModNetwork.java)，本批造船厂改动**零协议变更**）  
> **工作区状态**：待建分支 / PR，共 **28 个任务文件**（19 修改 + 9 新增，不含 4 项无关未追踪路径）；覆盖造船厂物理船根治与试航假水空气海域、旧调色板兼容与每船出厂状态预设、完整潜艇造船工具链与「崔顿号 Mk.III」、造船厂灯光满亮预览与下层补光。  
> **验证状态**：`com.opamb.barotrauma.world.shipyard.*` 实测 **42/42 通过**；多视角 CAD 蓝图与实机 `runClient` 验证通过（零崩溃）。

---

## 一、当前工作区未提交改动（按技术路径分组）

### 1. 造船厂残留 VS2 物理船根治 & 试航维度空气海域（假水）

- **残留物理船清理与编辑区防直发**：
  - [VsBridge.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/vs/VsBridge.java)：新增 `purgeShipsInLevel(ServerLevel)`，遍历 `VsiServerShipWorld.getAllShips()` 筛选目标维度的全部刚体船（含未加载数据船），先 `loadShipChunks` 再调用 `ShipAssembler.deleteShip(..., true, false)`（异常回退 `false`），彻底清除普通方块清场无法触及的孤儿物理船。
  - [VsPilot.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java)：`launch(...)` 入口显式拒绝 `ModDimensions.SHIPYARD` 维度并提示改用试航，从源头杜绝编辑区直接装配刚体船。
  - [ShipyardManager.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java)、[ShipyardPlot.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardPlot.java)、[ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)：新增 `ShipyardManager.purgeStrayPhysicsShips(ServerLevel)`，挂接到登录延迟 1 tick、`purgeUnwantedMobs`、`resetToNewShip` 与 `clearAbovePlatform`。
- **试航维度切换为模组特化假水（空气海域 `OceanEnvironment`）**：
  - [shipyard_test.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/data/barotrauma/dimension/shipyard_test.json) & [ShipyardChunkGenerator.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/ShipyardChunkGenerator.java)：移除 `"water_top_y": -1` 并停止在试航维度生成原版 `Blocks.WATER`（保留 `water_top_y` Codec 可选字段以向后兼容旧档 `level.dat`）。
  - [ShipyardTestService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java) & [ShipyardManager.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java)：移除 `fillWater`，清船统一恢复空气，按船体高度动态计算水面以下 6 格浸没出生高度 `originY`；新增 `scrubLegacyWaterInChunk` / `scrubLegacyWaterAround` 并挂接 `ChunkEvent.Load`，自动洗清旧 `barotrauma_shipyard` 存档中的历史真实水区块。
  - [ShipWaterMaterial.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipWaterMaterial.java)：`SeaBounds` 统一对齐 `OceanEnvironment.waterTopY` / `waterBottomY`，消除试航维度海面渲染高度偏差。

### 2. 模板旧调色板兼容 & 每船独立出厂状态预设

- **模板载入加固与版本演进**：
  - [ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)：新增 `migrateLegacyPalette(CompoundTag)`，载入结构时自动将历史模板/蓝图中的 `barotrauma:ship_core` 迁移为 `barotrauma:sonar`；载入 `sample_*` 模板前主动调用 `ShipyardBuiltins.ensureInstalled()`；全量校验拒绝与异常分支补充 `WARN` 诊断日志。
  - [ShipyardBuiltins.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBuiltins.java)：统一版本演进至 `BUILTIN_VERSION = 7`，自动检测并覆写旧盘面过期内置模板，注册旗舰默认潜艇「崔顿号 Mk.III」置顶展示，并为每艘内置船落盘独立 `state-preset.json`。
- **每船独立出厂状态预设（燃料 / 仓库 / 自动补连线 / 电力 / 弹药 / 潜水装备）**：
  - [ShipyardShipPreset.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShipPreset.java) & [ShipyardShipPresetService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShipPresetService.java)：每艘船在 `<shipDir>/state-preset.json` 维护独立配置，支持按船型自动匹配档位（`cruiser` / `scout` / `cargo` / `gunboat` / `minimal`），并兼容默认方块态缺省 `Properties.part` 的模板节点（`isMasterPart`）；覆盖反应堆燃料棒与自动控温开机、缺失供电/火控就近自动补连线（不覆写手工连线）、电池/超容充能与方块状态同步、泵自动模式、弹药箱装填、带满氧气瓶的潜水服、带燃料罐/电池的损管与潜水工具、医疗补给与货箱架补给箱配给。
  - **全链路自动生效与交互入口**：已接入 [ShipLibrary.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipLibrary.java)（`presetPath`）、[ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)（载入自动补齐 + 首次保存自动生成）、[ShipyardLibraryServer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java)（`duplicate` 同步复制预设）、[ShipyardTestService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java)（试航发船前套用）、[ShipyardCampaignLauncher.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java)（战役出航前套用）；新增 [ShipyardCommand.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java) `/barotrauma shipyard preset info|capture|apply [profile [overwrite]]` 指令及 [ShipyardEditorScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java) 校验页「应用出厂预设」「捕获本船预设」快捷按钮（复用现有指令通道，零协议变动）。

### 3. 完整潜艇造船工具链 & 旗舰默认潜艇「标准巡洋艇 · 崔顿号 Mk.III」（`sample_default_triton`）

- **语义造船构造器（运行时轻量底座）**：[ShipyardBlueprintDsl.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintDsl.java)
  - 构造期硬护栏：禁用未完成占位方块（`oxygen_tank_shelf` / `diving_suit_station`）、强制 `junction_box` 离地眼平贴墙、强制 `supercapacitor` 1.5w×1.4h 净空、校验灯具实心附着面、声明主走廊防侵入带、精确 2 格 `BulkheadDoor`（`lower`/`upper`）与门顶应急灯、同轴竖井梯原子原语与命名供电/火控连线图。
- **全维度自动验收器（测试区，不打进 Mod JAR）**：[ShipyardBlueprintVerifier.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintVerifier.java)
  - 集成真实 `ShipGeometry.scanShip` 水密/压载/连通校验（漏水判据对齐 `pocket.interiorVolume() > 0`）、**1×2 玩家碰撞盒 3D BFS 寻路**（跨门与攀爬竖井梯，校验全舱室与全部交互设备可达）、舱室拥挤度审计、真实 `ShipSimulation` 100-tick 电网级联与维生仿真，并导出多视角蓝图 JSON。
- **多视角 CAD 蓝图渲染器 & 设计规范（开发期，不打进 Mod JAR）**：[shipyard_blueprint_render.py](file:///d:/zcodeplayground/barotrauma-mc-mod/tools/shipyard_blueprint_render.py) 与 [.mex/patterns/build-submarine.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/patterns/build-submarine.md)（已登记至 [.mex/ROUTER.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/ROUTER.md) 与 [.mex/patterns/INDEX.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/patterns/INDEX.md)）。
  - 渲染外观侧视 Z 深度剪影、中轴纵剖面、上/下甲板平面图（含墙材分色、BFS 可通行区、下舱口与设备短码）及横断面切片 PNG。
- **旗舰默认潜艇「标准巡洋艇 · 崔顿号 Mk.III」**：[ShipyardDefaultSubmarineBuilder.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardDefaultSubmarineBuilder.java)（`BUILTIN_VERSION = 7`）
  - **水滴宽体双色剪影**：`41(X) × 15(Y) × 17(Z)`（中轴 `Z=8`，中段宽体 `Z=1..15`、首尾自然收窄至 `Z=3..13`），深海 `PLATING` 下壳 + `GRAY_SMOOTH` 中腰带 + 抬升 `WHITE_SMOOTH` 舰桥（5×3 环绕全景舰艏窗 + 双侧窗）+ 破浪鼻锥与敞开尾舵，共 **2,738 格**。
  - **13 间 2D 分支水密隔舱（带独立湿舱出海气闸）**：
    - **上层 8 舱**：`舰桥指挥室` ↔ `中央观景主走廊`（3 格宽玻璃廊道，经纵向水密隔墙向左右分叉出 `左舷制造工坊`、`右舷船员生活舱`、`左舷军械火控舱`、`右舷潜水准备舱(干舱)`）↔ `舰艉维生配电室`；另从潜水准备舱经独立水密内门隔离出 **`出海气闸隔离舱(湿舱)`**（不直通主走廊，独享外舷直通大海的水密出海门 + 艇顶对接舱口梯 + 专用气闸小泵 + 走廊监控窗）。
    - **下层 5 舱**：`反应堆与轮机大厅` ↔ `下层中央排水大厅`（经纵向隔墙向左右对称分叉出 `左舷货舱` 与 `右舷货舱`，共 8 座货箱架 / 32 货箱位）↔ `舰艏主压载水舱`（内腔 **2,395 格**、压载 **319 格 / 13.32%**）。
  - **外部武备与仿真指标**：艇背 `(18, 12, 8)` + 艇腹 `(21, 0, 8)` 双 5×5 `coilgun`（绑定 `BaroOrigin=[0, 64, 0]`）；13/13 舱室与全部交互设备 1×2 可达、可通行区 **845 格**、50 处供电终端 0 未供电、真实 `ShipSimulation` 稳态电压 **`1.000`**、最低含氧 **`100.00%`**。

### 4. 造船厂灯光满亮预览与下层补光

- [LightBlockEntity.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/blockentity/LightBlockEntity.java)：`serverTick` 中对 `ModDimensions.SHIPYARD` 维度跳过外部电网供电门控，使编辑区灯具直接满电压照明，消除造船厂静态搭建时的黑舱体验（航行与试航维度仍严格走真实电网电压与断电逻辑）。
- [ShipyardDefaultSubmarineBuilder.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardDefaultSubmarineBuilder.java)：为「崔顿号 Mk.III」下层轮机大厅宽翼、下层中央排水大厅、左右货舱与舰艏压载水舱补齐对称顶置荧光灯（`BUILTIN_VERSION = 7`）。

### 5. 本批变更文件清单（28 文件：19 修改 + 9 新增）

| 分类 | 状态 | 文件 | 是否打进 Mod JAR |
|---|---|---|---|
| 物理船与试航假水 | 修改 | [VsBridge.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/vs/VsBridge.java)、[VsPilot.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/vs/VsPilot.java)、[ShipyardChunkGenerator.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/ShipyardChunkGenerator.java)、[ShipyardManager.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java)、[ShipyardPlot.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardPlot.java)、[ShipyardTestService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java)、[ShipWaterMaterial.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipWaterMaterial.java)、[shipyard_test.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/data/barotrauma/dimension/shipyard_test.json) | 是 |
| 模板兼容与状态预设 | 修改 / 新增 | 修改：[ShipLibrary.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipLibrary.java)、[ShipyardBuiltins.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBuiltins.java)、[ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)、[ShipyardLibraryServer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java)、[ShipyardCampaignLauncher.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java)、[ShipyardCommand.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java)、[ShipyardEditorScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java)；新增：[ShipyardShipPreset.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShipPreset.java)、[ShipyardShipPresetService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShipPresetService.java) | 是 |
| 造船底座、旗舰艇与灯光 | 修改 / 新增 | 修改：[LightBlockEntity.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/blockentity/LightBlockEntity.java)；新增：[ShipyardBlueprintDsl.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintDsl.java)、[ShipyardDefaultSubmarineBuilder.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardDefaultSubmarineBuilder.java) | 是 |
| 自动验收与单元测试 | 新增 | [ShipyardBlueprintVerifier.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintVerifier.java)、[ShipyardDefaultSubmarineTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardDefaultSubmarineTest.java)、[ShipyardShipPresetTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardShipPresetTest.java) | 否（`src/test`） |
| 蓝图工具、MEX 与文档 | 修改 / 新增 | 修改：[.mex/ROUTER.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/ROUTER.md)、[.mex/patterns/INDEX.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/patterns/INDEX.md)、[docs/MULTI_HARNESS.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/MULTI_HARNESS.md)；新增：[tools/shipyard_blueprint_render.py](file:///d:/zcodeplayground/barotrauma-mc-mod/tools/shipyard_blueprint_render.py)、[.mex/patterns/build-submarine.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/patterns/build-submarine.md) | 否 |

---

## 二、审查与验证清单（Multi-Harness 门禁核对）

| 门禁项 | 核对结果 | 证据 / 说明 |
|---|---|---|
| 网络协议兼容性 | **通过** | 维持 `ModNetwork.PROTOCOL = "73"`；编辑器新增按钮复用已有指令发送通道，无新增/改动封包结构。 |
| 旧存档与旧模板兼容 | **通过** | `ShipyardChunkGenerator` 保留 `water_top_y` 可选 Codec；`ChunkEvent.Load` 自动洗清旧试航区块真实水；`migrateLegacyPalette` 自动迁移 `ship_core → sonar`；`BUILTIN_VERSION = 7` 自动刷新旧内置模板。 |
| GUI 缩放规范 | **通过** | [ShipyardEditorScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java) 继承 `ScaledScreen`，新增 2 枚校验页按钮严格采用设计坐标，未手写 `(width - W) / 2` 或 `pose().scale(...)`。 |
| MEX 门禁（`mex-guard`） | **通过** | 已同步新增 [.mex/patterns/build-submarine.md](file:///d:/zcodeplayground/barotrauma-mc-mod/.mex/patterns/build-submarine.md) 并更新 `.mex/ROUTER.md`、`.mex/patterns/INDEX.md` 与 `docs/MULTI_HARNESS.md`。 |
| 单元测试（造船厂包） | **42/42 通过** | `.\gradlew.bat test --tests 'com.opamb.barotrauma.world.shipyard.*' --offline --console=plain` 全绿；含 13 舱 1×2 可达、独立气闸隔离拓扑、真实 `ShipSimulation` 稳态与每船预设全链路断言。 |
| 单元测试（全量门禁） | **提交前必跑** | 从 `main` 切任务分支提交前需全量运行 `.\gradlew.bat test --offline`（当前仓库共 **100 个**测试源码文件）。 |
| 蓝图视觉 & 实机验收 | **通过** | 多视角 CAD 蓝图 `build/shipyard-preview/sample_default_triton.png` 检视通过（`VERIFY PASS`）；实机 `runClient` 确认崔顿号 Mk.III 正常装配（`密闭舱 13｜进水 0%`）、试航假水边界生效（`submerged=true @ y=-1.92` / `false @ y=-0.96`）、下层光照与出厂预设生效、退出零崩溃。 |
| 工作区无关文件隔离 | **需注意** | `.agents/`、`ai-prompts/`、`art/models/mudraptor_20261128/`、`barotrauma_promo.html` 与本批任务无关，建分支提交时必须保持隔离、不得误纳入。 |

---

## 三、近期已合并主线改动（`0e45714` → `4ecfc0a`，协议 68 → 73）

### 1. PR #117（`4ecfc0a`）：全模组优化审计、缺陷修复与核心性能瓶颈治理（协议 72 → 73）

- **高危缺陷与稳定性修复（`9c89be1`）**：
  - [SonarBlockEntity.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/blockentity/SonarBlockEntity.java) / [NavigationTerminalBlockEntity.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/blockentity/NavigationTerminalBlockEntity.java)：修复 `lastScan = Long.MIN_VALUE` 减法溢出导致客户端扫描永久跳过。
  - [UnderwaterSurvival.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/event/UnderwaterSurvival.java)：`pressureAccumulator` 移入每玩家独立 `SwimSync`，修复多人深水挤压频率错乱与漏伤。
  - [ShipWaterRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipWaterRenderer.java) / [ShipWaterMaterial.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipWaterMaterial.java) / [FlashlightRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/FlashlightRenderer.java)：视锥外跳过 `ShipWaterFlowMesh` 构造与全屏抓帧；排空前置 GL 错误、移除每帧 `glIsEnabled` 管线同步、修复 `terrain` FBO 异常泄漏与 `COILGUN_LIGHTS` 切维残留。
  - 4 类机器 BE（`Deconstructor`/`Fabricator`/`OxygenGenerator`/`Vent`）改缓存核心坐标 + 20 tick 负缓存，不再向废弃 `ShipState` 上报；`JunctionBox` 补齐负缓存；机器耐久 tick 降频 `setChanged`。
  - [HullDamageRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/HullDamageRenderer.java) / [MedicalClientHooks.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/MedicalClientHooks.java)：破口粒子按 `gameTime` + 非暂停去重、修复资源重载 `CRACK_SPRITES` 失效、增加视锥剔除；登出时关闭 `blur` 后处理滤镜。
  - [ShipState.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/ShipState.java) / [ShipFluidField.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/water/ShipFluidField.java)：隔离过滤/未过滤水盒缓存防止投毒并与 `ShipCoreBlockEntity` 同 tick 复用；流体场补齐零漂移钳位与 `bodyDirty` 门控。
  - [ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java) / [ShipyardLibraryServer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java)：按船 ID 加锁串行磁盘读写，修复异步保存与 `sendList` 竞态；[DeepSeaChunkGenerator.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/DeepSeaChunkGenerator.java) 与 [ShipyardClient.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardClient.java) 补 `volatile`。
  - 全面清理 18 处跨世界/登出/停服静态强引用与集合泄漏（`UnderwaterEffects`、`CratePreviewOverlay`、`ItemSubSlotOverlay`、`ClientVesselCache`、`InstrumentItem`、`BagManager`、`MedicalEvents`、`ShipyardTestService`、`PowerPanelState` 等）。
- **核心热路径实测收益（[OptimizationAuditBenchmarkTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/perf/OptimizationAuditBenchmarkTest.java)）**：

| 热点方法 | 压测场景 | 优化前 | 优化后 | 提升倍数 |
|---|---|---:|---:|---:|
| `ShipState.buoyancyWaterRatio` | 649 格连海空腔（`VsPilot` 3×/tick） | 4.36 ms/tick | 0.005 ms/tick | **871×** |
| `ShipFluidField.tick` | 12 舱、3,072 格、66 条门边 | 5.32 ms/tick | 0.301 ms/tick | **17.7×** |
| `CoilgunHitbox.collisionShapes` | 单门电磁炮 8 体素（+ 无炮塔维度 O(1) 短路） | 1.37 ms/门 | 0.151 ms/门 | **9.1×** |
| `ShipWaterStateBuilder.build` | 儒艮级（40×12×14） | 8.14 ms/次 | 1.184 ms/次 | **6.9×** |
| `ShipWaterStateBuilder.build` | 大船降级（90×14×28，`fullCube` 12,640→0） | 28.39 ms/次 | 4.914 ms/次 | **5.8×** |
| `ShipGeometry.scanShip` | 儒艮级 / 大船 | 23.08 / 34.59 ms | 6.40 / 13.90 ms | **3.6× / 2.5×** |
| `RouteTerrain.column` | ADVANCED CANYON 256 列/区块 | 0.989 ms/区块 | 0.382 ms/区块 | **2.6×** |
| `ShipWaterMesh.update` | 儒艮 50% 进水（`connects` 1,316→219/帧） | 0.939 ms/帧 | 0.463 ms/帧 | **2.0×** |

- **服务端 / 世界生成 / 网络 / 渲染扩展优化**：`ShipCores` 按维弱引用核心注册表、`MineralVeins` 改为 `ChunkEvent.Load` 延迟落块、`MissionInstance` 无锁 `volatile RouteSnapshot`、`DeepSeaChunkGenerator` 跳过纯水域段三重写入、`HammerheadCollision` 纯空气段粗筛、`SonarScan` 锥体预筛、`VesselPalettePacket` 调色板去重与上限校验（协议升至 73），以及 `TurretBlockEntity`/`PowerPanelState`/水面包的脏检查与同维收敛。
- **CodeRabbit 首轮 9 项审查修复（`b187d25`）**：对齐 `TurretRenderer` 透明下限；`ShipState.replaceGeometry()` 清空 `cachedPocketInteriorVolumes` 并加越界校验；`VsPilot` 改用区段 `hasOnlyAir()` 兼顾 `SHIPYARD_TEST` 与旧档清理；`MineralVeins` 同格先删后落且避让玩家方块；`ShipyardManager` 修复观察者登出恢复；`PlotClearTask` 限制每 tick 最多同步加载 4 个未加载区块；`ShipLibrary`/`ShipyardStructureIO` 统一 `ATOMIC_MOVE` 回退并在 `writeMeta` 失败时完整回滚 `structure.nbt`。
- **审计工具**：新增静态检查脚本 [audit_optimizations.py](file:///d:/zcodeplayground/barotrauma-mc-mod/tools/audit_optimizations.py) 与压测回归套件 [OptimizationAuditBenchmarkTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/perf/OptimizationAuditBenchmarkTest.java)。

### 2. PR #111（`777efed`）：四款水泥船壳墙

- 将 `SmoothCementWallBlock` 重构为通用 [CementWallBlock.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/block/CementWallBlock.java) 并接入 `HullBlock`、`ShipCoreBlockEntity`、`VsPilot` 与造船方块白名单，新增 4 款水泥船壳墙及其方块状态、模型、贴图与中英文本地化（详见 [DECOR_WALL_BLOCKS.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/DECOR_WALL_BLOCKS.md)）。

### 3. PR #101（`8afba1c`）& PR #114（`b9a6881`）：机器放置防穿模与接线盒玻璃渲染修复

- 新增 [PlacementRules.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/block/PlacementRules.java) 与 [BlockItemPlacementMixin.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/mixin/BlockItemPlacementMixin.java) 防止超宽设备放置穿模，并调整 `junction_box` 与 `supercapacitor` 几何模型（[MACHINE_PLACEMENT.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/MACHINE_PLACEMENT.md)）。
- [JunctionBoxRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/JunctionBoxRenderer.java) 调整 `glass` 子骨骼至最后绘制，修复近距离俯视时内部白罐体消失问题（[JUNCTION_BOX_RENDERING.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/JUNCTION_BOX_RENDERING.md)）。

### 4. PR #113（`52d63b4`）：第 6.4 轮扳手维修反馈与设备受损冒烟（协议 70 → 72）

- 新增 [DeviceConditionSmoke.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/DeviceConditionSmoke.java)、[DeviceSmokeParticle.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/DeviceSmokeParticle.java) 及 6 套设备受损烟雾粒子资源，打通 `RepairSession`、`DeviceRepairPanel`、`PumpScreen` 与核心设备的维修反馈，并补充 [DeviceConditionSmokeTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/ship/DeviceConditionSmokeTest.java) 与 `ShipInteractionGameTests`。

### 5. PR #109（`982aa5c`）：第 6.2 轮交互盘点 & 第 6.3 轮工具耗材（协议 68 → 70）

- 统一 [ToolConsumable.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/item/ToolConsumable.java) 耗材消耗机制（焊接枪与等离子切割器），新增随身货箱与箱子货架槽位交互（`CarriedCratePanel`、`CarriedCrateSlots`、`TankDragPacket`、`OpenCrateInventoryPacket`）、统一 [ItemTooltip.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/gui/ItemTooltip.java) 与物理船方块命中辅助 [VsBlockHit.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/ship/vs/VsBlockHit.java)（详见 [ROUND_6_2_INTERACTIONS.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/ROUND_6_2_INTERACTIONS.md)、[ROUND_6_3_TOOL_CONSUMABLES.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/ROUND_6_3_TOOL_CONSUMABLES.md)、[ITEM_TOOLTIPS.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/ITEM_TOOLTIPS.md)）。

### 6. PR #112（`0e45714`）：造船厂交互重构与三轮审查全量修复（协议 68）

- 合并独立造船厂主菜单入口与双扇气闸过场、第一人称 6 工具交互模式（`HAND`/`WIRE`/`WRENCH`/`TUNER`/`PAINTER`/`PROBE`）、`activePlot` 全链路协作权限与写锁、撤销权限/预算校验、异步保存 `projectEpoch` 防覆盖、多方块旋转 BE 完整 NBT 恢复以及试航与诊断修复闭环（详见 [docs/SHIPYARD.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/SHIPYARD.md)）。

---

## 四、中长期保留方向

- **蓝图生态**：`.barship` 导入/导出归档包、蓝图版本历史、造船厂 UI 全量 i18n。
- **战役闭环**：前哨站船厂终端（造价 / 解锁 / 回厂）与更细粒度的适航认证评分卡。
