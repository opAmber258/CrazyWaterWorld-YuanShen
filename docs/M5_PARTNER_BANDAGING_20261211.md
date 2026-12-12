# M5 同伴指定部位包扎

**本轮请你亲手找到队友受伤的腿，用自己的一份绷带包扎，并确认该处出血正在减轻。** [当前构建与三步试玩](M5_PLAYER_TRIAL.md)。发现提示、辨认患者、选部位或看结果遇阻，记回本单，修后请本人复测。

[本人单页试玩卡](M5_PLAYER_TRIAL.md) · [H 开窗前提示、选人、包扎和退出的施工条件](PLAYER_INTERACTION_PLAN.md#medical-flow)。下文记录旧入口双端实测、本人初验和新增医疗提示的复验范围。

**功能通过，待本人体验复验。** 两名普通权限船员的专服测试已通过。本人初验反馈医疗入口应使用原作的 H，其他操作正常。已改为 H，并接入开窗前的患者提示，待本人复验。

现行入口为 H 对准队友、E 查看本人。早期记录中的 H 自查已按 [D12](APPROVED_DECISIONS.md#d12) 移除。[准星提示复验](TARGET_INTERACTION_HINTS_20261211.md)

最新医疗侧栏新增部位病症列、图标悬停说明和治疗反馈。已用同源码构建完成两端包扎、健康部位切换和 H 关闭重开，等待本人签收。[逐项对照、实机记录与人工验收单](M5_MEDICAL_UI_PARITY_20261211.md)

本轮只验双人包扎。生理盐水及全身药效对照进入第 2 批基础药品验收。已有失血作为本次止血的随访指标。[内容排期](CONTENT_IMPLEMENTATION_PLAN.md)

## 开工核对

参考本机《潜渊症》正式版 **1.15.38.1+3e91b3ac4d758e9da3ee394c1cf5c1b063b3cd8f**，Steam public build **27259409**。原作证据为该版本核心包 XML 与同版 `Barotrauma.dll` 反编译，未进行原作客户端操作。[Steam 构建记录](https://steamdb.info/patchnotes/27259409/)

| 玩家动作 | 原作依据 | 模组调用链与本轮验证 |
| --- | --- | --- |
| 发生伤害，确认伤处 | `Afflictions.xml#bleeding` 将出血记在部位，强度每秒自然衰减 0.1。其档位扣减为固定活力点，`AfflictionPrefab.Effect.MultiplyByMaxVitality` 默认关闭。 | 已批准的 Minecraft 摔伤适配在至少 6 HP 时给双腿创建出血。`MedicalEvents.onLivingDamage → DamageConversions.fromFall → AfflictionContainer`。验证实际落地、两腿强度以及能继续接受包扎。 |
| 打开队友面板，选一条腿 | `GameSettings` 默认将 `InputType.Health` 绑定到 H。角色输入处理对聚焦且可治疗的角色打开面板，`CharacterHealth` 处理自查和收起。界面把所选肢体传给 `Item.ApplyTreatment`。 | 初验走旧鼠标入口。本次改为 `MedicalClientHooks` 响应健康键，按 Minecraft 当前准星命中的玩家选目标，未命中符合条件的队友时自查。面板通过 `MedicalRequestPacket` 查询所选 UUID，服务端检查同维度及 6 格距离，响应写入对应 UUID 的缓存。 |
| 用自己的一份绷带 | `Items/Medical/medical.xml#antibleeding1` 消耗一次。成功分支对指定部位出血 −1.5/秒、烧伤 −0.75/秒，持续 20 秒。技能失败分支为 −1.125 与 −0.6/秒，同样持续 20 秒。持续段由 `StatusEffect.UpdateAll` 向目标肢体调用 `CharacterHealth.ReduceAfflictionOnLimb`。 | 点击已有绷带图标向 `MedicalTreatPacket` 发送患者、部位和药品。服务端主线程校验活人、距离、施救者活力和物品来源，然后由 `TreatmentSpec.BANDAGE` 登记成功分支，仅从施救者背包扣一份。技能分支在后续批次。 |
| 查看出血、失血和恢复 | `AfflictionBleeding.Update` 用各处出血强度 / 60 乘时间与抗性因子，推动全身失血。`Afflictions.xml#bloodloss` 每秒自然衰减 0.1。绷带没有直接降低失血的条目。 | `AfflictionContainer.tickSecond` 每 20 刻推进治疗、失血和自然衰减。施救者收到应用后的目标快照，面板打开时每秒请求。患者收到用药提示和自身病症更新。`MedicalProvider` 序列化伤势及剩余治疗，重连实测核对战役大厅与读档衔接。 |

旧医疗底表的部位、持续药效及自然衰减拆分仍适用。旧底表对出血的活力单位、原始验收结论须以本轮实测与同版数据核正。[旧底表](medical/vanilla-baseline.md) · [摔伤适配记录](medical/bleeding-sources.md) · [绷带条目](content/08-medical.md#c-bt-bandage)

## 修复

- 出血档位曾把固定活力点误乘最大活力。10 格摔落的双腿各 10 出血与 17.5 钝伤，旧版当场死亡，修正后初始活力 63，能够接受治疗。伤源的强度和映射继续沿用原值。[修改前专服日志](../build/m5/server.log) · [活力档位](../src/main/java/com/opamb/barotrauma/medical/affliction/AfflictionType.java)
- 重连进大厅暂时切旁观，旧医疗计时把伤势、剩余药效一并清空。现在在等待战役入场期间保留并暂停医疗，加入后继续计时。越距或暂不可治疗时，服务端返回不可用快照，客户端清除对应患者的旧快照并停用治疗控件。用药即时把快照发给双方，随后根据正常刷新跟进。协议由 79 更新至 80。[医疗计时](../src/main/java/com/opamb/barotrauma/medical/bridge/MedicalEvents.java) · [快照请求](../src/main/java/com/opamb/barotrauma/network/MedicalRequestPacket.java) · [包扎请求](../src/main/java/com/opamb/barotrauma/network/MedicalTreatPacket.java)

## 双端功能验证

最终代码在 Forge 47.4.0、Minecraft 1.20.1、VS2 2.4.11 的独立本机专服运行，两人均为生存、无 OP。约库尔 #0 使用儒艮战役副本和原商人，乙以单价 29 购买两份并选「立即获得」，私人物品栏第 1 格由 0 到 2。服务端控制台只搭建了主世界干燥高台并布置站位。实际伤势是玩家正常走下 10 格高台触发 7 HP 落地伤害。客户端测试输入走正常交互，越距另发受控边界请求校验服务端拒绝。

| 服务端刻 | 甲左腿出血 | 甲右腿出血 | 甲已有失血 | 乙库存及自身伤势 |
| --- | ---: | ---: | ---: | --- |
| 27835，用药前 | 9.4 | 9.4 | 1.35 | 绷带 2，双腿各 8.9 出血 |
| 27836，乙选甲左腿并点一份 | 9.4 | 9.4 | 1.35 | 绷带 1，乙伤势未跳变。甲登记左腿止血与烧伤分支，各余 20 秒 |
| 27843，首个结算秒 | 7.8 | 9.3 | 1.54 | 乙自己的下一秒双腿同为 8.8 |
| 27883，第三个结算秒 | 4.6 | 9.1 | 1.83 | 乙双腿近同期均为 8.7，无治疗登记 |
| 28000，大厅等待 | 4.6 | 9.1 | 1.83 | 服务端保留距到期 17 秒，未在大厅推进 |
| 28040，重新加入并结算 | 1.4 | 8.9 | 2.01 | 甲左腿余 15 秒，乙库存仍为 1 |

甲带有可区分的私有具名绷带 3 份，全程没有消耗。左腿首秒较同伤源右腿多降低 1.5。既有失血没有在包扎时跳降，另一腿继续流血时仍可增长。甲在自己的医疗面板，乙在标题为「医疗 · FloodPeerA」的面板，两边均看到所选部位的出血读数下降。面板刷新时相可差一个模拟秒。[甲治疗前](../build/m5/final/a/screenshots/04-before-a.png) · [甲治疗后](../build/m5/final/a/screenshots/05-treated-a.png) · [乙治疗前](../build/m5/final/b/screenshots/04-before-b.png) · [乙治疗后](../build/m5/final/b/screenshots/05-treated-b.png)

| 检查 | 实测结果 |
| --- | --- |
| 超出治疗距离 | 甲移动到离乙 8 格处，乙的旧面板移除伤势和药品图标。受控请求仍由服务端拒绝，乙保有最后 1 份，甲未登记右腿治疗。[越距画面](../build/m5/final/b/screenshots/07-out-of-reach.png) |
| 受伤时切换患者 | 乙先右键查看自己，再对准甲左键，标题和快照 UUID 分别切到正确角色。乙点选甲的右腿，双方原有伤势可区分。[本人](../build/m5/final/b/screenshots/08-switch-self-b.png) · [同伴](../build/m5/final/b/screenshots/09-switch-partner-b.png) |
| 最后一份连点三次 | 同一时刻三次常规图标点击仅登记甲右腿一组效果，乙从 1 到 0，无乙治疗条目。乙端随即不再提供绷带图标。[药尽画面](../build/m5/final/b/screenshots/10-after-last-bandage-b.png) |
| 治疗中重连 | 甲同 UUID 进入大厅并等待，药效保持 17 秒，重新加入后继续减少。乙在同伴面板重新看到甲的实际读数。[乙端重连刷新](../build/m5/final/b/screenshots/06-after-patient-rejoin-b.png) |
| 倒地自行用药 | 甲第三次跌落后活力 −8.17，手持存货右键不打开治疗面板。受控自用请求也未扣库存或施效。[倒地画面](../build/m5/final/a/screenshots/11-downed-self-denied-a.png) |

服务端记录含 UUID、库存槽位、病症与治疗剩余秒数。[专服记录](../build/m5/final/server.log) · [甲客户端](../build/m5/final/a.log) · [乙客户端](../build/m5/final/b.log) · [补验读数](../build/m5/final/extra.log)

## 自动测试与构建

`gradlew build --offline` 成功，JUnit **590 项通过**。新增测试覆盖真实摔伤换算后包扎指定腿、药效跨存档续时，以及不可用与健康空快照的协议区分。旧出血活力档位测试改为检查同版原作固定点数。旧入口的专服实测使用同生产逻辑的开发运行配置，首次构建 SHA-256 为 `76441dee3d86a53ad3ce83e58d93cca0a696645fbcd2ea9ce4bf7541204041a8`。[首次构建日志](../build/m5/final/build-release.log)

## 本人体验与复验

本人初验反馈只需按原作恢复 H 键，包扎其余操作正常。服务端记录第 33152 刻乙用第一份包扎甲右腿，第 33310 刻乙用第二份包扎甲左腿。两次各扣一份，甲的三份具名绷带均保留。旧右键自查和持药左键查看队友来自 2026-11-07 的模组医疗双界面方案（提交 `ca064d2`）。本次撤下这两个开窗手势，改用「选项 → 控制 → 按键设置 → 潜渊症 → 医疗界面」绑定。默认 H，空手照常查看。造船厂继续使用其自有的 H 键功能。[初验服务端日志](../build/m5/final/server.log)

### 开窗前提示

原作同版由 `Character.DoInteraction` 将健康键交给聚焦且可治疗的角色，`CharacterHealth` 的生命条工具提示读取实际绑定。本模组把这一提示接到世界 HUD。朝空处显示「[H] 自查」，准星指向可查看的队友时显示「名字 · [H] 治疗」。改绑后提示读取实际键名，未绑定时引导到控制设置。准星指向方块或其他实体时，给原有互动提示留位。按键和提示共用 `resolvePatient`，使用 Minecraft 当帧命中结果，服务端距离上限仍为六格。柜子、暂停、Alt 标签、炮位和船厂上下文不接管医疗键，倒地时沿用等待救援反馈。[世界 HUD](../src/main/java/com/opamb/barotrauma/client/BaroHud.java) · [医疗入口](../src/main/java/com/opamb/barotrauma/client/MedicalClientHooks.java)

复验从普通生存场景开始。空手朝空处看自查提示，按提示键检查自己，再关窗；看向近处队友，确认名字与打开后的患者标题一致。让一名腿部出血的队友配合，用自己的一份绷带完成包扎。让队友退到准星触及范围外或走到墙后，世界画面不应再提示治疗该队友。任选未占用的键改绑，可再核对世界提示及开关窗。新版提示、H 键和改绑尚未实机，本轮没有启动客户端或专服。生理盐水、其他药品及绷带烧伤场景进入第 2 批，技能成败留 C2 批次。

H 键构建通过 590 项 JUnit，构建包已检查，SHA-256 为 `e0b58a24ed515edaad7954dbc4c43c77c18fa78e49789ba49c9ecd125c29588c`。[仅改 H 键时的构建日志](../build/m5/h-key-final.log)

医疗提示构建通过 590 项 JUnit，0 失败、0 跳过。已核对成品包内的中英文资源、HUD 入口，以及提示和开窗都调用同一患者解析方法。SHA-256 为 `62558f04c033c64c8918520ec41341c58a3e0045ddb3ee2906137fc63217e652`。[新增提示的构建日志](../build/m5/h-hint-build.log) · [本次复验构建](../build/m5/barotrauma-0.1.0-m5-medical-hud.jar)

## Banana 3 界面素材接入

从用户下载的 PNG 提取浅灰面板框、深色内容底板及普通/悬停药品槽。人体原图的透明通道有六块可分离区域，按解剖顺序打包。正面图中，患者左侧在屏幕右侧。病症着色沿用现有严重度，选中描边为琥珀色，悬停描边为浅青色。像素透明区域不接收部位点击。[界面绘制与命中](../src/main/java/com/opamb/barotrauma/client/MedicalArt.java)

首个换肤包曾把素材接进 H 独立窗。根据本人圈出的区域，本版把素材移到 E 背包右侧，并撤下独立窗。E 打开本人状态，H 在空处打开本人侧栏、指向队友时打开其状态。左边始终是操作者库存。侧栏从上到下显示患者头像、名字、徽章、分段活力条、六部位扫描图和适用药品；伤情详情悬停查看。图中的假肢入口没有对应功能，暂留。旧版双端包扎证据对应此前入口，新侧栏的队友治疗仍需实机复验。[新版侧栏](../src/main/java/com/opamb/barotrauma/client/MedicalInventoryScreen.java)

本次换肤构建通过 592 项 JUnit，含六部位左右手脚、空隙和面板外命中的两项新测试。成品包内的贴图和类已核对，SHA-256 为 `22372450520877c7e29a054d0814356f6fbe47bb6eab9821e0a352bc49df4f9a`。[构建日志](../build/m5/medical-art-final.log) · [本次复验构建](../build/m5/barotrauma-0.1.0-m5-medical-art.jar)

### 单客户端侧栏复验

在阿提斯居住哨站的生存档按 E。确认背包仍在左边，右栏显示 Dev 的头像和姓名、满活力、琥珀色扫描人体图，以及适用治疗「无」。新版客户端已留在这个存档。H 选中队友后的患者切换、实际扣药及两端同步待多人复验。[E 入口实机图](../build/m5/medical-art-single/sidebar-e.png) · [客户端日志](../build/m5/medical-art-single/logs/latest.log)

复验包通过 593 项 JUnit，并核对成品仅保留统一背包入口。本次打包另补具名药品识别，当前单客户端保留同一外观供本人操作。SHA-256 为 `7413bd13dea5715bd2286ec7fd27f3ecfa3174c44cc02f01408f3def85160872`。[构建日志](../build/m5/medical-sidebar-release.log) · [复验构建](../build/m5/barotrauma-0.1.0-m5-medical-sidebar.jar)

### 加高的背包医疗栏

侧栏与背包分别垂直居中，高度上限 250 GUI 像素，较小窗口按可视高度收缩。六个人体部位用同一组比例矩形绘制与判定命中，空隙不会选到相邻部位。侧栏调用右下角 HUD 同一活力条绘制方法，传入当前患者的活力，沿用受伤色和倒地余量。移除固定的职业徽章，待职业系统提供患者的已同步职业后再接入。此版素材沿用现有面板和药品槽，人体由游戏直接绘制。

### 同版原作扫描绘制核对

沿用本轮正式版 1.15.38.1，Steam build 27259409。实际数据来源为 `Content/Characters/Human/Human.xml` 的六个部位、`MedUIAtlas.png` 底图及高亮坐标、`MedUI_Silhouette.png` 的扫描帧与 `Content/UI/style.xml#GUIHealthBar`。同版 `CharacterHealth.InitProjSpecific` 为面板指定独立比例，头像和职业来自被查看角色，窗口与 HUD 活力条都使用 GUIHealthBar。装备与假肢是可切换的实际装备槽。 `UpdateLimbIndicators` 与 `GetLimbHighlightArea` 按底图的等比缩放换算矩形，悬停高亮，点击锁定部位。`DrawHealthWindow` 按「底图着色、约 8 FPS 往返扫描、部位高亮、病症图标」绘制，正常橙色、有害病症向红色过渡，益处可向绿色过渡；该函数把最严重的可见病症图标直接画在部位，其他可见病症用 +N。原作排序先比每秒活力损失增量，再比病症强度占上限。

模组按本轮要求做方形人体、背包右侧独立尺寸、复用右下角连续条，职业未接前不绘制徽章。移除悬停部位时的文字浮窗。病症图标先用项目内自绘像素符号，由当前患者真实伤情驱动；显示顺序用相邻快照的活力损失增量近似原作计时，协议不新增透传字段。现有已接病症覆盖有害效果，原作益处混色、假肢版面和正式病症图标作为后续素材及功能。实机病症图用生存副本预置伤情，只验界面和失血状态显示；正常伤源与双人包扎保留上文对应构建的验收记录。

最终构建 JUnit 595 项通过。SHA-256 为 `095032a46fcc4827f7726ab57b329187d784044ff3b5943f446c012f542104f4`。[修复重叠前的构建日志](../build/m5/medical-sidebar-aligned.log)

### 独立侧栏的两处重叠

受伤档复测时发现原版物品栏药水状态从背包右缘绘制，覆盖扫描区。现在由 Forge 的库存状态事件把显示坐标移到侧栏之外，空间较窄使用图标模式，容不下图标时收起。背包位置在原版初始化后改变时，配方书按钮原来仍用初始化位置。现在把按钮和背包一同移动，并在配方书关上后恢复组合居中。复验改用同一哨站生存副本，预置可区分的手臂/腿部伤情和夜视效果。

修复构建 595 项 JUnit 通过。SHA-256 为 `09e691ca500c0e79d0652479f8c0b3837107d415c6b1c0ee70845ea5da6f581a`。[构建日志](../build/m5/medical-sidebar-overlap.log) · [最新复验构建](../build/m5/barotrauma-0.1.0-m5-medical-scanner.jar)

单客户端实机可见夜视图标在医疗栏外，配方书按钮完整落在背包内。受伤右臂显示割伤图标，左腿显示主要图标及 +1，悬停右臂只提亮边框。此截图使用预置伤对，尚未重做双人自然伤与包扎。[修正后实机图](../build/m5/medical-art-single/scanner-overlap-fixed.png)

### 医疗侧栏临时病症图标

按 1.15.38.1（Steam build 27259409）的 `Content/Afflictions.xml` 和简中 `afflictiondescription` 核对伤病含义。在医疗侧栏用透明的 8×8 自绘图标占位，覆盖模组当前显示的 11 种病症。例如紫色淤青对应钝器伤，带落下血滴的创口对应出血，液面偏低的血滴对应失血。图标绘制仍读取被查看玩家的伤情，按既有规则显示在相应部位并附加 `+N`。原作眩晕在可达强度内无图标，模组保持同样规则。[占位图集](../src/main/resources/assets/barotrauma/textures/gui/medical/afflictions.png)

已验证图集单元与病症 ID 对应、透明通道和构建包资源，离线构建通过 595 项 JUnit。此批图标尚未进游戏复验。占位包 SHA-256 为 `0ffd00d45040c94be218f9b60e6a8c4ec35661cd58883bbb50c73bfd52cc5d77`。[构建日志](../build/m5/medical-placeholders-build.log) · [复验包](../build/m5/barotrauma-0.1.0-m5-medical-placeholders.jar)

本人随后要求直接使用原版贴图。当前客户端从本机《潜渊症》的 `Content/UI/MainIconsAtlas.png` 读取原图，按同一安装目录的 `Content/Afflictions.xml` 中 `icon.sourcerect` 在医疗侧栏以 12×12 GUI 像素绘制。已逐项核对 1.15.38.1 的 11 个坐标，它们都在同一张 1024×1024 图集中。客户端沿用战役文本的安装路径配置，默认识别本机 `D:/Steam/steamapps/common/Barotrauma`；其他安装目录可用 `-Dbarotrauma.referenceGame` 或 `BAROTRAUMA_REFERENCE_GAME` 指定。原图和原作 XML 由客户端在运行时读取。读取不到时使用随包的占位图。[本地图集读取](../src/main/java/com/opamb/barotrauma/client/MedicalReferenceIcons.java)

离线构建和 595 项 JUnit 通过，已检查 JAR 中无原作 PNG 和 XML。新包尚未重启客户端复验。SHA-256 为 `00a61d2e941eec7b99a8e696a7fe47ccad88584e2efcf72bc8c432209e3d1844`。[构建日志](../build/m5/medical-local-atlas-build.log) · [本地图集复验包](../build/m5/barotrauma-0.1.0-m5-local-medical-atlas.jar)
