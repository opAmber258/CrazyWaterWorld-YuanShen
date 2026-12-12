# M5 医疗界面补项

> 从生存世界查看受伤队友，认出患者和伤处，用自己的一份绷带包扎，再打开面板确认该处出血减轻。

原作正式版 **1.15.38.1+3e91b3ac4d758e9da3ee394c1cf5c1b063b3cd8f**，Steam public build **27259409**。本机文件与公开正式版一致。下表使用同版 `Barotrauma.dll` 反编译、`Content/Characters/Human/Human.xml`、`Content/Afflictions.xml`、`Content/Items/Medical/medical.xml` 和 `Content/Texts/SimplifiedChinese/SimplifiedChineseVanilla.xml`。原作布局参照用户先前提供的画面，条件分支以源码为准。[官方版本记录](https://www.barotraumagame.com/wiki/Version_History) · [Steam public 构建记录](https://steamdb.info/app/602960/depots/)

## 改动前基线

当前工作树由已知本地图集构建对应源码启动。单人儒艮生存副本，GUI 缩放 2，从世界经 E 打开。玩家名 Dev，活力 70，左腿钝伤与烧伤、右臂撕裂为预设伤情。画面有头像、姓名、连续活力条、部位主图标和 `+1`、治疗栏「无」。选左腿后保留描边。没有独立病症列表，左腿的第二种伤势读不到名称。老版双端包扎仅作历史证据。[开窗基线](../build/m5/ui-baseline/client/screenshots/01-baseline-e.png) · [选中基线](../build/m5/ui-baseline/client/screenshots/03-baseline-after-selection.png) · [历史双端记录](M5_PARTNER_BANDAGING_20261211.md)

## 逐项对照

`CH` 指 `CharacterHealth`，`AP` 指 `AfflictionPrefab`。“本轮已补”表示已接入；实机覆盖见后文。与既有操作不同的项目单列并保留当前行为。

| 原版元素或动作 | 什么条件下出现 | 玩家看到什么、如何操作及反馈 | 原版文件与符号 | 模组基线 | 本轮处理 |
| --- | --- | --- | --- | --- | --- |
| 健康键打开本人 | 没有可治疗焦点且输入可用 | 按健康键查看本人，默认 H | `GameSettings`、`CH.UpdateHUD` | H 只查看其他患者；本人从 E 查看和用药 | 按 [D12](APPROVED_DECISIONS.md#d12) 改动 |
| 健康键打开队友 | 聚焦可互动、可治疗的人 | 按 H 锁定所看对象 | `Character.DoInteraction / CanBeHealedBy` | 准星命中活着的普通玩家时 H 查看 | 已有保留 |
| 查看开窗按键 | 健康条可用 | 悬停健康条显示实际绑定 | `CH.InitProjSpecific`、`hudbutton.healthinterface` | 世界准星提示直接显示键和目标 | 已有保留 |
| 点击 HUD 健康条开关 | 原作 HUD 可交互，未选物品槽 | 左键健康条或小状态图标 | `CH.UpdateHUD` | 第一人称 HUD 与鼠标锁定；H 和 E 已可用 | 已有保留，入口差异 |
| 患者头像 | 有患者角色信息 | 标题左侧患者头像 | `CH.InitProjSpecific / DrawIcon` | 使用患者皮肤 | 已有保留 |
| 患者名称 | 面板打开 | 标题显示真实名或当前显示名 | `CH.OpenHealthWindow` | 患者名，长名字省略 | 本轮已补，补省略时的全名反馈 |
| 伪装身份揭示 | 查看他人且装备健康扫描仪 | 使用真实名；普通检查仍按伪装规则 | `CH.OpenHealthWindow` | 无玩家身份伪装与扫描授权 | 待依赖，身份及扫描装备 |
| 职业徽章 | 角色具备可显示的职业 | 标题右侧职业图标 | `CH.InitProjSpecific / DrawJobIcon` | 玩家没有可用的同步职业图标 | 待依赖，职业系统 |
| 活力条 | 活着且面板打开 | 颜色和长度随活力变动，倒地使用下限区间 | `CH.UpdateHUD`、`style.xml#GUIHealthBar` | 连续活力条复用本模组 HUD | 已有保留 |
| 已死亡字样 | 正在观察的角色已死亡 | 人体中央“已死亡” | `CH.InitProjSpecific / UpdateHUD`、`Deceased` | 已死亡和越距都显示目标不可用 | 本轮已补，补可确认死亡时的文字 |
| 读取身体图 | 人体扫描模式 | 身体结构、受伤着色与扫描动画 | `CH.DrawHealthWindow`、`Human.xml` | 方形剪影和扫描 | 已有保留 |
| 悬停部位 | 指针在部位区域 | 部位轮廓高亮 | `CH.UpdateLimbIndicators / DrawHealthWindow` | 已有描边，无浮动伤势文字 | 已有保留 |
| 选中部位 | 左键点击部位 | 描边锁定，查看此处病症与建议 | `CH.UpdateLimbIndicators` | 已选描边，药栏随部位刷新 | 已有保留 |
| 自动选伤处 | 没有选中也未悬停，且非义肢模式 | 选择优先伤处，健康时选主要部位 | `CH.UpdateHUD` | 等玩家主动选；队友绷带要求指定部位 | 已有保留，治疗顺序差异 |
| 身体上的主要图标 | 该处有可见病症 | 显示最迫切的可见病症图标 | `CH.DrawHealthWindow / DrawLimbAfflictionIcon` | 使用本机原作图集与现有排序 | 已有保留 |
| 身体上的额外病症计数 | 同处有多个可见病症 | 主图标旁边显示 `+N` | `CH.DrawHealthWindow` | 已有计数但无法展开其余图标 | 已有保留 |
| 部位的完整病症列表 | 正在查看或选定部位 | 列出该处可见病症，含挂在该部位的全身病症 | `CH.UpdateAfflictionContainer / ShouldDisplayAfflictionOnLimb` | 仅人体主图标和计数 | 本轮已补，补现有扫描区内的病症列 |
| 点击单个病症 | 列表有病症 | 点选图标有选中反馈，重复点击可取消 | `CH.SelectAffliction` | 无单病症选择 | 本轮已补，补点选，不改变选部位或药品用途 |
| 单病症强度条 | 某病症可见 | 用强度占上限比例显示，活力损耗为正时用红色 | `CH.CreateAfflictionInfos / UpdateAfflictionInfos` | 无单病症条 | 本轮已补，补实际强度条 |
| 查看病症名称 | 悬停病症控件 | 图标名称和说明的标题 | `CH.CreateAfflictionInfoElements`、`AfflictionName.*` | 只在活力悬停可读部分全身病症名 | 本轮已补，补独立病症图标悬停名称 |
| 常驻病症名称 | 病症列内有条目 | 原作在图标下显示病名 | `CH.CreateAfflictionInfos` | 扫描栏左边留给图标的宽度有限 | 已有保留，[D11](APPROVED_DECISIONS.md#d11) 病名通过悬停查看 |
| 查看病症严重档 | 悬停病症控件 | 轻微、中度、重度按强度占上限分档 | `Affliction.GetStrengthText`、`AfflictionStrengthLow/Medium/High` | 无该处读数 | 本轮已补，补三档 |
| 查看病症描述 | 悬停病症控件 | 按当前强度和本人 / 他人匹配描述 | `AP.GetDescription`、`AfflictionDescription.*` | 人体旁的病症没有说明入口 | 本轮已补，按同版分支补中英描述 |
| 查看单病症活力影响 | 整数活力影响不为零 | 说明内显示该条病症的活力差额 | `CH.CreateAfflictionInfoElements / UpdateAfflictionInfo` | 只有总活力读数 | 本轮已补，补按服务端模型计算的单条影响 |
| 隐藏无图标病症 | 低于可见阈值或没有图标 | 身体与列表都不显示 | `Affliction.ShouldShowIcon`、`CH.ShouldDisplayAfflictionOnLimb` | 人体已有可见规则，眩晕隐藏 | 本轮已补，新列表使用同一规则 |
| 他人病症的公开阈值 | 观察对象并非本人 | 原作可按病症分别设本人、他人及扫描仪阈值 | `Affliction.ShouldShowIcon`、`Afflictions.xml` 的 `showiconthreshold / showicontoothersthreshold / showinhealthscannerthreshold` | 共用现有阈值，部分值也与原作不同，例如阿片过量原作为 50 | 已有保留，相关药品及扫描装备进入各自批次核对 |
| 健康部位的列表 | 没有可见病症 | 列表为空 | `CH.UpdateAfflictionContainer` | 无详细列 | 本轮已补，病症列为空，原治疗栏照常 |
| 查看药品推荐 | 有适用药品 | 选部位后在下方显示建议 | `CH.CreateRecommendedTreatments / GetSuitableTreatments` | 仅持有的对症药，沿现有排序 | 已有保留 |
| 灰色缺货推荐 | 对症但施救者没带药 | 原作有灰色禁用按钮 | `CH.CreateRecommendedTreatments / UpdateHUD` | 缺货药隐藏 | 已有保留，[D10](APPROVED_DECISIONS.md#d10) 只显示持有 |
| 无推荐 | 没有正向推荐 | 下方显示“无” | `CH.CreateRecommendedTreatments`、`none` | 显示“无” | 本轮已补，保留，悬停补未选或缺可用药说明 |
| 查看药品操作提示 | 悬停可用推荐 | 左键作为治疗使用，并显示物品说明 | `CH.UpdateHUD`、`quickuseaction.usetreatment` | 只显示药名 | 本轮已补，补同一药格的操作提示与已有物品说明 |
| 查看药品来源高亮 | 悬停已持有推荐 | 高亮实际背包物品或外层容器 | `CH.UpdateHUD` | 无来源高亮 | 本轮已补，补当前可见物品槽的高亮 |
| 预览对某病症的药效 | 被悬停或拖动的药品在 `OnUse` 直接增减当前病症 | 蓝色改善、红色恶化的预测强度段 | `CH.UpdateAfflictionInfos / GetAfflictionStrengthPrediction`、`ItemComponent.GetStatusEffectsOfType` | 已接基础药品的同版 `OnUse` 没有对应增减，绷带的止血在 `OnSuccess/OnFailure` | 待依赖，含可预测 `OnUse` 药效的药品批次 |
| 点击推荐施用 | 已带药，有适用目标 | 点推荐，对选中部位治疗并消耗 | `CH.CreateRecommendedTreatments`、`Item.ApplyTreatment` | 已有左键药格入口 | 已有保留 |
| 再次施用 | 施救者在治疗冷却中 | 原作跳过重复调用 | `Item.ApplyTreatment / HealingCooldown` | 服务端逐次验证库存，缺药时拒绝 | 已有保留，按现有重复请求和扣药规则 |
| 施用时播放声音 | 治疗命令实际应用 | 播放治疗成功 / 失败和使用音效 | `Item.ApplyTreatment`、`medical.xml#antibleeding1` | 已有患者用药提示和数据更新，未接医疗使用音效 | 待依赖，医疗音效资产和分发 |
| 拖药施用 | 背包取药并拖到身体 | 遇到合法部位施用 | `CH.OnItemDropped`、`Item.ApplyTreatment` | 从操作者背包拖到部位 | 已有保留 |
| 库存治疗快捷动作 | 医疗品选中且存在合法病例 | 原作使用库存快捷动作 | `Character.DoInteraction`、`CH.OnItemDropped` | 已有物品栏双击快捷手势 | 已有保留，手势差异 |
| 治疗登记后的反馈 | 用药成功，目标有对应的病症 | 相应条目短暂亮绿；刷新后读到持续变化 | `CH.UpdateHUD / UpdateAfflictionInfos` | 双方收到新快照，患者有通知，活力悬停仅显示总治疗状态 | 本轮已补，补按快照显示对应病症治疗及短亮 |
| 治疗失败反馈 | 技能失败路径使病症收到失败标志 | 对应条目亮红 | `CH.UpdateHUD`、`Item.ApplyTreatment` | 本轮绷带走固定成功规格 | 待依赖，C2 技能成败 |
| 手功能限制 | 物品需完整的手且施救者不满足 | 推荐禁用或放下药时提示 | `CH.UpdateHUD / OnItemDropped` | 无医学肢体功能 | 待依赖，伤肢功能与截肢 |
| 装备与假肢切换 | 点击义肢模式复选框 | 显示真实增益及四肢假肢槽，关闭部位点击 | `CH.InitProjSpecific / GetInventorySlotPosition`、`augmentsandprostheses` | 没有假肢槽与对应物品 | 待依赖，装备/假肢 |
| 断肢图层 | 对应部位已经断离 | 身体图显示该处断肢状态 | `CH.DrawHealthWindow`、`Human.xml` | 没有肢体移除数据 | 待依赖，断肢 |
| 正向状态着色 | 某部位有可见的受益状态 | 对应部位向绿色混色 | `CH.DrawHealthWindow` | 当前部位着色只读已接入的伤病 | 待依赖，受益状态 |
| 心肺复苏 | 他人倒地、仍存活且可选中 | CPR 按钮可切换复苏动作 | `CH.InitProjSpecific / UpdateHUD`、`tutorial.roles.medic.objective.cpr` | 尚无 CPR 玩法 | 待依赖，M3 复苏 |
| 重伤本人放弃等待 | 本人失能未死亡 | HUD 出现自杀动作，影响复活流程 | `CH.UpdateHUD / AddToGUIUpdateList` | 船员观战与检查点按既有规则 | 待依赖，M3 / R3 死亡恢复 |
| 目标离开可诊断状态 | 远离、消失或切换对象 | 原作清理面板及当前选区 | `CH.OpenHealthWindow / UpdateHUD`、`Character.DoInteraction` | 保留面板、清陈旧伤势并停用药品 | 已有保留，关闭行为差异 |
| 关闭医疗面板 | 面板打开 | H 或原作 HUD 通用关闭动作 | `CH.UpdateHUD`、`HUD.CloseHUD` | H / E / Esc 按现有界面规则收起 | 已有保留 |
| 更换观察对象 | 关闭后聚焦另一患者 | 新头像、病症和库存上下文正确 | `CH.OpenHealthWindow` | 以 UUID 隔离缓存；右栏切患者、左栏始终本人库存 | 已有保留 |

只用双人包扎验收。生理盐水及其他药品和全身药效仍归第 2 批；本页记录该范围内的界面实测。

## 实现与复验包

- 病症列放在右侧扫描区内、人体的左边。默认以当前选中部位为准；首次选部位之前，短暂预览鼠标所指部位。点击病症只切换该图标的选中反馈。病症多到放不下时在病症列上滚动。病症的名称、严重档、对应说明和非零活力影响仅在悬停图标时出现，人体仍只做轮廓高亮。[病症列](../src/main/java/com/opamb/barotrauma/client/MedicalAfflictionPanel.java) · [人体图](../src/main/java/com/opamb/barotrauma/client/MedicalArt.java)
- 原版强度档使用强度占上限等分三段。描述选择使用 XML 顺序和包含区间上限的比较，本人和他人分支使用不同本地化键；项目内中英文按同版描述含义改写。图标可见范围沿用本模组人体规则。治疗标记解读当前患者的服务端 `t|` 行，由病症 ID 和施用部位对应。新治疗短亮，活动期间用绿色强度条及「治疗中」说明。[左列数据与反馈](../src/main/java/com/opamb/barotrauma/client/MedicalAfflictionPanel.java)
- 药格悬停使用当前库存的实际药堆显示名称与现有说明，有操作条件时提示左键并描出来源格。「无」悬停区分尚未选部位与选中部位没有适用的随身药品。已确认死亡的患者使用独立文字，远离或失效后清除病症列。背包、人体、活力条和治疗栏的现有坐标继续沿用。[库存窗口接入](../src/main/java/com/opamb/barotrauma/client/MedicalInventoryScreen.java)
- 离线构建通过，JUnit 598 项，0 失败、0 跳过。新增覆盖病症部位与可见阈值、说明档位与本人/他人分支、治疗标记随部位和收到的快照变化。发布包不含测试驱动，SHA-256 为 `446a00756c37f08c1bf9cc339d38120cf0400d0d3e27d5809c1ff8d3fc4201e5`。[构建日志](../build/m5/ui-parity/build.log) · [复验包](../build/m5/ui-parity/barotrauma-0.1.0-m5-medical-ui.jar)

## 本次双端实测

**双人包扎和新增检查入口通过，待本人体验验收。** Forge 47.4.0 专服和两个使用同源码的生存客户端，均为普通权限。甲为 M5UiPatient，乙为 M5UiMedic。用儒艮战役副本进战役大厅后，测试控制台布置干燥高台和起始站位，给乙两份绷带；甲实际步行摔落产生 7 HP 伤害。用 H、E 和现有真实鼠标处理入口执行医疗动作，药效与扣药由服务端结算。本次采购使用测试准备，正常哨站购买沿用历史双端证据。[准备与输入记录](../build/m5/ui-parity/stage.log) · [专服日志](../build/m5/ui-parity/server.log)

| 玩家做了什么 | 屏幕上看到什么 | 服务端或客户端快照 |
| --- | --- | --- |
| 乙对准甲按 H | 右栏为甲头像和名字，左栏是乙的两份绷带；点左腿后，扫描区左侧出现钝器伤和出血两项 | 匹配甲的 UUID；两腿都有真实摔伤和出血。[出血说明](../build/m5/ui-parity/b/screenshots/03-left-bleeding-tooltip.png) |
| 乙在左腿时悬停出血图标，再点健康头部 | 左腿图标显示「出血」「轻微」和创口说明；健康头部清除左腿的两项，药品栏回到「无」，悬停说明当前部位没有可用随身药 | 头部被选中时 `icons=[]`，左腿伤势未修改。[头部画面](../build/m5/ui-parity/b/screenshots/04-head-no-treatment.png) · [客户端记录](../build/m5/ui-parity/before.log) |
| 乙回到左腿，悬停绷带 | 下方药格显示左键提示和描述，左侧快捷栏真实药堆位置描绿边 | 治疗前乙库存仍为 2，悬停没有触发用药。[推荐悬停](../build/m5/ui-parity/b/screenshots/05-bandage-hover.png) |
| 甲按 E 看自己，乙点击一次推荐的绷带 | 双方左腿出血图标亮绿，悬停显示「治疗中」。乙的库存从 2 到 1，甲收到用药提示 | 第 37669 刻，仅甲左腿登记出血与烧伤分支。登记前两腿出血各 6.3，首个结算秒左 4.7、右 6.2，失血由 6.41 到 6.50。乙伤势为空，甲库存不变。[乙端](../build/m5/ui-parity/b/screenshots/07-medic-treated.png) · [甲端](../build/m5/ui-parity/a/screenshots/08-patient-treated.png) · [扣药与药效](../build/m5/ui-parity/treated.log) |
| 甲关窗后按 E，乙在同一连接下按 H 关窗再按 H | 再打开显示原来患者的当前伤势。重选左腿时仍有钝器伤，已消退的出血与治疗标记消失 | 重开时选区重置；甲两腿仅余各 17.5 钝伤，活力 65，乙只有 1 份绷带。[甲重开](../build/m5/ui-parity/a/screenshots/09-self-reopen.png) · [乙重开](../build/m5/ui-parity/b/screenshots/10-reopened-patient.png) · [乙同连接重开日志](../build/m5/ui-parity/reopened-medic-same-session.log) |
| 保持乙的窗口打开，将甲移到 8.75 格外再移回 | 越距时显示无法查看，旧病症和药格清空；回来恢复甲的实时病症 | 越距快照为空，回到范围后恢复同一 UUID 的钝伤，乙仍有 1 份绷带。[越距画面](../build/m5/ui-parity/b/screenshots/12-target-out-of-range.png) · [返回记录](../build/m5/ui-parity/range-check.log) |

首次连接有一次超时，重试后入场。测试期间一次手工写入输入文件与客户端驱动删除同一文件冲突，乙端退出；测试驱动改用先写临时文件再重命名后继续。两端的治疗画面和扣药时刻在该事故之前采集。乙恢复连接后，同一连接内实际做完 H 关窗与重开。测试驱动不进入复验包。[测试驱动错误栈](../build/m5/ui-parity/b-first-test.log)

本构建未实机覆盖长姓名、死亡提示、病症列滚动、装备背包内药品的来源描边、拖药或双击快捷入口、改键及其他 GUI 缩放。本人/他人文案切换由分支测试覆盖，本次出血条目的原作描述两个视角相同。盐水和其他药品按原排期验收。

## 本人人工验收单

1. 两个客户端和专服用同一复验包，正常进入驻站生存战役。乙包里放一到两份绷带，甲准备一处仍在出血的腿伤。乙站到能看清、能用准星指到甲的位置。
2. **乙对准甲按 H。** 右上是甲的头像和名字，左侧是乙自己的物品栏。点甲的伤腿，扫描区**人体左边**出现该部位的病症图标。悬停出血图标才看到病名、严重档和说明。点健康的头部，腿伤图标与绷带推荐应收起，再点回伤腿。
3. **悬停右栏底部的绷带。** 应看到左键提示和物品说明；乙背包里绷带的来源格会亮绿。左键点一次，乙少一份，甲收到用药提示。伤腿左侧的出血图标短暂亮绿，病症还在且正在接受治疗时，悬停会显示「治疗中」。
4. **乙按 H 关闭，再对准甲按 H 打开。** 重新点伤腿，应看到当前伤势。若止血已完成，出血图标会消失，仍存在的其他伤势继续显示。甲可按 E 对照自己的伤处。

## 本人反馈与拖放复验

本人报告把两份一叠的绷带拖到一条腿后，原格空了，两条腿最后都没有出血。本人的这次日志只保存了准备和 204 秒模拟时间后的快照，能确认最终乙背包为空、甲无出血，未记录当次光标及具体施用时刻。同版出血强度自然每秒下降 0.1，准备时强度 9.9 的对照腿约 99 秒就会自行止血。[本人起点和终点日志](../build/m5/manual-h/server.log)

用当时仍在运行的构建，给两份同名绷带并让甲重新摔伤。在乙的实际窗口中从快捷栏按下鼠标，拖到患者左腿后松开。原格清空，光标上仍有一份；放回后服务端确认名称 `M5-Drag-Control` 和数量 1。第 43703 刻只有左腿登记一份绷带效果，当时两腿出血均为 5.3。首个结算秒左腿为 3.7、右腿为 5.2；四个结算秒后左腿出血已清，右腿仍为 4.9。[拖放前](../build/m5/manual-h/b/screenshots/drag-01-before.png) · [光标余量](../build/m5/manual-h/b/screenshots/drag-03-cursor-remainder.png) · [服务端逐刻记录](../build/m5/manual-h/server.log)

补上药格区域的光标实物数量；松手时保持命中腿为当前所选部位。服务端及时同步余量，并记录施救者、患者、部位和光标余量。修复后在新专服副本复跑一次实际按住左键拖放。第 33008 刻只有一次左腿施救，服务端光标余量为 1，界面同步显示「光标持有药品 ×1」。首个结算秒左腿出血 8.4 → 6.8、右腿 8.4 → 8.3；左腿止血时右腿仍为 7.8。乙直接按 H 关闭，原名绷带 1 份回到快捷栏。两次复跑均未重现一拖消耗两份；本人当次的光标去向仍无法从旧日志追溯。[修复后拖放](../build/m5/drag-retest/b/screenshots/fix-02-drop.png) · [光标数量](../build/m5/drag-retest/b/screenshots/fix-03-cursor-count.png) · [专服记录](../build/m5/drag-retest/server.log)

本次离线构建通过 598 项 JUnit。复验包 SHA-256 为 `13d48ab6f4ebb80352056ab5920d574dcc6ae5c7c9e95c0e6d74629124af2369`。等待本人用拖放再验一次。[构建日志](../build/m5/drag-retest/build.log) · [更新构建](../build/m5/drag-retest/barotrauma-0.1.0-m5-medical-drag.jar)

### 本人复验的专服日志

本人试玩前用医疗调试器在副本里准备甲的左腿出血，右腿只有钝伤。乙以普通权限进入，起始有两份具名绷带。第 44309 刻，乙库存 2 → 1，甲左腿登记包扎，出血强度 27.9 → 26.3；第 44652 刻左腿出血消失。第 44372 刻另有一次右腿拖放，耗用第二份，光标余量 0；右腿当时没有出血，左腿已有的治疗按自身计时继续。两次施用共耗两份。服务端确认这次左腿包扎有效，界面是否清楚仍待本人确认。[专服记录](../build/m5/drag-retest/server.log#L765)

## 右下角状态图标与伤势颜色

| 原作 1.15.38.1（Steam build 27259409） | 模组旧表现 | 本轮补项 |
| --- | --- | --- |
| `CharacterHealth.UpdateHUD / UpdateStatusHUD` 筛掉无可见图标与未达阈值的伤势，再合并同类可见部位，从 `Content/Afflictions.xml` 的 `sourcerect` 绘制对应贴图 | 头像上方是两字标签，先合并再过滤 | HUD 复用医疗栏的本地游戏图集读取，可见部位合并后每种病症只画一枚。眩晕的原作阈值为 1000，当前实际强度上限为 30，因此无状态图标 |
| `GetAfflictionIconColor / ToolBox.GradientLerp` 以 `sqrt(病症强度 / 病症上限)` 分段取色；当前接入病症均使用 `style.xml` 的通用负面配色，25% 强度处恰好到中点 | HUD 为各病症定色，医疗栏直接画原图 | HUD 使用服务端同步的可见部位合计，医疗栏按对应部位或全身病症的真实强度取色。仍使用原有医疗侧栏的治疗标记 |
| 原作还支持特殊环境预警、可隐藏的持续效果、悬停及闪动 | 模组 HUD 使用自己的可见项布局 | 这些分支留在本次图标与着色范围之外 |

原版图集从玩家本机安装读取，沿用现有安装路径设置。读不到本地图集时，使用同样着色的模组占位图。[来源与版本](https://steamdb.info/patchnotes/27259409/) · [HUD](../src/main/java/com/opamb/barotrauma/client/BaroHud.java) · [颜色与阈值](../src/main/java/com/opamb/barotrauma/client/MedicalStatusStyle.java)

- 自动验证通过 601 项 JUnit。新增覆盖原作颜色断点、不同病症上限、满强度封顶、可见阈值及同类部位合并。[构建日志](../build/m5/status-icons/build.log)
- 单客户端打开儒艮生存副本，GUI 缩放 2。测试驱动设置左腿烧伤 12.5、50、85，伤情经集成服务端同步。同一 HUD 火焰原图从橙色变为暗红、再偏红，清除伤势后图标消失。通过 H 打开正常医疗侧栏，选左腿时身体图及病症列表都采用同样的颜色。此趟由测试驱动准备烧伤，只验显示链路，未另跑双端及无本地图集分支。[日志](../build/m5/status-icons/client.log#L2331) · [轻伤](../build/m5/status-icons/client/screenshots/02-burn-low.png) · [中等伤势](../build/m5/status-icons/client/screenshots/03-burn-med.png) · [较重伤势](../build/m5/status-icons/client/screenshots/04-burn-high.png) · [侧栏](../build/m5/status-icons/client/screenshots/05-medical-panel-high.png) · [清除后](../build/m5/status-icons/client/screenshots/06-recovered.png)
- [HUD 复验包](../build/m5/status-icons/barotrauma-0.1.0-m5-status-icons.jar)，SHA-256 `75428de983ac9f030cb94e0d0501ee7af4272ef8d2a7a9a6293ec021b73adb4f`。测试驱动和原版图集均未打进复验包。
