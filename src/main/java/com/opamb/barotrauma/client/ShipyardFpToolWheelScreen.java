package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * 第一人称长按 G 键弹出的圆形辐射工具轮盘（继承 ScaledScreen）：
 * 按住 G 拖动指针至任意扇区松手即刻切换工具，带平滑弹性展开、扇区外扩缓动与滚轮调参。
 */
public final class ShipyardFpToolWheelScreen extends ScaledScreen {

    private static final int PANEL_W = 368;
    private static final int PANEL_H = 304;

    private static final float CX = PANEL_W * 0.5F;
    private static final float CY = 136.0F;
    private static final float INNER_R = 44.0F;
    private static final float OUTER_R = 116.0F;
    private static final float DEADZONE_R = 26.0F;
    private static final float GAP_RAD = 0.028F;
    private static final int ARC_STEPS = 8;

    private static final int BG_CARD = 0xE2121A1D;
    private static final int BG_SLOT = 0xDC1B2528;
    private static final int BG_HOVER = 0xEC27363B;
    private static final int BORDER = 0xFF2E3F41;
    private static final int BORDER_STRONG = 0xFF546D70;
    private static final int TEXT = 0xFFEAEFE9;
    private static final int TEXT_MUTED = 0xFFACB8B2;
    private static final int TEXT_DIM = 0xFF7D8B85;
    private static final int CYAN = 0xFF6FD3FF;
    private static final int GREEN = 0xFF55D98C;
    private static final int GOLD = 0xFFFFD24C;

    private static final long TAP_THRESHOLD_MS = 200L;

    private boolean pinnedOpen;
    private final long openedAtMs;
    private long lastFrameMs;
    private final float[] sectorHover = new float[ShipyardClient.FpTool.values().length];
    private int hoveredIndex = -1;
    private boolean releasedHandled;

    public ShipyardFpToolWheelScreen() {
        this(true);
    }

    public ShipyardFpToolWheelScreen(boolean holdToRelease) {
        super(Component.literal("第一人称工程轮盘"), PANEL_W, PANEL_H);
        this.pinnedOpen = !holdToRelease;
        this.openedAtMs = System.currentTimeMillis();
        this.lastFrameMs = this.openedAtMs;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected long fadeDurationMs() {
        return 0L;
    }

    @Override
    public void renderBackground(GuiGraphics g) {
        // 轻量半透明压暗，保留第一人称 3D 视野通透感
        float openT = Mth.clamp((System.currentTimeMillis() - openedAtMs) / 140.0F, 0.0F, 1.0F);
        int a = Math.round(0x46 * easeOutCubic(openT));
        g.fill(0, 0, width, height, a << 24);
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mx, int my, float partialTick) {
        long now = System.currentTimeMillis();
        float dt = Mth.clamp((now - lastFrameMs) / 1000.0F, 0.001F, 0.06F);
        lastFrameMs = now;

        float openT = Mth.clamp((now - openedAtMs) / 155.0F, 0.0F, 1.0F);
        float alpha = easeOutCubic(openT);
        float radiusScale = 0.62F + 0.38F * easeOutBack(openT);

        ShipyardClient.FpTool[] tools = ShipyardClient.FpTool.values();
        int count = tools.length;
        float stepAngle = (float) (Math.PI * 2.0D / count);

        // 计算鼠标相对轮盘中心的极坐标，定位悬停扇区
        float dx = mx - CX;
        float dy = my - CY;
        float dist = (float) Math.hypot(dx, dy);
        boolean overBottomBar = my >= 262;
        if (!overBottomBar && dist >= DEADZONE_R * radiusScale && dist <= (OUTER_R + 42.0F)) {
            double ang = Math.atan2(dy, dx) + Math.PI * 0.5D + stepAngle * 0.5D;
            while (ang < 0.0D) {
                ang += Math.PI * 2.0D;
            }
            while (ang >= Math.PI * 2.0D) {
                ang -= Math.PI * 2.0D;
            }
            hoveredIndex = Mth.clamp((int) (ang / stepAngle), 0, count - 1);
        } else {
            hoveredIndex = -1;
        }

        // 自适应短按/长按：松开 G 键时，若指向扇区则立刻切换并关闭；若在中心短按（≤200ms）则锁定常驻；长按未选则关闭
        if (!pinnedOpen && !releasedHandled && now - openedAtMs > 25L) {
            Minecraft mc = Minecraft.getInstance();
            int gKey = ShipyardKeybinds.key(ShipyardKeybinds.Action.TOGGLE_GRID);
            if (mc.getWindow() != null
                    && GLFW.glfwGetKey(mc.getWindow().getWindow(), gKey) == GLFW.GLFW_RELEASE) {
                handleHoldRelease(tools, now);
                if (releasedHandled) {
                    return;
                }
            }
        }

        // 平滑更新各扇区外扩动画
        float lerpRate = 1.0F - (float) Math.exp(-dt * 20.0F);
        for (int i = 0; i < count; i++) {
            float target = i == hoveredIndex ? 1.0F : 0.0F;
            sectorHover[i] += (target - sectorHover[i]) * lerpRate;
        }

        Matrix4f mat = g.pose().last().pose();
        ShipyardClient.FpTool activeTool = ShipyardClient.fpTool();
        boolean build = ShipyardClient.firstPersonBuildMode();

        // 1. 绘制 8 个圆环扇区 + 高亮外弧 + 中心圆盘
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        BufferBuilder buf = Tesselator.getInstance().getBuilder();
        buf.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

        // 外缘柔光底环
        drawAnnulus(buf, mat, CX, CY,
                (INNER_R - 2.0F) * radiusScale, (OUTER_R + 3.0F) * radiusScale,
                0.0F, (float) (Math.PI * 2.0D), 48,
                scaleAlpha(0x52090F12, alpha));

        for (int i = 0; i < count; i++) {
            ShipyardClient.FpTool t = tools[i];
            boolean isActive = build && activeTool == t;
            float h = sectorHover[i];

            float mid = -((float) Math.PI * 0.5F) + i * stepAngle;
            float a0 = mid - stepAngle * 0.5F + GAP_RAD;
            float a1 = mid + stepAngle * 0.5F - GAP_RAD;
            float rIn = (INNER_R + 2.0F * h) * radiusScale;
            float rOut = (OUTER_R + 9.0F * h) * radiusScale;

            int baseFill = isActive ? 0xE61C2B2F : 0xD811181B;
            int hoverFill = mixRgbWithAlpha(0xEC1A2428, t.color, 0.34F);
            int fillCol = scaleAlpha(ShipyardClient.lerpColor(baseFill, hoverFill, h), alpha);
            drawAnnulus(buf, mat, CX, CY, rIn, rOut, a0, a1, ARC_STEPS, fillCol);

            // 扇区外缘色条（悬停或当前使用高亮加粗）
            float rimThick = (isActive ? 3.5F : 2.0F) + 2.5F * h;
            int rimCol = scaleAlpha(
                    ShipyardClient.lerpColor(isActive ? t.color : 0x99384D50, t.color, Math.max(h, isActive ? 1.0F : 0.0F)),
                    alpha);
            drawAnnulus(buf, mat, CX, CY, rOut - rimThick, rOut, a0, a1, ARC_STEPS, rimCol);

            // 悬停时内缘也补一条细亮弧
            if (h > 0.05F) {
                int inCol = scaleAlpha(withAlpha(t.color, Math.round(210 * h)), alpha);
                drawAnnulus(buf, mat, CX, CY, rIn, rIn + 2.2F, a0, a1, ARC_STEPS, inCol);
            }
        }

        // 中心圆盘底与外框环
        ShipyardClient.FpTool focusTool = hoveredIndex >= 0 ? tools[hoveredIndex] : activeTool;
        int hubAccent = hoveredIndex >= 0 ? focusTool.color : (build ? activeTool.color : 0xFF7B8B9E);
        drawDisc(buf, mat, CX, CY, (INNER_R - 4.0F) * radiusScale, 36, scaleAlpha(0xEE0D1316, alpha));
        drawAnnulus(buf, mat, CX, CY,
                (INNER_R - 5.6F) * radiusScale, (INNER_R - 3.6F) * radiusScale,
                0.0F, (float) (Math.PI * 2.0D), 36, scaleAlpha(hubAccent, alpha));

        // 方向指示小弧（指向鼠标所在扇区）
        if (hoveredIndex >= 0) {
            float mid = -((float) Math.PI * 0.5F) + hoveredIndex * stepAngle;
            drawAnnulus(buf, mat, CX, CY,
                    (INNER_R - 8.0F) * radiusScale, (INNER_R - 3.5F) * radiusScale,
                    mid - 0.30F, mid + 0.30F, 8, scaleAlpha(0xFFFFFFFF, alpha));
        }

        BufferUploader.drawWithShader(buf.end());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        // 2. 绘制各扇区专属工具图标与短标签
        for (int i = 0; i < count; i++) {
            ShipyardClient.FpTool t = tools[i];
            boolean isActive = build && activeTool == t;
            float h = sectorHover[i];
            float mid = -((float) Math.PI * 0.5F) + i * stepAngle;
            float iconR = (INNER_R + (OUTER_R - INNER_R) * 0.50F + 6.5F * h) * radiusScale;
            int ix = Math.round(CX + (float) Math.cos(mid) * iconR);
            int iy = Math.round(CY + (float) Math.sin(mid) * iconR);

            int iconCol = scaleAlpha(
                    ShipyardClient.lerpColor(isActive ? t.color : 0xFFD4DDD9, 0xFFFFFFFF, h * 0.85F), alpha);
            int iconDim = scaleAlpha(
                    ShipyardClient.lerpColor(0xFF6B8082, t.color, Math.max(h, isActive ? 0.65F : 0.0F)), alpha);
            ShipyardIcons.drawFpTool(g, t, ix - 6, iy - 11, iconCol, iconDim);

            int txtCol = scaleAlpha(
                    ShipyardClient.lerpColor(isActive ? t.color : TEXT_MUTED, 0xFFFFFFFF, h), alpha);
            g.drawCenteredString(font, t.label, ix, iy + 3, txtCol);
        }

        // 3. 绘制中心圆盘信息
        int hubX = Math.round(CX);
        int hubY = Math.round(CY);
        ShipyardIcons.drawFpTool(g, focusTool, hubX - 6, hubY - 22,
                scaleAlpha(hubAccent, alpha), scaleAlpha(TEXT_DIM, alpha));
        String hubTitle = hoveredIndex >= 0 ? focusTool.label : (build ? activeTool.label : "交互模式");
        g.drawCenteredString(font, hubTitle, hubX, hubY - 6, scaleAlpha(0xFFFFFFFF, alpha));
        String hubSub = hoveredIndex >= 0
                ? (!pinnedOpen ? "松手切换" : "点击切换")
                : ShipyardClient.fpParamBadge();
        g.drawCenteredString(font, hubSub, hubX, hubY + 6, scaleAlpha(hubAccent, alpha));
        String hubHint = hoveredIndex >= 0 ? "[" + focusTool.keyHint + "]" : (!pinnedOpen ? "短按常驻" : "G/Esc 关");
        g.drawCenteredString(font, hubHint, hubX, hubY + 17, scaleAlpha(TEXT_DIM, alpha));

        // 顶部一行悬停工具详细说明
        String descText = hoveredIndex >= 0
                ? focusTool.label + " · " + focusTool.desc
                : (!pinnedOpen ? "拖到扇区松开 G 立即切换 · 轻按 G 保持打开 · 滚轮调参" : "点击扇区切换工具或底部开关 · 滚轮调参 · G/Esc 关闭");
        int dw = font.width(descText) + 16;
        int dx0 = Math.round(CX) - dw / 2;
        g.fill(dx0, 4, dx0 + dw, 18, scaleAlpha(BG_CARD, alpha));
        frame(g, dx0, 4, dw, 14, scaleAlpha(hoveredIndex >= 0 ? focusTool.color : BORDER, alpha));
        g.drawCenteredString(font, descText, Math.round(CX), 7, scaleAlpha(TEXT, alpha));

        // 4. 底部紧凑工程快捷条（镜像 / 镜心 / 凌空 / 自动配电 / 清脚手架 / 纯漫游）
        int barY = 266;
        int barX = 10;
        int barW = PANEL_W - 20;
        g.fill(barX, barY, barX + barW, barY + 26, scaleAlpha(BG_CARD, alpha));
        frame(g, barX, barY, barW, 26, scaleAlpha(BORDER, alpha));

        int ix = barX + 5;
        int iw = barW - 10;
        int chipW = (iw - 20) / 6;
        int cy = barY + 4;
        String mirrorTxt = switch (ShipyardClient.mirrorAxis()) {
            case ShipyardShapes.MIRROR_X -> "镜:X轴";
            case ShipyardShapes.MIRROR_Z -> "镜:Z轴";
            default -> "镜:关";
        };
        drawChip(g, mx, my, ix, cy, chipW, 18, mirrorTxt,
                ShipyardClient.mirrorAxis() != ShipyardShapes.MIRROR_NONE, CYAN, alpha);
        drawChip(g, mx, my, ix + (chipW + 4), cy, chipW, 18, "设镜心",
                ShipyardClient.mirrorCenterMode() == 2, CYAN, alpha);
        drawChip(g, mx, my, ix + (chipW + 4) * 2, cy, chipW, 18,
                "凌空:" + (ShipyardClient.fpAirPlace() ? "开" : "关"),
                ShipyardClient.fpAirPlace(), GREEN, alpha);
        drawChip(g, mx, my, ix + (chipW + 4) * 3, cy, chipW, 18, "自动配电", false, CYAN, alpha);
        drawChip(g, mx, my, ix + (chipW + 4) * 4, cy, chipW, 18, "清脚手架", false, GOLD, alpha);
        drawChip(g, mx, my, ix + (chipW + 4) * 5, cy, chipW, 18, build ? "交互模式" : "回建造",
                !build, 0xFF34C8AD, alpha);
    }

    private void handleHoldRelease(ShipyardClient.FpTool[] tools, long now) {
        if (hoveredIndex >= 0 && hoveredIndex < tools.length) {
            commitAndClose(tools);
            return;
        }
        if (now - openedAtMs <= TAP_THRESHOLD_MS) {
            pinnedOpen = true;
            return;
        }
        releasedHandled = true;
        onClose();
    }

    private void commitAndClose(ShipyardClient.FpTool[] tools) {
        releasedHandled = true;
        if (hoveredIndex >= 0 && hoveredIndex < tools.length) {
            ShipyardClient.FpTool chosen = tools[hoveredIndex];
            ShipyardClient.setFpTool(chosen);
            ShipyardClient.showToast("已切换：" + chosen.label + "（" + chosen.desc + "）");
        }
        onClose();
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!pinnedOpen && !releasedHandled
                && ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_GRID, keyCode)) {
            handleHoldRelease(ShipyardClient.FpTool.values(), System.currentTimeMillis());
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        if (button != 0) {
            onClose();
            return true;
        }
        double mx = designX(screenX);
        double my = designY(screenY);

        // 底部快捷栏点击
        int barY = 266;
        int barX = 10;
        int barW = PANEL_W - 20;
        int ix = barX + 5;
        int iw = barW - 10;
        int chipW = (iw - 20) / 6;
        int cy = barY + 4;
        if (inBox(mx, my, ix, cy, chipW, 18)) {
            ShipyardClient.cycleMirror();
            return true;
        }
        if (inBox(mx, my, ix + (chipW + 4), cy, chipW, 18)) {
            ShipyardClient.updateFirstPersonTarget();
            ShipyardClient.pickMirrorCenterFromTarget();
            return true;
        }
        if (inBox(mx, my, ix + (chipW + 4) * 2, cy, chipW, 18)) {
            ShipyardClient.toggleFpAirPlace();
            return true;
        }
        if (inBox(mx, my, ix + (chipW + 4) * 3, cy, chipW, 18)) {
            ShipyardClient.autoWireNearestJunction();
            onClose();
            return true;
        }
        if (inBox(mx, my, ix + (chipW + 4) * 4, cy, chipW, 18)) {
            ShipyardClient.clearAllScaffolds();
            onClose();
            return true;
        }
        if (inBox(mx, my, ix + (chipW + 4) * 5, cy, chipW, 18)) {
            ShipyardClient.toggleFirstPersonBuildMode();
            onClose();
            return true;
        }

        // 点击轮盘扇区直接选中并关闭
        ShipyardClient.FpTool[] tools = ShipyardClient.FpTool.values();
        if (hoveredIndex >= 0 && hoveredIndex < tools.length) {
            commitAndClose(tools);
            return true;
        }
        onClose();
        return true;
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        if (delta != 0.0D) {
            ShipyardClient.adjustFpParam(delta > 0.0D ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(screenX, screenY, delta);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            releasedHandled = true;
            onClose();
            return true;
        }
        if (pinnedOpen && ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_GRID, keyCode)) {
            onClose();
            return true;
        }
        ShipyardClient.FpTool mapped = mapToolKey(keyCode);
        if (mapped != null) {
            releasedHandled = true;
            ShipyardClient.setFpTool(mapped);
            ShipyardClient.showToast("已切换：" + mapped.label + "（" + mapped.desc + "）");
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static ShipyardClient.FpTool mapToolKey(int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_Z) {
            return ShipyardClient.FpTool.WAND_EXTRUDE;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_SINGLE, keyCode)) {
            return ShipyardClient.FpTool.SINGLE;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_REPLACE, keyCode)) {
            return ShipyardClient.FpTool.REPLACE_BRUSH;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_LINE, keyCode)) {
            return ShipyardClient.FpTool.LINE;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_FILL, keyCode)) {
            return ShipyardClient.FpTool.BOX_FILL;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_HOLLOW, keyCode)) {
            return ShipyardClient.FpTool.BOX_HOLLOW;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_ERASE, keyCode)) {
            return ShipyardClient.FpTool.BOX_ERASE;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_WIRE, keyCode)) {
            return ShipyardClient.FpTool.WIRE;
        }
        return null;
    }

    private void drawChip(GuiGraphics g, int mx, int my, int x, int y, int w, int h,
                          String label, boolean active, int accent, float alpha) {
        boolean hover = inBox(mx, my, x, y, w, h);
        int bg = active ? ((accent & 0x00FFFFFF) | 0x3C000000) : hover ? BG_HOVER : BG_SLOT;
        g.fill(x, y, x + w, y + h, scaleAlpha(bg, alpha));
        frame(g, x, y, w, h, scaleAlpha(active ? accent : hover ? BORDER_STRONG : BORDER, alpha));
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2,
                scaleAlpha(active ? accent : TEXT_MUTED, alpha));
    }

    private static void drawAnnulus(BufferBuilder buf, Matrix4f mat,
                                    float cx, float cy, float r0, float r1,
                                    float a0, float a1, int steps, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float da = (a1 - a0) / steps;
        for (int i = 0; i < steps; i++) {
            float t0 = a0 + i * da;
            float t1 = t0 + da;
            float c0 = (float) Math.cos(t0);
            float s0 = (float) Math.sin(t0);
            float c1 = (float) Math.cos(t1);
            float s1 = (float) Math.sin(t1);
            float ix0 = cx + c0 * r0;
            float iy0 = cy + s0 * r0;
            float ox0 = cx + c0 * r1;
            float oy0 = cy + s0 * r1;
            float ix1 = cx + c1 * r0;
            float iy1 = cy + s1 * r0;
            float ox1 = cx + c1 * r1;
            float oy1 = cy + s1 * r1;
            buf.vertex(mat, ix0, iy0, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, ox0, oy0, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, ox1, oy1, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, ix0, iy0, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, ox1, oy1, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, ix1, iy1, 0.0F).color(r, g, b, a).endVertex();
        }
    }

    private static void drawDisc(BufferBuilder buf, Matrix4f mat,
                                 float cx, float cy, float radius, int steps, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float da = (float) (Math.PI * 2.0D / steps);
        for (int i = 0; i < steps; i++) {
            float t0 = i * da;
            float t1 = t0 + da;
            buf.vertex(mat, cx, cy, 0.0F).color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + (float) Math.cos(t0) * radius, cy + (float) Math.sin(t0) * radius, 0.0F)
                    .color(r, g, b, a).endVertex();
            buf.vertex(mat, cx + (float) Math.cos(t1) * radius, cy + (float) Math.sin(t1) * radius, 0.0F)
                    .color(r, g, b, a).endVertex();
        }
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - inv * inv * inv;
    }

    private static float easeOutBack(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F) - 1.0F;
        float c = 1.35F;
        return 1.0F + (c + 1.0F) * x * x * x + c * x * x;
    }

    private static int scaleAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Mth.clamp(factor, 0.0F, 1.0F));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    private static int withAlpha(int argb, int alpha) {
        return (Mth.clamp(alpha, 0, 255) << 24) | (argb & 0x00FFFFFF);
    }

    private static int mixRgbWithAlpha(int baseArgb, int tintArgb, float t) {
        int a = (baseArgb >>> 24) & 0xFF;
        int mixed = ShipyardClient.lerpColor(baseArgb, tintArgb, t);
        return (a << 24) | (mixed & 0x00FFFFFF);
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
