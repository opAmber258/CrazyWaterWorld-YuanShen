# 精神错乱（Psychosis）初步效果与开发者精神病编辑器规划

> **状态**：M1+M2 增强版（10 通道 + 10 套零撞车预设 + 编辑器高亮/悬停提示）已完成并验收通过（2026-12-11 移除非必需的独立演示地图）；M3 医疗病症并网与 M4/M5 生态叙事待后续展开
> **M1+M2 历史基线**：`main` @ `c359d81`（PR #126，协议 `PROTOCOL = "79"`，本批次零协议变更）。参考原作《潜渊症》`psychosis` 机制精神，结合 3D 第一人称 Minecraft 与本模组现有底座定制。
> **核心约束**：创造模式「开发者工具」页签（`ModCreativeTabs.DEV`）仅新增 **1 件统一入口物品** `psychosis_editor`（精神病编辑器），遵循 [.mex/patterns/developer-tools.md](../.mex/patterns/developer-tools.md) 与 [docs/GUI_SCALING_CONVENTION.md](GUI_SCALING_CONVENTION.md)。

---

### 雪茄（协议 83，2026-12-21）

- 编辑器预设下方显示本人精神抗性点数与实际减免率，打开时服务端回传最新医疗快照，点数变化时继续同步。750 到 1000 点时均显示 75.0%，748 点显示 74.8%。多人环境两端使用协议 83。
- 第一人称空闲持有时沿用原版 item/generated 的变换，不额外绘制手掌。第一人称右手使用时握点向右后方靠近镜头，握点额外向右平移雪茄 16×16 贴图的 2 个像素长度（按第一人称模型缩放换算），雪茄向竖直方向回正 8°，尾端接近画面右缘，颤抖时允许略微出画，燃烧端朝左前方，左手镜像。第一人称手掌、袖子和物品共用颤抖变换，第三人称物品跟随手臂。松手后检查回正和余颤。
- 以吐烟瞬间的玩家视线为轴，初速度夹角不超过 45° 的粒子在无阻挡环境下的位移放大到 2 倍，其余方向为 1.5 倍。碰撞仍然截断位移，寿命和数量不变。

- 主创造页签或 `/give @s barotrauma:cigar`。右键连续使用，每满 20 刻固定消耗 1 点耐久、增加 25 点抗性，服务端通知本人按 5 个百分点治疗现有编辑器强度，锁定自衰不阻止治疗。未新增正式精神错乱病症。创造模式每秒清伤病时保留并衰减抗性。
- 30 点为完整贴图，11–29 点为燃烧 1，1–10 点为燃烧 2。可用 `/give @s barotrauma:cigar{Damage:19}` 和 `/give @s barotrauma:cigar{Damage:29}` 测跨档与耗尽。耗尽时触发吐烟并播放短促熄灭声。
- 第一、三人称分别验左右手，确认物品栏方向不变。长按 1 秒起颤，5 秒最大，松手立即回正，1 秒降幅后轻颤 1 秒。2 秒内松手吐 2 粒，1 秒内散尽。15 秒达到上限，3 秒喷 720 粒，松手后 8 秒内消散。在 5×3×5 密室观察遮挡、碰墙和抬升。抗性仍每秒自然扣 2 点。
- 验证入口：CigarEffectsTest、MentalResistanceTest。服务端发 CigarPacket，治疗仅发本人，吐烟发本人和跟踪者。客户端按单次时长模拟粒子。

### 精神抗性（服务端数值，2026-12-21）

生存模式下，权限 2 玩家用 `/barotrauma medical resistance 1000` 增加点数，省略数字即可查询。多次增加共用 1000 点上限。每个医疗秒扣 2 点，最低为零。减免率取点数除以 1000 和 75% 中的较小值，按连续比例换算。满点 125 秒后仍为 75%，第 126 秒为 74.8%，第 500 秒归零。
新增精神错乱应经过 `AfflictionContainer.resistedPsychosisDelta`。服务端病症和致病物品尚未接入，客户端调试器直接指定的强度不受影响。沿用医疗容器的存档、清理和暂停规则。

## 一、设计定位与核心原则

《潜渊症》中精神错乱（Psychosis）最迷人的地方在于：**它本身不直接扣血致死，而是通过“只对你自己生效的局部世界谎言”，动摇你的感官信任，诱使你做出荒唐或致命的误操作**（对着干舱狂抽水、误关反应堆、朝空海开炮、怀疑队友偷偷开了气闸）。

移植到 3D 第一人称 Minecraft 后，围绕以下四条原则设计初版效果：

1. **纯客户端感官欺骗（Local Client Deception）**：所有幻觉（假水、假烟火、假声纳、假裂纹、假音效、余光黑影）**绝不改动**服务端方块、真实流体场（`ShipFluidField`）、真实电网（`PowerGrid`）或真实船壳耐久；联机时同船队友看到的船舱一切正常。
2. **强度分段 + 导演器节奏（Director Pacing）**：避免全屏噪音轰炸。由客户端 `PsychosisDirector` 根据当前精神错乱值（`0%–100%`）控制幻觉类型解锁、触发频率、并发上限与呼吸间隔，形成“疑神疑鬼 → 难辨真假 → 认知崩塌”的递进张力。
3. **所见即所调的编辑器闭环**：开发者无需等待随机概率或手动堆叠病症，在**精神病编辑器**里可实时拖动强度、切换预设、开关单个幻觉通道、调细粒度参数，并点击**「立即触发一次」**当场验证演出效果。
4. **复用现有底座、遵守既有红线**：复用现有水面、烟雾、声纳、裂纹、音效与后处理管线；与 `cthulhu_gaze` / 倒地模糊和平共存（不抢 `PostChain`）；登出/切维/停服零状态残留。

---

## 二、精神错乱阶段与初步效果清单

精神错乱值区间 **`0.0 – 100.0`**（默认激活阈值 `10.0`，自然衰减速率可配置；编辑器支持一键**锁定强度**方便实机调参）。

### 阶段总览

| 强度区间 | 心理阶段 | 解锁的幻觉通道 | 核心体验目标 |
|---|---|---|---|
| **0% – 10%** | 潜伏期 | 仅偶发极轻心跳/耳鸣底噪 | 几乎无感，作为触发缓冲带 |
| **10% – 35%** | 轻度疑神 | **假音效**、轻微镜头/暗角呼吸 | “刚才是不是有人开了后面的舱门？” |
| **35% – 70%** | 中度幻象 | **假进水**、**假烟雾火光**、**假声纳回波**、**假系统警报** | 潜艇真实故障的“以假乱真”冒充 |
| **70% – 100%** | 重度崩塌 | **余光黑影（转头即逝）**、**假船壳裂纹**、**幻听字幕/轻度 UI 错乱**、深度视觉畸变 | 强烈压迫感与 3D 心理恐怖高潮 |

### 8 个初步幻觉通道详解

| # | 通道 ID | 表现内容（3D 第一人称特化） | 复用的现有模组底座 | 真实感细节 / 破绽设计 |
|---|---|---|---|---|
| 1 | `phantom_audio` | 在玩家背后或邻舱播放定点 3D 假音效：舱门开合、铁梯脚步、低氧滴滴声、反应堆警报、低沉金属敲击舱壁声 | [ModSounds.java](../src/main/java/com/opamb/barotrauma/registry/ModSounds.java)（`DOOR_TOGGLE` / `LADDER_CLIMB` / `LOW_OXYGEN_BEEP` / `REACTOR_ALARM`）+ 少量新增轻量化低语/敲壳音效 | 音源刻意偏移到玩家视野后方 4~10 格，逼人频繁回头 |
| 2 | `phantom_flood` | 在玩家所在或相邻舱室叠加**虚拟水面盒子**（只渲染水面波纹与折射，不施加真实浮力与溺水伤害），水位在几秒内快速上涨后维持片刻，再悄然退去 | [ShipWaterRenderer.java](../src/main/java/com/opamb/barotrauma/client/ShipWaterRenderer.java) / [ShipWaterSnapshots.java](../src/main/java/com/opamb/barotrauma/client/ShipWaterSnapshots.java) 客户端叠层 | 玩家冲过去开排水泵会发现抽不掉，且队友走过“水里”毫无反应 |
| 3 | `phantom_fire_smoke` | 在附近接线盒、反应堆或墙角刷出仅本机可见的浓烟与橙红电火花/假火光粒子 | [DeviceSmokeParticle.java](../src/main/java/com/opamb/barotrauma/client/DeviceSmokeParticle.java) + 原版火焰/火花粒子 | 无真实灼烧伤害；靠近到 2 格内或持续 5~10 秒后瞬间烟消云散 |
| 4 | `phantom_sonar` | 打开声纳/导航终端时，在真实点云之上额外渲染 1~3 个缓慢逼近船体的“幽灵巨兽”回波群与局部噪点畸变 | [ClientSonarCache.java](../src/main/java/com/opamb/barotrauma/sonar/ClientSonarCache.java) / `SonarRenderer` 渲染阶段叠加 | 假目标只存于客户端渲染层，无法作为真实自动驾驶锁定目标，贴近船壳时凭空消失 |
| 5 | `phantom_alarm` | 短暂触发 2~4 秒假反应堆熔毁警报声 + 屏幕顶部/边缘微弱红闪警告条 | `ModSounds.REACTOR_ALARM` + 客户端 HUD 叠层 | 切到反应堆面板查看温度一切正常 |
| 6 | `peripheral_shadow` | **3D 招牌演出**：在玩家视野左右余光区（偏离准星 `38°–68°`、距离 `5–14` 格的可通行格）生成低透明度短暂残影；不画红色眼光或突发特写 | 独立客户端 `PeripheralShadowRenderer`（不生成服务端实体，零物理碰撞） | **转头即逝机制**：一旦玩家准星与黑影夹角 `< 18°` 持续超过 `0.15s`，黑影立刻以烟散/残影消退，或极低概率在视野外下个拐角再现 |
| 7 | `phantom_breach` | 在附近船壳内壁叠画假裂纹贴花并喷射细微假水雾粒子，制造“船壳快碎了”的错觉 | [HullDamageRenderer.java](../src/main/java/com/opamb/barotrauma/client/HullDamageRenderer.java) 裂纹渲染层叠加 | 焊枪对着空焊无耐久反馈；玩家离开视野后消失 |
| 8 | `visual_and_whisper` | 柔和的脉动暗角、轻微镜头呼吸滚转（`≤ 0.65°`）与动作栏偶发“自我怀疑短句”（设备异常、记忆错位，不使用“别回头”或“还有别人”这类直白威胁） | `ViewportEvent` 镜头钩子 + 客户端 HUD + 与 [CthulhuGazeClient.java](../src/main/java/com/opamb/barotrauma/client/CthulhuGazeClient.java) 互斥协同 | 绝不强抢 `PostChain`；若当前正在播放克苏鲁注视或倒地模糊，自动退让仅保留轻度镜头与幻听 |

---

## 三、开发者菜单「精神病编辑器」设计（核心要求）

### 1. 入口与注册规范

- **物品注册**：`ModItems.PSYCHOSIS_EDITOR`（注册名 `barotrauma:psychosis_editor`，16×16 专属像素图标：神经波形/裂纹大脑监视器风格）。
- **创造模式页签**：**仅加入** `ModCreativeTabs.DEV`（[ModCreativeTabs.java](../src/main/java/com/opamb/barotrauma/registry/ModCreativeTabs.java) 的「开发者工具」页签），与 `MEDICAL_DEBUGGER`、`BRIGHTNESS_DEBUGGER`、`CTHULHU_TRIGGER` 并列，不污染主页签。
- **物品操作**：
  - **普通右键**：在 `level.isClientSide` 下经 `DistExecutor` 打开 `PsychosisEditorScreen`（严格避免服务端类加载）。
  - **Shift + 右键**：快捷切换「幻觉总开关（静音/恢复）」，便于实机对比与录屏。
- **权限与安全**：
  - 仅创造模式玩家或权限 `≥ 2` 的管理员可编辑；生存无权限玩家右键提示拒绝。
  - 若后续并入 `AfflictionContainer`，须在 `MedicalEvents` 增加 `carriesPsychosisEditor(player)` 豁免（与 `carriesMedicalDebugger` 一致），防止创造模式每秒自动清空病症。

### 2. 编辑器界面布局（`PsychosisEditorScreen extends ScaledScreen`）

严格遵循 [docs/GUI_SCALING_CONVENTION.md](GUI_SCALING_CONVENTION.md)，继承 `ScaledScreen`，基准设计尺寸为 **`580 × 350`**，基类统一完成 `0.30–1.50` 等比缩放与鼠标反算（兼容 3x/4x 高 GUI Scale）。

```text
+----------------------------------------------------------------------------------+
| [精神病编辑器 / Psychosis Editor]   强度: [========●-------] 62%  [锁定自衰: 开]   |
| 档位: [0% 清空] [25% 轻] [55% 中] [85% 重] [100% 满]  | 预设: [疑神][幽灵水][深渊] |
+----------------------------------------+-----------------------------------------+
| 幻觉通道矩阵（可滚动列表）               | 导演监视器（Director Monitor）           |
| -------------------------------------- | --------------------------------------- |
| [✓] 1. 假音效         权重[===●--] [▶] | 总开关: [运行中]   频率倍率: [==●--] 1.5x |
|     子项: [✓门][✓梯][✓警报][✓敲壳]      | 并发上限: [ 3 ]   下次自动触发: 4.2s     |
| [✓] 2. 假进水         水位[===●--] [▶] | --------------------------------------- |
|     持续: 8s   范围: 当前舱室           | 当前活跃幻觉（2 / 3）:                   |
| [✓] 3. 假火与浓烟     密度[==●---] [▶] |  • 假进水 (舱#4, 水位1.1m)  剩5.4s  [×] |
| [✓] 4. 假声纳回波     数量[ 2  ]   [▶] |  • 余光黑影 (左侧 48°, 7m)  剩3.1s  [×] |
| [✓] 5. 假系统警报     权重[==●---] [▶] | --------------------------------------- |
| [✓] 6. 余光黑影       夹角[45°]    [▶] | 兼容状态:                               |
|     转头消失延迟: 0.15s                 |  PostChain: 空闲（可启用微扰）           |
| [✓] 7. 假船壳裂纹     权重[==●---] [▶] |  联机隔离: 仅本机渲染（队友不可见）      |
| [✓] 8. 视觉与幻听     强度[===●--] [▶] | --------------------------------------- |
|                                        | [随机触发一轮] [清空活跃幻觉] [重置默认]  |
+----------------------------------------+-----------------------------------------+
```

### 3. 编辑器核心交互能力

1. **即时单点测试（`[▶]` 按钮）**：每个幻觉通道右侧都有独立的「立即触发一次」按钮——点下即关闭或半透明折叠界面（可选“触发后收起面板”勾选框），立刻在眼前演示该幻觉，无需等随机冷却。
2. **参数实时生效与热调**：
   - 全局：`强度 (0–100)`、`锁定自衰`、`导演器频率倍率 (0.25× – 4.0×)`、`最大并发幻觉数 (1 – 6)`、`触发后自动关闭面板`。
   - 通道级：独立启用开关、触发权重、持续时长，以及关键个性参数（如假进水水位高度、假声纳目标数量、余光黑影消失视角阈值）。
3. **内置 10 套零撞车一键情景预设**（当前交付规格，分页每页 5 套；初版草案为 5 套、压测 `2.5×`，现已扩展为 10 套、详见第 7.1 节）：
   - 第 1 页：`CLEAR`（`0%`，清场并恢复默认通道权重）、`SUSPICION`（`28%`，轻度疑神）、`INSTRUMENT_DRIFT`（`45%`，纯工业零灵异）、`ELECTRICAL_FAULT`（`50%`，电气疑云）、`SONAR_CONTACTS`（`58%`，声纳疑影）。
   - 第 2 页：`GHOST_FLOOD`（`70%`，幽灵进水夜）、`CASCADE_DRILL`（`82%`，故障连锁）、`ABYSSAL_GAZE`（`88%`，深渊窥视）、`DECAY_CYCLE`（`88%→0%`，自然退潮演练）、`STRESS_TEST`（`100%`，频率 `3.5×`、并发 `5`、十通道全开）。
4. **参数导出（开发便利）**：提供「复制当前配置 JSON」按钮到剪贴板，调出手感最佳的权重和曲线后可直接粘回代码默认常量。

---

## 四、技术架构与系统接缝

```mermaid
flowchart LR
    Editor["PsychosisEditorScreen\n(ScaledScreen / 开发者工具)"]
    State["PsychosisClientState\n(强度 / 通道配置 / 活跃实例列表)"]
    Director["PsychosisDirector\n(每 tick 推进寿命 / 随机抽取 / 限流)"]

    Editor -->|"实时修改 / 手动触发"| State
    State --> Director

    Director --> Audio["PhantomAudioEffect\n(3D 偏移假音效)"]
    Director --> Water["PhantomFloodOverlay\n(注入 ShipWaterRenderer 只读叠层)"]
    Director --> Smoke["PhantomSmokeSpawner\n(局部客户端粒子)"]
    Director --> Sonar["PhantomSonarOverlay\n(注入 SonarRenderer 假回波)"]
    Director --> Shadow["PeripheralShadowRenderer\n(余光黑影 + 视线夹角消散)"]
    Director --> Crack["PhantomBreachOverlay\n(注入 HullDamageRenderer 裂纹)"]
    Director --> Visual["PsychosisVisualHooks\n(镜头微扰 / 幻听HUD / PostChain让权)"]
```

### 关键工程约束

- **零破坏接入**：
  - **M1 / M2 阶段（纯本地实验切片）**：所有幻觉与编辑器参数均为客户端本地调试状态（类似 `BrightnessDebuggerScreen` 模式），**不需要改动 `ModNetwork.PROTOCOL`（保持当前基线 `"79"`）**，也不会在存档写入脏数据。
  - **M3 阶段（接入医疗病症与联机同步）**：在 `AfflictionType` 注册 `PSYCHOSIS` 并追加 `PsychosisEditorPacket` 到 `ModNetwork.register()` 末尾，协议号按 M3 实施时的当前基线递增（基于当前 `"79"` 起跳），服务端统一校验 `isCreative() || hasPermissions(2)`。
- **生命周期与防泄漏（PR #117 审计红线）**：
  - `PsychosisClientState` 在 `ClientPlayerNetworkEvent.LoggingOut`、切换维度、客户端停服时必须调用 `clearAll()`，清空所有活跃幻觉实例、虚拟水盒与黑影缓存。
  - 活跃幻觉列表强制有界（硬上限 `≤ 8`），每 tick 过期即剔除，无常驻区块或实体强引用。
- **`PostChain` 协同规范（遵守 `cthulhu-post-processing.md`）**：
  - 启动视觉后处理前检查 `gameRenderer.currentEffect()`，若正被 `cthulhu_gaze` 或倒地模糊占用则礼让跳过，卸载时仅在 `currentEffect() == ourChain` 时关闭。

---

## 五、建议分阶段落地路线

为了尽快在游戏里玩到直观效果并逐步打磨细节，建议拆成 3 个小里程碑：

### M1：开发者编辑器骨架 + 首发 3 项核心幻觉（最快可玩切片）
- 注册 `ModItems.PSYCHOSIS_EDITOR` 并挂入 `ModCreativeTabs.DEV`（补中英文本地化与 16×16 图标）。
- 实现 `PsychosisConfig`、`PsychosisClientState`、`PsychosisDirector`（含并发限流与 5 套预设）。
- 实现 `PsychosisEditorScreen`（`ScaledScreen`，三栏工作台 + 强度条 + 通道开关 + 单点 `[▶]` 立即触发 + 导演监视器）。
- 首发落地 3 个低侵入、高感知通道：**`phantom_audio`（背后假门/假梯/假警报）**、**`phantom_fire_smoke`（假设备浓烟火花）**、**`visual_and_whisper`（镜头呼吸微扰 + 边缘暗角 + 幻听字幕）**。

### M2：潜艇王牌幻觉切片（最具《潜渊症》辨识度）
- 落地 **`phantom_flood`（客户端假进水叠加层）**，支持在船内当前舱室生成虚拟水面盒子，不干扰真实流体与浮力。
- 落地 **`phantom_sonar`（声纳假巨兽回波）**，在导航终端渲染层叠加移动幽灵点云。
- 落地 **`peripheral_shadow`（余光黑影）** 与 **`phantom_breach`（假船壳裂纹）**，完成“转头看它就消失”的 3D 心理恐怖核心体验。

### M3：医疗病症正式并网 & 玩法触发源联动
- 将 `PSYCHOSIS` 正式接入 `AfflictionType`（全身病症、头部指示、零直接扣血、支持抗精神病药治疗），并在 `MedicalEvents` 添加 `carriesPsychosisEditor` 创造模式豁免。
- 新增 `PsychosisEditorPacket`（追加至 `ModNetwork` 末尾，升协议版本）支持服务端权威同步与多人联机定向测试（给指定船员施加精神错乱，旁观队友视角隔离）。
- 预留外部触发源接口，便于未来直接接入**观察者（Watcher）**、外星遗迹或深渊事件。

---

## 六、验收清单

### L1 自动化单测（纯逻辑，零 MC 渲染依赖）
- `PsychosisDirectorTest`：验证激活阈值（`< 10%` 不自动触发）、强度分段解锁、并发上限钳位、频率倍率缩放与冷却递减、手动触发不受随机冷却阻塞。
- `PeripheralShadowMathTest`：验证余光生成夹角区间（`38°–68°`）、准星直视判定（`< 18°`）与 `0.15s` 消散计时状态机。
- `PsychosisPresetTest`：验证 10 套内置预设参数合法性（含 `STRESS_TEST` 的 `3.5×` 频率与十通道全开）、JSON 导出格式与重置默认完整性。
- `PsychosisPresentationTest`：验证五条幻听保持设备异常/记忆错位的自我怀疑方向，并固定中英文对应关系。

### 实机客户端验收
- [ ] 创造模式「开发者工具」页签可见 `精神病编辑器`，主页签未出现该物品。
- [ ] 生存模式无权限玩家无法生效编辑并收到拒绝提示；创造模式可自由打开面板与单点触发。
- [ ] GUI Scale 2x / 3x / 4x 下 `PsychosisEditorScreen` 完整居中无裁切，滑块与按钮命中精准。
- [ ] 触发「假进水」时舱内可见水面涨落，但玩家不浮起、不掉氧，且不改变服务端真实水位。
- [ ] 触发「余光黑影」时可在视线两侧看到黑影，迅速转头直视后立即消散。
- [ ] 同时触发「克苏鲁的注视」或倒地模糊时，互不覆盖、退出后画面完全恢复正常。
- [ ] 退出世界 / 切换维度后所有活跃幻觉自动清空，无声音或渲染残留。

---

## 七、十通道与十套情景预设重整 & 下一步路线（2026-12-11）

### 7.1 已完成的增强与重整（协议保持 79，零协议变更）

- **新增 2 项潜渊症特色通道（8 → 10 通道）**：
  - `phantom_brownout`（假灯光电压跌落，35% 解锁）：经 `LightTextureMixin` 在光图上传前对 16×16 像素做镇流器双闪跌落 + 欠压微抖 + 冷青色温压暗，全维度生效、零 `PostChain` 占用。
  - `phantom_telemetry`（假仪表读数，25% 解锁）：仅客户端篡改 `ReactorScreen` 假温度/裂变（点亮 `临界热量`）、`SonarScreen` 深度虚报 `+200~540m`、`BaroHud` 假活力条跌落与假 `缺氧/流血/辐射` 状态图标。
- **核心触发与表现修复**：默认强度 `0%` 静默启动；导演器语境门控（开声纳才抽假声纳、舱内才抽假进水、附近有船壳才抽假裂纹）与同通道去重；假水永久锚定当前舱室与船 ID；假烟火吸附真实机器并支持 VS2 船坞坐标；假声纳改用青绿波前脉冲点云；黑影改世界竖直 `Y` 轴 + 3.5–8 格 LOS 无遮挡选点；切预设 2–3.5s 暖机首触发。
- **10 套零撞车预设（每页 5 套，编辑器支持选中高亮与悬停摘要）**：
  - 第 1 页：`CLEAR`（0%）、`SUSPICION`（28%）、`INSTRUMENT_DRIFT`（45%，纯工业零灵异）、`ELECTRICAL_FAULT`（50%）、`SONAR_CONTACTS`（58%，3 组假回波 + 深度虚报）。
  - 第 2 页：`GHOST_FLOOD`（70%，假裂纹 + 假进水 + 假停电）、`CASCADE_DRILL`（82%，高烈度工业危机）、`ABYSSAL_GAZE`（88%，重度压暗 + 黑影 + 幻听）、`DECAY_CYCLE`（88%→0%，不锁自衰 1.2%/s 演练四阶段退潮）、`STRESS_TEST`（100% / 3.5× / 十通道全开）。
- **验证状态**：定向测试 `com.opamb.barotrauma.psychosis.*` **25/25 通过**（Director 10、Preset 6、PeripheralShadowMath 4、EffectsMath 3、Presentation 2）。独立演示地图已于 2026-12-11 按验收结论移除。

### 7.2 后续演进路径（M3 → M4 → M5）

- **M3（医疗病症正式并网，协议按实施时基线递增，当前基线 `"79"`）**：按原作最新正式版（`1.15.34.1`）核对 `psychosis` / `psychosisresistance` / `haloperidol` 数值 → 注册 `AfflictionType.PSYCHOSIS` 与氟哌啶醇治疗链路（商店/诊所/配方）→ 补 `carriesPsychosisEditor` 创造豁免 → 支持真实病症驱动与服务端同步切换。
- **M4（生态触发源 × 短因果剧本）**：打通「观察者（Watcher）× `cthulhu_gaze`」联动触发源与通用 `PsychosisSources` 接口；导演器支持 2–3 步轻量因果剧本（如异响→假裂纹→假进水、电压跌落→机器假烟火→反应堆假高温）。
- **M5（高阶联机心理博弈）**：假水密门开合错觉、医疗面板假病症（疑病症诱发资源误用）、联机假无线电/广播与舷窗外深海巨影掠过。
