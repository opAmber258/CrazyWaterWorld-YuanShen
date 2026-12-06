package com.opamb.barotrauma.client;

import net.minecraft.client.gui.GuiGraphics;

/**
 * 造船厂编辑器矢量/像素小图标绘制器（纯 GuiGraphics.fill，无需外部贴图资源，缩放锐利）。
 * 所有图标均在 12×12 设计像素格内居中绘制。
 */
public final class ShipyardIcons {

    private ShipyardIcons() {
    }

    public static void drawTool(GuiGraphics g, ShipyardClient.ToolMode mode, int x, int y, int col, int dim) {
        switch (mode) {
            case SINGLE -> drawCube(g, x, y, col, dim);
            case BOX_FILL -> drawBoxFill(g, x, y, col);
            case BOX_HOLLOW -> drawBoxHollow(g, x, y, col, dim);
            case ELLIPSOID -> drawEllipsoid(g, x, y, col, dim);
            case BOX_WALLS -> drawWalls(g, x, y, col, dim);
            case LINE -> drawLineTool(g, x, y, col);
            case REPLACE -> drawReplace(g, x, y, col, dim);
            case BOX_ERASE -> drawErase(g, x, y, col, dim);
            case COPY_SELECT -> drawCopy(g, x, y, col, dim);
            case CUT_SELECT -> drawCut(g, x, y, col, dim);
            case PASTE -> drawPaste(g, x, y, col, dim);
            case WIRE -> drawWire(g, x, y, col, dim);
            case EYEDROPPER -> drawEyedropper(g, x, y, col, dim);
            case SCAFFOLD -> drawScaffold(g, x, y, col, dim);
        }
    }

    /** 第一人称 8 种工程工具专属图标（12×12 锐利矢量像素风）。 */
    public static void drawFpTool(GuiGraphics g, ShipyardClient.FpTool tool, int x, int y, int col, int dim) {
        if (tool == null) {
            drawCube(g, x, y, col, dim);
            return;
        }
        switch (tool) {
            case SINGLE -> drawCube(g, x, y, col, dim);
            case WAND_EXTRUDE -> drawWand(g, x, y, col, dim);
            case REPLACE_BRUSH -> drawReplace(g, x, y, col, dim);
            case LINE -> drawLineTool(g, x, y, col);
            case BOX_FILL -> drawBoxFill(g, x, y, col);
            case BOX_HOLLOW -> drawBoxHollow(g, x, y, col, dim);
            case BOX_ERASE -> drawErase(g, x, y, col, dim);
            case WIRE -> drawWire(g, x, y, col, dim);
        }
    }

    /** 延展法杖图标：斜向法杖 + 顶部发光星芒 + 外扩角标。 */
    private static void drawWand(GuiGraphics g, int x, int y, int col, int dim) {
        // 法杖杆（左下到右上）
        for (int i = 0; i < 6; i++) {
            g.fill(x + 1 + i, y + 9 - i, x + 3 + i, y + 11 - i, i < 4 ? dim : col);
        }
        // 法杖头部宝石与星芒
        g.fill(x + 7, y + 2, x + 10, y + 5, col);
        g.fill(x + 8, y + 0, x + 9, y + 2, col);
        g.fill(x + 10, y + 3, x + 12, y + 4, col);
        g.fill(x + 5, y + 1, x + 6, y + 2, col);
        g.fill(x + 10, y + 6, x + 11, y + 7, col);
    }

    private static void drawScaffold(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 2, y + 1, x + 4, y + 11, col);
        g.fill(x + 8, y + 1, x + 10, y + 11, col);
        g.fill(x + 2, y + 2, x + 10, y + 4, col);
        g.fill(x + 2, y + 6, x + 10, y + 8, dim);
        g.fill(x + 4, y + 4, x + 6, y + 6, dim);
        g.fill(x + 6, y + 8, x + 8, y + 10, dim);
    }

    public static void drawUndo(GuiGraphics g, int x, int y, int col) {
        // 左弯箭头
        g.fill(x + 2, y + 4, x + 5, y + 5, col);
        g.fill(x + 3, y + 3, x + 5, y + 4, col);
        g.fill(x + 3, y + 5, x + 5, y + 6, col);
        g.fill(x + 4, y + 4, x + 9, y + 5, col);
        g.fill(x + 8, y + 5, x + 10, y + 8, col);
        g.fill(x + 4, y + 8, x + 9, y + 9, col);
    }

    public static void drawRedo(GuiGraphics g, int x, int y, int col) {
        // 右弯箭头
        g.fill(x + 7, y + 4, x + 10, y + 5, col);
        g.fill(x + 7, y + 3, x + 9, y + 4, col);
        g.fill(x + 7, y + 5, x + 9, y + 6, col);
        g.fill(x + 3, y + 4, x + 8, y + 5, col);
        g.fill(x + 2, y + 5, x + 4, y + 8, col);
        g.fill(x + 3, y + 8, x + 8, y + 9, col);
    }

    public static void drawPlay(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 3, y + 2, x + 4, y + 10, col);
        g.fill(x + 4, y + 3, x + 6, y + 9, col);
        g.fill(x + 6, y + 4, x + 8, y + 8, col);
        g.fill(x + 8, y + 5, x + 10, y + 7, col);
    }

    public static void drawSearch(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 3, y + 2, x + 7, y + 3, col);
        g.fill(x + 3, y + 7, x + 7, y + 8, col);
        g.fill(x + 2, y + 3, x + 3, y + 7, col);
        g.fill(x + 7, y + 3, x + 8, y + 7, col);
        g.fill(x + 7, y + 7, x + 9, y + 9, col);
        g.fill(x + 9, y + 9, x + 10, y + 10, col);
    }

    public static void drawGrid(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 2, y + 4, x + 10, y + 5, col);
        g.fill(x + 2, y + 7, x + 10, y + 8, col);
        g.fill(x + 4, y + 2, x + 5, y + 10, col);
        g.fill(x + 7, y + 2, x + 8, y + 10, col);
    }

    public static void drawSlice(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 3, y + 2, x + 9, y + 4, dim);
        g.fill(x + 1, y + 5, x + 11, y + 7, col);
        g.fill(x + 3, y + 8, x + 9, y + 10, col);
    }

    public static void drawCompartment(GuiGraphics g, int x, int y, int col, int blue) {
        g.fill(x + 1, y + 2, x + 11, y + 3, col);
        g.fill(x + 1, y + 9, x + 11, y + 10, col);
        g.fill(x + 1, y + 2, x + 2, y + 10, col);
        g.fill(x + 10, y + 2, x + 11, y + 10, col);
        g.fill(x + 6, y + 2, x + 7, y + 10, col);
        g.fill(x + 2, y + 4, x + 6, y + 9, blue);
    }

    public static void drawGear(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 5, y + 1, x + 7, y + 3, col);
        g.fill(x + 5, y + 9, x + 7, y + 11, col);
        g.fill(x + 1, y + 5, x + 3, y + 7, col);
        g.fill(x + 9, y + 5, x + 11, y + 7, col);
        g.fill(x + 3, y + 3, x + 9, y + 9, col);
        g.fill(x + 5, y + 5, x + 7, y + 7, 0xFF14191A);
    }

    /** 展开的工程说明书小图标（12×12 像素风） */
    public static void drawBook(GuiGraphics g, int x, int y, int col, int accent) {
        g.fill(x + 1, y + 2, x + 6, y + 10, col);
        g.fill(x + 6, y + 2, x + 11, y + 10, col);
        g.fill(x + 2, y + 3, x + 5, y + 9, 0xFF13191B);
        g.fill(x + 7, y + 3, x + 10, y + 9, 0xFF13191B);
        g.fill(x + 5, y + 3, x + 7, y + 10, accent);
        g.fill(x + 3, y + 4, x + 5, y + 5, accent);
        g.fill(x + 3, y + 6, x + 5, y + 7, col);
        g.fill(x + 7, y + 4, x + 9, y + 5, col);
        g.fill(x + 7, y + 6, x + 9, y + 7, accent);
    }

    public static void drawMirror(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 5, y + 1, x + 7, y + 3, col);
        g.fill(x + 5, y + 5, x + 7, y + 7, col);
        g.fill(x + 5, y + 9, x + 7, y + 11, col);
        g.fill(x + 1, y + 4, x + 4, y + 8, dim);
        g.fill(x + 8, y + 4, x + 11, y + 8, col);
    }

    private static void drawCube(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 3, y + 2, x + 9, y + 4, col);
        g.fill(x + 2, y + 4, x + 6, y + 10, dim);
        g.fill(x + 6, y + 4, x + 10, y + 10, col);
        g.fill(x + 5, y + 4, x + 7, y + 10, 0x40000000);
    }

    private static void drawBoxFill(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 2, y + 2, x + 10, y + 10, col);
        g.fill(x + 2, y + 5, x + 10, y + 6, 0x45000000);
        g.fill(x + 5, y + 2, x + 6, y + 10, 0x45000000);
    }

    private static void drawBoxHollow(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 2, y + 2, x + 10, y + 4, col);
        g.fill(x + 2, y + 8, x + 10, y + 10, col);
        g.fill(x + 2, y + 4, x + 4, y + 8, col);
        g.fill(x + 8, y + 4, x + 10, y + 8, col);
        g.fill(x + 4, y + 4, x + 8, y + 8, dim & 0x44FFFFFF);
    }

    private static void drawEllipsoid(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 3, y + 2, x + 9, y + 3, col);
        g.fill(x + 1, y + 4, x + 11, y + 8, col);
        g.fill(x + 3, y + 9, x + 9, y + 10, col);
        g.fill(x + 3, y + 5, x + 9, y + 7, dim);
    }

    private static void drawWalls(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 2, y + 3, x + 4, y + 10, col);
        g.fill(x + 8, y + 3, x + 10, y + 10, col);
        g.fill(x + 4, y + 8, x + 8, y + 10, dim);
        g.fill(x + 4, y + 3, x + 8, y + 4, dim);
    }

    private static void drawLineTool(GuiGraphics g, int x, int y, int col) {
        g.fill(x + 1, y + 8, x + 4, y + 11, col);
        g.fill(x + 8, y + 1, x + 11, y + 4, col);
        for (int i = 0; i < 6; i++) {
            g.fill(x + 3 + i, y + 8 - i, x + 5 + i, y + 9 - i, col);
        }
    }

    private static void drawReplace(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 1, y + 2, x + 6, y + 7, dim);
        g.fill(x + 6, y + 5, x + 11, y + 10, col);
        g.fill(x + 7, y + 2, x + 10, y + 3, col);
        g.fill(x + 2, y + 9, x + 5, y + 10, dim);
    }

    private static void drawErase(GuiGraphics g, int x, int y, int col, int dim) {
        for (int i = 0; i < 8; i++) {
            g.fill(x + 2 + i, y + 2 + i, x + 3 + i, y + 3 + i, col);
            g.fill(x + 9 - i, y + 2 + i, x + 10 - i, y + 3 + i, col);
        }
        g.fill(x + 2, y + 10, x + 10, y + 11, dim);
    }

    private static void drawCopy(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 1, y + 1, x + 7, y + 2, dim);
        g.fill(x + 1, y + 1, x + 2, y + 8, dim);
        g.fill(x + 4, y + 4, x + 10, y + 5, col);
        g.fill(x + 4, y + 10, x + 10, y + 11, col);
        g.fill(x + 4, y + 4, x + 5, y + 11, col);
        g.fill(x + 9, y + 4, x + 10, y + 11, col);
    }

    private static void drawCut(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 2, y + 2, x + 5, y + 5, col);
        g.fill(x + 2, y + 7, x + 5, y + 10, col);
        g.fill(x + 5, y + 5, x + 7, y + 7, dim);
        g.fill(x + 7, y + 3, x + 10, y + 5, col);
        g.fill(x + 7, y + 7, x + 10, y + 9, col);
    }

    private static void drawPaste(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 4, y + 1, x + 8, y + 3, col);
        g.fill(x + 2, y + 2, x + 10, y + 11, dim);
        g.fill(x + 3, y + 3, x + 9, y + 10, 0xFF14191A);
        g.fill(x + 4, y + 5, x + 8, y + 6, col);
        g.fill(x + 4, y + 7, x + 8, y + 8, col);
    }

    private static void drawWire(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 1, y + 2, x + 4, y + 5, col);
        g.fill(x + 8, y + 7, x + 11, y + 10, col);
        g.fill(x + 4, y + 3, x + 7, y + 4, dim);
        g.fill(x + 6, y + 3, x + 7, y + 9, dim);
        g.fill(x + 6, y + 8, x + 8, y + 9, dim);
    }

    private static void drawEyedropper(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 7, y + 1, x + 10, y + 4, col);
        g.fill(x + 5, y + 3, x + 8, y + 6, dim);
        g.fill(x + 3, y + 5, x + 6, y + 8, dim);
        g.fill(x + 1, y + 8, x + 4, y + 11, col);
    }

    /** 建造图标：工程锤与立体方格。 */
    public static void drawBuild(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 2, y + 2, x + 8, y + 5, col);
        g.fill(x + 1, y + 3, x + 3, y + 5, dim);
        g.fill(x + 4, y + 5, x + 6, y + 11, dim);
        g.fill(x + 7, y + 7, x + 11, y + 11, col);
        g.fill(x + 8, y + 8, x + 10, y + 10, dim);
    }

    /** 组件图标：模块化 2×2 舱室方阵。 */
    public static void drawComponents(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 1, y + 1, x + 5, y + 5, col);
        g.fill(x + 7, y + 1, x + 11, y + 5, dim);
        g.fill(x + 1, y + 7, x + 5, y + 11, dim);
        g.fill(x + 7, y + 7, x + 11, y + 11, col);
        g.fill(x + 5, y + 3, x + 7, y + 4, col);
        g.fill(x + 3, y + 5, x + 4, y + 7, col);
    }

    /** 船只管理图标：潜艇艇体剪影（指挥塔 + 流线船身 + 尾翼）。 */
    public static void drawShipManage(GuiGraphics g, int x, int y, int col, int dim) {
        g.fill(x + 5, y + 2, x + 8, y + 5, col);
        g.fill(x + 6, y + 1, x + 7, y + 2, dim);
        g.fill(x + 2, y + 5, x + 10, y + 9, col);
        g.fill(x + 1, y + 6, x + 2, y + 8, dim);
        g.fill(x + 10, y + 6, x + 11, y + 8, dim);
        g.fill(x + 1, y + 4, x + 2, y + 6, col);
        g.fill(x + 4, y + 6, x + 6, y + 8, dim);
    }

    /** 漫游图标：第一人称视角准星与前进方向箭头。 */
    public static void drawRoam(GuiGraphics g, int x, int y, int col, int dim) {
        // 视角外框角标
        g.fill(x + 1, y + 1, x + 4, y + 2, dim);
        g.fill(x + 1, y + 1, x + 2, y + 4, dim);
        g.fill(x + 8, y + 1, x + 11, y + 2, dim);
        g.fill(x + 10, y + 1, x + 11, y + 4, dim);
        g.fill(x + 1, y + 10, x + 4, y + 11, dim);
        g.fill(x + 1, y + 8, x + 2, y + 11, dim);
        g.fill(x + 8, y + 10, x + 11, y + 11, dim);
        g.fill(x + 10, y + 8, x + 11, y + 11, dim);
        // 中心向前的双层漫游箭头
        g.fill(x + 5, y + 3, x + 7, y + 5, col);
        g.fill(x + 4, y + 5, x + 8, y + 7, col);
        g.fill(x + 3, y + 7, x + 5, y + 9, col);
        g.fill(x + 7, y + 7, x + 9, y + 9, col);
    }
}
