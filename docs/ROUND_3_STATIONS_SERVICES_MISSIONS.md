# 第 3 轮　还原站点、服务与任务发布

**状态：阶段通过，待补正常航程、重登和联机验收。** 单人快捷流程已实测。剩余实机验收合为一趟双客户端正常航程，见[收尾步骤](ROUND_3_ACCEPTANCE.md#双客户端正常航程与重登)。

开工核对于 2026-12-01（上海时间）。本机 `Barotrauma.exe` 与 `Barotrauma.dll` 为 **1.15.33.2+9a0a459131613b4285fe9f2ea829a4311826bd7e**，Steam build **26920098**。正式版用[官方版本历史](https://www.barotraumagame.com/wiki/Version_History#1.15.33.2)和 [Steam 正式更新](https://store.steampowered.com/app/602960/)交叉核对。下表中的 C# 位置来自同版本安装二进制反编译，XML 来自同一安装。主工程在 `D:/ZCode work/default-workspace/barotrauma`，第 2 轮海图提交为 `dede3f9`。已批准的改编为信号并入机器、绑定电网、三维航道。边境放行归第 6 轮。

| 玩家步骤 | 原作规则和源码位置 | 模组当前入口 | 差异 | 正常玩法验收方法 |
| --- | --- | --- | --- | --- |
| 配置新战役、买起始艇 | `Data/campaignsettings.xml` 低/中/高资金为 6,000/8,500/10,000。单人 `SinglePlayerCampaignSetupUI` 从可用于战役且可负担的潜艇中选择。多人 `MultiPlayerCampaignSetupUI` 使用大厅所选潜艇。两种模式在 `GameSession.InstantiateGameMode` 新建后按潜艇的 `Price` 扣 Bank。单人调用 `TryDeduct`，多人调用 `Deduct` 后限制余额下限为 0。儒艮号 5,000、巴尔苏克号 3,999、Mule 6,000，见同版本各自 `.sub` 文件。 | `StarterSub.placeNewStarter` 放置儒艮模板，`CampaignState` 初始 2,500。 | 固定艇和余额。未见开局资金设置或购艇扣款。 | 新建单人及联机档，明确选中等资金和儒艮。核对进站余额和联机普通船员的钱包。 |
| 进入首站，读站名和归属 | `Map` 的开局生成过程从最左的友好站起步，起始派系选 `StartOutpost` 的派系。把相邻无人节点改为哨站并对未指定归属的友好邻站赋起始派系。单人开教程走 `tutorialoutpost` 分支，强制名称键 `location.TutorialOutpost`，英语资源为 Meltwater Outpost。其余开局查找 `ForceAsStartOutpost`，本机基础 `locationTypes.xml` 未找到启用该属性的站型。官方摘要对起始站的描述省略了教程条件，仍需对照实际生成验证。 | `GeneratedCampaignMap` 生成名称、站型、派系并由 `MapNode` 提供给海图。 | 当前起始节点和命名站有明确归属，其余友好站独立掷 60/40。起点相邻友好站归属和次要派系仍待补齐。 | 对比同种子两个客户端的首站名称、站型、派系。开关教程的原作表现分开记录。 |
| 在寒冷深穴的站里找服务 | `Content/Map/locationTypes.xml` 区域 1 随机权重为普通哨站 1.5、军事 0.6、矿站 0.6、无人 1.5。殖民地配置为 1 座、随机权重 0。研究站与废弃站的初始随机权重为 0，站型演化另走 `Map.ProgressLocationTypeChanges`。`OutpostGenerationParameters.xml` 定义 NPC 候选。普通商人对应站型，军站和殖民地另有军械商候选，矿站有矿工。通用站型可有站长、诊所医生、招募、升级、潜艇销售和工程/医疗商人。次要派系可带来小丑、画皮教及其商人。教程站预设列出教程商人、联盟站长、居民和安保。最终名单由 `OutpostGenerationParams.GetHumanPrefabs` 过滤派系与必需航点标签，再由 `OutpostGenerator.SpawnNPCs` 应用人口、死亡和补员规则。 | `MapNode.services` 固定列贸易、维修、任务。 `MissionNpc.ensureStations` 为可用的站点补站务、商人、医生，`StarterOutpost` 和 `HabitationOutpost` 提供布置。 | 服务名称、布局、现场 NPC 和商店品类各自取值。站型变化尚未可靠传到全部入口。 | 进普通哨站和军事站各走一遍，核对海图所列服务和实际 NPC。军械商须满足其生成条件。普通哨站无 `merchantarmory` 候选。 |
| 看声望并办理服务 | 本版 `Location.Reputation => Faction?.Reputation`。海图显示和医疗/机械费用读取地点接口，数据为该站统治派系的声望。商品报价走 `Location.StoreInfo.GetMerchantOrLocationFactionIdentifier`，专属商人优先取其自身派系。地点剧情与派系门槛应按各自脚本读取。 `Mission.GiveReward` 对 `location` 奖励访问起点声望，显式派系奖励访问指定派系，按配置处理对立派系。初值联盟 5、分离主义者 0、小丑 −5、画皮教 −5，见 `factions.xml`。 | `CampaignState.factionReputations` 保存派系值并同步至 `CampaignStatePacket`。`CampaignMapScreen` 按节点派系显示。 `StoreService` 与 `MedicalClinicService` 算价无声望入参。 | 任务可改变派系值，但商店和诊所报价等同中性声望。任务奖励查找仍依赖报价数字 ID。 | 结算一份带起点声望奖励的合同。重登前后核对同派系 B 站声望，并用相同物品、修正与折扣对比价格。 |
| 查看货架及采购 | `OutpostNpcs.xml` 区分商人身份、派系和商店 ID。 `ItemPrefab.CanBeBoughtFrom`、价格配置与 `Location.StoreInfo.CreateStock` 决定可买商品和库存。普通买价乘 `(100+修正)/100`、买入乘数、声望等，卖价以基础价的 30% 起算并用 `(100−修正)/100`。正声望按比例最多让买价降 10%、卖价升 10%，负声望走相反方向且最大影响 100%。最终截断并至少为 1。 `Location.UpdateStores` 每步补 1 到商品上限，恢复不足的商店余额、刷新价格修正。 `Map.ProgressWorld` 与 `Location.UpdateSpecials` 决定何时更新库存和特价。 | `StoreService.open/handle` → `StationStoreSavedData` 与统一 `StoreCatalog` → `StorePricing`。 | 一个站一份通用库存。当前买卖同方向使用修正并四舍五入，补货以初始库存加 5 为上限。 | 对比军事站和普通站实际货架。买一件已知商品，记页面单价、扣款、库存。推进一次世界步再检查。 |
| 收货和核账 | 单人可即时交付，联机由服务器设置或权限放行，见 `CampaignMode.AllowImmediateItemDelivery` 和多人服务端校验。立即交付与出航送艇分别走 `CargoManager`。多人有个人钱包和银行。 `MultiPlayerCampaign.TryDeductFunds` 普通权限用个人余额，有管理资金权限可用银行补足。 | `StoreService` 买入从共享战役钱包扣款，支持背包即时交付及按玩家 UUID 存待交付单，`CampaignManager.startTravel` 调用 `deliverPending`。 | 无个人钱包和原作联机交付权限。 | 中等资金、儒艮，初始银行 8,500−5,000＝3,500，联机新角色个人余额 0。采购前后核对银行/个人和收货，重登后检查待交付。 |
| 向 NPC 取得报价 | `EventSets.xml` 寒冷深穴难度 0–1 常规站的起始事件组列普通货运、怪物和主路采矿三个脚本，各有条件。基本组 1–5 为三个子组，进阶 5–15 为两个常规子组加一个派系组。教程另走 `CampaignTutorialEvents.xml`，含 `cargocampaignstart`。 `MissionEvents.xml` 的对话动作后触发 `MissionAction.Update`。站务对话、剧情、地点初始任务等均可贡献报价。 | `MissionNpc.talk` → `MissionSavedData.beginVisit/grantMissions`。 | 以每次访问统一发三条为上限。目录开放货运、部分采矿及已实现的其他规格，但尚须把选择逐项绑定原作事件入口及完整玩法依赖。 | 取得报价后记全站总数，重复和同一 NPC 对话，再与其他发布者交互，单独记每次新增。 |
| 在海图按航线看报价 | `Location.UnlockMissionByTag/InstantiateMission` 使用任务标签或标识符、允许的地点/连接类型、相邻路线上的重复类别与路线权重；无站点目的地时常规货运事件还有 `requiredDestinationTypes=anyoutpost`。 `GetMissionsInConnection` 等按目的地取已实例化任务，`AvailableAndVisibleMissions` 过滤 `ShowInMenus`。 | `MissionSavedData.offers` 写站点、模板数字 ID 和目的地。海图按目标筛选。 | 轮转绑定目的地，实例全局复用模板数字 ID。一个站接走可使另一个站的同模板报价消失。旧 ID 受目录排序影响。 | 记录同站每条航线的可见报价，验证 A→B 的货运不出现在 A→无人点，调换路线再切回时合同仍指向原目的地。 |
| 勾选、出航与交付 | `CampaignSettings` 默认上限 2，可设 1–10，天赋可增加；`CampaignMode.NumberOfSelectableMissionsAtLocation` 只计该目的地已选、可见且非副目标的任务。海图可见列表与这个限额独立。 `CampaignMode` 进入所选路线时携带合规任务。 `Map.ProgressWorld` 与 `Mission.ProgressWorld` 更新随机任务失效，常见 `ExpireAfter=3`；源码跳过当前回合地点以及本回合携带任务的失效推进。 | `CampaignMapScreen` → `CampaignActionPacket` → `CampaignManager.startTravel`，`MissionNpc` 与 `MissionSavedData.MAX_ACTIVE` 校验。到站走 `CampaignManager.settleMissions`。 | 现值固定 3，同一机制把玩家活跃任务和出航上限耦合。旧任务迁移需保存原起点、终点和模板身份。未选报价未见世界步到期。 | 默认设置下同路线有第三条可见合同时，验证前两条可勾，第三条不可勾。A→B 正常驾驶并在 B 交付，检查余额、结果、服务区别、重登与双方同步。 |

## 第 5 轮依赖登记

按原作起始及进阶事件组，优先复核怪物/群猎目标的生成与计数、派系护送乘客及死亡判定。带信标、巢穴、遗迹、深渊、沉船专件或尚缺矿脉的任务，在对应地图生成、目标物身份和结算链齐备后开放。具体模板的现有完成链须以代码和实机复核。边境放行归第 6 轮。

## 主工程已接入

- 新档用固定儒艮号和原作中等启动资金结算余款 3,500。旧档照常读取已存余额。首次登录优先进入站内干舱，站点相邻友好站沿用起始派系规则。
- 海图、NPC 生成与服务端交互按同一节点的站型判定。船员可在部分站型找到军械商。主商人和军械商按同版库存数据分开报价，购物车绑定打开它的 NPC。诊所和普通商人的价格读取站点统治派系声望，库存上限、补货、价格修正和随机报价过期推进使用战役世界步。
- 新报价使用独立实例 ID，存档中保留发出站、目的站和模板。历史 ID 保持原来含义。正常发布排除以黑匣子替代洞穴遗物的旧模板，以及当前事件入口无法对应的挥发性货运。主路采矿和常规货运只发布给符合当前站型规则的路线。普通合同默认可勾两份，旧存档容量仍兼容三份。
- 后续仍需补次要派系、人口与航点对所有 NPC 的筛选、专属商人和完整库存条件、特价与需求品、开局艇型与资金自选、多人个人钱包和交付权限、完整事件树及其刷新策略。边境放行归第 6 轮。

## 验证状态

- **源码核对** 已完成本节所列原作与模组路径对照。表格的「模组当前入口」描述开工时的实现。原作起始艇资金和单人、多人扣款按同版程序核对，典型开局 8,500 − 5,000 = 3,500。
- **自动测试** JDK 17 离线构建通过，JUnit 527 项通过。首次完整 Forge GameTest 有 10 项失败，日志所示为 8 项锤头煞用例、起始泊位无艇、旧站区标记不符。后两项在到达合同和采购断言前失败。用独立新测试世界重跑后，Forge GameTest 24/32 通过。首航采购、装货、靠泊结算及起始站设施用例均通过，余下 8 项为锤头煞用例，与第 2 轮记录一致。
- **实机** Forge 生存档「新的世界 (39)」从客户端创建。海图实查凯尔马里奥湾居住哨站、联盟声望 5、商店/诊所/任务发布、相邻线 0/2。退出后只读存档核对钱包 3,500，重登回到原站。该轮客户端随后在潜艇梯井死亡，后续构建修正了首次登录落点，最新版正常采购、整程靠泊、两种站型与双客户端仍待验收。
- **快捷对接回归** 用服务端 GameTest 从目标入口的正常对接距离外执行 `verify approach`。泊位受阻时保留航程和船体，移除障碍后直接到目的站。用例核对两名船员落点、采购品、8 箱货运交付和单次付款。
- **实机快捷验收（2026-12-01，「新的世界 (40)」）** 起站发出两份报价，分别绑定 #76 和 #121。恢复检查点后的成功航次走 #0 → #76，化学品运输 #257 交付 8/8 箱，到账 1,120，钱包为 4,620。联盟声望从 5 到 6，分离主义者从 0 到 −1。到站后重复执行对接被拒绝。空载走 #76 → #57 矿站，钱包与声望保持一致。`verify` 的矿站服务列表没有军械商，查找实际 NPC 也未发现。两次对接均保存检查点。日志中的成功提示曾显示 `#-1`，现改用结算前保存的目的节点。
- **76 马克差额已核清**。11:10 建立起站检查点，11:11 买氧气瓶扣 76，钱包从 3,500 到 3,424，11:12 离港时日志确认送船。11:36 读档前的 `before-reload` 存档仍保存 3,424，阶段为 `FAILED`。该目录由 `CampaignCheckpoint.installRestore` 替换世界时保留。随后客户端重进 #0 的 `AT_NODE`，到第二次离港之间没有新的采购记录。成功航次的账是 **3,500 + 1,120 = 4,620**。首次尝试的采购扣款和随船交付随恢复检查点一并回退。日志没有独立打印第二次离港前的钱包，3,500 由成功航次唯一一笔收入与到站余额反算。保存到 #57 的战役 NBT 和最新检查点也读到 4,620。
- [快捷验收步骤](ROUND_3_ACCEPTANCE.md)包含出生点、采购报价、选线、出航、结算、重登及双客户端的验收方法。快捷指令与构建在工作树，实机交由维护者按步骤操作。
