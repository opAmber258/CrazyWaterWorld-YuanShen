package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** 编辑器世界网格与对称辅助面：单线单 Quad，主次刻度分级、原点中心轴与工作平面高度一致。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardGridRenderer {

    private static float smoothPlaneY = Float.NaN;
    private static long lastFrameMs = System.currentTimeMillis();
    private static long activeRippleStamp;
    private static double rippleOriginX;
    private static double rippleOriginZ;

    private ShipyardGridRenderer() {
    }

    public static void reset() {
        smoothPlaneY = Float.NaN;
        lastFrameMs = 0L;
        activeRippleStamp = 0L;
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        boolean inEditor = ShipyardClient.editorActive();
        boolean inFirstPerson = ShipyardClient.firstPersonActive();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                || (!inEditor && !inFirstPerson)) {
            return;
        }
        byte mirror = ShipyardClient.mirrorAxis();
        float rippleT = inEditor ? ShipyardClient.gridRippleProgress() : -1.0F;
        boolean drawGrid = inEditor && (ShipyardClient.gridMode() != ShipyardClient.GridMode.OFF || rippleT >= 0.0F);
        Minecraft mc = Minecraft.getInstance();
        ShipyardStatePacket state = ShipyardClient.state();
        boolean drawVoidFoot = inFirstPerson && mc.player != null && state != null
                && (Math.abs(mc.player.getX() - (state.originX() + 0.5D)) > 32.5D
                || Math.abs(mc.player.getZ() - (state.originZ() + 0.5D)) > 32.5D)
                && mc.player.getY() >= state.originY() - 2.0D
                && mc.player.getY() <= state.originY() + 3.5D;
        if (!drawGrid && mirror == ShipyardShapes.MIRROR_NONE && !drawVoidFoot) {
            return;
        }
        if (mc.level == null) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        Matrix4f matrix = event.getPoseStack().last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        double intensityScale = switch (ShipyardClient.gridIntensity()) {
            case 0 -> 0.72D;
            case 2 -> 1.38D;
            default -> 1.05D;
        };
        double lw = Mth.clamp(ShipyardClient.distance() * 0.00145D, 0.022D, 0.085D) * (0.85D + 0.15D * intensityScale);

        if (drawGrid) {
            int radius = ShipyardClient.gridRadius();
            int step = 1; // 始终使用清晰的单方块网格
            boolean global = ShipyardClient.gridIntensity() == 2;
            ShipyardClient.ViewMode view = ShipyardClient.viewMode();
            if (view == ShipyardClient.ViewMode.FRONT || view == ShipyardClient.ViewMode.BACK) {
                double z = Math.floor(ShipyardClient.focus().z) + 0.5D;
                int cx = Mth.floor(ShipyardClient.focus().x);
                int cy = Mth.floor(ShipyardClient.focus().y);
                drawFrontGrid(vertices, matrix, camera, cx, cy, z, radius, step, global, lw);
            } else if (view == ShipyardClient.ViewMode.SIDE || view == ShipyardClient.ViewMode.LEFT) {
                double x = Math.floor(ShipyardClient.focus().x) + 0.5D;
                int cy = Mth.floor(ShipyardClient.focus().y);
                int cz = Mth.floor(ShipyardClient.focus().z);
                drawSideGrid(vertices, matrix, camera, x, cy, cz, radius, step, global, lw);
            } else {
                BlockPos target = ShipyardClient.placePos() != null ? ShipyardClient.placePos() : ShipyardClient.target();
                double mouseX = target != null ? target.getX() + 0.5D : ShipyardClient.focus().x;
                double mouseZ = target != null ? target.getZ() + 0.5D : ShipyardClient.focus().z;
                if (rippleT >= 0.0F) {
                    long stamp = ShipyardClient.gridRippleStartMs();
                    if (stamp != activeRippleStamp) {
                        activeRippleStamp = stamp;
                        rippleOriginX = mouseX;
                        rippleOriginZ = mouseZ;
                    }
                } else {
                    activeRippleStamp = 0L;
                }
                boolean closing = ShipyardClient.gridMode() == ShipyardClient.GridMode.OFF;
                boolean axesAndCursor = ShipyardClient.gridMode() == ShipyardClient.GridMode.AXES_AND_CURSOR;
                int gridR = axesAndCursor ? ShipyardClient.cursorGridRadius()
                        : (closing ? Math.min(14, radius) : radius);
                int centerX = axesAndCursor ? Mth.floor(mouseX) : Mth.floor(ShipyardClient.focus().x);
                int centerZ = axesAndCursor ? Mth.floor(mouseZ) : Mth.floor(ShipyardClient.focus().z);
                long now = System.currentTimeMillis();
                float dt = Mth.clamp((now - lastFrameMs) / 1000.0F, 0.001F, 0.05F);
                lastFrameMs = now;
                float targetPlaneY = ShipyardClient.workPlaneY();
                if (!ShipyardSettings.world3dAnim()
                        || Float.isNaN(smoothPlaneY)
                        || Math.abs(targetPlaneY - smoothPlaneY) > 16.0F) {
                    smoothPlaneY = targetPlaneY;
                } else {
                    smoothPlaneY = ShipyardAnim.approach(smoothPlaneY, targetPlaneY, dt, 45.0F);
                }
                double y = smoothPlaneY + 0.008D;
                double fadeX = (!axesAndCursor && !closing) ? centerX + 0.5D : mouseX;
                double fadeZ = (!axesAndCursor && !closing) ? centerZ + 0.5D : mouseZ;
                drawHorizontalGrid(vertices, matrix, camera, centerX, centerZ, fadeX, fadeZ, y,
                        gridR, step, global, lw, rippleT, closing, !axesAndCursor && !closing);
                if (rippleT >= 0.0F) {
                    double maxRippleR = Math.max(12.0D, gridR * 1.15D);
                    drawSonarRippleRings(vertices, matrix, camera, rippleOriginX, rippleOriginZ,
                            y + 0.004D, maxRippleR, rippleT, closing);
                }
                if (state != null && !closing) {
                    int axesCenterX = Mth.floor(ShipyardClient.focus().x);
                    int axesCenterZ = Mth.floor(ShipyardClient.focus().z);
                    int axesR = axesAndCursor ? Math.max(radius, 64) : radius;
                    drawOriginAxes(vertices, matrix, camera, state, axesCenterX, axesCenterZ,
                            y + 0.006D, axesR, lw * 2.8D);
                }
            }
        }

        if (mirror != ShipyardShapes.MIRROR_NONE && state != null) {
            drawMirrorPlane(vertices, matrix, camera, state, mirror, ShipyardClient.mirrorCoord(), lw * 1.8D);
        }
        if (drawVoidFoot) {
            drawVoidFootstepGrid(vertices, matrix, camera, mc.player.getX(), mc.player.getZ(),
                    state.originY() - 1.0D + 0.012D);
        }

        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void drawHorizontalGrid(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                           int centerX, int centerZ, double mouseX, double mouseZ,
                                           double y, int radius, int step, boolean highContrast, double lw,
                                           float rippleT, boolean rippleClosing, boolean keepFloor) {
        ShipyardStatePacket state = ShipyardClient.state();
        int ox = state != null ? state.originX() : 0;
        int oz = state != null ? state.originZ() : 0;
        float baseR = highContrast ? 0.80F : 0.68F;
        float baseG = highContrast ? 0.94F : 0.88F;
        float baseB = 1.00F;
        float minorBase = ShipyardClient.gridIntensity() == 0 ? 0.34F : highContrast ? 0.68F : 0.50F;
        float majorBase = ShipyardClient.gridIntensity() == 0 ? 0.62F : highContrast ? 0.96F : 0.84F;
        int seg = radius <= 12 ? 2 : (radius <= 24 ? 4 : 6);
        double maxRippleR = Math.max(12.0D, radius * 1.15D);
        double waveFront = rippleT >= 0.0F ? easeOutCubic(rippleT) * maxRippleR : 0.0D;
        float globalFade = rippleT >= 0.0F && rippleClosing ? (1.0F - rippleT) * (1.0F - rippleT) : 1.0F;
        for (int i = -radius; i <= radius; i += step) {
            int wx = centerX + i;
            boolean majorX = Math.floorMod(wx - ox, 4) == 0;
            double wX = majorX ? lw * 1.45D : lw;
            float lineAlphaX = (majorX ? majorBase : minorBase) * globalFade;
            for (int z = centerZ - radius; z < centerZ + radius; z += seg) {
                int zEnd = Math.min(centerZ + radius, z + seg);
                float floorFade = keepFloor ? 0.28F : 0.0F;
                float f0 = Math.max(floorFade, radialFade(wx - mouseX, z - mouseZ, radius));
                float f1 = Math.max(floorFade, radialFade(wx - mouseX, zEnd - mouseZ, radius));
                float crest0 = rippleCrest(wx - rippleOriginX, z - rippleOriginZ, waveFront, rippleT);
                float crest1 = rippleCrest(wx - rippleOriginX, zEnd - rippleOriginZ, waveFront, rippleT);
                float rev0 = rippleReveal(wx - rippleOriginX, z - rippleOriginZ, waveFront, rippleT, rippleClosing);
                float rev1 = rippleReveal(wx - rippleOriginX, zEnd - rippleOriginZ, waveFront, rippleT, rippleClosing);
                float a0 = Math.min(1.0F, (f0 * rev0 * lineAlphaX) + crest0 * 0.42F);
                float a1 = Math.min(1.0F, (f1 * rev1 * lineAlphaX) + crest1 * 0.42F);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                float boost = Math.max(crest0, crest1);
                float cr = Mth.lerp(boost, baseR, 0.48F);
                float cg = Mth.lerp(boost, baseG, 0.98F);
                quad4Gradient(vertices, matrix, camera,
                        wx - wX, y, z, wx + wX, y, z,
                        wx + wX, y, zEnd, wx - wX, y, zEnd,
                        cr, cg, baseB, a0, a1);
            }

            int wz = centerZ + i;
            boolean majorZ = Math.floorMod(wz - oz, 4) == 0;
            double wZ = majorZ ? lw * 1.45D : lw;
            float lineAlphaZ = (majorZ ? majorBase : minorBase) * globalFade;
            for (int x = centerX - radius; x < centerX + radius; x += seg) {
                int xEnd = Math.min(centerX + radius, x + seg);
                float floorFade = keepFloor ? 0.28F : 0.0F;
                float f0 = Math.max(floorFade, radialFade(x - mouseX, wz - mouseZ, radius));
                float f1 = Math.max(floorFade, radialFade(xEnd - mouseX, wz - mouseZ, radius));
                float crest0 = rippleCrest(x - rippleOriginX, wz - rippleOriginZ, waveFront, rippleT);
                float crest1 = rippleCrest(xEnd - rippleOriginX, wz - rippleOriginZ, waveFront, rippleT);
                float rev0 = rippleReveal(x - rippleOriginX, wz - rippleOriginZ, waveFront, rippleT, rippleClosing);
                float rev1 = rippleReveal(xEnd - rippleOriginX, wz - rippleOriginZ, waveFront, rippleT, rippleClosing);
                float a0 = Math.min(1.0F, (f0 * rev0 * lineAlphaZ) + crest0 * 0.42F);
                float a1 = Math.min(1.0F, (f1 * rev1 * lineAlphaZ) + crest1 * 0.42F);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                float boost = Math.max(crest0, crest1);
                float cr = Mth.lerp(boost, baseR, 0.48F);
                float cg = Mth.lerp(boost, baseG, 0.98F);
                quad4Gradient(vertices, matrix, camera,
                        x, y, wz - wZ, x, y, wz + wZ,
                        xEnd, y, wz + wZ, xEnd, y, wz - wZ,
                        cr, cg, baseB, a0, a1);
            }
        }
    }

    private static double easeOutCubic(float t) {
        double inv = 1.0D - Math.max(0.0F, Math.min(1.0F, t));
        return 1.0D - inv * inv * inv;
    }

    private static float rippleCrest(double dx, double dz, double waveFront, float rippleT) {
        if (rippleT < 0.0F) {
            return 0.0F;
        }
        double d = Math.hypot(dx, dz) - waveFront;
        float env = (1.0F - rippleT) * (1.0F - rippleT * 0.4F);
        return (float) (Math.exp(-(d * d) / 4.8D) * env);
    }

    private static float rippleReveal(double dx, double dz, double waveFront, float rippleT, boolean closing) {
        if (rippleT < 0.0F || closing) {
            return 1.0F;
        }
        double dist = Math.hypot(dx, dz);
        if (dist <= waveFront - 1.5D) {
            return 1.0F;
        }
        if (dist >= waveFront + 2.5D) {
            return 0.0F;
        }
        float u = (float) ((waveFront + 2.5D - dist) / 4.0D);
        return u * u * (3.0F - 2.0F * u);
    }

    private static void drawSonarRippleRings(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                             double cx, double cz, double y, double maxR,
                                             float rippleT, boolean closing) {
        double r1 = easeOutCubic(rippleT) * maxR;
        float fade = (1.0F - rippleT);
        fade = fade * fade;
        float peak1 = (closing ? 0.48F : 0.65F) * fade;
        drawFeatheredRing(vertices, matrix, camera, cx, cz, y, r1, 1.35D, 0.36F, 0.94F, 1.00F, peak1);
        if (rippleT > 0.08F) {
            double r2 = easeOutCubic(Math.max(0.0F, (rippleT - 0.08F) / 0.92F)) * (maxR * 0.72D);
            float peak2 = (closing ? 0.24F : 0.34F) * fade;
            drawFeatheredRing(vertices, matrix, camera, cx, cz, y + 0.001D, r2, 1.05D, 0.55F, 0.98F, 1.00F, peak2);
        }
    }

    private static void drawFeatheredRing(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                          double cx, double cz, double y, double radius, double halfWidth,
                                          float r, float g, float b, float peakAlpha) {
        if (radius <= 0.1D || peakAlpha <= 0.008F) {
            return;
        }
        int segs = 48;
        double rIn = Math.max(0.0D, radius - halfWidth);
        double rOut = radius + halfWidth;
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0D * i) / segs;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segs;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            // 内半环：rIn(0) -> radius(peakAlpha)
            quad4Gradient(vertices, matrix, camera,
                    cx + c0 * rIn, y, cz + s0 * rIn,
                    cx + c1 * rIn, y, cz + s1 * rIn,
                    cx + c1 * radius, y, cz + s1 * radius,
                    cx + c0 * radius, y, cz + s0 * radius,
                    r, g, b, 0.0F, peakAlpha);
            // 外半环：radius(peakAlpha) -> rOut(0)
            quad4Gradient(vertices, matrix, camera,
                    cx + c0 * radius, y, cz + s0 * radius,
                    cx + c1 * radius, y, cz + s1 * radius,
                    cx + c1 * rOut, y, cz + s1 * rOut,
                    cx + c0 * rOut, y, cz + s0 * rOut,
                    r, g, b, peakAlpha, 0.0F);
        }
    }

    private static float radialFade(double dx, double dz, int radius) {
        double dist = Math.hypot(dx, dz);
        double u = Math.max(0.0D, Math.min(1.0D, dist / Math.max(1, radius)));
        double f = 1.0D - u;
        return (float) (f * f);
    }

    private static void quad4Gradient(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                      double x0, double y0, double z0, double x1, double y1, double z1,
                                      double x2, double y2, double z2, double x3, double y3, double z3,
                                      float r, float g, float b, float aStart, float aEnd) {
        vertex(vertices, matrix, camera, x0, y0, z0, r, g, b, aStart);
        vertex(vertices, matrix, camera, x1, y1, z1, r, g, b, aStart);
        vertex(vertices, matrix, camera, x2, y2, z2, r, g, b, aEnd);
        vertex(vertices, matrix, camera, x3, y3, z3, r, g, b, aEnd);
    }

    private static void drawOriginAxes(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                       ShipyardStatePacket state, int centerX, int centerZ,
                                       double y, int radius, double lw) {
        // 中心轴线直接贴合方块网格线（整数坐标 originX / originZ），消除错开半格的视觉别扭感
        double axisZ = state.originZ();
        double axisX = state.originX();
        boolean visZ = Math.abs(axisZ - centerZ) <= radius;
        boolean visX = Math.abs(axisX - centerX) <= radius;
        if (visZ) {
            quadXZ(vertices, matrix, camera, centerX - radius, axisZ - lw,
                    centerX + radius, axisZ + lw, y, 1.0F, 0.28F, 0.28F, 0.92F);
        }
        if (visX) {
            quadXZ(vertices, matrix, camera, axisX - lw, centerZ - radius,
                    axisX + lw, centerZ + radius, y, 0.30F, 0.68F, 1.0F, 0.92F);
        }
        if (visX && visZ) {
            double dot = lw * 2.0D;
            quadXZ(vertices, matrix, camera, axisX - dot, axisZ - dot, axisX + dot, axisZ + dot,
                    y + 0.002D, 1.0F, 0.88F, 0.30F, 0.98F);
        }
    }

    private static void drawFrontGrid(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                      int cx, int cy, double z, int radius, int step,
                                      boolean highContrast, double lw) {
        float r = highContrast ? 0.80F : 0.68F;
        float g = highContrast ? 0.94F : 0.88F;
        float b = 1.00F;
        float minorBase = ShipyardClient.gridIntensity() == 0 ? 0.34F : highContrast ? 0.68F : 0.50F;
        float majorBase = ShipyardClient.gridIntensity() == 0 ? 0.62F : highContrast ? 0.96F : 0.84F;
        int seg = radius <= 12 ? 2 : (radius <= 24 ? 4 : 6);
        for (int i = -radius; i <= radius; i += step) {
            int wx = cx + i;
            boolean majorX = Math.floorMod(wx, 4) == 0;
            double wX = majorX ? lw * 1.45D : lw;
            float baseAX = majorX ? majorBase : minorBase;
            for (int y = cy - radius; y < cy + radius; y += seg) {
                int yEnd = Math.min(cy + radius, y + seg);
                float a0 = Math.min(1.0F, radialFade(wx - cx, y - cy, radius) * baseAX);
                float a1 = Math.min(1.0F, radialFade(wx - cx, yEnd - cy, radius) * baseAX);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                quad4Gradient(vertices, matrix, camera,
                        wx - wX, y, z, wx + wX, y, z,
                        wx + wX, yEnd, z, wx - wX, yEnd, z,
                        r, g, b, a0, a1);
            }

            int wy = cy + i;
            boolean majorY = Math.floorMod(wy, 4) == 0;
            double wY = majorY ? lw * 1.45D : lw;
            float baseAY = majorY ? majorBase : minorBase;
            for (int x = cx - radius; x < cx + radius; x += seg) {
                int xEnd = Math.min(cx + radius, x + seg);
                float a0 = Math.min(1.0F, radialFade(x - cx, wy - cy, radius) * baseAY);
                float a1 = Math.min(1.0F, radialFade(xEnd - cx, wy - cy, radius) * baseAY);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                quad4Gradient(vertices, matrix, camera,
                        x, wy - wY, z, x, wy + wY, z,
                        xEnd, wy + wY, z, xEnd, wy - wY, z,
                        r, g, b, a0, a1);
            }
        }
    }

    private static void drawSideGrid(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                     double x, int cy, int cz, int radius, int step,
                                     boolean highContrast, double lw) {
        float r = highContrast ? 0.80F : 0.68F;
        float g = highContrast ? 0.94F : 0.88F;
        float b = 1.00F;
        float minorBase = ShipyardClient.gridIntensity() == 0 ? 0.34F : highContrast ? 0.68F : 0.50F;
        float majorBase = ShipyardClient.gridIntensity() == 0 ? 0.62F : highContrast ? 0.96F : 0.84F;
        int seg = radius <= 12 ? 2 : (radius <= 24 ? 4 : 6);
        for (int i = -radius; i <= radius; i += step) {
            int wz = cz + i;
            boolean majorZ = Math.floorMod(wz, 4) == 0;
            double wZ = majorZ ? lw * 1.45D : lw;
            float baseAZ = majorZ ? majorBase : minorBase;
            for (int y = cy - radius; y < cy + radius; y += seg) {
                int yEnd = Math.min(cy + radius, y + seg);
                float a0 = Math.min(1.0F, radialFade(wz - cz, y - cy, radius) * baseAZ);
                float a1 = Math.min(1.0F, radialFade(wz - cz, yEnd - cy, radius) * baseAZ);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                quad4Gradient(vertices, matrix, camera,
                        x, y, wz - wZ, x, y, wz + wZ,
                        x, yEnd, wz + wZ, x, yEnd, wz - wZ,
                        r, g, b, a0, a1);
            }

            int wy = cy + i;
            boolean majorY = Math.floorMod(wy, 4) == 0;
            double wY = majorY ? lw * 1.45D : lw;
            float baseAY = majorY ? majorBase : minorBase;
            for (int z = cz - radius; z < cz + radius; z += seg) {
                int zEnd = Math.min(cz + radius, z + seg);
                float a0 = Math.min(1.0F, radialFade(z - cz, wy - cy, radius) * baseAY);
                float a1 = Math.min(1.0F, radialFade(zEnd - cz, wy - cy, radius) * baseAY);
                if (a0 <= 0.008F && a1 <= 0.008F) {
                    continue;
                }
                quad4Gradient(vertices, matrix, camera,
                        x, wy - wY, z, x, wy + wY, z,
                        x, wy + wY, zEnd, x, wy - wY, zEnd,
                        r, g, b, a0, a1);
            }
        }
    }

    private static void drawMirrorPlane(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                        ShipyardStatePacket state, byte mirror, int coord, double lw) {
        boolean fp = ShipyardClient.firstPersonActive();
        double centerX = fp ? camera.x : ShipyardClient.focus().x;
        double centerY = fp ? camera.y : ShipyardClient.focus().y;
        double centerZ = fp ? camera.z : ShipyardClient.focus().z;
        double span = Math.max(48.0D, ShipyardClient.gridRadius());
        double y0 = Math.min(state.originY() - 16.0D, centerY - 24.0D);
        double y1 = Math.max(state.originY() + 36.0D, centerY + 24.0D);
        double lineY = fp ? Math.floor(camera.y - 1.62D) + 0.02D : ShipyardClient.workPlaneY() + 0.014D;
        if (mirror == ShipyardShapes.MIRROR_X) {
            // 与 drawOriginAxes 的整数网格线对齐，微偏 0.004 格避免与方块表面共面闪烁
            double x = coord + 0.004D;
            double z0 = centerZ - span;
            double z1 = centerZ + span;
            quad4(vertices, matrix, camera,
                    x, y0, z0, x, y0, z1, x, y1, z1, x, y1, z0,
                    0.25F, 0.90F, 1.00F, 0.14F);
            quadXZ(vertices, matrix, camera, x - lw, z0, x + lw, z1, lineY,
                    0.38F, 0.96F, 1.00F, 0.88F);
        } else if (mirror == ShipyardShapes.MIRROR_Z) {
            double z = coord + 0.004D;
            double x0 = centerX - span;
            double x1 = centerX + span;
            quad4(vertices, matrix, camera,
                    x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z,
                    0.25F, 0.90F, 1.00F, 0.14F);
            quadXZ(vertices, matrix, camera, x0, z - lw, x1, z + lw, lineY,
                    0.38F, 0.96F, 1.00F, 0.88F);
        }
    }

    private static void drawVoidFootstepGrid(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                             double px, double pz, double y) {
        int cx = Mth.floor(px);
        int cz = Mth.floor(pz);
        int r = 3;
        double lw = 0.018D;
        for (int i = -r; i <= r + 1; i++) {
            float f = Math.max(0.08F, 1.0F - Math.abs(i) / (float) (r + 1));
            float a = 0.34F * f;
            double wx = cx + i;
            quadXZ(vertices, matrix, camera, wx - lw, cz - r, wx + lw, cz + r + 1, y,
                    0.45F, 0.90F, 1.00F, a);
            double wz = cz + i;
            quadXZ(vertices, matrix, camera, cx - r, wz - lw, cx + r + 1, wz + lw, y,
                    0.45F, 0.90F, 1.00F, a);
        }
    }

    private static void quadXZ(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                               double x0, double z0, double x1, double z1, double y,
                               float r, float g, float b, float a) {
        quad4(vertices, matrix, camera,
                x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1,
                r, g, b, a);
    }

    private static void quad4(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                              double x0, double y0, double z0, double x1, double y1, double z1,
                              double x2, double y2, double z2, double x3, double y3, double z3,
                              float r, float g, float b, float a) {
        vertex(vertices, matrix, camera, x0, y0, z0, r, g, b, a);
        vertex(vertices, matrix, camera, x1, y1, z1, r, g, b, a);
        vertex(vertices, matrix, camera, x2, y2, z2, r, g, b, a);
        vertex(vertices, matrix, camera, x3, y3, z3, r, g, b, a);
    }

    private static float fade(int offset, int radius) {
        double dist = Math.abs((double) offset) / Math.max(1, radius);
        double value = 1.0D - dist * 0.68D;
        return (float) Math.max(0.0D, Math.min(1.0D, value));
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                               double x, double y, double z, float r, float g, float b, float a) {
        vertices.vertex(matrix, (float) (x - camera.x), (float) (y - camera.y), (float) (z - camera.z))
                .color(r, g, b, a)
                .endVertex();
    }
}
