package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 试航 / 返航全屏转场叠加层：
 * 支持「气闸舱门」「声呐扫描」「快速黑场」三种可切换风格，
 * 平滑衔接点击试航到维度切换与 VS2 物理船落水完成。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardTransitionOverlay {

    public static final int STYLE_AIRLOCK = 0;
    public static final int STYLE_SONAR = 1;
    public static final int STYLE_FADE = 2;
    public static final int STYLE_OFF = 3;

    private enum Phase {
        IDLE,
        CLOSING,
        HOLDING,
        OPENING
    }

    private static final long CLOSE_MS = 210L;
    private static final long MIN_HOLD_MS = 260L;
    private static final long MAX_HOLD_MS = 5000L;
    private static final long OPEN_MS = 280L;
    private static final long BADGE_MS = 1600L;

    private static Phase phase = Phase.IDLE;
    private static int style = STYLE_AIRLOCK;
    private static boolean toTest;
    private static long phaseStartMs;
    private static long holdStartMs;
    private static long badgeStartMs;
    private static boolean showPostBadge;
    private static ResourceKey<Level> originDim;
    private static int startToastSeq;

    private ShipyardTransitionOverlay() {
    }

    public static boolean isActive() {
        return phase != Phase.IDLE;
    }

    public static boolean canEscCancel() {
        return phase == Phase.HOLDING && System.currentTimeMillis() - holdStartMs >= 1000L;
    }

    public static void cancel() {
        phase = Phase.IDLE;
        showPostBadge = false;
    }

    public static void start(boolean enteringTest) {
        if (ShipyardLaunchOverlay.isActive() || isActive()) {
            return;
        }
        int chosen = ShipyardSettings.testTransitionStyle();
        if (chosen == STYLE_OFF) {
            phase = Phase.IDLE;
            showPostBadge = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        style = chosen;
        toTest = enteringTest;
        originDim = mc.level != null ? mc.level.dimension() : null;
        startToastSeq = ShipyardClient.toastSeq();
        phase = Phase.CLOSING;
        phaseStartMs = System.currentTimeMillis();
        holdStartMs = 0L;
        showPostBadge = false;
    }

    @Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("shipyard_transition",
                    (gui, graphics, partialTick, screenW, screenH) -> {
                        if (Minecraft.getInstance().screen == null) {
                            render(graphics, screenW, screenH);
                        }
                    });
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (isActive()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!isActive()) {
            return;
        }
        if (event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE && canEscCancel()) {
            cancel();
        }
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null) {
            return;
        }
        if (mc.screen instanceof TitleScreen && isActive()) {
            cancel();
            return;
        }
        render(event.getGuiGraphics(),
                mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight());
    }

    private static void render(GuiGraphics g, int w, int h) {
        if (ShipyardLaunchOverlay.isActive()) {
            return;
        }
        long now = System.currentTimeMillis();
        updatePhase(now);

        if (phase != Phase.IDLE || showPostBadge) {
            // 推到最顶层 Z=900 并关闭深度测试，确保完全压在编辑器物品图标、EditBox 和 Tooltip 之上
            g.flush();
            RenderSystem.disableDepthTest();
            g.pose().pushPose();
            g.pose().translate(0.0F, 0.0F, 900.0F);
            if (phase != Phase.IDLE) {
                float cover = switch (phase) {
                    case CLOSING -> ShipyardAnim.easeOutCubic((now - phaseStartMs) / (float) CLOSE_MS);
                    case HOLDING -> 1.0F;
                    case OPENING -> 1.0F - ShipyardAnim.easeOutCubic((now - phaseStartMs) / (float) OPEN_MS);
                    default -> 0.0F;
                };
                switch (style) {
                    case STYLE_SONAR -> renderSonarTransition(g, w, h, cover, now);
                    case STYLE_FADE -> renderFadeTransition(g, w, h, cover, now);
                    default -> renderAirlockTransition(g, w, h, cover, now);
                }
            }
            if (showPostBadge) {
                long elapsed = now - badgeStartMs;
                if (elapsed >= BADGE_MS) {
                    showPostBadge = false;
                } else {
                    renderSailBadge(g, w, elapsed);
                }
            }
            g.flush();
            g.pose().popPose();
            RenderSystem.enableDepthTest();
        }
    }

    private static void updatePhase(long now) {
        if (phase == Phase.IDLE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
            cancel();
            return;
        }
        String curToast = ShipyardClient.activeToast();
        boolean newErrorToast = ShipyardClient.isToastError()
                && ShipyardClient.toastSeq() != startToastSeq
                && curToast != null && !curToast.isEmpty();
        if (newErrorToast && phase != Phase.OPENING) {
            // 仅在出现新的服务端拒绝错误时撤回遮罩，避免被进入前的旧错误误杀
            phase = Phase.OPENING;
            phaseStartMs = now;
            return;
        }
        if (phase == Phase.CLOSING && now - phaseStartMs >= CLOSE_MS) {
            phase = Phase.HOLDING;
            phaseStartMs = now;
            holdStartMs = now;
        } else if (phase == Phase.HOLDING) {
            boolean dimChanged = mc.level != null && originDim != null
                    && !mc.level.dimension().equals(originDim);
            boolean minElapsed = now - holdStartMs >= MIN_HOLD_MS;
            boolean timedOut = now - holdStartMs >= MAX_HOLD_MS;
            if ((dimChanged && minElapsed) || timedOut) {
                phase = Phase.OPENING;
                phaseStartMs = now;
                if (dimChanged && style == STYLE_FADE) {
                    showPostBadge = true;
                    badgeStartMs = now;
                }
            }
        } else if (phase == Phase.OPENING && now - phaseStartMs >= OPEN_MS) {
            phase = Phase.IDLE;
        }
    }

    /** 风格 1：深海气闸舱门（上下双扇工业舱门合拢 + 警示斜纹 + 中央潜航状态卡）。 */
    private static void renderAirlockTransition(GuiGraphics g, int w, int h, float cover, long now) {
        int halfH = (h + 1) / 2;
        int doorH = Math.round(halfH * cover);
        if (doorH > 0) {
            // 上下深铁墨绿舱门
            g.fill(0, 0, w, doorH, 0xFF0C1214);
            g.fill(0, h - doorH, w, h, 0xFF0C1214);
            // 舱门内侧暗色结构条
            if (doorH > 10) {
                g.fill(0, doorH - 10, w, doorH - 3, 0xFF1A2527);
                g.fill(0, h - doorH + 3, w, h - doorH + 10, 0xFF1A2527);
            }
            // 门缝警示条与亮橙/亮青锁扣光带
            int stripeCol = toTest ? 0xFFF08A2C : 0xFF6FD3FF;
            g.fill(0, doorH - 2, w, doorH, stripeCol);
            g.fill(0, h - doorH, w, h - doorH + 2, stripeCol);
            for (int sx = 0; sx < w; sx += 28) {
                g.fill(sx, doorH - 6, sx + 12, doorH - 3, ShipyardAnim.withAlpha(stripeCol, 0.55F));
                g.fill(sx + 14, h - doorH + 3, sx + 26, h - doorH + 6, ShipyardAnim.withAlpha(stripeCol, 0.55F));
            }
        }
        if (phase == Phase.HOLDING || cover > 0.72F) {
            float cardAlpha = phase == Phase.HOLDING ? 1.0F : Mth.clamp((cover - 0.72F) / 0.28F, 0.0F, 1.0F);
            drawCenterStatusCard(g, w, h, cardAlpha, now);
        }
    }

    /** 风格 2：声呐扫描横切（亮青扫描线从左向右横扫 + 暗青全息网格蒙版）。 */
    private static void renderSonarTransition(GuiGraphics g, int w, int h, float cover, long now) {
        int leftEdge;
        int rightEdge;
        int scanX;
        if (phase == Phase.CLOSING) {
            leftEdge = 0;
            rightEdge = Math.round(w * cover);
            scanX = rightEdge;
        } else if (phase == Phase.OPENING) {
            float openP = 1.0F - cover;
            leftEdge = Math.round(w * openP);
            rightEdge = w;
            scanX = leftEdge;
        } else {
            leftEdge = 0;
            rightEdge = w;
            scanX = -1;
        }
        if (rightEdge > leftEdge) {
            g.fill(leftEdge, 0, rightEdge, h, 0xEC08161C);
            // 细微声呐横向刻度线
            for (int gy = 24; gy < h; gy += 36) {
                g.fill(leftEdge, gy, rightEdge, gy + 1, 0x1E6FD3FF);
            }
        }
        if (scanX >= 0 && scanX <= w) {
            g.fill(Math.max(0, scanX - 18), 0, Math.min(w, scanX + 2), h, 0x306FD3FF);
            g.fill(Math.max(0, scanX - 2), 0, Math.min(w, scanX + 2), h, 0xFF8BE2FF);
        }
        if (phase == Phase.HOLDING || cover > 0.65F) {
            float cardAlpha = phase == Phase.HOLDING ? 1.0F : Mth.clamp((cover - 0.65F) / 0.35F, 0.0F, 1.0F);
            drawCenterStatusCard(g, w, h, cardAlpha, now);
        }
    }

    /** 风格 3：快速黑场交叉淡化（极简深海压暗 + 切入后上方航行徽章）。 */
    private static void renderFadeTransition(GuiGraphics g, int w, int h, float cover, long now) {
        if (cover > 0.01F) {
            g.fill(0, 0, w, h, ShipyardAnim.withAlpha(0xFF070C0E, cover));
        }
        if (phase == Phase.HOLDING || cover > 0.78F) {
            float cardAlpha = phase == Phase.HOLDING ? 1.0F : Mth.clamp((cover - 0.78F) / 0.22F, 0.0F, 1.0F);
            drawCenterStatusCard(g, w, h, cardAlpha, now);
        }
    }

    private static void drawCenterStatusCard(GuiGraphics g, int w, int h, float alpha, long now) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        ShipyardStatePacket st = ShipyardClient.state();
        String shipName = (st != null && st.shipId() != null && !st.shipId().isEmpty())
                ? st.shipId() : "当前潜艇";
        String title = toTest ? "正在下水试航 · " + shipName : "正在返航 · 返回造船厂";
        String sub = toTest ? "初始化浮力舱室与物理船体…" : "清理试航实体并恢复船坞坐标…";
        int bw = Math.max(font.width(title), font.width(sub)) + 36;
        int bh = 46;
        int bx = (w - bw) / 2;
        int by = (h - bh) / 2;
        int accent = toTest ? 0xFFF08A2C : 0xFF6FD3FF;

        g.fill(bx, by, bx + bw, by + bh, ShipyardAnim.withAlpha(0xEE10181A, alpha));
        int bd = ShipyardAnim.withAlpha(accent, alpha * 0.9F);
        g.fill(bx, by, bx + bw, by + 1, bd);
        g.fill(bx, by + bh - 1, bx + bw, by + bh, bd);
        g.fill(bx, by, bx + 1, by + bh, bd);
        g.fill(bx + bw - 1, by, bx + bw, by + bh, bd);

        g.drawCenteredString(font, title, w / 2, by + 9, ShipyardAnim.withAlpha(0xFFEAEFE9, alpha));
        g.drawCenteredString(font, sub, w / 2, by + 22, ShipyardAnim.withAlpha(0xFF9BB0AA, alpha));

        // 底部流动进度条
        int barW = bw - 24;
        int barX = bx + 12;
        int barY = by + bh - 8;
        g.fill(barX, barY, barX + barW, barY + 2, ShipyardAnim.withAlpha(0xFF223033, alpha));
        float sweep = (now % 900L) / 900.0F;
        int segW = Math.max(24, barW / 3);
        int segX = barX + Math.round((barW - segW) * sweep);
        g.fill(segX, barY, segX + segW, barY + 2, ShipyardAnim.withAlpha(accent, alpha));
    }

    private static void renderSailBadge(GuiGraphics g, int w, long elapsed) {
        float alpha = elapsed < 200L
                ? ShipyardAnim.easeOutCubic(elapsed / 200.0F)
                : elapsed > BADGE_MS - 350L
                ? 1.0F - ShipyardAnim.easeOutCubic((elapsed - (BADGE_MS - 350L)) / 350.0F)
                : 1.0F;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        String msg = toTest ? "● 试航已启动 · 可随时点击「返航」返回造船厂" : "● 已返航 · 回到造船厂船坞";
        int bw = font.width(msg) + 24;
        int bx = (w - bw) / 2;
        int by = 36 - Math.round((1.0F - alpha) * 6.0F);
        int accent = toTest ? 0xFFF08A2C : 0xFF6FD3FF;
        g.fill(bx, by, bx + bw, by + 18, ShipyardAnim.withAlpha(0xE00F171A, alpha));
        int bd = ShipyardAnim.withAlpha(accent, alpha * 0.85F);
        g.fill(bx, by, bx + bw, by + 1, bd);
        g.fill(bx, by + 17, bx + bw, by + 18, bd);
        g.fill(bx, by, bx + 1, by + 18, bd);
        g.fill(bx + bw - 1, by, bx + bw, by + 18, bd);
        g.drawCenteredString(font, msg, w / 2, by + 5, ShipyardAnim.withAlpha(0xFFEAF7FF, alpha));
    }
}
