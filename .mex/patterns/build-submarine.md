# 潜艇程序化设计、视觉迭代与全维度验收工作流

> 适用：新增或改版系统内置潜艇、战役模板船或参数化船体结构时。
> 目标：告别“盲写三维坐标”，通过 **语义构造 DSL + 全维度自动验收 + 多视角蓝图出图看图精修**，稳定交付外轮廓有辨识度、舱室不杂乱、100% 符合原作与模组物理规则的高质量潜艇。

---

## 1. 工具链分层与文件位置

| 组件 | 路径 | 是否打进 Mod JAR | 职责 |
|---|---|:---:|---|
| 语义蓝图 DSL | `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintDsl.java` | 是（极轻量） | 船壳与分区内壁涂装、走廊保护带、多方块展开、防穿模/防浮空/禁占位块硬护栏、命名供电/火控连线图、导出 `StructureTemplate` NBT |
| 内置旗舰样例 | `src/main/java/com/opamb/barotrauma/world/shipyard/ShipyardDefaultSubmarineBuilder.java` | 是 | 「标准巡洋艇 · 崔顿号 (Triton Mk.III)」示范实现（41×15×17，13 舱，水滴宽体 2D 分支 + 独立出海气闸隔离舱） |
| 全自动验收器 | `src/test/java/com/opamb/barotrauma/world/shipyard/ShipyardBlueprintVerifier.java` | 否 | `ShipGeometry` 水密/压载/连通 + 1×2 玩家碰撞盒 BFS 寻路 + 卫生审计 + 真实 `ShipSimulation` 100-tick 电网/维生仿真 + 导出快照 JSON |
| 多视角 CAD 渲染器 | `tools/shipyard_blueprint_render.py` | 否 | 读取快照 JSON，输出含外观侧视剪影、中轴纵剖面、上下甲板平面图与横断面切片的高清 PNG |

---

## 2. 强制工程与美学规范（禁止踩坑）

### 2.1 硬性防坑规则（DSL 构造期已自动拦截）
1. **禁用未完成模型的占位方块**：禁止使用 `barotrauma:oxygen_tank_shelf` 与 `barotrauma:diving_suit_station`（在 `ShipyardPalette` 中已被过滤，放进船体会出现紫黑缺失贴图）。潜水区统一使用 `CabinetStyle.DIVING_LOCKER`（`barotrauma:diving_suit_locker`，3 格高成品模型）。
2. **接线盒绝不可贴地**：`barotrauma:junction_box` 向下探出 3px，必须挂在眼平高度（`room.eyeY()` = `floorY + 1`），下方保留空气且背面贴实心墙，显式写 `lower=false`。
3. **超级电容器防穿模净空**：宽 1.5 格、高 1.4 格，左右各留 ≥1 格净空、上方留空；优先采用左右舷镜像对称摆放。
4. **舱壁门为 1×2 与灯具附着面**：`barotrauma:bulkhead_door` 仅支持 2 格高（`part=lower|upper`，横向墙用 `EAST/WEST`，纵向墙用 `NORTH/SOUTH`）；所有灯具的 `backing` 必须指向实心船壳/隔舱壁，门洞上方应急红灯装在门楣 `floorY + 2`。
5. **同轴与紧凑竖井梯**：统一用 `bp.placeVerticalLadderShaft(x, z, hatchFacing, ...)`，`hatchFacing=NORTH` 时 3 格舱口沿 X 展开仅占 1 格 Z 宽，不会侵占宽体走廊。
6. **独立出海气闸隔离舱（强制）**：出海门/顶置对接舱口不得直接开在主走廊通行舱内；必须做成「干区潜水准备舱 → 水密内门 → 独立小体积气闸隔离舱（含直通外海门/顶舱口 + 专用气闸小泵）」，确保开海门时主走廊与准备舱保持干燥。

### 2.2 外观与内饰秩序准则（杜绝“单线火车”与“杂乱方盒子”）
1. **水滴宽体与 2D 分支空间**：拒绝全层一条直线串舱；中段采用宽体船身，由中央观景主走廊通过纵向隔舱壁与侧向水密门向左右舷分支出独立功能翼舱（上下层均宜做中厅 + 侧舱层次）。
2. **有辨识度的剪影与双色涂装**：避免等宽直筒；用抬升舰桥上层建筑、整流斜脊、下巴斜切破浪鼻锥和敞开式尾舵塑造轮廓。灵活组合满耐久 `HullMaterial`（深海 `PLATING` 下壳 + `GRAY_SMOOTH` 中腰带 + `WHITE_SMOOTH`/`WHITE_PANEL` 舰桥与生活舱 + `DARK_GREEN_TILE` 气闸/压载湿区 + 纵向观景内窗）。
3. **单舱单主题 + 留白走廊 + 成组镜像对称**：每间舱室只承担清晰的一类职责，走廊保持无障碍通行，同型设备镜像对称列阵，单舱地面拥挤度保持低位（硬上限 45%）。

---

## 3. 标准作业闭环（每次造船必走）

1. **编写构造器**：继承/复用 `ShipyardBlueprintDsl` 声明船壳、舱室、竖井梯与命名连线；若更新内置默认船，递增 `ShipyardBuiltins.BUILTIN_VERSION`。
2. **运行全维度验证并导出快照**：
   ```powershell
   .\gradlew.bat test --tests 'com.opamb.barotrauma.world.shipyard.*' --offline --console=plain
   ```
   确认 `ShipyardBlueprintVerifier.Report.passed()` 为 `true`（0 漏水空腔、0 孤立块、全部舱室与设备 1×2 可达、压载占比 10%～24%、稳态电压 ≥0.95、最低含氧 ≥95%）。
3. **渲染多视角蓝图并看图挑刺**：
   ```powershell
   python tools/shipyard_blueprint_render.py build/shipyard-preview/<id>.json
   ```
   用多模态 `read_file` 直接检查生成的 PNG（外观剪影、纵剖面、上下层平面、横断面）：重点审查轮廓比例、门窗对称性、舱室留白与梯井对齐，按图迭代 1～2 轮直到视觉整洁。
4. **实机复验**：在 `runClient` 的造船厂中载入新船，巡视内景光影/材质并执行试航装配验证。
