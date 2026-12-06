---
name: original-fidelity
description: 逐项还原《潜渊症》最新正式版时的版本锚定与证据核对流程：先定参考版本、查原作数据与源码、从模组玩家入口对差异、按三档验收，只有证据冲突或新增改编才问人。
triggers:
  - "还原原作"
  - "按原作核对"
  - "版本号"
  - "改编"
  - "占位"
edges:
  - target: patterns/run-tests.md
    condition: when running the automated verification layers for a restored feature
  - target: patterns/publish.md
    condition: when the task is finished and needs to go through PR / MEX bookkeeping
grounds_to: []
last_updated: 2026-11-30
---

# 原作还原核对（版本锚定）

## Context

项目目标是把《潜渊症》**最新正式版**逐项搬进这个 Minecraft 模组。仓库里的旧计划、注释、固定值、简化实现和占位内容只代表当前进度；**已有代码和已有测试不构成对差异的批准**。

目前只有两项改编获得用户批准，且各自只覆盖它明确涉及的行为：

1. **信号并入机器**：不做独立的信号线系统，传感器/水位/门的逻辑直接做进设备或门本身。
2. **绑定电网**：不做实体的电线/配电面板连线，用接线盒绑定 + 免实体线电网。

机器的功耗、启停条件、故障表现、数值等其他规则**仍然按最新版原作逐项核对**。其余玩法一律以原作为准。

## 参考版本

- 默认参考：本机安装版 `D:\Steam\steamapps\common\Barotrauma`。
- 2026-11-30 核对：`Barotrauma.exe` ProductVersion **1.15.33.2**（`1.15.33.2+9a0a459131613b4285fe9f2ea829a4311826bd7e`），Steam `appmanifest_602960.acf` buildid **26920098**。当时**没有**独立确认它是否等于 Steam 上的最新正式版；引用前先确认。
- 开工时重新取值：

  ```powershell
  (Get-Item 'D:\Steam\steamapps\common\Barotrauma\Barotrauma.exe').VersionInfo.ProductVersion
  ```

  以及 `D:\Steam\steamapps\appmanifest_602960.acf` 里的 `"buildid"`。是否最新正式版用 Steam 库/官方公告确认；确认不了就在任务记录里写「未确认最新」。
- **同一次任务全程使用同一版本**。中途升级游戏，必须说明并重核已有结论。

## Steps

1. **锚定版本并写进任务记录。** 在 PR 描述顶部、MEX log 或 STATUS.md 至少一处写明，例如：`原作参考版本：1.15.33.2 (buildid 26920098)`。没有版本号的任务记录视为未完成。
2. **查原作证据，顺序是数据 → 源码 → Wiki。**
   - 数据：`Content/**/*.xml`（Items / Characters / Missions / Afflictions / Jobs …）是游戏运行时真正加载的值，优先读；数值、触发条件、音效、贴图名都在这里。
   - 源码：`Barotrauma.dll` 用 `ilspycmd` 反编译（本机已装过），看 `ApplyWaterForces`、`UpdateOxygen`、GUI 控件语义这类「数据里看不出来的行为」；客户端 GUI 源码在 GitHub `FakeFishGames/Barotrauma`，**先确认 tag 与版本匹配**，对不上就标「依据不足」。
   - 官方 Wiki 只做交叉验证。Wiki 与本机数据冲突时以本机数据为准，并把冲突记在任务记录里。
3. **用玩家视角写清三件事**（写进任务记录或 PR 描述）：
   - 谁触发：哪个界面 / 按键 / 事件（例如「反应堆面板拉动 fission 滑块」）。
   - 什么条件生效：电量、压力、氧气、耐久、温度、权限、视野等。
   - 成功与失败各是什么结果：数值、播报文本、动画、音效、判定失败的表现。
4. **读模组侧并逐条列差异。** 从 `src/` 里玩家真实入口往下读到实际执行点：方块 `use` / 菜单 / 事件订阅 / 网络包 handler。差异表写「原作值 → 现值 → 差在哪」。
5. **本次范围内能对齐的直接实现**；范围外发现的差异写进任务记录的「待做」，**不擅自扩大任务**。
6. **验收分三档，分别写明：**
   - A：代码核对（读了哪些原作数据/源码，对应哪段实现）。
   - B：自动测试（`patterns/run-tests.md` 的分层）。
   - C：游戏内从正常玩家入口走通（不是调试命令、不是直接改 NBT）。
   没走通的不写「已还原」。
7. **占位要标出来。** 没有实现的模型、没接的信号脚、临时替代逻辑，在任务记录里写「占位」。

## 升级规则（什么时候必须问用户）

原作规则明确时**直接做**，不确认。

只有两种情况停下来讲具体分歧：

- 证据互相矛盾，且不同选择会改变玩法；
- 必须新增第三项改编。

数值微调、命名、UI 排版这类不改变玩法取向的细节，按原作执行即可。

## Gotchas

- 「现在代码就是这么写的」不是依据；先看数据/源码。
- 版本升级后旧记忆里的数值可能已经过期（例如 1.13.5 时代的电路数值），引用前重核。
- Wiki 常滞后于正式版，且不同语言的条目质量不一。

## 相关

- 验证分层：`patterns/run-tests.md`
- 发布流程：`patterns/publish.md`
