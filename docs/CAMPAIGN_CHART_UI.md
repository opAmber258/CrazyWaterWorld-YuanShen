# 战役海图绘制与交互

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
