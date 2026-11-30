# 海图与航线生成

原作参考版本为 **1.15.33.2，Steam build 26920098**。本机可执行文件的 ProductVersion 为 `1.15.33.2+9a0a459131613b4285fe9f2ea829a4311826bd7e`。行为核对使用该安装的客户端程序集反编译结果。公开仓库未找到相应版本的 tag，未用公开主线代替。 [发行记录](https://www.barotraumagame.com/wiki/Version_History#1.15.33.2) · [官方 Steam 公告](https://store.steampowered.com/news/app/602960/view/719048701512778979)

## 原作依据

| 行为 | 实际读取的文件和符号 | 结论 |
| --- | --- | --- |
| 地图与关口 | `Content/Map/MapGenerationParameters.xml`、`Map.Generate`、`Voronoi.MakeVoronoiGraph`、`Map.AssignBiomes`、`Map.CreateEndLocation` | 地图 8000×800，六带，每带宽度用整除得到 1333。网格间距 300×150，随机偏移范围 X ±100、Y ±5。在各带右边界加一列采样点。Voronoi 内部线段的端点成为节点。排除边距 10 之外的端点，折叠长度 ≤60 的连接，合并相距 ≤80 的节点并去重。跨区边按源码条件选关口，关口数量配置为 2／2／2／2／2／1，末带另走结尾处理。保留的普通跨区关口初始上锁。连线群系取右侧地点的群系。 |
| 难度 | `Content/Map/Biomes/Biomes.xml`、`Data/campaignsettings.xml`、`Map.CalculateDifficultyForMapPosition`、`Biome.AdjustedMaxDifficulty`、`Map` 新档构造 | 普通边取中点横坐标，以全图宽度换算百分数，乘以敌意和群系带数得出的系数，再按群系裁剪。首群系 XML 范围 0～15，普通运行上限 14.9。边接触关口时取两端群系额定上限的较小值，再受该边的调整上限限制。初次战役低／中敌意时将起点相邻边归零。 |
| 起始教程与预设池 | `ColdCaverns/ColdCaverns.xml`、`EuropanRidge/EuropanRidge.xml`、`Content/Tutorials/Tutorials.xml`、`Map` 新档构造、`LevelGenerationParams.GetRandom`、`ToolBox.SelectWeightedRandom`、`PrefabCollection` | 角色教程显式指定 `coldcavernstutorial`，启用教程的单人战役替换起始哨站类型。普通寒冷深穴池中过滤 PvP、站点和跨群系预设，基础难度 ≤5、进阶 ≥5、迷宫 ≥8，权重 100／100／25，边界含等号。教程权重为零，源码以 prefab 哈希排序并使用同步 MT 抽签。若跨入欧罗巴山脊，先选该群系的跨区预设 `coldcavernstransition`。该分支在普通难度筛选前执行，XML 的 13 门槛没有在该分支重新判断。 |
| 种子、往返和读档 | `LevelData` 的地点及连线构造和 `Save`、`Map.Save`、`Map.Load`、`Map.MoveToNextLocation`、`CampaignMode.StartTransition` | 地点种子拼接名称 ID 和地点索引，连线种子拼接两个地点种子，顺序取该边保存的端点顺序。原作还按海图连线长度插值关卡宽度。海图存档保存节点、边、群系、已通过和锁定标记，航段保存种子、预设、尺寸、难度和设施状态。反向出航取同一条 `LevelData`，标记镜像。 |

官方 Wiki 用于交叉核对地图、海图入口和颜色。群系文章把重叠边界写成严格不等式的地方，以本机 XML 和 `GetRandom` 的包容比较为准。 [战役](https://www.barotraumagame.com/wiki/Campaign#Map) · [群系](https://www.barotraumagame.com/wiki/Biomes) · [战役设置](https://www.barotraumagame.com/wiki/Campaign_Settings)

## 调用链及差异

| 原作行为 | 源码或数据依据 | 模组实际调用点 | 本次改动 | 验收方式 |
| --- | --- | --- | --- | --- |
| 创建界面把地图种子字符串传给新战役，地图在第一轮前生成 | 单人 `SinglePlayerCampaignSetupUI.StartNewGame → MainMenuScreen.StartGame → GameSession → SinglePlayerCampaign → Map`。多人由 `MultiPlayerCampaignSetupUI.StartNewGame → MultiPlayerCampaign` 的服务端创建流程，经 `GameSession` 调用 `MultiPlayerCampaign.StartNew → Map`。输入串由 `ToolBox.StringToInt` 散列并初始化 `Rand` | `CampaignEvents.login → CampaignState.initializeMap → GeneratedCampaignMap.generate`。Minecraft 世界保存数值种子，首次真实玩家登录时取十进制串。正常玩家入口当前使用中敌意 | 按世界种子生成六带。首登确定所有边的静态数据，后续读取现有快照。低／中／高／极高敌意公式用于同版数据对照，暂无战役敌意选择界面 | 同设置同种子完整 NBT 比较，换种子重测 |
| 合并 Voronoi 端点、选择跨带关口，最后整理终局群系 | `Map.Generate → AssignBiomes → MapLocationTypeGenerator → CreateEndLocation`。两端 X 各自决定地带，普通跨区边的群系取右端；原作会为部分右端关口补向右的连接。最后一带另选终局地点，去掉普通连接，仅保留从前一带到第一个终局地点的航段 | `CampaignMapGeometry → GeneratedCampaignMap → CampaignStatePacket → CampaignMapScreen`。本批开始时仅保留寒冷深穴、两条关口和关口右端节点 | 保存完整海图，沿全图滚动可见边界。普通跨区关口保留原始锁定标志，终局可保留一个通过特殊转场进入的地点 | 对比原作存档的节点坐标、连接和锁边。海图探索仍受迷雾限制 |
| 建图时确定边的难度、种子、预设和宽度；教程单独指定 | `Map.CalculateDifficultyForMapPosition`、`Map` 构造器、`LevelData(Location/LocationConnection)`、`LevelGenerationParams.GetRandom`、`MathUtils.Round`，各群系 XML。第一次低／中敌意重建起始哨站的 LevelData，起点边的难度归零且重建其 LevelData。宽度向下取至 2000 的倍数 | `GeneratedCampaignMap.generate → CampaignPassage.difficulty/profile → LevelParams.connectionWidth`；旧固定图由 `CampaignLevels.Connection.level → LevelSelector.connectionType` 管理 | 普通边按所属群系抽取预设与插值宽度，关口走跨区预设。新图首航按普通难度规则，旧图仍保留 0→1 教程关。已保存边的宽度和值保持原样 | 普通路线验证低门槛排除迷宫、固定种子可选迷宫，服务端检查实际加载值 |
| 出航使用已选连线，当前端点决定镜像；存档恢复优先读已存值 | `Map.SelectLocation` 校验锁边 → `CampaignMode.GetAvailableTransition` 取 `SelectedConnection.LevelData` → `LoadNewLevel` 计算镜像 → `SinglePlayerCampaign.DoLevelTransition` 或多人 `GameServer.StartGame` 取 `NextLevel/MirrorLevel` → `GameSession.StartRound → Level.Generate`。保存走 `GameSession.Save → Map.Save → LevelData.Save`，读档从 `SaveUtil.LoadGame → GameSession → Map.Load` 重建已保存的边与 `LevelData` | 船内导航终端 `NavigationTerminalBlock.use → SonarScreen`，海图 `CampaignMapScreen → CampaignActionPacket → CampaignManager.startTravel`。服务端重新验证当前站、锁边、任务与船况，并通过 `CampaignLevels.Connection.level` 与 `DeepSeaChunkGenerator` 使用同一份边数据 | 原作的 Seed、Difficulty、Size、GenerationParams 在往返和读档复用，重新从种子生成该轮实体和几何并按方向镜像。模组从地图快照读原始字符串，散列给区块生成器；`RoundState` 写入端点、实例坐标、数值种子、难度、类型和航段模板。重启时先发布地图，再由 `CampaignManager.restoreRoute` 恢复，从另一端出发时交换泊位并设置方向，已生成的三维区块继续使用 | 比对两端、种子、类型、宽度、难度和通过标记，再从正常入口验收各方向与重登 |

前四道普通跨区关口的生成属于本批。海图保存后续群系的预设 ID 与尺寸，三维航段加载目前覆盖寒冷深穴。无对应地形的边不能出航。边境官员、关口放行和终局转场属于后续批次。原作角色教程入口仍待接入。两项已批准的机器改编不参与这里的海图规则。

固定图按历史顺序使用 17 个负 X 槽位，旧档没有生成图快照时继续走固定图。已保存的前一版生成图也从自身序列取槽位与参数，不按新算法重建。协议 57 随战役状态下发地图。联机双方使用同一版模组。

## 正常玩法验收路线

1. 启用 VS2，新建 Minecraft 世界，种子填 **20261130**。起始站相邻 **#34、#49、#84、#94**。通过船内导航终端打开海图，选采矿哨站 **#49**。F3 调试开启时可核对基础预设与难度 **0.0%**。驶到 #49 并靠泊，重新打开海图、清除高亮后核对已通过颜色。原入口返港不会把边标为已通过。
2. 走 **#49 → #37 → #38**。**#49 ↔ #37** 难度 **7.3032126%**，进阶预设，迷宫门槛为 8。#37 是无人航路点，在出口用导航终端结束该段。接下来 **#37 ↔ #38** 难度 **11.187567%**，迷宫预设，宽度 **124000**，边种子为 `LocationName.generic.8127locationname.uusi-turcu28`。
3. 从 #37 出航后保存退出，再进入，核对船仍在该航段并驶到 #38。由 #38 选 #37，核对两端互换、同一地形与侧道、同一条通过记录。正反两次的服务端日志写出原航段 ID、散列后的种子、难度和泊位。已实测首航边 `#0→#49` 在途重登，其散列种子为 `-57007612`，泊位坐标分别为 `(-401408, 0)` 与 `(-401408, -528)`（X/Z）。
4. 回归档使用现有 13 节点、17 条边的旧档副本。新建回归档可用 `-Dbarotrauma.legacyCampaignFixture=true`，按 [首航回归](FIRST_VOYAGE.md) 操作。

## 分层结果

| 验收 | 源码及原作实证 | 自动测试 | 模组实机 |
| --- | --- | --- | --- |
| ① 同种子、同设置及换种子 | 原作客户端生成低敌意 `vOpqNbWj`。逐项对照 126 个地点的整数坐标、名称 ID 与类型；196 条边的两端、锁、种子、预设、宽度和难度均匹配，难度容差 0.0001。属于同版单样本实证 | 两次从头生成 `vOpqNbWj` NBT 相同；更换 `a` 的边表不同。早期 5 组固定种子的原作候选图 oracle 仍有效 | 普通生存设置下从客户端新建两次 `20261130`，地图 NBT 完全相同（131 节点、203 边，起点相邻 #34、#49、#84、#94）。换 `20261131` 得 136 节点、210 边，起点相邻 #37、#100 |
| ② 迷宫门槛与加载 | 含边界比较，迷宫下限 8，权重 25 | JUnit 验证阈值和可达路径。Forge 验证低难度预设、迷宫侧道及主航道方块 | 尚未从驾驶台开到目标迷宫 |
| ③ 正向、反向、重登 | 原作读双方共用的 LevelData，反向设置镜像；已通过为无向边状态 | 验证 NBT、网络往返、正反端点复用，原首航的返程与保存状态回归通过 | 客户端加载固定图旧档副本，恢复 `0→1` 航次及艇内位置。新图 `#0→#49` 航中保存并重登，玩家和船恢复在同一段，两端和航段参数一致。迷宫往返和重登待验收 |
| ④ 新起始站首航 | 走正常地图的服务端校验与加载 | Forge 实际生成新起始线两端泊位，固定图首航回归通过 | 修正转场后，通过正常海图成功载入 `#0→#49` 基础航段，玩家可留在艇内。诱发转场期间 VS2 重复应用位移和迟到碰撞后，复用原靠泊的客户端解除随船协定，在相同航次内短时复核登艇。驾驶台出航入口和到站靠泊待实机 |

JUnit 522 项通过。Forge 24/32 通过，生成海图和首航相关测试全通过。剩余 8 项锤头煞失败与独立原始 HEAD 基线相同。当前源码还没有逐种子穷尽原作全部地点分配和关口边缘情况。
