# 战役海图绘制与交互

[玩家在离港海图选线与勾选报价](PLAYER_INTERACTION_PLAN.md#s-depart)

原作基准为 **1.15.33.2**，Steam build **26920098**，本机 ProductVersion 后缀为 `9a0a459131613b4285fe9f2ea829a4311826bd7e`。客户端证据来自该安装版 DLL 的反编译。[官方战役说明](https://barotraumagame.com/wiki/Campaign#Map)。

原版驾驶台或离港提示进入战役地图页。单机和多人战役选择 Map 页，`CampaignUI.CreateUI` 创建全幅地图、自定义绘制组件和隐藏的右侧详情。`DrawMap`、`UpdateMap` 调用 `Map.Draw`、`Map.Update`。选线触发 `OnLocationSelected → CampaignUI.SelectLocation`，勾选状态进入战役任务状态，多人发送地图状态；开始按钮经离港状态检查及空任务确认后，单机开始转场，多人请求开启轮次。

| 元素 | 原版实际依据 | 模组读取及绘制 |
| --- | --- | --- |
| 视口、底图、探索 | `Map.InitProjectSpecific / RemoveFogOfWar / Draw`。相机以当前位置为起点，受地图和视口范围约束。512×512 群系切片及雾来自 `MapPieces/MapPieces.png`，颜色与缩放来自 `MapGenerationParameters.xml`。雾揭示以访问点及其邻站为中心。 | `CampaignStatePacket.visited`、节点及相邻节点生成格状揭示范围。全幅视口平铺原创等高线底图，雾层随地图一起移动。固定旧图使用已有坐标与可见范围。 |
| 航线 | `GenerateLocationConnectionVisuals → MathUtils.GenerateJaggedLine → DrawConnection`。长度控制分段次数与位移。普通和已通过分别用 Atlas 矩形 `44,641,45,16` 和 `1,641,45,16`。选中高亮从出发端推进。 | 依据同一长度参数描绘航段形状，以边 ID 固定视觉随机序列。已通过、整段可见和部分入雾各有样式。 |
| 站点、当前位置、选点 | `Map.Draw / Update` 和 `locationTypes.xml` 的 `Symbol`。Atlas 当前位置区 `512,768,128,128`，靠站偏下 35 地图单位，航行时向另一端偏移；选择框区 `802,793,186,205`。 | `CampaignChart` 用同步站型、已访问、当前节点及航段绘制原创像素符号和方向指示。普通画面不常驻编号。 |
| 站点标记 | `Map.Draw / DrawNotificationIcons`。青星是联盟小徽记，`factions.xml` 为 `3,838,50,50`；分离派拳形为 `58,837,50,50`，位于节点左下。委托和近期站型改变是上方通知气泡。 | 委托仅由 `ClientMissionCache.grantedFor` 的实际站务员委托产生。派系和站型变化的真实数据尚缺。 |
| 航线标记 | `DrawConnection / DrawIcon` 从边中段排布标记。UI style 的信标未激活区域 `411,793,72,75`，图二黄塔对应 `HasBeaconStation && !IsBeaconActive`。封锁区 `413,921,62,74`，狩猎场区 `799,657,67,90`；深度警告比较当前或候选潜艇压溃深度与航段起始及最深位置。任务另有 `ShowOnMap`。 | 封锁只读持久化边的 `locked`，悬停说明和禁止选中。信标、狩猎场、深度预警和航线任务缺可用航段数据。 |
| 悬停和右侧详情 | 原版 `Map.CreateLocationInfoOverlay` 等待 0.5 秒；`CampaignUI.SelectLocation` 在选中相邻站后才显示详情、航线群系、难度、委托和开始按钮。站型、提示和按钮来自本机 SimplifiedChinese XML。 | 使用同一投影做命中，提示靠元素锚定并限制在视口内。任务勾选与出航提交继续走现有服务端入口。生成地名缺完整中文名称表时回退到站型与编号，编号只出现在说明及调试中。 |
| 新闻与仪表 | `Map.AddMapNotification / UpdateNotifications / DrawNotifications`；本地化 `randomnewsN` 随机补到五条，真实世界事件也能入队，向左每秒滚动 75 像素，出界重排并按次数回收。海图装饰动画用 Atlas；`MapHUD.png` 在 `LoadingScreen` 引用。 | 缺随机新闻本地化池及动态事件来源，未显示占位滚动条。原作动画、辐射叠层、各群系专属地形切片和站点肖像尚缺绘制或资源。 |

模组调用链为 `NavigationTerminalBlock.use → SonarMenu / SonarScreen.clickDockButton → CampaignMapScreen`；图数据来自 `CampaignStatePacket` 和 `MissionStatePacket`；由 `ScaledScreen` 按 GUI 缩放换算鼠标。确认出航走 `CampaignActionPacket → CampaignManager.requestTravel`。本批未改变地图存档或协议。

## 验收

- 源码依据见上表。对照图的右侧是用户提供的原版实机截图，左侧是本模组在 1920×1080 的最终构建。两侧的战役数据分别来自各自存档。
- 自动验证运行 JDK 17 的 `gradlew build --offline --console=plain`，522 项 JUnit 通过。画面与命中另外在真实客户端验证。
- 在种子 `20261130` 的独立副本里，右键站务员并询问工作，得到三条报价。为复测不同入口，测试副本保存退出后调整了人物初始位置。右键驾驶台，点「离港」，悬停矿站和实际委托图标，选军事哨站。未勾选任务时出现确认，取消后选线保留。勾选「化学品运输」并出航，服务端收到 `origin=0 dest=34 missions=[1]`，实际载入 `coldcavernsbasic`，种子哈希 `-1120689914`，难度 0%，客户端进入 `DIVING`。

## 探索与在途访问复查

- 原作仍采用 1.15.33.2，Steam build 26920098。`Map.InitProjectSpecific` 揭开起始站，`RemoveFogOfWar` 用 512 单位地图格，在访问点和直接相邻地点的坐标周围按 ±0.25 格揭开。`Map.Draw` 仍平铺遮罩下方的底图，画出至少一端可见的航线，隐于雾中的端点可能让支路看起来断开。新档可见的节点数量随种子和节点落格位置变化。
- `Map.Generate` 的普通连线清理移除无连接地点，保留只有一条连接的普通地点。同版本原作存档 `vOpqNbWj` 的第 20 号普通哨站只有一条连线。模组保留存档里的拓扑。
- `CampaignMode.GetAvailableTransition` 在航段中根据起点和终点出口判定可用转场。单人及多人战役的更新方法在普通航段无可用转场时关闭海图。模组的正常出口由对接或无人端点「驶出」提交，完成后服务端同步 `AT_NODE`。快捷键、驾驶台、站务员及海图初始化共用这个阶段条件。原作在出口有可用转场时的提前打开分支，模组目前仍以提交抵达为界。
- 单人测试副本中，从驾驶台选择 `#0 → #34` 并出航，服务端同步 `DIVING` 后默认快捷键无法开图，保存重登后结果相同。停靠状态副本用同一快捷键成功开图。测试副本只为操作入口调整了人物位置或朝向。构建及 522 项单元测试通过。本次未跑实体靠泊接着开图，也未复测联机客户端。
- Minecraft 界面尺寸 3 和 4 均使用实际驾驶台入口。尺寸 4 下额外检查滚轮放大、拖动、悬停位置、点击选线与出航。
- 封锁截图使用第二个隔离副本，预置边界站 #20 为已访问以便快速复测雾揭示。封锁边 #20↔#21 和封锁状态来自正常生成的海图，仍由正常驾驶台打开并悬停。此例覆盖界面验证，边境航程及正常到达揭雾未复跑。
- 本机截图及与图二并排对照位于工作树的 `build/campaign-chart-captures/`。多人客户端、站点动态变化和更远群系的实机绘制尚未验证。

## 海图数据补接（1.15.33.2）

版本仍为 1.15.33.2，Steam build 26920098，程序集提交 `9a0a459131613b4285fe9f2ea829a4311826bd7e`。以本机正式版 XML 和 DLL 中的方法为依据。

| 元素 | 原版数据和显示链 | 模组接入和边界 |
| --- | --- | --- |
| 派系 | `factions.xml` 主派系 60／40，次要派系另有 40／40 及无归属余量。`Map.Generate` 按各带关口候选顺序分配关口，`Location.TryAssignFactionBasedOnLocationType` 和 `CampaignMode.GetRandomFaction` 处理站型、脚本候选及随机归属。`Map.Draw` 在已揭示节点左下画主派系，`CampaignUI.SelectLocation` 在选中详情显示。 | `GeneratedCampaignMap` 新图实现起始站、指定联盟站、关口顺序和普通站 60／40 主派系，随节点存档和同步。`CampaignChart` 绘制原创徽记并响应悬停。普通站使用独立确定性随机流，未逐站复刻源随机流和脚本候选；次要派系和站型变化未接。老图旧快照缺归属时保留未知。 |
| 信标、猎场 | `LevelData(LocationConnection, Map)` 以连线种子产生初始深度，再抽猎场，再抽信标。常规猎场概率从难度 25 到 100 线性增至 0.3；寒冷深穴普通边最高 14.9。信标取两端站型概率最大值，原版普通无人点为 0.5。终局带两者禁用；另有旧存档分支。`Map.DrawConnection` 在已显示航线中继位置排图标，信标读 `IsBeaconActive` 及当前关卡运行状态。 | `CampaignRouteSurvey` 生成并持久保存勘测数据，旧生成图按原种子补算。正例标记的提示注明仍是勘测结果，信标实体、激活写回、猎场遭遇和世界演化尚待接入。固定旧图未补勘测。 |
| 压溃 | `LevelData.InitialDepth/Size`、群系预设的出入口位置，`Map.DrawConnection` 比较较深入口和深段两级阈值，读取当前或待换潜艇耐压。 | `CampaignRouteSurvey` 保存原版预设的勘测深度，`CampaignManager.sync` 发送现艇 `ShipPressure.ratingMeters`，加固后重新同步。当前没有待换艇入口。航段深度数据按原版米数展示，未重新标定 Minecraft 三维地形的实际深度。 |
| 地名 | `LocationType.GetRandomNameId` 按默认语言编号池抽取未使用的名称。`Location.AssignRandomName / GetName / Save` 保存名称 ID 和格式索引，优先使用固定名称。原版缺编号池时才用原始地名文件。`SimplifiedChineseVanilla.xml` 含中文编号地名和同标签多条的格式。 | `GeneratedCampaignMap` 保留原名称随机调用与种子，保存之前丢弃的格式随机值。旧快照只有名称 ID，显示基础名称。`CampaignLocalText` 绘制时按客户端语言读取本机原版，中文缺条目则用英文。本地文件路径可用 JVM 参数 `-Dbarotrauma.referenceGame=...` 或 `BAROTRAUMA_REFERENCE_GAME` 指定。海图、任务和驾驶台共用这一解析入口。 |
| 新闻 | `Map.UpdateNotifications` 独立从 `randomnewsN` 补至五条并以 75 px/s 左移，`Map.AddMapNotification` 另收任务解锁和站型变化。常规消息无需触发战役事件。 | `CampaignLocalText` 读取本地原版文本，`CampaignNews` 按设计单位滚动并重排。当前仅接入随机播报。真实战役事件入队未接。 |
| 肖像、仪表、群系 | `locationTypes.xml` 的 Portrait 指向 `LocationPortraits`，`Location.PortraitId` 为地名散列，`LocationType.GetPortrait` 取模，`CampaignUI.SelectLocation` 选中时裁切到详情卡。 `Map.DrawDecorativeHUD` 从 MapAtlas 以每秒 5 帧播放。`Map.InitProjectSpecific` 按格横坐标群系选 MapPieces。`MapHUD.png` 由加载屏使用。 | `CampaignMapScreen` 增加原创动画面板，`CampaignChart` 按地图格染色区分群系。选中站点时按站型展示原创肖像，每种站型当前只有一张。专属群系切片仍待接入。 |

协议 59。现有拓扑、坐标、关卡预设和航段种子沿用原有存档。两项机器改编与本次海图无关。

自动验证覆盖固定种子下寒冷深穴无猎场、有信标，以及后段存在猎场。另覆盖设施不共存、勘测与名称格式和归属的 NBT 往返、客户端协议耐压字段、加固前后预警边界。未走通的实机分支单独列出。


### 画面与实机结果

- 独立旧档副本通过「驾驶台 → 离港 → 海图 → 选中科加沃斯托克 → 出航」进入 `#0 → #34`。截图中新闻条来自本机 `SimplifiedChineseVanillaFactions.xml`，其中提到木星崇拜和密码学的是 `randomnews34`，因打开海图后随机队列补位而出现。测试副本既有的边境视野来自上轮预置，不能作为正常抵达边境的验收。
- `campaign_portraits.png` 由内置 ImageGen 生成，按居住站、军事站、矿站、研究站、城镇、无人地形六格集成。提示词要求原创方块建筑、深蓝和蓝绿色海水、六格独立横幅、无标识或界面控件。
- 两端客户端从实际航程抵达边境的揭示对照、跨客户端与重登地名实机对照、后续群系的猎场正例、实机加固后预警变化、同状态原版截图和动画录屏仍待验证。
- 最终构建 523 项 JUnit 通过，`git diff --check` 通过。本批未重跑 Forge GameTest。
- 最终构建补录了 1920×1080 默认海图与军事站选中详情。原版并排图使用用户提供的默认画面，两侧存档和探索进度不同。测试副本中从驾驶台打开海图并选中站点，确认普通画面未出现肖像、选中后出现。仪表与新闻证据为八帧实机取样的 GIF。证据都在 `build/chart-portrait-evidence/`。


## 声望与四种界面状态（1.15.33.2）

参考本机游戏 1.15.33.2，Steam build 26920098，程序集修订 `9a0a459131613b4285fe9f2ea829a4311826bd7e`。数据以 `Content/Map/factions.xml`、`Content/Missions.xml`、`Content/Map/Biomes/Biomes.xml`、`locationTypes.xml` 和 `Content/Texts/SimplifiedChinese` 为准。

| 状态 | 原作入口及字段 | 当前模组 |
|---|---|---|
| 默认 | `CampaignUI.CreateUI`、`Map.Draw`、`DrawDecorativeHUD`。图占主视口，显示标记、新闻、LAT/LON、JOVIAN FLUX 和横向位置指示，右栏隐藏。 | 移除常驻标题，显示镜头坐标并保留关闭控件。地图、雾和装饰资源与原作仍有差异。通量和位置指示未接。 |
| 悬停居住哨站 | `Map.IsLocationInfoPanelVisible`、`CreateLocationInfoOverlay`。命中约 0.5 秒出现地名、站型、说明、可售潜艇等级，派别存在时在下方显示该派别的声望、刻度、等级及当前值。 `Location.Reputation` 返回 `Faction?.Reputation`。有条件出现人口不足提示。 | `CampaignMapScreen.drawStationTooltip` 使用本地站型文本和同步的派系声望。没有可售潜艇和动态人口数据，暂未显示对应字段。 |
| 选中相邻目的地 | `CampaignUI.SelectLocation`。右栏地名、站型、肖像、派别、群系、难度、适用设施及条件提示。任务区有勾选、难度、金钱、声望、说明或者「无任务」。最底部为任务计数及「开始」。悬停卡独立。 | `drawSelection` 复用现有区域和任务数据，移出钱包，新增字段列、设施行、无任务和声望奖励。任务展开说明、任务自身难度和部分条件提示仍待补齐。 |
| 信息标签 → 声望 | `GameSession.ToggleTabMenu`、`TabMenu.SelectInfoFrameTab`、`RoundSummary.CreateReputationInfoPanel`。HUD 左上信息按钮或 Tab，再点声望图标。按阵营菜单顺序显示名称、图标、声望条、等级与数值、相对本轮起始值的变化、介绍，满足条件时显示解锁提示。银行在信息框底部。 | 深海战役 HUD 按 Tab →「声望」。海图也可按 Tab 直达。绘制四派、五档条、等级、数值、短介绍和钱包。使用模组徽标和布局，原作的其他标签、派系背景、轮次变化、边境解锁信息待接。 |

`factions.xml` 的初值按菜单顺序为 5、0、-5、-5。 `Reputation.Value` 从共享 `CampaignMetadata` 读取 `reputation.faction.<id>`，读档恢复，变化按 -100 到 100 限幅并派发回调。 `MultiPlayerCampaign.ClientRead` 的 Reputation 更新按派别同步。没有独立的站点声望槽。偷窃或伤害 NPC、事件、人才增益及低声望的世界步进恢复是原作额外写入口。本次接已有任务模板的基础奖励。原作 `Mission.ApplyActionsOnCompletion` 中 `location` 是领到任务的起点所属派系，另有显式派系和对立派系修正。模组通过 `CampaignManager.settleMissions` / `settleOffline` → `CampaignState.rewardMissionReputation` → NBT 核心、回档快照和 `CampaignStatePacket` 协议 60 → 站点卡与信息页。已生成的旧图仅补认缺失起始站的已知联盟归属，其余未记录归属继续待核实，坐标与路线不迁移。


实机对比为 1920×1080，左为原作，右为模组，使用各自的测试战役。四组背景探索进度、地图种子和起始站不同，比较的是界面状态和字段。截图位于 `build/chart-reputation-evidence`，文件为 `default-comparison.jpg`、`hover-comparison.jpg`、`selected-comparison.jpg` 和 `reputation-comparison.jpg`。模组从导航台离港入口打开海图，在 GUI 缩放 2、3 下点选和悬停，最终对照使用缩放 2。原作从 HUD 的离站按钮打开海图，右键返回后通过左上信息标签进入声望页。模组从 HUD 按 Tab，再点声望。没有原作中的潜艇出售功能，因此悬停对照原作的 T1 字段仍空缺。对照中的模组目的站来自未记归属的旧图，右栏未显示派别行。任务数量上限继续取当前模组战役的 3，原作测试存档设置为 2。

自动验证覆盖普通货运来源派系 5→6、对立派系 0→-1、NBT 重载、回档和两份客户端状态编码。全量构建通过 524 项 JUnit。载货测试副本重登后恢复 DIVING 0→34 与 8 箱交付目标，结算前截图为 `cargo-before.jpg`。本次实机尚未完成这单靠泊，因此结算后数值、结算后重登以及第二客户端同局显示待验。局域网访客连接在登录阶段超时，未取得第二客户端的声望证据。


### 声望返修续验

| 原作字段与证据 | 模组续修 |
|---|---|
| `Map.DrawDecorativeHUD` 的通量来自随时间采样的相机噪声，另叠少量帧抖动。中央游标对应可平移范围内的横向位置。 | `CampaignMapScreen.drawReadouts` 绘制通量与游标，`CampaignChart.horizontalProgress` 使用实际镜头坐标和缩放后的可平移范围。通量使用 Minecraft 的梯度噪声，逐帧数值与原作并不相同。 |
| `CampaignUI.SelectLocation` 的任务行包含难度、报酬、声望和说明。 | `CampaignMapScreen.missionRows` 接入任务模板难度与客户端本地 `missiondescription.*`，使用当前站和目的站名称及实际可得的变量。依赖尚未知货运总价的预接任务、原文缺失或有未解析变量的任务仍无对应原作说明。 |
| `RoundSummary.CreateReputationElement` 的短介绍可悬停展开长介绍。 | `CampaignReputationScreen.renderOverlay` 按 GUI 缩放换算命中短介绍区域，显示同一派系的本地化长文。 |
| `RoundSummary.CreatePathUnlockElement` 只有已发现、跨群系且该群系边界尚无开放线时才展示门槛。1.15.33.2 的 `Content/Events/MainStoryEvents.xml` 由关口所在群系取 20 / 40 / 60 / 60，联盟和分离派各有事件模板。 | 门槛提示仍待与边境事件和放行判定接通。潜艇可售、人口状态、本轮声望增量也继续待接。 |

实机在绑定本机回环地址的专用服读取原有战役副本。玩家 B 的截图记录了起始站、联盟声望、派系长介绍及拖图后中央游标和经度变化。相关截图在 `build/chart-reputation-evidence/peer-b-*.jpg`。货运副本恢复到航程中且保留 8 箱目标，仍未完成实机靠泊。继续使用 1.15.33.2 基线。

服务端日志确认 09:58 和 09:59 两次玩家 A 重登时玩家 B 仍在线，双方均完成正式连接。玩家 A 在切到其窗口采集证据时出现 GLFW 原生访问冲突，独立重试仍复现。双客户端入服成立，双画面声望比对以及变化后重登未完成。续修构建通过 524 项 JUnit。

## 第 4 轮信标接入

冷区受支持的信标设施及长期激活已接入同一条边。玩家实际入口、反向重访与世界演化见 [第 4 轮验收](ROUND_4_BEACON_ACCEPTANCE.md)。上文勘测记录保留当时的状态。
