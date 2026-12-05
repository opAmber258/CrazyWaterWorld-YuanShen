package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.mixin.LevelLoadingScreenAccessor;
import com.opamb.barotrauma.world.ModDimensions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.ProgressScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 主菜单进入造船厂的极简深海工业过场动画：
 * 先快速合闸遮住主菜单并触发加载，接管原版泥土/区块加载屏，
 * 待 SHIPYARD 维度与船台状态就绪后再开闸揭幕（零贴图开销、零图层冲突）。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardLaunchOverlay {

    private enum Phase {
        IDLE,
        CLOSING,
        ARMED_LOAD,
        LOADING,
        READY_HOLD,
        OPENING
    }

    private static final long CLOSE_MS = 260L;
    private static final long READY_HOLD_MS = 160L;
    private static final long OPEN_MS = 320L;
    private static final long LOAD_TIMEOUT_MS = 18_000L;
    private static final long TITLE_GRACE_MS = 1200L;
    private static final long ESC_CANCEL_MS = 3000L;
    private static final long BADGE_MS = 1400L;

    private static final int DOOR_BORDER_H = 4;

    private static final String[] TIPS = {
            "Tab 切换编辑视角 · M 开关对称镜像 · 船库蓝图跨存档共享",
            "船台支持「试航」即时下水验证浮力与舱室水密性",
            "使用材质替换与框选填充可快速搭建潜艇耐压壳体",
            "编辑期间所有改动支持分段撤销与蓝图快照保存"
    };

    private static Phase phase = Phase.IDLE;
    private static Runnable pendingLaunch;
    private static long phaseStartMs;
    private static long loadStartMs;
    private static long readyStartMs;
    private static long lastFrameMs;
    private static long badgeStartMs;
    private static boolean showPostBadge;
    private static boolean leftTitleScreen;
    private static int armedFrames;
    private static int readyFrames;
    private static int currentStage;
    private static int chunkPercent;
    private static float targetProgress;
    private static float displayProgress;
    private static String activeTip = TIPS[0];
    private static int tipCursor;

    private ShipyardLaunchOverlay() {
    }

    public static boolean isActive() {
        return phase != Phase.IDLE;
    }

    public static boolean isBlockingTitleInput() {
        return phase == Phase.CLOSING
                || phase == Phase.ARMED_LOAD
                || phase == Phase.LOADING
                || phase == Phase.READY_HOLD;
    }

    public static void beginFromTitle(Runnable launchAction) {
        if (isActive() || launchAction == null) {
            return;
        }
        long now = System.currentTimeMillis();
        pendingLaunch = launchAction;
        phase = Phase.CLOSING;
        phaseStartMs = now;
        loadStartMs = 0L;
        readyStartMs = 0L;
        lastFrameMs = now;
        showPostBadge = false;
        leftTitleScreen = false;
        armedFrames = 0;
        readyFrames = 0;
        currentStage = 0;
        chunkPercent = 0;
        targetProgress = computeTargetProgress(0, 0);
        displayProgress = 0.04F;
        activeTip = TIPS[tipCursor % TIPS.length];
        tipCursor++;
        playUiSound(SoundEvents.IRON_TRAPDOOR_CLOSE, 0.62F, 0.18F);
    }

    public static void cancel() {
        phase = Phase.IDLE;
        pendingLaunch = null;
        showPostBadge = false;
        leftTitleScreen = false;
        armedFrames = 0;
        readyFrames = 0;
        currentStage = 0;
        chunkPercent = 0;
        targetProgress = 0.0F;
        displayProgress = 0.0F;
    }

    static boolean isAllowedLoadingScreen(Class<?> screenClass, long elapsedLoadMs) {
        if (screenClass == null) {
            return true;
        }
        if (screenClass == TitleScreen.class) {
            return elapsedLoadMs < TITLE_GRACE_MS;
        }
        return screenClass == GenericDirtMessageScreen.class
                || screenClass == ConnectScreen.class
                || screenClass == LevelLoadingScreen.class
                || screenClass == ProgressScreen.class
                || screenClass == ReceivingLevelScreen.class
                || screenClass == ShipyardEditorScreen.class;
    }

    static float computeTargetProgress(int stage, int chunkPct) {
        int clampedPct = Mth.clamp(chunkPct, 0, 100);
        return switch (stage) {
            case 0 -> 0.24F;
            case 1 -> 0.28F + 0.52F * (clampedPct / 100.0F);
            case 2 -> 0.90F;
            default -> 1.0F;
        };
    }

    private static void playUiSound(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
        }
    }

    @Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class LaunchOverlayRegistration {
        @SubscribeEvent
        public static void onRegisterLaunchOverlay(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("shipyard_launch",
                    (gui, graphics, partialTick, screenW, screenH) -> {
                        if (Minecraft.getInstance().screen == null) {
                            render(graphics, screenW, screenH);
                        }
                    });
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null || mc.screen == null) {
            return;
        }
        render(event.getGuiGraphics(),
                mc.getWindow().getGuiScaledWidth(),
                mc.getWindow().getGuiScaledHeight());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (isBlockingTitleInput()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!isBlockingTitleInput()) {
            return;
        }
        if (phase == Phase.LOADING
                && event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE
                && System.currentTimeMillis() - loadStartMs >= ESC_CANCEL_MS) {
            cancel();
        }
        event.setCanceled(true);
    }

    private static void render(GuiGraphics g, int w, int h) {
        if (phase == Phase.IDLE && !showPostBadge) {
            return;
        }
        long now = System.currentTimeMillis();
        float dt = lastFrameMs > 0L
                ? Mth.clamp((now - lastFrameMs) / 1000.0F, 0.001F, 0.05F)
                : 0.016F;
        lastFrameMs = now;

        updateState(now, dt);

        if (phase == Phase.IDLE && !showPostBadge) {
            return;
        }

        g.flush();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 950.0F);
        try {
            if (phase != Phase.IDLE) {
                renderLaunchOverlay(g, w, h, now);
            }
            if (showPostBadge) {
                long elapsed = now - badgeStartMs;
                if (elapsed >= BADGE_MS) {
                    showPostBadge = false;
                } else {
                    renderReadyBadge(g, w, elapsed);
                }
            }
            g.flush();
        } finally {
            g.pose().popPose();
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static void updateState(long now, float dt) {
        if (phase == Phase.IDLE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();

        if (phase == Phase.CLOSING) {
            if (now - phaseStartMs >= CLOSE_MS) {
                phase = Phase.ARMED_LOAD;
                phaseStartMs = now;
                armedFrames = 0;
            }
        } else if (phase == Phase.ARMED_LOAD) {
            armedFrames++;
            if (armedFrames >= 2) {
                Runnable action = pendingLaunch;
                pendingLaunch = null;
                phase = Phase.LOADING;
                phaseStartMs = now;
                loadStartMs = now;
                leftTitleScreen = mc.screen != null && !(mc.screen instanceof TitleScreen);
                if (action != null) {
                    mc.execute(action);
                }
            }
        } else if (phase == Phase.LOADING) {
            long elapsedLoad = now - loadStartMs;
            Class<?> screenClass = mc.screen != null ? mc.screen.getClass() : null;
            if (screenClass != null && screenClass != TitleScreen.class) {
                leftTitleScreen = true;
            }
            if ((leftTitleScreen && screenClass == TitleScreen.class)
                    || !isAllowedLoadingScreen(screenClass, elapsedLoad)) {
                cancel();
                return;
            }

            if (mc.level != null
                    && mc.level.dimension().equals(ModDimensions.SHIPYARD)
                    && ShipyardClient.state() != null
                    && (mc.screen == null || mc.screen instanceof ShipyardEditorScreen)) {
                currentStage = 3;
                chunkPercent = 100;
                targetProgress = Math.max(targetProgress, computeTargetProgress(3, 100));
                phase = Phase.READY_HOLD;
                phaseStartMs = now;
                readyStartMs = now;
                readyFrames = 0;
                playUiSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.15F, 0.16F);
            } else if (mc.screen instanceof ReceivingLevelScreen
                    || (mc.level != null && !mc.level.dimension().equals(ModDimensions.SHIPYARD))) {
                currentStage = Math.max(currentStage, 2);
                chunkPercent = 100;
                targetProgress = Math.max(targetProgress, computeTargetProgress(2, 100));
            } else if (mc.screen instanceof LevelLoadingScreen lls) {
                currentStage = Math.max(currentStage, 1);
                StoringChunkProgressListener listener =
                        ((LevelLoadingScreenAccessor) lls).barotrauma$getProgressListener();
                if (listener != null) {
                    chunkPercent = Math.max(chunkPercent, Mth.clamp(listener.getProgress(), 0, 100));
                }
                targetProgress = Math.max(targetProgress, computeTargetProgress(1, chunkPercent));
            } else {
                targetProgress = Math.max(targetProgress, computeTargetProgress(0, 0));
            }

            if (elapsedLoad >= LOAD_TIMEOUT_MS) {
                if (mc.level != null) {
                    phase = Phase.OPENING;
                    phaseStartMs = now;
                } else {
                    cancel();
                    return;
                }
            }
        } else if (phase == Phase.READY_HOLD) {
            readyFrames++;
            targetProgress = 1.0F;
            if (now - readyStartMs >= READY_HOLD_MS && readyFrames >= 2) {
                phase = Phase.OPENING;
                phaseStartMs = now;
            }
        } else if (phase == Phase.OPENING) {
            if (now - phaseStartMs >= OPEN_MS) {
                phase = Phase.IDLE;
                showPostBadge = true;
                badgeStartMs = now;
                return;
            }
        }

        displayProgress = ShipyardAnim.approach(displayProgress, targetProgress, dt, 9.0F);
    }

    private static void renderLaunchOverlay(GuiGraphics g, int w, int h, long now) {
        float closeP = phase == Phase.CLOSING
                ? ShipyardAnim.easeOutCubic((now - phaseStartMs) / (float) CLOSE_MS)
                : 1.0F;
        float openP = phase == Phase.OPENING
                ? ShipyardAnim.easeInOutCubic((now - phaseStartMs) / (float) OPEN_MS)
                : 0.0F;

        // 1. 不透明深海渐变底板（加载阶段完全遮挡原版泥土加载屏）
        float bgAlpha = 1.0F;
        if (phase == Phase.CLOSING) {
            bgAlpha = closeP > 0.25F ? Mth.clamp((closeP - 0.25F) / 0.55F, 0.0F, 1.0F) : 0.0F;
        } else if (phase == Phase.OPENING) {
            bgAlpha = openP < 0.85F ? 1.0F - Mth.clamp(openP / 0.85F, 0.0F, 1.0F) : 0.0F;
        }
        if (bgAlpha > 0.01F) {
            g.fillGradient(0, 0, w, h,
                    ShipyardAnim.withAlpha(0xFF080E12, bgAlpha),
                    ShipyardAnim.withAlpha(0xFF0C151B, bgAlpha));
        }

        // 2. 上下极简工业舱门
        renderAirlockDoors(g, w, h, closeP, openP);

        // 3. 居中干船坞状态卡 + 底部小贴士
        float cardAlpha = switch (phase) {
            case CLOSING -> Mth.clamp((closeP - 0.50F) / 0.50F, 0.0F, 1.0F);
            case OPENING -> 1.0F - Mth.clamp(openP / 0.65F, 0.0F, 1.0F);
            default -> 1.0F;
        };
        if (cardAlpha > 0.02F) {
            renderStatusCard(g, w, h, cardAlpha, now);
        }
    }

    private static void renderAirlockDoors(GuiGraphics g, int w, int h, float closeP, float openP) {
        int halfH = (h + 1) / 2;
        int doorH;
        if (phase == Phase.CLOSING) {
            doorH = Math.round(halfH * closeP);
        } else if (phase == Phase.OPENING) {
            doorH = Math.round(halfH * (1.0F - openP));
        } else {
            doorH = DOOR_BORDER_H;
        }
        if (doorH <= 0) {
            return;
        }

        g.fill(0, 0, w, doorH, 0xFF0B1114);
        g.fill(0, h - doorH, w, h, 0xFF0B1114);

        boolean ready = phase == Phase.READY_HOLD || phase == Phase.OPENING;
        int lineCol = ready ? 0xFF55D98C : 0xFF6FD3FF;
        g.fill(0, doorH - 1, w, doorH, lineCol);
        g.fill(0, h - doorH, w, h - doorH + 1, lineCol);
    }

    private static void renderStatusCard(GuiGraphics g, int w, int h, float alpha, long now) {
        Font font = Minecraft.getInstance().font;
        boolean ready = phase == Phase.READY_HOLD || phase == Phase.OPENING;
        int accent = ready ? 0xFF55D98C : 0xFF6FD3FF;

        String title = ready ? "独立造船厂 · 干船坞已就绪" : "独立造船厂 · 正在进入船台";
        String sub = switch (currentStage) {
            case 1 -> "加载船台区块 (" + chunkPercent + "%)…";
            case 2 -> "同步船坞坐标系…";
            case 3 -> "准备就绪";
            default -> "挂载独立造船厂存档…";
        };
        int pct = Math.round(Mth.clamp(displayProgress, 0.0F, 1.0F) * 100.0F);
        String pctStr = pct + "%";

        int cardW = Math.min(w - 32, Math.max(250, font.width(title) + 72));
        int cardH = 48;
        int bx = (w - cardW) / 2;
        int by = (h - cardH) / 2 - 4;

        g.fill(bx, by, bx + cardW, by + cardH, ShipyardAnim.withAlpha(0xEE0F171A, alpha));
        int bd = ShipyardAnim.withAlpha(accent, 0.85F * alpha);
        g.fill(bx, by, bx + cardW, by + 1, bd);
        g.fill(bx, by + cardH - 1, bx + cardW, by + cardH, bd);
        g.fill(bx, by, bx + 1, by + cardH, bd);
        g.fill(bx + cardW - 1, by, bx + cardW, by + cardH, bd);

        g.drawString(font, title, bx + 12, by + 9, ShipyardAnim.withAlpha(0xFFEAF7FF, alpha), false);
        g.drawString(font, pctStr, bx + cardW - 12 - font.width(pctStr), by + 9,
                ShipyardAnim.withAlpha(accent, alpha), false);
        g.drawString(font, sub, bx + 12, by + 22, ShipyardAnim.withAlpha(0xFF9BB0AA, alpha), false);

        // 平滑进度条 + 柔和扫描亮段
        int barX = bx + 12;
        int barY = by + cardH - 9;
        int barW = cardW - 24;
        g.fill(barX, barY, barX + barW, barY + 2, ShipyardAnim.withAlpha(0xFF1F2D33, alpha));
        int fillW = Math.round(barW * Mth.clamp(displayProgress, 0.0F, 1.0F));
        if (fillW > 0) {
            g.fill(barX, barY, barX + fillW, barY + 2, ShipyardAnim.withAlpha(accent, alpha));
            if (!ready && fillW > 18) {
                float sweep = (now % 900L) / 900.0F;
                int segW = Math.min(20, fillW);
                int segX = barX + Math.round((fillW - segW) * sweep);
                g.fill(segX, barY, segX + segW, barY + 2, ShipyardAnim.withAlpha(0xFFC4F6FF, 0.80F * alpha));
            }
        }

        // 卡片下方极淡小贴士
        String tip = font.plainSubstrByWidth(activeTip, Math.max(120, w - 32));
        g.drawCenteredString(font, tip, w / 2, by + cardH + 12, ShipyardAnim.withAlpha(0xFF758B92, alpha * 0.85F));
    }

    private static void renderReadyBadge(GuiGraphics g, int w, long elapsed) {
        float alpha = elapsed < 180L
                ? ShipyardAnim.easeOutCubic(elapsed / 180.0F)
                : elapsed > BADGE_MS - 320L
                ? 1.0F - ShipyardAnim.easeOutCubic((elapsed - (BADGE_MS - 320L)) / 320.0F)
                : 1.0F;
        Font font = Minecraft.getInstance().font;
        String msg = "● 干船坞已就绪 · 船台坐标系已锁定";
        int bw = font.width(msg) + 24;
        int bx = (w - bw) / 2;
        int by = 36 - Math.round((1.0F - alpha) * 6.0F);
        int accent = 0xFF55D98C;
        g.fill(bx, by, bx + bw, by + 18, ShipyardAnim.withAlpha(0xE00F171A, alpha));
        int bd = ShipyardAnim.withAlpha(accent, alpha * 0.85F);
        g.fill(bx, by, bx + bw, by + 1, bd);
        g.fill(bx, by + 17, bx + bw, by + 18, bd);
        g.fill(bx, by, bx + 1, by + 18, bd);
        g.fill(bx + bw - 1, by, bx + bw, by + 18, bd);
        g.drawCenteredString(font, msg, w / 2, by + 5, ShipyardAnim.withAlpha(0xFFEAF7FF, alpha));
    }
}
