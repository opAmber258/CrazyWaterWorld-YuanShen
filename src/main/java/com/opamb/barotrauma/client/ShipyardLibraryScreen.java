package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardLibraryActionPacket;
import com.opamb.barotrauma.network.ShipyardLibraryListPacket;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 潜艇工程与船库管理中心（继承 ScaledScreen）：
 * 支持一键新开造船厂（保存并新开 / 标准起手船坞 / 纯空船台）、当前船保存与另存新档、
 * 搜索与分类筛选、重命名、克隆副本、导出 NBT、二次确认防误删/防误覆盖。
 */
public final class ShipyardLibraryScreen extends ScaledScreen {

    private static final int PANEL_W = 580;
    private static final int PANEL_H = 346;

    private static final int LIST_X = 16;
    private static final int LIST_Y = 116;
    private static final int LIST_W = 334;
    private static final int LIST_H = 212;
    private static final int ROW_H = 30;

    private static final int RIGHT_X = 362;
    private static final int RIGHT_Y = 86;
    private static final int RIGHT_W = 208;
    private static final int RIGHT_H = 250;

    private static final int BG_PANEL = 0xF40E1315;
    private static final int BG_CARD = 0xEC151D20;
    private static final int BG_SLOT = 0xE61C262A;
    private static final int BG_HOVER = 0xF0253338;
    private static final int BORDER = 0xFF2E3E42;
    private static final int BORDER_STRONG = 0xFF536B70;
    private static final int TEXT = 0xFFEAEFE9;
    private static final int TEXT_MUTED = 0xFFACB8B2;
    private static final int TEXT_DIM = 0xFF788680;
    private static final int ACCENT = 0xFFF08A2C;
    private static final int ACCENT_SOFT = 0x3DF08A2C;
    private static final int CYAN = 0xFF6FD3FF;
    private static final int GOLD = 0xFFFFD24C;
    private static final int GREEN = 0xFF55D98C;
    private static final int RED = 0xFFE06A5A;

    private EditBox projectNameBox;
    private EditBox searchBox;
    private EditBox renameBox;
    private final ShipyardAnim.Animator anim = new ShipyardAnim.Animator();
    private boolean pointerDown;

    private int filterMode; // 0=全部 1=适航认证 2=仅我的 3=模板
    private int sortMode;   // 0=最新 1=名称 2=方块数
    private int selected;
    private int scroll;
    private String lastSelectedId = "";

    private String confirmDeleteId = "";
    private long confirmDeleteUntil;
    private String confirmLoadId = "";
    private long confirmLoadUntil;
    private String confirmNewMode = "";
    private long confirmNewUntil;
    private int lastClickIndex = -1;
    private long lastClickTime;

    public ShipyardLibraryScreen() {
        super(Component.literal("潜艇工程与船库管理"), PANEL_W, PANEL_H);
    }

    @Override
    protected void init() {
        super.init();

        projectNameBox = new EditBox(font, 23, 59, 146, 12, Component.literal("当前工程船名"));
        projectNameBox.setBordered(false);
        projectNameBox.setMaxLength(48);
        projectNameBox.setValue(resolveDefaultProjectName());
        addRenderableWidget(projectNameBox);

        searchBox = new EditBox(font, 33, 97, 84, 12, Component.literal("搜索蓝图"));
        searchBox.setHint(Component.literal("搜索船名 / ID"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(32);
        searchBox.setResponder(q -> {
            scroll = 0;
            selected = 0;
            syncRenameBox();
        });
        addRenderableWidget(searchBox);

        renameBox = new EditBox(font, RIGHT_X + 12, RIGHT_Y + 29, 132, 12, Component.literal("重命名蓝图"));
        renameBox.setBordered(false);
        renameBox.setMaxLength(48);
        addRenderableWidget(renameBox);

        syncSelectedToActiveShip();
        syncRenameBox();
    }

    private String resolveDefaultProjectName() {
        ShipyardStatePacket st = ShipyardClient.state();
        if (st != null && !st.shipId().isEmpty()) {
            for (ShipyardLibraryListPacket.Entry e : ShipyardClient.library()) {
                if (e.id().equals(st.shipId())) {
                    return e.name();
                }
            }
            return st.shipId();
        }
        return "潜艇_" + (ShipyardClient.library().size() + 1);
    }

    private void syncSelectedToActiveShip() {
        ShipyardStatePacket st = ShipyardClient.state();
        if (st == null || st.shipId().isEmpty()) {
            return;
        }
        List<ShipyardLibraryListPacket.Entry> list = filteredEntries();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(st.shipId())) {
                selected = i;
                return;
            }
        }
    }

    private void syncRenameBox() {
        if (renameBox == null) {
            return;
        }
        ShipyardLibraryListPacket.Entry sel = selectedEntry(filteredEntries());
        if (sel == null) {
            lastSelectedId = "";
            renameBox.setValue("");
            renameBox.setEditable(false);
        } else {
            renameBox.setEditable(true);
            if (!sel.id().equals(lastSelectedId)) {
                lastSelectedId = sel.id();
                renameBox.setValue(sel.name());
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
    }

    public void refresh() {
        List<ShipyardLibraryListPacket.Entry> entries = filteredEntries();
        selected = Math.min(selected, Math.max(0, entries.size() - 1));
        int visible = Math.max(1, LIST_H / ROW_H);
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + visible) {
            scroll = selected - visible + 1;
        }
        lastSelectedId = "";
        syncRenameBox();
        if (projectNameBox != null && !projectNameBox.isFocused()) {
            projectNameBox.setValue(resolveDefaultProjectName());
        }
    }

    private List<ShipyardLibraryListPacket.Entry> filteredEntries() {
        List<ShipyardLibraryListPacket.Entry> all = ShipyardClient.library();
        String q = searchBox == null ? "" : searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        String myName = Minecraft.getInstance().player != null
                ? Minecraft.getInstance().player.getGameProfile().getName() : "";
        List<ShipyardLibraryListPacket.Entry> out = new ArrayList<>(all.size());
        for (ShipyardLibraryListPacket.Entry e : all) {
            if (filterMode == 1 && !e.verified()) {
                continue;
            }
            if (filterMode == 2 && !myName.isEmpty() && !myName.equalsIgnoreCase(e.ownerName())) {
                continue;
            }
            if (filterMode == 3 && !e.sample()) {
                continue;
            }
            if (!q.isEmpty()
                    && !e.name().toLowerCase(Locale.ROOT).contains(q)
                    && !e.id().toLowerCase(Locale.ROOT).contains(q)
                    && !e.tag().toLowerCase(Locale.ROOT).contains(q)
                    && !e.ownerName().toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            out.add(e);
        }
        if (sortMode == 1) {
            out.sort(java.util.Comparator.comparing(ShipyardLibraryListPacket.Entry::name, String.CASE_INSENSITIVE_ORDER));
        } else if (sortMode == 2) {
            out.sort(java.util.Comparator.comparingInt(ShipyardLibraryListPacket.Entry::blocks).reversed());
        }
        return out;
    }

    private ShipyardLibraryListPacket.Entry selectedEntry(List<ShipyardLibraryListPacket.Entry> entries) {
        if (entries.isEmpty()) {
            return null;
        }
        return entries.get(Math.min(selected, entries.size() - 1));
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mx, int my, float partialTick) {
        anim.beginFrame();
        syncRenameBox();
        List<ShipyardLibraryListPacket.Entry> entries = filteredEntries();
        ShipyardLibraryListPacket.Entry sel = selectedEntry(entries);
        ShipyardStatePacket state = ShipyardClient.state();
        ShipyardStatusPacket status = ShipyardClient.status();
        String curShipId = state == null ? "" : state.shipId();
        boolean dirty = state != null && state.dirty();
        int curBlocks = status == null ? 0 : status.blocks();

        // 外层主面板与顶栏
        g.fill(0, 0, PANEL_W, PANEL_H, BG_PANEL);
        frame(g, 0, 0, PANEL_W, PANEL_H, BORDER_STRONG);
        g.fill(1, 1, PANEL_W - 1, 30, BG_CARD);
        g.fill(1, 30, PANEL_W - 1, 31, BORDER);
        g.fill(10, 8, 13, 23, ACCENT);
        g.drawString(font, "潜艇工程与船库管理", 18, 11, TEXT, false);

        // 顶栏当前船坞工程状态胶囊
        String curLabel = curShipId.isEmpty() ? "未命名新工程" : curShipId;
        String pillText = "当前船坞: " + font.plainSubstrByWidth(curLabel, 120)
                + " · " + curBlocks + "块 · " + (dirty ? "●未保存" : "✓已同步");
        int pw = font.width(pillText) + 14;
        g.fill(134, 6, 134 + pw, 24, BG_SLOT);
        frame(g, 134, 6, pw, 18, dirty ? 0xFFE6B85C : BORDER);
        g.drawString(font, pillText, 141, 11, dirty ? 0xFFFFE08A : TEXT_MUTED, false);

        drawBtn(g, mx, my, PANEL_W - 88, 6, 78, 18, "返回编辑器 Esc", false, RED);

        // 顶部工作台横条：左半「保存当前工程」，右半「新开造船厂」
        g.fill(10, 35, PANEL_W - 10, 81, BG_CARD);
        frame(g, 10, 35, PANEL_W - 20, 46, BORDER);

        g.drawString(font, "当前潜艇名称（保存 / 另存新档）", 18, 41, TEXT_MUTED, false);
        boolean pFocus = projectNameBox != null && projectNameBox.isFocused();
        g.fill(18, 54, 174, 73, BG_SLOT);
        frame(g, 18, 54, 156, 19, pFocus ? ACCENT : BORDER_STRONG);

        drawBtn(g, mx, my, 178, 54, 72, 19, "保存当前船", true, ACCENT);
        drawBtn(g, mx, my, 254, 54, 62, 19, "另存新档", false, CYAN);

        // 分隔线
        g.fill(323, 40, 324, 76, BORDER);

        // 右半：新开造船厂（全新工程）
        g.drawString(font, "✦ 新开造船厂（清空船台开启新潜艇工程）", 332, 41, GOLD, false);
        long now = Util.getMillis();
        boolean confStarter = "starter".equals(confirmNewMode) && now < confirmNewUntil;
        boolean confBlank = "blank".equals(confirmNewMode) && now < confirmNewUntil;

        drawBtn(g, mx, my, 332, 54, 74, 19, "保存并新开", false, GREEN);
        drawBtn(g, mx, my, 410, 54, 86, 19,
                confStarter ? "⚠ 确认新开?" : "+ 新开标准船坞", confStarter, confStarter ? RED : GOLD);
        drawBtn(g, mx, my, 500, 54, 62, 19,
                confBlank ? "⚠ 确认清空" : "+ 纯空船台", confBlank, confBlank ? RED : CYAN);

        // 左下：蓝图库列表卡片
        g.fill(10, 86, 356, PANEL_H - 10, BG_CARD);
        frame(g, 10, 86, 346, PANEL_H - 96, BORDER);

        boolean sFocus = searchBox != null && searchBox.isFocused();
        g.fill(16, 92, 122, 110, BG_SLOT);
        frame(g, 16, 92, 106, 18, sFocus ? ACCENT : BORDER);
        ShipyardIcons.drawSearch(g, 19, 95, sFocus ? ACCENT : TEXT_DIM);

        String[] filters = {"全部", "✓适航", "我的", "模板"};
        int fx = 126;
        for (int i = 0; i < filters.length; i++) {
            int fw = font.width(filters[i]) + 8;
            drawChip(g, mx, my, fx, 93, fw, 16, filters[i], filterMode == i, i == 1 ? GREEN : i == 3 ? CYAN : ACCENT);
            fx += fw + 2;
        }
        String[] sorts = {"最新", "名称", "方块"};
        String sortLabel = "排序:" + sorts[sortMode % sorts.length];
        drawChip(g, mx, my, fx + 2, 93, font.width(sortLabel) + 8, 16, sortLabel, sortMode != 0, GOLD);
        int totalCount = ShipyardClient.libraryTotalCount();
        String cntTxt = totalCount > entries.size()
                ? "前 " + entries.size() + "/" + totalCount + " 艘"
                : entries.size() + " 艘";
        g.drawString(font, cntTxt, 350 - font.width(cntTxt), 97, TEXT_DIM, false);
        g.fill(14, 113, 352, 114, BORDER);

        int visible = Math.max(1, LIST_H / ROW_H);
        int maxScroll = Math.max(0, entries.size() - visible);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        if (entries.isEmpty()) {
            g.drawCenteredString(font,
                    ShipyardClient.library().isEmpty() ? "船库暂无已保存潜艇，在上方输入名称后点「保存当前船」即可归档" : "没有匹配搜索/筛选条件的潜艇蓝图",
                    183, LIST_Y + 72, TEXT_DIM);
        } else {
            enableDesignScissor(g, LIST_X, LIST_Y, LIST_X + LIST_W, LIST_Y + LIST_H);
            for (int row = 0; row < visible && scroll + row < entries.size(); row++) {
                int idx = scroll + row;
                int ry = LIST_Y + row * ROW_H;
                ShipyardLibraryListPacket.Entry entry = entries.get(idx);
                boolean isSel = idx == selected;
                boolean isCur = !curShipId.isEmpty() && curShipId.equals(entry.id());
                boolean hover = inBox(mx, my, LIST_X, ry, LIST_W - 6, ROW_H - 2)
                        && my >= LIST_Y && my < LIST_Y + LIST_H;

                g.fill(LIST_X, ry, LIST_X + LIST_W - 6, ry + ROW_H - 2,
                        isSel ? ACCENT_SOFT : hover ? BG_HOVER : BG_SLOT);
                frame(g, LIST_X, ry, LIST_W - 6, ROW_H - 2,
                        isSel ? ACCENT : isCur ? CYAN : hover ? BORDER_STRONG : BORDER);
                if (isSel) {
                    g.fill(LIST_X, ry, LIST_X + 3, ry + ROW_H - 2, ACCENT);
                }

                // 微缩潜艇侧视轮廓缩略图
                int tw = Math.max(8, Math.min(24, Math.round(entry.sizeX() * 0.7F)));
                int th = Math.max(5, Math.min(14, Math.round(entry.sizeY() * 1.1F)));
                int tx0 = LIST_X + 8;
                int ty0 = ry + (ROW_H - 2 - th) / 2;
                g.fill(tx0, ty0, tx0 + tw, ty0 + th, entry.sample() ? 0x556FD3FF : 0x444CD980);
                frame(g, tx0, ty0, tw, th, entry.verified() ? GREEN : BORDER_STRONG);

                // 第一行：适航/模板徽章 + 船名 + [当前船坞] 标签
                String badge = entry.sample() ? "模板" : entry.verified() ? "✓适航" : "草稿";
                int badgeCol = entry.sample() ? CYAN : entry.verified() ? GREEN : 0xFFE6B85C;
                int badgeW = font.width(badge) + 6;
                int bx0 = LIST_X + 36;
                g.fill(bx0, ry + 3, bx0 + badgeW, ry + 13,
                        entry.sample() ? 0x2A6FD3FF : entry.verified() ? 0x2A55D98C : 0x2AE6B85C);
                g.drawString(font, badge, bx0 + 3, ry + 4, badgeCol, false);

                int nx = bx0 + 4 + badgeW;
                String clippedName = font.plainSubstrByWidth(entry.name(), 150);
                g.drawString(font, clippedName, nx, ry + 4, isSel ? GOLD : TEXT, false);

                if (isCur) {
                    String curTag = "当前船坞";
                    int ctw = font.width(curTag) + 6;
                    int ctx = LIST_X + LIST_W - 10 - ctw;
                    g.fill(ctx, ry + 3, ctx + ctw, ry + 13, 0x336FD3FF);
                    g.drawString(font, curTag, ctx + 3, ry + 4, CYAN, false);
                }

                // 第二行：尺寸 · 方块数 · 评分 · 作者
                String scorePart = entry.lastScore() >= 0 ? " · 试航" + entry.lastScore() + "分" : "";
                String meta = entry.sizeX() + "×" + entry.sizeY() + "×" + entry.sizeZ()
                        + " · " + entry.blocks() + "块" + scorePart;
                g.drawString(font, font.plainSubstrByWidth(meta, 210), LIST_X + 36, ry + 16, TEXT_DIM, false);
                if (!entry.ownerName().isEmpty()) {
                    String owner = "@" + font.plainSubstrByWidth(entry.ownerName(), 68);
                    g.drawString(font, owner, LIST_X + LIST_W - 10 - font.width(owner), ry + 16, TEXT_MUTED, false);
                }
            }
            g.disableScissor();

            // 滚动条
            if (entries.size() > visible) {
                int sbX = LIST_X + LIST_W - 3;
                g.fill(sbX, LIST_Y, sbX + 2, LIST_Y + LIST_H, BG_SLOT);
                int thumbH = Math.max(18, LIST_H * visible / entries.size());
                int thumbY = LIST_Y + (LIST_H - thumbH) * scroll / Math.max(1, maxScroll);
                g.fill(sbX, thumbY, sbX + 2, thumbY + thumbH, ACCENT);
            }
        }
        g.drawString(font, font.plainSubstrByWidth(
                        "⚠ 免责声明：当前造船厂的船体存放与逻辑都有可能在未来发生重大改变，请妥善保存您的产物。",
                        LIST_W - 6),
                LIST_X + 2, PANEL_H - 19, 0xFFE6B85C, false);

        // 右下：选中蓝图详情与操作检视面板
        drawRightInspector(g, mx, my, sel, curShipId, dirty, now);

        // 顶层无遮挡反馈横幅
        String toast = ShipyardClient.activeToast();
        if (toast != null && !toast.isEmpty()) {
            boolean err = ShipyardClient.isToastError();
            String txt = font.plainSubstrByWidth((err ? "⚠ " : "✓ ") + toast, PANEL_W - 40);
            int tw = font.width(txt) + 18;
            int tx = (PANEL_W - tw) / 2;
            int ty = 6;
            int bd = err
                    ? ShipyardClient.lerpColor(0xFFD9534F, 0xFFF09848, ShipyardClient.trackedBreath())
                    : GREEN;
            g.fill(tx, ty, tx + tw, ty + 19, err ? 0xF6261113 : 0xF412221B);
            frame(g, tx, ty, tw, 19, bd);
            g.drawCenteredString(font, txt, PANEL_W / 2, ty + 5, err ? 0xFFFFD8D2 : 0xFFEAF7EF);
        }
    }

    private void drawRightInspector(GuiGraphics g, int mx, int my,
                                    ShipyardLibraryListPacket.Entry sel,
                                    String curShipId, boolean dirty, long now) {
        g.fill(RIGHT_X, RIGHT_Y, RIGHT_X + RIGHT_W, RIGHT_Y + RIGHT_H, BG_CARD);
        frame(g, RIGHT_X, RIGHT_Y, RIGHT_W, RIGHT_H, BORDER);
        g.fill(RIGHT_X + 8, RIGHT_Y + 7, RIGHT_X + 10, RIGHT_Y + 17, CYAN);
        g.drawString(font, "选中蓝图详情与操作", RIGHT_X + 15, RIGHT_Y + 8, TEXT, false);
        g.fill(RIGHT_X + 6, RIGHT_Y + 21, RIGHT_X + RIGHT_W - 6, RIGHT_Y + 22, BORDER);

        if (sel == null) {
            if (renameBox != null) {
                renameBox.setVisible(false);
            }
            g.drawCenteredString(font, "未选中任何潜艇蓝图", RIGHT_X + RIGHT_W / 2, RIGHT_Y + 96, TEXT_DIM);
            g.drawCenteredString(font, "可在上方直接保存或新开造船厂", RIGHT_X + RIGHT_W / 2, RIGHT_Y + 112, TEXT_DIM);
            return;
        }
        if (renameBox != null) {
            renameBox.setVisible(true);
        }

        int ix = RIGHT_X + 8;
        int iw = RIGHT_W - 16;

        // 重命名输入行
        boolean rFocus = renameBox != null && renameBox.isFocused();
        g.fill(ix, RIGHT_Y + 25, ix + iw - 44, RIGHT_Y + 43, BG_SLOT);
        frame(g, ix, RIGHT_Y + 25, iw - 44, 18, rFocus ? ACCENT : BORDER_STRONG);
        drawBtn(g, mx, my, ix + iw - 40, RIGHT_Y + 25, 40, 18, "改名", false, CYAN);

        // 规格参数卡
        int px = RIGHT_X + RIGHT_W - 58;
        int py = RIGHT_Y + 52;
        g.fill(px, py, px + 46, py + 32, BG_SLOT);
        frame(g, px, py, 46, 32, BORDER_STRONG);
        float rot = (now % 6000L) / 6000.0F * (float) (Math.PI * 2.0D);
        int bw = Math.max(10, Math.min(34, Math.round(sel.sizeX() * (0.7F + 0.3F * Math.abs((float) Math.cos(rot))))));
        int bh = Math.max(6, Math.min(20, Math.round(sel.sizeY() * 1.4F)));
        int bx = px + (46 - bw) / 2;
        int pyBox = py + (32 - bh) / 2;
        g.fill(bx, pyBox, bx + bw, pyBox + bh, sel.verified() ? 0x4455D98C : 0x446FD3FF);
        frame(g, bx, pyBox, bw, bh, sel.verified() ? GREEN : CYAN);
        int infoY = RIGHT_Y + 48;
        int infoH = 92;
        g.fill(ix, infoY, ix + iw, infoY + infoH, BG_SLOT);
        frame(g, ix, infoY, iw, infoH, BORDER);

        int ty = infoY + 6;
        g.drawString(font, "适航状态:", ix + 6, ty, TEXT_DIM, false);
        g.drawString(font, sel.verified() ? "✓ 结构连通且水密" : "! 草稿 / 未闭合",
                ix + 56, ty, sel.verified() ? GREEN : 0xFFE6B85C, false);
        ty += 14;

        g.drawString(font, "档案标识:", ix + 6, ty, TEXT_DIM, false);
        g.drawString(font, font.plainSubstrByWidth(sel.id(), iw - 62), ix + 56, ty, TEXT, false);
        ty += 14;

        g.drawString(font, "外廓尺寸:", ix + 6, ty, TEXT_DIM, false);
        g.drawString(font, sel.sizeX() + " × " + sel.sizeY() + " × " + sel.sizeZ() + " 格", ix + 56, ty, TEXT, false);
        ty += 14;

        g.drawString(font, "船体规模:", ix + 6, ty, TEXT_DIM, false);
        g.drawString(font, sel.blocks() + " 块船体与设备", ix + 56, ty, CYAN, false);
        ty += 14;

        g.drawString(font, "创建作者:", ix + 6, ty, TEXT_DIM, false);
        g.drawString(font, sel.ownerName().isEmpty() ? "本地船厂" : "@" + sel.ownerName(),
                ix + 56, ty, TEXT_MUTED, false);
        ty += 14;

        boolean isActive = !curShipId.isEmpty() && curShipId.equals(sel.id());
        g.drawString(font, isActive ? "● 当前船坞正在编辑该蓝图" : "○ 未绑定到当前船坞",
                ix + 6, ty, isActive ? GOLD : TEXT_DIM, false);

        // 底部动作按钮区
        boolean confLoad = sel.id().equals(confirmLoadId) && now < confirmLoadUntil;
        boolean confDel = sel.id().equals(confirmDeleteId) && now < confirmDeleteUntil;

        int by = RIGHT_Y + 148;
        drawBtn(g, mx, my, ix, by, iw, 21,
                confLoad ? "⚠ 确认覆盖当前未存船坞?" : "▶ 载入到当前船坞",
                true, confLoad ? RED : ACCENT);
        by += 26;

        int half = (iw - 4) / 2;
        drawBtn(g, mx, my, ix, by, half, 19, "⧉ 克隆副本", false, CYAN);
        drawBtn(g, mx, my, ix + half + 4, by, half, 19, "⇪ 导出 NBT", false, GOLD);
        by += 24;

        drawBtn(g, mx, my, ix, by, iw, 19,
                confDel ? "⚠ 再次点击确认永久删除" : "✕ 删除此潜艇蓝图",
                confDel, RED);

        g.drawString(font, font.plainSubstrByWidth("导出目录: barotrauma/shipyard-exports/", iw),
                ix + 2, RIGHT_Y + RIGHT_H - 14, TEXT_DIM, false);
    }

    private void drawBtn(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                         String label, boolean solid, int accent) {
        boolean hover = inBox(mx, my, x, y, w, h);
        int bg;
        int fg;
        int bd;
        if (solid) {
            bg = hover ? ShipyardClient.lerpColor(accent, 0xFFFFFFFF, 0.18F) : accent;
            fg = 0xFF121516;
            bd = accent;
        } else {
            bg = hover ? BG_HOVER : BG_SLOT;
            fg = hover ? accent : TEXT;
            bd = hover ? accent : BORDER_STRONG;
        }
        g.fill(x, y, x + w, y + h, bg);
        frame(g, x, y, w, h, bd);
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2, fg);
    }

    private void drawChip(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean active, int accent) {
        boolean hover = inBox(mx, my, x, y, w, h);
        float ht = anim.trackKey(ShipyardAnim.Animator.chipKey(1, x, y, label), hover, 20.0F);
        float pt = anim.trackKey(ShipyardAnim.Animator.chipKey(2, x, y, label), hover && pointerDown, 28.0F);
        ShipyardAnim.drawAnimatedChip(g, font, x, y, w, h, label, active, accent,
                BG_SLOT, BG_HOVER, ACCENT_SOFT, BORDER, BORDER_STRONG, TEXT_MUTED, ht, pt);
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        pointerDown = true;
        double mx = designX(screenX);
        double my = designY(screenY);
        if (super.mouseClicked(screenX, screenY, button)) {
            return true;
        }
        if (button != 0) {
            return false;
        }

        // 返回编辑器
        if (inBox(mx, my, PANEL_W - 88, 6, 78, 18)) {
            returnToEditor();
            return true;
        }

        // 保存当前船 / 另存新档
        if (inBox(mx, my, 178, 54, 72, 19)) {
            clearConfirms();
            ModNetwork.sendToServer(ShipyardLibraryActionPacket.save(projectNameBox.getValue()));
            return true;
        }
        if (inBox(mx, my, 254, 54, 62, 19)) {
            clearConfirms();
            ModNetwork.sendToServer(ShipyardLibraryActionPacket.saveAsNew(projectNameBox.getValue()));
            return true;
        }

        // 新开造船厂：保存并新开 / 标准起手船坞 / 纯空船台
        boolean dirty = ShipyardClient.state() != null && ShipyardClient.state().dirty();
        long now = Util.getMillis();
        if (inBox(mx, my, 332, 54, 74, 19)) {
            clearConfirms();
            ModNetwork.sendToServer(ShipyardLibraryActionPacket.newProject(
                    "save_starter", projectNameBox.getValue()));
            ShipyardClient.centerCameraOnPlot();
            returnToEditor();
            return true;
        }
        if (inBox(mx, my, 410, 54, 86, 19)) {
            if (dirty && !("starter".equals(confirmNewMode) && now < confirmNewUntil)) {
                confirmNewMode = "starter";
                confirmNewUntil = now + 4000L;
                ShipyardClient.showAlertToast("当前船坞有未保存改动，再次点击确认清空并新开标准船坞（或点左侧「保存并新开」）", true);
                return true;
            }
            clearConfirms();
            ModNetwork.sendToServer(ShipyardLibraryActionPacket.newProject("starter", ""));
            ShipyardClient.centerCameraOnPlot();
            returnToEditor();
            return true;
        }
        if (inBox(mx, my, 500, 54, 62, 19)) {
            if (dirty && !("blank".equals(confirmNewMode) && now < confirmNewUntil)) {
                confirmNewMode = "blank";
                confirmNewUntil = now + 4000L;
                ShipyardClient.showAlertToast("当前船坞有未保存改动，再次点击确认清空为纯空船台", true);
                return true;
            }
            clearConfirms();
            ModNetwork.sendToServer(ShipyardLibraryActionPacket.newProject("blank", ""));
            ShipyardClient.centerCameraOnPlot();
            returnToEditor();
            return true;
        }

        // 筛选标签切换
        String[] filters = {"全部", "✓适航", "我的", "模板"};
        int fx = 126;
        for (int i = 0; i < filters.length; i++) {
            int fw = font.width(filters[i]) + 8;
            if (inBox(mx, my, fx, 93, fw, 16)) {
                filterMode = i;
                scroll = 0;
                selected = 0;
                syncRenameBox();
                return true;
            }
            fx += fw + 2;
        }
        String[] sorts = {"最新", "名称", "方块"};
        String sortLabel = "排序:" + sorts[sortMode % sorts.length];
        if (inBox(mx, my, fx + 2, 93, font.width(sortLabel) + 8, 16)) {
            sortMode = (sortMode + 1) % sorts.length;
            scroll = 0;
            selected = 0;
            syncRenameBox();
            return true;
        }

        // 列表点击（支持双击快速载入）
        List<ShipyardLibraryListPacket.Entry> entries = filteredEntries();
        if (inBox(mx, my, LIST_X, LIST_Y, LIST_W, LIST_H)) {
            int row = (int) ((my - LIST_Y) / ROW_H);
            int idx = scroll + row;
            if (row >= 0 && idx >= 0 && idx < entries.size()) {
                selected = idx;
                confirmDeleteId = "";
                syncRenameBox();
                if (idx == lastClickIndex && now - lastClickTime < 360L) {
                    triggerLoadSelected(entries.get(idx), dirty, now);
                }
                lastClickIndex = idx;
                lastClickTime = now;
            }
            return true;
        }

        // 右侧面板动作按钮
        ShipyardLibraryListPacket.Entry sel = selectedEntry(entries);
        if (sel != null) {
            int ix = RIGHT_X + 8;
            int iw = RIGHT_W - 16;
            if (inBox(mx, my, ix + iw - 40, RIGHT_Y + 25, 40, 18)) {
                clearConfirms();
                ModNetwork.sendToServer(ShipyardLibraryActionPacket.rename(sel.id(), renameBox.getValue()));
                return true;
            }
            int by = RIGHT_Y + 148;
            if (inBox(mx, my, ix, by, iw, 21)) {
                triggerLoadSelected(sel, dirty, now);
                return true;
            }
            by += 26;
            int half = (iw - 4) / 2;
            if (inBox(mx, my, ix, by, half, 19)) {
                clearConfirms();
                ModNetwork.sendToServer(ShipyardLibraryActionPacket.duplicate(sel.id(), ""));
                return true;
            }
            if (inBox(mx, my, ix + half + 4, by, half, 19)) {
                clearConfirms();
                ModNetwork.sendToServer(ShipyardLibraryActionPacket.export(sel.id()));
                return true;
            }
            by += 24;
            if (inBox(mx, my, ix, by, iw, 19)) {
                if (sel.id().equals(confirmDeleteId) && now < confirmDeleteUntil) {
                    clearConfirms();
                    ModNetwork.sendToServer(ShipyardLibraryActionPacket.delete(sel.id()));
                } else {
                    confirmDeleteId = sel.id();
                    confirmDeleteUntil = now + 4000L;
                }
                return true;
            }
        }
        return false;
    }

    private void triggerLoadSelected(ShipyardLibraryListPacket.Entry sel, boolean dirty, long now) {
        if (dirty && !(sel.id().equals(confirmLoadId) && now < confirmLoadUntil)) {
            confirmLoadId = sel.id();
            confirmLoadUntil = now + 4000L;
            confirmDeleteId = "";
            lastClickTime = 0L;
            return;
        }
        clearConfirms();
        ModNetwork.sendToServer(ShipyardLibraryActionPacket.load(sel.id()));
        ShipyardClient.centerCameraOnPlot();
        returnToEditor();
    }

    private void clearConfirms() {
        confirmDeleteId = "";
        confirmLoadId = "";
        confirmNewMode = "";
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        int visible = Math.max(1, LIST_H / ROW_H);
        int maxScroll = Math.max(0, filteredEntries().size() - visible);
        scroll = (int) Math.max(0, Math.min(maxScroll, scroll - Math.signum(delta)));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean editingText = (projectNameBox != null && projectNameBox.isFocused())
                || (searchBox != null && searchBox.isFocused())
                || (renameBox != null && renameBox.isFocused());
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (editingText) {
                if (projectNameBox != null) projectNameBox.setFocused(false);
                if (searchBox != null) searchBox.setFocused(false);
                if (renameBox != null) renameBox.setFocused(false);
                return true;
            }
            returnToEditor();
            return true;
        }
        if (!editingText && keyCode == GLFW.GLFW_KEY_TAB) {
            returnToEditor();
            return true;
        }
        if (renameBox != null && renameBox.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            ShipyardLibraryListPacket.Entry sel = selectedEntry(filteredEntries());
            if (sel != null) {
                ModNetwork.sendToServer(ShipyardLibraryActionPacket.rename(sel.id(), renameBox.getValue()));
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double screenX, double screenY, int button) {
        pointerDown = false;
        return super.mouseReleased(screenX, screenY, button);
    }

    private void returnToEditor() {
        ShipyardClient.returnToEditor();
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
