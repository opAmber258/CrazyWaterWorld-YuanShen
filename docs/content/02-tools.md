# 工具与便携设备

共 24 项。[总入口与评级口径](../CONTENT_IMPLEMENTATION_PLAN.md) · [按施工批次查询](BY_BATCH.md) · [按能力查询](BY_CAPABILITY.md)。

批次顺序为基础可用、完整功能、最终验收。F4/F5 的证据范围见最后一列。原作路径相对于 Content/。A/ 指模组客户端资源，D/ 指模组数据。

## 分类总验收

[批0（5）](BY_BATCH.md#work-0-cat-2) · [批2（21）](BY_BATCH.md#work-2-cat-2) · [批3（5）](BY_BATCH.md#work-3-cat-2) · [批4（1）](BY_BATCH.md#work-4-cat-2) · [批5（2）](BY_BATCH.md#work-5-cat-2) · [批6（1）](BY_BATCH.md#work-6-cat-2) · [批7（1）](BY_BATCH.md#work-7-cat-2)

最早在第 **7** 批核齐本类 24 个 ID。逐件核工具合法持用、动力/耗材及交接。同时取得全部适用功能、合法获取、必要同步与保存的证据后方能签整类；有未决来源时保持待验。

已全部验收 0｜部分完成 5｜尚未实现 19｜待核实 0｜已批准延期或不适用 0。


<a id="gate-tool"></a>

**持工具选中有效目标**

1. 持工具选中有效目标，记录操作前后目标状态。
2. 换错误目标、松手或中断，核工况及耗材。
3. 交给同伴接着操作，核工具内部实例。

## 照明

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-flashlight"></a>`bt.flashlight`<br>**手电筒** · 工程 | 照亮离艇搜寻路线<br>可购见 trade.flashlight。制:flashlight | I2 I4 E8 | ModItems → FlashlightItem。models/item/flashlight.json、textures/item/flashlight.png | F3 / 待核实 | 核空电池和卸载后残光。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 开关、换电和离开区块后光源一致<br>**部分完成** · [逐项操作](#gate-tool)。批0核入口，批2核本型号主用途，批2对账收尾。<br>批2起，待核具体分支。型号分项 携带与放置（slots=Any,RightHand,LeftHand,Head）、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery）。型号对照 Items/Tools/tools.xml#flashlight。<br>批2 I4 · 装兼容电芯、开关照明、耗尽熄灭、退出照明、换芯保余电；另以旁观者视角验证同步和遮挡。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#flashlight。[FlashlightItem](../../src/main/java/com/opamb/barotrauma/item/FlashlightItem.java)。[StoreService](../../src/main/java/com/opamb/barotrauma/station/StoreService.java) |

## 切割采矿

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-plasma-cutter"></a>`bt.plasma_cutter`<br>**等离子切割机** · 工程 | 从矿点取得任务矿<br>起站可购 3–5 件。现有加工台路径 | I2 I4 W5 Q4 | ModItems → PlasmaCutterItem、MineralVeins。models/item/plasma_cutter.json | F4 / 待核实 | 核水下耗气、矿归属和任务记账。核资源定稿<br>[排期修订原因](SCHEDULE_CHANGES_20261211.md#c-bt-plasma-cutter) | 0→2→3 · 开局 | 采指定矿并带回船，只计本航次份额<br>**部分完成** · [逐项操作](#gate-tool)。批0核入口，批2核本型号主用途，批3对账收尾。<br>批2起，待核具体分支。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、维修／切割对象与耗材（range=150）、存取与过滤（capacity=1，maxstacksize=1；限定 items=weldingtoolfuel,oxygensource）、品质差异。独立效果 OnSuccess  施加burn 4.0。型号对照 Items/Tools/tools.xml#plasmacutter。<br>批0 · 工具内氧气耗尽、换瓶、对完好及受损船板与对空单人已验。[6.3](../ROUND_6_3_TOOL_CONSUMABLES.md)<br>批2 W5/I4 · 自然矿与任务矿分别实际切下，归属、余氧和拾取可对账；批3核危险航段交接。<br>作用状态对账：[aff.burn](08-medical.md#c-aff-burn)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#plasma_cutter。[PlasmaCutterItem](../../src/main/java/com/opamb/barotrauma/item/PlasmaCutterItem.java)、[MineralVeins](../../src/main/java/com/opamb/barotrauma/world/MineralVeins.java)。[StoreService](../../src/main/java/com/opamb/barotrauma/station/StoreService.java)。[ROUND_6_3_TOOL_CONSUMABLES](../../docs/ROUND_6_3_TOOL_CONSUMABLES.md) 单人耗材。[重复](07-recipes.md#c-craft-plasma-cutter) |

## 电气维修

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-screwdriver"></a>`bt.screwdriver`<br>**螺丝刀** · 工程 | 恢复电气设备工况<br>起站买模组铁，上艇各用 2 份加工 | I2 E5 I7 | ModItems → RepairInteractions。models/item/screwdriver.json、textures/item/screwdriver.png | F3 / 待核实 | 查实际匹配分支与错误工具反馈。核资源定稿，新档连续领料/采购实测（资源路径见实现列） | 0→2→2 · 前期 | 对照两类故障，正确目标恢复且无远程误修<br>**部分完成** · [逐项操作](#gate-tool)。批0核入口，批2核本型号主用途，批2对账收尾。<br>批2起，待核具体分支。型号分项 手持使用与命中（slots=Any,RightHand,LeftHand，range=50，reload=1.0）、品质差异。型号对照 Items/Tools/tools.xml#screwdriver。<br>批2 E5 · 在电气故障上开始、松手中止、换工具、修至可供电；机械设备拒绝。核两人同时选一设备。<br>作用状态对账：[aff.lacerations](08-medical.md#c-aff-lacerations)、[aff.bleeding](08-medical.md#c-aff-bleeding)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#screwdriver。[RepairInteractions](../../src/main/java/com/opamb/barotrauma/ship/RepairInteractions.java)。[重复](07-recipes.md#c-craft-screwdriver) |

## 船壳维修

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-welding-tool"></a>`bt.welding_tool`<br>**焊接工具** · 工程 | 封闭船壳破口<br>起站可购 3–5 件。现有加工台路径。旧终端为旧图入口 | I2 I4 H4 F3 | ModItems → WeldingToolItem。models/item/welding_tool.json、textures/item/welding_tool.png | F5 / 待核实 | 补常规采购到补漏全程。核资源定稿，新档连续领料/采购实测（资源路径见实现列） | 0→2→3 · 开局 | 同伴确认进水停止且只扣实际燃料<br>**部分完成** · [逐项操作](#gate-tool)。批0核入口，批2核本型号主用途，批3对账收尾。<br>批2起，待核具体分支。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、维修／切割对象与耗材（range=150）、存取与过滤（capacity=1，maxstacksize=1；限定 items=weldingtoolfuel,oxygensource）、品质差异。独立效果 OnSuccess  施加burn 2.5。型号对照 Items/Tools/tools.xml#weldingtool。<br>批0 H4/I4 · 已验双端补指定预置破口，单人耗罐、换罐；批2在自然伤船上对空、健康板、破口、燃料用尽各记燃料及耐久。<br>作用状态对账：[aff.burn](08-medical.md#c-aff-burn)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#welding_tool。[WeldingToolItem](../../src/main/java/com/opamb/barotrauma/item/WeldingToolItem.java)。[StoreService](../../src/main/java/com/opamb/barotrauma/station/StoreService.java)。[MissionActionPacket](../../src/main/java/com/opamb/barotrauma/network/MissionActionPacket.java)。[ROUND_DUO_FLOOD_20261209](../../docs/ROUND_DUO_FLOOD_20261209.md) 预置工具补漏。[重复](07-recipes.md#c-craft-welding-tool) |

## 机械维修

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-wrench"></a>`bt.wrench`<br>**扳手** · 工程 | 恢复机械设备工况<br>起站买模组铁，上艇各用 2 份加工 | I2 E5 I7 | ModItems → WrenchItem、RepairInteractions。models/item/wrench.json、textures/item/wrench.png | F4 / 待核实 | 核双人抢修和断手中断。核资源定稿，新档连续领料/采购实测（资源路径见实现列） | 0→2→2 · 开局 | 受损设备读数恢复，换手即停止，旁观者看见烟效变化<br>**部分完成** · [逐项操作](#gate-tool)。批0核入口，批2核本型号主用途，批2对账收尾。<br>批2起，待核具体分支。型号分项 手持使用与命中（slots=Any,RightHand,LeftHand，range=50，reload=1.0）、品质差异。型号对照 Items/Tools/tools.xml#wrench。<br>批0 E5 · 单人维修与中断见本行实机；批2 换人接修、工具离手、电气目标不适配及恢复泵／引擎输出分别核。<br>作用状态对账：[aff.blunttrauma](08-medical.md#c-aff-blunttrauma)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#wrench。[WrenchItem](../../src/main/java/com/opamb/barotrauma/item/WrenchItem.java)、[RepairInteractions](../../src/main/java/com/opamb/barotrauma/ship/RepairInteractions.java)。[ROUND_6_4_WRENCH_REPAIR](../../docs/ROUND_6_4_WRENCH_REPAIR.md) 修复。[重复](07-recipes.md#c-craft-wrench) |

## 潜水动力

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-cargoscooter"></a>`ref.cargoscooter`<br>**载货推进器** · 参考待建 | 缩短舱外往返<br>制造或商店 | I4 I5 I6 E4 I9 R2 | 未见对应注册或资源包 | F0 / A0 | 核电芯、携带负担与耗尽<br>[排期修订原因](SCHEDULE_CHANGES_20261211.md#c-ref-cargoscooter) | 2→3→5 · 中期 | 同一路段对照游速、空电和换手<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批3核本型号主用途，批5对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=RightHand+LeftHand）、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery / capacity=11，maxstacksize=32 / items=smallitem,mediumitem，excludeditems=toolbelt,toolbox,bandolier,cargoscooter,largemobilecontainer）。型号对照 Items/Jobgear/Engineer/engineer_talent_items.xml#cargoscooter。<br>批2 I4/I6 · 验空载／载货移动与转向、货槽限制、电量耗尽、交接后余电和货物；普通推进器的记录只可复用动力规则。<br>第2批验持用输入/断电停推；第3批双人交接时只推动当前持有者，载货型另比较空/满载；第5批同一品质电芯跨设备、重登余量一致。 | 参考 Items/Jobgear/Engineer/engineer_talent_items.xml#cargoscooter |
| <a id="c-ref-underwaterscooter"></a>`ref.underwaterscooter`<br>**水下推进器** · 参考待建 | 缩短舱外往返<br>制造或商店 | I4 I5 I6 E4 I9 R2 | art/models/underwater_scooter_20261112 候选，正式性待核 | F0 / 待核实 | 核电芯、携带负担与耗尽<br>[排期修订原因](SCHEDULE_CHANGES_20261211.md#c-ref-underwaterscooter) | 2→3→5 · 中期 | 同一路段对照游速、空电和换手<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批3核本型号主用途，批5对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery）。型号对照 Items/Diving/divinggear.xml#underwaterscooter。<br>批2 I4/I6 · 插电芯、启动推进、转向、停手、耗尽、换芯逐验，对照空手游速；双人交接不得给旧持有者推力。<br>第2批验持用输入/断电停推；第3批双人交接时只推动当前持有者，载货型另比较空/满载；第5批同一品质电芯跨设备、重登余量一致。 | 参考 Items/Diving/divinggear.xml#underwaterscooter。[art/models/underwater_scooter_20261112/README.md](../../art/models/underwater_scooter_20261112/README.md) |

## 工具

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-crowbar"></a>`ref.crowbar`<br>**撬棍** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量，参考加工 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得撬棍，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 手持使用与命中（slots=RightHand+LeftHand,Any，range=100，reload=1）、品质差异。型号对照 Items/Tools/tools.xml#crowbar。<br>作用状态对账：[aff.blunttrauma](08-medical.md#c-aff-blunttrauma)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | 参考 Items/Tools/tools.xml#crowbar |
| <a id="c-ref-flamer"></a>`ref.flamer`<br>**喷火器** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量，参考加工 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得喷火器，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、维修／切割对象与耗材（range=500）、存取与过滤（capacity=1，maxstacksize=1；限定 items=weldingtoolfuel,oxygensource）。独立效果 OnUse UseTarget 施加burn 1.25 / OnUse UseTarget 施加burning 2 / OnUse UseTarget 施加burn 2.5 / OnUse UseTarget 施加stun 1 / OnFailure Character 施加burn 7.5 / OnFailure Character 施加burn 5.0。型号对照 Items/Tools/tools.xml#flamer。<br>作用状态对账：[aff.burn](08-medical.md#c-aff-burn)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | 参考 Items/Tools/tools.xml#flamer |
| <a id="c-ref-flamerunique"></a>`ref.flamerunique`<br>**原型蒸汽炮** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得原型蒸汽炮，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、维修／切割对象与耗材（range=500）、存取与过滤（capacity=1，maxstacksize=1；限定 items=weldingtoolfuel,oxygensource）。独立效果 OnSuccess UseTarget 施加burn 1.5 / OnUse UseTarget 施加burn 3.0 / OnUse UseTarget 施加stun 1 / OnFailure Character 施加burn 7.5 / OnFailure Character 施加burn 5.0。型号对照 Items/Tools/tools.xml#flamerunique。<br>作用状态对账：[aff.burn](08-medical.md#c-aff-burn)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | 参考 Items/Tools/tools.xml#flamerunique |
| <a id="c-ref-incendiumfueltank"></a>`ref.incendiumfueltank`<br>**燃素燃料罐** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量，参考加工 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得燃素燃料罐，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand,LeftHand）、品质差异。型号对照 Items/Tools/tools.xml#incendiumfueltank。<br>作用状态对账：[aff.burn](08-medical.md#c-aff-burn)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | 参考 Items/Tools/tools.xml#incendiumfueltank |
| <a id="c-ref-ruinscanner"></a>`ref.ruinscanner`<br>**遗迹扫描器** · 参考待建 | 完成现场操作<br>核装备、设施、掉落或剧情投放 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得遗迹扫描器，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand,LeftHand）、回波与工作模式（powerconsumption=0，range=6000.0）。型号对照 Items/Tools/tools.xml#ruinscanner。 | 参考 Items/Tools/tools.xml#ruinscanner |
| <a id="c-ref-scope"></a>`ref.scope`<br>**步枪瞄准镜** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量，参考加工 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得步枪瞄准镜，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,LeftHand,RightHand）。型号对照 Items/Tools/tools.xml#scope。 | 参考 Items/Tools/tools.xml#scope |
| <a id="c-ref-sprayer"></a>`ref.sprayer`<br>**喷漆器** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量，参考加工 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 2→2→2 · 前期 | 通过对应入口取得喷漆器，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand+LeftHand）、装料与喷射（range=300）、存取与过滤（capacity=1，maxstacksize=1；限定 items=ethanol, paint）。型号对照 Items/Tools/tools.xml#sprayer。 | 参考 Items/Tools/tools.xml#sprayer |
| <a id="c-ref-alienflare"></a>`ref.alienflare`<br>**异星照明弹** · 参考待建 | 完成现场操作<br>参考有价格行，核站型与可购量 | I2 I4 | 未见对应注册或资源包 | F0 / A0 | 核有效目标、耗材、反馈和中断 | 7→7→7 · 后区 | 通过对应入口取得异星照明弹，按型号验证作用及重登后的状态<br>**尚未实现** · [逐项操作](#gate-tool)。批7核入口，批7核本型号主用途，批7对账收尾。<br>批7起，未建。型号分项 投掷与落点（slots=Any,RightHand,LeftHand）、光源启停（range=1000）。型号对照 Items/Tools/tools.xml#alienflare。 | 参考 Items/Tools/tools.xml#alienflare |

## 随身工具

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-flare"></a>`ref.flare`<br>**照明弹** · 参考待建 | 支持出舱携带、照明或检查<br>采购或制造 | I2 I3 I4 | 未见对应注册或资源包 | F0 / A0 | 接独立手持动作、槽位与耗材 | 2→2→2 · 前期 | 一次完整使用后换手，状态不重置<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 投掷与落点（slots=Any,RightHand,LeftHand）、光源启停（range=600）。型号对照 Items/Tools/tools.xml#flare。 | 参考 Items/Tools/tools.xml#flare |
| <a id="c-ref-glowstick"></a>`ref.glowstick`<br>**荧光棒** · 参考待建 | 支持出舱携带、照明或检查<br>采购或制造 | I2 I3 I4 | 未见对应注册或资源包 | F0 / A0 | 接独立手持动作、槽位与耗材 | 2→2→2 · 前期 | 一次完整使用后换手，状态不重置<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 投掷与落点（slots=Any,RightHand,LeftHand）、光源启停（range=400）。型号对照 Items/Tools/tools.xml#glowstick。 | 参考 Items/Tools/tools.xml#glowstick |
| <a id="c-ref-handheldstatusmonitor"></a>`ref.handheldstatusmonitor`<br>**手持式状态监测器** · 参考待建 | 支持出舱携带、照明或检查<br>采购或制造 | I2 I3 I4 | 未见对应注册或资源包 | F0 / A0 | 接独立手持动作、槽位与耗材 | 2→2→2 · 前期 | 一次完整使用后换手，状态不重置<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand,LeftHand）。型号对照 Items/Jobgear/Mechanic/mechanic_talent_items.xml#handheldstatusmonitor。 | 参考 Items/Jobgear/Mechanic/mechanic_talent_items.xml#handheldstatusmonitor |
| <a id="c-ref-lightcomponent"></a>`ref.lightcomponent`<br>**光学组件** · 参考待建 | 支持出舱携带、照明或检查<br>采购或制造 | I2 I3 I4 | 未见对应注册或资源包 | F0 / A0 | 接独立手持动作、槽位与耗材 | 2→2→2 · 前期 | 一次完整使用后换手，状态不重置<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 光源启停、携带与放置（slots=Any,RightHand,LeftHand）、并入机器的输入输出。型号对照 Items/Electricity/signalitems.xml#lightcomponent。 | 参考 Items/Electricity/signalitems.xml#lightcomponent |
| <a id="c-ref-toolbox"></a>`ref.toolbox`<br>**仓储箱** · 参考待建 | 支持出舱携带、照明或检查<br>采购或制造 | I2 I3 I4 | 未见对应注册或资源包 | F0 / A0 | 接独立手持动作、槽位与耗材 | 2→2→2 · 前期 | 一次完整使用后换手，状态不重置<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 手持使用与命中（slots=RightHand,LeftHand，range=50，reload=1）、存取与过滤（capacity=12，maxstacksize=32；限定 items=smallitem）。型号对照 Items/Tools/tools.xml#toolbox。<br>作用状态对账：[aff.blunttrauma](08-medical.md#c-aff-blunttrauma)、[aff.stun](08-medical.md#c-aff-stun)；效果本体与来源分别签收。 | 参考 Items/Tools/tools.xml#toolbox |

## 探测工具

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-handheldsonar"></a>`ref.handheldsonar`<br>**手持声呐** · 参考待建 | 离艇定位和返航<br>商店或制造 | I2 I4 N3 | 未见对应注册或资源包 | F0 / A0 | 核目标标识、发射源和电耗 | 2→2→2 · 中期 | 离艇后两人能定位同一目标，关闭后提示撤销<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand,LeftHand）、回波与工作模式（powerconsumption=10，range=6000.0）、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery）。型号对照 Items/Tools/tools.xml#handheldsonar。 | 参考 Items/Tools/tools.xml#handheldsonar |
| <a id="c-ref-sonarbeacon"></a>`ref.sonarbeacon`<br>**声呐信标** · 参考待建 | 离艇定位和返航<br>商店或制造 | I2 I4 N3 | 未见对应注册或资源包 | F0 / A0 | 核目标标识、发射源和电耗 | 2→2→2 · 中期 | 离艇后两人能定位同一目标，关闭后提示撤销<br>**尚未实现** · [逐项操作](#gate-tool)。批2核入口，批2核本型号主用途，批2对账收尾。<br>批2起，未建。型号分项 携带与放置（slots=Any,RightHand,LeftHand）、光源启停（powerconsumption=10，range=50）、面板输入与反馈、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery）。型号对照 Items/Tools/tools.xml#sonarbeacon。 | 参考 Items/Tools/tools.xml#sonarbeacon |

## 便携排水

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-portablepump"></a>`ref.portablepump`<br>**便携式水泵** · 参考待建 | 在无固定泵舱临时排水<br>制造或站内购买 | I2 F5 E4 M8 | 未见对应注册或资源包 | F0 / A0 | 核放置、供电和收起<br>[排期修订原因](SCHEDULE_CHANGES_20261211.md#c-ref-portablepump) | 3→6→6 · 中期 | 转舱后只有新位置水量下降<br>**尚未实现** · [逐项操作](#gate-tool)。批3核入口，批6核本型号主用途，批6对账收尾。<br>批3起，未建。型号分项 泵流量与启停（powerconsumption=60.0，minvoltage=0.3，maxflow=500）、并入机器的输入输出、携带与放置（slots=Any,RightHand,LeftHand）、存取与过滤（capacity=1，maxstacksize=1；限定 items=mobilebattery）。独立效果 OnFailure Character 施加stun 4 / OnFailure Character 施加electricshock 60 / OnFailure Character 施加burn 5。型号对照 Items/Jobgear/Mechanic/mechanic_talent_items.xml#portablepump。<br>作用状态对账：[aff.stun](08-medical.md#c-aff-stun)、[aff.electricshock](08-medical.md#c-aff-electricshock)、[aff.burn](08-medical.md#c-aff-burn)；效果本体与来源分别签收。 | 参考 Items/Jobgear/Mechanic/mechanic_talent_items.xml#portablepump |

## 现场救险

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-ref-extinguisher"></a>`ref.extinguisher`<br>**灭火器** · 参考待建 | 处置舱内突发危险<br>站内补给或制造 | I2 I4 F10 | 未见对应注册或资源包 | F0 / A0 | 核作用范围与耗尽 | 4→4→4 · 后期 | 处理后现场危险消退，空件无效果<br>**尚未实现** · [逐项操作](#gate-tool)。批4核入口，批4核本型号主用途，批4对账收尾。<br>批4起，未建。型号分项 携带与放置（slots=RightHand+LeftHand）、维修／切割对象与耗材（range=500）。独立效果 OnUse UseTarget 降低burning 15.0。型号对照 Items/Tools/tools.xml#extinguisher。 | 参考 Items/Tools/tools.xml#extinguisher |
