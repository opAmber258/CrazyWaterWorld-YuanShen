# 物品悬停提示

参考版本为 2026-12-04 核对的 Barotrauma **1.15.34.1**（`1db88e75e2b0a8a86d7234d05b1cf93a810b7aa1`），Steam build **27058199**。本机 `Barotrauma.exe` 与 Steam manifest 和公开分支一致。[Steam 公开分支](https://steamdb.info/app/602960/depots/#branches)

## 行为核对

| 项目 | 原作依据 | 模组实现 |
| --- | --- | --- |
| 面板与位置 | `Content/UI/style.xml` 的 `GUIToolTip`；同版 `Barotrauma.dll` 的 `Inventory.DrawToolTip`、`GUIComponent.DrawToolTip` | 深色底、细边、白色物品名、砂色正文。普通物品槽优先在右下角展开，遇屏幕边缘换边。容器界面按缩放后的槽位定位，文字用 Minecraft 当前界面字号。面板以代码绘制。 |
| 耐久 | `Inventory.SlotReference.GetTooltip` 仅在非满耐久附加向下取整的百分比，颜色随空、半、满插值 | 从模组物品的 Damage 值计算，对氧气、燃料、电量、弹药以及耐久复用同一套显示。工具里装的耗材仍按对应工具本身的额外行与子格显示。 |
| 描述 | `Content/Texts/English`、`Content/Texts/SimplifiedChinese` 和对应物品 XML | 中英描述依据物品用途重写。Minecraft 模组物品的现有名称、改名、附魔、调试信息以及真实可用的操作提示沿用游戏数据。 |
| 内容 | 原作 `showcontentsintooltip`，相同物品名称汇总 | 金属箱、医疗箱、炸药箱、化学箱、磁悬浮货箱、工具带和背包读取已有内容数据，按显示名称统计数量。保险金属箱没有启用该原作选项。密封箱当前没有自身可用的容器数据。 |
| 范围 | 原作用于背包中悬停在物品上的详情 | Forge 标准物品提示仅识别 `barotrauma` 注册表命名空间。耗材子格、双手货箱预览、空装备槽和医疗详情继续使用各自原有入口。 |

原作的品质、赃物、配方解锁和 AI 指令等字段需要相应的模组玩法状态。当前 tooltip 使用模组现有的数据与操作。

## 验收

- A：同版本 GUI 样式、容器 XML、本地化文件和反编译方法与实现已核对。
- B：JDK 17 下 `gradlew.bat build --offline` 通过，包含 L1 单元测试。没有世界生成、实体、方块注册或网络变更。
- C：Forge 1.20.1 客户端简中独立存档实测。原版云杉木门保持紫框。创造物品栏的满氧气瓶省略百分比，半满氧气瓶显示橙色 50%，右侧焊接工具提示向左翻转。生存背包中双手栏的金属箱向上翻转并把两格绷带合计为 ×3，单个氧气瓶只列名称。空光标右键打开金属箱后，容器内绷带提示按缩放后的实际槽位显示；再右键一组两件的绷带，原槽与光标各剩一件。测试命令仅用于准备半满氧气瓶、装物金属箱和切换模式，所有提示与容器动作均走正常悬停、右键入口。

## 上轮记录：生存背包的箱内槽位预览

当前客户端在修复前可复现文字说明和「绷带 ×3」，但没有任何箱内格。6.2 为避免交互浮窗遮挡普通格，已经移除 E 界面对 `CratePreviewOverlay.render` 的调用。剩下的入口来自缩放容器菜单，且只识别双手槽。E 的物品说明是在原版库存绘制槽位之后通过 `RenderTooltipEvent.Pre` 绘制。修复前该入口只收到文字说明，没有待绘制的箱内格。

E 界面现用同一个物品说明面板为箱内格留出空间，并复用 `CratePreviewOverlay` 的槽位画法。以即时鼠标命中和当前悬停槽确认宿主箱，从当帧的箱子数据读取实际容量和物品。网格只负责绘制，鼠标移开即收起。空光标右键仍由 E 界面按按下时的坐标打开实际箱子。生存模式的标准收纳规则仍要求金属箱放双手格。快捷栏中由创造模式遗留的箱子也可以预览及打开。

### 人工验收步骤

1. 用测试存档进入生存模式。设置「选项 → 视频设置 → 界面缩放」为 2。双手格空着时可用下方命令准备一只装有一叠 3 个绷带的金属箱，或向现有箱子第一个格放入 3 个绷带。
2. 按 E，把空光标停在快捷栏左侧的双手格。金属箱说明和 4 列 × 5 行实际槽位应同时出现，首格有绷带图标和数字 3，其余 19 格为空。
3. 别关背包。把鼠标快速移到箱右边放物品的快捷栏格，立刻左键，确认拿起的是该格物品。再左键放回原格，使光标清空。
4. 从快捷栏移回箱子并立刻右键。独立箱子界面应打开。左键拿起整叠 3 个绷带，再右键箱内原格两次，各放回 1 个。把光标剩下的 1 个放到空快捷格。
5. 按 Esc 关箱，按 E 重新悬停。首格应显示 2，空格位置不变。将该绷带放回箱内，切换「界面缩放」为 3，重做第 2 至第 5 步。

```mcfunction
/item replace entity @s weapon.offhand with barotrauma:metalcrate{Crate:{Items:[{Slot:0b,id:"barotrauma:bandage",Count:3b}]}}
```

命令需要作弊权限。它直接放入测试箱和绷带，跳过在儒艮取箱和手动装绷带。只在双手格空着的测试存档中执行。

### 客户端复现和修复后实测

Forge 1.20.1，儒艮生存存档的隔离副本，1280×720。探针准备样本并驱动客户端鼠标，集成服务端核对实际光标、快捷格和箱子内容。

| 检查 | 结果 |
| --- | --- |
| 修复前，双手格金属箱、缩放 3 | 只有「绷带 ×3」文字，缺少箱内网格。 [截图](../build/tool-run-preview-before/screenshots/metal-crate-gui3.png) |
| 修复后，缩放 2 | 20 格，首格从 3 变 2，余下 19 格均空。 [取之前](../build/tool-run-preview-fixed/screenshots/metal-crate-gui2.png) · [取一个之后](../build/tool-run-preview-fixed/screenshots/metal-crate-gui2-after.png) |
| 修复后，缩放 3 | 同样显示 20 格和正确数量，邻接快捷格仍可见。 [取之前](../build/tool-run-preview-fixed/screenshots/metal-crate-gui3.png) · [取一个之后](../build/tool-run-preview-fixed/screenshots/metal-crate-gui3-after.png) |
| 两个缩放下立即移到相邻快捷格并左键，再移回箱子并右键 | 左键取到相邻格的 4 个铁锭。放回铁锭后，右键打开实际指向的箱子。 |
| 测试存档另放一个遗留快捷格金属箱，绷带在第 13 格 | 快捷格箱预览保留第 13 格位置。从双手箱快速移到快捷格右键，打开快捷格箱，未打开双手箱。 [截图](../build/tool-run-preview-fixed/screenshots/metal-crate-gui2-hotbar.png) |

[修复前日志](../build/crate-preview-before.log) · [修复后日志](../build/crate-preview-fixed.log)。用户人工验收待回报。

JDK 17 离线构建与 540 项 JUnit 通过。改动限于客户端 tooltip 和格子绘制，未触及网络注册、世界生成、VS2、方块或本地化。 [构建日志](../build/crate-preview-build.log)

## 当前交互：物品栏左侧的随身箱

本机原作 `1.15.34.1`（Steam build `27058199`）。同版 `Content/Items/Containers/containers.xml` 中，金属箱的容器为 20 格，并设置 `KeepOpenWhenEquipped`、`MovableFrame`。原作 `CharacterInventory.Update` 为持握且可访问的箱子自动展开子库存。`Inventory.UpdateSubInventory` 通过顶部条按住左键移动，右键恢复初始位置。

- 模组生存模式抱箱按 E 会在玩家物品栏左侧显示箱子。对空处右键直接打开同一物品栏。已打开物品栏时可以空光标右键选箱。
- 按住面板标题栏拖动可移动真实格子，右键标题栏复位。金属箱仍是 4 列 × 5 行。容量小的箱子按实际容量显示，密封箱无面板。
- 箱格是原版 `InventoryMenu` 的真实槽位，使用同一个鼠标光标。左键拿放、右键拆分或单个放入、Shift 快移和数字快捷格交换走 Minecraft 菜单操作。箱内数据随原箱保存，移动窗口没有物品转移。
- Tooltip 保留名称、说明和适用箱子的文字汇总。生存 E 的箱内网格由左侧面板绘制。创造模式、机器及柜子沿用各自原有入口。协议 70。

用上节的样本命令准备 3 个绷带后，先对空气右键确认进入玩家物品栏。然后在左侧首格取走一个绷带，检查余下 2 个。拖动标题栏后再点击首格，确认命中随面板移动，最后右键标题栏复位。

### 验证

- 儒艮生存副本在 GUI 缩放 2 和 3 正常显示随身箱。实测右键拆分、放回一个、取走一个，箱里由 3 变 2。拖到玩家面板上方后箱格仍能取物，右键标题栏复位。对空右键打开玩家物品栏菜单 0。在 E 中从双手箱快速移到测试快捷格箱并右键，切换到正确的箱子。关掉再按 E，恢复显示双手箱。 [缩放 3](../build/tool-run-carried-crate-final/screenshots/gui3-left.png) · [拖动后](../build/tool-run-carried-crate-final/screenshots/gui3-moved-over-inventory.png) · [缩放 2](../build/tool-run-carried-crate-final/screenshots/gui2-left.png) · [实测日志](../build/carried-crate-final-client.log)
- 专用服 GameTest 覆盖在真实库存槽拆分、双向 Shift 快移、数字键交换、选择另一只箱、关闭后恢复双手箱。37 项中 27 项通过，仍是原有 10 项失败。双客户端实际操作未验收。 [GameTest 日志](../build/carried-crate-gametest.log)
- 最终构建及 540 项 JUnit 通过，正式包不含客户端探针。 [构建日志](../build/carried-crate-final-build.log)

### 2026-12-04 局部遮挡和耗材拖放回归

箱面板原先只要和普通格相交，就会取消该格的整次物品绘制。现在保留原版槽位渲染，并按箱面板矩形裁剪其下的物品图标、数量和悬停高亮。露出的格子继续按鼠标位置接收输入。

随身箱加入 E 物品栏时，点击与松手逻辑都排除了箱子格。已将箱子格接回同一条 `TankDragPacket` 路径，覆盖箱内两格和箱子与快捷栏的双向拖放。箱子格、普通格、空光标和耐久数据仍由实际服务端菜单校验。没有改变协议 70。

儒艮生存客户端在 1280 × 720、GUI 缩放 3 把箱窗移到快捷格左上角。对照未遮挡的位置，铁锭格露出的 1,621 个像素全部一致，点击露出部分实际拿起原格的 4 个铁锭。 [未遮挡截图](../build/tool-run-crate-tank/screenshots/normal-slot-before.png) · [局部遮挡截图](../build/tool-run-crate-tank/screenshots/normal-slot-partial-overlap.png) · [客户端与服务端日志](../build/crate-tank-client.log)
