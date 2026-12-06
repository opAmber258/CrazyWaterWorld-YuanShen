package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import com.opamb.barotrauma.world.shipyard.ShipyardValidator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 船厂第一人称 E 键工程方块与快捷配置界面（继承 ScaledScreen，完全替代原版背包/合成格）。
 */
public final class ShipyardInventoryScreen extends ScaledScreen {

    private static final int PANEL_W = 488;
    private static final int PANEL_H = 304;
    private static final int COLS = 10;
    private static final int ROWS = 6;
    private static final int CELL = 29;
    private static final int GRID_X = 12;
    private static final int GRID_Y = 52;
    private static final int GRID_W = COLS * CELL + 6;
    private static final int GRID_H = ROWS * CELL + 4;
    private static final int SIDE_X = GRID_X + GRID_W + 10;
    private static final int SIDE_W = PANEL_W - SIDE_X - 10;
    private static final int HOTBAR_Y = 264;

    private static final int BG_PANEL = 0xEE0F1416;
    private static final int BG_CARD = 0xE8161E20;
    private static final int BG_SLOT = 0xE01D2628;
    private static final int BG_HOVER = 0xEE263235;
    private static final int BORDER = 0xFF2E3D3E;
    private static final int BORDER_STRONG = 0xFF516668;
    private static final int TEXT = 0xFFEAEFE9;
    private static final int TEXT_MUTED = 0xFFACB8B2;
    private static final int TEXT_DIM = 0xFF7D8B85;
    private static final int ACCENT = 0xFFF08A2C;
    private static final int ACCENT_SOFT = 0x40F08A2C;
    private static final int CYAN = 0xFF6FD3FF;
    private static final int GOLD = 0xFFFFD24C;

    private EditBox search;
    private ShipyardPalette.Category category = ShipyardPalette.Category.ALL;
    private boolean trackedTabActive;
    private int scrollRow;
    private ShipyardPalette.Entry hoveredGridEntry;
    private ShipyardPalette.Entry hoveredHotbarEntry;
    private ShipyardPalette.Entry carriedEntry;
    private boolean carriedFromHotbar;
    private int carriedFromSet = -1;
    private int carriedFromSlot = -1;
    private long carryPickMs;
    private float smoothHotbarSlot;
    private long lastRenderMs;

    public ShipyardInventoryScreen() {
        super(Component.literal("造船厂工程方块库"), PANEL_W, PANEL_H);
        this.trackedTabActive = ShipyardClient.trackedRequirementId() != null;
        this.smoothHotbarSlot = ShipyardClient.hotbarSlot();
        this.lastRenderMs = System.currentTimeMillis();
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(font, 146, 10, 146, 12, Component.translatable("shipyard.editor.search"));
        search.setHint(Component.translatable("shipyard.editor.search"));
        search.setBordered(false);
        search.setMaxLength(32);
        search.setResponder(t -> scrollRow = 0);
        addRenderableWidget(search);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void returnCarriedHotbarIfAny() {
        // 抓起快捷栏方块尚未放下就关闭/取消/切换界面时，优先放回来源套栏和原槽位，绝不覆盖其他已占槽位。
        if (carriedEntry != null && carriedFromHotbar) {
            int set = carriedFromSet >= 0 ? carriedFromSet : ShipyardClient.hotbarSet();
            if (carriedFromSlot >= 0 && ShipyardClient.hotbarEntry(set, carriedFromSlot) == null) {
                ShipyardClient.setHotbarSlot(set, carriedFromSlot, carriedEntry);
            } else {
                boolean placed = false;
                for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
                    if (ShipyardClient.hotbarEntry(set, i) == null) {
                        ShipyardClient.setHotbarSlot(set, i, carriedEntry);
                        placed = true;
                        break;
                    }
                }
                if (!placed) {
                    for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
                        if (ShipyardClient.hotbarEntry(i) == null) {
                            ShipyardClient.setHotbarSlot(i, carriedEntry);
                            break;
                        }
                    }
                }
            }
        }
        carriedEntry = null;
        carriedFromHotbar = false;
        carriedFromSet = -1;
        carriedFromSlot = -1;
    }

    @Override
    public void onClose() {
        returnCarriedHotbarIfAny();
        super.onClose();
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (trackedTabActive && ShipyardClient.trackedRequirementId() == null) {
            trackedTabActive = false;
            scrollRow = 0;
        }
        hoveredGridEntry = null;
        hoveredHotbarEntry = null;
        long now = System.currentTimeMillis();
        float dt = Math.max(0.001F, Math.min(0.06F, (now - lastRenderMs) / 1000.0F));
        lastRenderMs = now;
        smoothHotbarSlot += (ShipyardClient.hotbarSlot() - smoothHotbarSlot) * (1.0F - (float) Math.exp(-dt * 24.0F));

        // 外框与标题栏
        g.fill(0, 0, PANEL_W, PANEL_H, BG_PANEL);
        frame(g, 0, 0, PANEL_W, PANEL_H, BORDER_STRONG);
        g.fill(1, 1, PANEL_W - 1, 28, BG_CARD);
        g.fill(1, 28, PANEL_W - 1, 29, BORDER);
        g.fill(8, 7, 11, 21, ACCENT);
        g.drawString(font, "造船厂工程方块库", 16, 10, TEXT, false);

        // 暗色搜索框
        boolean sFocused = search != null && search.isFocused();
        g.fill(128, 6, 296, 23, BG_SLOT);
        frame(g, 128, 6, 168, 17, sFocused ? ACCENT : BORDER);
        ShipyardIcons.drawSearch(g, 131, 9, sFocused ? ACCENT : TEXT_DIM);

        // 顶栏右侧快捷按钮（含说明书图标按钮）
        int manX = PANEL_W - 176;
        boolean manHover = inBox(mouseX, mouseY, manX, 6, 50, 17);
        g.fill(manX, 6, manX + 50, 23, manHover ? BG_HOVER : BG_SLOT);
        frame(g, manX, 6, 50, 17, manHover ? CYAN : BORDER);
        ShipyardIcons.drawBook(g, manX + 3, 9, manHover ? CYAN : TEXT, ACCENT);
        g.drawString(font, "说明书", manX + 17, 11, manHover ? CYAN : TEXT_MUTED, false);

        drawChip(g, mouseX, mouseY, PANEL_W - 122, 6, 76, 17, "Tab 上帝视角", false, CYAN);
        drawChip(g, mouseX, mouseY, PANEL_W - 42, 6, 34, 17, "× E", false, 0xFFE06A5A);

        // 分类页签
        int catY = 34;
        int cx = GRID_X;
        String trackedId = ShipyardClient.trackedRequirementId();
        if (trackedId != null) {
            int rw = font.width("◎满足条件") + 10;
            drawChip(g, mouseX, mouseY, cx, catY, rw, 14, "◎满足条件", trackedTabActive, GOLD);
            cx += rw + 3;
        }
        for (ShipyardPalette.Category cat : ShipyardPalette.Category.values()) {
            int cw = font.width(cat.label()) + 10;
            drawChip(g, mouseX, mouseY, cx, catY, cw, 14, cat.label(), !trackedTabActive && category == cat, ACCENT);
            cx += cw + 3;
        }

        List<ShipyardPalette.Entry> entries = filtered();
        String countTxt = entries.size() + " 项";
        g.drawString(font, countTxt, GRID_X + GRID_W - font.width(countTxt) - 2, catY + 3,
                trackedTabActive && trackedId != null ? GOLD : TEXT_DIM, false);

        // 左侧方块网格
        g.fill(GRID_X, GRID_Y, GRID_X + GRID_W, GRID_Y + GRID_H, BG_CARD);
        frame(g, GRID_X, GRID_Y, GRID_W, GRID_H, BORDER);

        int totalRows = Math.max(1, (entries.size() + COLS - 1) / COLS);
        int maxScroll = Math.max(0, totalRows - ROWS);
        scrollRow = Math.max(0, Math.min(scrollRow, maxScroll));

        ShipyardPalette.Entry currentSel = ShipyardClient.selectedEntry();
        int recBorder = ShipyardClient.trackedBorderColor();
        int recTop = ShipyardClient.trackedGlowTop();
        int recBot = ShipyardClient.trackedGlowBottom();

        enableDesignScissor(g, GRID_X + 2, GRID_Y + 2, GRID_X + GRID_W - 2, GRID_Y + GRID_H - 2);
        int first = scrollRow * COLS;
        for (int r = 0; r < ROWS; r++) {
            for (int c = 0; c < COLS; c++) {
                int idx = first + r * COLS + c;
                if (idx >= entries.size()) {
                    break;
                }
                ShipyardPalette.Entry entry = entries.get(idx);
                int gx = GRID_X + 4 + c * CELL;
                int gy = GRID_Y + 4 + r * CELL;
                boolean isSel = currentSel != null && currentSel.state().getBlock() == entry.state().getBlock();
                boolean isRec = trackedId != null && ShipyardPalette.satisfiesRequirement(entry.state(), trackedId);
                boolean hover = inBox(mouseX, mouseY, gx, gy, CELL - 3, CELL - 3);
                if (hover) {
                    hoveredGridEntry = entry;
                }
                if (isRec && !isSel) {
                    g.fill(gx, gy, gx + CELL - 3, gy + CELL - 3, hover ? BG_HOVER : BG_SLOT);
                    g.fillGradient(gx, gy, gx + CELL - 3, gy + CELL - 3, recTop, recBot);
                } else {
                    g.fill(gx, gy, gx + CELL - 3, gy + CELL - 3,
                            isSel ? ACCENT_SOFT : hover ? BG_HOVER : BG_SLOT);
                }
                int bd = isSel ? ACCENT : isRec ? recBorder : hover ? BORDER_STRONG : BORDER;
                frame(g, gx, gy, CELL - 3, CELL - 3, bd);
                g.renderItem(entry.icon(), gx + 5, gy + 5);
                if (isRec) {
                    g.fill(gx + CELL - 7, gy + 1, gx + CELL - 3, gy + 5, recBorder);
                }
            }
        }
        g.disableScissor();

        // 网格下方操作提示
        String gridHint = carriedEntry != null
                ? "已抓起「" + carriedEntry.name() + "」· 点击下方快捷栏放入 · 右键/空白处取消"
                : "左键抓起方块再点快捷栏放入/互换 · Shift+左键速装 · Alt 切双快捷栏";
        g.drawString(font, gridHint, GRID_X + 2, GRID_Y + GRID_H + 5,
                carriedEntry != null ? GOLD : TEXT_DIM, false);

        // 右侧工程快捷控制栏
        drawRightSidebar(g, mouseX, mouseY);

        // 底部 9 格造船厂快捷栏
        drawHotbarEditor(g, mouseX, mouseY, trackedId);

        String toast = ShipyardClient.activeToast();
        if (toast != null && !toast.isEmpty()) {
            boolean err = ShipyardClient.isToastError();
            String txt = font.plainSubstrByWidth((err ? "⚠ " : "● ") + toast, PANEL_W - 40);
            int tw = font.width(txt) + 16;
            int tx = (PANEL_W - tw) / 2;
            int ty = HOTBAR_Y - 22;
            g.fill(tx, ty, tx + tw, ty + 16, err ? 0xF4261113 : 0xEE10191D);
            frame(g, tx, ty, tw, 16, err ? 0xFFFF5E4D : CYAN);
            g.drawCenteredString(font, txt, PANEL_W / 2, ty + 4, err ? 0xFFFFD8D2 : 0xFFEAF7FF);
        }
    }

    private void drawRightSidebar(GuiGraphics g, int mx, int my) {
        int x = SIDE_X;
        int y = 34;
        int w = SIDE_W;
        int h = 216;
        g.fill(x, y, x + w, y + h, BG_CARD);
        frame(g, x, y, w, h, BORDER);

        int ix = x + 6;
        int iw = w - 12;
        int cy = y + 6;

        // 1. 第一人称模式与工具箱
        g.drawString(font, "第一人称工具：" + (ShipyardClient.firstPersonBuildMode()
                ? ShipyardClient.fpTool().label : "交互模式"), ix, cy, TEXT_MUTED, false);
        cy += 11;
        int bw3 = (iw - 4) / 3;
        boolean build = ShipyardClient.firstPersonBuildMode();
        boolean wire = build && ShipyardClient.fpTool() == ShipyardClient.FpTool.WIRE;
        drawChip(g, mx, my, ix, cy, bw3, 15, "工具箱 G", false, GOLD);
        drawChip(g, mx, my, ix + bw3 + 2, cy, bw3, 15, "连线 J", wire, CYAN);
        drawChip(g, mx, my, ix + (bw3 + 2) * 2, cy, bw3, 15, "交互", !build, 0xFF34C8AD);
        cy += 21;

        // 2. 对称镜像（第一人称朝向随原版玩家视角）
        g.drawString(font, "对称镜像（朝向随玩家视角）", ix, cy + 4, TEXT_MUTED, false);
        cy += 19;
        byte mirror = ShipyardClient.mirrorAxis();
        drawChip(g, mx, my, ix, cy, bw3, 15, "镜:关", mirror == ShipyardShapes.MIRROR_NONE, CYAN);
        drawChip(g, mx, my, ix + bw3 + 2, cy, bw3, 15, "X轴", mirror == ShipyardShapes.MIRROR_X, CYAN);
        drawChip(g, mx, my, ix + (bw3 + 2) * 2, cy, bw3, 15, "Z轴", mirror == ShipyardShapes.MIRROR_Z, CYAN);
        cy += 21;

        // 3. 3D 视野叠加层
        g.drawString(font, "3D 工程视野", ix, cy, TEXT_MUTED, false);
        cy += 11;
        int bw2 = (iw - 4) / 2;
        drawChip(g, mx, my, ix, cy, bw2, 15, "诊断 K", ShipyardClient.showDiagnostics(), 0xFFE6B85C);
        drawChip(g, mx, my, ix + bw2 + 4, cy, bw2, 15, "舱室 P", ShipyardClient.showCompartments(), 0xFF55D98C);
        cy += 18;
        drawChip(g, mx, my, ix, cy, bw2, 15, "电线", ShipyardClient.showWiring(), CYAN);
        drawChip(g, mx, my, ix + bw2 + 4, cy, bw2, 15, "标尺", ShipyardClient.showRuler(), 0xFF55D98C);
        cy += 22;

        // 4. 待修校验项（点击直接跟踪并切到「◎满足条件」）
        g.drawString(font, "待修校验（点击跟踪）", ix, cy, TEXT_MUTED, false);
        cy += 12;
        ShipyardStatusPacket st = ShipyardClient.status();
        if (st == null) {
            g.drawString(font, "校验同步中…", ix, cy, TEXT_DIM, false);
            return;
        }
        List<ShipyardValidator.Requirement> pending = pendingRequirements(st);
        if (pending.isEmpty()) {
            g.drawString(font, "✓ 全部校验已就绪", ix, cy, 0xFF7BE38B, false);
            return;
        }
        String trackedId = ShipyardClient.trackedRequirementId();
        int limit = Math.min(4, pending.size());
        for (int i = 0; i < limit; i++) {
            ShipyardValidator.Requirement req = pending.get(i);
            boolean isTracked = trackedId != null && trackedId.equals(req.id());
            boolean hover = inBox(mx, my, ix - 2, cy - 1, iw + 4, 13);
            if (isTracked) {
                g.fill(ix - 2, cy - 1, ix + iw + 2, cy + 12, 0x3CFFD24C);
                frame(g, ix - 2, cy - 1, iw + 4, 13, GOLD);
            } else if (hover) {
                g.fill(ix - 2, cy - 1, ix + iw + 2, cy + 12, BG_HOVER);
            }
            int col = isTracked ? 0xFFFFE57A : (req.state() == ShipyardValidator.State.WARN ? 0xFFE6B85C : 0xFFE06A5A);
            String prefix = isTracked ? "◎" : (req.state() == ShipyardValidator.State.WARN ? "!" : "×");
            g.drawString(font, prefix + " " + font.plainSubstrByWidth(req.detail(), iw - 14), ix, cy + 1, col, false);
            cy += 14;
        }
    }

    private void drawHotbarEditor(GuiGraphics g, int mx, int my, String trackedId) {
        long now = System.currentTimeMillis();
        int slotSize = 26;
        int gap = 4;
        int totalW = ShipyardClient.HOTBAR_SIZE * slotSize + (ShipyardClient.HOTBAR_SIZE - 1) * gap;
        int startX = (PANEL_W - totalW) / 2;
        g.fill(startX - 8, HOTBAR_Y - 4, startX + totalW + 8, HOTBAR_Y + slotSize + 6, BG_CARD);
        frame(g, startX - 8, HOTBAR_Y - 4, totalW + 16, slotSize + 10, BORDER);

        // 左侧双套快捷栏切换芯片（套1 / 套2 · Alt）
        int setIdx = ShipyardClient.hotbarSet();
        int setBtnX = startX - 58;
        drawChip(g, mx, my, setBtnX, HOTBAR_Y - 2, 44, 13, "套1", setIdx == 0, CYAN);
        drawChip(g, mx, my, setBtnX, HOTBAR_Y + 13, 44, 13, "套2", setIdx == 1, CYAN);

        // 右侧提示当前工具图标
        ShipyardClient.FpTool fp = ShipyardClient.fpTool();
        int toolBtnX = startX + totalW + 14;
        boolean toolHover = inBox(mx, my, toolBtnX, HOTBAR_Y - 2, 46, 28);
        g.fill(toolBtnX, HOTBAR_Y - 2, toolBtnX + 46, HOTBAR_Y + 26, toolHover ? BG_HOVER : BG_SLOT);
        frame(g, toolBtnX, HOTBAR_Y - 2, 46, 28, toolHover ? fp.color : BORDER);
        ShipyardIcons.drawFpTool(g, fp, toolBtnX + 17, HOTBAR_Y + 1, 0xFFFFFFFF, fp.color);
        g.drawCenteredString(font, "工具 G", toolBtnX + 23, HOTBAR_Y + 15, toolHover ? fp.color : TEXT_DIM);

        float setSwitchT = Math.min(1.0F, (now - ShipyardClient.hotbarSetSwitchMs()) / 190.0F);
        float setEase = 1.0F - (1.0F - setSwitchT) * (1.0F - setSwitchT) * (1.0F - setSwitchT);
        int setSlideY = Math.round((1.0F - setEase) * 6.0F * ShipyardClient.hotbarSetSwitchDir());

        int recBorder = ShipyardClient.trackedBorderColor();
        int recTop = ShipyardClient.trackedGlowTop();
        int recBot = ShipyardClient.trackedGlowBottom();
        for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
            int sx = startX + i * (slotSize + gap);
            int sy = HOTBAR_Y;
            boolean active = i == ShipyardClient.hotbarSlot();
            boolean hover = inBox(mx, my, sx, sy, slotSize, slotSize);
            ShipyardPalette.Entry e = ShipyardClient.hotbarEntry(i);
            if (hover) {
                hoveredHotbarEntry = e;
            }
            boolean rec = e != null && trackedId != null
                    && ShipyardPalette.satisfiesRequirement(e.state(), trackedId);
            int slotBg = hover && carriedEntry != null ? 0x48FFD24C : hover ? BG_HOVER : BG_SLOT;
            g.fill(sx, sy, sx + slotSize, sy + slotSize, slotBg);
            if (rec && !active) {
                g.fillGradient(sx, sy, sx + slotSize, sy + slotSize, recTop, recBot);
            }
            int bd = hover && carriedEntry != null ? GOLD : rec && !active ? recBorder : hover ? BORDER_STRONG : BORDER;
            frame(g, sx, sy, slotSize, slotSize, bd);
            if (e != null) {
                float popT = Math.min(1.0F, (now - ShipyardClient.hotbarSlotPopMs(i)) / 180.0F);
                int popY = popT < 1.0F ? -Math.round((float) Math.sin(popT * Math.PI) * 3.0F) : 0;
                g.renderItem(e.icon(), sx + 5, sy + 5 + setSlideY + popY);
            }
            g.drawString(font, String.valueOf(i + 1), sx + 2, sy + 2, active ? ACCENT : TEXT_DIM, false);
            if (rec) {
                g.fill(sx + slotSize - 6, sy + 2, sx + slotSize - 2, sy + 6, recBorder);
            }
        }

        // 平滑滑动的当前槽位框
        int glideX = Math.round(startX + smoothHotbarSlot * (slotSize + gap));
        g.fill(glideX, HOTBAR_Y, glideX + slotSize, HOTBAR_Y + slotSize, 0x24F08A2C);
        frame(g, glideX, HOTBAR_Y, slotSize, slotSize, ACCENT);
        g.fill(glideX + 2, HOTBAR_Y + slotSize - 2, glideX + slotSize - 2, HOTBAR_Y + slotSize, ACCENT);
    }

    @Override
    protected void renderOverlay(GuiGraphics g, int mouseX, int mouseY) {
        if (carriedEntry != null) {
            float pickT = Math.min(1.0F, (System.currentTimeMillis() - carryPickMs) / 140.0F);
            int bobY = pickT < 1.0F ? -Math.round((float) Math.sin(pickT * Math.PI) * 4.0F) : 0;
            int ix = mouseX - 8;
            int iy = mouseY - 8 + bobY;
            g.fill(ix - 3, iy - 3, ix + 19, iy + 19, 0xA010181B);
            frame(g, ix - 3, iy - 3, 22, 22, GOLD);
            g.renderItem(carriedEntry.icon(), ix, iy);
            return;
        }
        ShipyardPalette.Entry tip = hoveredGridEntry != null ? hoveredGridEntry : hoveredHotbarEntry;
        if (tip != null) {
            String trackedId = ShipyardClient.trackedRequirementId();
            if (trackedId != null && ShipyardPalette.satisfiesRequirement(tip.state(), trackedId)) {
                g.renderTooltip(font,
                        Component.literal(tip.name() + " · ★ 可满足当前跟踪条件"),
                        mouseX, mouseY);
            } else {
                g.renderTooltip(font, tip.icon(), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        if (super.mouseClicked(screenX, screenY, button)) {
            return true;
        }
        double mx = designX(screenX);
        double my = designY(screenY);

        if (button == 0) {
            if (inBox(mx, my, PANEL_W - 176, 6, 50, 17)) {
                returnCarriedHotbarIfAny();
                Minecraft.getInstance().setScreen(new ShipyardManualScreen(this));
                return true;
            }
            if (inBox(mx, my, PANEL_W - 122, 6, 76, 17)) {
                returnCarriedHotbarIfAny();
                ShipyardClient.openEditor();
                return true;
            }
            if (inBox(mx, my, PANEL_W - 42, 6, 34, 17)) {
                onClose();
                return true;
            }
            // 分类芯片
            int catY = 34;
            int cx = GRID_X;
            String trackedId = ShipyardClient.trackedRequirementId();
            if (trackedId != null) {
                int rw = font.width("◎满足条件") + 10;
                if (inBox(mx, my, cx, catY, rw, 14)) {
                    trackedTabActive = true;
                    scrollRow = 0;
                    return true;
                }
                cx += rw + 3;
            }
            for (ShipyardPalette.Category cat : ShipyardPalette.Category.values()) {
                int cw = font.width(cat.label()) + 10;
                if (inBox(mx, my, cx, catY, cw, 14)) {
                    trackedTabActive = false;
                    category = cat;
                    scrollRow = 0;
                    return true;
                }
                cx += cw + 3;
            }
        }

        // 方块网格点击（仿原版 Minecraft：左键抓起方块再点快捷栏放入，Shift+左键速装，右键取消/速装并关闭）
        if ((button == 0 || button == 1)
                && inBox(mx, my, GRID_X + 4, GRID_Y + 4, COLS * CELL, ROWS * CELL)) {
            int col = (int) ((mx - (GRID_X + 4)) / CELL);
            int row = (int) ((my - (GRID_Y + 4)) / CELL);
            if (col >= 0 && col < COLS && row >= 0 && row < ROWS) {
                List<ShipyardPalette.Entry> entries = filtered();
                int idx = (scrollRow + row) * COLS + col;
                if (idx >= 0 && idx < entries.size()) {
                    ShipyardPalette.Entry picked = entries.get(idx);
                    if (button == 1) {
                        if (carriedEntry != null) {
                            returnCarriedHotbarIfAny();
                        } else {
                            ShipyardClient.setHotbarSlot(ShipyardClient.hotbarSlot(), picked);
                            ShipyardClient.showToast("槽" + (ShipyardClient.hotbarSlot() + 1) + " 已装入：" + picked.name());
                            onClose();
                        }
                        return true;
                    }
                    if (hasShiftDown()) {
                        int targetSlot = findQuickAssignSlot();
                        ShipyardClient.setHotbarSlot(targetSlot, picked);
                        ShipyardClient.selectHotbarSlot(targetSlot);
                        ShipyardClient.showToast("套" + (ShipyardClient.hotbarSet() + 1)
                                + " 槽" + (targetSlot + 1) + " 已装入：" + picked.name());
                        return true;
                    }
                    if (carriedEntry != null && carriedEntry.state().getBlock() == picked.state().getBlock()) {
                        returnCarriedHotbarIfAny();
                    } else {
                        if (carriedFromHotbar) {
                            returnCarriedHotbarIfAny();
                        }
                        carriedEntry = picked;
                        carriedFromHotbar = false;
                        carriedFromSet = -1;
                        carriedFromSlot = -1;
                        carryPickMs = System.currentTimeMillis();
                    }
                    return true;
                }
            }
        }

        if (button == 0 && handleSidebarClick(mx, my)) {
            return true;
        }

        // 底部双套快捷栏切换、工具按钮与 9 格快捷栏点击（支持抓起、放入、互换）
        int slotSize = 26;
        int gap = 4;
        int totalW = ShipyardClient.HOTBAR_SIZE * slotSize + (ShipyardClient.HOTBAR_SIZE - 1) * gap;
        int startX = (PANEL_W - totalW) / 2;

        if (button == 0) {
            int setBtnX = startX - 58;
            if (inBox(mx, my, setBtnX, HOTBAR_Y - 2, 44, 13)) {
                ShipyardClient.selectHotbarSet(0);
                return true;
            }
            if (inBox(mx, my, setBtnX, HOTBAR_Y + 13, 44, 13)) {
                ShipyardClient.selectHotbarSet(1);
                return true;
            }
            int toolBtnX = startX + totalW + 14;
            if (inBox(mx, my, toolBtnX, HOTBAR_Y - 2, 46, 28)) {
                returnCarriedHotbarIfAny();
                Minecraft.getInstance().setScreen(new ShipyardFpToolWheelScreen(false));
                return true;
            }
        }

        if (button == 0 || button == 1) {
            for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
                int sx = startX + i * (slotSize + gap);
                if (inBox(mx, my, sx, HOTBAR_Y, slotSize, slotSize)) {
                    if (button == 1) {
                        if (carriedEntry != null) {
                            ShipyardPalette.Entry existing = ShipyardClient.hotbarEntry(i);
                            ShipyardClient.setHotbarSlot(i, carriedEntry);
                            ShipyardClient.selectHotbarSlot(i);
                            if (carriedFromHotbar) {
                                carriedEntry = existing;
                                carriedFromHotbar = existing != null;
                                carriedFromSet = existing != null ? ShipyardClient.hotbarSet() : -1;
                                carriedFromSlot = existing != null ? i : -1;
                                carryPickMs = System.currentTimeMillis();
                            } else {
                                carriedEntry = null;
                            }
                        } else if (hasShiftDown()) {
                            ShipyardClient.setHotbarSlot(i, null);
                        } else {
                            ShipyardClient.selectHotbarSlot(i);
                        }
                        return true;
                    }
                    if (carriedEntry != null) {
                        ShipyardPalette.Entry existing = ShipyardClient.hotbarEntry(i);
                        ShipyardClient.setHotbarSlot(i, carriedEntry);
                        ShipyardClient.selectHotbarSlot(i);
                        if (!hasShiftDown()) {
                            if (carriedFromHotbar) {
                                carriedEntry = existing;
                                carriedFromHotbar = existing != null;
                                carriedFromSet = existing != null ? ShipyardClient.hotbarSet() : -1;
                                carriedFromSlot = existing != null ? i : -1;
                                carryPickMs = System.currentTimeMillis();
                            } else {
                                carriedEntry = null;
                            }
                        }
                    } else {
                        ShipyardPalette.Entry existing = ShipyardClient.hotbarEntry(i);
                        ShipyardClient.selectHotbarSlot(i);
                        if (existing != null) {
                            carriedEntry = existing;
                            carriedFromHotbar = true;
                            carriedFromSet = ShipyardClient.hotbarSet();
                            carriedFromSlot = i;
                            carryPickMs = System.currentTimeMillis();
                            ShipyardClient.setHotbarSlot(i, null);
                        }
                    }
                    return true;
                }
            }
        }

        // 点击面板外或空白处取消抓取：来自快捷栏的恢复原槽，来自方块库的直接丢弃。
        if (carriedEntry != null) {
            returnCarriedHotbarIfAny();
        }
        return true;
    }

    private static int findQuickAssignSlot() {
        for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
            if (ShipyardClient.hotbarEntry(i) == null) {
                return i;
            }
        }
        return ShipyardClient.hotbarSlot();
    }

    private boolean handleSidebarClick(double mx, double my) {
        int ix = SIDE_X + 6;
        int iw = SIDE_W - 12;
        int cy = 34 + 6 + 11;
        int bw3 = (iw - 4) / 3;
        if (inBox(mx, my, ix, cy, bw3, 15)) {
            Minecraft.getInstance().setScreen(new ShipyardFpToolWheelScreen(false));
            return true;
        }
        if (inBox(mx, my, ix + bw3 + 2, cy, bw3, 15)) {
            ShipyardClient.setFpTool(ShipyardClient.FpTool.WIRE);
            return true;
        }
        if (inBox(mx, my, ix + (bw3 + 2) * 2, cy, bw3, 15)) {
            if (ShipyardClient.firstPersonBuildMode()) {
                ShipyardClient.toggleFirstPersonBuildMode();
            }
            return true;
        }
        cy += 21 + 19;
        if (inBox(mx, my, ix, cy, bw3, 15)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_NONE);
            return true;
        }
        if (inBox(mx, my, ix + bw3 + 2, cy, bw3, 15)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_X);
            return true;
        }
        if (inBox(mx, my, ix + (bw3 + 2) * 2, cy, bw3, 15)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_Z);
            return true;
        }
        cy += 21 + 11;
        int bw2 = (iw - 4) / 2;
        if (inBox(mx, my, ix, cy, bw2, 15)) {
            ShipyardClient.toggleDiagnostics();
            return true;
        }
        if (inBox(mx, my, ix + bw2 + 4, cy, bw2, 15)) {
            ShipyardClient.toggleCompartments();
            return true;
        }
        cy += 18;
        if (inBox(mx, my, ix, cy, bw2, 15)) {
            ShipyardClient.toggleWiring();
            return true;
        }
        if (inBox(mx, my, ix + bw2 + 4, cy, bw2, 15)) {
            ShipyardClient.toggleRuler();
            return true;
        }
        cy += 22 + 12;
        ShipyardStatusPacket st = ShipyardClient.status();
        if (st != null) {
            List<ShipyardValidator.Requirement> pending = pendingRequirements(st);
            int limit = Math.min(4, pending.size());
            for (int i = 0; i < limit; i++) {
                if (inBox(mx, my, ix - 2, cy - 1, iw + 4, 13)) {
                    boolean now = ShipyardClient.toggleTrackedRequirement(pending.get(i).id());
                    trackedTabActive = now;
                    scrollRow = 0;
                    return true;
                }
                cy += 14;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        int totalRows = Math.max(1, (filtered().size() + COLS - 1) / COLS);
        int maxScroll = Math.max(0, totalRows - ROWS);
        scrollRow = (int) Math.max(0, Math.min(maxScroll, scrollRow - Math.signum(delta)));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (search != null && search.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                search.setFocused(false);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE
                || Minecraft.getInstance().options.keyInventory.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT_ALT || keyCode == GLFW.GLFW_KEY_RIGHT_ALT) {
            ShipyardClient.toggleHotbarSet();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            returnCarriedHotbarIfAny();
            ShipyardClient.openEditor();
            return true;
        }
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9) {
            int slot = keyCode - GLFW.GLFW_KEY_1;
            if (hoveredGridEntry != null) {
                ShipyardClient.setHotbarSlot(slot, hoveredGridEntry);
                ShipyardClient.selectHotbarSlot(slot);
                ShipyardClient.showToast("槽" + (slot + 1) + " 已装入：" + hoveredGridEntry.name());
            } else {
                ShipyardClient.selectHotbarSlot(slot);
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private List<ShipyardPalette.Entry> filtered() {
        String q = search == null ? "" : search.getValue();
        String trackedId = ShipyardClient.trackedRequirementId();
        if (trackedTabActive && trackedId != null) {
            List<ShipyardPalette.Entry> all = ShipyardPalette.entries(ShipyardPalette.Category.ALL, q);
            List<ShipyardPalette.Entry> matched = new ArrayList<>();
            for (ShipyardPalette.Entry entry : all) {
                if (ShipyardPalette.satisfiesRequirement(entry.state(), trackedId)) {
                    matched.add(entry);
                }
            }
            return matched;
        }
        return ShipyardPalette.entries(category, q);
    }

    private static List<ShipyardValidator.Requirement> pendingRequirements(ShipyardStatusPacket st) {
        return st.requirements().stream()
                .filter(r -> r.state() != ShipyardValidator.State.OK)
                .toList();
    }

    private void drawChip(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean active, int accent) {
        boolean hover = inBox(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, active ? ACCENT_SOFT : hover ? BG_HOVER : BG_SLOT);
        frame(g, x, y, w, h, active ? accent : hover ? BORDER_STRONG : BORDER);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, active ? accent : TEXT_MUTED);
    }

    private static boolean inBox(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
