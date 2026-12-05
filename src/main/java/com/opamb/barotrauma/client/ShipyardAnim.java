package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 造船厂编辑器通用动效与 3D 瞬态视觉反馈工具：
 * 提供帧率无关阻尼插值、缓动函数、颜色透明度混合、控件状态池以及 3D 建造扫描光框队列。
 */
public final class ShipyardAnim {

    public record BoxVfx(BlockPos min, BlockPos max, int color, long createdMs, long durationMs, boolean scanPlane) {
        public float progress(long now) {
            return Mth.clamp((now - createdMs) / (float) Math.max(1L, durationMs), 0.0F, 1.0F);
        }
    }

    private static final int MAX_BOX_VFX = 24;
    private static final List<BoxVfx> BOX_VFXS = new ArrayList<>();

    private ShipyardAnim() {
    }

    public static float clamp01(float t) {
        return Mth.clamp(t, 0.0F, 1.0F);
    }

    public static float easeOutCubic(float t) {
        float u = 1.0F - clamp01(t);
        return 1.0F - u * u * u;
    }

    public static float easeInOutCubic(float t) {
        float x = clamp01(t);
        return x < 0.5F
                ? 4.0F * x * x * x
                : 1.0F - (float) Math.pow(-2.0D * x + 2.0D, 3.0D) * 0.5F;
    }

    public static float easeOutBack(float t) {
        float x = clamp01(t) - 1.0F;
        float c1 = 1.70158F;
        float c3 = c1 + 1.0F;
        return 1.0F + c3 * x * x * x + c1 * x * x;
    }

    /** 帧率无关指数阻尼逼近。 */
    public static float approach(float current, float target, float dt, float speed) {
        if (Math.abs(target - current) < 0.0005F) {
            return target;
        }
        float alpha = 1.0F - (float) Math.exp(-speed * Math.max(0.0005F, dt));
        return current + (target - current) * alpha;
    }

    public static int lerpColor(int c0, int c1, float t) {
        float k = clamp01(t);
        int a = Math.round(((c0 >>> 24) & 0xFF) + (((c1 >>> 24) & 0xFF) - ((c0 >>> 24) & 0xFF)) * k);
        int r = Math.round(((c0 >>> 16) & 0xFF) + (((c1 >>> 16) & 0xFF) - ((c0 >>> 16) & 0xFF)) * k);
        int g = Math.round(((c0 >>> 8) & 0xFF) + (((c1 >>> 8) & 0xFF) - ((c0 >>> 8) & 0xFF)) * k);
        int b = Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 将颜色原有 Alpha 乘以 [0, 1] 的透明因子。 */
    public static int withAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * clamp01(factor));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    /** 同步设置 RenderSystem 全局透明度（用于 Screen 整体淡入淡出）。 */
    public static void setShaderAlpha(float alpha) {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, clamp01(alpha));
    }

    public static void resetShaderColor() {
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 触发一个 3D 建造瞬态光框/扫描面特效（受「3D 视图动画」设置开关控制，默认关闭）。 */
    public static void triggerBoxVfx(BlockPos a, BlockPos b, int color, long durationMs, boolean scanPlane) {
        if (!ShipyardSettings.world3dAnim()) {
            return;
        }
        addBoxVfx(a, b, color, durationMs, scanPlane);
    }

    /** 触发脚手架 3D 光框特效（不受 3D 视图动画开关限制）。 */
    public static void triggerScaffoldBoxVfx(BlockPos a, BlockPos b, int color, long durationMs, boolean scanPlane) {
        addBoxVfx(a, b, color, durationMs, scanPlane);
    }

    private static void addBoxVfx(BlockPos a, BlockPos b, int color, long durationMs, boolean scanPlane) {
        if (a == null || b == null) {
            return;
        }
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        long now = System.currentTimeMillis();
        synchronized (BOX_VFXS) {
            if (BOX_VFXS.size() >= MAX_BOX_VFX) {
                BOX_VFXS.remove(0);
            }
            BOX_VFXS.add(new BoxVfx(min, max, color, now, durationMs, scanPlane));
        }
    }

    public static List<BoxVfx> activeBoxVfxs() {
        long now = System.currentTimeMillis();
        synchronized (BOX_VFXS) {
            Iterator<BoxVfx> it = BOX_VFXS.iterator();
            while (it.hasNext()) {
                BoxVfx vfx = it.next();
                if (now - vfx.createdMs >= vfx.durationMs) {
                    it.remove();
                }
            }
            return BOX_VFXS.isEmpty() ? List.of() : List.copyOf(BOX_VFXS);
        }
    }

    /** 绘制带边框和动画状态的扁平胶囊按钮。 */
    public static void drawAnimatedChip(GuiGraphics g, Font font, int x, int y, int w, int h,
                                        String label, boolean active, int accent,
                                        int bgSlot, int bgHover, int accentSoft,
                                        int border, int borderStrong, int textMuted,
                                        float hoverT, float pressT) {
        int yOff = pressT > 0.35F ? 1 : 0;
        int baseBg = lerpColor(bgSlot, bgHover, hoverT);
        int fillCol = active ? lerpColor(baseBg, accentSoft, 0.85F) : baseBg;
        int idleBorder = lerpColor(border, borderStrong, hoverT);
        int borderCol = active ? lerpColor(accent, 0xFFFFFFFF, hoverT * 0.25F) : idleBorder;
        int textCol = active
                ? lerpColor(accent, 0xFFFFFFFF, hoverT * 0.25F)
                : lerpColor(textMuted, 0xFFFFFFFF, hoverT * 0.65F);

        g.fill(x, y + yOff, x + w, y + h + yOff, fillCol);
        g.fill(x, y + yOff, x + w, y + 1 + yOff, borderCol);
        g.fill(x, y + h - 1 + yOff, x + w, y + h + yOff, borderCol);
        g.fill(x, y + yOff, x + 1, y + h + yOff, borderCol);
        g.fill(x + w - 1, y + yOff, x + w, y + h + yOff, borderCol);

        // 悬停或激活时的底部/左侧微光条
        if (hoverT > 0.02F && !active) {
            int barW = Math.max(2, Math.round((w - 4) * hoverT));
            int bx = x + (w - barW) / 2;
            g.fill(bx, y + h - 1 + yOff, bx + barW, y + h + yOff, withAlpha(accent, hoverT * 0.75F));
        }
        g.drawCenteredString(font, label, x + w / 2, y + (h - 8) / 2 + yOff, textCol);
    }

    /** 单个界面实例持有的轻量状态动画控制器。 */
    public static final class Animator {
        private final Map<String, Float> tracks = new HashMap<>();
        private final Map<Long, Float> longTracks = new HashMap<>();
        private final Map<String, Long> pulses = new HashMap<>();
        private long lastMs = System.currentTimeMillis();
        private float dt = 0.016F;

        public void beginFrame() {
            long now = System.currentTimeMillis();
            dt = Mth.clamp((now - lastMs) / 1000.0F, 0.001F, 0.05F);
            lastMs = now;
        }

        public float dt() {
            return dt;
        }

        public long now() {
            return lastMs;
        }

        /** 平滑追踪布尔状态 [0, 1]。 */
        public float track(String key, boolean active, float speed) {
            float target = active ? 1.0F : 0.0F;
            Float cur = tracks.get(key);
            if (cur == null) {
                tracks.put(key, target);
                return target;
            }
            float next = approach(cur, target, dt, speed);
            tracks.put(key, next);
            return next;
        }

        /** 零字符串分配的高频控件布尔状态追踪（适合按钮、网格槽位等）。 */
        public float trackKey(long key, boolean active, float speed) {
            float target = active ? 1.0F : 0.0F;
            Float cur = longTracks.get(key);
            if (cur == null) {
                longTracks.put(key, target);
                return target;
            }
            float next = approach(cur, target, dt, speed);
            longTracks.put(key, next);
            return next;
        }

        public static long chipKey(int kind, int x, int y, String label) {
            long h = ((long) kind & 0xFFL) << 56
                    | ((long) x & 0xFFFL) << 44
                    | ((long) y & 0xFFFL) << 32
                    | (label != null ? label.hashCode() & 0xFFFFFFFFL : 0L);
            return h;
        }

        /** 平滑追踪任意浮点目标（例如滑块位置、指示条坐标、滚动偏移）。 */
        public float slide(String key, float target, float speed) {
            Float cur = tracks.get(key);
            if (cur == null) {
                tracks.put(key, target);
                return target;
            }
            float next = approach(cur, target, dt, speed);
            tracks.put(key, next);
            return next;
        }

        public void snap(String key, float value) {
            tracks.put(key, value);
        }

        public void triggerPulse(String key) {
            pulses.put(key, System.currentTimeMillis());
        }

        /** 返回 [1 -> 0] 衰减的脉冲值，过期后自动移除。 */
        public float pulse(String key, long durationMs) {
            Long start = pulses.get(key);
            if (start == null) {
                return 0.0F;
            }
            long elapsed = lastMs - start;
            if (elapsed >= durationMs) {
                pulses.remove(key);
                return 0.0F;
            }
            return 1.0F - easeOutCubic(elapsed / (float) Math.max(1L, durationMs));
        }
    }
}
