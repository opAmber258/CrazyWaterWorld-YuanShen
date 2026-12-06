# Multi-Harness：造船厂代码审查摘要（`77c3fea` 之后）

> **基线**：`77c3fea Merge pull request #97 from opAmber258/feat/shipyard-20261129`
> **状态**：工作区未提交（45 个已追踪文件修改 + 新增造船厂运行时/网络/资源/测试文件）；`.\gradlew.bat cleanTest test --offline` 已运行通过（509 个测试，0 失败，0 跳过）。

---

## 一、主菜单直达与过场动效（Client + Mixin）

1. **独立造船厂入口与过场**
   - [ShipyardTitleMenu.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardTitleMenu.java)：在主菜单添加「造船厂」按钮，载入或创建独立存档 `barotrauma_shipyard`（创造/和平），点击后走 `ShipyardLaunchOverlay.beginFromTitle(...)`。
   - [ShipyardLaunchOverlay.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardLaunchOverlay.java)：极简深海工业双扇气闸门过场（关门 `260ms` → 实时读取进度 → 就绪保持 `160ms` → 开门 `320ms` → 顶部徽章 `1400ms`）；仅接管加载类 Screen，遇错误/确认弹窗立即退让；独立 `@Mod.EventBusSubscriber` 类 `LaunchOverlayRegistration` 避免与 [ShipyardTransitionOverlay.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardTransitionOverlay.java) 发生 Forge ASM 类名冲突。
   - [LevelLoadingScreenAccessor.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/mixin/LevelLoadingScreenAccessor.java) + [barotrauma.mixins.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/barotrauma.mixins.json)（`client` 数组）：暴露 `LevelLoadingScreen.progressListener` 提供真实区块加载百分比。
2. **首次进场踢回编辑器竞态修复**
   - [ShipyardClient.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardClient.java)：移除 `accept(ShipyardStatePacket)` 内对 `openEditor()` 的直接调用，改为在 `onClientTick` 中等待 `mc.screen == null && !ShipyardLaunchOverlay.isActive()` 后单次触发 `autoOpened`，避免延迟到达的状态包把第一人称建造玩家踢回编辑器。

---

## 二、世界平面、防呆保护与协作持久化（World + Server）

1. **台面低一格隐形世界平面 & 维度**
   - [shipyard.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/data/barotrauma/dimension/shipyard.json)、[dimension_type/shipyard.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/data/barotrauma/dimension_type/shipyard.json)、[ModDimensions.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/ModDimensions.java)、[ShipyardChunkGenerator.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/ShipyardChunkGenerator.java)：`min_y: 48`、`height: 320`、`barrier_floor_y: 62`（隐形碰撞顶面 `Y=63`），保留 65×65 石台（`Y=64`）与外围虚空观感。
   - [ShipyardManager.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java)、[DeepSeaEvents.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/event/DeepSeaEvents.java)、[ShipyardPlot.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardPlot.java)：独立存档隔离、禁地面掉落物（`ItemTossEvent` / `EntityJoinLevelEvent`）、虚空与创造防死、老存档下垫屏障及 `onRespawn` 兜底；建造下限统一收紧至 `originY()`。
2. **协作权限、写锁、区块票据与结构 IO**
   - [ShipyardSavedData.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java)（`DataVersion=2`）：支持多成员权限与写锁持久化；[ShipyardCommand.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java) 扩展权限/协作管理指令。
   - [ShipyardChunkTickets.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardChunkTickets.java)、[ShipyardStructureIO.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java)、[ShipLibrary.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipLibrary.java)、[ShipyardLibraryServer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java)：跨存档船库路径白名单校验、结构 `NbtAccounter` 限额与调色板/边界校验。
   - [ShipyardBuiltins.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBuiltins.java)、[ShipyardCampaignLauncher.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java)、[ShipyardMetrics.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardMetrics.java)。

---

## 三、第一人称交互模式、编辑器、网格与诊断（Client + Server + Network）

1. **第一人称「交互模式」与 6 专用工具**
   - 原「纯漫游」升级为独立「交互模式」（[ShipyardClient.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardClient.java)、[ShipyardFirstPersonController.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java)、[ShipyardFpToolWheelScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardFpToolWheelScreen.java)、[ShipyardInventoryScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardInventoryScreen.java)、[ShipyardKeybinds.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardKeybinds.java)）：`HAND`、`WIRE`、`WRENCH`、`TUNER`、`PAINTER`、`PROBE` 6 槽位动效工具栏，配套 6 张 32×32 像素贴图（`assets/barotrauma/textures/gui/shipyard_interact/tool_*.png`）与 3D 视口辅助（[ShipyardGhostRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java)）。
   - [ShipyardBlockPropertyScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardBlockPropertyScreen.java)（继承 `ScaledScreen`）：右侧悬浮属性调校面板，仅允许修改安全 `BlockState` 属性（隔离 `part`/`half_part`/`waterlogged`）。
   - [ShipyardInteractPacket.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ShipyardInteractPacket.java) + [ShipyardServer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java) `interact(...)`：服务端校验维度/权限/边界/预算后执行多方块原子旋转（含 `PowerBox`/`TurretPos` 连线保持）、清线、属性写入与配置刷写，并统一入撤销栈（`Ctrl+Z`）。
2. **连续绘制、可调撤销上限与造船日志**
   - [ShipyardEditPacket.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ShipyardEditPacket.java)（`action=5..8`）+ [ShipyardLogPacket.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ShipyardLogPacket.java)：`Alt+右键` 连续绘制合并为单步、`16～512` 撤销上限、可选造船日志页签与 3D 包围盒联动回滚（已加入 `requestBuildLog` 250ms 节流）。
3. **诊断一键修复、模拟进水与试航**
   - [ShipyardRepairService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardRepairService.java)、[ShipyardRepairPacket.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ShipyardRepairPacket.java)、[ShipyardValidator.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardValidator.java)、[ShipyardTestService.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java)、[ShipyardTestScenario.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestScenario.java)、[ShipCoreBlockEntity.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/blockentity/ShipCoreBlockEntity.java)、[ShipWaterRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipWaterRenderer.java)：压载占比条、模拟进水 BFS 预览、诊断补全预览/应用（双向包 + 服务端 `consumeEditBudget` 限流）、试航前自动保存及 `SHIPYARD` 水模拟修复。
4. **编辑器、网格与交互式说明书**
   - [ScaledScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/gui/ScaledScreen.java)、[ShipyardEditorScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java)、[ShipyardGridRenderer.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardGridRenderer.java)、[ShipyardLibraryScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardLibraryScreen.java)、[ShipyardManualScreen.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardManualScreen.java)、[ShipyardManualDemo.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardManualDemo.java)、[ShipyardIcons.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardIcons.java)、[ShipyardPalette.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java)、[ShipyardAnim.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardAnim.java)、[ShipyardSettings.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/client/ShipyardSettings.java)。
   - 网络协议统一升至 `PROTOCOL = "53"`（[ModNetwork.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ModNetwork.java)），同步更新 [docs/SHIPYARD.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/SHIPYARD.md) 与中英文语言键（[en_us.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/assets/barotrauma/lang/en_us.json)、[zh_cn.json](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/resources/assets/barotrauma/lang/zh_cn.json)）。

---

## 四、审查与验证清单

1. **网络包方向与限流**：[ModNetwork.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/main/java/com/opamb/barotrauma/network/ModNetwork.java) 已将双向包 `ShipyardRepairPacket` 注册方向设为 `null`，并为其加上 `consumeEditBudget` 限流；`ShipyardServer` 日志推送已加 250ms 节流。
2. **GUI 缩放规范**：全部造船厂界面均继承 `ScaledScreen`（含新增的 `ShipyardBlockPropertyScreen`），符合 [docs/GUI_SCALING_CONVENTION.md](file:///d:/zcodeplayground/barotrauma-mc-mod/docs/GUI_SCALING_CONVENTION.md)。
3. **测试覆盖**：
   - [ShipyardLaunchOverlayTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/client/ShipyardLaunchOverlayTest.java)（2 个测试）
   - [ShipyardInteractTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardInteractTest.java)（3 个测试）
   - [ShipyardFeatureAndScaleTest.java](file:///d:/zcodeplayground/barotrauma-mc-mod/src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardFeatureAndScaleTest.java)（6 个测试）
   - 全量执行 `.\gradlew.bat cleanTest test --offline` 通过（**509 个测试，0 失败，0 跳过**）。


---

## 七、协议 53 / PR #97 之后第三轮 DeepSeek 超级审查（2026-12-05）
> 审查模型：`opencode-go-chat-2/deepseek-v4.1-flash`（workflow `subagent_model` 显式指定）。  
> 范围：HEAD `77c3fea` 之后的当前工作树（协议 **53**，main 落后 origin 19 提交，未提交）。  
> 方式：12 个代码审查组 + 2 个需求/优化智能体 + 测试/构建门禁；审查员只读，未改文件、未跑客户端。  
> 原始结果：P0 × 0、P1 × 12、P2 × 42、P3 × 18；状态 {'new': 58, 'still': 14}。  
> 去重后 P1 为 **8 条**（异步保存/撤销权限等有多组重复，已合并证据）。  
> 门禁：`test` 退出码 0、`build -x test` 退出码 0；工作区 XML 复核 **509 项 0 失败**。

### 7.1 结论

没有 P0，但当前工作树仍不建议直接提交：**8 个去重后的 P1** 中，异步保存回调覆盖旧蓝图、内置模板引用已删除方块、撤销历史绕过写锁、多人 activePlot 路径缺失会直接造成数据丢失或协作失效；另有 42 个 P2、18 个 P3，集中在过场/输入穿透、旧档 y56..63 与屏障迁移、试航绑定/清理、渲染每帧扫描和 UI 状态清理。

### 7.2 去重后的 P1

#### P1-1 破坏船体/容器的掉落物与容器内容被无条件取消、永久丢失
- 状态：new；证据来源：1 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:40-42；同文件 366-375；src/main/java/com/opamb/barotrauma/registry/ModShipBlocks.java:369-377`
- 证据：onEntityJoinShipyard 在 SHIPYARD 维度对任意 ItemEntity 直接 event.setCanceled(true)（ShipyardManager.java:40-42），没有任何归还/暂存逻辑；onBreak（366-375）只做 guard/track，不接管掉落。guard 允许破坏 isShipBlock 方块，而 ModShipBlocks.isShipBlock 包含 BedBlock、BARREL、CHEST（369/376/377 行），调色板也提供床/桶/箱（ShipyardPalette.java:64-74）。用 javap -p -c 对 joined-1.20.1-...-srg.jar 核对：ChestBlock.m_6810_（onRemove）在 level.getBlockEntity 为 Container 时调用 Containers.m_19002_(dropContents)，不区分创造/生存；block 自身还有 src/main/resources/data/barotrauma/loot_tables/blocks/submarine_plating.json 的掉落表。掉落 ItemEntity 在加入世界时被取消，没有任何路径把物品还给玩家。
- 影响：在船厂破坏箱子/桶会永久丢失其中的容器内容（创造模式同样触发 onRemove 掉内容），破坏船体方块也拿不到掉落物，且无提示、无法恢复。
- 建议：在 BlockEvent.BreakEvent（或 ItemEntity 加入世界前）收集玩家造成的 Block.getDrops 与容器内容并归还/暂存到延迟归还队列；至少不要无条件取消所有来源的 ItemEntity，只拦截非玩家来源或已被回收的掉落。

#### P1-2 内置三艘模板引用已删除的 barotrauma:ship_core，全部无法载入/试航/下水
- 状态：new；证据来源：1 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBuiltins.java:74-83（palette index 1 = barotrauma:ship_core）；ShipyardStructureIO.java:367-373（未注册方块直接 return false）`
- 证据：执行 grep -rn "ship_core" src/ 只命中 ModBlockEntities.java:221 的注释、ShipyardCampaignLauncher.java:112 的报错字符串以及 ShipyardBuiltins.java:57/76；ModBlocks/ModShipBlocks 中没有任何 register("ship_core", ...)。git show 1c2eb02 显示 "- public static final RegistryObject<ShipCoreBlock> SHIP_CORE = BLOCKS.register(\"ship_core\", ..."，提交说明为 "Merge ship core into the sonar block entity"；当前船核心是 sonar（ModBlockEntities.java:220-221、SonarBlock.java:53-55）。validStructureTag 在 ShipyardStructureIO.java:371-373 对 !BuiltInRegistries.BLOCK.containsKey(location) 直接返回 false，因此三个 sample 的 palette 第 1 项必然被拒。测试 ShipyardFeatureAndScaleTest.java:78-83 只断言 palette 数量 >= 8，未调用 validStructureTag，故测试通过但功能不可用。
- 影响：船库首次安装的侦察艇/货运艇/炮艇在列表里显示 verified=true、sample=true，但 LOAD 一定走 load_failed；ShipyardCampaignLauncher.launch 也会在 validStructureTag 处拒绝。内置可用模板与新玩家试航流程完全不可用；外部/旧存档中任何含 barotrauma:ship_core 的蓝图同样永远无法加载。
- 建议：把 palette[1] 改为当前真实核方块 barotrauma:sonar（或 navigation_terminal）并在 buildSubmarineTag 中放置对应方块，devices 键同步为 sonar；增加一个直接调用 ShipyardStructureIO.validStructureTag(buildSubmarineTag(...), new Vec3i(...), origin, plot) 的测试，避免仅检查列表非空。

#### P1-3 异步保存回调在重置后回写 shipId/dirty：新工程下一次保存覆盖刚归档的旧蓝图
- 状态：new；证据来源：4 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:128-139（回调 data.setShipId）、:149-155（saveFirst 异步保存）、:163-167（随后 resetForNewProject）；ShipyardStructureIO.java:112-121（submit 后经 server.execute 回调）；ShipyardSavedData.java:297-301；ShipyardLibraryScreen.java:567-573（保存并新开按钮发送 save_starter）`
- 证据：saveAsync 在主线程 fillFromWorld/template.save 后只 IO_EXECUTOR.submit（ShipyardStructureIO.java:112），完成回调通过 server.execute 排到后续 tick（:119-120）。startNewProject 在同一次包处理中先调用 saveInternal 并立即返回（ShipyardLibraryServer.java:149-155），随后执行 plot.resetForNewProject() 清空 shipId（:166；ShipyardSavedData.java:297-301），而稍后到达的回调又执行 data.setShipId(player.getUUID(), shipId)（:131），把已经新开的工程重新绑到刚保存的旧 id。客户端「保存并新开」按钮就是发送 newProject("save_starter", ...)（ShipyardLibraryScreen.java:567-573）。LOAD（ShipyardLibraryServer.java:43-51）也相同：保存仍在途时加载另一艘船，回调会把 plot.shipId 改回旧 id。
- 影响：新开的空白/起手工程（或刚载入的蓝图）被静默绑定到上一艘蓝图；下一次普通保存命中复用分支（:116-119）直接覆盖旧 structure.nbt 与 meta，旧蓝图的 owner/verified/lastScore 一并丢失，属于正常 UI 流程可触发的数据丢失。
- 建议：给 Plot 增加 projectEpoch（resetForNewProject 与 load 成功时自增）；saveAsync 捕获 epoch，回调仅在 epoch 未变时 setShipId/发送状态；或者 saveFirst 不绑定，把 reset 放进保存完成回调里串行执行，并同样保护 LOAD 与保存竞态。
- 其他组补充：src/main/java/com/opamb/barotrauma/client/ShipyardLibraryScreen.java:567-573; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:149-168,128-133,112-119; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java:103-121; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:297-301；src/main/java/com/opamb/barotrauma/client/ShipyardLibraryScreen.java:567-574；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:149-168,128-139；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:297-301,103-117；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java:103-121；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:128-140,143-166; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardStructureIO.java:112-121

#### P1-4 第一人称旋转多方块设备重建方块实体，丢失柜内物品/燃料/船脑状态；PowerBox 按 Compound 读取恒为 (0,0,0)
- 状态：new；证据来源：1 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1911-1929, :525-529, :1248-1250`
- 证据：rotateAt 在 1911 调用 removeTargets：525-529 先 level.removeBlockEntity 再 setBlock(AIR)，容器 onRemove 已读不到 BE（不会掉落内容），随后 1912 placeWithParts 用 level.setBlockAndUpdate + block.setPlacedBy(new ItemStack(block.asItem())) 重建（1248-1250），新 BE 为默认空数据；1919-1929 只回填 PowerBox。但所有 BE 的 PowerBox 都以 long 存：EngineBlockEntity.java:257-258/267、FabricatorBlockEntity.java:547/577、DrainPumpBlockEntity.java:342/360、DeconstructorBlockEntity.java:473/490。oldMasterBe.getCompound("PowerBox") 对 LongTag 返回空 CompoundTag（javap 反汇编 CompoundTag.m_128469_：类型非 10 时 new CompoundTag()），NbtUtils.readBlockPos 实为 new BlockPos(getInt("X"),getInt("Y"),getInt("Z"))（javap 反汇编 m_129239_ 三次调用 m_128451_），于是 consumer.setPowerBox((0,0,0))；ShipSimulation.java:679-681 与 1794-1804 的 boxConnected((0,0,0)) 因 boxes 无此键返回 false。
- 影响：旋转已接线的引擎/加工台/解构仪/压载泵后，PowerBox 被写成不存在的 (0,0,0)，电力仿真判定支路断开（引擎/加工设备在试航中不工作，3D 连线画到世界原点）；旋转反应堆/钢柜/加工台会静默清空燃料与容器物品（removeBlockEntity 先于 onRemove，且 ItemStack 为空，物品既不掉落也不迁移）。文档 MULTI_HARNESS.md:36 声称『含 PowerBox/TurretPos 连线保持』。撤销只在当前会话有效：clearPlayer 在登出时清空 UNDO（ShipyardServer.java:1327-1335），跨会话即永久丢失。
- 建议：旋转前用 level.getBlockEntity(masterPos).saveWithoutMetadata() 完整快照主 BE，placeWithParts 成功后 be.load(oldTag) 整体恢复（加载后再按新 PART/FACING 校正），不要逐字段 cherry-pick；若保留字段级回填，PowerBox 必须用 BlockPos.of(tag.getLong("PowerBox")) 读取，并补一个 long 编码的单测。

#### P1-5 撤销/重做/回滚到步骤绕过权限/写锁/地块校验，且未绑定地块代次
- 状态：new；证据来源：2 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:358-366,409-419,1617-1659,1675-1690；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:143-161`
- 证据：edit() 在 359-366 行先处理 action 3/4（undo/redo）并直接 return，insidePlot/canEdit/consumeEditBudget 到 409-419 行才执行；undoOne/redo 只按玩家 UUID 取会话历史并 apply 绝对坐标（1617-1659、1675-1690），不解析 activePlot、不校验 plot/角色/写锁。kickMember 仅 members.remove + plot.writeLockOwner 清理 + leaveSharedPlot（ShipyardCommand.java:153-157），不调用 clearPlayer；clearPlayer 只在登出（ShipyardManager.java:287）、载入/新工程（ShipyardCommand.java:224、ShipyardLibraryServer.java:45,164）调用。action 5 可把撤销上限设到 512，appendToLastBatch 的 cellLimit=max(8192, limit*128)=65536（ShipyardServer.java:1445,1455-1461），随后一次 undo/redo 即重放整批且 action 3/4 无 consumeEditBudget（仅 action 1/2/6 在 417 行计费）。
- 影响：被移除的协作者、或主人开启写锁期间的 BUILDER，仍可通过 Ctrl+Z/Ctrl+Y 继续写入/删除共享地块，能覆盖地块主人之后放置的方块，写锁形同虚设；无预算的 undo/redo 刷包可让服务端每包执行数万次 setBlockAndUpdate/setBlockEntity 与核心重扫调度，卡住主线程。
- 建议：把 activePlot 解析、insidePlot 与 canEdit 校验、限流提前到 action 分发之前；Batch 记录 plot.index+地块代次，kick/换船/新工程时作废；撤销/重做按涉及格数计费或限流；action 5/7/8 同样做权限与预算校验。
- 其他组补充：src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:333-338,359-366,1583-1610,1617-1638,1675-1690,1692-1700；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:56-60,136,143-160,190；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:45,164；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:224

#### P1-6 撤销/重做/回滚到步骤没有编辑预算或按格计费，单包可触发数万次 setBlockAndUpdate
- 状态：new；证据来源：1 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:359-366,377-385,417,1418-1434,1598-1610,1617-1658,1675-1690；src/main/java/com/opamb/barotrauma/network/ShipyardEditPacket.java:101-110`
- 证据：edit(...) 中 action 3/4 在 359-366 行直接调用 undo/redo 并 return；action 7 在 377-385 行只做 250ms 时间节流；consumeEditBudget 只在 417 行对 action 1/2/6 生效。undoOne(1625-1632) 与 redo(1647-1653) 对批次内每个 Change 调 apply，apply 用 removeBlock/setBlockAndUpdate(1675-1690)，没有格数预算。批次规模可达：框选删除 targets 上限 16,384（652），填充 changes 上限 4,096（748，ShipyardShapes.java:41），连续绘制在 undoLimit=512 时 cellLimit=65,536（1445、1455、1569）。ShipyardEditPacket.handle 仅 enqueueWork（101-110），无其他限速。
- 影响：创意/OP 玩家用一次 fill/clear 建立大批次后，交替发送 action 3/4 就能以网络包速率反复重放上千到数万次带邻居更新的方块写入；不需要再消耗编辑令牌，也不受 action 7 的 250ms 限制。可造成服务端 tick 长时间卡顿/看门狗风险，且 action 7 单包也可回滚最高约 65,536 格。
- 建议：把 action 3/4/7 纳入 consumeEditBudget（按批次格数计费，如 ceil(cells/256)），3/4 复用 250ms 节流；对单包回滚格数设硬上限，超出部分进入跨 tick 队列按 8,192 格/tick 预算执行；同时限制单批 append 的最大格数。

#### P1-7 登出/关服只清起点：远航残骸留在 SHIPYARD_TEST，残骸核心继续模拟并广播水包
- 状态：new；证据来源：1 组审查
- 位置：`ShipyardManager.java:265-282, 297-306；ShipyardTestService.java:410-421（clearTestArea）；对照 stop 的 ShipyardTestService.java:316-330；VsPilot.java:3160-3165, 3009-3015, 3314；ShipCoreBlockEntity.java:191, 287-296；ShipWaterRenderer.java:113, 154-162`
- 证据：登出路径在 ShipyardManager.java:297-306 先 VsPilot.dock(test,true)，随后只调用 ShipyardTestService.clearTestArea(...) 再 data.endTest()；clearTestArea（ShipyardTestService.java:410-421）只清 data.testOriginX()-12..testMaxX+12、testOriginY()-8..testMaxY+12（y 上界），而 git diff 显示工作树把旧值 ±96（x/z）和 -128..+96（y）收窄成了 ±12/-8..+12。stop() 的正确清场在 316-330 同时清起点和 VsPilot.shipPosition() 附近；登出路径没有后者。VsPilot.dock 用当前刚体位置减 assembledPos 得到 dx/dy/dz（3160-3165），restoreBlocks 把整船按该位移铺回当前位置（3009-3015、3314），因此船驶离起点超过 ~12 格后登出，整船残骸留在 SHIPYARD_TEST；data.endTest() 又把 testOrigin 清零，之后没有任何按残骸位置的清理入口。残骸核心在 SHIPYARD_TEST 不会被跳过（ShipCoreBlockEntity.java:191 只排除 SHIPYARD），会继续 tick 并每 2 tick 广播 ShipWaterStatePacket（287-296）；客户端 ShipWaterRenderer 只有一个 state 槽（113，accept 直接覆盖 154-162），HullDamageRenderer 同样单槽（72/80-82），会与下一艘试航船的水面/干湿/耐久显示互相覆盖。onServerStopped（ShipyardManager.java:265-282）连起点清场都没有。
- 影响：任何玩家在试航中登出（或服务器在试航中关闭）后，试航副本残骸+船核心常驻 test 维度；下次试航时残骸核心的 10Hz 水包会覆盖真实试航船的水包，dryAt/氧气/落水判定可能按错误船的盒子计算；finishLaunch 的 coresNear(...)（ShipyardTestService.java:201-212）还可能把残骸核心当作离船体中心最近的核心取走，导致装配/传送进错船。
- 建议：把 stop() 的两段清场（起点 + dock 前记录的 VsPilot.shipPosition 及其船体半径）抽成共用 cleanup，onLogout 和 onServerStopped 都调用；cleanup 必须在 data.endTest() 之前完成，或把最后船体位置写入 ShipyardSavedData 供重启后清理。恢复 clearTestArea 的覆盖范围（至少覆盖整船半径），不要只用 ±12。

#### P1-8 5 处协作入口仍用 data.plot() 而非 activePlot()，被邀请成员的交互/连线/传送/试航/船库失效
- 状态：still；证据来源：1 组审查
- 位置：`src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1785（interact）；src/main/java/com/opamb/barotrauma/network/ShipyardRequestPacket.java:44；ShipyardWirePacket.java:50；ShipyardTeleportPacket.java:35；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java:113；ShipyardLibraryServer.java:32、:102`
- 证据：ShipyardSavedData.java:47-57 的 activePlot() 才会返回 joinPlot 指向的共享地块；ShipyardCommand.java:169-173 的 visit 只调用 joinPlot，不给成员分配/切换自有 plot。对照：edit/fill/paste/refresh/Repair 包都用 activePlot（ShipyardServer.java:358、:567、:830、:1694，ShipyardRepairPacket.java:84）。而 interact 在 :1785 取 data.plot()，:1787-1789 随即以 outside plot 拒绝；WirePacket:50、TeleportPacket:35、TestService:113、LibraryServer:32/102 同样取自有 plot，成员进入分支后 plot==null 直接 return/return 0。ShipyardFeatureAndScaleTest.java:46-53 明确断言 builder 的 activePlot 是共享地块且 canEdit，证明这是预期的协作语义。
- 影响：协作者（Role.BUILDER）通过 /barotrauma shipyard visit 进入共享地块后：6 种第一人称工具（旋转/翻转/属性调节/涂刷/清线）全部被拒并弹「outside plot」；设备连线静默失败；Tab 回第一人称的传送被忽略；试航提示「未找到当前造船厂地块」；船库里连保存/加载也直接返回。协议 53 主打的协作 + 第一人称交互只有 owner 可用。
- 建议：把这 6 处 data.plot(...) 改为 data.activePlot(...)；同时把 ShipyardSavedData.setDirty(UUID, boolean)（:111-117）改成按 Plot 写入，否则成员的编辑永远标不到共享地块。

### 7.3 P2 / P3 全量条目（按审查组）

**启动/主菜单/过场**

- [P2/new] auto-open 未检查 ShipyardLaunchOverlay.isActive()，编辑器在过场关门期间打开 — `src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2783-2786; docs/MULTI_HARNESS.md:15`
- [P2/new] 试航排队或分批清理时遮罩 5s 后自行打开，实际起航晚到且无遮罩 — `src/main/java/com/opamb/barotrauma/client/ShipyardTransitionOverlay.java:41,165-191; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardTestService.java:60-71,96-97,169-172,458-460; src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java:107-158`
- [P3/new] 关门 LOADING 阶段只拦 ScreenEvent，screen==null 时游戏输入与 FP 工具仍可穿透 — `src/main/java/com/opamb/barotrauma/client/ShipyardLaunchOverlay.java:185-203; src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java:193-200,642-648,664-676; src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2788-2790`
- [P3/new] ESC/取消只隐藏遮罩，不取消已启动的世界加载或试航请求 — `src/main/java/com/opamb/barotrauma/client/ShipyardLaunchOverlay.java:117-128,192-203; src/main/java/com/opamb/barotrauma/client/ShipyardTransitionOverlay.java:62-69; src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:3306-3309`
- [P3/new] 固定目录加 Files.isDirectory 判定让残留目录永久卡死入口；同名普通存档被误判为独立造船厂 — `src/main/java/com/opamb/barotrauma/client/ShipyardTitleMenu.java:52-55,65-69; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:99-104,121-123; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:131-136`
- [P3/new] start() 拒绝启动时调用方仍发送试航包，可能无过场瞬移 — `src/main/java/com/opamb/barotrauma/client/ShipyardTransitionOverlay.java:71-90; src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:2389-2398; src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2742-2745`

**世界平面与防呆**

- [P2/new] ItemToss 取消后用 Inventory.add 归还，背包放不下时物品被静默销毁 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:54-65（第 60 行 add、63 行 cancel）`
- [P2/new] 旧档 y=56..63 的船体/容器方块被新下界锁死，且不进蓝图/试航拷贝 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:533-538；ShipyardManager.java:378-400；ShipyardPlot.java:71；ShipyardStructureIO.java:55/94/272；ShipyardTestService.java:141`
- [P2/new] 旧区块没有世界屏障，仅靠玩家脚下 3×3 补丁；登录又把 Y=63 平面判为越界 — `src/main/java/com/opamb/barotrauma/world/ShipyardChunkGenerator.java:119-126；ShipyardManager.java:188-215；ShipyardManager.java:150；src/main/resources/data/barotrauma/dimension/shipyard.json:9-11；dimension_type/shipyard.json:10-13`
- [P2/new] 试航中死亡/离开试航维度不会释放 testOwner；onRespawn 也不补飞行 — `ShipyardManager.java:330-350；ShipyardTestService.java:100-103/279-292；ShipyardTestPacket.java:35-41；ShipyardEditorScreen.java:2391；ShipyardClient.java:351-353`
- [P3/new] 独立存档识别仅凭可编辑的世界名/文件夹名，且 Standalone 标记只写不删 — `ShipyardManager.java:90-111；ShipyardSavedData.java:127-136/192-194/222；ShipyardManager.java:121-124/475-479；ShipyardTitleMenu.java:25-26；DeepSeaEvents.java:107`

**Shipyard 协作/权限/票据**

- [P2/new] 协作路径只有 edit/fill/paste/repair 使用 activePlot，交互/连线/状态请求/传送/地块守卫仍取玩家自己的地块，共享地块第一人称工具失效 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1784-1794；src/main/java/com/opamb/barotrauma/network/ShipyardWirePacket.java:49-54；src/main/java/com/opamb/barotrauma/network/ShipyardRequestPacket.java:44-48；src/main/java/com/opamb/barotrauma/network/ShipyardTeleportPacket.java:35-36；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:383-387,408-409`
- [P2/new] 协作者编辑把 dirty 标记写到编辑者自己的地块，共享地块主人的“未保存”状态永远不置位，载入/新工程会静默覆盖协作者改动 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:111-117；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:358,496-497,624-625,811-813,945-946,1692-1700`
- [P2/new] 写锁只能锁定自己的地块、成员无法取得/转让，且锁随 DataVersion=2 持久化但断线/停服不释放 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:59-62,143-161,180-194；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:262,329-335,378-380,427-429；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:284-292；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1341-1358`
- [P3/new] 区块票据被 flushDirtyCoresNow 全局 clearAll 清掉，release() 从未调用，60s 保活与“离开释放”语义失效 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardChunkTickets.java:19,29-77；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1366-1372,1729-1736,962,1798；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:454`
- [P3/new] /barotrauma shipyard visit 不记录返回点、不处理进行中的试航，离开时会把被邀请者送回主世界出生点或旧返回点 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:163-178；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:284-326,470-509`

**船库/结构IO/内置/战役**

- [P2/new] 战役下水的“原子回滚”不原子：备份不含空气且回滚前不清空放置区，失败会把整艘蓝图留在世界里 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java:97-101（backup.fillFromWorld(..., Blocks.AIR)）、:102-108（placeInWorld）、:131-139（catch 只 backup.placeInWorld 并提示“已原子回滚”）；对照 ShipyardStructureIO.java:292-307`
- [P2/new] 下水选核只按距离、不校验是否属于本蓝图，可能改写/吞并附近静态船的 core 与船体（含出生点初始潜艇） — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java:109-124；ShipCores.java:87-118；ShipState.java:562-609；StarterSub.java:281-284, 328-390, 543-566`
- [P2/new] 异步保存的 ID 分配存在 TOCTOU：同名并发保存会把另一名玩家的新蓝图静默覆盖 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:116-119（uniqueId 选 id）、:272-284（仅 Files.isDirectory 占用检查）；ShipyardStructureIO.java:112-121（submit）、:128-129（IO 线程才 createDirectories）；ShipyardLibraryScreen.java:112-123（默认名）`
- [P2/new] meta 的 tag/lastScenario 按 48 字符裁剪，但网络包只允许 24/32 字符，外部编辑后船库列表编码抛 EncoderException — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipLibrary.java:144,147（readMeta clip 48）、:178-189（writeMeta 不裁剪）；src/main/java/com/opamb/barotrauma/network/ShipyardLibraryListPacket.java:49,52；ShipyardLibraryServer.java:230-238`

**第一人称交互**

- [P2/new] 共享地块的协作者无法使用 6 个交互工具：interact/wire 用 plot() 而非 activePlot() — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1785; src/main/java/com/opamb/barotrauma/network/ShipyardWirePacket.java:50; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:43-57`
- [P2/new] 属性面板/翻转绕过多方块安全路径：half 未隔离，facing/open 可把设备写成主从不一致 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1817-1819,2032-2046,2081-2111; src/main/java/com/opamb/barotrauma/client/ShipyardBlockPropertyScreen.java:125-157; src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java:544-552; src/main/java/com/opamb/barotrauma/block/BulkheadDoorBlock.java:209-239`
- [P2/new] 清线对地块 X×Z 逐格扫描，同一区块重复 256 次且无 tick 预算 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1969-1987,1780; src/main/java/com/opamb/barotrauma/world/ModDimensions.java:50`
- [P2/new] 清空连线不进入撤销栈，面板却提示 Ctrl+Z 可撤销 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1956-1997; src/main/java/com/opamb/barotrauma/client/ShipyardBlockPropertyScreen.java:183-191`
- [P2/still] WIRE 包无编辑预算，且每个包触发全量校验与状态回包，存在放大 DoS — `src/main/java/com/opamb/barotrauma/network/ShipyardWirePacket.java:57-69; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardValidator.java:131-168`

**交互服务端与撤销日志**

- [P2/new] 250ms 日志节流可被 push 与订阅开关绕过，全量日志可被小包放大刷出 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:62-63,387-397,1433,1470,1482-1498,1500-1557`
- [P2/new] 共享地块下 interact/RequestPacket 使用 plot() 而非 activePlot()，协作者工具失效并加载错误船台 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1784-1793；src/main/java/com/opamb/barotrauma/network/ShipyardRequestPacket.java:44-49；对照 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:358,567 与 src/main/java/com/opamb/barotrauma/network/ShipyardRepairPacket.java:84；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:43-57`
- [P2/new] 清线工具修改多方块实体但不入撤销/日志，且每次点击做 O(地块面积×BE) 扫描 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1804-1806,1956-1997；docs/MULTI_HARNESS.md:36；src/main/java/com/opamb/barotrauma/world/ModDimensions.java:50`
- [P2/new] 诊断修复接受任意船方块（含多方块），直接 setBlockAndUpdate 生成残缺多段结构 — `src/main/java/com/opamb/barotrauma/network/ShipyardRepairPacket.java:101-112；src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:2708-2712；src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1290-1308；对照 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:438,1210-1268；src/main/java/com/opamb/barotrauma/registry/ModShipBlocks.java:367；src/main/java/com/opamb/barotrauma/block/BulkheadDoorBlock.java:72`

**ShipyardValidator / ShipyardRepairService / ShipyardTestService / ShipCoreBlockEntity / ShipWaterRenderer**

- [P2/new] 删除船壳块形成的空气破洞被整舱判成船外：水密检查漏报，漏水诊断无候选 — `ShipyardValidator.java:125-126, 289-293, 367-370；ShipGeometry.java:736-781；ShipyardServer.java:524-528；ShipyardTestService.java:124-126；ShipyardLibraryServer.java:126`
- [P2/new] 漏水补壳在 0% 破口船上会把钢板补进舱内，且永远修不到破口本身 — `ShipyardValidator.java:387-394；ShipyardRepairService.java:61-75, 206-214；ShipCoreBlockEntity.java:766-774；ShipGeometry.java:736-781`
- [P2/new] 试航剧本/评分状态是进程级且归属错误：任意玩家的起航请求可改写他人当前试航的剧本，队列还会丢掉剧本 — `ShipyardTestService.java:85, 96-103, 60-70, 124-126, 346-362, 365-373；ShipyardTestPacket.java:35-40；ShipyardEditorScreen.java:2397；ShipyardCommand.java:68-77`
- [P2/new] 共享地块成员试航读的是自己的 plot，不是正在编辑的 activePlot — `ShipyardTestService.java:113；ShipyardRepairPacket.java:84-87；ShipyardManager.java:437-438；ShipyardSavedData.java:37-49`
- [P3/new] 多核心选择不一致：修复盲取 cores.get(0)，校验取离地块原点最近的核心，试航取离船体中心最近的核心 — `ShipyardRepairService.java:185-203；ShipyardValidator.java:91-101, 118, 273, 335-342；ShipyardTestService.java:209-212；ShipCores.java:87-109；SonarBlockEntity.java:24；NavigationTerminalBlockEntity.java:24`

**编辑器UI/网格**

- [P2/still] 船库行双击载入的「未保存覆盖」确认可被同一行第三次快速点击绕过，未存船坞被直接载入覆盖 — `src/main/java/com/opamb/barotrauma/client/ShipyardLibraryScreen.java:635-640,686-697,483-489; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardLibraryServer.java:42-47`
- [P2/new] 造船日志订阅与编辑器/日志页签生命周期脱钩，关闭编辑器或未打开日志页签时服务端仍对每次连续绘制全量推送日志 — `src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:305-307,328-329,2537-2546; src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2697-2720; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:62-63,387-398,1436-1471,1500-1507`
- [P2/still] 框选拖拽把面板下方的射线当作选区终点，并在 UI 上松手时照样提交，可能误填/误删大块区域 — `src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:3114-3121,3138-3151,3199-3202,3226-3239; src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2564-2604; src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:65-72`
- [P3/new] 说明书「重看引导」只清客户端标志，已被服务端标记 onboarded 的地块永远不会再显示新手卡 — `src/main/java/com/opamb/barotrauma/client/ShipyardManualScreen.java:361-364; src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2184-2197; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:400-406`
- [P3/still] 说明书改键界面把 Tab/1-4 显示为「已绑定」，实际被 ShipyardKeybinds 静默拒绝 — `src/main/java/com/opamb/barotrauma/client/ShipyardManualScreen.java:447-462; src/main/java/com/opamb/barotrauma/client/ShipyardKeybinds.java:101-113`

**渲染与说明书演示（ShipyardGhostRenderer / ShipyardManualDemo / ShipyardAnim / ShipyardLaunchOverlay / ShipyardTransitionOverlay / ShipyardIcons / 32×32 贴图）**

- [P2/still] 粘贴预览每帧对整份剪贴板做冲突扫描并逐格分配 BlockPos（最多 4096 格） — `src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:448-459、470-473、484-488；上限来源 src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:1726-1739 与 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShapes.java:40`
- [P2/new] 模拟进水/修复路径预览每帧无上限绘制最多 4096 个半透明盒，且 debugQuads 每帧按相机距离排序 — `src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:95-97、107-111、621-661（drawBox 见 917-932）；数据上限 src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:1275、src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardRepairService.java:26`
- [P2/still] 椭球拖拽预览每帧全量收集所有外壳格只为取 count，最多 16k 格判定 + 4096 次分配（≤512 时还会收集第二遍） — `src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:508-511、584-585；实现 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShapes.java:126-191`
- [P3/still] 未通电用电器扫描被 16,384 次上限按 x→y→z 顺序截断，大船只有最底部几层会被高亮（功能静默失效） — `src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:367-397（383 行 `if (++scanned > 16_384) break;`）；范围来源 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardValidator.java:250-271`
- [P3/new] 3D 演示每帧 new 一批 ItemStack 并逐方块 endBatch，带来持续小对象分配与数十~上百次绘制/状态切换 — `src/main/java/com/opamb/barotrauma/client/ShipyardManualDemo.java:332-342、451、568-589；逐方块刷新 src/main/java/com/opamb/barotrauma/client/ShipyardManualDemo.java:926-936`
- [P3/still] 虚影每帧现算 footprint 列表并做 toLowerCase 字符串分配（镜像时每帧两次） — `src/main/java/com/opamb/barotrauma/client/ShipyardGhostRenderer.java:680-681；实现 src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardShapes.java:384-426`

**网络/文档（Shipyard 协议 53）**

- [P2/still] UNDO/REDO/UNDO_TO_STEP 在权限、地块与编辑预算检查之前执行，被踢或被写锁的协作者仍可无限制改方块 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:359-366（action 3/4）、:377-386（action 7）、:409-416（plot/canEdit 检查）、:417（预算只覆盖 action 1/2/6）、:1625-1638（undoOne 直接回放）、:1675-1690（apply→setBlockAndUpdate）`
- [P2/still] 建造日志每次编辑全量重发且 sendBuildLog 未限流，action 8 退订再订阅还能清掉 250ms 时间戳绕过节流 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1433、:1470（push/append 直接 sendBuildLog）、:1482-1498（仅 requestBuildLog 限流）、:1500-1526（sendBuildLog 无时间检查）、:1528-1558（toLogEntry 每次遍历全部 Change）、:387-398（action 8）、:69-85（令牌桶 40/s）`
- [P2/still] 诊断修复落地不置 plot.dirty，未保存提示与加载/新开覆盖确认失效，修复结果可被静默覆盖 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1290-1318（applyRepairBatch 只有 push/trackChanges/schedule）、:1849-1850（interact 的对照写法）、:661-663、:758-759；ShipyardSavedData.java:111-117；ShipyardStatePacket.java:26；client/ShipyardLibraryScreen.java:686-690、:565-576、:589；ShipyardLibraryServer.java:39-44`
- [P2/still] 修复材料取客户端调色板任意 isShipBlock，applyRepairBatch 用 setBlockAndUpdate 只写主段，一次可落最多 4096 个残缺多方块设备 — `src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:2709-2712；network/ShipyardRepairPacket.java:101-112；world/shipyard/ShipyardServer.java:1296-1308（normalizeMasterPart + setBlockAndUpdate）、:1210-1269（placeWithParts 才是完整放置路径）、:1048-1071；block/ReactorBlock.java:174-185；client/ShipyardPalette.java:106-108；registry/ModShipBlocks.java:330-332`
- [P3/still] 协议版本在 docs/SHIPYARD.md 内自相矛盾（52 vs 53），MULTI_HARNESS 声称已同步，.mex/ROUTER 仍写 49/51 — `docs/SHIPYARD.md:3（「当前协议 **52**」）与 :23（「（协议 53）」）；src/main/java/com/opamb/barotrauma/network/ModNetwork.java:51-53；docs/MULTI_HARNESS.md:43、:49；.mex/ROUTER.md:74、:83`

**客户端状态**

- [P2/new] 默认工具键与原生键位冲突（L/P/F/C/X/Tab），且可重绑键被首人称硬编码分支遮蔽 — `src/main/java/com/opamb/barotrauma/client/ShipyardKeybinds.java:22-45,103-107；src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java:705-727,736-763；run-client/options.txt:96-111；src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:71-78`
- [P3/new] 船库改名/工程名输入在窗口缩放或后台列表刷新时被清空 — `src/main/java/com/opamb/barotrauma/client/ShipyardLibraryScreen.java:82-110,139-155,166-180`
- [P3/new] 工程背包抓起的快捷栏条目只在 onClose 恢复；界面被 setScreen 替换（死亡/维度切换等）时不恢复且源槽已清空 — `src/main/java/com/opamb/barotrauma/client/ShipyardInventoryScreen.java:85-120,585-592；src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:2750-2769`
- [P3/new] 属性调节器/说明书打开时船厂 HUD 消失、原版 HUD 显隐状态不一致 — `src/main/java/com/opamb/barotrauma/client/ShipyardFirstPersonController.java:160-190,504-507,784-787；src/main/java/com/opamb/barotrauma/client/ShipyardInventoryScreen.java:432；src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:361-363`
- [P3/new] Q/I 快捷键折叠停靠栏/属性栏不落盘，关闭再打开编辑器即回退 — `src/main/java/com/opamb/barotrauma/client/ShipyardEditorScreen.java:178-184,2522-2533,3345-3353；src/main/java/com/opamb/barotrauma/client/ShipyardSettings.java:106-109；src/main/java/com/opamb/barotrauma/client/ShipyardClient.java:348,2689`

**服务端/跨模块**

- [P2/new] 撤销/重做绕过写锁与地块成员校验，被踢成员仍可改写他人地块 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:359-366,1617-1639,1641-1659; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:329-335`
- [P2/new] 第一人称旋转多方块设备会重建方块实体，丢失柜内物品/反应堆燃料/船脑水位与耐久 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:1900-1949 (关键 1911-1929); src/main/java/com/opamb/barotrauma/blockentity/CabinetBlockEntity.java:51,171; src/main/java/com/opamb/barotrauma/blockentity/ShipCoreBlockEntity.java:818-863`
- [P2/new] 共享地块 activePlot 是进程内会话状态：重连/进入后仍指向他人地块，且一半入口读自己地块 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardManager.java:284-288,143-158,421-468,383; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:358,1785; src/main/java/com/opamb/barotrauma/network/ShipyardWirePacket.java:50; src/main/java/com/opamb/barotrauma/network/ShipyardTeleportPacket.java:35; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardSavedData.java:28,188-210`
- [P2/new] 撤销/重做/回滚到步骤没有编辑预算或按格计费，单包可触发数万次 setBlockAndUpdate（主线程 DoS） — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardServer.java:359-386,1418-1471,1560-1573,1583-1611,1617-1690`
- [P2/new] 任意玩家可执行 /barotrauma shipyard launch，把任意 verified（含内置 sample）蓝图实体化到任意非船厂维度 — `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCommand.java:78-93,95-123; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardCampaignLauncher.java:52-64,83,102-108; src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBuiltins.java:64-66`

### 7.4 需求架构师：10 条产品/体验提案

以当前工作树源码为基线（协议 53，ModNetwork.java:53）只读审阅了船库、协作权限、试航、战役下水与校验链路；未运行 Gradle/客户端，以下均为静态证据。底座已完整，但面向社区/服务器的生态层还缺三块 P0：船库只能服务端导出裸 NBT、没有导入（ShipyardStructureIO.java:430-445；ShipyardLibraryActionPacket.java:13-21）；保存直接覆盖、无版本历史，且「保存并新开」在异步回调前清场（ShipyardStructureIO.java:130-134；ShipyardLibraryServer.java:149-168）；共享地块的船库/试航/第一人称仍按自己的 plot 而非 activePlot（ShipyardLibraryServer.java:31-35、ShipyardTestService.java:113、ShipyardManager.java:383）。其余证据分列于 10 条：适航只判连通+水密（ShipyardLibraryServer.java:125-126）、列表 512 条上限（ShipyardLibraryListPacket.java:22-33）、战役仅命令入口（ShipyardCommand.java:78-93）、未知方块整船拒绝（ShipyardStructureIO.java:367-383）、311 个硬编码中文字面量（本次统计）等。另：docs/SHIPYARD.md:3 仍写协议 52，与代码 53 不一致。

- **[P0/L] 可导入导出的 .barship 蓝图包与客户端↔服务端传输**（蓝图生态 / 外部工具）  
  为什么：船库已能保存/加载/克隆/改名/导出并记录 owner/verified（ShipyardLibraryServer.java:36-89），但导出只复制 structure.nbt（ShipyardStructureIO.java:430-445），作者、认证、评分、标签全部丢失；网络动作只有 1-9（ShipyardLibraryActionPacket.java:13-21），没有 import/upload/download。社区分享目前只能手工拷服务端 gameDir（ShipLibrary.java:50-52），玩家之间无法在游戏内交换船。  
  用户价值：玩家可把作品打包发给朋友或服务器；服主可批量收录社区船；跨服搬迁船库时作者/认证/评分不丢；外部工具作者有稳定的包格式与校验入口。  
  当前差距：导出=裸 NBT，meta 不随包（ShipyardStructureIO.java:430-445）；无导入动作/命令/UI（ShipyardLibraryActionPacket.java:13-21）；meta 无 sha256/来源/许可证字段（ShipLibrary.java:157-200）；船库根在服务端 gameDir（ShipLibrary.java:50-52），多人客户端拿不到文件；`load` 只接受 id，不接受文件或字节（ShipyardStructureIO.java:232）。  
  验收：定义 `.barship`（zip：meta.json、structure.nbt、manifest.json 含 sha256/schema/license，可选 preview.png）；提供 `/barotrauma shipyard library import <file>` 与船库 UI 导入；导入到船库时校验 64 MiB、palette、坐标、尺寸与 sha256，载入地块时再校验地块边界，失败给出具体原因；导入后作者/认证/评分/标签完整显示；导出默认生成 `.barship` 并保留裸 NBT 选项，往返后方块哈希一致；客户端可下载服务端条目到本地 imports、上传本地包（8 MiB、每玩家 1 次/5s）；fixture 集成测试覆盖往返一致、篡改 sha 拒绝、超大文件拒绝。
- **[P0/M] 蓝图版本历史与事务化「保存/新开」**（数据安全 / 版本管理）  
  为什么：每次保存都直接 `REPLACE_EXISTING` 覆盖 structure.nbt（ShipyardStructureIO.java:130-134），没有历史；「保存并新开」先提交异步保存就清空船台（ShipyardLibraryServer.java:149-168），回调还会把旧 shipId 写回已重置的新工程（ShipyardLibraryServer.java:128-139、ShipyardSavedData.java:297-301），失败时可能丢失当前船。蓝图越大，误覆盖和误清场的代价越高。  
  用户价值：误删/误覆盖可回滚；能比较两版设计差异；服主可审计版本；「保存并新开」不会再把旧蓝图覆盖成起手板。  
  当前差距：无 history 目录/版本号/diff；保存是单文件原子覆盖（ShipyardStructureIO.java:124-141）；`saveAsync` 先同步快照再异步写（ShipyardStructureIO.java:85-122），`startNewProject` 不等待回调即 `resetToNewShip`（ShipyardLibraryServer.java:157-166）；`resetForNewProject` 清空 shipId 后，异步回调又 `setShipId`（ShipyardSavedData.java:297-301、ShipyardLibraryServer.java:130-133）。  
  验收：每次保存、新开、载入覆盖前写 history/<timestamp>-<reason>.nbt 与小 meta，默认保留最近 10 版；船库详情新增「版本」页签，显示时间/作者/方块数，支持逐版 diff（±方块/设备计数、可定位坐标）和一键恢复，恢复本身也生成新版本；「保存并新开」改为事务：保存回调成功后才清场，失败则中止并保留船台，回调不得覆盖新工程 shipId；测试覆盖异步写失败、连续保存 12 次只留 10 版、恢复后方块哈希一致。
- **[P0/L] 共享地块全链路协作：成员面板、审计日志、按人回滚**（多人协作治理）  
  为什么：角色、写锁、invite/kick/visit 已有（ShipyardSavedData.java:245-247、ShipyardCommand.java:50-67），但船库保存/加载仍取 `data.plot`（ShipyardLibraryServer.java:31-35）、试航也取 `data.plot`（ShipyardTestService.java:113）、第一人称 guard 用自己地块（ShipyardManager.java:383-391）。被邀请的建造者在共享船上无法保存/试航，甚至可能无法第一人称放块，协作只完成了编辑器部分。  
  用户价值：多人能真正共造一条船；服主能追责并回滚恶意/误操作；成员权限可细粒度控制，不再只靠 OP。  
  当前差距：角色只有 OWNER/BUILDER/VISITOR，`canEdit` 不区分破坏性操作（ShipyardSavedData.java:245-247、329-335）；邀请/踢人/锁只有命令且要求目标在线（ShipyardCommand.java:50-67、126-161）；全仓 `audit` 关键字 0 命中，无审计/编辑归属/按人回滚；撤销是会话级且载入时清空（ShipyardLibraryServer.java:45-46、ShipyardManager.java:285-288）；writeLock 是整地块单人开关（ShipyardCommand.java:180-194）；非 OP 生存建造者被船库权限拒绝（ShipyardLibraryServer.java:27-29）。  
  验收：成员面板支持离线邀请、改角色（OWNER/ADMIN/BUILDER/VISITOR）、踢人、转让所有权；权限矩阵覆盖 build/fill/clear/undo/save/load/delete/launch/lock；审计日志记录时间/操作者/动作/坐标/前后方块，UI 与 `/barotrauma shipyard audit` 可查；支持按操作者+时间范围预览并回滚（回滚入审计）；船库/试航/第一人称统一走 `activePlot`，BUILDER 在写锁允许时可保存/试航/编辑共享船，写锁冲突时给出提示；双客户端集成测试覆盖邀请→建造→审计→回滚→保存。
- **[P1/M] 可解释的适航认证 2.0：评分卡、最低系统门槛与「为什么不能下水」**（质量评价 / 适航认证）  
  为什么：校验器已算出连通/水密/压载体积/发电/负载/引擎数（ShipyardValidator.java:319-324），但 `verified` 只取 `connected && sealed`（ShipyardLibraryServer.java:125-126）；一个没有反应堆/引擎/泵/制氧/门的密封空壳也会被标「✓适航」，而战役下水只查 `verified`（ShipyardCampaignLauncher.java:59-64）。状态栏只显示压载%和电 kW 并用黄/绿提示（ShipyardEditorScreen.java:1048-1053），没有分项分数、原因或认证影响。  
  用户价值：新手知道为什么不能下水、先修哪；老手有可比较的质量分；服主/战役只放行真正可航行的船，减少下水即沉。  
  当前差距：认证=连通+水密（ShipyardLibraryServer.java:125-126）；`power` 清单只判存在不判盈亏（ShipyardValidator.java:309-311），发电固定 `reactor*3000`（244）；压载只判有无（301-302），ballastVolume/totalInteriorVolume 未进入认证；试航评分只有结构/水密/动力三项（ShipyardTestScenario.java:48-62）；船库只显示 lastScore 数字（ShipyardLibraryScreen.java:363）。  
  验收：认证分级 DRAFT/SEAWORTHY/CERTIFIED；CERTIFIED 需连通+水密、反应堆有燃料、引擎≥1、排水泵≥1、制氧+通风、可关门、驾驶核心、发电≥负载、压载比例在对应船级区间、试航分≥阈值；评分卡 0-100 含结构/水密/电力裕度/压载/冗余/逃生，逐项给原因与「定位」按钮；「为什么不能下水」列出缺失项；认证写入 meta 并在船库显示；战役默认只接受 CERTIFIED（OP 可 force）；三条 fixture（密封空壳/欠电/无压载）验证拦截与提示，修好后分数上升。
- **[P1/M] 万级船库的内容发现：服务端分页查询、标签/合集、真实缩略图与榜单**（内容发现 / 船库规模）  
  为什么：船库一次最多下发 512 条（ShipyardLibraryListPacket.java:22-33），搜索/筛选/排序全在客户端对已下发列表做子串匹配（ShipyardLibraryScreen.java:182-213），只有 4 个固定筛选、3 种排序（289-298）；tag 字段存在但 UI 无编辑入口，保存/改名还会重置为默认「工程」并清掉试航分（ShipLibrary.java:255-260、ShipyardLibraryServer.java:221-224）；缩略图是按尺寸画的矩形（ShipyardLibraryScreen.java:333-339）。社区船一多就找不到、看不出。  
  用户价值：玩家按用途/作者/认证/评分快速找船；服主能建合集与精选；船库从文件列表变成可浏览的社区目录。  
  当前差距：512 条硬上限与全量下发（ShipyardLibraryListPacket.java:22-33、ShipyardLibraryServer.java:237-238）；无分页/服务端查询参数；无标签编辑/合集/收藏（meta 有 tag 但无 UI，ShipLibrary.java:141-151）；缩略图是程序化矩形（ShipyardLibraryScreen.java:333-339）；排序无评分/热度（207-211）。  
  验收：新增服务端查询包（q/tag/owner/verified/sort/page/pageSize），50 条/页并返回总数；列表滚动到底自动加载下一页；详情可编辑标签（预设+自定义）并持久化；玩家可收藏/加入合集，跨登录保留；列表行显示由结构生成的俯视/侧视缩略图（非矩形）并保持长宽比；提供最新/评分/方块数/热度排序；用 1,000 条生成数据测试搜索/分页/标签过滤正确且查询 p95<100ms。
- **[P1/L] 战役船厂终端：蓝图目录、造价/解锁、前哨站下水、损失保险与回厂**（战役闭环）  
  为什么：战役下水服务已存在且带原子回滚（ShipyardCampaignLauncher.java:36-140），但唯一入口是命令（ShipyardCommand.java:78-93；全仓仅此一处调用），没有 UI、造价、解锁或前哨站限制：任意玩家可在任意位置免费下水任意 verified 蓝图（ShipyardCampaignLauncher.java:47-64）。船库与战役经济、任务、前哨站完全脱节。  
  用户价值：玩家在战役里完成「选船—付钱—下水—损管—回厂」闭环；服主可用造价/解锁控制进度；沉船不再等于全部投入消失。  
  当前差距：仅命令入口（ShipyardCommand.java:78-93）；meta 无 price/unlock 字段（ShipLibrary.java:141-151）；下水点取玩家脚下（ShipyardCommand.java:84），不要求前哨站/船坞；CampaignLauncher/ShipLibrary 中没有沉船保险、回厂或船籍登记；同世界只允许一艘船（ShipyardCampaignLauncher.java:47-50）。  
  验收：前哨站新增「船厂终端」方块/界面，列出本服可用蓝图、造价、解锁条件与认证等级；造价按方块/设备/吨位折算成服务器配置的货币或材料；仅在前哨站船坞区且无活跃船时可下水；未解锁/未认证/钱不够给出明确原因；沉船后生成保险理赔（按造价比例）或从最近版本重建；「回厂」把当前船存回船库/船坞并恢复编辑地块；任务完成解锁新蓝图；测试覆盖扣费、拒绝、理赔、解锁持久化与回厂方块一致性。
- **[P1/M] 蓝图兼容层：缺失方块降级加载、ID 映射、schema 迁移与离线校验**（旧档兼容 / 外部工具）  
  为什么：结构加载对 palette 是白名单硬拒绝：任何未注册方块直接 `return false`（ShipyardStructureIO.java:367-383），`BaroSchema>2` 也直接拒绝（242-244），失败只返回 boolean（328-330）。模组更新、附属方块或他人存档带一个未知 ID，整艘船就报废；社区分享会放大这个问题。  
  用户价值：旧蓝图/跨版本蓝图不会因一个方块失效而报废；作者能看到缺什么并一键替换；外部工具作者有稳定 schema 和 CLI 可校验。  
  当前差距：未知 palette 条目整船拒绝（ShipyardStructureIO.java:367-383）；无缺失方块报告/占位符/映射表；schema 仅支持 ≤2 且无迁移（242-244）；`load` 只返回 boolean（232、328-330）；内置模板硬编码 DataVersion 3465 与 palette（ShipyardBuiltins.java:74-83、123）；导出不带 meta/schema 说明（430-445）。  
  验收：加载/导入遇未知方块时放置可见占位块（或空气+标记）而非整船失败，并生成报告：缺失 block id、数量、坐标、建议替代；`barotrauma/shipyard-block-map.json` 支持 id→id 映射并在加载时应用；`BaroSchema 1/2` 自动迁移，未知未来 schema 只读预览不写入；新增 `/barotrauma shipyard library validate <id|file>` 离线校验（尺寸/palette/坐标/NBT 限额/未知块统计）；fixture 覆盖 3 个未知块、映射后正确、schema 1 旧档、恶意 NBT 拒绝。
- **[P1/L] 造船厂全量 i18n 与无障碍：英文/键盘导航/色盲主题/降低动效**（可访问性 / 国际化）  
  为什么：船库、编辑器、说明书、第一人称控制器的界面文本几乎全是硬编码中文：本次统计 ShipyardEditorScreen 有 311 个含中文字符串字面量，而船库/说明书/第一人称的 `Component.translatable` 为 0（编辑器 3）；en_us.json 里已有 shipyard 键（en_us.json:13-32），但这些界面不走它们。社区服务器不可能只服务中文玩家。  
  用户价值：英文/多语言服务器可用；键盘玩家和低视力/色觉障碍玩家能完成保存、载入、删除等关键操作；晕动症玩家可关动效。  
  当前差距：311 个含中文字面量、0 个 translatable（船库/说明书/第一人称；本次 `grep -c` 结果 3/0/0/0，编辑器 CJK 字面量 311）；语言切换对界面无效（en_us.json:13-32 的界面键未被这些界面使用）；船库列表只能鼠标点选，键盘只处理 Esc/Tab/重命名回车（ShipyardLibraryScreen.java:626-642、713-741）；只有 3 套普通主题和局部 3D/转场动画开关（ShipyardSettings.java:16、25-26），没有色盲安全主题、对比度或全局降低动效。  
  验收：全部用户可见文本走 lang key，zh_cn/en_us 完整；对 ShipyardEditorScreen/ShipyardLibraryScreen/ShipyardManualScreen/ShipyardFirstPersonController 做白名单 grep，未走 lang 的用户可见中文字面量为 0（日志/内部 id 豁免）；切语言后编辑器/船库/说明书/第一人称全部英文；船库支持 ↑↓/PageUp/PageDown/Enter/Delete 全键盘操作并有焦点环；新增色盲安全主题、对比度选项、全局降低动效开关（覆盖 3D 动效与转场，可复用现有 world3dAnim/testTransitionStyle）、75–150% UI 缩放；单测/脚本验证 lang key 无缺失、键盘可完成保存/载入/删除。
- **[P2/M] 分阶段造船学院：5 节任务课 + 情境提示 + 进度与解锁**（新手成长曲线）  
  为什么：现有新手引导只是编辑器左下角 3 行布尔勾选（ShipyardEditorScreen.java:497-514），说明书是静态图文（ShipyardManualScreen.java:35-46），内置模板是成品船（ShipyardBuiltins.java:32-34），没有练习场景、失败诊断或课程进度；`onboarded` 只在开始试航时置位（ShipyardTestService.java:119-123）。玩家会造第一条船，但不知道下一步学什么。  
  用户价值：新手按「船壳→水密→电力→压载→损管」逐步过关，每步有实时目标和提示；老手可跳过；完成课程解锁模板/称号，形成成长曲线。  
  当前差距：3 行静态引导（ShipyardEditorScreen.java:497-514）；无课程/任务/评分/进度持久化（只有 plot.onboarded 布尔，ShipyardTestService.java:119-123）；说明书无交互目标（ShipyardManualScreen.java:35-46）；内置船无教学标注（ShipyardBuiltins.java:32-34）。  
  验收：新增 5 节课程（船壳闭合、水密舱室、电力盈亏、压载浮力、破口抢险），每节有目标、实时勾选、通过条件与失败原因；课程使用独立练习地块或临时副本并在结束后恢复，不污染玩家当前工程；情境提示在对应校验项缺失时出现（如「反应堆未接线」），完成后不再重复；进度按玩家 UUID 持久化，重登/重启保留；可跳过/重置；完成全部课程解锁 1 艘进阶模板与「造船学徒」称号；测试覆盖每节通过/失败判定与进度持久化。
- **[P1/M] 服务器船厂策略：玩家准入、配额、公开/私有/待审可见性与热重载**（服务器治理 / 可见性）  
  为什么：船厂准入和船库权限是硬编码：进入 `/barotrauma shipyard` 需要权限 2（ShipyardCommand.java:25-32），船库动作要求创造或权限 2（ShipyardLibraryServer.java:27-29），而模组只注册 CLIENT 配置（BarotraumaMod.java:43；全仓仅 ClientConfig.java）。社区服上普通玩家无法拥有地块，所有蓝图又对所有有权限者可见（ShipyardLibraryServer.java:237-238；meta 无 visibility 字段，ShipLibrary.java:141-151），服主无法做配额、隐私或发布审核。  
  用户价值：服主可安全向普通玩家开放船厂；玩家作品有公开/私有/待审状态；服务器能限制船数和导入大小，避免磁盘与滥用。  
  当前差距：准入/权限硬编码（ShipyardCommand.java:25-32、ShipyardLibraryServer.java:27-29）；无服务端配置类（BarotraumaMod.java:43 仅注册 CLIENT）；无 visibility/配额/审核字段（ShipLibrary.java:141-151）；列表全量下发（ShipyardLibraryServer.java:237-238）；导入大小硬编码 64 MiB（ShipyardStructureIO.java:333）。  
  验收：新增 serverconfig：allowPlayerEntry、libraryAccess（op/creative/all）、maxShipsPerPlayer、maxImportMiB、defaultVisibility、allowPublicPublish、requireReview、allowClientTransfer、campaignLaunchAnywhere；列表/加载/复制/导出按 visibility 过滤，私有船仅 owner/OP 可见；保存/导入超配额给明确拒绝；requireReview 时非 OP 发布进入 PENDING，OP 可批准/拒绝；`/barotrauma shipyard reload` 热重载；默认值保持当前行为并写迁移说明；测试覆盖非 OP 准入、第 4 艘拒绝、私有不可见、超限导入拒绝、reload 生效。

### 7.5 优化架构师：10 条高 ROI 优化

本组只读审查了 docs/MULTI_HARNESS.md（工作区版本）、协议 53 的 16 个 shipyard 类（`wc -l` 合计 6940 行）、shipyard 相关网络包与客户端/编辑器路径。总体判断：功能面已完整，但『编辑→重扫→校验→保存/试航』主链仍是单线程、无共享预算、无修订号的设计。静态证据显示最贵的三个热点是：（1）每次编辑触发 `flushDirtyCoresNow` 对核心扫描包围盒做全量 `scanShip`（ShipyardServer.java:1366-1373、1729-1769；满地块 257×129×257，实测 `awk 'BEGIN{print 257*129*257}'` → 8520321 格）；（2）同一地块每个建造者/每个请求包各自跑全量 `ShipyardValidator.validate`（`grep -rn 'ShipyardValidator.validate' src/main/java | wc -l` → 9）；（3）保存仍在主线程 `fillFromWorld` 快照（ShipyardStructureIO.java:103-109）。另有一个系统性协作缺口比单点缺陷更值得优先处理：`activePlot` 只接入了 edit/fill/paste/repair，`interact`、保存/加载、试航、第一人称 guard/track、连线仍取玩家自己的地块（ShipyardServer.java:1784-1785、ShipyardLibraryServer.java:31-35、ShipyardTestService.java:113、ShipyardManager.java:383/408、ShipyardWirePacket.java:50），协作者会保存空船或无法施工；写锁是无租约的持久化 UUID（ShipyardSavedData.java:262/378-380/427-429），掉线即永久锁死。可观测性方面，`ShipyardMetrics` 的 CLEAR/FILL/UNDO 无任何 record 调用（`grep -rn 'ShipyardMetrics\.\(CLEAR\|FILL\|UNDO\)' src/main/java` → 无输出），`LAST_SAVE_MAIN_MS` 采集但不展示（ShipyardMetrics.java:15-17/42-56），协议文档已漂移（docs/SHIPYARD.md:3 写 52，代码 ModNetwork.java:53 为 53）。测试面：`find src/test/java -name '*.java' | wc -l` → 87，shipyard 相关 6 个文件、35 个 @Test（`grep -h '@Test' ... | wc -l` → 35），且无 ShipyardStructureIO/ShipyardChunkTickets/ShipyardTestService 的测试。下列 10 条按 ROI 排序，均给出静态证据、测量方法与验收阈值；所有性能数字均为静态推算或验收目标，不是实测。本次未修改文件，未运行 Gradle/客户端/多人联机；docs/MULTI_HARNESS.md 声称的 509 测试通过未复跑。

- **[P0/L] 编辑重扫改为脏区增量 + 分帧预算，避免单块编辑全包围盒重扫**（服务端性能/编辑预算）  
  为什么：协议 53 把单块/连续绘制/第一人称放置全部接到 refreshCore→flushDirtyCoresNow；大船编辑已成为主线程最大开销，当前 PR 又在修改飞船/保存路径，改动面集中。  
  价值：100×40×80 级潜艇上连续绘制/粘贴不再周期性卡顿；多人同时建造时 MSPT 稳定。  
  差距/瓶颈：瓶颈：ShipyardServer.onServerTick 每 tick 调 flushDirtyCoresNow()（ShipyardServer.java:1366-1373、1729-1769），对每个脏核心执行 core.rescan(level)（:1764）；ShipGeometry.scanShip 在整个包围盒做 x/y/z 三重循环，逐格 cursor.immutable() 并调用 probe.isSolid→level.getBlockState（ShipGeometry.java:376-397、ShipCoreBlockEntity.java:642-655）。地块半径 128（ModDimensions.java:50），满包围盒 257×129×257=8,520,321 格（实测 `awk 'BEGIN{print 257*129*257}'` → 8520321）；scanBounds 只扩不缩（ShipyardServer.java:1754-1763），一次大编辑后所有小编辑都按最大历史盒重扫；同步框选删除单包仍可处理 65,536 格（:136、:596-630），与后台清场 8,192 格/tick（:137、:220）不是同一预算。测量：现有 /barotrauma shipyard stats 已输出 RESCAN p50/p95（ShipyardMetrics.java:12、ShipyardServer.java:132-134、ShipyardCommand.java:46-49），再补每核心扫描格数、单 tick 重扫总耗时、超预算计数。预期收益：把单块编辑扫描量压到『编辑区+1 邻接+受影响舱室』，目标 p95 ≤8ms（验收目标，当前未实测）。风险：舱室/连通 BFS 依赖全局几何，增量可能漏跨舱变化；用定期全量重扫结果哈希比对兜底，保存/试航/蓝图加载仍强制全量。  
  验收：200×64×120 纯几何基准（ShipGeometry.scanShip）单格编辑增量重扫 p95 ≤8ms，且结果哈希与全量重扫一致；连续 100 次单块放置时服务端 tick p95 增量 ≤5ms（debug 采样/日志导出）；/barotrauma shipyard stats 中重扫预算超限计数为 0；单包同步方块操作 ≤16,384 格（65,536 的同步清场改为入队或分帧）。
- **[P0/M] 校验/诊断修复按地块修订缓存与合并广播，消除每玩家重复全量扫描**（校验与修复/缓存）  
  为什么：协议 53 新增一键修复、属性交互与连线，每类操作都触发全量 validate；多人同地块时重复计算翻倍，且请求包可被用来刷全量校验。  
  价值：诊断面板仍实时，但编辑时服务端不再反复全图扫描；修复预览秒回，访客无法用请求包拖慢服务器。  
  差距/瓶颈：瓶颈：schedule() 为每个玩家单独登记 10/16 tick 后的校验（ShipyardServer.java:1320-1324、1374-1397），同一共享地块 N 个建造者各跑一遍；ShipyardValidator.validate 再扫一遍地块区块（131-169）和全部 shipBlocks 的 getBlockState/getBlockEntity（175-222）；全仓 9 个调用点包含无编辑预算的 ShipyardWirePacket.java:67-68、每次预览都 flush+validate+BFS 的 ShipyardRepairPacket.java:89、仅 500ms 节流且无角色检查的 ShipyardRequestPacket.java:38-48，以及保存/加载/试航路径（ShipyardLibraryServer.java:125/50、ShipyardTestService.java:124）。ShipyardRepairService.collectMainHull 还固定取 cores.get(0)（ShipyardRepairService.java:185-192），BFS 上限 32,768 节点（:26-27）；报告没有 revision/缓存命中/去重计数。测量：在 validate 入口按 plot.index+revision 计数，统计每 100 次编辑的 validate 次数与缓存命中率；/barotrauma shipyard stats 增加 validateCalls/cacheHits/staleDrops。预期收益：3 人同建时 validate 次数降到约 1/N，修复/请求路径命中缓存不重扫，p95 ≤5ms。风险：缓存过期导致诊断面板落后；用『编辑递增 revision + 5s TTL 全量刷新 + 客户端丢弃旧 revision』三重失效，修复应用仍按最新 revision 重算。  
  验收：ShipyardValidationCacheTest：同一 revision 连续 100 次请求只执行 1 次 validate；编辑后 revision 变化才重算；ShipyardRepairPacket/ShipyardRequestPacket 命中缓存并携带 revision；3 建造者×100 次编辑的模拟中 validate 调用 ≤ 当前 1/3；ShipyardWirePacket 走 consumeEditBudget 且拒绝计数可见；stats 输出缓存命中与过期丢弃。
- **[P0/M] 蓝图保存快照切片 + 船库索引异步化，主线程 IO 预算可观测**（保存与船库 IO/异步）  
  为什么：协议 53 把保存改成异步写盘，但快照仍主线程一次性 fillFromWorld；船库 UI 每次动作都同步 Files.list/readMeta，大船/多船时卡服。  
  价值：保存 200×64×120 大船时服务器不冻结、玩家看到进度；1000 艘船库列表秒开，网络盘/多人服可用。  
  差距/瓶颈：瓶颈：saveAsync 仍在调用线程执行 template.fillFromWorld+template.save（ShipyardStructureIO.java:103-109），只有 gzip/计数/meta 在单线程 IO_EXECUTOR（:78-83、112-121）；保存盒取历史最大 plot bounds（:92-97），满盒 8.5M 格。LAST_SAVE_MAIN_MS 只写不报（:110；ShipyardMetrics.formatStatsReport 42-56 未含）。船库 ShipLibrary.list() 在 sendList 主线程做目录遍历+逐条 stat/parse（ShipLibrary.java:62-95、ShipyardLibraryServer.java:237）；uniqueId 最多 1000 次 Files.isDirectory（:272-295）；duplicate 主线程复制 NBT（:191-201）；缓存只有 meta mtime+size，无目录级索引/分页。测量：SAVE/LAST_SAVE_MAIN_MS（ShipyardMetrics.java:14、StructureIO:110/117），新增 LIBRARY_LIST 计时、IO 队列深度、快照切片数、输出字节；用 200×64×120 合成船与 1000 条 meta 目录实测。预期收益：保存主线程最大切片 ≤20ms、总时长不变但不再卡 tick；列表缓存命中 p95 ≤5ms；保存期间可继续建造并检测 revision 冲突。风险：分帧快照与并发编辑不一致；保存开始记录 revision，结束不一致则重试/提示『有改动，已保存上一版』；世界读取仍必须在主线程。  
  验收：合成 200×64×120 船保存时 200 tick 内无单 tick >50ms；stats 出现 saveMainMs 且 p95 ≤20ms；客户端收到 0/25/50/75/100% 进度；保存中放置 10 块后产物为开始 revision 的快照并提示；1000 条船库列表缓存命中 p95 ≤5ms 且主线程无 Files.list（计时/调试断言）；ShipLibraryTest 覆盖索引失效与新增条目。
- **[P1/L] 试航改显式状态机与分帧准备，入口 1 tick 返回且可取消**（试航/状态机）  
  为什么：协议 53 试航新增剧本/排队/自动起航，但 start() 仍在包处理线程完成 flush+validate+快照+清场+水域+放置+重扫+launch；大船一键试航会冻结主线程，且任意玩家都能触发并占用全局单槽。  
  价值：点试航立即有反馈和进度；大船不再卡 1–5 秒；排队可取消/看到位次；访客不能恶意占槽。  
  差距/瓶颈：瓶颈：ShipyardTestService.start 在包线程同步执行 flushDirtyCoresNow（ShipyardTestService.java:119）、全量 validate（:124）、fillFromWorld+template.save/load（:150-158）、clear（:165）；finishLaunch 再 fillWater（:196、:394-408，三层循环逐格 getBlockState+setBlock；同量级 281×281×16≈1.26M 格）、placeInWorld（:197-198）、core.rescan（:219）、VsPilot.launch（:221）。只有 clear 走 16,384 阈值/8,192 每 tick（:35-36、:466-482），水域/模板/放置/重扫均无分帧预算。状态只有 pendingLaunch 单例+CLEAN_QUEUE+全局 activeScenario/testStartMs/testShipConnected（:37-47），没有 PREPARE/CLEAN/SPAWN/ACTIVE/DOCK 和阶段进度；ShipyardTestPacket.handle（ShipyardTestPacket.java:28-43）与 start（:84-118）都没有权限检查，TEST_QUEUE 是无上限 ArrayDeque，contains/queuePosition 为 O(n)（:39、:49-70）。测量：新增 TEST 阶段计时/队列等待/每 tick 切片耗时，stats 输出当前阶段与排队；实测请求到 ACTIVE 的 tick 数与最大单 tick。预期收益：入口 1 tick 内返回『已排队/准备中』，主线程单切片 ≤20ms；水域只准备一次、重复试航不重填；排队公平可取消。风险：StructureTemplate.placeInWorld 是原子主线程操作无法真正切片；对策是限制单次 blocks 上限、把清场/水域/重扫前置分帧、超大船提示分批；状态机持久化 phase 以支持重启恢复。  
  验收：包处理耗时 ≤1 tick（计时证据）；START 后 100ms 内收到阶段进度；200×64×120 船试航单 tick ≤50ms；fillWater 首次=1、重复试航=0（计数器）；/barotrauma shipyard test cancel 可从队列移除；无 BUILDER/权限的 start 被拒并计数；ShipyardTestStateMachineTest 覆盖 IDLE→PREPARE→CLEAN→SPAWN→ACTIVE→DOCK→IDLE 与崩溃恢复。
- **[P1/M] 区块票据按任务租约 + 清场队列公平轮转，去掉全局 clearAll**（区块 ticket/多人调度）  
  为什么：协议 53 引入 ShipyardChunkTickets 与分帧清场，但 flushDirtyCoresNow 每次编辑都 clearAll()，实际编辑期间票据被反复丢弃；清场 FIFO 又让一个大地块独占每 tick 预算。  
  价值：多人各建大船时，一个人的框选清场不会拖慢/卸载其他人的地块；大范围清场稳定前进而不是卡住。  
  差距/瓶颈：瓶颈：ShipyardChunkTickets.touch 以地块原点为圆心、半径最多 8 区块（17×17=289 区块，实测 `awk 'BEGIN{print 257*129*257, 257*257*16, (2*8+1)*(2*8+1)}'` → 8520321 1056784 289）加票，60s 过期（ShipyardChunkTickets.java:16-48）；但 flushDirtyCoresNow 在任一核心脏时调用 clearAll()（ShipyardServer.java:1735），把所有地块票据清掉，编辑间隙区块可能卸载。tickPlotClears 是全局 FIFO，队首任务独占 8,192 格/tick（:219-233），一个 524,288 格清场会让其他地块排队 64 tick 以上；PlotClearTask.step 对每格 hasChunkAt 后 getChunk（:281-283），票据丢失后触发同步加载；protectPosFromActiveClears 每改一格遍历全部任务（:208-217、:974）。release() 无调用点（grep 仅 touch/clearAll/tickExpire）。测量：新增票据持有数/地块、add/remove 计数、清场队列等待 p95、每任务每 tick 格数、每 tick 加载区块数；stats 已有 clearQueue 深度（:132-134）。预期收益：4 个 50 万格清场各得 ≥1/4 预算且总完成时间不劣于单任务；编辑期间票据不被无关地块清掉；区块加载峰值可控。风险：保留过多区块导致内存上涨；加全局上限和按最后活跃时间的 LRU，任务完成/取消即释放。  
  验收：伪任务公平调度单测：4 个任务并发，每 tick 预算均分且全部完成；flushDirtyCoresNow 不再调用全局 clearAll（grep/断言），只清理对应地块/任务票据；编辑中 60s 内票据持有数稳定>0；4×500k 清场模拟等待 p95 <10s；票据总数 ≤ 配置上限；ShipyardChunkTicketTest 覆盖 touch/expire/release/ownership。
- **[P0/M] 统一 activePlot 协作上下文并给写锁加租约/释放/可见性**（协作上下文/写锁）  
  为什么：协议 53 新增成员/访问/写锁（DataVersion 2），但 activePlot 只接入了 4 个编辑入口；保存、试航、第一人称与连线仍取玩家自己的地块，协作者会保存到空船或无法施工；写锁无 TTL，崩溃后永久锁死。  
  价值：/barotrauma shipyard visit 后真正能协作建造、保存的是船主这艘船；锁持有者掉线/崩溃不会把工地永久锁死；所有人能看到谁在写。  
  差距/瓶颈：瓶颈/证据：activePlot 只在 edit/fill/paste/repair 使用（ShipyardSavedData.java:47-70；ShipyardServer.java:358/567/830、ShipyardRepairPacket.java:84）；interact 取自己的 plot（ShipyardServer.java:1784-1785），保存/加载/新工程取自己的 plot（ShipyardLibraryServer.java:31-35、101-103），试航取自己的 plot（ShipyardTestService.java:113），第一人称 guard/track（ShipyardManager.java:383、408）和连线（ShipyardWirePacket.java:50）也取自己的 plot。后果是访客/建造者在共享地块无法交互/连线/试航，保存时把空的自有地块当作品写入（构建数据丢失面）。写锁是持久化 UUID（ShipyardSavedData.java:262、378-380、427-429），只有地主自己的 /barotrauma shipyard lock 能切换（ShipyardCommand.java:180-194），登出（ShipyardManager.java:284-292）不释放、无 TTL、无 OP 强制解锁、无持有者显示；canEdit 直接拒绝建造者（SavedData:329-335），拒绝只写 warn 日志（ShipyardServer.java:2113-2117）无计数。测量：新增按动作/角色的拒绝计数、锁年龄、持有者在线状态；双人脚本验证 visit→FP 放置/连线/保存/试航是否都作用于地主地块。预期收益：协作从『编辑器单块部分生效』变为全链路一致；保存/试航目标明确；锁死事故归零。风险：权限矩阵可能放权过大；用 PlotAccess 决策表（OWNER/BUILDER/VISITOR × edit/save/load/test/lock/wire）加测试；锁默认 5 分钟租约，编辑自动续租。  
  验收：新增 PlotAccess 纯逻辑类 + JUnit 决策表覆盖三角色×七动作；ShipyardServer.interact、ShipyardLibraryServer.saveInternal、ShipyardTestService.start、ShipyardManager.guard/track、ShipyardWirePacket 全部改用 activePlot（代码审查+测试）；BUILDER 在共享地块保存时快照取 activePlot、条目 owner=BUILDER 且不覆盖地主已有 id；写锁在登出或 5 分钟无编辑后自动释放，/barotrauma shipyard unlock <player> 对 OP 可用；ShipyardStatePacket 增加 lockHolder/lockExpireTick 且客户端显示；测试覆盖锁获取/续租/释放/踢人。
- **[P1/M] 撤销/重做绑定地块修订号，冲突检测替代静默覆盖**（撤销并发/数据丢失）  
  为什么：协议 53 新增协作与 512 步撤销日志；当前 undo 是『玩家私有 + 无条件写回』，共享地块一旦两人先后编辑，先编辑者 undo 会覆盖后者的新方块；切换 visit 后还可能把上一个地块的坐标写回当前世界。  
  价值：多人协作或误操作后撤销不会悄悄毁掉别人刚放的方块；冲突时明确提示，并可选择跳过或强制撤销。  
  差距/瓶颈：瓶颈：UNDO/REDO 以 UUID 为键（ShipyardServer.java:56-57），Batch 只有 stepNo/action/mirrored/changes（:333-338），没有 plot.index/revision；undoOne 从尾到头 apply（:1617-1639），apply 无条件 setBlockAndUpdate/load 旧 BE（:1675-1690），不检查当前方块是否仍等于该批次的 newState；undoToStep 最多连撤 512 步同样无检查（:1583-1611）。切换共享地块时 leaveSharedPlot/visit 不清撤销栈（ShipyardSavedData.java:72-74、ShipyardCommand.java:163-178），apply 没有 insidePlot 校验，refresh 却按 activePlot 记账（:1692-1701），scaffold 同步又用自己的 plot（:1627）。测量：撤销时统计『当前状态≠批次 newState』的冲突格数，新增 UNDO_CONFLICT 计数与客户端提示；JUnit 用纯 Change 列表+假 applier 验证。预期收益：协作场景零静默覆盖；日志能显示『有人已改这 12 格』；切换地块后的撤销被拒绝。风险：NBT 顺序/时间戳差异造成误报；只比较 BlockState 和 BE 是否存在，冲突时提供『跳过冲突格/强制撤销』，强制路径写审计日志。  
  验收：UndoJournalTest：A 放置→B 修改同一格→A undo，该格不回退且冲突计数=1；A 连续两批 undo 全部回退；undoToStep 遇冲突停止并返回冲突列表；切换 activePlot 后旧批次 undo 被拒绝；客户端收到『N 格已被他人修改』；stats 输出 undoConflicts；共享地块撤销后 SCAFFOLDS/dirty 范围作用于 activePlot。
- **[P2/M] 冻结协议包 ID + 能力位协商 + 文档一致性闸门**（协议演进/可维护性）  
  为什么：协议 53 已注册 50+ 包且全部用 nextId++ 隐式编号；本分支仍在加包/改字段，下一次在中间插入包会静默重排后续 ID；文档已经漂移。  
  价值：升级时不再出现包 ID 错位/客户端被踢；新增可选功能可在同协议内优雅降级；发布文档与实际一致。  
  差距/瓶颈：瓶颈：PROTOCOL=53，Forge 通道用精确字符串匹配（ModNetwork.java:53-56）；所有包通过 nextId++ 注册（:58、63-236），在中间插入一个包就会改变后续所有 ID；没有冻结表/重复 ID 测试。文档 docs/SHIPYARD.md:3 写『当前协议 52』，同文件 :23 写『协议 53』；没有测试断言 PROTOCOL 与文档/语言键/包表一致。大量手写 encode/decode 各有上限（ShipyardStatusPacket.java:96-148、ShipyardLogPacket.java:44-62），无 roundtrip 契约测试。测量：CI 导出注册表与基线 JSON 比对；断言 PROTOCOL 出现在 docs/CHANGELOG；对每个包做 encode→decode→equals。预期收益：包表变更可审查/可回滚，协议升级不再依赖『记得全量升版本』，文档漂移被 CI 拦截。风险：能力协商需要登录握手与默认值；先做『ShipyardStatePacket 下发 capability 位、客户端隐藏不支持按钮』，不改变现有包 ID；旧客户端仍按精确协议拒绝，行为明确。  
  验收：PacketRegistryContractTest：包名→ID 冻结表，新增/重排导致失败并提示更新基线；全部 shipyard 包 encode/decode roundtrip 通过；ProtocolDocTest 断言 ModNetwork.PROTOCOL 等于 docs/SHIPYARD.md 的『当前协议』值且 CHANGELOG 有对应条目；ShipyardStatePacket 增加 capabilities 位（默认 0），53 客户端忽略未知位；验证新增可选字段不改变既有包 ID。
- **[P1/M] SavedData/蓝图 schema 迁移器与旧档体检/修复**（存档迁移/旧档兼容）  
  为什么：本工作树首次写入 DataVersion=2、BaroSchema=2 与 BaroOrigin（git diff --stat HEAD 显示 ShipyardStructureIO.java 139 insertions, 14 deletions），旧存档/旧蓝图没有这些字段；当前加载只是静默跳过，无法区分旧格式与损坏。  
  价值：服务器升级后旧船仍在、旧蓝图连线不指到空气；出问题时有可执行的体检/修复命令，而不是只看到加载失败。  
  差距/瓶颈：瓶颈：ShipyardSavedData.load 只在 ver<CURRENT_SCHEMA 时 setDirty，没有按版本分支（ShipyardSavedData.java:212-241）；Plot.load 只有存在 MinX 才读包围盒（:430-437），否则用构造器的 ±4 小盒（:284-294），缺失/损坏档的船体会落在保存/校验范围外且无告警；ShipyardStructureIO.load 对 BaroSchema>2 直接返回 false（:242-244），无原因回传；BaroOrigin 缺失时跳过 rebaseBlockEntityTags（:260-265），旧蓝图的绝对 PowerBox/TurretPos 会指向旧坐标；validStructureTag 不校验链接目标（:356-428）。测量：构造无 MinX/OriginX 的 plot tag 与无 BaroOrigin 的 structure.nbt fixture，加载断言；新增 /barotrauma shipyard doctor 输出缺失字段计数和可修复项。预期收益：旧档升级零静默丢失，旧蓝图可继续用或明确拒绝，支持成本下降。风险：重建包围盒需扫描区块可能慢；做成显式 doctor rebuild 并先写 .bak；链接推断失败则清除并计数，避免悬空引用。  
  验收：ShipyardMigrationTest：无 MinX 的 plot 加载后给出显式 bounds missing 状态，doctor rebuild 扫描后 bounds 覆盖全部船体块；无 BaroOrigin 的旧蓝图按模板内接线盒/用电器相对位置推断 origin 并重映射（或清除并报告 N 条），不得留下指向地块外的 PowerBox；BaroSchema>2 返回可读原因并提示升级；迁移前生成 .bak；ShipyardStructureIOTest 覆盖 readLimited 大小上限、palette/坐标校验、save→load roundtrip。
- **[P1/M] 补齐指标与性能回归：p99/max、拒绝/字节/队列计数，CLEAR/FILL/UNDO 实装**（测试与指标/可观测性）  
  为什么：协议 53 的性能工作目前只有 RESCAN/VALIDATE/SAVE 的 p50/p95；CLEAR/FILL/UNDO 三个序列从未记录，LAST_SAVE_MAIN_MS 采集了却不展示；没有拒绝/去重/票据/字节计数，导致优化前后无法量化，也让前述预算改动无法验收。  
  价值：服主/开发者用一条 /barotrauma shipyard stats 就能定位是重扫、校验、保存还是清场在卡；每次性能改动有回归门禁。  
  差距/瓶颈：证据：ShipyardMetrics 声明 CLEAR/FILL/UNDO（ShipyardMetrics.java:15-17），但 grep -rn 'ShipyardMetrics' src/main/java 后无任何对应 record 调用（实测输出 (none)），formatStatsReport 永远打印 0（:42-56）；LAST_SAVE_MAIN_MS 只在 ShipyardStructureIO.java:72/110 写入，未进 stats；statsReport 只带队列深度（ShipyardServer.java:132-134）；TimingSeries 只有 128 样本、p50/p95，无 p99/max/sum（ShipyardMetrics.java:58-111）；无按原因的编辑拒绝、ticket、字节、预算超限计数。测试面：find src/test/java -name '*.java' | wc -l → 87，其中船厂 6 个文件 35 个 @Test；grep 无 ShipyardStructureIO/ShipyardChunkTickets/ShipyardTestService 的测试；唯一指标测试只断言 p50/p95 与队列字符串（ShipyardFeatureAndScaleTest.java:19-30）。测量：执行一次 fill/clear/undo 后 stats 对应序列仍为 0（静态证据已由 grep 给出；运行需客户端，本次未执行）。预期收益：每个优化都有前后数字，性能回归可在 CI/专用基准拦截，故障定位从猜变为看 stats。风险：CI 基准抖动；纯几何/纯逻辑基准设宽松阈值或标 @Tag perf 手动运行；热路径只用 AtomicLong，避免字符串拼接。  
  验收：/barotrauma shipyard stats 在 fill/clear/undo 后对应计数>0，并包含 p99/max、saveMainMs、editRejects{rate,permission,plot,lock}、validateCacheHits、chunkTickets、queueWaitMs、bytesOut；ShipyardMetricsTest 覆盖空序列/单样本/128+ 样本/并发 record；新增 ShipyardGeometryBenchmarkTest（纯 ShipGeometry.scanShip）与 ShipyardPacketContractTest（全部 shipyard 包 roundtrip）；CI 运行非 perf 测试，perf 提供脚本；基线写入 docs/SHIPYARD.md。

### 7.6 建议修复顺序

1. **异步保存/新开**：为 Plot 增加 projectEpoch，保存回调仅在 epoch 未变时写 shipId/dirty；破坏性 reset 以真实写盘成功为前提。
2. **撤销/协作**：action 3/4/7 移到 activePlot/insidePlot/canEdit/写锁校验之后，Batch 绑定 plotIndex+generation，kick/锁变更/载入清理相关玩家历史；所有协作入口统一 activePlot。
3. **第一人称旋转**：整组 BE NBT 快照恢复，PowerBox 用 long 读取；修复修复路径的多方块材料。
4. **内置/试航**：内置模板改用 sonar；试航/下水绑定重定基；登出/停服按最后船位清场，残骸核心过滤。
5. **过场/输入**：auto-open 检查 LaunchOverlay；过场期间冻结世界输入；试航排队改为显式状态 ack，超时可取消。
6. **旧档/屏障**：迁移 y56..63 与 y<48 内容、回填旧区块屏障、统一登录 y=63 阈值。
7. **性能**：WIRE/诊断/粘贴/椭球预览缓存与合批；日志/撤销按格计费；参数化 3D 说明书复用 ItemStack。
8. **产品路线**：.barship 蓝图包/导入、版本历史与事务化保存、共享地块全链路协作/审计、适航认证 2.0、万级船库内容发现、战役船厂终端。
### 7.7 未覆盖 / 需要实机

- 12 组均静态审查；未启动客户端/专用服务器，未实测过场、3D 说明书、CTRL 输入、多人协作与旧档迁移。
- 构建门禁通过但不是 clean build；main 落后 origin 19 个提交、工作树有 45 个修改 + 多个新文件，提交前需先同步/切分支。
- 旧档只在本地 NBT/region 静态解析，未进游戏验证 min_y/height/屏障/高度图迁移。
- 需求/优化提案基于源码与产品判断，未做玩家调研或竞品实测。
