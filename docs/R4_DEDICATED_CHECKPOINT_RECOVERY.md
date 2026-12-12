# R4 专服团灭、战役大厅与检查点恢复

**本轮玩家操作：在专服团灭结算发起检查点恢复，重连后和队友接着玩原来的战役。** 下文记录技术复测。

[R4 玩家在失败大厅看见什么、由谁发起恢复](PLAYER_INTERACTION_PLAN.md#s-restore)

**R4 恢复功能技术验证通过。** 专服可从团灭结算发起整档恢复，重启后两名船员重新加入并恢复角色控制。正常停服续航、坏档／缺档保全、越权拒绝、重复请求、单人和局域网恢复已分别复测。

开工基线为主线 `011a778`。原作依据为本机正式版 **1.15.34.1+1db88e75e2b0a8a86d7234d05b1cf93a810b7aa1**、Steam public build **27058199**，使用同版 `Barotrauma.dll`、`DedicatedServer.dll` 和简中本地化。原作部分为源码及配置核对。 [Steam 正式分支](https://steamdb.info/app/602960/depots/#branches)

## 开工核对

| 玩家流程 | 同版《潜渊症》 | 模组开工状态 | R4 范围 |
| --- | --- | --- | --- |
| 死亡、观战和判定幸存者 | `RespawnManager` 管重生及角色替换。专服 `GameServer.Update` 按在线角色、失能和重生资格判定。无后续重生或特定失能情形等待 120 秒，其余分支按配置及状态采用其他时限。 | `CampaignEvents` 记录死亡并保留到 Minecraft 重生克隆，`CampaignSpectating` 将克隆玩家设为旁观。单人约 5 秒，多人约 120 秒。 | 保留现有计时及重生规则。大厅等待者不计作已进入战役的船员。 |
| 团灭与结算 | 单人 `SinglePlayerCampaign.GameOver` 展示结算。联机 `GameServer.EndGame` 向客户端发轮次结果，清除本轮角色同步，回多人大厅。成功的转场才走载人保存分支。 | `CampaignSpectating.endRound` 把航次置为 `FAILED` 并保存。各环境都有船员结算。 | 专服显示失败航次、船员与下一步。正常靠泊走原有结算流程。 |
| 请求续局 | 单人 `EnableRoundSummaryGameOverState` 的「加载游戏」调用 `GameSession.LoadPreviousSave`。联机 `GameServer` 在大厅允许经 `ManageCampaign` 或 `ManageMap` 从当前战役存档继续；选择另一存档的设置包检查 `ManageRound`。`AllowedToManageCampaign` 包含房主、战役管理权限及部分回退情形。 | `CampaignSpectating.send` 仅对内置服拥有者下发加载资格。单人和 LAN 的 `CrewSpectatorScreen` 在客户端执行准备、关服、替换与加载；LAN 复用原端口重新开放。 | 专服每次登录先显示本服战役大厅。由 4 级 OP 或本地服务端控制台发起失败航次恢复，普通船员查看状态。 |
| 释放锁、加载、重新上船 | 联机 `MultiPlayerCampaign.LoadCampaign` 在现有进程内经 `SaveUtil.LoadGame` 读取独立战役文件。 | `CampaignCheckpoint` 管整份 Minecraft 世界。Forge `Main` 在启动事件之前取得存档锁并读世界元数据，`MinecraftServer.stopServer` 在停服保存及关维度之后释放锁。 | 恢复检查点需要重启专服。复用原启动器，恢复于再次取得世界锁前完成，重连回大厅，再加入或观战。 |
| 硬核、永久死亡及铁人 | 本版简中本地化的铁人规则写明禁用备份并永久限制已死亡玩家为观战者。 | Minecraft 硬核不捕获检查点。多人永久死亡限制本轮及换轮重生。铁人死亡登记存于世界回滚范围之外。 | 本轮确认的专服规则为硬核禁用恢复，铁人可恢复世界，原铁人阵亡记录继续限制玩家控制。 |

历史记录见 [首航与死亡](FIRST_VOYAGE.md)、[多人系统施工单](COOP_SYSTEM_CONSTRUCTION.md#施工单二r4专服团灭后的检查点恢复入口)与[站务回档账目](ROUND_3_STATIONS_SERVICES_MISSIONS.md)。

## 专服操作

1. 用项目原有 Forge 专服启动方式和原来的 `level-name`／端口开服。开发配置用 JDK 17 执行 `./gradlew runServer --offline`。客户端使用同一构建（协议 79）。连入后查看大厅的当前站、在途航线及在线船员，点「加入战役」恢复角色控制。铁人阵亡玩家的入口显示「进入观战」。
2. 全体船员失去行动能力并达到战役已有团灭时限后，大厅显示「航次失败 · 船员结算」。4 级 OP 可点「恢复检查点」并确认。服主也可在本地控制台输入 `barotrauma campaign restore-checkpoint`。失败检查只向玩家显示结果，详细原因见专服日志。
3. 恢复请求验证成功后，客户端收到重连提示，服务器按正常停服流程保存并退出。由服主或原有进程管理器用相同配置再次启动。启动时在开放连接之前恢复世界，玩家重连后点「加入战役」。
4. 文件位于世界同级的 `.barotrauma-checkpoints/<世界目录名称>/`。恢复后日志给出 `before-reload-<请求编号>` 的失败航次备份路径。若中断发生在移走旧世界之后、装入检查点之前，下一次启动先归还原世界。若世界和备份都无法读到，启动会保留恢复目录并在日志给出路径，避免创建空世界。

等待加入时，服务端保留玩家的原模式、位置与装备，并暂停其世界交互。团灭结算继续使用服务端船员状态。恢复事务校验世界身份、ZIP 条目尺寸与校验值、Minecraft 世界元数据和暂存文件摘要。检查点之外的 Forge 服务端配置及铁人死亡登记继续生效。 [大厅与授权](../src/main/java/com/opamb/barotrauma/campaign/CampaignLobby.java) · [死亡与入场](../src/main/java/com/opamb/barotrauma/campaign/CampaignSpectating.java) · [等待状态的输入限制](../src/main/java/com/opamb/barotrauma/mixin/CampaignSpectatorPacketsMixin.java) · [恢复事务](../src/main/java/com/opamb/barotrauma/campaign/DedicatedCheckpointRestore.java) · [专服开档调用点](../src/main/java/com/opamb/barotrauma/mixin/DedicatedCampaignLoadMixin.java)

## 双客户端实机

Forge 1.20.1／47.4.0、VS2 2.4.11，专服端口 25594。使用儒艮生存副本，地图种子 `-1963494384140836300`，航线约库尔 #0 → 维萨斯居住哨站 #70。甲为 4 级 OP，乙为普通船员；两端协议均为 79。测试工具固定检查点时的数据、摆放船员、调整物资和设备，并通过服务端 `kill` 触发正常死亡链。客户端操作走正常大厅、海图、声呐和结算界面，未使用操作系统键鼠输入。团灭按实时时限发生。定位名称与大厅等待时的额外原版重生拦截完成后，重新启动双端复测缺档、越权、有效恢复及取得控制。

| 场景 | 玩家画面与操作 | 服务端结果 |
| --- | --- | --- |
| 正常专服登录及停服续航 | 两端先进入大厅，再点「加入战役」。甲用声呐打开离港海图，为 #70 勾选化学品运输 #1 并出航。普通停服后两端从大厅重进同一航程。 | 前后均为 `DIVING`、船 ID 66、航次 `9617a408-6773-4236-8cae-c828b74c1a2d`，账面 3377、联盟声望 4、合同 8 箱。 |
| 甲阵亡，乙继续 | 甲进入死亡提示与观战，乙从原驾驶台正常操作前进。 | 仍处 `DIVING`。乙推动船从 X=-708607.500 到 X=-708604.624，速度 1.302 米／秒；甲保持观战。 |
| 两人阵亡 | 两端选择等待，约 120 秒后显示「航次失败 · 船员结算」，名单各有两名阵亡。 | 轮次置为 `FAILED` 后保存，无目的港奖励。乙的恢复请求被服务端拒绝。 |
| 检查点损坏 | 甲从大厅确认恢复，两端看到失败提示，仍可留在结算。 | 故意替换为无有效 ZIP 结构的副本，验证拒绝。服务端保持运行，失败航次的船、账本、合同保留。 |
| 检查点缺失 | 移开已损坏副本后正常启动，两端仍能连接原世界并在大厅看到缺档原因。 | 原世界以 `FAILED` 正常启动，船 ID 66、账面 3377、声望 4。控制台请求显示缺少检查点。 |
| 有效检查点与重复操作 | 放回有效归档。甲点确认，测试端在同一刻连发两次相同请求；两人收到重启提示并断开。 | 后两次请求均回复已有恢复请求。只记录一次恢复与关服，下次启动安装一次，恢复请求已消费，`before-reload-…` 保留失败世界。 |
| 双端恢复角色控制 | 两端重连先见已恢复提示，点「加入战役」后从检查点原位走动。 | 重新加载 `AT_NODE` #0，两人以原 UUID、生存状态回到原位；前移后两端 Z 坐标均由 -6.500 变为 -4.993。 |

证据见[离港与普通停服](../build/r4/server-before-restart.log)、[死亡及损坏检查点](../build/r4/server-wipe.log)、[缺档启动和成功请求](../build/r4/server-missing-and-queue.log)、[载入与角色控制](../build/r4/server.log)，以及[甲结算](../build/r4/a/screenshots/16-ready-a.png)、[乙结算](../build/r4/b/screenshots/16-ready-b.png)、[甲恢复大厅](../build/r4/a/screenshots/18-restored-lobby-a.png)、[乙恢复控制](../build/r4/b/screenshots/19-restored-control-b.png)。

### 检查点前后数据

| 项目 | 检查点 | 失败航次／备份 | 恢复后的实际读数 |
| --- | --- | --- | --- |
| 船和航程 | #0 泊位的儒艮，布局 2 | 实船 ID 66，目的地 #70，失败结算 | #0 的原儒艮泊位，没有在途船记录，布局 2 |
| 船员、位置 | 甲 (-1.5, -76, -6.5)，乙 (1.5, -76, -6.5)，均为生存 | 同一 UUID，死后观战，落点在航段 | 同一 UUID，原位与 20 点生命恢复，均可实际移动 |
| 随身物资 | 甲具名绷带 3、乙具名扳手 1 | 甲出航后减去一份绷带，两名玩家死后背包皆为空 | 原槽位、原名称和原数量，甲 3、乙 1 |
| 设备 | 反应堆 84%，推进器 85%，一根燃料棒耗损 0 | 航段反应堆燃料棒耗损 12；启航期间测试维修了供电线上的接线盒 | 原泊位反应堆 84%，推进器 85%，一根燃料棒耗损 0，接线盒随世界回退 |
| 合同和货物 | 合同 #1 为报价，船上该合同货物 0 箱 | 合同 #1 已接，8 箱，未靠泊或结算 | 报价恢复，合同箱 0，无已领取的重复奖励 |
| 共享钱包和声望 | 3500 马克、联盟 7 | 途中测试扣 123 马克、减 3 声望；失败存档为 3377 马克、联盟 4 | 3500 马克、联盟 7，其余派系值与检查点一致 |

磁盘上的战役、船、合同、玩家与区域方块实体对照见 [NBT 读数](../build/r4/compare.log)。实时设备状态在服务器启动后继续正常模拟，例如反应堆温度会重新变化。

## 模式回归

- **硬核专服。** 用同一失败航次副本，保留有效检查点，把专服配置设为 `hardcore=true`。本地控制台发起恢复时收到硬核禁用提示，未生成待恢复请求。服务端正常停机，原航次与检查点均保留。 [硬核日志](../build/r4/hardcore.log)
- **铁人专服。** 两个实际生存客户端设置为 `PERMADEATH` 和 `ironman=true`，在 #0 阵亡。原死亡界面仅提供观战。进入结算后由本地控制台成功发起恢复。重连大厅显示「进入观战」，甲、乙点击后均保持 `SPECTATOR`，原角色控制仍被禁止。 [铁人团灭及控制台](../build/r4/ironman-wipe.log) · [铁人恢复后](../build/r4/iron-after.log) · [铁人大厅截图](../build/r4/b/screenshots/30-ironman-restored-lobby-b.png)
- **仅铁人观战者在线。** 最终构建再次启动恢复后的世界，只有已永久阵亡的乙进入观战。从服务端刻 26224 到 28708 共 2484 刻，超过 120 秒团灭判定窗口，战役仍为 #0 `AT_NODE`，可以等待有资格的玩家加入。 [最终构建观战记录](../build/r4/iron-keep-open.log)
- **单人。** 在独立儒艮生存副本通过服务端命令触发死亡。约 5 秒后点击原有结算的「加载游戏」，以生存状态回到检查点位置。最终构建再次从实际世界走动，Z 从 -7.236 到 -5.945。 [单人结算截图](../build/r4/a/screenshots/40-solo-final-summary.png) · [单人复测日志](../build/r4/solo-final.log)
- **局域网。** 房主以原有方式开放局域网，第二个生存客户端连接 25595。触发两人死亡并等待团灭，只有房主可从原结算点击「开始」。恢复后同一端口自动重开，队友重连，两端都从上次保存位置移动成功。测试入口为本机回环，测试夹具关掉 Mojang 在线身份验证，因为两个开发客户端没有在线会话。结算、关闭、加载、重新开放以及加入均使用实际客户端和内置服。 [主客机验收](../build/r4/lan-final.log) · [房主结算](../build/r4/a/screenshots/34-lan-summary-a.png) · [客机结算](../build/r4/b/screenshots/34-lan-summary-b.png) · [队友重连](../build/r4/b/screenshots/35-lan-guest-restored.png)

## 自动测试

JUnit 共 **588 项通过**。恢复新增 8 项覆盖一次性安装、重复排队与世界锁、损坏与缺失归档、ZIP 内的坏世界元数据、暂存校验、不同世界或硬核启动、替换中断后回到原世界，以及替换完成但尚未消费请求时的处理。另有 1 项区分本轮阵亡与恢复前的永久观战者，防止世界刚恢复又被判团灭。原有检查点测试继续覆盖单/LAN 共用的文件恢复与铁人死亡记录。 [恢复测试](../src/test/java/com/opamb/barotrauma/campaign/DedicatedCheckpointRestoreTest.java) · [团灭资格测试](../src/test/java/com/opamb/barotrauma/campaign/CampaignSpectatingTest.java) · [自动测试日志](../build/r4/test-final2-dev.log)

最终 `gradlew build --offline` 成功，构建包校验 SHA-256 为 `3406982caad336eac92b9ecca2fd6dc873e7a949f995895d7c62618ed0f9fb46`。实机探针未打包。 [最终构建日志](../build/r4/build-final.log) · [构建包](../build/libs/barotrauma-0.1.0.jar)

## 验收边界

- 实机使用生存副本、快捷准备存档与命令触发死亡。正常客户端入口覆盖登录、驾驶台、结算、恢复确认、断开和重连；未重复自然遇险后的完整航程。
- 世界锁和两次目录移动之间的中断使用文件系统自动测试。真实进程强杀及宿主断电留在 R5。GameTest 全套本轮未运行。
