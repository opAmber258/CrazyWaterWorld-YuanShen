package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardEditPacket;
import com.opamb.barotrauma.network.ShipyardFillPacket;
import com.opamb.barotrauma.network.ShipyardPastePacket;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import com.opamb.barotrauma.network.ShipyardTestPacket;
import com.opamb.barotrauma.network.ShipyardWirePacket;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import com.opamb.barotrauma.world.shipyard.ShipyardValidator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 造船厂三维建模编辑器界面（960×540 模块化贴边悬浮 HUD）：
 * 顶部单排精简栏 + 左侧图标工具条 + 右侧可折/可调宽属性与校验卡 + 底部可折方块/预设坞 + 底部细状态条。
 * 四周不压黑边，让 3D 船坞视口完整透出。
 */
public final class ShipyardEditorScreen extends ScaledScreen {

    private static final int PANEL_W = 740;
    private static final int PANEL_H = 416;
    private static final int TOP_H = 26;
    private static final int STATUS_H = 16;
    private static final int RAIL_W = 36;
    private static final int DOCK_H = 98;
    private static final int DOCK_MINI_H = 24;
    private static final int RESIZER_W = 5;
    private static final int TOOL_W = 30;
    private static final int TOOL_H = 22;
    private static final int CELL = 21;
    private static final int HOTBAR_SLOTS = 8;
    private static final int GIZMO_LEN = 18;

    private enum WorkspaceTab {
        BUILD("建造"),
        COMPONENTS("组件"),
        DIAGNOSTICS("校验"),
        SETTINGS("设置");

        final String label;

        WorkspaceTab(String label) {
            this.label = label;
        }
    }

    private record Theme(
            String name,
            int swatch,
            int bgGlass,
            int bgCard,
            int bgSlot,
            int bgHover,
            int border,
            int borderStrong,
            int text,
            int textMuted,
            int textDim,
            int accent,
            int accentSoft,
            int cyan
    ) {
    }

    private static final Theme[] THEMES = {
            new Theme("墨绿", 0xFF1F3830,
                    0xD80E1314, 0xE2151B1C, 0xE01C2324, 0xE8242E2F,
                    0xFF2B3838, 0xFF4D5E5F, 0xFFEAEFE9, 0xFFACB8B2, 0xFF7D8B85,
                    0xFFF08A2C, 0x40F08A2C, 0xFF6FD3FF),
            new Theme("雾幕", 0xFF26384B,
                    0xD80F141D, 0xE2161E2B, 0xE01E2838, 0xE827354A,
                    0xFF2E3D52, 0xFF526882, 0xFFE8EFF7, 0xFFA8B7C9, 0xFF7B8B9E,
                    0xFFF08A2C, 0x40F08A2C, 0xFF6FD3FF),
            new Theme("深铁", 0xFF343438,
                    0xD8121215, 0xE21A1A1E, 0xE0232328, 0xE82D2D34,
                    0xFF383840, 0xFF5A5A64, 0xFFECECEE, 0xFFB2B2BA, 0xFF82828C,
                    0xFFF08A2C, 0x40F08A2C, 0xFF6FD3FF)
    };

    private record ToolItem(ShipyardClient.ToolMode mode, String label, String hotkey,
                            String hint, boolean assemblyGroup, int color) {
    }

    private static final List<ToolItem> TOOLS = List.of(
            new ToolItem(ShipyardClient.ToolMode.SINGLE, "单块放置", "V", "右键放置 · Alt+右键连绘 · Shift+左键填充", false, 0xFFF08A2C),
            new ToolItem(ShipyardClient.ToolMode.BOX_FILL, "实心填充", "B", "右键拖拽填充实心长方体", false, 0xFFF08A2C),
            new ToolItem(ShipyardClient.ToolMode.BOX_HOLLOW, "空心方壳", "N", "右键拖拽生成空心船壳箱体", false, 0xFFF08A2C),
            new ToolItem(ShipyardClient.ToolMode.ELLIPSOID, "椭球艇壳", "O", "右键拖拽生成流线抗压艇壳", false, 0xFF4CD9A0),
            new ToolItem(ShipyardClient.ToolMode.BOX_WALLS, "四壁舱壁", "", "右键拖拽生成无顶底四面舱壁", false, 0xFFF08A2C),
            new ToolItem(ShipyardClient.ToolMode.LINE, "三维直线", "L", "右键拖拽拉出斜向三维直线", false, 0xFFF08A2C),
            new ToolItem(ShipyardClient.ToolMode.REPLACE, "区域替换", "Y", "右键目标方块拖拽替换同类", false, 0xFF4CD9A0),
            new ToolItem(ShipyardClient.ToolMode.BOX_ERASE, "框选删除", "X", "左键拖拽批量清除选区方块", false, 0xFFE06A5A),
            new ToolItem(ShipyardClient.ToolMode.COPY_SELECT, "框选复制", "C", "左键拖拽复制选区到三维剪贴板", true, 0xFF9585FF),
            new ToolItem(ShipyardClient.ToolMode.CUT_SELECT, "框选剪切", "^X", "左键拖拽剪切选区到三维剪贴板", true, 0xFF9585FF),
            new ToolItem(ShipyardClient.ToolMode.PASTE, "三维粘贴", "^V", "右键落地 · R旋转 · 方向键微调 · Enter确认", true, 0xFF9585FF),
            new ToolItem(ShipyardClient.ToolMode.WIRE, "设备连线", "J", "右键两次绑定/解绑配电箱或炮台", true, 0xFF6FD3FF),
            new ToolItem(ShipyardClient.ToolMode.EYEDROPPER, "取色吸管", "0", "左键吸取视口方块材质与朝向", true, 0xFF6FD3FF),
            new ToolItem(ShipyardClient.ToolMode.SCAFFOLD, "临时脚手架", "", "平面右键按住向上拖 · 侧面按住水平拖", true, 0xFFFFD24C)
    );

    private EditBox search;
    private ShipyardPalette.Category category = ShipyardPalette.Category.ALL;
    private int selected;
    private int paletteScroll;
    private int currentPalScrollPx;
    private int railScroll;
    private int inspectorScroll;
    private int clipPresetScroll;
    private int componentsScroll;
    private final List<ShipyardPalette.Entry> quickBar = new ArrayList<>();

    private WorkspaceTab workspaceTab = WorkspaceTab.BUILD;
    private int themeIndex;
    private int opacityMode = 1; // 0=通透 1=标准 2=实色
    private boolean helpModalOpen;
    private boolean inspectorOpen = true;
    private boolean dockOpen = true;
    private boolean expandAllChecks;
    /** null=自动（有剪贴板时显示剪贴板），FALSE=强制显示舱室预设，TRUE=强制显示剪贴板。 */
    private Boolean dockShowClipboard;
    private boolean dockShowLog;
    private int buildLogScroll;
    private boolean trackedTabActive;
    private boolean panelsHidden;
    private boolean cutPending;

    private int rightW = 196;
    private float dockSplitRatio = 0.66F;
    private boolean draggingRightResizer;
    private boolean draggingDockResizer;

    private boolean cameraDrag;
    private boolean leftPressed;
    private boolean leftDragged;
    private boolean middlePressed;
    private boolean middleDragged;
    private boolean leftStartedInWorld;
    private boolean middleStartedInWorld;
    private int pressX;
    private int pressY;
    private int middlePressX;
    private int middlePressY;

    private int gizmoAxis = -1;
    private boolean gizmoDragged;
    private int dragMouseButton = -1;
    private boolean dragPaintActive;
    private boolean dragPaintStartedBatch;
    private BlockPos lastPaintedPos;
    private int lastScreenX;
    private int lastScreenY;

    private final ShipyardAnim.Animator anim = new ShipyardAnim.Animator();
    private boolean pointerDown;
    private boolean prevHelpModalOpen;
    private long helpOpenedMs;
    private String lastToastMsg;
    private long toastAppearMs;
    private WorkspaceTab prevWorkspaceTab = WorkspaceTab.BUILD;
    private long tabSwitchMs;
    private int tabSwitchDir = 1;

    public ShipyardEditorScreen() {
        super(Component.translatable("shipyard.editor.title"), PANEL_W, PANEL_H);
        this.themeIndex = ShipyardSettings.themeIndex();
        this.opacityMode = ShipyardSettings.opacityMode();
        this.dockOpen = ShipyardSettings.dockOpen();
        this.inspectorOpen = ShipyardSettings.inspectorOpen();
    }

    private Theme theme() {
        return THEMES[Math.floorMod(themeIndex, THEMES.length)];
    }

    private int glassBg() {
        int rgb = theme().bgGlass & 0x00FFFFFF;
        int alpha = switch (opacityMode) {
            case 0 -> 0xA8;
            case 2 -> 0xF8;
            default -> 0xD8;
        };
        return (alpha << 24) | rgb;
    }

    private int edgeLeft() {
        return uiScale > 0.0F ? (int) Math.floor(-panelX / uiScale) : 0;
    }

    private int edgeRight() {
        return uiScale > 0.0F ? (int) Math.ceil((width - panelX) / uiScale) : PANEL_W;
    }

    private int edgeTop() {
        return uiScale > 0.0F ? (int) Math.floor(-panelY / uiScale) : 0;
    }

    private int edgeBottom() {
        return uiScale > 0.0F ? (int) Math.ceil((height - panelY) / uiScale) : PANEL_H;
    }

    private int screenDesignW() {
        return Math.max(PANEL_W, edgeRight() - edgeLeft());
    }

    private int topY() {
        return edgeTop();
    }

    private int contentTop() {
        return edgeTop() + TOP_H + 3;
    }

    private int statusY() {
        return edgeBottom() - STATUS_H;
    }

    private int contentBottom() {
        return statusY() - 3;
    }

    private int railX() {
        return edgeLeft();
    }

    private int rightPanelX() {
        return inspectorOpen ? edgeRight() - rightW : edgeRight();
    }

    private int dockLeft() {
        return railX() + RAIL_W + 4;
    }

    private int dockRight() {
        return inspectorOpen ? rightPanelX() - 4 : edgeRight() - 4;
    }

    private int dockW() {
        return Math.max(240, dockRight() - dockLeft());
    }

    private int dockHeight() {
        return dockOpen ? DOCK_H : DOCK_MINI_H;
    }

    private int dockY() {
        return contentBottom() - dockHeight();
    }

    private int dockPaletteW() {
        int total = dockW() - RESIZER_W;
        return Math.max(190, Math.min(total - 116, Math.round(total * dockSplitRatio)));
    }

    private int dockClipX() {
        return dockLeft() + dockPaletteW() + RESIZER_W;
    }

    private int dockClipW() {
        return Math.max(110, dockRight() - dockClipX());
    }

    private int dockSelectedW(int palW) {
        return Math.min(104, Math.max(78, palW / 3 - 6));
    }

    private int dockGridTop(int y0) {
        return y0 + 39;
    }

    private int dockGridBottom(int y1) {
        return y1 - 14;
    }

    private int dockGridCols(int palW) {
        return Math.max(4, (palW - 14) / CELL);
    }

    private int gizmoX() {
        return (panelsHidden ? edgeRight() - 4 : dockRight()) - 22;
    }

    private int gizmoY() {
        return (panelsHidden ? contentBottom() : dockY() - 4) - 22;
    }

    private boolean showClipboardInDock() {
        return dockShowClipboard != null ? dockShowClipboard : ShipyardClient.hasClipboard();
    }

    private boolean showLogInDock() {
        return ShipyardSettings.showBuildLog() && dockShowLog;
    }

    @Override
    protected void init() {
        super.init();
        search = new EditBox(font, dockLeft() + 120, dockY() + 6, 120, 12,
                Component.translatable("shipyard.editor.search"));
        search.setHint(Component.translatable("shipyard.editor.search"));
        search.setBordered(false);
        search.setMaxLength(40);
        search.setResponder(text -> {
            paletteScroll = 0;
            selectFirst();
        });
        addRenderableWidget(search);
        selectFirst();
        initQuickBar();
        if (ShipyardClient.selectedEntry() != null) {
            selectPaletteEntry(ShipyardClient.selectedEntry());
        }
        syncSearchLayout();
        ModNetwork.sendToServer(ShipyardEditPacket.setUndoLimit(ShipyardSettings.undoLimit()));
        ModNetwork.sendToServer(ShipyardEditPacket.setBuildLog(ShipyardSettings.showBuildLog()));
    }

    private void initQuickBar() {
        if (!quickBar.isEmpty()) {
            return;
        }
        List<ShipyardPalette.Entry> all = ShipyardPalette.entries();
        for (int i = 0; i < Math.min(HOTBAR_SLOTS, all.size()); i++) {
            quickBar.add(all.get(i));
        }
    }

    private void pushQuickBar(ShipyardPalette.Entry entry) {
        if (entry == null) {
            return;
        }
        quickBar.removeIf(e -> e.state().getBlock() == entry.state().getBlock());
        quickBar.add(0, entry);
        while (quickBar.size() > HOTBAR_SLOTS) {
            quickBar.remove(quickBar.size() - 1);
        }
    }

    private void selectFirst() {
        List<ShipyardPalette.Entry> entries = filtered();
        selected = entries.isEmpty() ? 0 : Math.min(selected, entries.size() - 1);
    }

    private void syncSearchLayout() {
        if (search == null) {
            return;
        }
        boolean show = !panelsHidden && workspaceTab == WorkspaceTab.BUILD && dockOpen && !helpModalOpen;
        int palW = dockPaletteW();
        int selW = dockSelectedW(palW);
        int boxX = dockLeft() + selW + 10;
        int boxW = Math.max(64, palW - selW - 36);
        search.setX(boxX + 15);
        search.setY(dockY() + 7);
        search.setWidth(Math.max(40, boxW - 18));
        if (!show) {
            search.setFocused(false);
        }
        search.setVisible(show);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics graphics) {
        // 保持 3D 视口全屏通透，不绘制外圈压暗或黑边。
    }

    @Override
    protected void renderDesign(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        anim.beginFrame();
        if (helpModalOpen && !prevHelpModalOpen) {
            helpOpenedMs = anim.now();
        }
        prevHelpModalOpen = helpModalOpen;
        if (workspaceTab != prevWorkspaceTab) {
            tabSwitchDir = workspaceTab.ordinal() >= prevWorkspaceTab.ordinal() ? 1 : -1;
            tabSwitchMs = anim.now();
            prevWorkspaceTab = workspaceTab;
        }

        if (trackedTabActive && ShipyardClient.trackedRequirementId() == null) {
            trackedTabActive = false;
            paletteScroll = 0;
            selectFirst();
        }
        syncSearchLayout();
        List<ShipyardPalette.Entry> entries = filtered();
        ShipyardPalette.Entry activeEntry = activeEntry(entries);

        boolean overUi = overUiScreen(lastScreenX, lastScreenY);
        ShipyardClient.setPointerOverUi(overUi);
        if (!overUi && workspaceTab == WorkspaceTab.BUILD && !helpModalOpen) {
            ShipyardClient.updateTarget(lastScreenX, lastScreenY, width, height);
        } else if (!ShipyardClient.dragActive()) {
            ShipyardClient.clearTarget();
        }

        if (!overUi && workspaceTab == WorkspaceTab.BUILD && !helpModalOpen
                && ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD) {
            ShipyardClient.setGhostState(net.minecraft.world.level.block.Blocks.YELLOW_STAINED_GLASS.defaultBlockState());
        } else if (activeEntry != null && !overUi && workspaceTab == WorkspaceTab.BUILD && !helpModalOpen
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.BOX_ERASE
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.REPLACE
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.COPY_SELECT
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.CUT_SELECT
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.PASTE
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.WIRE
                && ShipyardClient.toolMode() != ShipyardClient.ToolMode.EYEDROPPER) {
            ShipyardClient.setGhostState(ShipyardClient.applyPlacementRotation(activeEntry.state()));
        } else {
            ShipyardClient.setGhostState(null);
        }

        if (workspaceTab != WorkspaceTab.BUILD || panelsHidden || !dockOpen) {
            ShipyardClient.setHoveredLogEntry(null);
        }
        float hudAlpha = anim.track("hudVisible", !panelsHidden, 16.0F);
        if (hudAlpha > 0.02F) {
            if (hudAlpha < 0.999F) {
                RenderSystem.enableBlend();
                ShipyardAnim.setShaderAlpha(hudAlpha);
            }
            drawTopBar(graphics, mouseX, mouseY);
            if (workspaceTab == WorkspaceTab.BUILD) {
                drawLeftRail(graphics, mouseX, mouseY);
                if (inspectorOpen) {
                    drawRightInspector(graphics, mouseX, mouseY, activeEntry);
                }
                drawBottomDock(graphics, mouseX, mouseY, entries, activeEntry);
                if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
                    drawFloatingPasteBar(graphics, mouseX, mouseY);
                } else if (ShipyardClient.trackedRequirement() != null) {
                    drawTrackedRequirementBanner(graphics, mouseX, mouseY, ShipyardClient.trackedRequirement());
                } else if (ShipyardClient.showCompartments()) {
                    ShipyardStatusPacket st = ShipyardClient.status();
                    if (st != null && st.compartments() == 0) {
                        drawCompartmentEmptyHint(graphics);
                    }
                }
                if (!panelsHidden) {
                    drawGizmo(graphics, mouseX, mouseY);
                }
                drawCursorDragRuler(graphics, mouseX, mouseY);
            } else {
                float tabT = ShipyardAnim.easeOutCubic((anim.now() - tabSwitchMs) / 130.0F);
                float slideX = (1.0F - tabT) * 10.0F * tabSwitchDir;
                graphics.pose().pushPose();
                graphics.pose().translate(slideX, 0.0F, 0.0F);
                if (tabT < 0.999F) {
                    RenderSystem.enableBlend();
                    ShipyardAnim.setShaderAlpha(hudAlpha * tabT);
                }
                if (workspaceTab == WorkspaceTab.COMPONENTS) {
                    drawComponentsWorkspace(graphics, mouseX, mouseY);
                } else if (workspaceTab == WorkspaceTab.DIAGNOSTICS) {
                    drawDiagnosticsWorkspace(graphics, mouseX, mouseY);
                } else {
                    drawSettingsWorkspace(graphics, mouseX, mouseY);
                }
                graphics.pose().popPose();
            }
            if (hudAlpha < 0.999F || workspaceTab != WorkspaceTab.BUILD) {
                ShipyardAnim.resetShaderColor();
            }
        }
        if (panelsHidden) {
            drawGizmo(graphics, mouseX, mouseY);
        }

        drawStatusBar(graphics);
        drawEditorToastBanner(graphics);
        if (ShipyardClient.showOnboarding()) {
            drawOnboardingCard(graphics, mouseX, mouseY);
        }

        if (helpModalOpen) {
            drawHelpModal(graphics, mouseX, mouseY);
        }
    }

    private void drawOnboardingCard(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int ox = edgeLeft() + 10;
        int oy = contentBottom() - 78;
        int ow = 202;
        int oh = 70;
        g.fill(ox, oy, ox + ow, oy + oh, 0xE810181C);
        frame(g, ox, oy, ow, oh, t.cyan);
        g.drawString(font, "新手 3 步建造引导", ox + 8, oy + 6, t.cyan, false);
        drawChip(g, mx, my, ox + 150, oy + 4, 46, 14, "跳过", false, t.textMuted);
        ShipyardStatusPacket st = ShipyardClient.status();
        boolean s1 = st != null && st.sizeX() >= 5 && st.sizeY() >= 3 && st.sizeZ() >= 5;
        boolean s2 = st != null && st.engineCount() > 0 && st.powerGenKw() > 0;
        boolean s3 = ShipyardClient.inTest() || (st != null && st.connected() && st.sealed());
        g.drawString(font, (s1 ? "✓ " : "1. ") + "围出 ≥5×3×5 船壳", ox + 8, oy + 22, s1 ? 0xFF7BE38B : t.text, false);
        g.drawString(font, (s2 ? "✓ " : "2. ") + "放置核心 / 反应堆 / 引擎", ox + 8, oy + 36, s2 ? 0xFF7BE38B : t.text, false);
        g.drawString(font, (s3 ? "✓ " : "3. ") + "密封后点击右上角「试航」", ox + 8, oy + 50, s3 ? 0xFF7BE38B : t.text, false);
    }

    private void drawEditorToastBanner(GuiGraphics g) {
        String toast = ShipyardClient.activeToast();
        if (toast == null || toast.isEmpty()) {
            lastToastMsg = null;
            return;
        }
        if (!toast.equals(lastToastMsg)) {
            lastToastMsg = toast;
            toastAppearMs = anim.now();
        }
        float enterT = ShipyardAnim.easeOutCubic((anim.now() - toastAppearMs) / 140.0F);
        boolean err = ShipyardClient.isToastError();
        String display = (err ? "⚠ " : "● ") + toast;
        int maxW = Math.max(180, dockW() - 20);
        String clipped = font.plainSubstrByWidth(display, maxW - 20);
        int bw = font.width(clipped) + 20;
        int bh = 20;
        int bx = workspaceTab == WorkspaceTab.BUILD && !panelsHidden
                ? dockLeft() + (dockW() - bw) / 2
                : edgeLeft() + (screenDesignW() - bw) / 2;
        ShipyardStatusPacket st = ShipyardClient.status();
        boolean compartmentHint = ShipyardClient.showCompartments() && st != null && st.compartments() == 0;
        boolean topBarOccupied = workspaceTab == WorkspaceTab.BUILD && !panelsHidden
                && ((ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard())
                || ShipyardClient.trackedRequirement() != null
                || compartmentHint);
        int baseY = contentTop() + (topBarOccupied ? 29 : 6);
        int by = baseY - Math.round((1.0F - enterT) * 8.0F);

        int bg = ShipyardAnim.withAlpha(err ? 0xF4261113 : 0xF010191D, enterT);
        int border = ShipyardAnim.withAlpha(err
                ? ShipyardClient.lerpColor(0xFFD9534F, 0xFFF09848, ShipyardClient.trackedBreath())
                : theme().cyan, enterT);
        int textCol = ShipyardAnim.withAlpha(err ? 0xFFFFD8D2 : 0xFFEAF7FF, enterT);
        g.fill(bx, by, bx + bw, by + bh, bg);
        frame(g, bx, by, bw, bh, border);
        if (err) {
            g.fill(bx, by, bx + 3, by + bh, border);
        }
        g.drawCenteredString(font, clipped, bx + bw / 2, by + 6, textCol);
    }

    private int topTabStartX() {
        return edgeLeft() + 15 + font.width("造船厂v2.1");
    }

    private int topTabWidth(WorkspaceTab tab) {
        boolean hasIcon = tab == WorkspaceTab.BUILD
                || tab == WorkspaceTab.COMPONENTS
                || tab == WorkspaceTab.SETTINGS;
        return font.width(tab.label) + (hasIcon ? 20 : 12);
    }

    private int topManageWidth() {
        return 64;
    }

    private int topRoamWidth() {
        return 64;
    }

    private void drawTopBar(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int x0 = edgeLeft();
        int y0 = topY();
        int w = screenDesignW();
        g.fill(x0, y0, x0 + w, y0 + TOP_H, glassBg());
        g.fill(x0, y0 + TOP_H - 1, x0 + w, y0 + TOP_H, t.border);

        g.fill(x0 + 4, y0 + 5, x0 + 7, y0 + TOP_H - 5, t.accent);
        g.drawString(font, "造船厂", x0 + 10, y0 + 9, t.text, false);
        g.drawString(font, "v2.1", x0 + 10 + font.width("造船厂"), y0 + 9, t.cyan, false);

        int x = topTabStartX();
        int activeTabX = x;
        int activeTabW = 32;
        for (WorkspaceTab tab : WorkspaceTab.values()) {
            int tw = topTabWidth(tab);
            boolean active = workspaceTab == tab;
            if (active) {
                activeTabX = x;
                activeTabW = tw;
            }
            boolean hover = inBox(mx, my, x, y0 + 3, tw, 19);
            float ht = anim.track("tab:" + tab.name(), hover, 18.0F);
            int bg = active ? t.accent : ShipyardAnim.lerpColor(t.bgSlot, t.bgHover, ht);
            int bd = active ? t.accent : ShipyardAnim.lerpColor(t.border, t.borderStrong, ht);
            int fg = active ? 0xFF111314 : ShipyardAnim.lerpColor(t.textMuted, t.text, ht);
            int iconDim = active ? 0xFF282C2E : ShipyardAnim.lerpColor(t.textDim, t.accent, ht);
            g.fill(x, y0 + 3, x + tw, y0 + 22, bg);
            frame(g, x, y0 + 3, tw, 19, bd);
            if (tab == WorkspaceTab.BUILD) {
                ShipyardIcons.drawBuild(g, x + 4, y0 + 7, fg, iconDim);
                g.drawString(font, tab.label, x + 17, y0 + 9, fg, false);
            } else if (tab == WorkspaceTab.COMPONENTS) {
                ShipyardIcons.drawComponents(g, x + 4, y0 + 7, fg, iconDim);
                g.drawString(font, tab.label, x + 17, y0 + 9, fg, false);
            } else if (tab == WorkspaceTab.SETTINGS) {
                ShipyardIcons.drawGear(g, x + 4, y0 + 7, fg);
                g.drawString(font, tab.label, x + 17, y0 + 9, fg, false);
            } else {
                g.drawCenteredString(font, tab.label, x + tw / 2, y0 + 9, fg);
            }
            x += tw + 3;
        }
        // 顶部工作区 Tab 底部平滑滑行指示条
        int indX = Math.round(anim.slide("topTabIndX", activeTabX, 22.0F));
        int indW = Math.round(anim.slide("topTabIndW", activeTabW, 22.0F));
        g.fill(indX + 2, y0 + TOP_H - 2, indX + indW - 2, y0 + TOP_H, t.accent);

        int manageW = topManageWidth();
        boolean manTabHover = inBox(mx, my, x, y0 + 3, manageW, 19);
        float mht = anim.track("topManage", manTabHover, 18.0F);
        int manBg = ShipyardAnim.lerpColor(t.bgSlot, t.bgHover, mht);
        int manBd = ShipyardAnim.lerpColor(t.border, t.cyan, mht);
        int manFg = ShipyardAnim.lerpColor(t.textMuted, t.cyan, mht);
        g.fill(x, y0 + 3, x + manageW, y0 + 22, manBg);
        frame(g, x, y0 + 3, manageW, 19, manBd);
        ShipyardIcons.drawShipManage(g, x + 4, y0 + 7, manFg, t.accent);
        g.drawString(font, "船只管理", x + 18, y0 + 9, manFg, false);
        x += manageW + 3;

        // 漫游按钮：加长、特殊极光青绿配色 + 淡淡且收敛的渐变流光特效
        int roamW = topRoamWidth();
        boolean roamHover = inBox(mx, my, x, y0 + 3, roamW, 19);
        float rht = anim.track("topRoam", roamHover, 16.0F);
        int roamTop = ShipyardAnim.lerpColor(0xFF103846, 0xFF164D5E, rht);
        int roamBot = ShipyardAnim.lerpColor(0xFF164F5E, 0xFF1E6A7D, rht);
        int roamBd = ShipyardAnim.lerpColor(0xFF34C8AD, 0xFF5CEAD0, rht);
        int roamFg = ShipyardAnim.lerpColor(0xFFD8FFF6, 0xFFF2FFFC, rht);
        g.fillGradient(x, y0 + 3, x + roamW, y0 + 22, roamTop, roamBot);
        double pulse = (Math.sin(System.currentTimeMillis() / 1100.0D) + 1.0D) * 0.5D;
        int sweepW = 24;
        int sweepX = x + 1 + (int) Math.round(pulse * Math.max(1, roamW - sweepW - 2));
        int sweepAlpha = roamHover ? 0x26 : 0x16;
        g.fillGradient(sweepX, y0 + 4, sweepX + sweepW, y0 + 21,
                (sweepAlpha << 24) | 0x6FFFE8, (0x06 << 24) | 0x38D9C0);
        frame(g, x, y0 + 3, roamW, 19, roamBd);
        g.fill(x + 1, y0 + 4, x + 3, y0 + 21, roamBd);
        ShipyardIcons.drawRoam(g, x + 12, y0 + 7, roamFg, roamBd);
        g.drawString(font, "交互", x + 28, y0 + 9, roamFg, false);

        int vx = x + roamW + 6;
        if (workspaceTab == WorkspaceTab.BUILD) {
            drawChip(g, mx, my, vx, y0 + 4, 20, 17, "透",
                    ShipyardClient.viewMode() == ShipyardClient.ViewMode.PERSPECTIVE, t.accent);
            drawChip(g, mx, my, vx + 22, y0 + 4, 18, 17, "前",
                    ShipyardClient.viewMode() == ShipyardClient.ViewMode.FRONT
                            || ShipyardClient.viewMode() == ShipyardClient.ViewMode.BACK, t.accent);
            drawChip(g, mx, my, vx + 42, y0 + 4, 18, 17, "侧",
                    ShipyardClient.viewMode() == ShipyardClient.ViewMode.SIDE
                            || ShipyardClient.viewMode() == ShipyardClient.ViewMode.LEFT, t.accent);
            drawChip(g, mx, my, vx + 62, y0 + 4, 18, 17, "顶",
                    ShipyardClient.viewMode() == ShipyardClient.ViewMode.TOP
                            || ShipyardClient.viewMode() == ShipyardClient.ViewMode.BOTTOM, t.accent);
            drawChip(g, mx, my, vx + 82, y0 + 4, 18, 17, "重", false, t.accent);
            drawChip(g, mx, my, vx + 102, y0 + 4, 18, 17, "全", false, t.cyan);
            // 显眼的「清脚手架」一键清除按钮
            boolean clrHover = inBox(mx, my, vx + 124, y0 + 4, 52, 17);
            g.fill(vx + 124, y0 + 4, vx + 176, y0 + 21, clrHover ? 0x55FFD24C : 0x30FFD24C);
            frame(g, vx + 124, y0 + 4, 52, 17, 0xFFFFD24C);
            g.drawCenteredString(font, "清脚手架", vx + 150, y0 + 9, 0xFFFFE57A);
        }

        ShipyardStatePacket state = ShipyardClient.state();
        boolean dirty = state != null && state.dirty();
        g.drawString(font, dirty ? "●未存" : "✓已存", vx + 182, y0 + 9,
                dirty ? 0xFFE6B85C : 0xFF7BE38B, false);

        int rx = x0 + w - 4;
        int ctaW = 56;
        rx -= ctaW;
        boolean ctaHover = inBox(mx, my, rx, y0 + 3, ctaW, 19);
        int ctaBg = ShipyardClient.inTest()
                ? (ctaHover ? 0xFF39A0CC : 0xFF2882A8)
                : (ctaHover ? 0xFFFFA048 : t.accent);
        g.fill(rx, y0 + 3, rx + ctaW, y0 + 22, ctaBg);
        ShipyardIcons.drawPlay(g, rx + 4, y0 + 7, 0xFF121414);
        g.drawString(font, ShipyardClient.inTest() ? "返航" : "试航", rx + 18, y0 + 9, 0xFF121414, false);

        rx -= 53;
        boolean manHover = inBox(mx, my, rx, y0 + 4, 50, 17);
        g.fill(rx, y0 + 4, rx + 50, y0 + 21, manHover ? t.bgHover : t.bgSlot);
        frame(g, rx, y0 + 4, 50, 17, manHover ? t.cyan : t.border);
        ShipyardIcons.drawBook(g, rx + 3, y0 + 7, manHover ? t.cyan : t.text, t.accent);
        g.drawString(font, "说明书", rx + 17, y0 + 9, manHover ? t.cyan : t.textMuted, false);

        if (!inspectorOpen && workspaceTab == WorkspaceTab.BUILD) {
            rx -= 38;
            drawChip(g, mx, my, rx, y0 + 4, 35, 17, "属性", false, t.accent);
        }

        rx -= 23;
        boolean redoHover = inBox(mx, my, rx, y0 + 4, 19, 17);
        g.fill(rx, y0 + 4, rx + 19, y0 + 21, redoHover ? t.bgHover : t.bgSlot);
        frame(g, rx, y0 + 4, 19, 17, redoHover ? t.accent : t.border);
        ShipyardIcons.drawRedo(g, rx + 3, y0 + 7, redoHover ? t.accent : t.text);

        rx -= 21;
        boolean undoHover = inBox(mx, my, rx, y0 + 4, 19, 17);
        g.fill(rx, y0 + 4, rx + 19, y0 + 21, undoHover ? t.bgHover : t.bgSlot);
        frame(g, rx, y0 + 4, 19, 17, undoHover ? t.accent : t.border);
        ShipyardIcons.drawUndo(g, rx + 3, y0 + 7, undoHover ? t.accent : t.text);
    }

    private void drawLeftRail(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int x0 = railX();
        int y0 = contentTop();
        int y1 = contentBottom();
        g.fill(x0, y0, x0 + RAIL_W, y1, glassBg());
        frame(g, x0, y0, RAIL_W, y1 - y0, t.border);

        int viewH = y1 - y0 - 8;
        int totalH = calcRailTotalHeight();
        int maxScroll = Math.max(0, totalH - viewH);
        railScroll = Math.max(0, Math.min(railScroll, maxScroll));

        enableDesignScissor(g, x0 + 1, y0 + 2, x0 + RAIL_W - 1, y1 - 2);
        int y = y0 + 6 - railScroll;
        int activeRailY = -1;
        int activeRailCol = t.accent;
        g.drawCenteredString(font, "绘制", x0 + RAIL_W / 2, y, t.textDim);
        y += 12;
        for (ToolItem item : TOOLS) {
            if (item.assemblyGroup) {
                continue;
            }
            if (ShipyardClient.toolMode() == item.mode) {
                activeRailY = y;
                activeRailCol = item.color;
            }
            drawToolRailButton(g, mx, my, x0, y, item);
            y += TOOL_H + 3;
        }
        g.fill(x0 + 6, y + 2, x0 + RAIL_W - 6, y + 3, t.borderStrong);
        y += 7;
        g.drawCenteredString(font, "装配", x0 + RAIL_W / 2, y, t.textDim);
        y += 12;
        for (ToolItem item : TOOLS) {
            if (!item.assemblyGroup) {
                continue;
            }
            if (ShipyardClient.toolMode() == item.mode) {
                activeRailY = y;
                activeRailCol = item.color;
            }
            drawToolRailButton(g, mx, my, x0, y, item);
            y += TOOL_H + 3;
        }
        if (activeRailY >= 0) {
            int indX = x0 + (RAIL_W - TOOL_W) / 2;
            int indY = Math.round(anim.slide("railIndY", activeRailY, 24.0F));
            g.fill(indX, indY + 3, indX + 2, indY + TOOL_H - 3, activeRailCol);
        }
        g.disableScissor();
    }

    private int calcRailTotalHeight() {
        return 12 + 7 + 12 + TOOLS.size() * (TOOL_H + 3) + 10;
    }

    private void drawToolRailButton(GuiGraphics g, int mx, int my, int x0, int y, ToolItem item) {
        Theme t = theme();
        int x = x0 + (RAIL_W - TOOL_W) / 2;
        boolean active = ShipyardClient.toolMode() == item.mode;
        boolean hover = inBox(mx, my, x, y, TOOL_W, TOOL_H)
                && my >= contentTop() + 2 && my < contentBottom() - 2;
        float ht = anim.track("tool:" + item.mode.name(), hover, 18.0F);
        float at = anim.track("toolAct:" + item.mode.name(), active, 18.0F);
        int baseBg = ShipyardAnim.lerpColor(t.bgSlot, t.bgHover, ht);
        int fill = ShipyardAnim.lerpColor(baseBg, t.accentSoft, at);
        int idleBd = ShipyardAnim.lerpColor(t.border, t.borderStrong, ht);
        int bd = ShipyardAnim.lerpColor(idleBd, item.color, at);
        g.fill(x, y, x + TOOL_W, y + TOOL_H, fill);
        frame(g, x, y, TOOL_W, TOOL_H, bd);
        int iconCol = ShipyardAnim.lerpColor(t.text, item.color, Math.max(at, ht * 0.45F));
        int iconDim = ShipyardAnim.lerpColor(t.textMuted, item.color, at);
        int hoverNudge = (!active && ht > 0.4F) ? 1 : 0;
        int iconX = (item.hotkey.isEmpty() ? x + (TOOL_W - 12) / 2 : x + 4) + hoverNudge;
        ShipyardIcons.drawTool(g, item.mode, iconX, y + 6, iconCol, iconDim);
        if (!item.hotkey.isEmpty()) {
            g.drawString(font, item.hotkey, x + TOOL_W - font.width(item.hotkey) - 2, y + 13,
                    ShipyardAnim.lerpColor(t.textDim, item.color, at), false);
        }
    }

    private void drawRightInspector(GuiGraphics g, int mx, int my, ShipyardPalette.Entry activeEntry) {
        Theme t = theme();
        int x0 = rightPanelX();
        int y0 = contentTop();
        int y1 = contentBottom();
        int w = rightW;

        boolean hoverResizer = inBox(mx, my, x0 - RESIZER_W / 2, y0, RESIZER_W, y1 - y0);
        g.fill(x0, y0, x0 + w, y1, glassBg());
        frame(g, x0, y0, w, y1 - y0, (hoverResizer || draggingRightResizer) ? t.accent : t.border);

        // Sticky 顶部 24px 标题栏
        int headH = 24;
        g.fill(x0 + 1, y0 + 1, x0 + w - 1, y0 + headH, t.bgCard);
        g.fill(x0 + 1, y0 + headH, x0 + w - 1, y0 + headH + 1, t.border);
        g.fill(x0 + 6, y0 + 6, x0 + 8, y0 + headH - 6, t.accent);
        g.drawString(font, "属性", x0 + 12, y0 + 8, t.text, false);

        String badge = toolLabel(ShipyardClient.toolMode());
        int bw = font.width(badge) + 10;
        int bx = x0 + w - bw - 34;
        g.fill(bx, y0 + 5, bx + bw, y0 + 19, t.accentSoft);
        frame(g, bx, y0 + 5, bw, 14, t.accent);
        g.drawCenteredString(font, badge, bx + bw / 2, y0 + 8, t.accent);
        drawChip(g, mx, my, x0 + w - 30, y0 + 4, 26, 16, "收起", false, t.textMuted);

        int bodyTop = y0 + headH + 2;
        int bodyBottom = y1 - 2;
        int viewH = bodyBottom - bodyTop;
        int contentH = estimateInspectorContentHeight();
        int maxScroll = Math.max(0, contentH - viewH);
        inspectorScroll = Math.max(0, Math.min(inspectorScroll, maxScroll));

        enableDesignScissor(g, x0 + 1, bodyTop, x0 + w - 1, bodyBottom);
        int y = bodyTop + 5 - inspectorScroll;
        int innerX = x0 + 7;
        int innerW = w - 14;

        y = drawToolContextSection(g, mx, my, innerX, y, innerW, activeEntry);
        y += 7;
        y = drawViewportControlsSection(g, mx, my, innerX, y, innerW);
        y += 7;
        drawValidatorSection(g, mx, my, innerX, y, innerW);
        g.disableScissor();
    }

    private int estimateInspectorContentHeight() {
        ShipyardStatusPacket status = ShipyardClient.status();
        int reqs = status == null ? 1 : Math.min(expandAllChecks ? 10 : 4, visibleRequirements(status).size()) + 1;
        return 116 + 44 + 130 + reqs * 13;
    }

    private int drawToolContextSection(GuiGraphics g, int mx, int my, int x, int y, int w,
                                       ShipyardPalette.Entry activeEntry) {
        Theme t = theme();
        g.fill(x, y + 1, x + 2, y + 9, t.accent);
        g.drawString(font, "工具参数", x + 6, y + 1, t.textMuted, false);
        y += 13;

        ShipyardClient.ToolMode mode = ShipyardClient.toolMode();
        int cardH = 92;
        g.fill(x, y, x + w, y + cardH, t.bgCard);
        frame(g, x, y, w, cardH, t.border);
        int cx = x + 6;
        int cw = w - 12;
        int cy = y + 6;

        if (mode == ShipyardClient.ToolMode.PASTE
                || mode == ShipyardClient.ToolMode.COPY_SELECT
                || mode == ShipyardClient.ToolMode.CUT_SELECT) {
            String clipInfo = ShipyardClient.hasClipboard()
                    ? "剪贴板 " + ShipyardClient.clipboardSize() + " 格 · 朝向 " + ShipyardClient.rotationLabel()
                    : "拖拽框选以复制或剪切";
            g.drawString(font, font.plainSubstrByWidth(clipInfo, cw), cx, cy, t.text, false);
            cy += 14;
            int half = (cw - 4) / 2;
            drawChip(g, mx, my, cx, cy, half, 16, "顺转 90° R", false, 0xFF9585FF);
            drawChip(g, mx, my, cx + half + 4, cy, half, 16, "逆转 90°", false, 0xFF9585FF);
            cy += 19;
            drawChip(g, mx, my, cx, cy, half, 16, "左右镜像", false, 0xFF9585FF);
            drawChip(g, mx, my, cx + half + 4, cy, half, 16, "前后镜像", false, 0xFF9585FF);
            cy += 20;
            BlockPos nudge = ShipyardClient.pasteNudgeOffset();
            g.drawString(font, "微移 " + nudge.getX() + "," + nudge.getY() + "," + nudge.getZ(),
                    cx, cy + 3, t.textMuted, false);
            drawChip(g, mx, my, cx + cw - 40, cy, 40, 15, "清空", false, 0xFFE06A5A);
        } else if (mode == ShipyardClient.ToolMode.SCAFFOLD) {
            g.drawString(font, "临时脚手架（不计入船体）", cx, cy, 0xFFFFD24C, false);
            cy += 14;
            g.drawString(font, font.plainSubstrByWidth("平面按住右键：垂直向上拉柱", cw), cx, cy, t.textMuted, false);
            cy += 13;
            g.drawString(font, font.plainSubstrByWidth("侧面按住右键：沿面水平拉梁", cw), cx, cy, t.textMuted, false);
            cy += 18;
            drawChip(g, mx, my, cx, cy, cw, 18, "一键清除全部脚手架", false, 0xFFFFD24C);
            cy += 22;
            g.drawString(font, font.plainSubstrByWidth("可用于高空框选锚点，可撤销", cw), cx, cy, t.textDim, false);
        } else if (mode == ShipyardClient.ToolMode.WIRE) {
            BlockPos anchor = ShipyardClient.wireAnchor();
            BlockPos hovered = ShipyardClient.target();
            int hoveredLinks = ShipyardClient.wireLinkCountFor(hovered);
            String st = anchor != null
                    ? "起点: " + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ()
                    : (hoveredLinks > 0 ? "悬停设备: 已连 " + hoveredLinks + " 线" : "等待右键选择起点设备");
            g.drawString(font, font.plainSubstrByWidth(st, cw), cx, cy,
                    anchor == null && hoveredLinks == 0 ? t.textMuted : t.cyan, false);
            cy += 15;
            drawChip(g, mx, my, cx, cy, cw, 17,
                    ShipyardClient.showWiring() ? "✓ 显示三维接线" : "显示三维接线",
                    ShipyardClient.showWiring(), t.cyan);
            cy += 20;
            drawChip(g, mx, my, cx, cy, cw, 17, "一键连到最近配电箱", false, 0xFFFFD24C);
            cy += 21;
            g.drawString(font, font.plainSubstrByWidth("黄框=未通电设备 · 右键解绑", cw), cx, cy, t.textDim, false);
        } else if (mode == ShipyardClient.ToolMode.REPLACE || mode == ShipyardClient.ToolMode.BOX_ERASE) {
            BlockState filter = ShipyardClient.replaceFilter();
            String src = filter == null ? "源: 右键点击自动锁定"
                    : "源: " + filter.getBlock().getName().getString();
            g.drawString(font, font.plainSubstrByWidth(src, cw), cx, cy, t.text, false);
            cy += 14;
            String dst = activeEntry == null ? "目标: 无" : "目标: " + activeEntry.name();
            g.drawString(font, font.plainSubstrByWidth(dst, cw), cx, cy, t.accent, false);
            cy += 16;
            drawMirrorRow(g, mx, my, cx, cy, cw);
            cy += 21;
            g.drawString(font, font.plainSubstrByWidth(
                    mode == ShipyardClient.ToolMode.REPLACE ? "右键拖拽替换同类方块" : "左键拖拽删除选区方块", cw),
                    cx, cy, t.textDim, false);
        } else if (mode == ShipyardClient.ToolMode.BOX_FILL || mode == ShipyardClient.ToolMode.BOX_HOLLOW
                || mode == ShipyardClient.ToolMode.ELLIPSOID || mode == ShipyardClient.ToolMode.BOX_WALLS
                || mode == ShipyardClient.ToolMode.LINE) {
            ShipyardClient.ToolMode[] shapes = {
                    ShipyardClient.ToolMode.BOX_FILL,
                    ShipyardClient.ToolMode.BOX_HOLLOW,
                    ShipyardClient.ToolMode.ELLIPSOID,
                    ShipyardClient.ToolMode.BOX_WALLS,
                    ShipyardClient.ToolMode.LINE
            };
            String[] labels = {"填充", "方壳", "艇壳", "舱壁", "直线"};
            int bw = (cw - 8) / 3;
            for (int i = 0; i < shapes.length; i++) {
                int rx = cx + (i % 3) * (bw + 4);
                int ry = cy + (i / 3) * 18;
                drawChip(g, mx, my, rx, ry, bw, 15, labels[i], mode == shapes[i],
                        shapes[i] == ShipyardClient.ToolMode.ELLIPSOID ? 0xFF4CD9A0 : t.accent);
            }
            cy += 40;
            drawMirrorRow(g, mx, my, cx, cy, cw);
            cy += 20;
            g.drawString(font, font.plainSubstrByWidth("右键拖拽预览 · 松开写入", cw), cx, cy, t.textDim, false);
        } else {
            g.drawString(font, "朝向:" + ShipyardClient.rotationLabel(), cx, cy + 3, t.text, false);
            drawChip(g, mx, my, cx + cw - 92, cy, 28, 15, "上/下T", ShipyardClient.verticalFacing() != 0, t.cyan);
            drawChip(g, mx, my, cx + cw - 62, cy, 28, 15, "-90", false, t.accent);
            drawChip(g, mx, my, cx + cw - 32, cy, 32, 15, "+90R", false, t.accent);
            cy += 20;
            drawMirrorRow(g, mx, my, cx, cy, cw);
            cy += 21;
            String h1 = mode == ShipyardClient.ToolMode.EYEDROPPER
                    ? "左键点击视口方块吸取材质"
                    : "右键放 · 左键拆 · 中键吸取";
            String h2 = mode == ShipyardClient.ToolMode.EYEDROPPER
                    ? "自动同步朝向并加入快捷栏"
                    : "Alt+右键连绘 · Shift+左键填充";
            g.drawString(font, font.plainSubstrByWidth(h1, cw), cx, cy, t.textDim, false);
            cy += 13;
            g.drawString(font, font.plainSubstrByWidth(h2, cw), cx, cy, t.textDim, false);
        }
        return y + cardH;
    }

    private void drawMirrorRow(GuiGraphics g, int mx, int my, int x, int y, int w) {
        Theme t = theme();
        ShipyardIcons.drawMirror(g, x, y + 2, t.cyan, t.textDim);
        int bx = x + 16;
        int bw = (w - 16 - 6) / 3;
        byte cur = ShipyardClient.mirrorAxis();
        drawChip(g, mx, my, bx, y, bw, 16, "关", cur == ShipyardShapes.MIRROR_NONE, t.cyan);
        drawChip(g, mx, my, bx + bw + 3, y, bw, 16, "X 轴", cur == ShipyardShapes.MIRROR_X, t.cyan);
        drawChip(g, mx, my, bx + (bw + 3) * 2, y, bw, 16, "Z 轴", cur == ShipyardShapes.MIRROR_Z, t.cyan);
    }

    private int drawViewportControlsSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        Theme t = theme();
        int cardH = 48;
        g.fill(x, y, x + w, y + cardH, t.bgCard);
        frame(g, x, y, w, cardH, t.border);
        int cx = x + 6;
        int cw = w - 12;
        int cy = y + 5;

        String axisName = ShipyardClient.sliceAxis().getName().toUpperCase(java.util.Locale.ROOT);
        String label = (ShipyardClient.sliceEnabled() && ShipyardClient.sliceAxis() != net.minecraft.core.Direction.Axis.Y)
                ? "剖面" + axisName + "=" + ShipyardClient.sliceCoord()
                : "层Y=" + ShipyardClient.workPlaneY();
        g.drawString(font, label, cx, cy + 4, t.text, false);
        drawChip(g, mx, my, cx + cw - 92, cy, 20, 16, "-", false, t.accent);
        drawChip(g, mx, my, cx + cw - 70, cy, 20, 16, "+", false, t.accent);
        drawChip(g, mx, my, cx + cw - 48, cy, 22, 16, axisName + "轴", ShipyardClient.sliceAxis() != net.minecraft.core.Direction.Axis.Y, t.cyan);
        drawChip(g, mx, my, cx + cw - 24, cy, 24, 16, "剖U", ShipyardClient.sliceEnabled(), t.cyan);

        int r2y = cy + 20;
        int half = (cw - 4) / 2;
        drawChip(g, mx, my, cx, r2y, half, 16, "对齐准星层", false, t.accent);
        drawChip(g, mx, my, cx + half + 4, r2y, half, 16, "镜心:" + ShipyardClient.mirrorCenterLabel(),
                ShipyardClient.mirrorCenterMode() != 0, t.cyan);
        return y + cardH;
    }

    private void drawValidatorSection(GuiGraphics g, int mx, int my, int x, int y, int w) {
        Theme t = theme();
        g.fill(x, y + 1, x + 2, y + 9, 0xFF55D98C);
        g.drawString(font, "潜艇规格与校验", x + 6, y + 1, t.textMuted, false);
        y += 13;

        ShipyardStatusPacket status = ShipyardClient.status();
        int maxRows = expandAllChecks ? 10 : 4;
        int rows = status == null ? 1 : Math.min(maxRows, visibleRequirements(status).size()) + 1;
        int cardH = 88 + rows * 13;
        g.fill(x, y, x + w, y + cardH, t.bgCard);
        frame(g, x, y, w, cardH, t.border);

        int cx = x + 6;
        int cw = w - 12;
        int cy = y + 6;

        if (status == null) {
            g.drawString(font, "同步校验中…", cx, cy, t.textDim, false);
            return;
        }
        int okCount = (int) status.requirements().stream()
                .filter(r -> r.state() == ShipyardValidator.State.OK).count();
        int totalReq = Math.max(1, status.requirements().size());

        g.drawString(font, status.blocks() + "块 · " + status.sizeX() + "×"
                + status.sizeY() + "×" + status.sizeZ(), cx, cy, t.text, false);
        String ratio = okCount + "/" + totalReq + " 就绪";
        g.drawString(font, ratio, cx + cw - font.width(ratio), cy,
                okCount == totalReq ? 0xFF7BE38B : 0xFFE6B85C, false);
        cy += 11;
        // 细就绪进度条
        g.fill(cx, cy, cx + cw, cy + 3, t.bgSlot);
        int fillW = Math.round(cw * (okCount / (float) totalReq));
        g.fill(cx, cy, cx + fillW, cy + 3, okCount == totalReq ? 0xFF55D98C : t.accent);
        cy += 7;

        int ballastPct = status.totalInteriorVolume() > 0
                ? (int) Math.round(status.ballastVolume() * 100.0D / status.totalInteriorVolume()) : 0;
        String budget = "压载" + ballastPct + "% · 电" + status.powerGenKw() + "/"
                + status.powerLoadKw() + "kW · 引擎" + status.engineCount();
        g.drawString(font, font.plainSubstrByWidth(budget, cw), cx, cy,
                (ballastPct >= 10 && status.powerGenKw() >= status.powerLoadKw()) ? 0xFF7BE38B : 0xFFE6B85C, false);
        cy += 14;

        List<ShipyardValidator.Requirement> shown = visibleRequirements(status);
        int limit = Math.min(maxRows, shown.size());
        String trackedId = ShipyardClient.trackedRequirementId();
        int trackedRing = ShipyardClient.trackedBorderColor();
        int trackedTop = ShipyardClient.trackedGlowTop();
        int trackedBot = ShipyardClient.trackedGlowBottom();
        for (int i = 0; i < limit; i++) {
            ShipyardValidator.Requirement req = shown.get(i);
            boolean isTracked = trackedId != null && trackedId.equals(req.id());
            boolean clickable = req.state() != ShipyardValidator.State.OK || req.target() != null;
            int color = req.state() == ShipyardValidator.State.OK ? 0xFF7BE38B
                    : req.state() == ShipyardValidator.State.WARN ? 0xFFE6B85C : 0xFFE06A5A;
            String mark = isTracked ? "◎" : req.state() == ShipyardValidator.State.OK ? "✓"
                    : req.state() == ShipyardValidator.State.WARN ? "!" : "×";
            boolean hoverRow = clickable && inBox(mx, my, cx - 2, cy - 1, cw + 4, 12);
            if (isTracked) {
                g.fillGradient(cx - 3, cy - 2, cx + cw + 3, cy + 11, trackedTop, trackedBot);
                frame(g, cx - 3, cy - 2, cw + 6, 13, trackedRing);
                g.fill(cx - 3, cy - 2, cx - 1, cy + 11, trackedRing);
            } else if (hoverRow) {
                g.fill(cx - 2, cy - 1, cx + cw + 2, cy + 11, t.bgHover);
            }
            int textCol = isTracked ? 0xFFFFE57A : color;
            int rightReserve = isTracked ? 28 : (clickable ? 14 : 10);
            g.drawString(font, mark, cx, cy, isTracked ? 0xFFFFD24C : color, false);
            g.drawString(font, font.plainSubstrByWidth(req.detail(), cw - rightReserve),
                    cx + 10, cy, textCol, false);
            if (isTracked) {
                g.drawString(font, "跟踪", cx + cw - 22, cy, 0xFF3CE8FF, false);
            } else if (clickable) {
                g.drawString(font, req.target() != null ? ">" : "◎", cx + cw - 7, cy,
                        hoverRow ? 0xFFFFFFFF : t.textDim, false);
            }
            cy += 13;
        }
        int hiddenCount = Math.max(0, shown.size() - limit);
        String toggleTxt = expandAllChecks ? "收起列表"
                : (hiddenCount > 0 ? "展开其余 " + hiddenCount + " 项" : "展开全部校验");
        boolean hoverToggle = inBox(mx, my, cx - 2, cy - 1, cw + 4, 12);
        if (hoverToggle) {
            g.fill(cx - 2, cy - 1, cx + cw + 2, cy + 11, t.bgHover);
        }
        g.drawString(font, toggleTxt, cx, cy, t.cyan, false);
        cy += 16;

        drawChip(g, mx, my, cx, cy, cw, 17, "定位下一个问题", false, 0xFFE6B85C);
    }

    private void drawBottomDock(GuiGraphics g, int mx, int my,
                                List<ShipyardPalette.Entry> entries,
                                ShipyardPalette.Entry activeEntry) {
        Theme t = theme();
        int x0 = dockLeft();
        int x1 = dockRight();
        int y0 = dockY();
        int y1 = contentBottom();

        if (!dockOpen) {
            g.fill(x0, y0, x1, y1, glassBg());
            frame(g, x0, y0, x1 - x0, y1 - y0, t.border);
            drawChip(g, mx, my, x0 + 4, y0 + 4, 62, 18, "方块库 Q ▲", false, t.accent);
            int qx = x0 + 72;
            for (int i = 0; i < quickBar.size() && qx + 20 < x1 - 70; i++) {
                ShipyardPalette.Entry qe = quickBar.get(i);
                boolean cur = activeEntry != null && activeEntry.state().getBlock() == qe.state().getBlock();
                boolean hover = inBox(mx, my, qx, y0 + 4, 18, 18);
                g.fill(qx, y0 + 4, qx + 18, y0 + 22, cur ? t.accentSoft : hover ? t.bgHover : t.bgSlot);
                frame(g, qx, y0 + 4, 18, 18, cur ? t.accent : t.border);
                g.renderItem(qe.icon(), qx + 1, y0 + 5);
                qx += 20;
            }
            if (activeEntry != null) {
                String nm = font.plainSubstrByWidth(activeEntry.name(), 64);
                g.drawString(font, nm, x1 - font.width(nm) - 8, y0 + 9, t.accent, false);
            }
            return;
        }

        int palW = dockPaletteW();
        int clipX = dockClipX();
        int clipW = dockClipW();

        // 左侧方块库卡片
        g.fill(x0, y0, x0 + palW, y1, glassBg());
        frame(g, x0, y0, palW, y1 - y0, t.border);

        // 选中方块条 + 风格统一的暗色搜索框 + 收起按钮
        int selW = dockSelectedW(palW);
        g.fill(x0 + 4, y0 + 4, x0 + 4 + selW, y0 + 22, t.bgSlot);
        frame(g, x0 + 4, y0 + 4, selW, 18, t.accent);
        if (activeEntry != null) {
            g.renderItem(activeEntry.icon(), x0 + 6, y0 + 5);
            g.drawString(font, font.plainSubstrByWidth(activeEntry.name(), selW - 26),
                    x0 + 24, y0 + 9, t.text, false);
        }

        int sBoxX = x0 + selW + 10;
        int sBoxW = Math.max(64, palW - selW - 36);
        boolean sFocused = search != null && search.isFocused();
        g.fill(sBoxX, y0 + 4, sBoxX + sBoxW, y0 + 22, t.bgCard);
        frame(g, sBoxX, y0 + 4, sBoxW, 18, sFocused ? t.accent : t.border);
        ShipyardIcons.drawSearch(g, sBoxX + 3, y0 + 7, sFocused ? t.accent : t.textDim);

        drawChip(g, mx, my, x0 + palW - 22, y0 + 4, 18, 18, "▼", false, t.textMuted);

        // 分类芯片条（跟踪条件时动态前置「◎满足条件」专属页）
        int catY = y0 + 24;
        int cx = x0 + 4;
        String trackedId = ShipyardClient.trackedRequirementId();
        if (trackedId != null) {
            String recLabel = "◎满足条件";
            int rw = font.width(recLabel) + 8;
            drawChip(g, mx, my, cx, catY, rw, 13, recLabel, trackedTabActive, 0xFFFFD24C);
            cx += rw + 2;
        }
        for (ShipyardPalette.Category cat : ShipyardPalette.Category.values()) {
            int cw = font.width(cat.label()) + 8;
            drawChip(g, mx, my, cx, catY, cw, 13, cat.label(), !trackedTabActive && category == cat, t.accent);
            cx += cw + 2;
        }
        String stat = (trackedTabActive && trackedId != null ? "◎可用 " : "") + entries.size() + " 项";
        g.drawString(font, stat, x0 + palW - font.width(stat) - 6, catY + 3,
                trackedTabActive && trackedId != null ? 0xFFFFD24C : t.textDim, false);

        // 可滚动方块网格（矢量像素级平滑滚动 + 右侧竖向滚动条）
        int gridTop = dockGridTop(y0);
        int gridBottom = dockGridBottom(y1);
        int viewH = Math.max(CELL, gridBottom - gridTop);
        int cols = dockGridCols(palW);
        int totalRows = Math.max(1, (entries.size() + cols - 1) / cols);
        int totalH = totalRows * CELL;
        int maxScrollPx = Math.max(0, totalH - viewH);
        paletteScroll = Math.max(0, Math.min(paletteScroll, maxScrollPx));
        int scrollPx = Math.round(anim.slide("palScrollPx", paletteScroll, 24.0F));
        currentPalScrollPx = scrollPx;
        int startRow = Math.max(0, scrollPx / CELL);
        int endRow = Math.min(totalRows - 1, (scrollPx + viewH - 1) / CELL);

        int recBorder = ShipyardClient.trackedBorderColor();
        int recTop = ShipyardClient.trackedGlowTop();
        int recBot = ShipyardClient.trackedGlowBottom();
        enableDesignScissor(g, x0 + 3, gridTop, x0 + palW - 9, gridBottom);
        for (int row = startRow; row <= endRow; row++) {
            for (int col = 0; col < cols; col++) {
                int idx = row * cols + col;
                if (idx >= entries.size()) {
                    break;
                }
                ShipyardPalette.Entry cellEntry = entries.get(idx);
                int gx = x0 + 5 + col * CELL;
                int gy = gridTop + row * CELL - scrollPx;
                boolean isSel = idx == selected;
                boolean isRec = trackedId != null
                        && ShipyardPalette.satisfiesRequirement(cellEntry.state(), trackedId);
                boolean hover = inBox(mx, my, gx, gy, CELL - 2, CELL - 2)
                        && my >= gridTop && my < gridBottom;
                float ht = anim.trackKey(ShipyardAnim.Animator.chipKey(3, idx, 0, null), hover, 20.0F);
                if (isRec && !isSel) {
                    g.fill(gx, gy, gx + CELL - 2, gy + CELL - 2,
                            ShipyardAnim.lerpColor(t.bgCard, t.bgHover, ht));
                    g.fillGradient(gx, gy, gx + CELL - 2, gy + CELL - 2, recTop, recBot);
                } else {
                    int base = ShipyardAnim.lerpColor(t.bgCard, t.bgHover, ht);
                    g.fill(gx, gy, gx + CELL - 2, gy + CELL - 2,
                            isSel ? t.accentSoft : base);
                }
                int bd = isSel ? t.accent : isRec ? recBorder : ShipyardAnim.lerpColor(t.border, t.borderStrong, ht);
                frame(g, gx, gy, CELL - 2, CELL - 2, bd);
                if (ht > 0.03F) {
                    float scale = 1.0F + 0.10F * ht;
                    g.pose().pushPose();
                    g.pose().translate(gx + 9.0F, gy + 9.0F, 0.0F);
                    g.pose().scale(scale, scale, 1.0F);
                    g.renderItem(cellEntry.icon(), -8, -8);
                    g.pose().popPose();
                } else {
                    g.renderItem(cellEntry.icon(), gx + 1, gy + 1);
                }
                if (isRec) {
                    g.fill(gx + CELL - 6, gy + 1, gx + CELL - 2, gy + 5, recBorder);
                }
            }
        }
        g.disableScissor();

        // 右侧竖向滚动条（内容超出可视高度时显示）
        if (maxScrollPx > 0) {
            int sbX = x0 + palW - 6;
            int sbH = Math.max(12, viewH - 2);
            g.fill(sbX, gridTop + 1, sbX + 3, gridTop + 1 + sbH, t.bgCard);
            int thumbH = Math.max(8, Math.round(sbH * (viewH / (float) totalH)));
            float ratio = Math.min(1.0F, scrollPx / (float) maxScrollPx);
            int thumbY = gridTop + 1 + Math.round((sbH - thumbH) * ratio);
            g.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, t.accent);
        }

        // 底部滚动提示/最近快捷说明
        String scrollInfo = maxScrollPx > 0
                ? "滚轮滚动 · 共 " + totalRows + " 行 · Q折叠"
                : "中键吸取方块 · Q折叠方块库";
        g.drawString(font, scrollInfo, x0 + 6, y1 - 11, t.textDim, false);

        // 中间 6px 拖拽分栏把手
        boolean hoverSplit = inBox(mx, my, x0 + palW, y0, RESIZER_W, y1 - y0);
        g.fill(x0 + palW + 2, y0 + 22, x0 + palW + 4, y1 - 22,
                (hoverSplit || draggingDockResizer) ? t.accent : t.borderStrong);

        // 右侧预设/剪贴板卡片（空剪贴板时默认直接展示 4 个内置舱室预设，零浪费空间）
        g.fill(clipX, y0, x1, y1, glassBg());
        frame(g, clipX, y0, clipW, y1 - y0, t.border);

        boolean showingLog = showLogInDock();
        boolean showingClip = !showingLog && showClipboardInDock();
        int chY = y0 + 4;
        if (ShipyardSettings.showBuildLog()) {
            int avail = Math.max(102, clipW - 10);
            int tab1W = Math.min(46, (avail - 6) / 3);
            int tab2W = Math.min(48, (avail - 6) / 3);
            int tab3W = Math.min(46, avail - 6 - tab1W - tab2W);
            boolean compact = tab1W < 42;
            drawChip(g, mx, my, clipX + 5, chY, tab1W, 15,
                    compact ? "预设" : "舱室预设", !showingLog && !showingClip, 0xFF9585FF);
            drawChip(g, mx, my, clipX + 8 + tab1W, chY, tab2W, 15,
                    (compact ? "剪贴" : "剪贴板") + (ShipyardClient.hasClipboard() ? "·" + ShipyardClient.clipboardSize() : ""),
                    showingClip, t.accent);
            drawChip(g, mx, my, clipX + 11 + tab1W + tab2W, chY, tab3W, 15,
                    compact ? "日志" : "造船日志", showingLog, t.cyan);
        } else {
            drawChip(g, mx, my, clipX + 5, chY, 44, 15, "舱室预设", !showingClip, 0xFF9585FF);
            drawChip(g, mx, my, clipX + 52, chY, 46, 15,
                    "剪贴板" + (ShipyardClient.hasClipboard() ? "·" + ShipyardClient.clipboardSize() : ""),
                    showingClip, t.accent);
        }

        int cbTop = y0 + 22;
        int cbBottom = y1 - 4;
        if (showingLog) {
            drawBuildLogDock(g, mx, my, clipX, x1, cbTop, cbBottom, clipW);
        } else {
            ShipyardClient.setHoveredLogEntry(null);
            if (!showingClip) {
            List<ShipyardPresets.Preset> presets = ShipyardPresets.all();
            int maxP = Math.max(0, presets.size() - 2);
            clipPresetScroll = Math.max(0, Math.min(clipPresetScroll, maxP));
            enableDesignScissor(g, clipX + 3, cbTop, x1 - 3, cbBottom);
            int py = cbTop + 2 - clipPresetScroll * 34;
            for (ShipyardPresets.Preset preset : presets) {
                boolean hover = inBox(mx, my, clipX + 5, py, clipW - 10, 30)
                        && my >= cbTop && my < cbBottom;
                float ht = anim.track("preset:" + preset.name(), hover, 18.0F);
                g.fill(clipX + 5, py, x1 - 5, py + 30, ShipyardAnim.lerpColor(t.bgCard, t.bgHover, ht));
                frame(g, clipX + 5, py, clipW - 10, 30, ShipyardAnim.lerpColor(t.border, 0xFF9585FF, ht));
                g.drawString(font, preset.name(), clipX + 10, py + 4, t.accent, false);
                g.drawString(font, font.plainSubstrByWidth(preset.subtitle(), clipW - 20),
                        clipX + 10, py + 17, t.textMuted, false);
                py += 34;
            }
            g.disableScissor();
        } else if (!ShipyardClient.hasClipboard()) {
            g.drawCenteredString(font, "剪贴板为空", clipX + clipW / 2, cbTop + 22, t.textMuted);
            g.drawCenteredString(font, "C 复制 · Ctrl+X 剪切", clipX + clipW / 2, cbTop + 36, t.textDim);
        } else {
            int ix = clipX + 8;
            int iw = clipW - 16;
            g.drawString(font, "已载入 " + ShipyardClient.clipboardSize() + " 格 · 朝向" + ShipyardClient.rotationLabel(),
                    ix, cbTop + 4, t.text, false);
            int half = (iw - 4) / 2;
            drawChip(g, mx, my, ix, cbTop + 20, half, 17, "进入粘贴",
                    ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE, 0xFF9585FF);
            drawChip(g, mx, my, ix + half + 4, cbTop + 20, half, 17, "存为预设", false, 0xFFFFD24C);
            drawChip(g, mx, my, ix, cbTop + 41, half, 17, "顺转 90°", false, t.accent);
            drawChip(g, mx, my, ix + half + 4, cbTop + 41, half, 17, "清空", false, 0xFFE06A5A);
            }
        }
    }

    private void drawBuildLogDock(GuiGraphics g, int mx, int my,
                                  int clipX, int x1, int cbTop, int cbBottom, int clipW) {
        Theme t = theme();
        List<com.opamb.barotrauma.network.ShipyardLogPacket.Entry> entries = ShipyardClient.buildLog();
        int activeCount = 0;
        int redoCount = 0;
        for (com.opamb.barotrauma.network.ShipyardLogPacket.Entry e : entries) {
            if (e.undone()) {
                redoCount++;
            } else {
                activeCount++;
            }
        }
        String summary = "记录 " + activeCount + "/" + ShipyardClient.serverUndoLimit() + " 步"
                + (redoCount > 0 ? " · 可重做 " + redoCount : "");
        g.drawString(font, font.plainSubstrByWidth(summary, clipW - 12), clipX + 6, cbTop + 1, t.textMuted, false);

        int listTop = cbTop + 13;
        if (entries.isEmpty()) {
            ShipyardClient.setHoveredLogEntry(null);
            g.drawCenteredString(font, "暂无编辑记录", clipX + clipW / 2, listTop + 18, t.textDim);
            g.drawCenteredString(font, "每次放置/删除/填充会记于此", clipX + clipW / 2, listTop + 31, t.textDim);
            return;
        }
        int rowH = 24;
        int step = 26;
        int viewH = Math.max(rowH, cbBottom - listTop);
        int totalH = entries.size() * step;
        int maxScroll = Math.max(0, totalH - viewH);
        buildLogScroll = Math.max(0, Math.min(buildLogScroll, maxScroll));

        enableDesignScissor(g, clipX + 3, listTop, x1 - 3, cbBottom);
        int py = listTop - buildLogScroll;
        com.opamb.barotrauma.network.ShipyardLogPacket.Entry hoveredEntry = null;
        for (com.opamb.barotrauma.network.ShipyardLogPacket.Entry e : entries) {
            if (py + rowH >= listTop && py <= cbBottom) {
                boolean hover = inBox(mx, my, clipX + 5, py, clipW - 10, rowH)
                        && my >= listTop && my < cbBottom;
                if (hover) {
                    hoveredEntry = e;
                }
                int bg = hover ? t.bgHover : (e.undone() ? t.bgSlot : t.bgCard);
                int bd = hover ? t.cyan : (e.undone() ? t.border : t.borderStrong);
                g.fill(clipX + 5, py, x1 - 5, py + rowH, bg);
                frame(g, clipX + 5, py, clipW - 10, rowH, bd);
                g.fill(clipX + 6, py + 2, clipX + 8, py + rowH - 2, e.undone() ? t.textDim : t.accent);

                String line1 = "#" + e.stepNo() + " " + e.action() + " · " + e.changedCells() + "格"
                        + (e.mirrored() ? " [镜像]" : "")
                        + (e.undone() ? " [已撤销]" : "");
                int c1 = e.undone() ? t.textDim : t.text;
                int textW = e.undone() ? clipW - 18 : clipW - 36;
                g.drawString(font, font.plainSubstrByWidth(line1, textW), clipX + 11, py + 3, c1, false);
                if (!e.undone()) {
                    drawChip(g, mx, my, x1 - 24, py + 2, 16, 11, "↩", false, t.accent);
                }

                String blockDesc = formatLogBlockSummary(e);
                String posDesc = e.minPos().equals(e.maxPos())
                        ? e.minPos().getX() + "," + e.minPos().getY() + "," + e.minPos().getZ()
                        : e.minPos().getX() + "," + e.minPos().getY() + "," + e.minPos().getZ()
                        + "~" + e.maxPos().getX() + "," + e.maxPos().getY() + "," + e.maxPos().getZ();
                String line2 = blockDesc + " @ " + posDesc;
                g.drawString(font, font.plainSubstrByWidth(line2, textW),
                        clipX + 11, py + 13, e.undone() ? t.textDim : t.textMuted, false);
            }
            py += step;
        }
        g.disableScissor();
        ShipyardClient.setHoveredLogEntry(hoveredEntry);
    }

    private String formatLogBlockSummary(com.opamb.barotrauma.network.ShipyardLogPacket.Entry e) {
        String name = "方块";
        if (e.blockId() != null && !e.blockId().isEmpty()) {
            net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(e.blockId());
            if (rl != null) {
                name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(rl)
                        .map(b -> b.getName().getString())
                        .orElse(e.blockId());
            }
        }
        return e.distinctBlocks() > 1 ? name + " 等" + e.distinctBlocks() + "种" : name;
    }

    private void drawFloatingPasteBar(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int barW = 286;
        int x0 = dockLeft() + (dockW() - barW) / 2;
        int y0 = contentTop() + 6;
        g.fill(x0, y0, x0 + barW, y0 + 20, glassBg());
        frame(g, x0, y0, barW, 20, 0xFF9585FF);
        int x = x0 + 4;
        drawChip(g, mx, my, x, y0 + 2, 42, 16, "顺转 R", false, 0xFF9585FF);
        x += 45;
        drawChip(g, mx, my, x, y0 + 2, 34, 16, "逆转", false, 0xFF9585FF);
        x += 37;
        drawChip(g, mx, my, x, y0 + 2, 42, 16, "左右翻", false, 0xFF9585FF);
        x += 45;
        drawChip(g, mx, my, x, y0 + 2, 42, 16, "前后翻", false, 0xFF9585FF);
        x += 45;
        drawChip(g, mx, my, x, y0 + 2, 34, 16, "清空", false, 0xFFE06A5A);
        x += 38;
        g.drawString(font, ShipyardClient.clipboardSize() + "格 · 方向键微调", x, y0 + 6, t.textMuted, false);
    }

    private void drawTrackedRequirementBanner(GuiGraphics g, int mx, int my,
                                              ShipyardValidator.Requirement req) {
        String msg = "◎ 正在跟踪：" + req.detail() + " · 下方方块库已圈出可用方块";
        int bw = font.width(msg) + 46;
        int x0 = dockLeft() + (dockW() - bw) / 2;
        int y0 = contentTop() + 6;
        int ring = ShipyardClient.trackedBorderColor();
        g.fill(x0, y0, x0 + bw, y0 + 19, glassBg());
        g.fillGradient(x0 + 1, y0 + 1, x0 + bw - 1, y0 + 18,
                ShipyardClient.trackedGlowTop(), ShipyardClient.trackedGlowBottom());
        frame(g, x0, y0, bw, 19, ring);
        g.fill(x0 + 1, y0 + 1, x0 + 4, y0 + 18, ring);
        g.drawString(font, msg, x0 + 9, y0 + 6, 0xFFFFE57A, false);
        drawChip(g, mx, my, x0 + bw - 32, y0 + 2, 28, 15, "取消", false, 0xFFE06A5A);
    }

    private void drawCompartmentEmptyHint(GuiGraphics g) {
        Theme t = theme();
        String msg = "舱室着色已开启 · 当前尚无封闭舱室（用船壳围合空间后自动着色）";
        int bw = font.width(msg) + 18;
        int x0 = dockLeft() + (dockW() - bw) / 2;
        int y0 = contentTop() + 6;
        g.fill(x0, y0, x0 + bw, y0 + 18, glassBg());
        frame(g, x0, y0, bw, 18, t.cyan);
        g.drawCenteredString(font, msg, x0 + bw / 2, y0 + 5, t.cyan);
    }

    private void drawSettingsWorkspace(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        int h = contentBottom() - y0;
        g.fill(x0, y0, x0 + w, y0 + h, glassBg());
        frame(g, x0, y0, w, h, t.border);

        g.fill(x0 + 12, y0 + 12, x0 + 15, y0 + 24, t.accent);
        g.drawString(font, "编辑器外观与显示自定义", x0 + 20, y0 + 14, t.text, false);
        drawChip(g, mx, my, x0 + w - 96, y0 + 10, 84, 18, "返回建造视口", false, t.accent);

        int colGap = 12;
        int colW = (w - 32 - colGap * 2) / 3;
        int cardY = y0 + 38;
        int cardH = Math.min(248, h - 52);

        // 卡 1：界面主题与透明度
        int c1x = x0 + 16;
        g.fill(c1x, cardY, c1x + colW, cardY + cardH, t.bgCard);
        frame(g, c1x, cardY, colW, cardH, t.border);
        int iy = cardY + 10;
        int iw = colW - 20;
        g.drawString(font, "界面外观", c1x + 10, iy, t.accent, false);
        iy += 16;
        g.drawString(font, "主题配色", c1x + 10, iy, t.textMuted, false);
        iy += 14;
        int tw = (iw - 8) / 3;
        for (int i = 0; i < THEMES.length; i++) {
            int bx = c1x + 10 + i * (tw + 4);
            boolean active = themeIndex == i;
            boolean hover = inBox(mx, my, bx, iy, tw, 28);
            g.fill(bx, iy, bx + tw, iy + 28, active ? t.accentSoft : hover ? t.bgHover : t.bgSlot);
            frame(g, bx, iy, tw, 28, active ? t.accent : t.border);
            g.fill(bx + 6, iy + 5, bx + tw - 6, iy + 13, THEMES[i].swatch);
            g.drawCenteredString(font, THEMES[i].name, bx + tw / 2, iy + 16, active ? t.accent : t.textMuted);
        }
        iy += 38;
        g.drawString(font, "面板背景透明度", c1x + 10, iy, t.textMuted, false);
        iy += 14;
        String[] opLabels = {"通透", "标准", "实色"};
        for (int i = 0; i < 3; i++) {
            drawChip(g, mx, my, c1x + 10 + i * (tw + 4), iy, tw, 18, opLabels[i], opacityMode == i, t.accent);
        }
        iy += 30;
        g.drawString(font, "面板布局快捷开关", c1x + 10, iy, t.textMuted, false);
        iy += 14;
        drawChip(g, mx, my, c1x + 10, iy, iw, 18, (dockOpen ? "✓ " : "") + "展开底部方块库 (Q)", dockOpen, t.accent);
        iy += 22;
        drawChip(g, mx, my, c1x + 10, iy, iw, 18, (inspectorOpen ? "✓ " : "") + "展开右侧属性栏 (I)", inspectorOpen, t.accent);
        iy += 22;
        drawChip(g, mx, my, c1x + 10, iy, iw, 18,
                (ShipyardSettings.showBuildLog() ? "✓ " : "") + "右下角显示造船日志",
                ShipyardSettings.showBuildLog(), t.cyan);

        // 卡 2：三维单方块网格与辅助线
        int c2x = c1x + colW + colGap;
        g.fill(c2x, cardY, c2x + colW, cardY + cardH, t.bgCard);
        frame(g, c2x, cardY, colW, cardH, t.border);
        iy = cardY + 10;
        g.drawString(font, "单方块网格与辅助", c2x + 10, iy, t.cyan, false);
        iy += 16;
        ShipyardClient.GridMode gm = ShipyardClient.gridMode();
        boolean gridOn = gm != ShipyardClient.GridMode.OFF;
        String gridLabel = switch (gm) {
            case OFF -> "网格显示：关闭 (G)";
            case ALL -> "✓ 网格：所有网格同时显示 (G)";
            case AXES_AND_CURSOR -> "✓ 网格：XZ轴常亮 + 鼠标单格 (G)";
        };
        drawChip(g, mx, my, c2x + 10, iy, iw, 19, gridLabel, gridOn, t.cyan);
        iy += 28;
        g.drawString(font, "网格显眼度", c2x + 10, iy, t.textMuted, false);
        iy += 14;
        String[] giLabels = {"柔和", "标准", "高对比"};
        for (int i = 0; i < 3; i++) {
            drawChip(g, mx, my, c2x + 10 + i * (tw + 4), iy, tw, 18, giLabels[i], ShipyardClient.gridIntensity() == i, t.cyan);
        }
        iy += 30;
        g.drawString(font, "网格显示范围（每格 1×1 方块）", c2x + 10, iy, t.textMuted, false);
        iy += 14;
        int[] radii = {16, 32, 48};
        for (int i = 0; i < 3; i++) {
            drawChip(g, mx, my, c2x + 10 + i * (tw + 4), iy, tw, 18, radii[i] + " 格", ShipyardClient.gridRadius() == radii[i], t.cyan);
        }
        iy += 30;
        drawChip(g, mx, my, c2x + 10, iy, iw, 18, (ShipyardClient.showRuler() ? "✓ " : "") + "显示船体边界标尺框", ShipyardClient.showRuler(), 0xFF55D98C);
        iy += 22;
        drawChip(g, mx, my, c2x + 10, iy, iw, 18, (ShipyardClient.showWiring() ? "✓ " : "") + "显示三维设备连线", ShipyardClient.showWiring(), t.cyan);
        iy += 22;
        drawChip(g, mx, my, c2x + 10, iy, iw, 18,
                (ShipyardSettings.world3dAnim() ? "✓ " : "") + "3D 视图动画（除脚手架）",
                ShipyardSettings.world3dAnim(), t.accent);
        iy += 24;
        g.drawString(font, "鼠标单格网格半径", c2x + 10, iy, t.textMuted, false);
        iy += 12;
        int[] cRadii = {6, 10, 14, 18};
        int cw4 = (iw - 9) / 4;
        for (int i = 0; i < 4; i++) {
            drawChip(g, mx, my, c2x + 10 + i * (cw4 + 3), iy, cw4, 18,
                    cRadii[i] + " 格", ShipyardClient.cursorGridRadius() == cRadii[i], t.cyan);
        }

        // 卡 3：船体分析可视化
        int c3x = c2x + colW + colGap;
        g.fill(c3x, cardY, c3x + colW, cardY + cardH, t.bgCard);
        frame(g, c3x, cardY, colW, cardH, t.border);
        iy = cardY + 10;
        g.drawString(font, "船体分析叠加层", c3x + 10, iy, 0xFF55D98C, false);
        iy += 16;
        drawChip(g, mx, my, c3x + 10, iy, iw, 19,
                (ShipyardClient.showCompartments() ? "✓ " : "") + "舱室分区着色 (P)",
                ShipyardClient.showCompartments(), 0xFF55D98C);
        iy += 24;
        g.fill(c3x + 10, iy, c3x + 18, iy + 8, 0xFF339EFF);
        g.drawString(font, "蓝：压载舱", c3x + 22, iy, t.textMuted, false);
        g.fill(c3x + 10 + iw / 2, iy, c3x + 18 + iw / 2, iy + 8, 0xFF38E58F);
        g.drawString(font, "绿：干燥舱", c3x + 22 + iw / 2, iy, t.textMuted, false);
        iy += 13;
        ShipyardStatusPacket st = ShipyardClient.status();
        String compHint = (st == null || st.compartments() == 0)
                ? "当前 0 个封闭舱（围合后着色）" : "当前已识别 " + st.compartments() + " 个封闭舱室";
        g.drawString(font, font.plainSubstrByWidth(compHint, iw), c3x + 10, iy, t.textDim, false);
        iy += 20;
        drawChip(g, mx, my, c3x + 10, iy, iw, 19,
                (ShipyardClient.showDiagnostics() ? "✓ " : "") + "问题诊断高亮 (K)",
                ShipyardClient.showDiagnostics(), 0xFFE6B85C);
        iy += 23;
        g.drawString(font, font.plainSubstrByWidth("红：未连通方块 · 黄：漏水口", iw), c3x + 10, iy, t.textDim, false);
        iy += 20;
        drawChip(g, mx, my, c3x + 10, iy, iw, 19,
                (ShipyardClient.sliceEnabled() ? "✓ " : "") + "Y 轴水平剖面 (U)",
                ShipyardClient.sliceEnabled(), t.cyan);
        iy += 23;
        g.drawString(font, font.plainSubstrByWidth("隐藏 Y > " + ShipyardClient.workPlaneY() + " 的上方结构", iw), c3x + 10, iy, t.textDim, false);
        iy += 18;
        g.drawString(font, "试航 / 返航屏幕转场", c3x + 10, iy, t.textMuted, false);
        iy += 14;
        String[] transLabels = {"气闸", "声呐", "黑场", "关闭"};
        int fw = (iw - 9) / 4;
        for (int i = 0; i < 4; i++) {
            drawChip(g, mx, my, c3x + 10 + i * (fw + 3), iy, fw, 18,
                    transLabels[i], ShipyardSettings.testTransitionStyle() == i, t.accent);
        }
        g.drawCenteredString(font,
                "⚠ 免责声明：当前造船厂的船体存放与逻辑都有可能在未来发生重大改变，请妥善保存您的产物。",
                x0 + w / 2, y0 + h - 12, 0xFFE6B85C);
        iy += 24;
        g.drawString(font, "最大编辑记录（撤销步数）", c3x + 10, iy, t.textMuted, false);
        iy += 14;
        int minusW = 28;
        int plusW = 28;
        int valW = iw - minusW - plusW - 8;
        drawChip(g, mx, my, c3x + 10, iy, minusW, 18, "-16", false, t.accent);
        drawChip(g, mx, my, c3x + 10 + minusW + 4, iy, valW, 18,
                ShipyardSettings.undoLimit() + " 步", true, t.accent);
        drawChip(g, mx, my, c3x + 10 + minusW + 4 + valW + 4, iy, plusW, 18, "+16", false, t.accent);
    }

    private void drawComponentsWorkspace(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        int h = contentBottom() - y0;
        g.fill(x0, y0, x0 + w, y0 + h, glassBg());
        frame(g, x0, y0, w, h, t.border);

        g.fill(x0 + 12, y0 + 12, x0 + 15, y0 + 24, 0xFF9585FF);
        g.drawString(font, "内置潜艇舱室组件库", x0 + 20, y0 + 14, t.text, false);
        g.drawString(font, "点击任意组件装入三维剪贴板并自动切回「建造 → 粘贴」", x0 + 20, y0 + 27, t.textMuted, false);

        List<ShipyardPresets.Preset> presets = ShipyardPresets.all();
        int gap = 12;
        int cardW = (w - 40 - gap) / 2;
        int cardH = 82;
        int startX = x0 + 20;
        int listTop = y0 + 44;
        int listBottom = y0 + h - 8;
        int viewH = Math.max(40, listBottom - listTop);
        int rows = (presets.size() + 1) / 2;
        int contentH = rows * (cardH + gap) + 4;
        int maxScroll = Math.max(0, contentH - viewH);
        componentsScroll = Math.max(0, Math.min(componentsScroll, maxScroll));
        int startY = listTop + 2 - componentsScroll;

        enableDesignScissor(g, x0 + 6, listTop, x0 + w - 6, listBottom);
        for (int i = 0; i < presets.size(); i++) {
            ShipyardPresets.Preset preset = presets.get(i);
            int cx = startX + (i % 2) * (cardW + gap);
            int cy = startY + (i / 2) * (cardH + gap);
            if (cy + cardH < listTop || cy > listBottom) {
                continue;
            }
            boolean inView = my >= listTop && my < listBottom;
            boolean hover = inView && inBox(mx, my, cx, cy, cardW, cardH);
            g.fill(cx, cy, cx + cardW, cy + cardH, hover ? t.bgHover : t.bgCard);
            frame(g, cx, cy, cardW, cardH, hover ? t.accent : t.border);
            g.fill(cx + 10, cy + 10, cx + 13, cy + 24, preset.custom() ? 0xFF9585FF : t.accent);
            g.drawString(font, preset.name(), cx + 18, cy + 13, t.text, false);
            g.drawString(font, font.plainSubstrByWidth(preset.subtitle(), cardW - 28), cx + 18, cy + 30, t.textMuted, false);
            g.drawString(font, preset.blocks().size() + " 格 · 旋转/镜像拼装", cx + 18, cy + 46, t.textDim, false);
            if (preset.custom()) {
                drawChip(g, mx, my, cx + cardW - 24, cy + 6, 18, 15, "×", false, 0xFFE65C5C);
            }
            drawChip(g, mx, my, cx + cardW - 86, cy + cardH - 24, 76, 17, "装入并粘贴", hover, t.accent);
        }
        g.disableScissor();
        if (maxScroll > 0) {
            int barX = x0 + w - 10;
            int barH = Math.max(20, viewH * viewH / Math.max(1, contentH));
            int barY = listTop + (int) ((long) (viewH - barH) * componentsScroll / maxScroll);
            g.fill(barX, listTop, barX + 3, listBottom, 0x33FFFFFF);
            g.fill(barX, barY, barX + 3, barY + barH, t.accent);
        }
    }

    private void drawDiagnosticsWorkspace(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        int h = contentBottom() - y0;
        g.fill(x0, y0, x0 + w, y0 + h, glassBg());
        frame(g, x0, y0, w, h, t.border);

        g.fill(x0 + 12, y0 + 12, x0 + 15, y0 + 24, 0xFF55D98C);
        g.drawString(font, "船厂完整性与潜艇预算报告", x0 + 20, y0 + 14, t.text, false);
        drawChip(g, mx, my, x0 + w - 368, y0 + 10, 84, 18, "应用出厂预设", false, 0xFF55D98C);
        drawChip(g, mx, my, x0 + w - 278, y0 + 10, 84, 18, "捕获本船预设", false, t.accent);
        drawChip(g, mx, my, x0 + w - 188, y0 + 10, 86, 18,
                ShipyardClient.floodPreviewEnabled() ? "✓ 模拟进水中" : "模拟进水预览",
                ShipyardClient.floodPreviewEnabled(), t.cyan);
        drawChip(g, mx, my, x0 + w - 96, y0 + 10, 84, 18, "返回建造视口", false, t.accent);

        ShipyardStatusPacket status = ShipyardClient.status();
        if (status == null) {
            g.drawCenteredString(font, "校验数据同步中…", x0 + w / 2, y0 + h / 2, t.textMuted);
            return;
        }

        int cardY = y0 + 38;
        int gap = 8;
        int cardW = (w - 32 - gap * 3) / 4;
        int cardH = 54;
        int ballastPct = status.totalInteriorVolume() > 0
                ? (int) Math.round(status.ballastVolume() * 100.0D / status.totalInteriorVolume()) : 0;
        drawStatCard(g, x0 + 16, cardY, cardW, cardH, "尺度与方块",
                status.blocks() + " 块", status.sizeX() + "×" + status.sizeY() + "×" + status.sizeZ(), t.text);
        drawStatCard(g, x0 + 16 + (cardW + gap), cardY, cardW, cardH, "舱室与水密",
                status.compartments() + " 密封舱", "连海 " + status.openPockets(),
                status.sealed() ? 0xFF7BE38B : 0xFFE6B85C);
        String ballastHint = ballastPct < 12 ? "浮力偏大(难下潜)" : ballastPct <= 28 ? "浮力适中" : "压载偏重";
        int bCardX = x0 + 16 + (cardW + gap) * 2;
        drawStatCard(g, bCardX, cardY, cardW, cardH, "压载占比 · " + ballastHint,
                ballastPct + "%", status.ballastVolume() + "/" + status.totalInteriorVolume(),
                ballastPct >= 12 && ballastPct <= 28 ? 0xFF7BE38B : 0xFFE6B85C);
        int barX = bCardX + 46;
        int barW = Math.max(24, cardW - 56);
        int barY = cardY + 26;
        g.fill(barX, barY, barX + barW, barY + 5, 0xFF1A2226);
        int idealX0 = barX + Math.round(barW * (12.0F / 40.0F));
        int idealX1 = barX + Math.round(barW * (28.0F / 40.0F));
        g.fill(idealX0, barY, idealX1, barY + 5, 0x334CD980);
        int fillW = Math.min(barW, Math.round(barW * Math.min(40, ballastPct) / 40.0F));
        g.fill(barX, barY, barX + fillW, barY + 5,
                ballastPct >= 12 && ballastPct <= 28 ? 0xFF55D98C : 0xFFE6B85C);
        drawStatCard(g, x0 + 16 + (cardW + gap) * 3, cardY, cardW, cardH, "电力与推进",
                status.powerGenKw() + "/" + status.powerLoadKw() + "kW", "引擎 " + status.engineCount(),
                status.powerGenKw() >= status.powerLoadKw() ? 0xFF7BE38B : 0xFFE6B85C);

        int listY = cardY + cardH + 10;
        int listH = y0 + h - listY - 12;
        g.fill(x0 + 16, listY, x0 + w - 16, listY + listH, t.bgCard);
        frame(g, x0 + 16, listY, w - 32, listH, t.border);
        g.drawString(font, "全部校验项（点击带坐标条目自动跳转聚焦）", x0 + 24, listY + 7, t.textMuted, false);
        String msText = "耗时 " + status.millis() + "ms";
        g.drawString(font, msText, x0 + w - 168 - font.width(msText), listY + 7, t.textMuted, false);
        boolean hasIssues = !status.disconnectedPos().isEmpty() || !status.leakPos().isEmpty();
        drawChip(g, mx, my, x0 + w - 160, listY + 4, 68, 16, "预览修复",
                !ShipyardClient.repairPreviewCells().isEmpty(), hasIssues ? t.cyan : t.textDim);
        drawChip(g, mx, my, x0 + w - 88, listY + 4, 68, 16, "确认修复",
                false, !ShipyardClient.repairPreviewCells().isEmpty() ? 0xFF55D98C : t.textDim);

        int ry = listY + 23;
        String trackedId = ShipyardClient.trackedRequirementId();
        int trackedRing = ShipyardClient.trackedBorderColor();
        int trackedTop = ShipyardClient.trackedGlowTop();
        int trackedBot = ShipyardClient.trackedGlowBottom();
        for (ShipyardValidator.Requirement req : status.requirements()) {
            if (ry + 16 > listY + listH - 4) {
                break;
            }
            boolean isTracked = trackedId != null && trackedId.equals(req.id());
            boolean clickable = req.state() != ShipyardValidator.State.OK || req.target() != null;
            int col = req.state() == ShipyardValidator.State.OK ? 0xFF7BE38B
                    : req.state() == ShipyardValidator.State.WARN ? 0xFFE6B85C : 0xFFE06A5A;
            String mark = isTracked ? "◎" : req.state() == ShipyardValidator.State.OK ? "✓"
                    : req.state() == ShipyardValidator.State.WARN ? "!" : "×";
            boolean hover = clickable && inBox(mx, my, x0 + 22, ry - 2, w - 44, 15);
            if (isTracked) {
                g.fillGradient(x0 + 22, ry - 2, x0 + w - 22, ry + 13, trackedTop, trackedBot);
                frame(g, x0 + 22, ry - 2, w - 44, 15, trackedRing);
            } else if (hover) {
                g.fill(x0 + 22, ry - 2, x0 + w - 22, ry + 13, t.bgHover);
            }
            g.drawString(font, mark, x0 + 26, ry + 1, isTracked ? 0xFFFFD24C : col, false);
            g.drawString(font, req.detail(), x0 + 38, ry + 1, isTracked ? 0xFFFFE57A : col, false);
            if (isTracked) {
                String tag = "◎ 跟踪中（点击取消）";
                g.drawString(font, tag, x0 + w - 26 - font.width(tag), ry + 1, 0xFF3CE8FF, false);
            } else if (clickable) {
                String loc = req.target() != null
                        ? "跟踪并定位 (" + req.target().getX() + "," + req.target().getY() + "," + req.target().getZ() + ") >"
                        : "◎ 点击跟踪并高亮所需方块";
                g.drawString(font, loc, x0 + w - 26 - font.width(loc), ry + 1, hover ? 0xFFFFFFFF : t.cyan, false);
            }
            ry += 17;
        }
    }

    private void drawStatCard(GuiGraphics g, int x, int y, int w, int h,
                              String label, String value, String sub, int valueColor) {
        Theme t = theme();
        g.fill(x, y, x + w, y + h, t.bgCard);
        frame(g, x, y, w, h, t.border);
        g.drawString(font, label, x + 10, y + 8, t.textDim, false);
        g.drawString(font, value, x + 10, y + 24, valueColor, false);
        g.drawString(font, font.plainSubstrByWidth(sub, w - 20), x + 10, y + 41, t.textMuted, false);
    }

    private void drawStatusBar(GuiGraphics g) {
        Theme t = theme();
        int x0 = edgeLeft();
        int y0 = statusY();
        int w = screenDesignW();
        g.fill(x0, y0, x0 + w, y0 + STATUS_H, glassBg());
        g.fill(x0, y0, x0 + w, y0 + 1, t.border);

        int x = x0 + 4;
        String toolBadge = panelsHidden ? "隐藏" : toolLabel(ShipyardClient.toolMode());
        int bw = font.width(toolBadge) + 8;
        g.fill(x, y0 + 2, x + bw, y0 + STATUS_H - 2, t.accent);
        g.drawCenteredString(font, toolBadge, x + bw / 2, y0 + 4, 0xFF111314);
        x += bw + 6;

        String leftInfo;
        int leftColor = t.textMuted;
        if (ShipyardClient.dragActive()) {
            BlockPos a = ShipyardClient.dragAnchor();
            BlockPos b = ShipyardClient.dragCurrent();
            int dw = Math.abs(b.getX() - a.getX()) + 1;
            int dh = Math.abs(b.getY() - a.getY()) + 1;
            int dd = Math.abs(b.getZ() - a.getZ()) + 1;
            byte dMode = ShipyardClient.dragMode();
            int modeLimit = ShipyardShapes.maxVolumeForMode(dMode);
            long count = dMode == ShipyardShapes.MODE_ELLIPSOID
                    ? ShipyardShapes.collectCells(a, b, dMode, ShipyardShapes.MAX_VOLUME).size()
                    : ShipyardShapes.estimateCount(a, b, dMode);
            boolean over = count > modeLimit || count <= 0;
            leftColor = over ? 0xFFFF6060 : 0xFFFFC055;
            leftInfo = "选区 " + dw + "×" + dh + "×" + dd + " = " + count + " 格"
                    + (over ? " (超限>" + modeLimit + ")" : " · 松开确认 · 右键/Esc取消");
        } else {
            BlockPos pos = ShipyardClient.placePos() != null ? ShipyardClient.placePos() : ShipyardClient.target();
            String coord = pos == null ? "--" : pos.getX() + "," + pos.getY() + "," + pos.getZ();
            ShipyardStatusPacket st = ShipyardClient.status();
            String blocks = st == null ? "--" : st.blocks() + "块";
            leftInfo = coord + " | Y=" + ShipyardClient.workPlaneY()
                    + (ShipyardClient.sliceEnabled() ? "(剖)" : "")
                    + " | " + blocks + " | 镜:" + mirrorShortLabel() + " 网:" + gridShortLabel();
        }
        g.drawString(font, leftInfo, x, y0 + 4, leftColor, false);

        String rightHint = "左拖平移 · 中键/轴球旋转 · Q折底栏 · Tab漫游";
        g.drawString(font, rightHint, x0 + w - font.width(rightHint) - 6, y0 + 4, t.textDim, false);
    }

    private void drawHelpModal(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        float openT = ShipyardAnim.easeOutCubic((anim.now() - helpOpenedMs) / 150.0F);
        float scale = 0.95F + 0.05F * openT;
        g.fill(edgeLeft(), edgeTop(), edgeRight(), edgeBottom(), ShipyardAnim.withAlpha(0xA8000000, openT));
        int mw = 460;
        int mh = 286;
        int mx0 = (designWidth() - mw) / 2;
        int my0 = (designHeight() - mh) / 2;
        g.pose().pushPose();
        if (scale < 0.999F) {
            float cx = designWidth() * 0.5F;
            float cy = designHeight() * 0.5F;
            g.pose().translate(cx, cy, 0.0F);
            g.pose().scale(scale, scale, 1.0F);
            g.pose().translate(-cx, -cy, 0.0F);
            RenderSystem.enableBlend();
            ShipyardAnim.setShaderAlpha(openT);
        }
        g.fill(mx0, my0, mx0 + mw, my0 + mh, t.bgGlass | 0xFF000000);
        frame(g, mx0, my0, mw, mh, t.accent);

        g.fill(mx0 + 1, my0 + 1, mx0 + mw - 1, my0 + 28, t.bgCard | 0xFF000000);
        g.drawString(font, "造船厂快捷键与操作速查", mx0 + 12, my0 + 10, t.accent, false);
        drawChip(g, mx, my, mx0 + mw - 28, my0 + 6, 20, 16, "×", false, 0xFFE06A5A);

        String[][] leftCol = {
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_SINGLE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_FILL) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_HOLLOW) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_ELLIPSOID) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_LINE),
                        "单块 / 填充 / 方壳 / 艇壳 / 直线"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_REPLACE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_ERASE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_WIRE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_EYEDROPPER),
                        "替换 / 框删 / 设备连线 / 取色吸管"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.TOOL_COPY) + " / Ctrl+X / Ctrl+V",
                        "框选复制 / 剪切 / 三维粘贴"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.ROTATE_HORIZ) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.ROTATE_VERT),
                        "水平四向旋转 / 上下朝向交替"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.MIRROR) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_GRID),
                        "切换对称镜像 / 网格显示"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.PLANE_DOWN) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.PLANE_UP) + " 或 PgUp/Dn",
                        "升降工作平面 Y"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_SLICE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_COMPARTMENTS) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_DIAGNOSTICS),
                        "Y 剖面 / 舱室着色 / 诊断高亮"},
                {"Ctrl+Z / Ctrl+Y", "撤销 / 重做"}
        };
        String[][] rightCol = {
                {"1 / 2 / 3 / 4", "透视 / 前 / 侧 / 顶视图"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.FOCUS_ISSUE) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.RESET_VIEW),
                        "聚焦准星方块 / 重置相机"},
                {"WASD / Space / Shift", "平移相机焦点 / 升降"},
                {"左键拖 / 中键拖", "平移视口 / 轨道旋转；中键单击吸取"},
                {"Alt + 右键拖拽", "单块模式连续涂抹放置"},
                {"Shift + 左键拖拽", "单块模式快速框选填充"},
                {"方向键 / Enter", "粘贴模式微移 (Shift调Y) / 落地"},
                {ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_DOCK) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_INSPECTOR) + " / "
                        + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_HIDE_UI) + " / Tab",
                        "折底栏 / 折右栏 / 全隐藏 / 漫游"}
        };

        int y = my0 + 40;
        for (int i = 0; i < leftCol.length; i++) {
            g.drawString(font, leftCol[i][0], mx0 + 14, y, t.cyan, false);
            g.drawString(font, leftCol[i][1], mx0 + 14, y + 11, t.textMuted, false);
            g.drawString(font, rightCol[i][0], mx0 + mw / 2 + 8, y, t.cyan, false);
            g.drawString(font, rightCol[i][1], mx0 + mw / 2 + 8, y + 11, t.textMuted, false);
            y += 28;
        }
        drawChip(g, mx, my, mx0 + mw - 74, my0 + mh - 28, 60, 18, "关闭 Esc", false, t.accent);
        g.pose().popPose();
        if (scale < 0.999F) {
            ShipyardAnim.resetShaderColor();
        }
    }

    private void drawChip(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean active, int accent) {
        Theme t = theme();
        boolean hover = inBox(mx, my, x, y, w, h);
        float ht = anim.trackKey(ShipyardAnim.Animator.chipKey(1, x, y, label), hover, 20.0F);
        float pt = anim.trackKey(ShipyardAnim.Animator.chipKey(2, x, y, label), hover && pointerDown, 28.0F);
        ShipyardAnim.drawAnimatedChip(g, font, x, y, w, h, label, active, accent,
                t.bgSlot, t.bgHover, t.accentSoft, t.border, t.borderStrong, t.textMuted, ht, pt);
    }

    private void drawCursorDragRuler(GuiGraphics g, int mx, int my) {
        if (!ShipyardClient.dragActive()) {
            return;
        }
        BlockPos a = ShipyardClient.dragAnchor();
        BlockPos b = ShipyardClient.dragCurrent();
        if (a == null || b == null) {
            return;
        }
        Theme t = theme();
        int dx = Math.abs(b.getX() - a.getX()) + 1;
        int dy = Math.abs(b.getY() - a.getY()) + 1;
        int dz = Math.abs(b.getZ() - a.getZ()) + 1;
        byte mode = ShipyardClient.dragMode();
        long est = ShipyardShapes.estimateCount(a, b, mode);
        int limit = ShipyardShapes.maxVolumeForMode(mode);
        boolean over = est > limit;
        String text = dx + "×" + dy + "×" + dz + " · " + est + "格" + (over ? " (超限!)" : "");
        int tw = font.width(text) + 12;
        int th = 16;
        int x = Math.min(screenDesignW() - tw - 6, mx + 14);
        int y = Math.min(statusY() - th - 6, my + 14);
        g.fill(x, y, x + tw, y + th, 0xEA10171A);
        frame(g, x, y, tw, th, over ? 0xFFE85A4F : t.cyan);
        g.drawString(font, text, x + 6, y + 4, over ? 0xFFFF9A90 : t.text, false);
    }

    private void drawGizmo(GuiGraphics graphics, int mouseX, int mouseY) {
        double[][] axes = gizmoAxes();
        int hover = gizmoAxisAt(mouseX, mouseY);
        int ox = gizmoX();
        int oy = gizmoY();
        boolean inGizmo = Math.hypot(mouseX - ox, mouseY - oy) <= 22.0D;
        boolean activeDrag = gizmoAxis >= 0;
        int[] colors = {0xFFFF5555, 0xFF55FF55, 0xFF5599FF};
        String[] labels = {"X", "Y", "Z"};
        Integer[] order = {0, 1, 2};
        java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> axes[i][3]));

        graphics.fill(ox - 20, oy - 20, ox + 20, oy + 20,
                activeDrag ? 0x981A2428 : inGizmo ? 0x7A141C20 : 0x580A0C0D);
        frame(graphics, ox - 20, oy - 20, 40, 40,
                activeDrag ? theme().accent : inGizmo ? theme().borderStrong : theme().border);
        graphics.fill(ox - 2, oy - 2, ox + 2, oy + 2, activeDrag ? theme().accent : 0xFFFFFFFF);
        for (int idx : order) {
            double projection = axes[idx][2];
            float axisHot = anim.track("gizmoAxis:" + idx, idx == hover || idx == gizmoAxis, 20.0F);
            int color = ShipyardAnim.lerpColor(colors[idx], 0xFFFFFFFF, axisHot);
            if (projection < 0.12D) {
                graphics.fill(ox - 4, oy - 4, ox + 4, oy + 4, color);
                graphics.drawString(font, labels[idx], ox + 7, oy + (idx - 1) * 9, color, false);
                continue;
            }
            double nx = axes[idx][0];
            double ny = axes[idx][1];
            double length = GIZMO_LEN * (0.55D + 0.45D * Math.min(1.0D, projection)) + axisHot * 2.5D;
            // 负半轴淡淡圆点，增强三维球体旋转手感
            int bx = (int) Math.round(ox - nx * (length * 0.55D));
            int by = (int) Math.round(oy - ny * (length * 0.55D));
            graphics.fill(bx - 1, by - 1, bx + 2, by + 2, (colors[idx] & 0x00FFFFFF) | 0x66000000);

            int ex = (int) Math.round(ox + nx * length);
            int ey = (int) Math.round(oy + ny * length);
            drawAxisLine(graphics, ox, oy, ex, ey, color);
            int dotR = axisHot > 0.4F ? 3 : 2;
            graphics.fill(ex - dotR, ey - dotR, ex + dotR + 1, ey + dotR + 1, color);
            int labelX = (int) Math.round(ex + nx * 6.0D) - 2;
            int labelY = (int) Math.round(ey + ny * 6.0D) - 4;
            graphics.drawString(font, labels[idx], labelX, labelY, color, false);
        }
    }

    @Override
    protected void renderOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        if (ShipyardClient.dragActive() && ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD) {
            BlockPos a = ShipyardClient.dragAnchor();
            BlockPos b = ShipyardClient.dragCurrent();
            if (a != null && b != null) {
                int len = 1 + Math.max(Math.abs(b.getX() - a.getX()),
                        Math.max(Math.abs(b.getY() - a.getY()), Math.abs(b.getZ() - a.getZ())));
                String txt = len + " 格";
                int tw = font.width(txt) + 10;
                int bx = Math.max(4, Math.min(width - tw - 4, mouseX - tw / 2));
                int by = Math.max(4, mouseY - 20);
                graphics.fill(bx, by, bx + tw, by + 14, 0xE8121618);
                frame(graphics, bx, by, tw, 14, 0xFFFFD24C);
                graphics.drawCenteredString(font, txt, bx + tw / 2, by + 3, 0xFFFFE67A);
            }
        }
        if (panelsHidden || helpModalOpen || workspaceTab != WorkspaceTab.BUILD) {
            return;
        }
        double mx = designX(mouseX);
        double my = designY(mouseY);

        if (mx >= railX() && mx < railX() + RAIL_W && my >= contentTop() + 2 && my < contentBottom() - 2) {
            ToolItem hovered = toolAtRail(mx, my);
            if (hovered != null) {
                String hk = hovered.hotkey.isEmpty() ? "" : "（" + hovered.hotkey + "）";
                graphics.renderTooltip(font,
                        Component.literal(hovered.label + hk + " · " + hovered.hint),
                        mouseX, mouseY);
                return;
            }
        }

        int x0 = dockLeft();
        int y0 = dockY();
        if (!dockOpen) {
            int qx = x0 + 72;
            if (my >= y0 + 4 && my < y0 + 22 && mx >= qx) {
                int slot = (int) ((mx - qx) / 20);
                if (slot >= 0 && slot < quickBar.size()) {
                    graphics.renderTooltip(font, quickBar.get(slot).icon(), mouseX, mouseY);
                }
            }
            return;
        }

        int palW = dockPaletteW();
        int gridTop = dockGridTop(y0);
        int gridBottom = dockGridBottom(contentBottom());
        if (mx >= x0 + 5 && mx < x0 + palW - 9 && my >= gridTop && my < gridBottom) {
            int cols = dockGridCols(palW);
            int scrollPx = currentPalScrollPx;
        currentPalScrollPx = scrollPx;
            int col = (int) ((mx - (x0 + 5)) / CELL);
            int row = (int) ((my - gridTop + scrollPx) / CELL);
            if (col >= 0 && col < cols && row >= 0) {
                List<ShipyardPalette.Entry> entries = filtered();
                int idx = row * cols + col;
                if (idx >= 0 && idx < entries.size()) {
                    ShipyardPalette.Entry hoveredEntry = entries.get(idx);
                    String trackedId = ShipyardClient.trackedRequirementId();
                    if (trackedId != null && ShipyardPalette.satisfiesRequirement(hoveredEntry.state(), trackedId)) {
                        graphics.renderTooltip(font,
                                Component.literal(hoveredEntry.name() + " · ★ 可满足当前跟踪条件"),
                                mouseX, mouseY);
                    } else {
                        graphics.renderTooltip(font, hoveredEntry.icon(), mouseX, mouseY);
                    }
                }
            }
        }
    }

    private ToolItem toolAtRail(double mx, double my) {
        int x = railX() + (RAIL_W - TOOL_W) / 2;
        if (mx < x || mx >= x + TOOL_W) {
            return null;
        }
        int y = contentTop() + 6 - railScroll + 12;
        for (ToolItem item : TOOLS) {
            if (item.assemblyGroup) {
                continue;
            }
            if (my >= y && my < y + TOOL_H) {
                return item;
            }
            y += TOOL_H + 3;
        }
        y += 7 + 12;
        for (ToolItem item : TOOLS) {
            if (!item.assemblyGroup) {
                continue;
            }
            if (my >= y && my < y + TOOL_H) {
                return item;
            }
            y += TOOL_H + 3;
        }
        return null;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        lastScreenX = (int) mouseX;
        lastScreenY = (int) mouseY;
        super.mouseMoved(designX(mouseX), designY(mouseY));
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        if (ShipyardTransitionOverlay.isActive()) {
            return true;
        }
        pointerDown = true;
        lastScreenX = (int) screenX;
        lastScreenY = (int) screenY;
        double mx = designX(screenX);
        double my = designY(screenY);

        if (helpModalOpen) {
            int mw = 460;
            int mh = 286;
            int mx0 = (designWidth() - mw) / 2;
            int my0 = (designHeight() - mh) / 2;
            if (button == 0 && (inBox(mx, my, mx0 + mw - 28, my0 + 6, 20, 16)
                    || inBox(mx, my, mx0 + mw - 74, my0 + mh - 28, 60, 18)
                    || !inBox(mx, my, mx0, my0, mw, mh))) {
                helpModalOpen = false;
            }
            return true;
        }

        if (ShipyardClient.showOnboarding() && button == 0) {
            int ox = edgeLeft() + 10;
            int oy = contentBottom() - 78;
            if (inBox(mx, my, ox + 150, oy + 4, 46, 14)) {
                ShipyardClient.dismissOnboarding();
                return true;
            }
        }

        if (ShipyardClient.dragActive() && button == 1) {
            ShipyardClient.cancelDrag();
            cutPending = false;
            dragMouseButton = -1;
            return true;
        }

        if (super.mouseClicked(screenX, screenY, button)) {
            return true;
        }

        // 搜索框聚焦时点击框外任意位置先显式失焦并消费本次点击，避免工具键/Ctrl+Z/WASD 被吞或误拆方块。
        if (search != null && search.isFocused()) {
            search.setFocused(false);
            setFocused(null);
            return true;
        }

        if (!panelsHidden && workspaceTab == WorkspaceTab.BUILD && button == 0) {
            if (inspectorOpen && inBox(mx, my, rightPanelX() - RESIZER_W / 2.0, contentTop(), RESIZER_W, contentBottom() - contentTop())) {
                draggingRightResizer = true;
                return true;
            }
            if (dockOpen && inBox(mx, my, dockLeft() + dockPaletteW(), dockY(), RESIZER_W, DOCK_H)) {
                draggingDockResizer = true;
                return true;
            }
        }

        if (button == 0 && (panelsHidden || workspaceTab == WorkspaceTab.BUILD)) {
            int axis = gizmoAxisAt(mx, my);
            if (axis >= 0) {
                gizmoAxis = axis;
                gizmoDragged = false;
                return true;
            }
            if (Math.hypot(mx - gizmoX(), my - gizmoY()) <= 22.0D) {
                // 落在轴球空白处也直接抓取旋转，不漏点
                gizmoAxis = 3;
                gizmoDragged = false;
                return true;
            }
        }

        if (!panelsHidden && button == 0 && handleUiClicks(mx, my)) {
            return true;
        }

        if (overUiScreen(screenX, screenY) || workspaceTab != WorkspaceTab.BUILD) {
            return true;
        }

        ShipyardClient.ToolMode tool = ShipyardClient.toolMode();
        if (button == 0 && tool == ShipyardClient.ToolMode.EYEDROPPER) {
            pickBlock((int) screenX, (int) screenY);
            return true;
        }
        if (button == 0 && (tool == ShipyardClient.ToolMode.BOX_ERASE
                || tool == ShipyardClient.ToolMode.COPY_SELECT
                || tool == ShipyardClient.ToolMode.CUT_SELECT)) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos anchor = ShipyardClient.target() != null
                    ? ShipyardClient.target() : ShipyardClient.placePos();
            if (anchor != null) {
                dragMouseButton = 0;
                cutPending = tool == ShipyardClient.ToolMode.CUT_SELECT;
                ShipyardClient.beginDrag(anchor, tool == ShipyardClient.ToolMode.BOX_ERASE
                        ? ShipyardShapes.MODE_CLEAR : ShipyardShapes.MODE_COPY);
                return true;
            }
        }
        if (button == 0 && tool == ShipyardClient.ToolMode.SINGLE && hasShiftDown()) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos anchor = ShipyardClient.placePos();
            if (anchor != null) {
                dragMouseButton = 0;
                cutPending = false;
                ShipyardClient.beginDrag(anchor, ShipyardShapes.MODE_FILL_SOLID);
                return true;
            }
        }
        if (button == 1 && tool == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos anchor = ShipyardClient.placePos();
            if (anchor != null) {
                sendPaste(anchor.offset(ShipyardClient.pasteNudgeOffset()));
                ShipyardClient.resetPasteNudge();
            }
            return true;
        }
        if (button == 1 && tool == ShipyardClient.ToolMode.WIRE) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos target = ShipyardClient.target();
            if (target != null) {
                BlockPos anchor = ShipyardClient.wireAnchor();
                if (anchor == null) {
                    ShipyardClient.setWireAnchor(target);
                } else {
                    if (!anchor.equals(target)) {
                        ModNetwork.sendToServer(new ShipyardWirePacket(anchor, target));
                    }
                    ShipyardClient.setWireAnchor(null);
                }
            }
            return true;
        }
        if (button == 1 && tool == ShipyardClient.ToolMode.SCAFFOLD) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos anchor = ShipyardClient.placePos();
            if (anchor != null) {
                dragMouseButton = 1;
                cutPending = false;
                ShipyardClient.beginScaffoldDrag(anchor, ShipyardClient.hitDirection());
                return true;
            }
        }
        if (button == 1 && isAreaPlaceTool(tool)) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos anchor = ShipyardClient.placePos();
            if (tool == ShipyardClient.ToolMode.REPLACE) {
                BlockPos target = ShipyardClient.target();
                Minecraft mc = Minecraft.getInstance();
                if (target != null && mc.level != null) {
                    ShipyardClient.setReplaceFilter(mc.level.getBlockState(target));
                    anchor = target;
                } else {
                    ShipyardClient.setReplaceFilter(null);
                }
            }
            if (anchor != null) {
                dragMouseButton = 1;
                cutPending = false;
                ShipyardClient.beginDrag(anchor, shapeModeForTool(tool));
                return true;
            }
        }
        if (button == 0) {
            pressX = (int) mx;
            pressY = (int) my;
            leftPressed = true;
            leftDragged = false;
            leftStartedInWorld = true;
            return true;
        }
        if (button == 2) {
            if (hasAltDown()) {
                ShipyardClient.pickMirrorCenterFromTarget();
                return true;
            }
            cameraDrag = true;
            middlePressed = true;
            middleDragged = false;
            middleStartedInWorld = true;
            middlePressX = (int) mx;
            middlePressY = (int) my;
            return true;
        }
        if (button == 1) {
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            ShipyardPalette.Entry entry = activeEntry(filtered());
            BlockPos place = ShipyardClient.placePos();
            if (tool == ShipyardClient.ToolMode.SINGLE && hasAltDown()) {
                dragPaintActive = true;
                dragPaintStartedBatch = false;
                lastPaintedPos = null;
            }
            if (entry != null && place != null) {
                BlockState rotated = ShipyardClient.applyPlacementRotation(entry.state());
                ModNetwork.sendToServer(ShipyardEditPacket.place(
                        place, rotated, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                if (dragPaintActive) {
                    dragPaintStartedBatch = true;
                    lastPaintedPos = place.immutable();
                }
            }
            return true;
        }
        return false;
    }

    private boolean handleUiClicks(double mx, double my) {
        int x0 = edgeLeft();
        int y0 = topY();
        int w = screenDesignW();
        if (inBox(mx, my, x0, y0, w, TOP_H)) {
            int x = topTabStartX();
            for (WorkspaceTab tab : WorkspaceTab.values()) {
                int tw = topTabWidth(tab);
                if (inBox(mx, my, x, y0 + 3, tw, 19)) {
                    workspaceTab = tab;
                    syncSearchLayout();
                    return true;
                }
                x += tw + 3;
            }
            int manageW = topManageWidth();
            if (inBox(mx, my, x, y0 + 3, manageW, 19)) {
                ShipyardClient.openLibrary();
                return true;
            }
            x += manageW + 3;
            int roamW = topRoamWidth();
            if (inBox(mx, my, x, y0 + 3, roamW, 19)) {
                ShipyardClient.setFirstPersonBuildMode(false);
                ShipyardClient.closeEditor(true);
                return true;
            }
            int vx = x + roamW + 6;
            if (workspaceTab == WorkspaceTab.BUILD) {
                if (inBox(mx, my, vx, y0 + 4, 20, 17)) {
                    ShipyardClient.setViewMode(ShipyardClient.ViewMode.PERSPECTIVE);
                    return true;
                }
                if (inBox(mx, my, vx + 22, y0 + 4, 18, 17)) {
                    ShipyardClient.snapToAxis(2);
                    return true;
                }
                if (inBox(mx, my, vx + 42, y0 + 4, 18, 17)) {
                    ShipyardClient.snapToAxis(0);
                    return true;
                }
                if (inBox(mx, my, vx + 62, y0 + 4, 18, 17)) {
                    ShipyardClient.snapToAxis(1);
                    return true;
                }
                if (inBox(mx, my, vx + 82, y0 + 4, 18, 17)) {
                    ShipyardClient.resetView();
                    return true;
                }
                if (inBox(mx, my, vx + 102, y0 + 4, 18, 17)) {
                    ShipyardClient.fitToShip();
                    return true;
                }
                if (inBox(mx, my, vx + 124, y0 + 4, 52, 17)) {
                    ShipyardClient.clearAllScaffolds();
                    return true;
                }
            }
            int rx = x0 + w - 4 - 56;
            if (inBox(mx, my, rx, y0 + 3, 56, 19)) {
                if (!ShipyardTransitionOverlay.isActive()) {
                    boolean enteringTest = !ShipyardClient.inTest();
                    ShipyardStatePacket st = ShipyardClient.state();
                    if (enteringTest && st != null && st.dirty() && !st.shipId().isEmpty()) {
                        ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardLibraryActionPacket.save(st.shipId()));
                    }
                    ShipyardTransitionOverlay.start(enteringTest);
                    ModNetwork.sendToServer(new ShipyardTestPacket(enteringTest));
                }
                return true;
            }
            rx -= 53;
            if (inBox(mx, my, rx, y0 + 4, 50, 17)) {
                Minecraft.getInstance().setScreen(new ShipyardManualScreen(this));
                return true;
            }
            if (!inspectorOpen && workspaceTab == WorkspaceTab.BUILD) {
                rx -= 38;
                if (inBox(mx, my, rx, y0 + 4, 35, 17)) {
                    inspectorOpen = true;
                    syncSearchLayout();
                    return true;
                }
            }
            rx -= 23;
            if (inBox(mx, my, rx, y0 + 4, 19, 17)) {
                ModNetwork.sendToServer(ShipyardEditPacket.redo());
                return true;
            }
            rx -= 21;
            if (inBox(mx, my, rx, y0 + 4, 19, 17)) {
                ModNetwork.sendToServer(ShipyardEditPacket.undo());
                return true;
            }
            return true;
        }

        if (workspaceTab == WorkspaceTab.COMPONENTS) {
            return handleComponentsClick(mx, my);
        }
        if (workspaceTab == WorkspaceTab.DIAGNOSTICS) {
            return handleDiagnosticsClick(mx, my);
        }
        if (workspaceTab == WorkspaceTab.SETTINGS) {
            return handleSettingsClick(mx, my);
        }

        if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
            int barW = 286;
            int px0 = dockLeft() + (dockW() - barW) / 2;
            int py0 = contentTop() + 6;
            if (inBox(mx, my, px0, py0, barW, 20)) {
                int x = px0 + 4;
                if (inBox(mx, my, x, py0 + 2, 42, 16)) ShipyardClient.rotatePlacement(true);
                else if (inBox(mx, my, x + 45, py0 + 2, 34, 16)) ShipyardClient.rotatePlacement(false);
                else if (inBox(mx, my, x + 82, py0 + 2, 42, 16)) ShipyardClient.flipClipboard(true);
                else if (inBox(mx, my, x + 127, py0 + 2, 42, 16)) ShipyardClient.flipClipboard(false);
                else if (inBox(mx, my, x + 172, py0 + 2, 34, 16)) ShipyardClient.clearClipboard();
                return true;
            }
        } else if (ShipyardClient.trackedRequirement() != null) {
            ShipyardValidator.Requirement tracked = ShipyardClient.trackedRequirement();
            String msg = "◎ 正在跟踪：" + tracked.detail() + " · 下方方块库已圈出可用方块";
            int bw = font.width(msg) + 46;
            int bx0 = dockLeft() + (dockW() - bw) / 2;
            int by0 = contentTop() + 6;
            if (inBox(mx, my, bx0, by0, bw, 19)) {
                if (inBox(mx, my, bx0 + bw - 32, by0 + 2, 28, 15)) {
                    ShipyardClient.clearTrackedRequirement();
                    trackedTabActive = false;
                    paletteScroll = 0;
                    selectFirst();
                } else if (tracked.target() != null) {
                    ShipyardClient.setFocus(tracked.target());
                }
                return true;
            }
        }

        if (inBox(mx, my, railX(), contentTop(), RAIL_W, contentBottom() - contentTop())) {
            ToolItem clicked = toolAtRail(mx, my);
            if (clicked != null) {
                ShipyardClient.setToolMode(clicked.mode);
            }
            return true;
        }

        if (inspectorOpen && inBox(mx, my, rightPanelX(), contentTop(), rightW, contentBottom() - contentTop())) {
            return handleInspectorClick(mx, my);
        }

        if (inBox(mx, my, dockLeft(), dockY(), dockW(), dockHeight())) {
            return handleBottomDockClick(mx, my);
        }

        return inBox(mx, my, edgeLeft(), statusY(), screenDesignW(), STATUS_H);
    }

    private boolean handleSettingsClick(double mx, double my) {
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        if (inBox(mx, my, x0 + w - 96, y0 + 10, 84, 18)) {
            workspaceTab = WorkspaceTab.BUILD;
            syncSearchLayout();
            return true;
        }
        int colGap = 12;
        int colW = (w - 32 - colGap * 2) / 3;
        int cardY = y0 + 38;
        int iw = colW - 20;
        int tw = (iw - 8) / 3;

        // 卡 1：界面外观
        int c1x = x0 + 16;
        int iy = cardY + 40;
        for (int i = 0; i < THEMES.length; i++) {
            if (inBox(mx, my, c1x + 10 + i * (tw + 4), iy, tw, 28)) {
                themeIndex = i;
                ShipyardSettings.setThemeIndex(i);
                return true;
            }
        }
        iy += 52;
        for (int i = 0; i < 3; i++) {
            if (inBox(mx, my, c1x + 10 + i * (tw + 4), iy, tw, 18)) {
                opacityMode = i;
                ShipyardSettings.setOpacityMode(i);
                return true;
            }
        }
        iy += 44;
        if (inBox(mx, my, c1x + 10, iy, iw, 18)) {
            dockOpen = !dockOpen;
            ShipyardSettings.setDockOpen(dockOpen);
            syncSearchLayout();
            return true;
        }
        iy += 22;
        if (inBox(mx, my, c1x + 10, iy, iw, 18)) {
            inspectorOpen = !inspectorOpen;
            ShipyardSettings.setInspectorOpen(inspectorOpen);
            syncSearchLayout();
            return true;
        }
        iy += 22;
        if (inBox(mx, my, c1x + 10, iy, iw, 18)) {
            boolean next = !ShipyardSettings.showBuildLog();
            ShipyardSettings.setShowBuildLog(next);
            ModNetwork.sendToServer(ShipyardEditPacket.setBuildLog(next));
            if (next) {
                dockShowLog = true;
                dockShowClipboard = null;
            } else {
                dockShowLog = false;
            }
            return true;
        }

        // 卡 2：网格与辅助
        int c2x = c1x + colW + colGap;
        iy = cardY + 26;
        if (inBox(mx, my, c2x + 10, iy, iw, 19)) {
            ShipyardClient.cycleGrid();
            return true;
        }
        iy += 42;
        for (int i = 0; i < 3; i++) {
            if (inBox(mx, my, c2x + 10 + i * (tw + 4), iy, tw, 18)) {
                ShipyardClient.setGridIntensity(i);
                return true;
            }
        }
        iy += 44;
        int[] radii = {16, 32, 48};
        for (int i = 0; i < 3; i++) {
            if (inBox(mx, my, c2x + 10 + i * (tw + 4), iy, tw, 18)) {
                ShipyardClient.setGridRadius(radii[i]);
                return true;
            }
        }
        iy += 30;
        if (inBox(mx, my, c2x + 10, iy, iw, 18)) {
            ShipyardClient.toggleRuler();
            return true;
        }
        iy += 22;
        if (inBox(mx, my, c2x + 10, iy, iw, 18)) {
            ShipyardClient.toggleWiring();
            return true;
        }
        iy += 22;
        if (inBox(mx, my, c2x + 10, iy, iw, 18)) {
            ShipyardSettings.setWorld3dAnim(!ShipyardSettings.world3dAnim());
            return true;
        }
        iy += 36;
        int[] cRadii = {6, 10, 14, 18};
        int cw4 = (iw - 9) / 4;
        for (int i = 0; i < 4; i++) {
            if (inBox(mx, my, c2x + 10 + i * (cw4 + 3), iy, cw4, 18)) {
                ShipyardClient.setCursorGridRadius(cRadii[i]);
                return true;
            }
        }

        // 卡 3：船体分析叠加层
        int c3x = c2x + colW + colGap;
        iy = cardY + 26;
        if (inBox(mx, my, c3x + 10, iy, iw, 19)) {
            ShipyardClient.toggleCompartments();
            return true;
        }
        iy += 57;
        if (inBox(mx, my, c3x + 10, iy, iw, 19)) {
            ShipyardClient.toggleDiagnostics();
            return true;
        }
        iy += 43;
        if (inBox(mx, my, c3x + 10, iy, iw, 19)) {
            ShipyardClient.toggleSlice();
            return true;
        }
        iy += 55;
        int fw = (iw - 9) / 4;
        for (int i = 0; i < 4; i++) {
            if (inBox(mx, my, c3x + 10 + i * (fw + 3), iy, fw, 18)) {
                ShipyardSettings.setTestTransitionStyle(i);
                return true;
            }
        }
        iy += 38;
        int minusW = 28;
        int plusW = 28;
        int valW = iw - minusW - plusW - 8;
        int nextLimit = -1;
        if (inBox(mx, my, c3x + 10, iy, minusW, 18)) {
            nextLimit = Math.max(16, ShipyardSettings.undoLimit() - 16);
        } else if (inBox(mx, my, c3x + 10 + minusW + 4, iy, valW, 18)) {
            int[] presets = {32, 64, 128, 256, 512};
            int cur = ShipyardSettings.undoLimit();
            nextLimit = presets[0];
            for (int p : presets) {
                if (p > cur) {
                    nextLimit = p;
                    break;
                }
            }
        } else if (inBox(mx, my, c3x + 10 + minusW + 4 + valW + 4, iy, plusW, 18)) {
            nextLimit = Math.min(512, ShipyardSettings.undoLimit() + 16);
        }
        if (nextLimit > 0) {
            ShipyardSettings.setUndoLimit(nextLimit);
            ModNetwork.sendToServer(ShipyardEditPacket.setUndoLimit(ShipyardSettings.undoLimit()));
            return true;
        }
        return true;
    }

    private boolean handleComponentsClick(double mx, double my) {
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        int h = contentBottom() - y0;
        int listTop = y0 + 44;
        int listBottom = y0 + h - 8;
        if (my < listTop || my >= listBottom) {
            return true;
        }
        List<ShipyardPresets.Preset> presets = ShipyardPresets.all();
        int gap = 12;
        int cardW = (w - 40 - gap) / 2;
        int cardH = 82;
        int startX = x0 + 20;
        int startY = listTop + 2 - componentsScroll;
        for (int i = 0; i < presets.size(); i++) {
            ShipyardPresets.Preset preset = presets.get(i);
            int cx = startX + (i % 2) * (cardW + gap);
            int cy = startY + (i / 2) * (cardH + gap);
            if (preset.custom() && inBox(mx, my, cx + cardW - 24, cy + 6, 18, 15)) {
                ShipyardPresets.deleteCustomPreset(preset);
                ShipyardClient.showToast("已删除自定义预设：" + preset.name());
                return true;
            }
            if (inBox(mx, my, cx, cy, cardW, cardH)) {
                ShipyardClient.loadClipboardEntries(preset.blocks());
                workspaceTab = WorkspaceTab.BUILD;
                syncSearchLayout();
                return true;
            }
        }
        return true;
    }

    private boolean handleDiagnosticsClick(double mx, double my) {
        int x0 = edgeLeft() + 6;
        int y0 = contentTop();
        int w = screenDesignW() - 12;
        if (inBox(mx, my, x0 + w - 368, y0 + 10, 84, 18)) {
            if (minecraft != null && minecraft.player != null && minecraft.player.connection != null) {
                minecraft.player.connection.sendCommand("barotrauma shipyard preset apply");
            }
            return true;
        }
        if (inBox(mx, my, x0 + w - 278, y0 + 10, 84, 18)) {
            if (minecraft != null && minecraft.player != null && minecraft.player.connection != null) {
                minecraft.player.connection.sendCommand("barotrauma shipyard preset capture");
            }
            return true;
        }
        if (inBox(mx, my, x0 + w - 188, y0 + 10, 86, 18)) {
            ShipyardClient.toggleFloodPreview();
            workspaceTab = WorkspaceTab.BUILD;
            syncSearchLayout();
            return true;
        }
        if (inBox(mx, my, x0 + w - 96, y0 + 10, 84, 18)) {
            workspaceTab = WorkspaceTab.BUILD;
            syncSearchLayout();
            return true;
        }
        ShipyardStatusPacket status = ShipyardClient.status();
        if (status != null) {
            int listY = y0 + 38 + 54 + 10;
            if (inBox(mx, my, x0 + w - 160, listY + 4, 68, 16)) {
                ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardRepairPacket.requestPreview());
                workspaceTab = WorkspaceTab.BUILD;
                syncSearchLayout();
                return true;
            }
            if (inBox(mx, my, x0 + w - 88, listY + 4, 68, 16)) {
                BlockState mat = ShipyardClient.selectedEntry() != null
                        ? ShipyardClient.selectedEntry().state()
                        : com.opamb.barotrauma.registry.ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
                ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardRepairPacket.requestApply(mat));
                workspaceTab = WorkspaceTab.BUILD;
                syncSearchLayout();
                return true;
            }
            int ry = listY + 23;
            for (ShipyardValidator.Requirement req : status.requirements()) {
                boolean clickable = req.state() != ShipyardValidator.State.OK || req.target() != null;
                if (clickable && inBox(mx, my, x0 + 22, ry - 2, w - 44, 15)) {
                    onRequirementClicked(req);
                    workspaceTab = WorkspaceTab.BUILD;
                    syncSearchLayout();
                    return true;
                }
                ry += 17;
            }
        }
        return true;
    }

    private boolean handleInspectorClick(double mx, double my) {
        int x0 = rightPanelX();
        int y0 = contentTop();
        int w = rightW;
        if (inBox(mx, my, x0 + w - 30, y0 + 4, 26, 16)) {
            inspectorOpen = false;
            syncSearchLayout();
            return true;
        }
        int bodyTop = y0 + 26;
        if (my < bodyTop) {
            return true;
        }
        int innerX = x0 + 7;
        int innerW = w - 14;
        int cx = innerX + 6;
        int cw = innerW - 12;
        int y = bodyTop + 5 - inspectorScroll + 13;

        ShipyardClient.ToolMode mode = ShipyardClient.toolMode();
        int cy = y + 6;
        if (mode == ShipyardClient.ToolMode.PASTE
                || mode == ShipyardClient.ToolMode.COPY_SELECT
                || mode == ShipyardClient.ToolMode.CUT_SELECT) {
            int half = (cw - 4) / 2;
            if (inBox(mx, my, cx, cy + 14, half, 16)) {
                ShipyardClient.rotatePlacement(true);
                return true;
            }
            if (inBox(mx, my, cx + half + 4, cy + 14, half, 16)) {
                ShipyardClient.rotatePlacement(false);
                return true;
            }
            if (inBox(mx, my, cx, cy + 33, half, 16)) {
                ShipyardClient.flipClipboard(true);
                return true;
            }
            if (inBox(mx, my, cx + half + 4, cy + 33, half, 16)) {
                ShipyardClient.flipClipboard(false);
                return true;
            }
            if (inBox(mx, my, cx + cw - 40, cy + 53, 40, 15)) {
                ShipyardClient.clearClipboard();
                return true;
            }
        } else if (mode == ShipyardClient.ToolMode.SCAFFOLD) {
            if (inBox(mx, my, cx, cy + 45, cw, 18)) {
                ShipyardClient.clearAllScaffolds();
                return true;
            }
        } else if (mode == ShipyardClient.ToolMode.WIRE) {
            if (inBox(mx, my, cx, cy + 15, cw, 17)) {
                ShipyardClient.toggleWiring();
                return true;
            }
            if (inBox(mx, my, cx, cy + 35, cw, 17)) {
                ShipyardClient.autoWireNearestJunction();
                return true;
            }
        } else if (mode == ShipyardClient.ToolMode.REPLACE || mode == ShipyardClient.ToolMode.BOX_ERASE) {
            if (handleMirrorRowClick(mx, my, cx, cy + 30, cw)) {
                return true;
            }
        } else if (mode == ShipyardClient.ToolMode.BOX_FILL || mode == ShipyardClient.ToolMode.BOX_HOLLOW
                || mode == ShipyardClient.ToolMode.ELLIPSOID || mode == ShipyardClient.ToolMode.BOX_WALLS
                || mode == ShipyardClient.ToolMode.LINE) {
            ShipyardClient.ToolMode[] shapes = {
                    ShipyardClient.ToolMode.BOX_FILL,
                    ShipyardClient.ToolMode.BOX_HOLLOW,
                    ShipyardClient.ToolMode.ELLIPSOID,
                    ShipyardClient.ToolMode.BOX_WALLS,
                    ShipyardClient.ToolMode.LINE
            };
            int bw = (cw - 8) / 3;
            for (int i = 0; i < shapes.length; i++) {
                int rx = cx + (i % 3) * (bw + 4);
                int ry = cy + (i / 3) * 18;
                if (inBox(mx, my, rx, ry, bw, 15)) {
                    ShipyardClient.setToolMode(shapes[i]);
                    return true;
                }
            }
            if (handleMirrorRowClick(mx, my, cx, cy + 40, cw)) {
                return true;
            }
        } else {
            if (inBox(mx, my, cx + cw - 92, cy, 28, 15)) {
                ShipyardClient.toggleVerticalFacing();
                return true;
            }
            if (inBox(mx, my, cx + cw - 62, cy, 28, 15)) {
                ShipyardClient.rotatePlacement(false);
                return true;
            }
            if (inBox(mx, my, cx + cw - 32, cy, 32, 15)) {
                ShipyardClient.rotatePlacement(true);
                return true;
            }
            if (handleMirrorRowClick(mx, my, cx, cy + 20, cw)) {
                return true;
            }
        }

        int vpCardTop = y + 92 + 7;
        int vcy = vpCardTop + 5;
        if (inBox(mx, my, cx + cw - 92, vcy, 20, 16)) {
            ShipyardClient.adjustWorkPlane(-1);
            return true;
        }
        if (inBox(mx, my, cx + cw - 70, vcy, 20, 16)) {
            ShipyardClient.adjustWorkPlane(1);
            return true;
        }
        if (inBox(mx, my, cx + cw - 48, vcy, 22, 16)) {
            ShipyardClient.cycleSliceAxis();
            return true;
        }
        if (inBox(mx, my, cx + cw - 24, vcy, 24, 16)) {
            ShipyardClient.toggleSlice();
            return true;
        }
        int r2y = vcy + 20;
        int half = (cw - 4) / 2;
        if (inBox(mx, my, cx, r2y, half, 16)) {
            ShipyardClient.alignWorkPlaneToTarget();
            return true;
        }
        if (inBox(mx, my, cx + half + 4, r2y, half, 16)) {
            int nextMode = (ShipyardClient.mirrorCenterMode() + 1) % 3;
            if (nextMode == 2) {
                ShipyardClient.pickMirrorCenterFromTarget();
            } else {
                ShipyardClient.setMirrorCenterMode(nextMode);
            }
            return true;
        }

        ShipyardStatusPacket status = ShipyardClient.status();
        if (status != null) {
            int valCardTop = vpCardTop + 48 + 7 + 13;
            int ry = valCardTop + 6 + 11 + 7 + 14;
            int maxRows = expandAllChecks ? 10 : 4;
            List<ShipyardValidator.Requirement> shown = visibleRequirements(status);
            int limit = Math.min(maxRows, shown.size());
            for (int i = 0; i < limit; i++) {
                ShipyardValidator.Requirement req = shown.get(i);
                boolean clickable = req.state() != ShipyardValidator.State.OK || req.target() != null;
                if (clickable && inBox(mx, my, cx - 2, ry - 1, cw + 4, 12)) {
                    onRequirementClicked(req);
                    return true;
                }
                ry += 13;
            }
            if (inBox(mx, my, cx - 2, ry - 1, cw + 4, 12)) {
                expandAllChecks = !expandAllChecks;
                return true;
            }
            ry += 16;
            if (inBox(mx, my, cx, ry, cw, 17)) {
                ShipyardClient.focusNextIssue();
                return true;
            }
        }
        return true;
    }

    private boolean handleMirrorRowClick(double mx, double my, int x, int y, int w) {
        if (inBox(mx, my, x, y, 16, 16)) {
            int nextMode = (ShipyardClient.mirrorCenterMode() + 1) % 3;
            if (nextMode == 2) {
                ShipyardClient.pickMirrorCenterFromTarget();
            } else {
                ShipyardClient.setMirrorCenterMode(nextMode);
            }
            ShipyardClient.showToast("镜像中心：" + ShipyardClient.mirrorCenterLabel()
                    + "（Alt+中键可对齐到准星方块）");
            return true;
        }
        int bx = x + 16;
        int bw = (w - 16 - 6) / 3;
        if (inBox(mx, my, bx, y, bw, 16)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_NONE);
            return true;
        }
        if (inBox(mx, my, bx + bw + 3, y, bw, 16)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_X);
            return true;
        }
        if (inBox(mx, my, bx + (bw + 3) * 2, y, bw, 16)) {
            ShipyardClient.setMirrorAxis(ShipyardShapes.MIRROR_Z);
            return true;
        }
        return false;
    }

    private boolean handleBottomDockClick(double mx, double my) {
        int x0 = dockLeft();
        int y0 = dockY();
        int y1 = contentBottom();
        if (!dockOpen) {
            if (inBox(mx, my, x0 + 4, y0 + 4, 62, 18)) {
                dockOpen = true;
                syncSearchLayout();
                return true;
            }
            int qx = x0 + 72;
            if (my >= y0 + 4 && my < y0 + 22 && mx >= qx) {
                int slot = (int) ((mx - qx) / 20);
                if (slot >= 0 && slot < quickBar.size()) {
                    selectPaletteEntry(quickBar.get(slot));
                }
            }
            return true;
        }

        int palW = dockPaletteW();
        int clipX = dockClipX();
        int clipW = dockClipW();
        if (mx < x0 + palW) {
            if (inBox(mx, my, x0 + palW - 22, y0 + 4, 18, 18)) {
                dockOpen = false;
                syncSearchLayout();
                return true;
            }
            int catY = y0 + 24;
            int cx = x0 + 4;
            String trackedId = ShipyardClient.trackedRequirementId();
            if (trackedId != null) {
                int rw = font.width("◎满足条件") + 8;
                if (inBox(mx, my, cx, catY, rw, 13)) {
                    trackedTabActive = true;
                    paletteScroll = 0;
                    selectFirst();
                    return true;
                }
                cx += rw + 2;
            }
            for (ShipyardPalette.Category cat : ShipyardPalette.Category.values()) {
                int cw = font.width(cat.label()) + 8;
                if (inBox(mx, my, cx, catY, cw, 13)) {
                    trackedTabActive = false;
                    category = cat;
                    paletteScroll = 0;
                    selectFirst();
                    return true;
                }
                cx += cw + 2;
            }
            int gridTop = dockGridTop(y0);
            int gridBottom = dockGridBottom(y1);
            if (mx >= x0 + 5 && mx < x0 + palW - 9 && my >= gridTop && my < gridBottom) {
                int cols = dockGridCols(palW);
                int scrollPx = currentPalScrollPx;
        currentPalScrollPx = scrollPx;
                int col = (int) ((mx - (x0 + 5)) / CELL);
                int row = (int) ((my - gridTop + scrollPx) / CELL);
                if (col >= 0 && col < cols && row >= 0) {
                    List<ShipyardPalette.Entry> entries = filtered();
                    int idx = row * cols + col;
                    if (idx >= 0 && idx < entries.size()) {
                        selected = idx;
                        pushQuickBar(entries.get(idx));
                        return true;
                    }
                }
            }
            return true;
        }

        if (mx >= clipX) {
            int chY = y0 + 4;
            if (ShipyardSettings.showBuildLog()) {
                int avail = Math.max(102, clipW - 10);
                int tab1W = Math.min(46, (avail - 6) / 3);
                int tab2W = Math.min(48, (avail - 6) / 3);
                int tab3W = Math.min(46, avail - 6 - tab1W - tab2W);
                if (inBox(mx, my, clipX + 5, chY, tab1W, 15)) {
                    dockShowLog = false;
                    dockShowClipboard = Boolean.FALSE;
                    return true;
                }
                if (inBox(mx, my, clipX + 8 + tab1W, chY, tab2W, 15)) {
                    dockShowLog = false;
                    dockShowClipboard = Boolean.TRUE;
                    return true;
                }
                if (inBox(mx, my, clipX + 11 + tab1W + tab2W, chY, tab3W, 15)) {
                    dockShowLog = true;
                    return true;
                }
            } else {
                if (inBox(mx, my, clipX + 5, chY, 44, 15)) {
                    dockShowLog = false;
                    dockShowClipboard = Boolean.FALSE;
                    return true;
                }
                if (inBox(mx, my, clipX + 52, chY, 46, 15)) {
                    dockShowLog = false;
                    dockShowClipboard = Boolean.TRUE;
                    return true;
                }
            }
            int cbTop = y0 + 22;
            int cbBottom = y1 - 4;
            if (showLogInDock()) {
                int listTop = cbTop + 13;
                int py = listTop - buildLogScroll;
                for (com.opamb.barotrauma.network.ShipyardLogPacket.Entry e : ShipyardClient.buildLog()) {
                    if (my >= listTop && my < cbBottom) {
                        if (!e.undone() && inBox(mx, my, dockRight() - 24, py + 2, 16, 11)) {
                            ModNetwork.sendToServer(ShipyardEditPacket.undoToStep(e.stepNo()));
                            ShipyardClient.showToast("已回滚至 #" + e.stepNo() + " 之前");
                            return true;
                        }
                        if (inBox(mx, my, clipX + 5, py, clipW - 10, 24)) {
                            ShipyardClient.setFocus(e.centerPos());
                            ShipyardClient.showToast("已定位至 #" + e.stepNo() + " " + e.action());
                            return true;
                        }
                    }
                    py += 26;
                }
                return true;
            } else if (!showClipboardInDock()) {
                List<ShipyardPresets.Preset> presets = ShipyardPresets.all();
                int py = cbTop + 2 - clipPresetScroll * 34;
                for (ShipyardPresets.Preset preset : presets) {
                    if (inBox(mx, my, clipX + 5, py, clipW - 10, 30) && my >= cbTop && my < cbBottom) {
                        ShipyardClient.loadClipboardEntries(preset.blocks());
                        dockShowClipboard = Boolean.TRUE;
                        return true;
                    }
                    py += 34;
                }
            } else if (ShipyardClient.hasClipboard()) {
                int ix = clipX + 8;
                int iw = clipW - 16;
                int half = (iw - 4) / 2;
                if (inBox(mx, my, ix, cbTop + 20, half, 17)) {
                    ShipyardClient.setToolMode(ShipyardClient.ToolMode.PASTE);
                    return true;
                }
                if (inBox(mx, my, ix + half + 4, cbTop + 20, half, 17)) {
                    if (ShipyardPresets.saveCurrentClipboardAsPreset()) {
                        dockShowClipboard = Boolean.FALSE;
                        ShipyardClient.showToast("已将当前剪贴板存为我的舱室预设");
                    }
                    return true;
                }
                if (inBox(mx, my, ix, cbTop + 41, half, 17)) {
                    ShipyardClient.rotatePlacement(true);
                    return true;
                }
                if (inBox(mx, my, ix + half + 4, cbTop + 41, half, 17)) {
                    ShipyardClient.clearClipboard();
                    dockShowClipboard = null;
                    return true;
                }
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double screenX, double screenY, int button, double dragX, double dragY) {
        lastScreenX = (int) screenX;
        lastScreenY = (int) screenY;
        double mx = designX(screenX);
        double my = designY(screenY);

        if (draggingRightResizer && button == 0) {
            rightW = Math.max(168, Math.min(260, edgeRight() - (int) Math.round(mx)));
            syncSearchLayout();
            return true;
        }
        if (draggingDockResizer && button == 0) {
            int total = Math.max(1, dockW() - RESIZER_W);
            float ratio = (float) ((mx - dockLeft()) / total);
            dockSplitRatio = Math.max(0.45F, Math.min(0.78F, ratio));
            syncSearchLayout();
            return true;
        }
        if (dragPaintActive && button == 1) {
            if (ShipyardClient.toolMode() != ShipyardClient.ToolMode.SINGLE
                    || workspaceTab != WorkspaceTab.BUILD
                    || overUiScreen((int) screenX, (int) screenY)) {
                dragPaintActive = false;
                dragPaintStartedBatch = false;
                lastPaintedPos = null;
                return true;
            }
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            ShipyardPalette.Entry entry = activeEntry(filtered());
            BlockPos place = ShipyardClient.placePos();
            if (entry != null && place != null && !place.equals(lastPaintedPos)) {
                BlockState rotated = ShipyardClient.applyPlacementRotation(entry.state());
                ModNetwork.sendToServer(dragPaintStartedBatch
                        ? ShipyardEditPacket.placeAppend(
                                place, rotated, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord())
                        : ShipyardEditPacket.place(
                                place, rotated, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                dragPaintStartedBatch = true;
                lastPaintedPos = place.immutable();
            }
            return true;
        }
        if (ShipyardClient.dragActive() && button == dragMouseButton) {
            if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD) {
                ShipyardClient.updateScaffoldDrag((int) screenX, (int) screenY, width, height);
                return true;
            }
            ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
            BlockPos current = ShipyardClient.dragMode() == ShipyardShapes.MODE_CLEAR
                    || ShipyardClient.dragMode() == ShipyardShapes.MODE_COPY
                    ? (ShipyardClient.target() != null ? ShipyardClient.target() : ShipyardClient.placePos())
                    : ShipyardClient.placePos();
            if (current != null) {
                ShipyardClient.updateDrag(current);
            }
            return true;
        }
        if (gizmoAxis >= 0) {
            if (Math.abs(dragX) + Math.abs(dragY) > 0.25D) {
                gizmoDragged = true;
            }
            ShipyardClient.orbitFromGizmo(dragX / uiScale, dragY / uiScale);
            return true;
        }
        if (cameraDrag) {
            if (middlePressed && (Math.abs(mx - middlePressX) > 3 || Math.abs(my - middlePressY) > 3)) {
                middleDragged = true;
            }
            if (middleDragged) {
                if (hasShiftDown()) {
                    ShipyardClient.pan(dragX, dragY);
                } else {
                    ShipyardClient.orbit(dragX, dragY);
                }
            }
            return true;
        }
        if (leftPressed) {
            if (Math.abs(mx - pressX) > 4 || Math.abs(my - pressY) > 4) {
                leftDragged = true;
            }
            if (leftDragged) {
                ShipyardClient.pan(dragX, dragY);
            }
            return true;
        }
        return super.mouseDragged(screenX, screenY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double screenX, double screenY, int button) {
        pointerDown = false;
        if (draggingRightResizer || draggingDockResizer) {
            draggingRightResizer = false;
            draggingDockResizer = false;
            return true;
        }
        if (dragPaintActive && button == 1) {
            dragPaintActive = false;
            dragPaintStartedBatch = false;
            lastPaintedPos = null;
            return true;
        }
        if (ShipyardClient.dragActive() && button == dragMouseButton) {
            if (overUiScreen(screenX, screenY)) {
                ShipyardClient.cancelDrag();
            } else {
                commitDrag();
            }
            dragMouseButton = -1;
            return true;
        }
        if (button == 0 && gizmoAxis >= 0) {
            int axis = gizmoAxis;
            boolean wasDragged = gizmoDragged;
            gizmoAxis = -1;
            gizmoDragged = false;
            if (!wasDragged && axis < 3) {
                ShipyardClient.snapToAxis(axis);
            }
            return true;
        }
        gizmoAxis = -1;
        if (button == 2) {
            cameraDrag = false;
            if (middleStartedInWorld && middlePressed && !middleDragged) {
                pickBlock((int) screenX, (int) screenY);
            }
            middlePressed = false;
            middleDragged = false;
            middleStartedInWorld = false;
            return true;
        }
        cameraDrag = false;
        if (leftStartedInWorld && leftPressed && button == 0) {
            boolean overWorld = !overUiScreen(screenX, screenY);
            boolean wasDragged = leftDragged;
            leftPressed = false;
            leftDragged = false;
            leftStartedInWorld = false;
            if (!wasDragged && overWorld) {
                ShipyardClient.updateTarget((int) screenX, (int) screenY, width, height);
                BlockPos target = ShipyardClient.target();
                if (target != null) {
                    ModNetwork.sendToServer(ShipyardEditPacket.remove(
                            target, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                }
                return true;
            }
        }
        return super.mouseReleased(screenX, screenY, button);
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        if (helpModalOpen) {
            return true;
        }
        double mx = designX(screenX);
        double my = designY(screenY);
        if (!panelsHidden && workspaceTab == WorkspaceTab.BUILD) {
            if (inBox(mx, my, railX(), contentTop(), RAIL_W, contentBottom() - contentTop())) {
                int viewH = contentBottom() - contentTop() - 8;
                int maxScroll = Math.max(0, calcRailTotalHeight() - viewH);
                railScroll = (int) Math.max(0, Math.min(maxScroll, railScroll - Math.signum(delta) * 24));
                return true;
            }
            if (inspectorOpen && inBox(mx, my, rightPanelX(), contentTop() + 24, rightW, contentBottom() - contentTop() - 24)) {
                int viewH = contentBottom() - (contentTop() + 26);
                int maxScroll = Math.max(0, estimateInspectorContentHeight() - viewH);
                inspectorScroll = (int) Math.max(0, Math.min(maxScroll, inspectorScroll - Math.signum(delta) * 20));
                return true;
            }
            if (dockOpen && inBox(mx, my, dockLeft(), dockY(), dockW(), DOCK_H)) {
                if (mx < dockLeft() + dockPaletteW()) {
                    int cols = dockGridCols(dockPaletteW());
                    int viewH = Math.max(CELL, dockGridBottom(contentBottom()) - dockGridTop(dockY()));
                    int totalRows = Math.max(1, (filtered().size() + cols - 1) / cols);
                    int maxScrollPx = Math.max(0, totalRows * CELL - viewH);
                    paletteScroll = (int) Math.max(0, Math.min(maxScrollPx, paletteScroll - Math.signum(delta) * 14));
                    return true;
                }
                if (showLogInDock()) {
                    int viewH = Math.max(24, (contentBottom() - 4) - (dockY() + 35));
                    int maxScroll = Math.max(0, ShipyardClient.buildLog().size() * 26 - viewH);
                    buildLogScroll = (int) Math.max(0, Math.min(maxScroll, buildLogScroll - Math.signum(delta) * 26));
                    return true;
                }
                if (!showClipboardInDock()) {
                    int maxP = Math.max(0, ShipyardPresets.all().size() - 2);
                    clipPresetScroll = (int) Math.max(0, Math.min(maxP, clipPresetScroll - Math.signum(delta)));
                    return true;
                }
                return true;
            }
        }
        if (workspaceTab == WorkspaceTab.COMPONENTS) {
            int y0 = contentTop();
            int h = contentBottom() - y0;
            int viewH = Math.max(40, (y0 + h - 8) - (y0 + 44));
            int rows = (ShipyardPresets.all().size() + 1) / 2;
            int maxScroll = Math.max(0, rows * (82 + 12) + 4 - viewH);
            componentsScroll = (int) Math.max(0, Math.min(maxScroll, componentsScroll - Math.signum(delta) * 28));
            return true;
        }
        if (workspaceTab != WorkspaceTab.BUILD) {
            return true;
        }
        ShipyardClient.zoom(delta);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (ShipyardTransitionOverlay.isActive()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE && ShipyardTransitionOverlay.canEscCancel()) {
                ShipyardTransitionOverlay.cancel();
            }
            return true;
        }
        if (search != null && search.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_TAB || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                search.setFocused(false);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (helpModalOpen) {
                helpModalOpen = false;
                syncSearchLayout();
                return true;
            }
            if (ShipyardClient.dragActive()) {
                ShipyardClient.cancelDrag();
                cutPending = false;
                dragMouseButton = -1;
                return true;
            }
            ShipyardClient.closeEditor(false);
            return true;
        }
        if (helpModalOpen) {
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            ShipyardClient.closeEditor(true);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_HIDE_UI, keyCode)) {
            setPanelsHidden(!panelsHidden);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_DOCK, keyCode)) {
            dockOpen = !dockOpen;
            syncSearchLayout();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_INSPECTOR, keyCode)) {
            inspectorOpen = !inspectorOpen;
            syncSearchLayout();
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Z) {
            ModNetwork.sendToServer(hasShiftDown() ? ShipyardEditPacket.redo() : ShipyardEditPacket.undo());
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_Y) {
            ModNetwork.sendToServer(ShipyardEditPacket.redo());
            return true;
        }
        if (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4) {
            ShipyardClient.setViewMode(switch (keyCode) {
                case GLFW.GLFW_KEY_2 -> ShipyardClient.ViewMode.FRONT;
                case GLFW.GLFW_KEY_3 -> ShipyardClient.ViewMode.SIDE;
                case GLFW.GLFW_KEY_4 -> ShipyardClient.ViewMode.TOP;
                default -> ShipyardClient.ViewMode.PERSPECTIVE;
            });
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_EYEDROPPER, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.EYEDROPPER);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_GRID, keyCode)) {
            ShipyardClient.cycleGrid();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.ROTATE_HORIZ, keyCode)) {
            ShipyardClient.rotatePlacement(!hasShiftDown());
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.ROTATE_VERT, keyCode)) {
            ShipyardClient.toggleVerticalFacing();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.MIRROR, keyCode)) {
            ShipyardClient.cycleMirror();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.FOCUS_ISSUE, keyCode)) {
            ShipyardClient.focusOnHovered();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.RESET_VIEW, keyCode)) {
            ShipyardClient.resetView();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.PLANE_DOWN, keyCode)
                || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            ShipyardClient.adjustWorkPlane(-1);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.PLANE_UP, keyCode)
                || keyCode == GLFW.GLFW_KEY_PAGE_UP) {
            ShipyardClient.adjustWorkPlane(1);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_SINGLE, keyCode) && !hasControlDown()) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.SINGLE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_FILL, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.BOX_FILL);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_HOLLOW, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.BOX_HOLLOW);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_ELLIPSOID, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.ELLIPSOID);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_REPLACE, keyCode) && !hasControlDown()) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.REPLACE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_LINE, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.LINE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_ERASE, keyCode)) {
            ShipyardClient.setToolMode(hasControlDown()
                    ? ShipyardClient.ToolMode.CUT_SELECT : ShipyardClient.ToolMode.BOX_ERASE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_COPY, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.COPY_SELECT);
            return true;
        }
        if (hasControlDown() && keyCode == GLFW.GLFW_KEY_V && ShipyardClient.hasClipboard()) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.PASTE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_DIAGNOSTICS, keyCode)) {
            ShipyardClient.toggleDiagnostics();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_WIRE, keyCode)) {
            ShipyardClient.setToolMode(ShipyardClient.ToolMode.WIRE);
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_SLICE, keyCode)) {
            ShipyardClient.toggleSlice();
            return true;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_COMPARTMENTS, keyCode)) {
            ShipyardClient.toggleCompartments();
            return true;
        }
        if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
            if (keyCode == GLFW.GLFW_KEY_LEFT) {
                ShipyardClient.nudgePaste(-1, 0, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_RIGHT) {
                ShipyardClient.nudgePaste(1, 0, 0);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_UP) {
                ShipyardClient.nudgePaste(0, hasShiftDown() ? 1 : 0, hasShiftDown() ? 0 : -1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_DOWN) {
                ShipyardClient.nudgePaste(0, hasShiftDown() ? -1 : 0, hasShiftDown() ? 0 : 1);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                BlockPos anchor = ShipyardClient.placePos();
                if (anchor != null) {
                    sendPaste(anchor.offset(ShipyardClient.pasteNudgeOffset()));
                    ShipyardClient.resetPasteNudge();
                }
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_W || keyCode == GLFW.GLFW_KEY_S
                || keyCode == GLFW.GLFW_KEY_A || keyCode == GLFW.GLFW_KEY_D
                || keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_LEFT_SHIFT
                || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void tick() {
        super.tick();
        if (search != null) {
            search.tick();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null || helpModalOpen
                || (search != null && search.isFocused() && search.isVisible())) {
            return;
        }
        if (workspaceTab == WorkspaceTab.BUILD) {
            long window = mc.getWindow().getWindow();
            double right = (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_D) ? 1 : 0)
                    - (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_A) ? 1 : 0);
            double forward = (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_W) ? 1 : 0)
                    - (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_S) ? 1 : 0);
            boolean shiftDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
            double up = (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_SPACE) ? 1 : 0)
                    - (!ShipyardClient.dragActive() && shiftDown ? 1 : 0);
            if (right != 0 || forward != 0 || up != 0) {
                double speed = Math.max(0.12D, ShipyardClient.distance() * 0.012D);
                ShipyardClient.moveFocus(right * speed, forward * speed, up * speed);
            }
            boolean overUi = overUiScreen(lastScreenX, lastScreenY);
            ShipyardClient.setPointerOverUi(overUi);
            if (!overUi) {
                ShipyardClient.updateTarget(lastScreenX, lastScreenY, width, height);
            } else if (!ShipyardClient.dragActive()) {
                ShipyardClient.clearTarget();
            }
        }
    }

    private boolean overUiScreen(double screenX, double screenY) {
        double dx = designX(screenX);
        double dy = designY(screenY);
        if (helpModalOpen || workspaceTab != WorkspaceTab.BUILD) {
            return true;
        }
        if (Math.hypot(dx - gizmoX(), dy - gizmoY()) <= 24.0D) {
            return true;
        }
        if (inBox(dx, dy, edgeLeft(), statusY(), screenDesignW(), STATUS_H)) {
            return true;
        }
        if (panelsHidden) {
            return false;
        }
        if (inBox(dx, dy, edgeLeft(), topY(), screenDesignW(), TOP_H)) {
            return true;
        }
        if (inBox(dx, dy, railX(), contentTop(), RAIL_W, contentBottom() - contentTop())) {
            return true;
        }
        if (inspectorOpen && inBox(dx, dy, rightPanelX() - RESIZER_W / 2.0, contentTop(),
                rightW + RESIZER_W / 2.0, contentBottom() - contentTop())) {
            return true;
        }
        if (inBox(dx, dy, dockLeft(), dockY(), dockW(), dockHeight())) {
            return true;
        }
        if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
            int barW = 286;
            int px0 = dockLeft() + (dockW() - barW) / 2;
            if (inBox(dx, dy, px0, contentTop() + 6, barW, 20)) {
                return true;
            }
        } else if (ShipyardClient.trackedRequirement() != null) {
            String msg = "◎ 正在跟踪：" + ShipyardClient.trackedRequirement().detail() + " · 下方方块库已圈出可用方块";
            int bw = font.width(msg) + 46;
            int bx0 = dockLeft() + (dockW() - bw) / 2;
            if (inBox(dx, dy, bx0, contentTop() + 6, bw, 19)) {
                return true;
            }
        }
        return false;
    }

    private void setPanelsHidden(boolean hidden) {
        panelsHidden = hidden;
        syncSearchLayout();
        if (!hidden) {
            ShipyardClient.updateTarget(lastScreenX, lastScreenY, width, height);
        }
    }

    private ShipyardPalette.Entry activeEntry(List<ShipyardPalette.Entry> entries) {
        if (!entries.isEmpty()) {
            return entries.get(Math.min(selected, entries.size() - 1));
        }
        return quickBar.isEmpty() ? null : quickBar.get(0);
    }

    private void onRequirementClicked(ShipyardValidator.Requirement req) {
        if (req.state() != ShipyardValidator.State.OK) {
            boolean nowTracking = ShipyardClient.toggleTrackedRequirement(req.id());
            if (nowTracking) {
                dockOpen = true;
                trackedTabActive = true;
                if (search != null && !search.getValue().isEmpty()) {
                    search.setValue("");
                }
                paletteScroll = 0;
                selected = 0;
                syncSearchLayout();
            } else {
                trackedTabActive = false;
                paletteScroll = 0;
                selectFirst();
            }
        }
        if (req.target() != null) {
            ShipyardClient.setFocus(req.target());
        }
    }

    private List<ShipyardPalette.Entry> filtered() {
        String query = search == null ? "" : search.getValue();
        String trackedId = ShipyardClient.trackedRequirementId();
        if (trackedTabActive && trackedId != null) {
            List<ShipyardPalette.Entry> all = ShipyardPalette.entries(ShipyardPalette.Category.ALL, query);
            List<ShipyardPalette.Entry> matched = new ArrayList<>();
            for (ShipyardPalette.Entry entry : all) {
                if (ShipyardPalette.satisfiesRequirement(entry.state(), trackedId)) {
                    matched.add(entry);
                }
            }
            return matched;
        }
        return ShipyardPalette.entries(category, query);
    }

    private List<ShipyardValidator.Requirement> visibleRequirements(ShipyardStatusPacket status) {
        if (status == null) {
            return List.of();
        }
        if (expandAllChecks) {
            return status.requirements();
        }
        return status.requirements().stream()
                .filter(req -> req.state() != ShipyardValidator.State.OK)
                .toList();
    }

    private void selectPaletteEntry(ShipyardPalette.Entry targetEntry) {
        if (targetEntry == null) {
            return;
        }
        List<ShipyardPalette.Entry> currentList = filtered();
        for (int i = 0; i < currentList.size(); i++) {
            if (currentList.get(i).state().getBlock() == targetEntry.state().getBlock()) {
                selected = i;
                return;
            }
        }
        category = ShipyardPalette.Category.ALL;
        if (search != null && !search.getValue().isEmpty()) {
            search.setValue("");
        }
        List<ShipyardPalette.Entry> all = filtered();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).state().getBlock() == targetEntry.state().getBlock()) {
                selected = i;
                return;
            }
        }
    }

    private void commitDrag() {
        BlockPos anchor = ShipyardClient.dragAnchor();
        BlockPos current = ShipyardClient.dragCurrent();
        byte mode = ShipyardClient.dragMode();
        boolean doCut = cutPending;
        cutPending = false;
        ShipyardClient.cancelDrag();
        if (anchor == null || current == null) {
            return;
        }
        int modeLimit = ShipyardShapes.maxVolumeForMode(mode);
        long count = mode == ShipyardShapes.MODE_ELLIPSOID
                ? ShipyardShapes.collectCells(anchor, current, mode, ShipyardShapes.MAX_VOLUME).size()
                : ShipyardShapes.estimateCount(anchor, current, mode);
        if (count <= 0 || count > modeLimit) {
            return;
        }
        if (mode == ShipyardShapes.MODE_COPY) {
            boolean captured = ShipyardClient.captureClipboard(anchor, current);
            if (captured) {
                ShipyardAnim.triggerBoxVfx(anchor, current, 0xFF9585FF, 240L, false);
            }
            if (captured && doCut) {
                ModNetwork.sendToServer(ShipyardFillPacket.clear(
                        anchor, current, ShipyardShapes.MIRROR_NONE, 0));
                ShipyardAnim.triggerBoxVfx(anchor, current, 0xFFE06A5A, 280L, true);
            }
            return;
        }
        if (mode == ShipyardShapes.MODE_CLEAR) {
            ModNetwork.sendToServer(ShipyardFillPacket.clear(
                    anchor, current, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
            ShipyardAnim.triggerBoxVfx(anchor, current, 0xFFE06A5A, 280L, true);
            return;
        }
        if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD) {
            ModNetwork.sendToServer(ShipyardFillPacket.of(
                    anchor, current, ShipyardShapes.MODE_LINE,
                    ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord(),
                    net.minecraft.world.level.block.Blocks.YELLOW_STAINED_GLASS.defaultBlockState()));
            ShipyardAnim.triggerScaffoldBoxVfx(anchor, current, 0xFFFFD24C, 240L, false);
            return;
        }
        ShipyardPalette.Entry entry = activeEntry(filtered());
        if (entry == null) {
            return;
        }
        BlockState rotated = ShipyardClient.applyPlacementRotation(entry.state());
        if (mode == ShipyardShapes.MODE_REPLACE) {
            if (ShipyardClient.replaceFilter() == null) {
                ShipyardClient.showToast("区域替换需先在源方块上起手拖拽");
                return;
            }
            ModNetwork.sendToServer(ShipyardFillPacket.replace(
                    anchor, current, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord(),
                    rotated, ShipyardClient.replaceFilter()));
            ShipyardAnim.triggerBoxVfx(anchor, current, 0xFF4CD9A0, 280L, true);
            return;
        }
        ModNetwork.sendToServer(ShipyardFillPacket.of(
                anchor, current, mode,
                ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord(), rotated));
        ShipyardAnim.triggerBoxVfx(anchor, current, 0xFF6FD3FF, 280L, true);
    }

    private void sendPaste(BlockPos anchor) {
        List<ShipyardClient.ClipboardBlock> rotated = ShipyardClient.rotatedClipboard();
        if (rotated.isEmpty()) {
            return;
        }
        List<ShipyardPastePacket.Entry> entries = new ArrayList<>(rotated.size());
        for (ShipyardClient.ClipboardBlock block : rotated) {
            net.minecraft.nbt.CompoundTag stTag = NbtUtils.writeBlockState(block.state());
            if (block.beTag() != null && !block.beTag().isEmpty()) {
                net.minecraft.nbt.CompoundTag beCopy = block.beTag().copy();
                // 粘贴副本不能静默沿用源设备的绝对接线盒坐标，避免与原船共用接线盒或在旋转/镜像后错绑。
                beCopy.remove("PowerBox");
                if (!beCopy.isEmpty()) {
                    stTag.put(com.opamb.barotrauma.world.shipyard.ShipyardServer.PASTE_BE_KEY, beCopy);
                }
            }
            entries.add(new ShipyardPastePacket.Entry(block.rel(), stTag));
        }
        ModNetwork.sendToServer(new ShipyardPastePacket(
                anchor, entries, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (ShipyardClient.ClipboardBlock block : rotated) {
            BlockPos p = anchor.offset(block.rel());
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        if (minX <= maxX) {
            ShipyardAnim.triggerBoxVfx(new BlockPos(minX, minY, minZ), new BlockPos(maxX, maxY, maxZ),
                    0xFF9585FF, 320L, true);
        }
    }

    private void pickBlock(int screenX, int screenY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ShipyardClient.updateTarget(screenX, screenY, width, height);
        BlockPos target = ShipyardClient.target();
        if (target == null) {
            return;
        }
        BlockState state = mc.level.getBlockState(target);
        ShipyardClient.syncRotationFromBlock(state);
        category = ShipyardPalette.Category.ALL;
        if (search != null && !search.getValue().isEmpty()) {
            search.setValue("");
        }
        List<ShipyardPalette.Entry> all = ShipyardPalette.entries(category, "");
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).state().getBlock() == state.getBlock()) {
                selected = i;
                pushQuickBar(all.get(i));
                return;
            }
        }
    }

    private static double[][] gizmoAxes() {
        double[][] world = {{1.0D, 0.0D, 0.0D}, {0.0D, 1.0D, 0.0D}, {0.0D, 0.0D, 1.0D}};
        double[][] out = new double[3][];
        for (int i = 0; i < 3; i++) {
            double[] projected = ShipyardClient.projectAxis(world[i][0], world[i][1], world[i][2]);
            double length = projected[2];
            if (length < 1.0E-4D) {
                out[i] = new double[]{0.0D, 0.0D, 0.0D, projected[3]};
            } else {
                out[i] = new double[]{projected[0] / length, projected[1] / length, length, projected[3]};
            }
        }
        return out;
    }

    private int gizmoAxisAt(double mouseX, double mouseY) {
        double[][] axes = gizmoAxes();
        int gx = gizmoX();
        int gy = gizmoY();
        int best = -1;
        double bestDistance = 8.0D;
        for (int i = 0; i < 3; i++) {
            double distance;
            if (axes[i][2] < 0.12D) {
                distance = Math.hypot(mouseX - gx, mouseY - gy);
            } else {
                double length = GIZMO_LEN * (0.55D + 0.45D * Math.min(1.0D, axes[i][2]));
                distance = distanceToSegment(mouseX, mouseY, gx, gy,
                        gx + axes[i][0] * length, gy + axes[i][1] * length);
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private static double distanceToSegment(double px, double py, double x0, double y0, double x1, double y1) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double length = dx * dx + dy * dy;
        if (length == 0.0D) {
            return Math.hypot(px - x0, py - y0);
        }
        double t = Math.max(0.0D, Math.min(1.0D, ((px - x0) * dx + (py - y0) * dy) / length));
        return Math.hypot(px - (x0 + t * dx), py - (y0 + t * dy));
    }

    private static void drawAxisLine(GuiGraphics graphics, int x0, int y0, int x1, int y1, int color) {
        int steps = Math.max(1, Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        for (int i = 0; i <= steps; i++) {
            int x = x0 + Math.round((x1 - x0) * i / (float) steps);
            int y = y0 + Math.round((y1 - y0) * i / (float) steps);
            graphics.fill(x, y, x + 2, y + 2, color);
        }
    }

    private static boolean isAreaPlaceTool(ShipyardClient.ToolMode mode) {
        return mode == ShipyardClient.ToolMode.BOX_FILL
                || mode == ShipyardClient.ToolMode.BOX_HOLLOW
                || mode == ShipyardClient.ToolMode.ELLIPSOID
                || mode == ShipyardClient.ToolMode.BOX_WALLS
                || mode == ShipyardClient.ToolMode.LINE
                || mode == ShipyardClient.ToolMode.REPLACE;
    }

    private static byte shapeModeForTool(ShipyardClient.ToolMode mode) {
        return switch (mode) {
            case BOX_HOLLOW -> ShipyardShapes.MODE_FILL_HOLLOW;
            case ELLIPSOID -> ShipyardShapes.MODE_ELLIPSOID;
            case BOX_WALLS -> ShipyardShapes.MODE_FILL_WALLS;
            case LINE -> ShipyardShapes.MODE_LINE;
            case REPLACE -> ShipyardShapes.MODE_REPLACE;
            case BOX_ERASE -> ShipyardShapes.MODE_CLEAR;
            default -> ShipyardShapes.MODE_FILL_SOLID;
        };
    }

    private static String toolLabel(ShipyardClient.ToolMode mode) {
        return switch (mode) {
            case SINGLE -> "单块";
            case BOX_FILL -> "填充";
            case BOX_HOLLOW -> "方壳";
            case ELLIPSOID -> "艇壳";
            case BOX_WALLS -> "舱壁";
            case LINE -> "直线";
            case REPLACE -> "替换";
            case BOX_ERASE -> "框删";
            case COPY_SELECT -> "复制";
            case CUT_SELECT -> "剪切";
            case PASTE -> "粘贴(" + ShipyardClient.clipboardSize() + ")";
            case WIRE -> "连线";
            case EYEDROPPER -> "吸管";
            case SCAFFOLD -> "脚手架";
        };
    }

    private static String mirrorShortLabel() {
        return switch (ShipyardClient.mirrorAxis()) {
            case ShipyardShapes.MIRROR_X -> "X";
            case ShipyardShapes.MIRROR_Z -> "Z";
            default -> "关";
        };
    }

    private static String gridShortLabel() {
        return switch (ShipyardClient.gridMode()) {
            case OFF -> "关";
            case ALL -> "全";
            case AXES_AND_CURSOR -> "轴+鼠";
        };
    }

    private static boolean inBox(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static boolean inBox(double mouseX, double mouseY, double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static void frame(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }
}
