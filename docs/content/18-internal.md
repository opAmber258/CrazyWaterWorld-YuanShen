# 工程、调试与历史内容

共 30 项。[总入口与评级口径](../CONTENT_IMPLEMENTATION_PLAN.md) · [按施工批次查询](BY_BATCH.md) · [按能力查询](BY_CAPABILITY.md)。

批次顺序为基础可用、完整功能、最终验收。F4/F5 的证据范围见最后一列。原作路径相对于 Content/。A/ 指模组客户端资源，D/ 指模组数据。

## 分类总验收

[批0（29）](BY_BATCH.md#work-0-cat-18) · [批2（27）](BY_BATCH.md#work-2-cat-18) · [批3（4）](BY_BATCH.md#work-3-cat-18)

最早在第 **3** 批核齐本类 30 个 ID。逐件核发行隔离、兼容与迁移。同时取得全部适用功能、合法获取、必要同步与保存的证据后方能签整类；有未决来源时保持待验。

已全部验收 0｜部分完成 29｜尚未实现 1｜待核实 0｜已批准延期或不适用 0。


<a id="gate-internal"></a>

**在列明的工程或兼容入口触发**

1. 在列明的工程或兼容入口触发，记录预期效果。
2. 正常战役核发行隔离；旧档重入时无额外产物。

<a id="gate-fx"></a>

**在该触发场景检查表现、状态起止与强度**

1. 在该触发场景检查表现、状态起止与强度。
2. 重入及切视角后无叠加或残留，必要时补对端视角。

<a id="gate-ent"></a>

**在指定测试／历史入口生成本实体**

1. 在指定测试／历史入口生成本实体，核交互与结束。
2. 正式航程无调试投放，旧档载入可清理。

## 内部或非主线

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-bt-67"></a>`bt.67`<br>**纪念品 67** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/67.json、textures/item/67.png | F1 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#67。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-advanced-balloon-dummy-station"></a>`bt.advanced_balloon_dummy_station`<br>**训练气球充气台（高级版）** · 工程 | 保留调试、彩蛋或旧档对应物<br>训练/调试设施，仅列训练场景来源，正式首航无补给需求 | B1 B4 | ModBlocks → ModBlocks。blockstates/advanced_balloon_dummy_station.json、models/item/advanced_balloon_dummy_station.json | F2 / 待核实 | 查调用方与发行隔离。核资源定稿 | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)#advanced_balloon_dummy_station。[ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)。[ShipyardPalette](../../src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java)。[移除](07-recipes.md#c-craft-advanced-balloon-dummy-station) |
| <a id="c-bt-advanced-training-dummy-station"></a>`bt.advanced_training_dummy_station`<br>**训练人偶充气台（高级版）** · 工程 | 保留调试、彩蛋或旧档对应物<br>训练/调试设施，仅列训练场景来源，正式首航无补给需求 | B1 B4 | ModBlocks → ModBlocks。blockstates/advanced_training_dummy_station.json、models/block/advanced_training_dummy_station.json、models/item/advanced_training_dummy_station.json | F2 / 待核实 | 查调用方与发行隔离。核资源定稿 | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)#advanced_training_dummy_station。[ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)。[ShipyardPalette](../../src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java)。[移除](07-recipes.md#c-craft-advanced-training-dummy-station) |
| <a id="c-bt-balloon-dummy-station"></a>`bt.balloon_dummy_station`<br>**训练气球充气台** · 工程 | 保留调试、彩蛋或旧档对应物<br>训练/调试设施，仅列训练场景来源，正式首航无补给需求 | B1 B4 | ModBlocks → ModBlocks。blockstates/balloon_dummy_station.json、models/item/balloon_dummy_station.json | F2 / 待核实 | 查调用方与发行隔离。核资源定稿 | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)#balloon_dummy_station。[ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)。[ShipyardPalette](../../src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java)。[移除](07-recipes.md#c-craft-balloon-dummy-station) |
| <a id="c-bt-brightness-debugger"></a>`bt.brightness_debugger`<br>**深海亮度调节器** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/brightness_debugger.json、textures/item/brightness_debugger.png | F2 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#brightness_debugger。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-condition-tool"></a>`bt.condition_tool`<br>**耐久调节器** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/condition_tool.json、textures/item/condition_tool.png | F2 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#condition_tool。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-cpu-6700x3d"></a>`bt.cpu_6700x3d`<br>**6700X3D 处理器** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核，船厂需符合船块/设备筛选并有物品图标 | B1 B4 | ModBlocks → ModBlocks。blockstates/cpu_6700x3d.json、models/block/cpu_6700x3d.json、models/item/cpu_6700x3d.json、textures/item/cpu_6700x3d.png | F1 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)#cpu_6700x3d。[ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)。[ShipyardPalette](../../src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java) |
| <a id="c-bt-cthulhu-trigger"></a>`bt.cthulhu_trigger`<br>**克苏鲁的注视触发器** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/cthulhu_trigger.json、textures/item/cthulhu_trigger.png | F2 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#cthulhu_trigger。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-deep-permit"></a>`bt.deep_permit`<br>**深潜许可** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/deep_permit.json、textures/item/deep_permit.png | F1 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#deep_permit。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-medical-debugger"></a>`bt.medical_debugger`<br>**医疗调试器** · 工程 | 保留调试、彩蛋或旧档对应物<br>常规入口待核 | B1 B4 | ModItems → ModItems。models/item/medical_debugger.json、textures/item/medical_debugger.png | F2 / 待核实 | 查调用方与发行隔离。查生成/装配或补常规来源。核资源定稿（资源路径见实现列） | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java)#medical_debugger。[ModItems](../../src/main/java/com/opamb/barotrauma/registry/ModItems.java) |
| <a id="c-bt-training-dummy-station"></a>`bt.training_dummy_station`<br>**训练人偶充气台** · 工程 | 保留调试、彩蛋或旧档对应物<br>训练/调试设施，仅列训练场景来源，正式首航无补给需求 | B1 B4 | ModBlocks → ModBlocks。blockstates/training_dummy_station.json、models/block/training_dummy_station.json、models/item/training_dummy_station.json | F2 / 待核实 | 查调用方与发行隔离。核资源定稿 | 0→2→2 · 开局 | 对应测试档可识别，新战役不误发<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)#training_dummy_station。[ModBlocks](../../src/main/java/com/opamb/barotrauma/registry/ModBlocks.java)。[ShipyardPalette](../../src/main/java/com/opamb/barotrauma/client/ShipyardPalette.java)。[移除](07-recipes.md#c-craft-training-dummy-station) |

## 非主线效果

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-effect-cthulhu-colour"></a>`effect.cthulhu_colour`<br>**星之彩** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_colour | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_colour |
| <a id="c-effect-cthulhu-dream"></a>`effect.cthulhu_dream`<br>**梦境漂移** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_dream | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_dream |
| <a id="c-effect-cthulhu-fisheye"></a>`effect.cthulhu_fisheye`<br>**鱼眼凝视** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_fisheye | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_fisheye |
| <a id="c-effect-cthulhu-flat"></a>`effect.cthulhu_flat`<br>**平面凝视** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_flat | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_flat |
| <a id="c-effect-cthulhu-kaleido"></a>`effect.cthulhu_kaleido`<br>**万花筒** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_kaleido | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_kaleido |
| <a id="c-effect-cthulhu-ripple"></a>`effect.cthulhu_ripple`<br>**时间涟漪** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_ripple | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_ripple |
| <a id="c-effect-cthulhu-static"></a>`effect.cthulhu_static`<br>**静电噪点** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_static | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_static |
| <a id="c-effect-cthulhu-whisper"></a>`effect.cthulhu_whisper`<br>**深渊低语** · 工程 | 隔离历史视觉实验<br>调试入口待核 | B1 U5 | ModEffects#cthulhu_whisper | F1 / 待核实 | 核着色器恢复与正式构建隔离 | 0→2→2 · 开局 | 效果结束后画面复原，正常航程不误触<br>**部分完成** · [逐项操作](#gate-fx)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEffects](../../src/main/java/com/opamb/barotrauma/registry/ModEffects.java)#cthulhu_whisper |

## 实体配套

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-entity-advanced-balloon-dummy"></a>`entity.advanced_balloon_dummy`<br>**高级训练气球** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#advanced_balloon_dummy | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#advanced_balloon_dummy |
| <a id="c-entity-advanced-training-dummy"></a>`entity.advanced_training_dummy`<br>**高级训练人偶** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#advanced_training_dummy | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#advanced_training_dummy |
| <a id="c-entity-balloon-dummy"></a>`entity.balloon_dummy`<br>**训练气球** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#balloon_dummy | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#balloon_dummy |
| <a id="c-entity-coilgun-bolt"></a>`entity.coilgun_bolt`<br>**弹道事件实体** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#coilgun_bolt | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#coilgun_bolt |
| <a id="c-entity-coilgun-interaction"></a>`entity.coilgun_interaction`<br>**岗位交互实体** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#coilgun_interaction | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#coilgun_interaction |
| <a id="c-entity-training-dummy"></a>`entity.training_dummy`<br>**训练人偶** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#training_dummy | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#training_dummy |
| <a id="c-entity-vessel"></a>`entity.vessel`<br>**旧艇实体** · 工程 | 支撑既有原型或训练场景<br>配套逻辑或测试场 | B1 B4 | ModEntities#vessel | F1 / 待核实 | 核实际调用点、清场和旧档兼容 | 0→2→2 · 开局 | 离开测试场后无孤儿实体或存档报错<br>**部分完成** · [逐项操作](#gate-ent)。批0核入口，批2核本型号主用途，批2对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [ModEntities](../../src/main/java/com/opamb/barotrauma/registry/ModEntities.java)#vessel |

## 既有模板

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-nbt-dugong-build-20261122"></a>`nbt.dugong_build_20261122`<br>**历史艇样本 dugong_build_20261122** · 工程 | 回归船体读档<br>模板文件，查调用者 | H1 Y4 R5 | D/structures/dugong_build_20261122.nbt | F1 / 待核实 | 核与普通新档的隔离 | 0→3→3 · 开局 | 导入后船体和库存一致，不替换默认艇<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批3核本型号主用途，批3对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [D/structures/dugong_build_20261122.nbt](../../src/main/resources/data/barotrauma/structures/dugong_build_20261122.nbt) |
| <a id="c-nbt-dugong-custom-20261117"></a>`nbt.dugong_custom_20261117`<br>**历史艇样本 dugong_custom_20261117** · 工程 | 回归船体读档<br>模板文件，查调用者 | H1 Y4 R5 | D/structures/dugong_custom_20261117.nbt | F1 / 待核实 | 核与普通新档的隔离 | 0→3→3 · 开局 | 导入后船体和库存一致，不替换默认艇<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批3核本型号主用途，批3对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [D/structures/dugong_custom_20261117.nbt](../../src/main/resources/data/barotrauma/structures/dugong_custom_20261117.nbt) |
| <a id="c-nbt-starter-sub"></a>`nbt.starter_sub`<br>**历史艇样本 starter_sub** · 工程 | 回归船体读档<br>模板文件，查调用者 | H1 Y4 R5 | D/structures/starter_sub.nbt | F1 / 待核实 | 核与普通新档的隔离 | 0→3→3 · 开局 | 导入后船体和库存一致，不替换默认艇<br>**部分完成** · [逐项操作](#gate-internal)。批0核入口，批3核本型号主用途，批3对账收尾。 各操作待逐项核签；已知证据仅覆盖本行所引场景。 | [D/structures/starter_sub.nbt](../../src/main/resources/data/barotrauma/structures/starter_sub.nbt) |

## 待补验收对象

| 内容 ID · 中文名称 | 玩法用途 · 获取方式 | 能力 | 当前实现 | 功能 / 美术 | 待补内容 | 基础→完整→验收 · 游戏进度 | 玩家完成条件 · 分项状态与批次 | 证据 |
|---|---|---|---|---|---|---|---|---|
| <a id="c-plan-feedback-packet"></a>`plan.feedback.packet`<br>**双端大艇性能样本** · 规划缺项 | 区分双端大艇性能样本的触发与恢复<br>故障、操作或回归场景 | U5 B5 B6 | 未见模组实现 | F0 / — | 核既有反馈覆盖，避免重复提示 | 2→3→3 · 前期 | 同一状态只提示一次，解除后清除。保留双端记录<br>**尚未实现** · [逐项操作](#gate-internal)。批2核入口，批3核本型号主用途，批3对账收尾。 各操作均待建。 | [COOP_SYSTEM_CONSTRUCTION](../../docs/COOP_SYSTEM_CONSTRUCTION.md) B5 B6 |
