#!/usr/bin/env python3
"""
潜艇蓝图多视角 CAD 可视化渲染器（开发/设计审查工具，不打进模组 JAR）。

读取 ShipyardBlueprintVerifier.exportInspectionJson 输出的 JSON，
生成高可读多面板 PNG：
  1. 外观侧视剪影（带 Z 深度明暗，审视船型轮廓与流线比例）
  2. 中轴纵剖面（审视甲板层高、贯通梯井、水密隔舱与顶灯节奏）
  3. 上层甲板平面布置图（含墙材分色、BFS 可通行区、设备代号与舱室拥挤度）
  4. 下层甲板平面布置图
  5. 三处横断面切片（Z×Y：轮机舱 / 中舱 / 舰桥）+ 图例

用法：
    python tools/shipyard_blueprint_render.py build/shipyard-preview/sample_default_triton.json
"""

from __future__ import annotations

import json
import os
import sys
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFont

# ---------------------------------------------------------------------------
# 配色与设备短码
# ---------------------------------------------------------------------------

BG_CANVAS = (13, 20, 30)
BG_PANEL = (19, 29, 43)
BORDER_PANEL = (45, 68, 96)
GRID_LINE = (30, 44, 62)
TEXT_MAIN = (232, 240, 248)
TEXT_MUTED = (146, 168, 192)
ACCENT_CYAN = (72, 202, 228)
ACCENT_GREEN = (74, 222, 128)
ACCENT_RED = (248, 113, 113)
WALK_TINT = (28, 62, 68)

WALL_COLORS: dict[str, tuple[int, int, int]] = {
    "barotrauma:submarine_plating": (74, 88, 106),
    "barotrauma:square_white_panel_wall": (212, 220, 228),
    "barotrauma:smooth_cement_wall": (228, 233, 238),
    "barotrauma:gray_smooth_cement_wall": (132, 144, 158),
    "barotrauma:dark_green_mosaic_tile_wall": (52, 108, 96),
    "barotrauma:cement_wall": (118, 124, 130),
    "barotrauma:white_cement_wall": (200, 206, 212),
    "barotrauma:hull_glass": (108, 212, 245),
}

# 设备颜色与平面图短标签 + 绘制优先级（越大越优先显示在平面图上）
DEVICE_STYLE: dict[str, tuple[tuple[int, int, int], str, int]] = {
    "barotrauma:navigation_terminal": ((56, 189, 248), "NAV", 95),
    "barotrauma:sonar": ((56, 189, 248), "SON", 95),
    "barotrauma:periscope": ((125, 211, 252), "PER", 90),
    "barotrauma:periscope_stand": ((96, 165, 250), "PER", 85),
    "barotrauma:reactor": ((251, 146, 60), "RCT", 95),
    "barotrauma:engine": ((239, 68, 68), "ENG", 95),
    "barotrauma:ballast_pump": ((59, 130, 246), "BAL", 92),
    "barotrauma:drain_pump": ((37, 99, 235), "DRN", 90),
    "barotrauma:small_pump": ((96, 165, 250), "PMP", 85),
    "barotrauma:oxygen_generator": ((45, 212, 191), "O2", 92),
    "barotrauma:junction_box": ((250, 204, 21), "JB", 88),
    "barotrauma:battery": ((234, 179, 8), "BAT", 86),
    "barotrauma:supercapacitor": ((245, 158, 11), "CAP", 90),
    "barotrauma:coilgun": ((244, 63, 94), "GUN", 96),
    "barotrauma:coilgun_loader": ((251, 113, 133), "LDR", 88),
    "barotrauma:fabricator": ((168, 85, 247), "FAB", 90),
    "barotrauma:deconstructor": ((192, 132, 252), "DEC", 90),
    "barotrauma:diving_suit_locker": ((20, 184, 166), "DSL", 84),
    "barotrauma:medium_steel_cabinet": ((148, 163, 184), "CAB", 78),
    "barotrauma:medium_windowed_steel_cabinet": ((165, 196, 224), "WCB", 80),
    "barotrauma:crate_shelf": ((180, 132, 82), "CRT", 82),
    "barotrauma:bulkhead_door": ((248, 180, 74), "DR", 94),
    "barotrauma:hatch_ladder": ((251, 191, 36), "HAT", 94),
    "barotrauma:iron_ladder": ((253, 224, 71), "LAD", 82),
    "barotrauma:drain_outlet": ((56, 136, 186), "GRT", 60),
    "barotrauma:vent": ((94, 234, 212), "VNT", 40),
    "barotrauma:fluorescent_light": ((254, 249, 195), "LT", 30),
    "barotrauma:fluorescent_light_l01": ((254, 249, 195), "LT", 30),
    "barotrauma:fluorescent_light_l02": ((204, 251, 241), "LT", 30),
    "barotrauma:lamp": ((254, 240, 138), "LT", 30),
    "barotrauma:emergency_light": ((248, 113, 113), "EM", 35),
}

COMP_PALETTE = [
    (42, 78, 110),
    (52, 92, 86),
    (74, 68, 108),
    (96, 78, 52),
    (46, 94, 106),
    (84, 62, 78),
    (58, 86, 62),
    (94, 64, 58),
    (62, 74, 104),
]


def load_font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    candidates = [
        r"C:\Windows\Fonts\msyh.ttc",
        r"C:\Windows\Fonts\msyhbd.ttc",
        r"C:\Windows\Fonts\simhei.ttf",
        r"C:\Windows\Fonts\segoeui.ttf",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    ]
    for path in candidates:
        if os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except OSError:
                continue
    return ImageFont.load_default()


def block_visual(block_id: str) -> tuple[tuple[int, int, int], str, int]:
    if block_id in WALL_COLORS:
        return WALL_COLORS[block_id], "", 10
    if block_id in DEVICE_STYLE:
        return DEVICE_STYLE[block_id]
    if block_id.endswith("_bed"):
        return (129, 140, 248), "BED", 82
    return (160, 160, 160), "?", 50


def tint(color: tuple[int, int, int], factor: float) -> tuple[int, int, int]:
    return tuple(max(0, min(255, int(c * factor))) for c in color)  # type: ignore[return-value]


def draw_panel_frame(
    draw: ImageDraw.ImageDraw,
    box: tuple[int, int, int, int],
    title: str,
    font_title: ImageFont.ImageFont,
    subtitle: str = "",
    font_sub: ImageFont.ImageFont | None = None,
) -> None:
    draw.rounded_rectangle(box, radius=10, fill=BG_PANEL, outline=BORDER_PANEL, width=2)
    draw.text((box[0] + 16, box[1] + 10), title, fill=ACCENT_CYAN, font=font_title)
    if subtitle and font_sub:
        draw.text((box[0] + 16, box[1] + 34), subtitle, fill=TEXT_MUTED, font=font_sub)


def render_blueprint(json_path: Path, png_path: Path) -> Path:
    data: dict[str, Any] = json.loads(json_path.read_text(encoding="utf-8"))
    sx, sy, sz = data["size"]
    name = data.get("name", data.get("id", "Submarine"))
    metrics = data.get("metrics", {})
    rooms = data.get("rooms", [])

    grid: dict[tuple[int, int, int], dict[str, Any]] = {}
    for b in data["blocks"]:
        grid[(b["x"], b["y"], b["z"])] = b

    comp_map: dict[tuple[int, int, int], int] = {}
    for x, y, z, ci in data.get("compartments", []):
        comp_map[(x, y, z)] = ci

    walk_set: set[tuple[int, int, int]] = set()
    for x, y, z in data.get("walkable", []):
        walk_set.add((x, y, z))

    f_h1 = load_font(26)
    f_h2 = load_font(17)
    f_sub = load_font(13)
    f_tag = load_font(11)
    f_room = load_font(13)

    # 动态布局尺寸，保证不同船长都清晰可读
    cell_side = max(18, min(26, 940 // max(1, sx)))
    cell_plan = max(24, min(32, 1680 // max(1, sx)))
    cell_cross = max(18, min(24, 240 // max(1, max(sy, sz))))

    side_w = sx * cell_side + 56
    side_h = sy * cell_side + 86
    plan_w = sx * cell_plan + 80
    plan_h = sz * cell_plan + 105

    width = max(side_w * 2 + 60, plan_w + 60, 1640)
    top_y = 84
    mid_y = top_y + side_h + 22
    bot_y = mid_y + plan_h + 22
    cross_h = max(plan_h, sy * cell_cross + 130)
    height = bot_y + cross_h + 30

    img = Image.new("RGB", (width, height), BG_CANVAS)
    draw = ImageDraw.Draw(img)

    # ------------------------------------------------------------------
    # Header HUD
    # ------------------------------------------------------------------
    draw.rectangle((0, 0, width, 68), fill=(18, 28, 42))
    draw.line((0, 68, width, 68), fill=ACCENT_CYAN, width=2)
    draw.text((24, 12), f"BAROTRAUMA SUBMARINE BLUEPRINT  |  {name}", fill=TEXT_MAIN, font=f_h1)
    passed = metrics.get("passed", False)
    badge_txt = "VERIFY PASS" if passed else "VERIFY FAIL"
    badge_col = ACCENT_GREEN if passed else ACCENT_RED
    draw.rounded_rectangle((width - 172, 16, width - 24, 52), radius=8, outline=badge_col, width=2)
    draw.text((width - 152, 24), badge_txt, fill=badge_col, font=f_h2)

    hud_line = (
        f"Size: {sx}x{sy}x{sz}   Blocks: {metrics.get('totalBlocks', len(grid))}   "
        f"Compartments: {metrics.get('reachableCompartments', '?')}/{metrics.get('compartments', '?')}   "
        f"Ballast: {metrics.get('ballastRatio', 0.0) * 100:.1f}%   "
        f"Walkable: {metrics.get('walkableCells', len(walk_set))}   "
        f"Voltage: {metrics.get('simVoltage', 0.0):.2f}   "
        f"Min O2: {metrics.get('minOxygenPct', 0.0):.1f}%"
    )
    draw.text((24, 44), hud_line, fill=TEXT_MUTED, font=f_sub)

    # ------------------------------------------------------------------
    # Panel A: Exterior Side Silhouette (X x Y, projected from +Z -> -Z)
    # ------------------------------------------------------------------
    p_a = (20, top_y, 20 + side_w, top_y + side_h)
    draw_panel_frame(
        draw, p_a,
        "1. Exterior Starboard Silhouette (X x Y)", f_h2,
        "Outer hull profile with Z-depth shading (Bow -> Right +X)", f_sub,
    )
    ox_a = p_a[0] + 28
    oy_a = p_a[1] + 62
    for x in range(sx):
        for y in range(sy):
            px = ox_a + x * cell_side
            py = oy_a + (sy - 1 - y) * cell_side
            # 从 +Z 外侧向内找第一个可见方块
            hit = None
            hit_z = 0
            for z in range(sz - 1, -1, -1):
                b = grid.get((x, y, z))
                if b is not None:
                    hit = b
                    hit_z = z
                    break
            if hit is None:
                continue
            col, _, _ = block_visual(hit["id"])
            depth_factor = 0.62 + 0.42 * (hit_z / max(1, sz - 1))
            shaded = tint(col, depth_factor)
            draw.rectangle((px, py, px + cell_side - 1, py + cell_side - 1), fill=shaded, outline=(18, 26, 36))

    # ------------------------------------------------------------------
    # Panel B: Longitudinal Centerline Cutaway (X x Y at Z = midZ)
    # ------------------------------------------------------------------
    p_b = (p_a[2] + 20, top_y, width - 20, top_y + side_h)
    mid_z = sz // 2
    draw_panel_frame(
        draw, p_b,
        f"2. Longitudinal Cutaway & Watertight Compartments (Z = {mid_z})", f_h2,
        "Deck headroom, doors, vertical ladder shafts, ceiling lights & compartment colors", f_sub,
    )
    ox_b = p_b[0] + 28
    oy_b = p_b[1] + 62
    for x in range(sx):
        for y in range(sy):
            px = ox_b + x * cell_side
            py = oy_b + (sy - 1 - y) * cell_side
            # 水密隔舱底色
            ci = comp_map.get((x, y, mid_z))
            if ci is not None:
                c_col = tint(COMP_PALETTE[ci % len(COMP_PALETTE)], 0.65)
                draw.rectangle((px, py, px + cell_side - 1, py + cell_side - 1), fill=c_col)
            # 先画后景（靠 PORT/STBD 舷墙上的大设备影子），再画中轴格
            b_mid = grid.get((x, y, mid_z))
            if b_mid is not None:
                col, tag, _ = block_visual(b_mid["id"])
                draw.rectangle((px, py, px + cell_side - 1, py + cell_side - 1), fill=col, outline=(22, 32, 46))
                if tag and cell_side >= 18:
                    draw.text((px + 2, py + 3), tag[:3], fill=(15, 23, 35), font=f_tag)
            else:
                # 投影两侧门/梯子/顶灯提示
                for z_probe in (mid_z - 1, mid_z + 1):
                    bp = grid.get((x, y, z_probe))
                    if bp and bp["id"] in ("barotrauma:iron_ladder", "barotrauma:hatch_ladder"):
                        col, tag, _ = block_visual(bp["id"])
                        draw.rectangle((px + 3, py + 2, px + cell_side - 4, py + cell_side - 3),
                                       outline=col, width=2)
                        break

    # 在纵剖面上仅叠加经过中轴 Z = mid_z 的舱室名称（避免左右舷侧舱标签重叠）
    for r in rooms:
        if not (r["zPort"] <= mid_z <= r["zStbd"]):
            continue
        rx = ox_b + ((r["x0"] + r["x1"] + 1) / 2.0) * cell_side
        ry = oy_b + (sy - 1 - r["yCeil"]) * cell_side + 2
        label = r["id"].upper()
        draw.text((rx - len(label) * 3.5, ry), label, fill=TEXT_MAIN, font=f_tag)

    # ------------------------------------------------------------------
    # Deck Floor Plan helper (Panel C = Upper, Panel D = Lower)
    # ------------------------------------------------------------------
    upper_rooms = [r for r in rooms if r.get("deck") == "upper"]
    lower_rooms = [r for r in rooms if r.get("deck") == "lower"]

    upper_y0 = min((r["yFloor"] for r in upper_rooms), default=7)
    upper_y1 = max((r["yCeil"] for r in upper_rooms), default=min(sy - 2, 10))
    lower_y0 = min((r["yFloor"] for r in lower_rooms), default=2)
    lower_y1 = max((r["yCeil"] for r in lower_rooms), default=5)

    def draw_deck_plan(
        panel_box: tuple[int, int, int, int],
        title: str,
        deck_rooms: list[dict[str, Any]],
        y_floor: int,
        y_ceil: int,
    ) -> None:
        draw_panel_frame(
            draw, panel_box, title, f_h2,
            f"Projected Y={y_floor}..{y_ceil}  |  Seafoam = 1x2 walkable BFS  |  Port (-Z) top, Starboard (+Z) bottom",
            f_sub,
        )
        ox = panel_box[0] + 40
        oy = panel_box[1] + 74

        # 坐标尺
        for x in range(0, sx, 2):
            draw.text((ox + x * cell_plan + 4, oy - 16), str(x), fill=TEXT_MUTED, font=f_tag)
        for z in range(sz):
            draw.text((ox - 24, oy + z * cell_plan + 6), f"Z{z}", fill=TEXT_MUTED, font=f_tag)

        for x in range(sx):
            for z in range(sz):
                px = ox + x * cell_plan
                py = oy + z * cell_plan

                # 先找该列在 [y_floor..y_ceil] 内最高优先级的方块
                best_block = None
                best_prio = -1
                best_vis = None
                has_light = False
                has_vent = False
                for y in range(y_floor, y_ceil + 1):
                    b = grid.get((x, y, z))
                    if b is None:
                        continue
                    bid = b["id"]
                    if "light" in bid or bid == "barotrauma:lamp":
                        has_light = True
                    if bid == "barotrauma:vent":
                        has_vent = True
                    vis = block_visual(bid)
                    if vis[2] > best_prio:
                        best_prio = vis[2]
                        best_block = b
                        best_vis = vis

                # 背景：可通行格给柔和绿蓝底色，水密内部给深舱底色
                is_walk = any((x, y, z) in walk_set for y in range(y_floor, min(y_floor + 2, y_ceil + 1)))
                has_floor = (x, y_floor - 1, z) in grid

                if best_block is not None and best_block["id"] in WALL_COLORS:
                    draw.rectangle((px, py, px + cell_plan - 1, py + cell_plan - 1),
                                   fill=best_vis[0], outline=(24, 34, 48))
                else:
                    if is_walk:
                        bg = WALK_TINT
                    elif has_floor:
                        bg = (24, 36, 52)
                    else:
                        bg = BG_PANEL
                    draw.rectangle((px, py, px + cell_plan - 1, py + cell_plan - 1),
                                   fill=bg, outline=GRID_LINE)

                    if best_block is not None and best_vis is not None and best_prio >= 60:
                        col, tag, _ = best_vis
                        pad = 2
                        draw.rounded_rectangle(
                            (px + pad, py + pad, px + cell_plan - 1 - pad, py + cell_plan - 1 - pad),
                            radius=4, fill=col, outline=(15, 22, 32), width=1,
                        )
                        if tag:
                            draw.text((px + 4, py + 7), tag[:3], fill=(12, 18, 28), font=f_tag)

                # 叠加下舱口提示（地板层有 hatch_ladder 时画金色虚框）
                floor_b = grid.get((x, y_floor - 1, z))
                if floor_b and floor_b["id"] == "barotrauma:hatch_ladder":
                    draw.rectangle((px + 3, py + 3, px + cell_plan - 4, py + cell_plan - 4),
                                   outline=(251, 191, 36), width=2)
                    if floor_b.get("part") == "middle":
                        draw.text((px + 5, py + 7), "DN", fill=(251, 191, 36), font=f_tag)

                # 叠加顶灯圆点 & 通风口小标
                if has_light:
                    cx = px + cell_plan // 2
                    cy = py + cell_plan // 2
                    draw.ellipse((cx - 4, cy - 4, cx + 4, cy + 4), fill=(254, 249, 195), outline=(202, 138, 4))
                if has_vent:
                    draw.rectangle((px + cell_plan - 8, py + 2, px + cell_plan - 3, py + 7),
                                   fill=(94, 234, 212))

        # 绘制每个舱室的走廊引导线与舱室悬浮徽章（支持 2D 左右舷多舱并行，不再挤在底边重叠）
        for r in deck_rooms:
            x0, x1 = r["x0"], r["x1"]
            zp, zs = r["zPort"], r["zStbd"]
            cz0, cz1 = r.get("corridorZ0", 1), r.get("corridorZ1", 0)
            if cz0 <= cz1:
                cbox = (
                    ox + x0 * cell_plan + 2,
                    oy + cz0 * cell_plan + 2,
                    ox + (x1 + 1) * cell_plan - 2,
                    oy + (cz1 + 1) * cell_plan - 2,
                )
                draw.rectangle(cbox, outline=(72, 202, 228), width=1)
            clutter_pct = r.get("clutter", 0.0) * 100.0
            title_txt = f"{r['label']} {clutter_pct:.0f}%"
            tw = int(draw.textlength(title_txt, font=f_tag))
            rx_mid = ox + ((x0 + x1 + 1) * cell_plan) // 2
            rz_mid = oy + ((zp + zs + 1) * cell_plan) // 2
            bx0 = rx_mid - tw // 2 - 5
            by0 = rz_mid - 8
            draw.rounded_rectangle((bx0, by0, bx0 + tw + 10, by0 + 17),
                                   radius=4, fill=(11, 18, 28), outline=(60, 108, 138), width=1)
            draw.text((bx0 + 5, by0 + 2), title_txt, fill=TEXT_MAIN, font=f_tag)

    p_c = (20, mid_y, width - 20, mid_y + plan_h)
    draw_deck_plan(p_c, "3. Upper Deck Floor Plan (X x Z)", upper_rooms, upper_y0, upper_y1)

    p_d = (20, bot_y, min(width - 420, 20 + plan_w), bot_y + plan_h)
    # 如果宽度足够放左右两栏，下层在左、横断面与图例在右；否则下层通栏下方另起
    if p_d[2] - p_d[0] >= sx * (cell_plan - 4) + 80:
        draw_deck_plan(p_d, "4. Lower Deck Floor Plan (X x Z)", lower_rooms, lower_y0, lower_y1)
        p_e = (p_d[2] + 20, bot_y, width - 20, bot_y + cross_h)
    else:
        p_d = (20, bot_y, width - 20, bot_y + plan_h)
        draw_deck_plan(p_d, "4. Lower Deck Floor Plan (X x Z)", lower_rooms, lower_y0, lower_y1)
        p_e = None

    # ------------------------------------------------------------------
    # Panel E: Cross-Sections & Legend
    # ------------------------------------------------------------------
    if p_e is not None:
        draw_panel_frame(draw, p_e, "5. Legend & Cross-Sections (Z x Y)", f_h2, "", f_sub)
        lx = p_e[0] + 18
        ly = p_e[1] + 44
        # 挑 2 个关键断面（后部轮机、前部舰桥）
        slice_xs = [max(4, sx // 4), min(sx - 5, (sx * 3) // 4)]
        c_sz = max(10, min(14, (p_e[2] - p_e[0] - 54) // max(1, sz * 2 + 2)))
        for idx, slice_x in enumerate(slice_xs):
            bx = lx + idx * (sz * c_sz + 24)
            draw.text((bx, ly), f"X = {slice_x}", fill=TEXT_MUTED, font=f_tag)
            for z in range(sz):
                for y in range(sy):
                    b = grid.get((slice_x, y, z))
                    if b is None:
                        continue
                    col, _, _ = block_visual(b["id"])
                    px = bx + z * c_sz
                    py = ly + 16 + (sy - 1 - y) * c_sz
                    draw.rectangle((px, py, px + c_sz - 1, py + c_sz - 1), fill=col, outline=(20, 28, 40))

        # 紧凑图例
        leg_y = ly + sy * c_sz + 28
        legend_items = [
            ("Plating", WALL_COLORS["barotrauma:submarine_plating"]),
            ("White Panel", WALL_COLORS["barotrauma:square_white_panel_wall"]),
            ("Gray Smooth", WALL_COLORS["barotrauma:gray_smooth_cement_wall"]),
            ("Green Tile", WALL_COLORS["barotrauma:dark_green_mosaic_tile_wall"]),
            ("Hull Glass", WALL_COLORS["barotrauma:hull_glass"]),
            ("Walkable BFS", WALK_TINT),
            ("NAV / PER", (56, 189, 248)),
            ("RCT / ENG", (251, 146, 60)),
            ("JB / BAT / CAP", (250, 204, 21)),
            ("GUN / LDR", (244, 63, 94)),
            ("FAB / DEC", (168, 85, 247)),
            ("O2 / DSL", (45, 212, 191)),
        ]
        col_w = (p_e[2] - p_e[0] - 32) // 2
        for i, (lbl, col) in enumerate(legend_items):
            rx = lx + (i % 2) * col_w
            ry = leg_y + (i // 2) * 20
            if ry + 16 > p_e[3] - 8:
                break
            draw.rectangle((rx, ry + 2, rx + 12, ry + 14), fill=col, outline=(200, 210, 220))
            draw.text((rx + 18, ry), lbl, fill=TEXT_MAIN, font=f_tag)

    png_path.parent.mkdir(parents=True, exist_ok=True)
    img.save(png_path)
    return png_path


def main() -> int:
    if len(sys.argv) < 2:
        print("Usage: python tools/shipyard_blueprint_render.py <blueprint.json> [output.png]", file=sys.stderr)
        return 2
    json_path = Path(sys.argv[1])
    if not json_path.is_file():
        print(f"Input JSON not found: {json_path}", file=sys.stderr)
        return 1
    png_path = Path(sys.argv[2]) if len(sys.argv) >= 3 else json_path.with_suffix(".png")
    out = render_blueprint(json_path, png_path)
    print(f"Rendered blueprint preview: {out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
