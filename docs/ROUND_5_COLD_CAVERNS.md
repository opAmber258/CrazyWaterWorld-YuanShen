# 第 5 轮　寒冷深穴任务池与自然遭遇

2026-12-01 开工基线为 **1.15.33.2，Steam 公开分支 build 26920098**。本机 `Barotrauma.exe` 的 ProductVersion 后缀为 `9a0a459131613b4285fe9f2ea829a4311826bd7e`。公告列出 1.15.30.0，行为依据为公开分支同 build 的本机 `Content/ContentPackages/Vanilla.xml` 注册数据和 `Barotrauma.dll`／`DedicatedServer.dll` 的 ILSpy 反编译。主工程第 3 轮在 `3f32d41`，第 4 轮在 `8888f5b`，文档更新至 `8717151`。边境放行归第 6 轮。[Steam 正式更新公告](https://store.steampowered.com/news/app/602960/view/719048701512778979) · [公开分支 build](https://steamdb.info/app/602960/depots/#branches)

## 任务表

普通站根组 `outpostevents` 接受 outpost、city、research、military、mine。`EventManager.StartRound → CreateEvents → ScriptedEvent → ConversationAction → MissionAction → Location.UnlockMissionByTag/InstantiateMission`。站点难度 0–1 发三条脚本，1–5 各从货运、讨伐、采矿取一条，5–15 在三类中等权抽两类，再独立抽派系护送。边界包含等号。基础组类内权重依次为货运 50/25/25、讨伐（群猎/普通）25/75、采矿 50/50。进阶组为 50/50/50、20/40/40（群猎/普通/进阶）、75/25（采矿 set1/set2）。派系先筛选，事件历史可把权重乘 0.1。以模板 commonness、可用路线、同类和重复限制走后续抽签，随机事件报价通常到期 3 世界步。任务的 1、2 星与站点难度是两个字段。

货运共同判据是到达出口，实例实际生成的货物中至少 98% 未移除、Condition 大于零且留在主艇或其连接艇。`CargoMission.LoadItemAsChild` 把箱体和递归生成的每件内件都加入交付列表。成功按预定总货值给付，结束移除任务物品。采矿以开局记录的同种本关附岩或自然资源及任务生成资源为候选，在玩家艇或船员持有时计入。旧航次或开局船内同种物品不计，成功按本次实际收集数交付给定比例并用 `MathF.Round` 取整。普通采矿路线为 Outpost→普通各站，City/Military/Research→Mine，Mine→AnyOutpost。以下「本地 +1/−1」指起站派系及其对立派系。

| 原作 ID | 取得方式、航线和条件 | 目标、奖励及副作用 | 模组开工现状 |
| --- | --- | --- | --- |
| `cargochemicals`、`cargomeditems` | 常规 `cargo`，有相邻 AnyOutpost；均 1 星、模板权重 100 | 化学箱 140×最多20、医疗箱 120×最多20；本地 +1/−1 | 可装箱结算；含占位内件，船内判定和全量物品清理待核 |
| `cargoconstructionminerals`、`cargosecurityminerals` | 同上；前者也是教程 `cargocampaignstart` 唯一候选 | 金属箱 200×25、100×25；本地 +1/−1 | 建材箱可装船，缺教程发布；原材料未开放 |
| `cargonitroglycerin` | 常规 `cargo`，相邻 AnyOutpost，1 星 | 炸药箱 350×10，本地 +1/−1；内件危险行为 | 未开放，缺目标品行为 |
| `cargoweaponscoalition`、`cargocompoundn` | 基础/进阶派系货运，对应联盟/分离主义者；AnyOutpost，1 星 | 安全金属箱 600×4、炸药箱 200×15；各自派系 +5/−5 | 缺箱型或原作内件完整清单与行为，未开放 |
| `cargoclowngear`、`cargohuskeggs` | 小丑传单对话 / 画皮教站内事件，AnyOutpost，1 星 | 金属箱 500×10、化学箱 250×12；对应派系 +5/−5 | 缺事件、次要派系和内件 |
| `quartzcollection`、`pyromorphitecollection`、`uraniumcollection_small` | `collectminerals_mainpath` 和 set1，1 星 | 主路 8 石英、8 磷氯铅矿、4 铀矿；1200/1200/1400，交 25%，本地 +1/−1 | 可生成和切割；计数只读合同持有人，交付只按门槛数量 |
| `diamondcollection`、`galenacollection` | set1，2 星 | 洞穴优先，各 8，1600，交 25%，本地 +1/−1 | 未开放，缺对应生成和规格 |
| `uraniumcollection`、`triphylitecollection`、`langbeinitecollection`、`ilmenitechamositecollection` | set2，2 星 | 洞穴优先，铀8/磷铁锂6/钾镁矾6/钛铁矿4与鲕绿泥石4；2000/2100/2100/2400，交 25/33/33/25%，本地 +1/−1 | 未开放，缺洞穴任务生成、多矿种判定及若干目标 |
| `killlargecrawler`、`killcrawlerswarm1`、`killspinelingswarm1`、`killmudraptors1` | 普通讨伐 / 群猎 set1；默认主路或支路，2 星 | 合同实体分别为爬行者 3–4、爬行者 5–6、脊针煞 5–6、无甲泥偶迅猛龙 2–3；目标全灭；1500/2000/2000/2000，本地 +1 | 生物和合同目标链缺失 |
| `killhammerhead`、`killmoloch` | 进阶讨伐 set2，2 星 | `Hammerhead_m` 2–3 或 `Moloch_m` 1，只检查任务创建的怪物；2000，本地 +1 或 +2 | 自然 `Hammerhead` 实体为不同原作目标；任务变种及生成缺失 |
| `escort1`、`escort1separatists`、`escort1clowns`、`escort1huskcult` | 进阶派系、教程第二站联盟、站内小丑/画皮教支组；AnyOutpost | 对应乘客随艇到出口且存活，1000/1000/1500/1500，派系 +5/−5 | 缺乘客身份、乘船、死亡和重登跟踪 |
| `beacon` | 有未激活信标的航线，自动附加一份副目标；普通合同并行，不占选择限额；模板区间 0–35 | 离场仍真实传输才成功，1500；标记此无向边激活并影响站点发展 | 复用第 4 轮，待复验同航 |
| `abandonedoutposthumans`、`abandonedoutpostrescue`、`abandonedoutpostmudraptor`、`abandonedoutpostcrawler`、`abandonedoutpostassassinate`、`abandonedoutposthusks`、`abandonedoutposthuskmonsters`、`abandonedoutposthuskmonstershard` | 寒冷深穴站点后续演化为 Abandoned，站型字段 `missiontags=abandonedoutpost`；同站任务自动选 | 清剿、救援或指定暗杀，通常 3000，hard 为 5000；失败保留未恢复站点 | 缺废站演化、生成和结算；高难后缀 2/3 另有 50/65 门槛 |
| `raptorescort`、`radiationescapeeescort`、`researcherescort` | `manandhisraptor1`、殖民地难民、研究站研究员；特殊对话有一次性数据 | 存活乘客到站；2000/1000/1000，难民/研究员本地 +3，迅猛龙续接 `manandhisraptor2` | 剧情、乘客、续链缺失 |
| `lostcargoclown` | 小丑站内组 `missionevent_salvageclown`，需可用的次要派系和对话者；任务可强制生成沉船 | 找指定任务物并带回，2000，小丑 +5/−5 | 缺事件、沉船及物品判定 |
| `goto_uusiturcu` | 难度 1–15 普通哨站、矿站、研究站、军事站的教育计划事件。`locationTypes.xml` 把 Uusi-Turcu 放在区域 1 | 到访任务目标站，300，后续在 Uusi-Turcu 接触下一段剧情 | 缺剧情发布和到访任务 |
| `timetrialeasy`、`timetrialmedium`、`timetrialhard`、`timetrialimpossible` | 低难通用站随机事件、人口至少5，赌博状态和对话选档 | 1200/900/600/300 秒内到达；800/1100/2000/3500，涉及押注和续事件 | 缺赌博脚本和计时裁定 |
| `killmopingjack`、`tormsdalereport`、`jailbreak_sootman`、`gotosubra`、`huskcultspecialassassinate`、`huskcultrescuesubra`、`gotoclownhaven` | 殖民地 `hognose` 或派系剧情；各自要求站型、声望和剧情阶段，可为后续地点开单 | 目标是专属生物、报告、救援、会面或暗杀；仍须逐条追完剧情地点与结算分支 | 缺脚本、目标与剧情存档 |
| `coalitionattack1`、`separatistattack1`、`coalitiontransportencounter1`、`separatisttransportencounter1`、`coalitioncaveencounter1`、`separatistcaveencounter1`、`coalitionwreckencounter1`、`separatistwreckencounter1` | `factions.xml` 自动任务。攻击在主动出航时检查 −100 至 −50 负声望和 3 跳内据点，权重由 0.20 至 0.01 插值；其余在地图刷新检查距玩家和据点各 2 跳、派系及路线，概率配置 0.05。任务可强制场景依赖。 | 各派系潜艇及乘员，具体状态由遭遇模板裁定 | 缺潜艇遭遇、目标船和结算，待逐模板确认可用航段 |

排除或待判定的入口。`cargovolatilecompoundn`、`cargochemicalsdifficult`、`cargomedemergency` 使用其他货运入口。后续护送、巢穴、扫描和打捞使用后续组标签。常规寒冷深穴预设的沉船和遗迹数是零，`Level` 可在选定任务要求设施时加盖。`huntinggrounds1–3` 的自然生成门槛为 25。`Biome.AdjustedMaxDifficulty` 为 `maxDifficulty-0.1`，普通寒冷深穴站的难度上限是 14.9，欧罗巴山脊 basic 站点子组的下限 15 无法在这里命中。`goto_newiapetus` 在寒冷深穴的 Uusi-Turcu 领取，目标站配置于区域 2，跨区推进留给第 6 轮。`stowawayescort1` 来自 `stowaway2`，加载的事件组对 `stowaway2` 的引用被注释，`stowaway1` 脚本也没有调用它。各派系长剧情的目标地点和回落规则仍在候选登记中。

## 自然遭遇表

`GameSession.StartRound → EventManager.StartRound/SelectRandomEvents/CreateEvents → Update/CanStartEventSet → MonsterEvent.Update`。根组按关卡、战役、位置、预设覆盖权重与教程索引筛选。随机种子为航段字符串哈希异或事件历史标识符。组开始与生物生成分为两个阶段。组的航程进度和时间是「或」，强度上限、冷却、离艇状态、端点规则各自检查。强度以船员健康、船体完整度、进水、失火和敌情计算。不能把未能生成或未达到触发条件当作第二次抽签。

| 原作组/脚本 ID | 航段、候选和相对权重 | 实际触发与结束 | 模组开工现状 |
| --- | --- | --- | --- |
| `firstconnectionevents/campaign_tutorial_onmission` | 单人启用战役教程，`ForceAtDiscoveredNr=0` 将匹配根组优先；教程航上清单 | 显式串联反应堆、修理、武器、移动和声呐教学脚本，不以常规怪物组补位 | 模组教程航无自然锤头煞，教学脚本未实现 |
| `Caverns entry/first` | 普通低难航段 ≤1，根权重 1；爬行者 1–2 / 无甲泥偶迅猛龙 1，1:1 | 50% 或 300 秒，强度 ≤0.10，主路/支路；可在起点附近开始检查 | 无两种生物 |
| `Caverns1/first`、`second` | `ColdCavernsBasic` 根权重 1；爬行者 2–3 / 无甲泥偶迅猛龙 1–2，1:1 | 30% 或 180 秒、60% 或 900 秒，强度 ≤0.10，主路/支路；可在起点附近开始检查 | 无两种生物 |
| `Caverns2/first`、`second`、`third` | `ColdCavernsAdvanced`/`Maze` 根权重 1；组间 40:40:20，爬行者 3–4、无甲泥偶迅猛龙 2–3、子组内等权脊针煞 2–3 / 普通 `Hammerhead` 1 | 25% 或 180 秒、50% 或 600 秒、75% 或 1800 秒；强度 ≤0.15，离两端出入口线各至少 50 米，主路/支路 | 有独立单物种近似抽签，缺原作根抽签、完整强度及其余三种生物 |
| `Caverns2/caves` | 同上，各洞穴独立等权抽爬行者、脊针煞、无甲泥偶迅猛龙，数量 0–1 | 洞穴位置过滤，接近 8000 显示单位才可生成，0 是实际空结果；不触发冷却 | 未实现 |
| `Caverns2/beaconstation_populate` | 同上，encounters 40（再抽 Husk:Crawler=30:70）、bandits 5、crawlernest 5、empty 50 | 特殊组先验所需航点标签；实际生成还查设施、航点、接近距离和视线，常规怪物为一只；窝分两次生成合计 2–3，empty 可触发 `emptybeaconevent1` 脚本 | 信标设施已有，随机占据、设施损坏事件、窝和续事件未实现 |
| `transitevents/stowaway1` | 常规战役连接 0–80，根组若抽中则额外重抽非 additive 主组 | 配置 probability 0.1，但本版 `CreateEvents` 的 `ChooseRandom` 分支解构次序使实际比较为 commonness 100；还要通过脚本内的玩家、交互和分支。`stowaway2` 为注释 | 未实现 |

主路样本 `MonsterEvent` 选一次感兴趣点，优先可影响潜艇的路线位置并排除距离过近或不合适位置。无可用位置时 disallowed。已有候选点但潜艇进入最小距离或未达到指定接近距离时等待。室内设施遇可看见的玩家可能永久抑制。生成后本批全部死亡才结束，默认 reset 为零。没有默认的「附近活着同种就不生成」门槛。冷却在活动事件被加入时启动，不以有效刷出为前提。平静航程可由教程强制组、进度与时间未满足、强度和冷却抑制、没有合规生成点及洞穴抽中零只产生。

`Caverns Transition` 对应跨入欧罗巴山脊的预设，其深渊、沉船、装甲泥偶迅猛龙、金锤头煞等不能从冷区常规权重推入；`Ridge` 在 15 可能通过难度检查，但没有冷区预设的正权重。`randomevents_lineardifficulty.xml` 为非战役备选，存在合格战役组时不参与。被脚本点名的角色或地点需由实际设施和剧情入口证明。

## 实现与差距

- 协议 66 补充驾驶台任务矿簇标签与旧档坐标恢复，并修正物理船到点转向。来源、现有差距和复测步骤见[验收记录](ROUND_5_ACCEPTANCE.md#2026-12-02-任务矿点与到点转向复测)。
- 协议 65 增加新模板并共享显示同航合同。正常对话抽取站点难度分支，选中未接入的模板时保留空结果并记录 ID。兼容旧固定海图的报价入口。事件历史、NPC 独立对话、次要派系、站点教学/剧情、耗尽后的重选以及原作的完整种子序列仍需接入。普通合同与信标各自结算，信标复用第 4 轮机制。
- 货运接入 `cargochemicals`、`cargomeditems`、`cargoconstructionminerals`、`cargosecurityminerals`。后者按原作装镁5、铜5、钢5、铅5、铝5、铁10、钛5，100／箱。新合同记录实际生成的件数与实例身份，按艇内货架、柜子、散件和船员库存核对，旧航次按保存的箱数迁移。仍缺物品独立耐久和完全等价的特殊内件行为，散落在未加载区块或第三方容器的清理待核。
- 九个采矿模板接入目标、生成、收集、比例上交和清理。三种主路模板使用主路，其余优先洞穴，顺序回落至支路和主路。双矿种任务在同一目标区域生成两种矿物，分别达标后按各自实际量交付。服务端按航次标记收集物，同种本航次自然矿可参与计数。离线船员背包、洞穴位置的逐模板复验、任务矿簇标签的实机复验及其拾取撤标语义仍有待验证或实现。
- `Caverns2` 主路普通锤头煞走独立于合同的运行入口，保存已经处理的槽位、待生成点和冷却。其余主路候选保留抽取结果和日志，相关生物缺失时航段可能平静。完整原作事件历史与 MT 抽取序列、强度平滑与火情、离艇位置的精确分类、每洞穴事件、信标随机剧情均有差距。现有锤头煞生成后随航次清理，合同型 `Hammerhead_m` 尚无生成与计数链。
- 信标 `.sub` 的实际标签已复查。Morko、Jagala、KeilaJoa 都有 `encounter` 和 `beacon_bandit`，其中 KeilaJoa 另有 `beacon_crawler`。候选还须满足信标子模板兼容和现场条件。

## 统计范围

| 统计单位 | 原作确认可达 | 已完整验收 | 尚缺完整验收 |
| --- | --- | --- | --- |
| 任务，常规站及教程重叠去重、含次要派系随机站内组与设施信标，按模板 ID | 30（货运9、采矿9、讨伐6、护送4、信标1、打捞1） | 0 | 30，其中 13 个货运/采矿有可操作实现，信标沿用上一轮的局部实测 |
| 自然遭遇，常规寒冷深穴主路，按根组/进度槽位/叶候选计数 | 18（低难2、基础4、进阶12） | 0 | 18，其中 3 个进阶槽位有锤头煞运行入口 |

特殊任务及自动派系分支另见任务表，当前缺逐模板正常入口闭环。自然洞穴 3 个物种叶候选、信标 5 类叶候选、运输附加脚本 `stowaway1` 和教程专用组另列于自然遭遇表。全范围可达总数暂缺，以上两行的统计范围明确限定到已查清的入口。
