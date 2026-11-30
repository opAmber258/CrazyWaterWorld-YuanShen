package com.opamb.barotrauma.client;

import com.opamb.barotrauma.client.gui.ScaledScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 造船厂交互式工程说明书（继承 ScaledScreen）：
 * 详解全部功能与校验逻辑、建模工具与技巧、第一人称工程模式，并支持快捷键实时修改与落盘保存。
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

    private enum Tab {
        OVERVIEW("概览与逻辑"),
        TOOLS("工具与技巧"),
        FIRST_PERSON("第一人称工程"),
        KEYBINDS("快捷键设置");

        final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private final Screen parent;
    private Tab tab = Tab.OVERVIEW;
    private int scroll;
    private ShipyardKeybinds.Action rebinding;

    public ShipyardManualScreen(Screen parent) {
        super(Component.literal("造船厂工程说明书"), PANEL_W, PANEL_H);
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
        g.fill(0, 0, PANEL_W, PANEL_H, BG_PANEL);
        frame(g, 0, 0, PANEL_W, PANEL_H, BORDER_STRONG);

        // 顶栏
        g.fill(1, 1, PANEL_W - 1, 30, BG_CARD);
        g.fill(1, 30, PANEL_W - 1, 31, BORDER);
        ShipyardIcons.drawBook(g, 10, 9, ACCENT, CYAN);
        g.drawString(font, "造船厂工程说明书", 26, 11, TEXT, false);

        int tx = 136;
        for (Tab t : Tab.values()) {
            int tw = font.width(t.label) + 14;
            boolean active = tab == t;
            drawChip(g, mx, my, tx, 6, tw, 18, t.label, active, t == Tab.KEYBINDS ? GOLD : ACCENT);
            tx += tw + 4;
        }
        drawChip(g, mx, my, PANEL_W - 56, 6, 48, 18, "返回 Esc", false, 0xFFE06A5A);

        int bodyX = 12;
        int bodyY = 38;
        int bodyW = PANEL_W - 24;
        int bodyH = PANEL_H - 50;
        g.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, BG_CARD);
        frame(g, bodyX, bodyY, bodyW, bodyH, BORDER);

        if (tab == Tab.KEYBINDS) {
            drawKeybindsTab(g, mx, my, bodyX, bodyY, bodyW, bodyH);
        } else {
            drawArticleTab(g, bodyX, bodyY, bodyW, bodyH);
        }
    }

    private void drawArticleTab(GuiGraphics g, int x, int y, int w, int h) {
        String[][] sections = switch (tab) {
            case OVERVIEW -> new String[][]{
                    {"1. 造船厂隔离与服务端权威",
                            "• 造船厂是独立虚空维度，你的地块与其他玩家/主世界完全隔离，编辑操作全部由服务端权威校验并记录撤销栈。",
                            "• 点击顶栏「试航」会把当前潜艇装配到独立试航水体做 VS2 物理试航；试航中按 Tab 或点「返航」立刻安全回到船坞。",
                            "• 点击顶栏「船库」可保存蓝图、改名、切换工程或载入已保存的潜艇模板。"},
                    {"2. 潜艇 11 项适航校验与条件跟踪",
                            "• 右侧属性栏与「校验」页实时检测：船核心/导航终端、全艇结构连通性、水密性（连海空腔）、反应堆与燃料、引擎、排水/小泵、压载泵、制氧机与通风口、门/舱口、供电与驾驶终端。",
                            "• 【实用技巧】单击任意红色/黄色未满足条件，会用脉冲框圈住跟踪，并在底部方块库动态生成金色「◎满足条件」专属页，只展示能解决该条件的方块；放完满足后自动解除跟踪。"},
                    {"3. 舱室识别与压载配平逻辑",
                            "• 用船壳与可关闭舱门/舱口围出封闭空间后，系统自动识别为封闭舱室；包含压载泵的舱室自动归为「压载舱（蓝色）」，其余为「干燥舱（绿色）」。",
                            "• 开启「舱室着色（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_COMPARTMENTS) + "）」可在 3D 视口直接看到半透明 3D 舱室体块；建议压载舱体积占全艇内部空间的 10%～25%。"},
                    {"4. 自定义显示与视口操作",
                            "• 顶栏「⚙设置」集中收纳主题配色（墨绿/雾幕/深铁）、面板透明度、1×1 单方块网格显眼度与范围、船体标尺、电线和各类分析叠加层。",
                            "• 左键按住拖动 = 1:1 平移视口；中键拖动或拖右下角 XYZ 轴球 = 轨道旋转（Shift+中键也可平移）；单击轴尖吸附正交视图；滚轮缩放；WASD/空格/Shift 自由漫游焦点。"}
            };
            case TOOLS -> new String[][]{
                    {"1. 六向旋转与最高层贴面箭头",
                            "• 放置方块时虚影表面会附带最高层（永不被遮挡）3D 朝向小箭头，清晰指示东/南/西/北/上/下六个朝向。",
                            "• 按 " + ShipyardKeybinds.label(ShipyardKeybinds.Action.ROTATE_HORIZ) + " 进行水平四向旋转；按 " + ShipyardKeybinds.label(ShipyardKeybinds.Action.ROTATE_VERT) + " 立即切换朝上/朝下交替；再按 " + ShipyardKeybinds.label(ShipyardKeybinds.Action.ROTATE_HORIZ) + " 回到水平四向。"},
                    {"2. 14 种建模与装配工具",
                            "• 单块（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_SINGLE) + "）：右键放、左键拆、中键吸取；Alt+右键连续涂抹；Shift+左键快速拉框填充。",
                            "• 几何体：实心填充（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_FILL) + "）、空心方壳（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_HOLLOW) + "）、流线椭球艇壳（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_ELLIPSOID) + "）、四壁舱壁、三维斜直线（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_LINE) + "）。",
                            "• 批量修改：区域替换（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_REPLACE) + "，先点源方块再拖拽替换同类）、框选删除（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_ERASE) + "）。",
                            "• 装配复用：框选复制（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_COPY) + "）、Ctrl+X 剪切、Ctrl+V 三维粘贴（支持旋转/左右前后镜像/方向键微调/Enter 落地）；「组件」页内置 4 种现成潜艇舱室预设。"},
                    {"3. 设备连线与对称镜像",
                            "• 设备连线（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_WIRE) + "）：右键先后点击配电箱与用电器（或炮台控制台与炮塔）即可绑定，再次点击同一对设备解绑，3D 视口实时显示金色供电线与青色炮塔线。",
                            "• 对称镜像（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.MIRROR) + "）：沿 X 或 Z 中轴线实时镜像放置、填充、拆除与粘贴，左右舷船壳与设备一步成型。"},
                    {"4. 工作层与 Y 轴水平剖面",
                            "• 按 " + ShipyardKeybinds.label(ShipyardKeybinds.Action.PLANE_DOWN) + " / " + ShipyardKeybinds.label(ShipyardKeybinds.Action.PLANE_UP) + " 升降工作层 Y；开启 Y 剖面（" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_SLICE) + "）隐藏上方甲板，方便直接装修下层舱室。"}
            };
            default -> new String[][]{
                    {"1. 第一人称沉浸式工程模式（Tab 切换）",
                            "• 在上帝视角按 Tab 直接传送到当前焦点（悬空时自动开启船厂自由飞行悬停）；在第一人称按 Tab 切回上帝视角，轨道焦点自动同步到你当前站立位置。",
                            "• 两者共享选中方块、朝向、镜像轴、条件跟踪、3D 叠加层与服务端撤销历史栈（Ctrl+Z / Ctrl+Y 跨视角连续撤销）。"},
                    {"2. 双套 9 格工程快捷栏（Alt 切换）与 E 键背包",
                            "• 船厂第一人称自动隐藏原版血条/饥饿条/物品栏，底部由两套 9 格工程快捷栏接管：数字键 1-9 或滚轮切槽，轻按 Alt 在第 1/2 套间平滑切换，Alt+滚轮轮换当前槽方块；左下角常驻当前工具专属图标。",
                            "• 按 E 打开「造船厂工程方块库」：像原版我的世界一样左键抓起方块再点快捷栏放入或互换，Shift+左键速装，右侧支持搜索、「◎满足条件」专属页与双套快捷栏切换。"},
                    {"3. 长按 G 圆形工具轮盘与建筑工具",
                            "• 长按 G 呼出 8 扇区圆形工具轮盘，拖动鼠标到目标扇区松手即刻切换，滚轮可同步调节当前工具参数。",
                            "• 延展法杖（Z）：仿建筑法杖，指向方块面实时高亮同类共面区域，右键一键外扩整片甲板或墙面；Ctrl+滚轮调节延展上限（4～64 格）。",
                            "• 材质替换刷（Y）：仿替换法杖，以点击面为平面按 1×1～9×9 刷子一键替换同类船壳材质（Ctrl+滚轮调半径）。",
                            "• 两点拉线与拉框（L 直线 / B 填充 / N 空心舱室 / X 框选拆除）：右键定起点、移动准星看 3D 预览、再次右键一键成型，左键取消起点。",
                            "• 实用辅助：Ctrl+滚轮在常规模式可调工程射程（6～32 格）；工具箱内可开关「凌空放置」（指向虚空在眼前 5 格直接起手放块）、一键自动配电、清脚手架与 Shift+M 吸取镜像中心。"},
                    {"4. 第一人称舱内实操技巧",
                            "• 方块朝向完全遵循原版玩家视角与点击面逻辑（无手动方向切换与箭头遮挡），右键放置、左键拆除、中键吸取方块入槽。",
                            "• Shift + 右键放行原版交互，可直接在舱内开关舱门/舱口、试爬梯子与检视控制台视野。",
                            "• 按 " + ShipyardKeybinds.label(ShipyardKeybinds.Action.FOCUS_ISSUE) + " 一键瞬移到下一个漏水口或未连通方块前亲手修补；Shift+" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_FILL) + " 或工具箱可切换「纯漫游」。"}
            };
        };

        int totalH = 12;
        for (String[] sec : sections) {
            totalH += 18 + (sec.length - 1) * 24 + 10;
        }
        int maxScroll = Math.max(0, totalH - (h - 12));
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        enableDesignScissor(g, x + 2, y + 2, x + w - 2, y + h - 2);
        int cy = y + 10 - scroll;
        int ix = x + 12;
        int iw = w - 24;
        for (String[] sec : sections) {
            g.fill(ix, cy + 1, ix + 3, cy + 11, ACCENT);
            g.drawString(font, sec[0], ix + 8, cy + 2, GOLD, false);
            cy += 17;
            for (int i = 1; i < sec.length; i++) {
                var lines = font.split(Component.literal(sec[i]), iw - 8);
                for (var line : lines) {
                    g.drawString(font, line, ix + 6, cy, TEXT_MUTED, false);
                    cy += 11;
                }
                cy += 3;
            }
            cy += 7;
        }
        g.disableScissor();
    }

    private void drawKeybindsTab(GuiGraphics g, int mx, int my, int x, int y, int w, int h) {
        g.drawString(font, "单击右侧按键框后按下任意键即可实时生效（自动保存到本地配置）",
                x + 12, y + 10, TEXT_MUTED, false);
        drawChip(g, mx, my, x + w - 76, y + 6, 64, 16, "恢复默认", false, 0xFFE06A5A);
        g.fill(x + 8, y + 26, x + w - 8, y + 27, BORDER);

        ShipyardKeybinds.Action[] actions = ShipyardKeybinds.Action.values();
        int cols = 2;
        int rows = (actions.length + 1) / 2;
        int rowH = 22;
        int listTop = y + 32;
        int listH = h - 38;
        int maxScroll = Math.max(0, rows * rowH - listH);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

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
        if (button != 0) {
            return super.mouseClicked(screenX, screenY, button);
        }
        double mx = designX(screenX);
        double my = designY(screenY);

        if (inBox(mx, my, PANEL_W - 56, 6, 48, 18)) {
            rebinding = null;
            onClose();
            return true;
        }
        int tx = 136;
        for (Tab t : Tab.values()) {
            int tw = font.width(t.label) + 14;
            if (inBox(mx, my, tx, 6, tw, 18)) {
                tab = t;
                scroll = 0;
                rebinding = null;
                return true;
            }
            tx += tw + 4;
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
        scroll = Math.max(0, scroll - (int) (Math.signum(delta) * 26));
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
