# 第 6.5 轮　世界互动标签

[目标重叠、鼠标交接与改键的玩家场景](PLAYER_INTERACTION_PLAN.md#s-focus)

2026-12-06 核对。本机 `Barotrauma.exe` 为 **1.15.34.1+1db88e75e2b0a8a86d7234d05b1cf93a810b7aa1**，Steam build **27058199**，与本日 public 分支一致。行为依据本机同版 DLL 和 XML。 [Steam 正式分支记录](https://steamdb.info/app/602960/depots/#branches)

## 开工对照

| 原作行为 | 模组原入口 | 本轮实现 | 验收场景 |
| --- | --- | --- | --- |
| 按住左 Alt 显示互动标签，普通物件焦点切到鼠标悬停的标签 | 通过中央准星选目标 | 在潜渊症按键分类注册「显示互动标签」，与释放鼠标共用同一按键 | 第一人称按住、移动、松开；改键 |
| 只显示在视野内、角色能够触及的世界物件，默认模式显示所有符合条件的物件 | 设备可右键，地上物品可点取 | 按用户批准的 Minecraft 交互距离扫描，用物件形状和碰撞确定显示与可点范围 | 玩家能用准星够到、隔墙、距离刚超出 |
| 白色名称和连线，悬停为青色，物件高亮，重叠时推开 | 世界准星提示单个目标 | 三维投影后避让，青色轮廓标出实际悬停目标，标签区与点击区一致 | 两件相邻工具与柜子同屏，分别对准标签 |
| 左键按物件自己的选择／拾取逻辑作用 | 柜子用原版槽位菜单，拾取由服务端决定 | 左键可选柜子和拾取，服务端重新检查对应物件 | 拾取其中一件，再点柜子开容器，松键并关柜 |

## 同版原作依据

- `GameSettings.KeyMapping.DefaultsQwerty`、本机 `config_player.xml` 的 `ShowInteractionLabels="LeftAlt"` 和 `Content/Texts/SimplifiedChinese/SimplifiedChineseVanilla.xml` 的「显示互动标签」一致。默认左键是 `Select`，E 是 `Use`，右键是 `Aim/Deselect`。`GameSettings.GameplaySettings.GetDefault` 的标签模式为 `Everything`，另有仅可见互动和仅地面物件两种选项。
- `Character.ControlLocalPlayer` 在非阻塞界面按住绑定并且未布置手中物件时接管物件焦点。`Character.DoInteractionUpdate` 正常约每 0.05 秒更新可交互列表。`Character.UpdateInteractablesInRange` 从当前可见的世界 `Item` 中筛选。无物理体或物理体启用、无父库存、允许当前战役互动，还要通过 `CanInteractWith`。NPC／任务图标来自旁边的独立绘制分支。库存物品和隐藏容器内容无标签，柜子开关状态本身未用作世界标签条件。
- `Character.CanInteractWith(Item)` 从角色身体的线段到物件矩形测距，超过 `Item.InteractDistance` 才拒绝。普通值来自 `ItemPrefab.InteractDistance` 的默认 120 display units。`ItemPrefab.ParseConfigElement` 调用 `SerializableProperty.DeserializeProperties`，后者按属性名匹配。钢柜和金属货箱 XML 中的旧名 `pickdistance="150"` 在这个构建中没有对应的序列化属性或转换。部分物件显式用 `interactdistance`，例如舰炮为 10，通风口为 0。常规目标还要通过物理遮挡检查，原作有开放门、同物件、有效触发区、穿墙配置、已连接面板和遥控组件等例外。
- `InteractionLabelManager.RecalculateLabelPositions` 过滤 `hiddenitemcontainer`，使用本地化 `ItemPrefab.Name`，不读取箱内内容。相邻标签由 `PreventInteractionLabelOverlap` 从角色位置向外移开，同 prefab、位置差小于 1 display unit 时允许重叠。每个标签保存自己的 `Item`，`DrawLabels` 从标签矩形取鼠标悬停项，画连接到物件的线。 `Content/UI/style.xml` 的普通色为白 `255,255,255`，悬停色为青 `0,255,255`，背景为 `MainIconsAtlas.png` 的九宫格，无物品图标或数量。
- `CharacterHUD.Draw` 改画标签并暂时让出普通目标提示。`Character.ControlLocalPlayer` 令 `InteractionLabelManager.HoveredItem` 成为焦点，`DoInteractionUpdate` 标记高亮并调用 `Item.TryInteract`，由组件的 `SelectKey/PickKey`、所需物品、技能和本身权限决定结果。普通柜子可选中开柜。 `Content/Items/Containers/containers.xml` 的 `metalcrate` 由 `Holdable` 拾取，`ItemContainer` 为 `canbeselected="false"`、`keepopenwhenequipped="true"`，箱内槽位在抱起后使用。松键时停止绘制并回到普通焦点刷新。

## 模组实现与三维对应

- `ClientSetup.onRegisterKeyMappings` 接入标准改键。`WorldLabelClient` 保存原本是否抓住鼠标，按住时调用原版释放。点击、悬停使用同一次绘制的矩形。放手时丢弃标签，按原状态交回鼠标。菜单存在时使用原版菜单鼠标，按住键切入菜单后须先松手再重新触发标签。失焦清掉标签，切回时等旧按键释放。 `TurretMouseMixin` 在释放时清理待处理鼠标增量与平滑残量。
- 用户批准 Alt 扫描使用 Minecraft 的交互距离。 `WorldInteractionTargets` 读取 Forge `IForgePlayer.getBlockReach()` 和 `getEntityReach()`，生存默认方块 **4.5 格**、实体 **3 格**，以眼睛到实际命中面或掉落物命中盒外沿测距。客户端按同一个属性范围扫描已加载区块与实体。阻挡由世界碰撞体决定，含关门和船壳。船坞中物件按物理船的姿态换算，渲染用当前插值姿态，服务端用权威姿态。
- `WorldLabelLayout` 从屏幕上的实体投影向外分配独立可点击矩形。Minecraft 字体、半透明底、白或青文字及线条构成标签，悬停时另外画青色物件轮廓。同种仍分别存在的落地实体也有独立点击区，原作同坐标的例外在 Minecraft 中用实际合并的掉落堆呈现。保留世界梯子的运动攀爬入口。无对应玩法的遥控、连接柜共享命中等例外保持范围外。原作的穿墙特例不扩大三维标签权限。
- `WorldLabelSelectPacket` 发送标签目标标识。服务端重新检查玩家可操作状态、已加载位置、方块类型、可见性和距离，并取当前的真实命中面。开柜、开设备、箱架取放复用对应方块的 `use`，落地拾取复用 `ItemPickupEvents.pickup`。隔墙或超距的请求由服务端拒绝。当前协议 **75**。

## 协议 74 生存客户端历史实测

2026-12-06，改距离前用约 1.23 格的旧规则，在停泊儒艮存档副本以 1280 × 720、GUI 缩放 3 实测。测试探针负责定位、布置两个掉落实体、加临时灯，并以扫描码绑定模拟持续按住，驱动 Minecraft 的移动指针、鼠标按键和容器入口。另在同一生存客户端用 Windows 原生左 Alt 快按确认默认键进入及退出。日志记录测试角色在 `(-13.45,-76,-5.5)`，使用实际中型钢柜 `(-15,-76,-6)`。没有写入原战役存档。

| 观察 | 屏幕与服务端结果 |
| --- | --- |
| 扳手和螺丝刀在相邻位置，初始标签投影有重叠 | 标签避让到两行，悬停螺丝刀时为青色。鼠标移动期间视角保持偏航 90°、俯仰 39.644176°。服务端只拾取螺丝刀实体 362，扳手 361 留地。 |
| 保持标签键点中型钢柜，进柜后释放 | 服务端返回该柜子 `CONSUME`，打开 `CabinetScreen`。释放后按正常槽位手势从快捷栏移入柜内，服务端查到第 1 格确实是螺丝刀。Esc 后恢复第一人称，两个相机角与开柜前相同。 |
| 在世界直接放手；暂停时放手；模拟窗口失焦／回焦 | 世界回收鼠标并清掉标签。暂停菜单继续有鼠标，关闭后抓回。失焦清掉标签，未释放旧按键时回焦不重开，松手后能回收。 |
| 独立无遮挡距离样本和隔墙样本 | 超过触及边界约 0.04 格的扳手无标签，墙后金属箱无标签，近处可见螺丝刀有标签。服务端拒绝两条直接选择请求，原物仍在世界。移除墙后同一个金属箱出现，远处扳手仍无标签。 |

协议 74 在独立副本复跑 21 项快捷断言，全部通过。复跑另覆盖按住期间隐藏 HUD，标签退出并交回视角控制。

[密集标签及实际悬停](../build/world-label-client/screenshots/02-dugong-hover-driver.png) · [松键后操作柜子槽位](../build/world-label-client/screenshots/03b-cabinet-after-release.png) · [关柜恢复第一人称](../build/world-label-client/screenshots/04-cabinet-return.png) · [墙在／距离不足](../build/world-label-client/screenshots/05-occlusion-and-range.png) · [移墙后的同场景](../build/world-label-client/screenshots/06-visible-after-wall-removed.png) · [客户端与集成服务端实测记录](../build/world-label-client-evidence.log)

## 协议 75 距离复验

生存客户端使用原有儒艮存档副本复跑密集标签、指定工具拾取、钢柜开关和鼠标交接。另在独立平台布置边界目标。测试探针布置位置和按住时长，实际点击走客户端鼠标入口、标签请求及集成服务端处理。

| 场景 | 实测结果 |
| --- | --- |
| 螺丝刀的命中盒外沿距眼约 2.73 格 | 显示标签，左键点击后该实体被拾取，约 3.04 格外的扳手留在原地。 |
| 钢柜的实测命中面距眼约 4.30 格 | 标签出现并能点开中型钢柜。较远的带窗钢柜无标签，服务端拒绝直接请求。 |
| 金属货箱在近处，但视线穿过墙壁 | 无标签且服务端拒绝直接请求。移除墙后，同一只箱子的标签出现。 |

[两种距离和遮挡的同场景截图](../build/world-label-reach-retest/screenshots/05-occlusion-and-range.png) · [约 4.30 格开柜](../build/world-label-reach-retest/screenshots/07-cabinet-at-minecraft-reach.png) · [约 2.73 格拾取](../build/world-label-reach-retest/screenshots/08-screwdriver-picked-at-minecraft-reach.png) · [客户端与集成服务端日志](../build/world-label-reach-evidence.log)

## 自动测试

JDK 17 执行 `./gradlew build --offline`。561 项 JUnit 通过，其中 4 项本轮用例覆盖密集标签的独立点击区域、GUI 边缘、眼睛到方块外沿，以及拾取地面物品时的高度差。发布用 JAR 包含世界标签与协议类。快捷场景探针和测试存档保留在本地构建目录。 [协议 75 构建日志](../build/world-label-reach-build.log)

协议 74 的 Forge 专用服 GameTest 共 39 项，29 项通过、10 项失败。用开工基线 `b9a6881` 的原始代码与资源复跑，失败用例完全一致，为锤头煞 8 项、靠泊 1 项、尸体与护甲持久化 1 项。 [协议 74 专用服](../build/world-label-gametest.log) · [基线专用服](../build/world-label-gametest-baseline.log)

## 待人工验收

持续按住实体左 Alt 移动并点选、控制界面改键、实际 Alt+Tab 切回、设备面板、出航中的物理船和独立服务器多人。

## 玩家手动验收

正常入口用本构建进**生存、第一人称、已靠泊的儒艮**，带一把扳手和一把螺丝刀。空手面对货舱或船尾气闸旁的中型钢柜。地板上应有空间放两件工具。

1. 用 Q 把扳手和螺丝刀丢在柜前，稍微错开。两件工具都留在地上。选回空快捷格，取景包含柜子和地上的工具。
2. 退到离工具水平约两格，仍可用准星指到它们的位置。按住左 Alt，应出现白色名称、连线和鼠标。指针移过物件时对应标签变青，视角保持。左键点「螺丝刀」，只拾走螺丝刀，扳手留在地上。
3. 保持 Alt，左键点「中型钢柜」。应打开普通柜子界面。先松 Alt，移动鼠标，用槽位拿放一件物品。按 Esc 关柜，应回到进柜前的朝向，移动鼠标重新转动视角。再按 Alt 后直接在世界松手，标签应收起。
4. 反例。在物件可见的同一角度往后退到标签消失，点空白处应无开柜或拾取。再把工具放在舱门另一边，关门，从门的这边按 Alt，应无对侧工具的标签。开门、靠近后同一件工具应重新出现。一次只用距离或关门做变量，便于定位。
5. 回归 Esc 暂停、Alt+Tab 切回和改键。暂停时松开，菜单鼠标仍可用。切回后松开旧键，再重新按下。到「选项 → 控制 → 按键绑定 → 潜渊症 → 显示互动标签」临时改成未冲突的键，改后的键应同时控制标签和鼠标。

快捷搭建可在启用作弊的验收副本执行 `/give @s barotrauma:wrench 1` 和 `/give @s barotrauma:screwdriver 1`，跳过寻找或购买工具。停靠在原始起站且仍用默认儒艮布局时，可以执行 `/execute in barotrauma:the_deep run tp @s -13.45 -76 -5.5 90 39.64`，跳过找柜子的走路和取景。其他靠港位置直接在船内找柜子。仍用 Q 丢下工具和标签拾取，并通过柜子槽位完成验收。

请记下测试时间、柜子和工具名、距目标大概几步、是否处于出航中。单人从客户端 `logs/debug.log` 取渲染线程及集成服务端的 `[world-label]`，专用服务器从各自客户端、服务端同名日志取。客户端记录进入、结束、相机偏航／俯仰和点击目标，服务端记录实际执行的坐标或掉落实体 ID、结果。单纯看到标签、移动悬停和空白点击没有服务端动作。
