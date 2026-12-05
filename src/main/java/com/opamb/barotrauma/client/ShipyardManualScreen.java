package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.gui.ScaledScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 造船厂v2.1 交互式图文工程说明书（继承 ScaledScreen）：
 * 内置界面布局、造船流程、脚手架标尺、连线镜像与第一人称轮盘示意图，并支持快捷键实时修改。
 */
public final class ShipyardManualScreen extends ScaledScreen {

    private static final int PANEL_W = 540;
    private static final int PANEL_H = 330;

    private static final int BG_PANEL = 0xF20E1315;
    private static final int BG_CARD = 0xEA151D20;
    private static final int BG_SLOT = 0xE21D2629;
    private static final int BG_HOVER = 0xEE263337;
    private static final int BORDER = 0xFF2E3E40;
    private static final int BORDER_STRONG = 0xFF53696B;
    private static final int TEXT = 0xFFEAEFE9;
    private static final int TEXT_MUTED = 0xFFACB8B2;
    private static final int TEXT_DIM = 0xFF7D8B85;
    private static final int ACCENT = 0xFFF08A2C;
    private static final int ACCENT_SOFT = 0x42F08A2C;
    private static final int CYAN = 0xFF6FD3FF;
    private static final int GOLD = 0xFFFFD24C;
    private static final int GREEN = 0xFF55D98C;
    private static final int RED = 0xFFE06A5A;

    private enum Tab {
        QUICKSTART("30秒上手"),
        TOOLS("3D工具演练"),
        FIRST_PERSON("第一人称工程"),
        KEYBINDS("快捷键设置");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final Screen parent;
    private final ShipyardAnim.Animator anim = new ShipyardAnim.Animator();
    private boolean pointerDown;
    private Tab tab = Tab.QUICKSTART;
    private int scroll;
    private int lastContentH;
    private int selectedDemo;
    private int demoListScroll;
    private ShipyardKeybinds.Action rebinding;

    public ShipyardManualScreen(Screen parent) {
        super(Component.literal("造船厂v2.1 工程说明书"), PANEL_W, PANEL_H);
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mx, int my, float partialTick) {
        anim.beginFrame();
        g.fill(0, 0, PANEL_W, PANEL_H, BG_PANEL);
        frame(g, 0, 0, PANEL_W, PANEL_H, BORDER_STRONG);

        // 顶栏
        g.fill(1, 1, PANEL_W - 1, 30, BG_CARD);
        g.fill(1, 30, PANEL_W - 1, 31, BORDER);
        ShipyardIcons.drawBook(g, 10, 9, ACCENT, CYAN);
        g.drawString(font, "造船厂", 26, 11, TEXT, false);
        g.drawString(font, "v2.1", 26 + font.width("造船厂"), 11, CYAN, false);
        g.drawString(font, "说明书", 28 + font.width("造船厂v2.1"), 11, TEXT_MUTED, false);

        int tx = 136;
        for (Tab t : Tab.values()) {
            int tw = font.width(t.label) + 12;
            boolean active = tab == t;
            drawChip(g, mx, my, tx, 6, tw, 18, t.label, active, t == Tab.KEYBINDS ? GOLD : ACCENT);
            tx += tw + 4;
        }
        drawChip(g, mx, my, PANEL_W - 120, 6, 60, 18, "重看引导", false, CYAN);
        drawChip(g, mx, my, PANEL_W - 56, 6, 48, 18, "返回 Esc", false, RED);

        int bodyX = 12;
        int bodyY = 38;
        int bodyW = PANEL_W - 24;
        int bodyH = PANEL_H - 50;
        g.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, BG_CARD);
        frame(g, bodyX, bodyY, bodyW, bodyH, BORDER);

        if (tab == Tab.KEYBINDS) {
            drawKeybindsTab(g, mx, my, bodyX, bodyY, bodyW, bodyH);
        } else if (tab == Tab.TOOLS) {
            drawInteractiveToolsTab(g, mx, my, bodyX, bodyY, bodyW, bodyH);
        } else {
            drawIllustratedTab(g, bodyX, bodyY, bodyW, bodyH);
        }
    }

    private void drawIllustratedTab(GuiGraphics g, int x, int y, int w, int h) {
        int viewH = h - 8;
        int maxScroll = Math.max(0, lastContentH - viewH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        int scrollPx = Math.round(anim.slide("manualScroll", scroll, 24.0F));

        int clipTop = y + 2;
        int clipBot = y + h - 2;
        enableDesignScissor(g, x + 2, clipTop, x + w - 8, clipBot);
        int startY = y + 8 - scrollPx;
        int cy = switch (tab) {
            case QUICKSTART -> renderQuickstartTab(g, x + 12, startY, w - 28, clipTop, clipBot);
            default -> renderFirstPersonTab(g, x + 12, startY, w - 28, clipTop, clipBot);
        };
        lastContentH = Math.max(viewH, cy - startY + 8);
        g.disableScissor();

        if (maxScroll > 0) {
            int sbX = x + w - 6;
            int sbH = h - 10;
            g.fill(sbX, y + 5, sbX + 3, y + 5 + sbH, BG_SLOT);
            int thumbH = Math.max(14, Math.round(sbH * (viewH / (float) Math.max(viewH, lastContentH))));
            float ratio = Math.min(1.0F, scrollPx / (float) maxScroll);
            int thumbY = y + 5 + Math.round((sbH - thumbH) * ratio);
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, ACCENT);
        }
    }

    /* ----------------------------------------------------------- Tab 1: 30秒上手 */

    private int renderQuickstartTab(GuiGraphics g, int x, int y, int w, int clipTop, int clipBot) {
        y = drawSectionTitle(g, x, y, "一、一眼看懂编辑器布局（真实微缩界面 + 3D 潜艇）");
        if (y + 128 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderEditorOverviewDemo(g, font, x, y, w, 128);
        }
        y += 136;

        y = drawSectionTitle(g, x, y, "二、造船 3 步闭环：从空船台到下水试航");
        if (y + 68 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderThreeStepFlowDemo(g, font, x, y, w);
        }
        y += 76;

        y = drawSectionTitle(g, x, y, "三、不知道缺什么方块？点一下校验项自动帮你找");
        if (y + 44 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderTrackerDemo(g, font, x, y, w);
        }
        y += 52;

        y = drawSectionTitle(g, x, y, "四、舱室着色与漏水口怎么看？（按 "
                + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_COMPARTMENTS) + " / "
                + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_DIAGNOSTICS) + " 开关）");
        if (y + 68 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderCompartment3dDemo(g, font, x, y, w);
        }
        y += 76;

        y = drawSectionTitle(g, x, y, "五、设置与视角操作速记");
        y = drawBullet(g, x, y, w, "左键拖 = 平移视口 · 中键拖/右下角XYZ轴球 = 旋转 · 滚轮 = 缩放 · WASD/空格/Shift = 移动焦点。");
        y = drawBullet(g, x, y, w, "顶栏「⚙设置」可切换：3 套主题配色、试航屏幕转场（气闸/声呐/黑场/关闭）、3D 视图动画开关（默认关闭保证流畅）。");
        y = drawBullet(g, x, y, w, "顶栏「船只管理」可保存蓝图、改名、克隆副本或新建空船台/标准起手船坞；按 "
                + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_HIDE_UI) + " 隐藏四周 HUD 纯享视口。");
        return y;
    }

    private int renderFirstPersonTab(GuiGraphics g, int x, int y, int w, int clipTop, int clipBot) {
        y = drawSectionTitle(g, x, y, "一、Tab 键随时切换「上帝编辑器 ↔ 第一人称工程模式」");
        if (y + 84 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderFpWheelAndHotbarDemo(g, font, x, y, w);
        }
        y += 92;

        y = drawSectionTitle(g, x, y, "二、双套快捷栏与 E 键方块库");
        y = drawBullet(g, x, y, w, "数字键 1-9 / 滚轮切槽；轻按 Alt 在第 1/2 套 9 格快捷栏间平滑切换，Alt+滚轮轮换当前槽方块。");
        y = drawBullet(g, x, y, w, "按 E 打开造船厂工程方块库：左键抓起方块放入或交换槽位，Shift+左键一键装入快捷栏，支持「◎满足条件」高亮。");
        y += 6;

        y = drawSectionTitle(g, x, y, "三、第一人称专属建造工具（长按 G 轮盘切换 · 实时 3D 演示）");
        int half = (w - 8) / 2;
        if (y + 108 >= clipTop && y <= clipBot) {
            ShipyardManualDemo.renderViewport(g, font, ShipyardManualDemo.TOOLS.get(14), x, y, half, 108);
            ShipyardManualDemo.renderViewport(g, font, ShipyardManualDemo.TOOLS.get(15), x + half + 8, y, half, 108);
        }
        y += 116;
        y = drawBullet(g, x, y, w, "延展法杖（Z）：指向墙/甲板共面高亮，右键一键整片外扩；Ctrl+滚轮调最大格数（4～64 格）。");
        y = drawBullet(g, x, y, w, "材质替换刷（Y）：按 1×1～9×9 刷子一键替换同类船壳（Ctrl+滚轮调半径）；常规模式 Ctrl+滚轮调射程（6～32 格）。");
        y = drawBullet(g, x, y, w, "Shift+右键放行原版开关门/爬梯/控制台交互；按 "
                + ShipyardKeybinds.label(ShipyardKeybinds.Action.FOCUS_ISSUE) + " 瞬移到下一个漏水或未连通处亲手修补。");
        return y;
    }

    /* ----------------------------------------------------------- 排版小助手 */

    private int drawSectionTitle(GuiGraphics g, int x, int y, String title) {
        g.fill(x, y + 1, x + 3, y + 11, ACCENT);
        g.drawString(font, title, x + 8, y + 2, GOLD, false);
        return y + 17;
    }

    private int drawBullet(GuiGraphics g, int x, int y, int w, String text) {
        var lines = font.split(Component.literal("• " + text), w - 8);
        for (var line : lines) {
            g.drawString(font, line, x + 6, y, TEXT_MUTED, false);
            y += 11;
        }
        return y + 2;
    }

    /* ----------------------------------------------------------- Tab 4: 快捷键设置 */

    private void drawInteractiveToolsTab(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        int listW = 132;
        int listX = x + 8;
        int listY = y + 8;
        int listH = h - 16;
        g.fill(listX, listY, listX + listW, listY + listH, BG_SLOT);
        frame(g, listX, listY, listW, listH, BORDER);

        int rowH = 18;
        int totalListH = ShipyardManualDemo.TOOLS.size() * rowH;
        int maxListScroll = Math.max(0, totalListH - (listH - 6));
        demoListScroll = Math.max(0, Math.min(demoListScroll, maxListScroll));
        int listScrollPx = Math.round(anim.slide("demoListScroll", demoListScroll, 24.0F));

        enableDesignScissor(g, listX + 2, listY + 2, listX + listW - 6, listY + listH - 2);
        for (int i = 0; i < ShipyardManualDemo.TOOLS.size(); i++) {
            ShipyardManualDemo.DemoTool item = ShipyardManualDemo.TOOLS.get(i);
            int ry = listY + 4 + i * rowH - listScrollPx;
            if (ry + rowH < listY || ry > listY + listH) {
                continue;
            }
            boolean sel = i == selectedDemo;
            boolean hover = inBox(mx, my, listX + 3, ry, listW - 10, rowH - 2)
                    && my >= listY + 2 && my < listY + listH - 2;
            float ht = anim.trackKey(ShipyardAnim.Animator.chipKey(4, i, 0, item.id()), hover, 20.0F);
            int bg = sel ? ACCENT_SOFT : ShipyardAnim.lerpColor(BG_CARD, BG_HOVER, ht);
            int bd = sel ? item.accent() : ShipyardAnim.lerpColor(BORDER, BORDER_STRONG, ht);
            g.fill(listX + 3, ry, listX + listW - 7, ry + rowH - 2, bg);
            frame(g, listX + 3, ry, listW - 10, rowH - 2, bd);
            if (sel) {
                g.fill(listX + 3, ry + 2, listX + 5, ry + rowH - 4, item.accent());
            }
            String label = font.plainSubstrByWidth(item.name(), listW - 36);
            g.drawString(font, label, listX + 8, ry + 4, sel ? item.accent() : TEXT, false);
            if (!item.hotkey().isEmpty()) {
                g.drawString(font, item.hotkey(),
                        listX + listW - 10 - font.width(item.hotkey()), ry + 4,
                        sel ? GOLD : TEXT_DIM, false);
            }
        }
        g.disableScissor();

        if (maxListScroll > 0) {
            int sbX = listX + listW - 4;
            int sbH = listH - 6;
            g.fill(sbX, listY + 3, sbX + 2, listY + 3 + sbH, BG_CARD);
            int thumbH = Math.max(12, Math.round(sbH * ((listH - 6) / (float) totalListH)));
            int thumbY = listY + 3 + Math.round((sbH - thumbH) * (listScrollPx / (float) maxListScroll));
            g.fill(sbX, thumbY, sbX + 2, thumbY + thumbH, ACCENT);
        }

        // 右侧：真 3D 演示视口 + 具体示例步骤
        ShipyardManualDemo.DemoTool active = ShipyardManualDemo.TOOLS.get(
                Math.max(0, Math.min(selectedDemo, ShipyardManualDemo.TOOLS.size() - 1)));
        int rx = listX + listW + 8;
        int rw = x + w - 8 - rx;
        int viewH = 128;
        ShipyardManualDemo.renderViewport(g, font, active, rx, listY, rw, viewH);

        int descY = listY + viewH + 6;
        int descH = listY + listH - descY;
        g.fill(rx, descY, rx + rw, descY + descH, BG_SLOT);
        frame(g, rx, descY, rw, descH, BORDER_STRONG);

        int ty = descY + 7;
        g.drawString(font, active.summary(), rx + 8, ty, GOLD, false);
        ty += 14;
        for (String step : active.steps()) {
            var lines = font.split(Component.literal(step), rw - 16);
            for (var line : lines) {
                if (ty + 11 > descY + descH - 18) {
                    break;
                }
                g.drawString(font, line, rx + 8, ty, TEXT_MUTED, false);
                ty += 11;
            }
            ty += 2;
        }
        g.drawString(font, font.plainSubstrByWidth(active.tip(), rw - 16),
                rx + 8, descY + descH - 14, CYAN, false);
    }

    private void drawKeybindsTab(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        g.drawString(font, "单击右侧按键框后按下任意键即可实时生效（自动保存到本地配置）",
                x + 12, y + 10, TEXT_MUTED, false);
        drawChip(g, mx, my, x + w - 76, y + 6, 64, 16, "恢复默认", false, RED);
        g.fill(x + 8, y + 26, x + w - 8, y + 27, BORDER);

        ShipyardKeybinds.Action[] actions = ShipyardKeybinds.Action.values();
        int cols = 2;
        int rows = (actions.length + 1) / 2;
        int rowH = 22;
        int listTop = y + 32;
        int listH = h - 38;
        int maxScroll = Math.max(0, rows * rowH - listH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        lastContentH = rows * rowH + 38;

        int colW = (w - 30) / cols;
        boolean pulse = ((System.currentTimeMillis() / 320L) & 1L) == 0L;

        enableDesignScissor(g, x + 4, listTop, x + w - 4, y + h - 4);
        for (int i = 0; i < actions.length; i++) {
            ShipyardKeybinds.Action act = actions[i];
            int col = i % cols;
            int row = i / cols;
            int rx = x + 10 + col * (colW + 10);
            int ry = listTop + row * rowH - scroll;
            if (ry + rowH < listTop || ry > y + h) {
                continue;
            }
            g.fill(rx, ry, rx + colW, ry + 19, BG_SLOT);
            frame(g, rx, ry, colW, 19, BORDER);
            g.drawString(font, act.group, rx + 5, ry + 6, CYAN, false);
            g.drawString(font, font.plainSubstrByWidth(act.title, colW - 88), rx + 28, ry + 6, TEXT, false);

            int bx = rx + colW - 56;
            boolean waiting = rebinding == act;
            String keyTxt = waiting ? "按键…" : ShipyardKeybinds.label(act);
            boolean hover = inBox(mx, my, bx, ry + 2, 52, 15) && my >= listTop && my < y + h - 4;
            int bg = waiting ? (pulse ? 0x55FFD24C : 0x386FD3FF) : hover ? BG_HOVER : BG_CARD;
            int bd = waiting ? GOLD : hover ? ACCENT : BORDER_STRONG;
            g.fill(bx, ry + 2, bx + 52, ry + 17, bg);
            frame(g, bx, ry + 2, 52, 15, bd);
            g.drawCenteredString(font, keyTxt, bx + 26, ry + 6, waiting ? GOLD : TEXT);
        }
        g.disableScissor();
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        pointerDown = true;
        if (button != 0) {
            return super.mouseClicked(screenX, screenY, button);
        }
        double mx = designX(screenX);
        double my = designY(screenY);

        if (inBox(mx, my, PANEL_W - 120, 6, 60, 18)) {
            ShipyardClient.resetOnboarding();
            onClose();
            return true;
        }
        if (inBox(mx, my, PANEL_W - 56, 6, 48, 18)) {
            rebinding = null;
            onClose();
            return true;
        }
        int tx = 136;
        for (Tab t : Tab.values()) {
            int tw = font.width(t.label) + 12;
            if (inBox(mx, my, tx, 6, tw, 18)) {
                tab = t;
                scroll = 0;
                lastContentH = 0;
                anim.snap("manualScroll", 0.0F);
                rebinding = null;
                return true;
            }
            tx += tw + 4;
        }

        if (tab == Tab.TOOLS) {
            int listX = 20;
            int listY = 46;
            int listW = 132;
            int listH = PANEL_H - 66;
            int rowH = 18;
            if (mx >= listX + 2 && mx < listX + listW - 6 && my >= listY + 2 && my < listY + listH - 2) {
                int listScrollPx = Math.round(anim.slide("demoListScroll", demoListScroll, 24.0F));
                int idx = (int) ((my - (listY + 4) + listScrollPx) / rowH);
                if (idx >= 0 && idx < ShipyardManualDemo.TOOLS.size()) {
                    selectedDemo = idx;
                    return true;
                }
            }
        }
        if (tab == Tab.KEYBINDS) {
            int x = 12;
            int y = 38;
            int w = PANEL_W - 24;
            int h = PANEL_H - 50;
            if (inBox(mx, my, x + w - 76, y + 6, 64, 16)) {
                ShipyardKeybinds.resetAll();
                rebinding = null;
                ShipyardClient.showToast("造船厂快捷键已恢复默认");
                return true;
            }
            int listTop = y + 32;
            if (my >= listTop && my < y + h - 4) {
                ShipyardKeybinds.Action[] actions = ShipyardKeybinds.Action.values();
                int colW = (w - 30) / 2;
                int rowH = 22;
                for (int i = 0; i < actions.length; i++) {
                    int col = i % 2;
                    int row = i / 2;
                    int rx = x + 10 + col * (colW + 10);
                    int ry = listTop + row * rowH - scroll;
                    int bx = rx + colW - 56;
                    if (inBox(mx, my, bx, ry + 2, 52, 15)) {
                        rebinding = rebinding == actions[i] ? null : actions[i];
                        return true;
                    }
                }
            }
            rebinding = null;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        if (tab == Tab.TOOLS) {
            int listH = PANEL_H - 66;
            int maxListScroll = Math.max(0, ShipyardManualDemo.TOOLS.size() * 18 - (listH - 6));
            demoListScroll = Math.max(0, Math.min(maxListScroll, demoListScroll - (int) (Math.signum(delta) * 20)));
            return true;
        }
        int maxScroll = Math.max(0, lastContentH - (PANEL_H - 58));
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) (Math.signum(delta) * 26)));
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (rebinding != null) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                rebinding = null;
                return true;
            }
            // 避免把纯修饰键绑定成主键
            if (keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT
                    || keyCode == GLFW.GLFW_KEY_LEFT_CONTROL || keyCode == GLFW.GLFW_KEY_RIGHT_CONTROL
                    || keyCode == GLFW.GLFW_KEY_LEFT_ALT || keyCode == GLFW.GLFW_KEY_RIGHT_ALT) {
                return true;
            }
            if (ShipyardKeybinds.isReservedKey(keyCode)) {
                ShipyardClient.showToast("按键 " + ShipyardKeybinds.keyName(keyCode) + " 为系统保留键，无法绑定");
                return true;
            }
            ShipyardKeybinds.rebind(rebinding, keyCode);
            ShipyardClient.showToast("已绑定「" + rebinding.title + "」→ " + ShipyardKeybinds.keyName(keyCode));
            rebinding = null;
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseReleased(double screenX, double screenY, int button) {
        pointerDown = false;
        return super.mouseReleased(screenX, screenY, button);
    }

    private void drawChip(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean active, int accent) {
        boolean hover = inBox(mx, my, x, y, w, h);
        float ht = anim.trackKey(ShipyardAnim.Animator.chipKey(1, x, y, label), hover, 20.0F);
        float pt = anim.trackKey(ShipyardAnim.Animator.chipKey(2, x, y, label), hover && pointerDown, 28.0F);
        ShipyardAnim.drawAnimatedChip(g, font, x, y, w, h, label, active, accent,
                BG_SLOT, BG_HOVER, ACCENT_SOFT, BORDER, BORDER_STRONG, TEXT_MUTED, ht, pt);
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
