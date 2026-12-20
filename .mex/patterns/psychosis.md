# 精神错乱本地幻觉与开发者编辑器

## 雪茄（2026-12-21）
协议 83 的 MedicalSyncPacket 同步抗性点数。编辑器通过 ClientMedicalCache 读取本人快照，使用 AfflictionContainer.resistanceForPoints 换算。烟雾射程见 CigarEffects.rangeScale，握持和余颤见 CigarClient。第一人称仅长按雪茄时调用 drawGrip，空闲时使用原版 item/generated 的左右手变换。

CigarItem 按服务端完整秒结算，CigarPacket 的 ticks 为零时只治疗本人，正数表示结束本次使用，CigarClient 负责余颤和吐烟。编辑器锁定只控制自衰。数值与验收见 [雪茄](../../docs/PSYCHOSIS_PLAN.md)。

## 服务端精神抗性（2026-12-21）

精神抗性独立保存在 MedicalProvider 的 psychosisresistance 数值中。AfflictionContainer.tickSecond 负责衰减，resistedPsychosisDelta 仅用于新增精神错乱，勿用于编辑器直接赋值。调试与边界见 [精神抗性](../../docs/PSYCHOSIS_PLAN.md) 和 MentalResistanceTest。

## 适用范围

调整 `psychosis_editor`、十类客户端幻觉、导演器节奏或编辑器 UI 时使用。当前交付范围是 `docs/PSYCHOSIS_PLAN.md` 的 **M1+M2**：纯客户端调试演出；**尚未**接入 `AfflictionType`、精神错乱病症同步或 M3 网络协议。

## 结构与红线

- `psychosis/`：无 Minecraft 渲染依赖的 `PsychosisConfig`、`PsychosisDirector`、`PsychosisPreset`、`PsychosisChannel` 和余光几何；JUnit 直接测这里。
- `client/psychosis/`：`PsychosisClient` 负责生命周期、声音实例、粒子、HUD、假水/声纳/灯光/仪表数据及当前激活预设状态；`PsychosisWorldRenderer` 只画余光黑影；`PsychosisEditorScreen` 使用 580×350 `ScaledScreen`，10 套零撞车预设按每页 5 套分页，支持选中高亮、悬停底栏摘要与切预设 2–3.5s 首触发暖机（`primeAfterPreset`）。
- 物品仅在 `ModCreativeTabs.DEV`。普通右键开面板，Shift+右键静音；物品 `use()` 双端检查 `isCreative() || hasPermissions(2)`，无权限服务端提示。
- M1+M2 本地幻觉沿用客户端逻辑。协议 83 同步精神抗性和雪茄事件。M3 若接入服务端精神错乱病症，再按发布规范在 `ModNetwork` 末尾追加包并升协议。
- 活跃幻觉有界（导演并发 1–6，硬上限 8），默认初始强度为 `0%`（静默，不主动打扰创造/OP 玩家），自然冷却随强度分层（10% 约 22–45s，55% 约 15–30s，100% 约 8–16s）；切预设后的首发暖机固定在 2–3.5s（独立于频率倍率）；自动抽取按语境过滤（仅开着 `SonarScreen` 才抽假声纳、干舱内才抽假进水、附近有可修船壳才抽假裂纹）并做同通道去重；`CLEAR` 预设将强度归零并恢复默认通道权重。世界坐标仅存 `BlockPos` 小值对象；登出、无玩家、切维、失去权限必须清场。每条音效记录自己的 `SoundInstance`，静音/过期只停幻觉实例，不得误停真实警报。

## 渲染接缝

1. **假进水**：触发瞬间经 `ShipWaterRenderer.findDryRoomAt` 按玩家当前位置核对包含端点 `[min, max+1)` 干舱并锁定快照，`ShipWaterRenderer.drawWater` 把 `PsychosisClient.withPhantomWater(shipId, boxes)` 的附加盒只混入目标船本帧 `renderBoxes`；后续渲染只消费该快照，不随玩家走动瞬移、不重新选舱、不跨船重绘。原始 `ShipWaterStatePacket` 与 `dryAt` 路径禁止写入。
2. **假声纳**：`SonarScreen.drawScope` 在真实 `scope.drawEchoes` 后调 `renderPhantomSonar(..., sonarTime)`；采用与 `SonarScope` 相同的青绿渐变色带并按声纳波前周期脉冲更新位置与衰减；不得写 `ClientSonarCache`，不能成为自动驾驶目标。
3. **假裂纹与假烟火**：`HullDamageRenderer` 用现有 `crumbling` 图集画 `PsychosisClient.phantomBreaches()`，不创建真实 `Target` 血条，也不修改 `HullDamage`；假烟火优先吸附附近真实机器/电气方块（兼容 VS2 物理船局部坐标）。
4. **假音效、假警报、黑影与视觉**：10% 阶段 `phantom_audio` 仅播舱门/铁梯/低氧/低沉金属咯吱与深海水压微震，不混入反应堆警报；35% 阶段 `phantom_alarm` 优先从真实反应堆方向响起并去掉易穿帮的顶栏大红字横幅，改用极轻边缘应急光脉动。黑影使用世界竖直 `Y` 轴公告牌、支持 VS2 物理船坐标、收紧至 3.5–8 格并做视线无遮挡（LOS）检测，直视 0.15s 消散；暗角改平滑梯度且幻听上移至 ActionBar 上方，不加载/关闭 `PostChain`，与克苏鲁和倒地效果共存。
5. **假灯光电压跌落（`phantom_brownout`）**：在 `LightTextureMixin` 上传 `lightPixels` 前按 `PsychosisClient.brownoutDimFactor()` 对 16×16 光图做镇流器双闪跌落 + 欠压微抖 + 冷青色温压暗，支持全维度且不触碰服务端方块光或 `PostChain`。
6. **假仪表读数（`phantom_telemetry`）**：仅改客户端渲染变量——`ReactorScreen` 推高假温度/裂变指针点亮 `临界热量`、`SonarScreen` 虚报深度 `+200~540m`、`BaroHud` 短暂压低显示活力条并闪现假 `缺氧/流血/辐射` 状态图标（均不写服务端状态与 `ClientMedicalCache`）。

## 验证

```bash
./gradlew test --tests 'com.opamb.barotrauma.psychosis.*' --offline --console=plain
./gradlew test --offline --console=plain
```

实机至少检查：开发者页签物品；2x/3x/4x GUI Scale 下拖动与命中；十通道 `[▶]` 逐项触发；假进水不涨真实水位/不掉氧且已进水舱不误触发；黑影直视 0.15 秒消散；声纳假点不可选；假裂纹仅落在可修船壳且拆块立即消失、无真实耐久变化；假仪表（`phantom_telemetry`）在反应堆面板（0–100 量程越过 70 临界热量但仍可见抖动）、声纳深度与 `BaroHud` 活力/状态槽（不抬高倒地活力、不挤掉真实状态图标）上的显示；假灯光电压跌落（`phantom_brownout`）结束或静音后光图完整恢复；克苏鲁/倒地叠加；Shift 静音、切维和退出无残留。

修改调试入口或视觉管线时同步 `docs/PSYCHOSIS_PLAN.md`、`docs/MULTI_HARNESS.md` 和本记录。