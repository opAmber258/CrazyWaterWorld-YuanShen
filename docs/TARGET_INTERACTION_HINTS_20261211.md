# 准星角色交互提示

本轮试玩动作：空手瞄准队友，看到他的姓名和「[H] 治疗」，打开该队友的医疗栏。再看向一具可拖动的锤头煞尸体，按提示拖拽。

## 原作依据

本机《潜渊症》正式版 **1.15.38.1+3e91b3ac4d758e9da3ee394c1cf5c1b063b3cd8f**，Steam public build **27259409**。由同版 `Barotrauma.dll` 的 `CharacterHUD.Draw / DrawCharacterHoverTexts` 核对。原作以聚焦角色投影位置为基准，第一行显示名字，下面列出绿色按键动作。抓取在治疗上方，独立用 `CanBeDraggedBy` 和 `CanBeHealedBy` 判定。普通角色提示在 Alt 互动标签期间让位。简中 `SimplifiedChineseVanilla.xml` 使用 `grabhint` 和 `healhint`。

## 模组行为

| 所见场景 | 实际提示 | 依据 |
| --- | --- | --- |
| 准星命中可治疗的玩家 | 名字下一行「[H] 治疗」 | 复用医疗键的 Minecraft 命中、可见范围和患者解析；支持改键 |
| 准星命中可拖动锤头煞的尸体或任一可抓部位 | 「锤头煞尸体」下显示「[G] 拖拽」 | 复用 G 键的命中和服务端尸体抓取距离、视线检查。同步占用者；被占用，或按 G 会优先释放自己已经抓住的尸体时，均不显示拖拽 |
| 开医疗栏、打开其他界面或进入 Alt 标签状态 | 该组准星目标提示收起 | 普通 HUD 跳过本组提示；Alt 继续使用自己的标签 |
| 移向空处 | 对目标的动作立即消失，H 不开窗 | 本人医疗及自用药走 E 背包；H 只用于打开和收起队友医疗栏 |
| 同一目标支持两种动作 | 同一个名字下先拖拽、再治疗 | 逐项独立判断。当前治疗对象是存活玩家，拖拽对象是锤头煞尸体，这两组没有交集 |

在命中目标的屏幕投影旁绘制姓名和动作，保留原作的顺序、左对齐、动作缩进及绿色文字。被聚焦的队友只在提示栈显示一次名字。命中大型生物的部位时以该部位为绘制锚点，投影超出时以实际命中点定位。倒地玩家、其他生物和尸体沿用当前各自已有的操作范围。拖拽对象选择、放手优先级和服务端校验保持原有规则。尸体占用进入随实体同步的数据，联机协议升至 **81**，服务端、客户端使用同一版构建。

[准星 HUD](../src/main/java/com/opamb/barotrauma/client/TargetInteractionHud.java) · [医疗入口](../src/main/java/com/opamb/barotrauma/client/MedicalClientHooks.java) · [拖拽入口](../src/main/java/com/opamb/barotrauma/client/CorpseDragClient.java) · [尸体拖拽和占用](../src/main/java/com/opamb/barotrauma/entity/HammerheadEntity.java)

## 验收记录

最终源码在 Forge 47.4.0 的局域网生存副本中运行，两个客户端是 HintPatient 和 HintMedic。测试驱动用于摆放角色、尸体、铁锭和测试水域，调用游戏的键盘入口，截图为游戏正常第一人称。本人验收待确认。

| 场景 | 实测结果 |
| --- | --- |
| 治疗对象与开窗 | 相距 1.8 格，准星命中 HintPatient 时显示该姓名和「[H] 治疗」。H 打开的面板标题与患者 UUID 都对应 HintPatient；开窗后世界提示收起。[正常视角](../build/m5/target-interaction/b/screenshots/22-release-plain-view.png) · [队友医疗栏](../build/m5/target-interaction/b/screenshots/13-release-partner.png) |
| 改绑、无目标及超距 | H 改绑 J 后显示「[J] 治疗」，旧键不打开，J 对同一患者正常开关；恢复 H 后瞄准空处或 6 格外，两次按 H 都留在世界。按 E 显示 HintMedic 本人；此时 H 不关闭本人背包。[改绑](../build/m5/target-interaction/b/screenshots/14-release-rebound.png) · [E 自查](../build/m5/target-interaction/b/screenshots/17-release-e-self.png) |
| 相邻目标和拖拽 | 在同一站位，瞄准甲时只有治疗；转向相邻锤头煞的部位 57，只有拖拽，G 抓住尸体 51 后提示收起并显示放手回执。干燥平台上的这具尸体抓住后未发生可测位移。换到开阔测试水域，抓住尸体 119 后向西游动，尸体水平坐标从 (33.500, 2.300) 移到 (32.755, 1.916)，约 0.84 格；G 松手有回执。[相邻尸体提示](../build/m5/target-interaction/b/screenshots/19-release-corpse.png) · [抓住](../build/m5/target-interaction/b/screenshots/20-release-grabbed.png) · [水域日志](../build/m5/target-interaction/b-release.log#L1831) |
| Alt 切换 | 同一视角保持命中队友，进入 Alt 后显示铁锭标签，治疗提示收起；松开后恢复准星与治疗提示。[Alt 画面](../build/m5/target-interaction/b/screenshots/23-release-alt-item.png) |

自动测试：离线构建通过，601 项 JUnit，0 失败、0 跳过。此次实机用局域网与布置好的试验场景；独立专服、另一玩家占用尸体、自然遭遇、鼠标改绑以及两动作同一对象的分支未实测（目前无支持两动作的实体）。[自动测试](../build/m5/target-interaction/release-build.log) · [主机日志](../build/m5/target-interaction/a-release.log) · [操作端日志](../build/m5/target-interaction/b-release.log)

[复验包](../build/m5/target-interaction/barotrauma-0.1.0-target-interaction.jar)，SHA-256 `68595dbcb321ddb59d47da7a4ee63d834fe73c3a2c3d325ce93feaf9df436301`。复验包未打入测试驱动。

## 本人试玩

1. 同版构建开普通生存联机。两人站在同一无墙遮挡的舱室或平台，正对着、相距约两格。空手看队友胸口，应在他旁边看到姓名和绿色「[H] 治疗」。按 H，右侧显示他的头像与状态。再按 H 收起。
2. 移开准星或让对方后退到实体交互距离之外。目标提示应消失，H 留在世界；E 打开本人医疗栏。也可从「选项 → 控制 → 按键设置 → 潜渊症」把医疗界面改成 J，对准队友后检查显示和开窗都跟着改。
3. 面对一具可接近的锤头煞尸体，在头部或身体的可命中范围内站约两三格。看到「锤头煞尸体」和绿色「[G] 拖拽」时按 G，走开几步让尸体跟随，再按 G 松手。让队友站在尸体旁边，来回移动准星应只切换对应目标的提示。按住 Alt 时，目标动作给 Alt 标签让位。
