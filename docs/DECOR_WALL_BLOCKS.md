# 装饰墙方块约定（暗绿马赛克瓷砖墙 / 四方白皮墙）

> 适用：潜渊症风格装饰墙方块（差分贴图 + 权重随机 + 船壳耐久）的实现与扩展。
> 首例：暗绿马赛克瓷砖墙、四方白皮墙（PR #95，2026-11-28 用户需求）。
> 船壳耐久机制本体见 `HullBlock` 类注释与 `ShipCoreBlockEntity`；本文只记录**装饰墙这一类方块**的约定与接入清单。

## 1. 现有方块登记

| 方块 | 注册 id | 差分 | 权重（放置掷骰） | 类 |
| --- | --- | --- | --- | --- |
| 暗绿马赛克瓷砖墙 / Dark Green Mosaic Tile Wall | `dark_green_mosaic_tile_wall` | 标准 + 血污 1-4 + 脏污 1-3（8 张） | 标准 30%，其余 7 张各 10% | `DarkGreenMosaicTileWallBlock` |
| 四方白皮墙 / Square White Panel Wall | `square_white_panel_wall` | 标准 + 划损 1-2 + 坑损（4 张） | 标准 90%，划损各 3%，坑损 4% | `SquareWhitePanelWallBlock` |
| 水泥墙 / Cement Wall | `cement_wall` | 标准 1-2 + 白斑 1-2 + 黑斑 1-2 | 标准各 40%，白斑与黑斑各 5% | `CementWallBlock` |
| 白水泥墙 / White Cement Wall | `white_cement_wall` | 标准 1-2 + 白斑 1-2 + 黑斑 1-2 | 标准各 40%，白斑与黑斑各 5% | `CementWallBlock` |
| 平滑水泥墙 / Smooth Cement Wall | `gray_smooth_cement_wall` | 标准 + 竖纹 1-2 + 横纹 1-3 | 标准 50%，竖纹各 2.5%，横纹各 15% | `CementWallBlock` |
| 白平滑水泥墙 / White Smooth Cement Wall | `smooth_cement_wall` | 标准 + 竖纹 1-2 + 横纹 1-3 | 标准 50%，竖纹各 2.5%，横纹各 15% | `CementWallBlock` |

四种水泥墙都只进模组「潜渊症」创造页签。常规挖掘破坏和船壳耐久见底时的破口均使用原版混凝土的破坏音效。白平滑水泥墙的方块与物品沿用 `smooth_cement_wall` 注册 ID 以兼容旧存档，方块模型和贴图使用 `white_smooth_cement_wall` 前缀。

共同约定：

- 均为 **`HullBlock` 船壳类型**（带 `breached` 状态），数值与潜艇装甲板一致：`strength(25, 1200)`、`requiresCorrectToolForDrops`、breached 视野/窒息谓词。
- 放置瞬间按权重掷骰写进 `variant` blockstate，之后该位置保持不变；挖掉重放重新掷骰。
- 手持/物品形态固定显示标准贴图：item model 直接引用标准方块模型。
- 均可在模组「潜渊症」主页签（潜艇装甲板旁）获取，暗绿马赛克瓷砖墙和四方白皮墙也在原版「建筑方块」页签。均**无合成方式**。
- blockstate 必须覆盖 `breached × variant` 全组合（破口仍渲染原贴图，与潜艇装甲板"破口不隐身"的做法一致）。

## 2. 船壳接入清单（新增同类墙必查）

船壳系统在 `ModShipBlocks` 中显式登记方块或方块类。新增一面墙只写方块类和资产是不够的，以下四处缺一不可（PR #95 第 3、4 个提交即为此修复）：

1. **`ModShipBlocks.maxHealth()`**：加入墙的 `state.is(...)` 分支，返回 `PLATING_MAX_HEALTH`（与潜艇装甲板同耐久）。漏掉 → 伤害/修复/爆炸整体跳过，表现为普通原版方块。
2. **`ModShipBlocks.isShipBlock()`**：加入墙的身份比对。漏掉 → VS2 装配/范围识别不收，墙不随船走，第 1 条也轮不到生效。
3. **`data/minecraft/tags/blocks/mineable/pickaxe.json`**：加入注册 id。漏掉 → `requiresCorrectToolForDrops` 的方块挖掘耗时 ×5 且不掉落。
4. （自动生效）`isRepairableHull` / `sealsHull` 均从 `maxHealth` 派生，焊接、爆炸、水密随之打通。

## 3. 差分与权重实现位置

- 权重掷骰：各类自己的 `pickWeightedVariant(RandomSource)`（暗绿 `nextInt(10)`、四方白皮 `nextInt(100)`）。调概率只改这一个方法。
- 差分映射：`blockstates/<id>.json` 的 `variant=N` → `models/block/<id>_<差分>.json`（`cube_all`）。
- 贴图：`textures/block/<id>_<差分>.png`，16×16 RGBA；标准贴图不带后缀。

## 4. 测试要点

- 检查上表规定的创造页签及中英文名称。
- 贴 20+ 个验证权重分布（暗绿标准约 6/20，四方白皮标准约 18/20）。
- 船上左键砸墙走结构伤害（不进入正常挖掘）、0% 变无碰撞破口、焊接可修回；墙随物理船移动。

## 5. 放置即入几何（2026-11-29）

方块船的 geometry 原本只在进世界/破口/门窗放置/爆炸后重扫，运行中新放的
船壳方块（含潜艇装甲板）不在 `geometry.owns()` 里，砸了会被原版破坏路径放行。
现由 `HullDamageEvents.onHullBlockPlaced` 监听 `BlockEvent.EntityPlaceEvent`：
放置任何 `isRepairableHull` 方块且 64 格内有船核心时立即重扫（物理船核心除外，
其方块走装配快照）。与舱壁门/舱口放置时的自重扫行为对齐。
