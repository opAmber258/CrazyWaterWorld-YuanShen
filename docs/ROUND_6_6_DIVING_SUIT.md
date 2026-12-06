# 儒艮潜水服取用、供氧与归架

原作参考为 2026-12-06 本机安装的《潜渊症》`1.15.34.1+1db88e75e2b0a8a86d7234d05b1cf93a810b7aa1`，Steam build `27058199`，与当日 [Steam 正式分支](https://steamdb.info/app/602960/depots/#branches) 一致。模组为 Forge 1.20.1，协议 75。容器继续使用已批准的 Minecraft 槽位手势。

## 开工对照

| 玩家动作 | 原作表现 | 模组改动前 | 已有实测 | 待修差异及处理 |
| --- | --- | --- | --- | --- |
| 打开服柜并取出潜水服 | `divingsuitlocker` 的单格 `ItemContainer` 由 Select 打开。服从柜里可移到双手或外衣槽 | 已有单格菜单，儒艮起始模板没有服柜，服可放普通格 | 6.2 已验证儒艮箱架、双手格和 MC 容器操作 | 在起始儒艮气闸旁加一个服柜及备用氧气瓶架，允许将服放入 `2H` |
| 穿上潜水服 | `Wearable` 进 `OuterClothes`，`Holdable` 占左右手。穿戴后服外观、头盔视野和供氧随装备状态变化 | E 有 `DS` 槽与视窗 | 旧轮次覆盖视窗和水体，未覆盖取服后穿戴 | `2H` 和 `DS` 可左键拿放或 Shift 快移。目标占用时快移不覆盖；正常左键交换时旧服回光标 |
| 查看余量 | 服格有 `ContainedStateIndicatorStyle="tank"`，显示内瓶状态。按住内格可查看瓶 | 需悬停，服图标本身没有余量条 | [物品提示](ITEM_TOOLTIPS.md)已验证散装瓶的百分比 | 服图标显示内瓶余量条。悬停服或上方 O₂ 子格查看数值 |
| 穿戴至低量或耗尽 | `OnWearing` 每秒消耗 0.3 点 `Condition`。低于原作 5/200 慢响。空瓶或缺瓶触发另一报警；服封闭时不借用舱内氧源 | 每秒损 1/300，空瓶被损耗逻辑删除，缺瓶和低量同一种警报 | [6.3](ROUND_6_3_TOOL_CONSUMABLES.md)已验证切割机耗尽留瓶 | 按原作百分比速率扣量，到零保留原栈。低量慢响，耗尽或缺瓶快响。提示明确穿戴时在干舱也耗氧 |
| 水下用满瓶换下旧瓶 | `Inventory.TryPutItem` 可交换兼容的单格内瓶。双手和装备承载不同身份 | 必须先取旧瓶再放新瓶 | [6.3](ROUND_6_3_TOOL_CONSUMABLES.md)的焊枪、切割机已实测直接交换 | 把同一服务端单击交换接到服内格，旧瓶回光标，随后放回取满瓶的快捷格。已批准的拖动耐久合成仍单独判定 |
| 脱服归架再取 | `ItemContainer` 保存整件服和内部瓶。该柜在供电且有可用氧路、柜体干燥等条件下为内部瓶补氧 | 柜只保存物品，未接入补氧 | 旧轮次仅覆盖普通箱架往返 | 复用船电网和制氧机舱室，满足条件时只修改原瓶余量；不满足时原样留存 |

## 原作依据与实现范围

- `Content/Items/Diving/divinggear.xml` 的 `divingsuit` 包含 `Wearable/OuterClothes`、`Holdable/RightHand+LeftHand` 和单格 `ItemContainer`。`CharacterInventory.TryPutItemWithAutoEquipCheck`、`Inventory.UpdateDragging`、`TryPutItem` 和 `TrySwapping` 分别处理原作装备、拖放、合成后交换。模组使用 `CabinetMenu`、`InventoryMenuMixin` 和 `ItemSubSlotPacket` 接既有 MC 操作。默认出生模板只在生成新儒艮时放入一个备有潜水服的柜和三瓶备用氧气。现有船维持玩家布置，可正常放置同款柜。
- `Content/Items/Tools/tools.xml` 中普通 `oxygentank` 是 200 点 `Condition`，有 `refillableoxygensource` 标签。`StatusEffect.ApplyToProperty/GetModifiedValue` 与 `PropertyConditional.Matches` 读写原始 `Condition`，所以慢报警阈值为严格小于 5/200，即 2.5%。`Character.UpdateOxygen` 与 `CharacterHealth.UpdateOxygen` 将装备供氧与身体缺氧分开。模组 `EquipmentEffects` 保留 300 点容量，在连续穿戴的 400 刻内消耗 9 点，与原作百分比相同。`ShipBreathing` 读取服里的实际余量，`0/300` 表示没有服内气源，身体缺氧恢复沿用医疗系统。原作音轨分析分别约 0.57 和 0.38 秒一拍。模组用已有单拍音效以 0.60/0.40 秒重播，开声音字幕可区分「氧气不足报警」与「潜水服无氧气供应」。服内呼吸循环声待适配。
- `Content/Items/Containers/containers.xml` 的 `divingsuitlocker` 消耗 10 kW，`oxygentankshelf2` 消耗 30 kW。`Vent` 在电压严格大于 0.1、柜处于室内且未泡水时读取氧路。`Vent.LinkToVents/Update/TotalOxygenFlow` 从连接的制氧机所在舱室扣可用氧，原作可利用仍在该舱内的氧，制氧机当前产量可以是零。`OnActive` 递归给可补氧的物品增加 1 `Condition`/秒，同时排除装在着火容器内的物品。`DivingRackBlockEntity` 用同船制氧机的舱室和既有电网绑定表达普通供氧连接，以约 1.5/300 每秒补给具名内瓶。原作额外的跨连接潜艇氧路、着火容器限制、哨站柜补氧与柜体维修/损坏留待验证或适配。制氧机正面的充气槽与切割机的逻辑沿用既有实现。
- 容量单列。300 点为氧气瓶的全局耐久，切割机、潜水服、制氧机和旧档库存共用。本轮仅按比例校准潜水服耗氧及服柜补氧，已有瓶的绝对余量和命名数据继续读取，无迁移。原作服允许的焊接燃料或氧化物特殊分支留在本轮范围外。

## 人工验收

1. 用协议 75 客户端进**生存儒艮**。新档从床边向船尾的气闸找潜水服柜，旁边有备用氧气瓶架。起始泊位的服柜主格为 `5 -76 -3`（其他泊位或物理船随船变化）。留一个空快捷格，手上选一把扳手，`2H` 空着。为辨认物品，可用铁砧给架上旧瓶和满瓶分别命名 A、B。
2. 右键服柜。Shift 点服，或左键取到光标再放入快捷栏左侧的 `2H`。柜格变空，`2H` 有服，扳手保留原快捷格。关柜按 `E`，用左键把服从 `2H` 放到人物右侧 `DS` 槽。`2H` 变空，人物预览穿上潜水服，关 `E` 后能看到头盔视窗。悬停服图标查看 A 的精确余量，鼠标移到上方 O₂ 子格确认名字。穿在身上时即使在干舱也会慢慢耗瓶。
3. 若仍靠泊，先用驾驶台海图出航，停船并清空选中的快捷格。顶部舱口靠泊时通往站点。出航后沿气闸梯道到顶部，关好内门，**空手且不潜行**右键顶部舱口，到外海后留在舱口附近。打开 `E`，**左键点一下**取满瓶 B，悬停 `DS` 让 O₂ 子格弹出，再左键点一下占用的 O₂ 格。B 应进服，旧瓶 A 应在光标上，余量保持换下时的读数。把 A 点回原先装 B 的快捷格，关 `E`，确认服内仍有气并可继续水下活动。若换瓶前已有身体缺氧提示，此提示随后按医疗规则恢复。
4. 从同一气闸回干舱，关外舱口。要测试半瓶归架，可在干舱把仍接近一半的 A 换回，或让 B 实际消耗到约一半再验收。`E` 把服从 `DS` 放回 `2H`，关 E，右键原柜，左键把服从 `2H` 放回柜格。确认柜里能看到服，`2H` 和 `DS` 为空。隔 10 秒重取同一件服，核对同一只具名瓶。干燥、供电且制氧机舱有氧时余量应上升约 15 点；对照柜电压不足时读数应原样保留。
5. 反例。先抱着一只金属箱，再在服柜 Shift 点潜水服。服留在柜格，金属箱留在 `2H`。再单独做空瓶反例，在干舱穿装有 `0/300` 具名瓶的服，应该有快速报警并逐步出现身体缺氧。E 里仍能看到并取出该空瓶。立即换回满瓶或脱掉服。可用下列指令只准备反例条件。

### 可选快捷准备

仅在自己有权限的验收档使用。指令执行后从 `E` 或服柜继续正常操作。

```mcfunction
/give @s barotrauma:oxygen_tank{display:{Name:'{"text":"满瓶 B"}'}} 1
/give @s barotrauma:oxygen_tank{Damage:300,display:{Name:'{"text":"空瓶 A"}'}} 1
/give @s barotrauma:oxygen_tank{Damage:150,display:{Name:'{"text":"半瓶 A"}'}} 1
/give @s barotrauma:diving_suit_locker 1
/execute in barotrauma:the_deep run tp @s 6.35 -76 -2.46 90 14
```

前三条分别跳过找满瓶、等瓶耗尽、等瓶耗到一半以及用铁砧命名。第四条供没有服柜的旧档直接拿到柜子，仍需在干舱放置并装入服。最后一条只适用于起始泊位默认布局，跳过从出生床走到服柜，仍须正常通过气闸。记录换瓶前后与重取时的画面，尽量注明时间。使用 `/data get block 5 -76 -3 Items` 可在起始泊位核对柜格存储的名字与 `Damage`。

## 验收记录

- 源码与配置核对已完成。原作训练或战役内的主观音画对比尚无本轮实机记录。
- 自动验证为 562 个 JUnit 测试全部通过。[构建日志](../build/diving-suit-build.log)记录了新增的耗氧速率测试。GameTest 为 39 项中 29 项通过，10 项失败与先前基线完全相同，分别涉及锤头鲨姿态或冲撞（8）、靠泊（1）、尸体姿态与库存（1）。[本次 GameTest](../build/diving-suit-gametest-retest.log) · [原基线](../build/world-label-gametest-baseline.log)
- 模组快捷客户端在隔离的生存儒艮里用真实柜右键、槽位点击和 E 背包子格操作测通。脚本准备具名测试物、移动玩家并将瓶调到临界和半满，跳过气闸行走与等待。全程使用同一件 `SUIT-A` 和两只瓶。A 从 `1/300` 用到 `0/300` 仍在服内，可用氧为 0。占用子格点一次后 B 以 `300/300` 进服、A 以 `0/300` 回光标，服务端可用氧即时恢复到 100。随后 A 进入原备用快捷格，B 留在服内。归架断电为 `150/300`，恢复供电约 5 秒后，同一只 B 为 `158/300`，再次取服时原瓶仍内置。见 [穿戴与余量](../build/diving-suit-client/screenshots/03-dressed-oxygen.png) 和 [水下交换](../build/diving-suit-client/screenshots/05-swapped-underwater.png)。
- 最终客户端快捷复验 14 项通过。抱箱时 Shift 取服，箱子和柜内服原位保留。截图记录了空瓶的无气源字幕。[截图](../build/diving-suit-client/screenshots/04-underwater-empty-alarm.png) · [服务端证据摘录](../build/diving-suit-evidence.log)
- 玩家人工验收待回填。整段经气闸出舱与返舱、物理船航行和多人同时操作尚未实测。本地整合服务端日志可搜 `[diving-suit]` 核对瓶耗尽、交换、名字、余量与可用氧。
