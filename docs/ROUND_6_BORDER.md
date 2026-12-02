# 第 6 轮　寒冷深穴边境放行

2026-12-02 开工基线为 **1.15.33.2+9a0a459131613b4285fe9f2ea829a4311826bd7e**，Steam public build **26920098**。本机 EXE 与 Steam manifest 相符。行为依据为同版安装的 `Content/ContentPackages/Vanilla.xml` 注册内容及 `Barotrauma.dll`、`DedicatedServer.dll` 反编译。[公开分支](https://steamdb.info/app/602960/depots/#branches) · [官方版本历史](https://www.barotraumagame.com/wiki/Version_History#1.15.33.2)

## 开工对照

| 原作行为 | 文件与符号 | 模组当前调用点 | 本轮差异 | 验收方法 |
| --- | --- | --- | --- | --- |
| 六带，每带关口配置 2/2/2/2/2/1。跨带候选经洗牌，要求浅侧能向左、深侧能向右，两条关口不共享端点；普通非候选跨带边删除。浅侧为关口站，按候选次序分配联盟、分离派。60/40 是普通站权重。 | `MapGenerationParameters.xml`、`locationTypes.xml`、`factions.xml`、`Map.Generate/AssignBiomes` | `GeneratedCampaignMap.generate/selectGates` | 已有生成与存档。核对候选顺序及保存归属。 | 按固定种子检查两条边、浅端及派系。 |
| 航线随探索揭露，锁图标显示关口派系、所需与当前声望；选择锁线时提示需站官许可。 | `Map.DrawConnection/SelectLocation`、简中 `lockedpathtooltip*` | `CampaignStatePacket → CampaignChart → CampaignMapScreen`、`CampaignManager.startTravel` | 现有静态锁与通用提示，缺动态写回和声望提示。 | 悬停两派锁标，尝试选线和旧图出航。 |
| 边境站触发对应事件，站内 `unlockpath` 点生成守卫。联盟 `watchman` 检查联盟、分离派 `watchmanseparatist` 检查分离派，两边都为 `gte 20` 或 2,000。对话交给交互者，银行支付。通用事件 30 属于回退脚本。 | `MainStoryEvents.xml`、`OutpostNpcs.xml`、简中 `unlockpath*`、`EventManager`、`EventPrefab.GetUnlockPathEvent`、`ConversationAction`、`CheckReputationAction`、`CheckMoneyAction`、`MoneyAction` | `MissionNpc.ensureStations → NpcEntity.mobInteract → NpcTalkPacket` | 无独立守卫和对话分支。 | 临界、付费、不足、拒付、多人重试。 |
| `UnlockPathAction` 清当前站所有相邻锁边。普通生成的各关口端点独立，所以正常只清这一条边。锁是无向边状态，反航复用，保存后重载。 | `UnlockPathAction.Update`、`Map.Save/Load` | `CampaignState`、`GeneratedCampaignMap` | 尚无放行写入口。 | 两边独立，重登、双客户端、反向查询同边。 |
| 边境站自身仍是冷区 Outpost。跨界边归右端 `europanridge`，加载 `LocationConnection` 的 `coldcavernstransition`，种子为原边保存顺序两地点种子拼接。到达深侧后下一条普通山脊边另有预设。反向仍使用原边数据并镜像。 | `Map.AssignBiomes`、`LevelData` 两构造器、`EuropanRidge.xml`、`CampaignMode.GetAvailableTransition/LoadNewLevel` | `CampaignPassage.profile → CampaignLevels.Connection.level → CampaignManager.startTravel` | 已有跨界预设名，缺该预设的实际地形与出航能力。 | 记录实际运行预设、种子、群系、船和乘员落点，重新操舵。 |


## 同版执行细节

- `Vanilla.xml` 注册地图参数、主线事件、两派数据、关卡预设和简中语言包。联盟简中工具提示使用「超过」，但 `CheckReputationAction → CheckDataAction` 的 XML 比较是 `gte 20`，20 恰好达标。通用事件的中文文本还保留 5,000 字样，通用脚本的扣款实际为 2,000。本轮两个已知派系都命中各自的寒冷深穴事件。
- `EventManager` 从关口站的向右锁边触发选好的事件。多人 `ConversationAction` 绑定交互者，服务端 `EventManager.ServerRead` 接受已打开对话的目标客户端的一次选择，无管理钱包的权限门槛。两种事件的货币动作均无 `TargetTag`。专服 `CheckMoneyAction` 查 Bank，`MoneyAction` 对 Bank 扣款。个人钱包余额不能补银行差额。
- 开放范围按当前站的相邻锁边处理。保存序列化原边的 `locked`；反向使用同一个边索引与预设。原作存档的 `currentlocationconnection` 恢复分支也明确清该连接的锁。
- 原作从泊位离站取 `SelectedConnection.LevelData`。`Map.AssignBiomes` 按海图更右端给边归群系。`EuropanRidge.xml` 的 `coldcavernstransition` 允许 `europanridge` 且 `TransitionFromPreviousBiome=True`，难度门槛 13，关口跨界边为 15%。存档地点种子按名称 ID 加地图位置索引拼接，边种子按保存端点顺序拼接，返程不重抽。靠达对岸站、从对岸再选普通山脊边属于后续转场。

## 实现与证据

| 入口 | 实现 |
| --- | --- |
| 站点、对话 | `MissionNpc.ensureStations → NpcEntity.mobInteract → CampaignBorder`。两个派系分别显示对应对话，复用现有站员实体和站内布置。右键即检查达标，未达标可支付、婉拒或重新发起。文字为适合模组对话框的本地化短句。站官对话允许两人同时收到报价，各自只能提交自己取得的报价。两笔确认在服务器主线程依次处理。 |
| 事务、读档 | `CampaignState.requestPassage → GeneratedCampaignMap.unlockAt → CampaignManager.saveCampaign/syncAll`。银行余额和海图放在同一份战役 SavedData。先构建改动后的海图，再一起换状态，保存后推送。后来的确认读取已开放状态。 |
| 拦截和转场 | `CampaignMapScreen` 悬停与选线使用同步的锁定状态。正常出航和延迟装配后重试走 `CampaignManager.startTravel` 的服务端校验。当前节点在转场提交前仍是冷区关口，`RoundState` 在航中保存出发端、目的端、预设、数值种子和实例坐标。 |
| 关卡 | `CampaignLevels.regionConnection/Connection.level → LevelParams.coldCavernsTransition → TerrainTemplate.forRoute`。在锁闭时，地理查询已使用本航段参数，出航仍需服务端放行。两端泊位和航道仍走现有三维生成及 VS2 转场，设备与货物走原有船体迁移。 |

## A　边境机制是否通过

**状态：单人快捷到站后的付款与实际跨界加载通过。** 协议 **67**。完整边境验收还差单人反例、重复确认、付款后重登、恢复操舵核对及双客户端。

含按存档识别关口的交付 JAR SHA-256 为 `29a544f164492e99d0d7589c1b31d078e518f74ee4b276c45c66f320f63f1c62`。[最新离线构建](../build/round6-shortcut-auto-build.log) · [增加直达指令前的 Forge 与 JUnit 日志](../build/round6-final-verification.log)

| 证据类别 | 结果 |
| --- | --- |
| 同版源码与数据 | 联盟及分离派各 20 或 2,000，银行扣款，浅侧站官开放本地相邻锁边，跨界即山脊航段。 |
| 自动 | JUnit **540/540**。新增用例覆盖 20 恰好达标、19/1,999 失败、19/2,000 成功、第二次确认无重复扣款、NBT 重载、两边独立与反向查询。Forge GameTest **26/34**。新增关卡用例验证锁定期间的实地区块已使用跨界预设、浅端泊位存在和主航道中心为空，原有首航/靠泊、货运和无人出口回归通过。8 项锤头煞失败与第 5 轮同名。 |
| 本轮单人实机 | #80 快捷到站后向官员支付，银行 3,500 → 1,500，从客户端正常出航到 #102，加载欧罗巴山脊。存档落盘确认只开 #80↔#102。测试付款前切创造模式。见下方实机流水。 |
| 本轮双客户端实机 | 待执行同时确认或保留旧海图，核对双方日志、余额和实际出航。 |
| 专服快捷回归 | 种子 20261130，在隔离服用测试角色触发与 `jump 20` 相同的服务端入口。实际儒艮号落在 #20 泊位，银行 3,500、两条边均封锁、无通过记录。服务端拒绝未授权出航。测试探针调用正常放行事务后，银行为 1,500，另一边仍锁，启动 #20→#21 时实际载入 `coldcavernstransition`，数值种子 −1856553381。该隔离回归使用服务端探针。真人日志见下节，#66 快捷到站仍待实测。[隔离服日志](../build/round6-shortcut-smoke.log) |

### 2026-12-02 实机流水

客户端日志同时包含单人内置服务端记录。本轮使用开发客户端，存档为「新的世界 (42)」，实际种子 `-8083278555215794466`。以下时间为上海时间。[日志摘录](../build/round6-human-20261202-1933.log)

| 时间 | 操作与观测 |
| --- | --- |
| 19:28:55 | 快捷入口把实际潜艇转至联盟矿站 #80，银行 3,500。此前保留的边境前读数显示 #80↔#102 与 #27↔#47 都封锁。 |
| 19:32:36–42 | 玩家切创造模式，正常与边境官员交互。服务端记录联盟声望 5，`OFFER` 未扣款，接着一次 `PAID` 扣 2,000，客户端收到对应两段对话。 |
| 19:32:57–19:33:00 | 客户端提交 #80→#102 的正常下潜请求，带零份普通合同。VS2 装回 89 格设备 NBT，并随船搬运 3 件散货。服务端实际加载 `europanridge / LocationConnection / coldcavernstransition`，难度 15，宽 142000，边种子 `LocationName.alien.1578LocationName.city.18104`，数值种子 **317705267**。船的初始落点为 `(-634879.5, -80, -1297.5)`，玩家为 `(-634894.18, -83.10, -1301.63)`。客户端同步 `DIVING` 与银行 1,500。 |
| 19:33:02–08 | 服务端认领玩家为 13 号物理船舱内乘员，客户端结束浸没。退出后只读存档确认 `DIVING`、同一航段、银行 1,500、#80↔#102 开放、#27↔#47 保持锁定，且玩家位于深海航段。未见退出后重新登录或实际驾驶台给舵的证据。 |

装配时出现两条「与未加载船体碰撞时移动」警告。之后船坞 NBT、实际位移、舱内乘员认领和存档均有成功记录。本次覆盖到场景加载和重新登艇。正常驾驶操作、实际货柜内容和设备功能仍待实机检查。此趟没有合同结算、声望 20 分支、余额不足分支、重复付款、反航或第二位玩家。

### 玩家验收步骤

使用 [协议 67 构建](../build/libs/barotrauma-0.1.0.jar)，两端同包，配 Forge 1.20.1 47.4.0、VS2 2.4.11、GeckoLib 4.8.4。推荐从种子 **20261130** 按[整章步骤](COLD_CAVERNS_CHAPTER_ACCEPTANCE.md)到边境。在尚未向官员办通行前正常保存，复制存档供以下各分支使用。快捷分支可在副本启用作弊或授予测试员 OP。

只测边境时可开一个独立生存测试档并启用作弊。等起始站与儒艮号加载后，在首次出航前执行 `/barotrauma campaign verify border jump coalition`。测分离派时把最后一词改成 `separatists`。指令从当前存档查找待放行关口，末尾留空时取第一个待放行关口。收到抵达提示后从艇内上站，或执行 `/barotrauma campaign verify npc border` 到官员旁边。可用 `/barotrauma campaign verify border` 查出航目的地，然后保存未放行副本。

本机「新的世界 (42)」的客户端日志记录旧固定编号指令被拒绝。只读核对其实际种子 `-8083278555215794466`，联盟 #80→#102、分离派 #27→#47，均锁闭。该存档可直接用旧指令 `/barotrauma campaign verify border jump 80`，或在更新后用派系名称。实际直达和跨界操作见上方实机流水。

1. **确认封锁。** 在联盟 #20 或分离派 #66 停泊，运行 `/barotrauma campaign verify border`。应该看到 #20↔#21、#66↔#86 均封锁。回潜艇右键导航终端，点「离港」。悬停随后点击跨界节点，核对锁标上的所属派系、门槛 20、当前声望和许可提示。此时选不中跨界目的地。
2. **成功，付费。** 在同一副本保持该派系声望低于 20、银行至少 2,000。退出海图，进站右键「边境官员」，点「支付 2,000 马克」。预期官员确认通行，银行正好减少 2,000，两个派系声望不变，只有当前关口打开。再次找官员，不应再看到可支付按钮。正常保存退出并进同一存档，再查锁和余额。
3. **正常出航。** 回同一艘船，确保驾驶台有电、在线船员就绪。用「离港」海图点 #21 或 #86，确认出航。先看全员回到艇内、货柜及设备正常，再右键导航终端，轻推或设一个近距离净空目标，确认实际船位变化。运行 `verify border` 对照 `DIVING`、玩家实地关卡、艇与成员坐标。应显示 `europanridge / coldcavernstransition`。联盟边数值种子 **−1856553381**，分离派边 **−306707921**。两边都是难度 15%、宽度 140000 原作单位。此处结束验收。
4. **反例。** 还原边境前副本，设所属派系为 19，且银行为 1,999。右键同一官员，点付款。应显示银行不足、余额和声望保持原样、两条边仍锁，海图仍无法选择该线。任选一次点「婉拒」，核对也不改变余额或锁。若要直接测服务器拦截，OP 输入 `/barotrauma campaign travel 21` 或 `/barotrauma campaign travel 86`，预期提示通行须经许可，阶段仍为 `AT_NODE`。
5. **声望临界。** 再还原一个同源副本，设所属派系为 20，银行仍可低于 2,000。右键官员，应获免费许可。余额及声望保持，另一条边仍锁。优先在另一派关口复验相同边界。
6. **双客户端。** 用同构建进同一份未放行的边境副本。建议包含一名普通权限玩家。两人可各与官员交互，在双方收到付费报价后同时确认。也可由一人在已打开的离港海图等待，另一人付款。预期只扣一次，双方同步当前边已开放，另一边独立。让两人上艇，通过正常驾驶台出航并记录双方落点。如果同时确认后有人只收到「没有待批准的航线」，与一次扣款相符。两名客户端都保存日志，重登前后各记一组读数。

### 快捷指令与日志

| 指令 | 跳过的操作 |
| --- | --- |
| `/barotrauma campaign verify border jump coalition` 或 `/barotrauma campaign verify border jump separatists` | 从未出航的测试档将实际潜艇与在线船员移到所选派系的边境站，跳过前置合同、逐航段航行和靠泊。仍需对话、取得许可、从驾驶台跨界。可用实际节点号替代派系名。 |
| `/barotrauma campaign verify border`、`/barotrauma campaign verify` | 只读。不改变战役，可记入整章航程。 |
| `/barotrauma campaign verify border reputation 19` 或 `/barotrauma campaign verify border reputation 20` | 跳过声望累积；只设置当前仍封锁关口所属派系。 |
| `/barotrauma campaign credits <差额>` | 跳过赚钱或消费。差额为目标余额减当前余额，例如 3,500 调至 1,999 输入 `-1501`。 |
| `/barotrauma campaign verify npc border`、`/barotrauma campaign verify npc mission`、`/barotrauma campaign verify helm` | 跳过找路和步行。仍须自己右键并操作。 |
| `/barotrauma campaign verify approach` | 跳过驶到目的站的距离，直接靠泊结算，仅适用于有泊位目的站。无人出口仍用驾驶台「驶出」。 |
| `/barotrauma campaign travel <节点编号>` | 跳过驾驶台和海图，直接走服务端出航校验。可用于锁边反例；正常成功流程应从驾驶台发起。 |

保存客户端 `logs/latest.log`，专服另存 `logs/latest.log`。单人或局域网房主的客户端日志同时包含内置服务端。多次重启前先各复制一份，避免新运行覆盖。保留 [border]、[campaign] 和合同结算行，以及 `verify border` 的前后读数。用一次实际操舵的前后坐标或短录像补充控制权证据。完成后按实测、自动检查和待验证更新本节，日志中没有的画面观察单列。
