package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

/** 编辑器悬停高亮、多方块完整虚影、选区/剪贴板预览，以及未连通/破口三维诊断高亮。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardGhostRenderer {

    private static final int DETAIL_PREVIEW_LIMIT = 512;
    private static final long WIRE_SCAN_INTERVAL_MS = 500L;
    private static final List<BlockPos> CACHED_UNWIRED_CONSUMERS = new java.util.ArrayList<>();
    private static long lastWireScanMs;

    static void clearCache() {
        CACHED_UNWIRED_CONSUMERS.clear();
        lastWireScanMs = 0L;
    }

    private ShipyardGhostRenderer() {
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        boolean inEditor = ShipyardClient.editorActive();
        boolean inFirstPerson = ShipyardClient.firstPersonActive();
        if (!inEditor && !inFirstPerson) {
            return;
        }
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS
                || event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            ShipyardClient.setCameraMatrices(new Matrix4f(event.getPoseStack().last().pose()),
                    new Matrix4f(event.getProjectionMatrix()), event.getCamera().getPosition());
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (inEditor) {
            if (ShipyardClient.matricesReady() && mc.getWindow() != null
                    && !ShipyardClient.isPointerOverUi()) {
                ShipyardClient.updateTarget(ShipyardClient.lastMouseX(), ShipyardClient.lastMouseY(),
                        mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
            }
        } else {
            ShipyardClient.updateFirstPersonTarget();
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        Matrix4f matrix = pose.last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        float pulse = 0.5F + 0.5F * Mth.sin((mc.level.getGameTime() + event.getPartialTick()) * 0.16F);
        renderBoxVfxs(pose, matrix, buffers, camera);

        if (ShipyardClient.dragActive()) {
            renderDragPreview(pose, matrix, buffers, camera, pulse);
            return;
        }

        if (ShipyardClient.showDiagnostics()) {
            renderDiagnostics(pose, matrix, buffers, camera, pulse);
        }
        if (ShipyardClient.showCompartments()) {
            renderCompartments(pose, matrix, buffers, camera);
        }
        if (ShipyardClient.floodPreviewEnabled() && !ShipyardClient.floodPreviewCells().isEmpty()) {
            renderCellBatchPreview(pose, matrix, buffers, camera, ShipyardClient.floodPreviewCells(),
                    0.15F, 0.65F, 1.00F, 0.28F + 0.10F * pulse, ShipyardShapes.MIRROR_NONE, 0);
        }
        boolean interactWire = inFirstPerson && !ShipyardClient.firstPersonBuildMode()
                && ShipyardClient.interactTool() == ShipyardClient.InteractTool.WIRE;
        if (ShipyardClient.showWiring() || ShipyardClient.toolMode() == ShipyardClient.ToolMode.WIRE || interactWire) {
            renderWiring(pose, buffers, camera);
        }
        if (ShipyardClient.showRuler()) {
            renderRuler(pose, buffers, camera);
        }
        if (inEditor && !ShipyardClient.repairPreviewCells().isEmpty()) {
            renderCellBatchPreview(pose, matrix, buffers, camera, ShipyardClient.repairPreviewCells(),
                    0.25F, 0.92F, 0.60F, 0.22F + 0.10F * pulse,
                    ShipyardShapes.MIRROR_NONE, 0);
        }
        if (inEditor && ShipyardClient.hoveredLogEntry() != null) {
            var log = ShipyardClient.hoveredLogEntry();
            AABB box = new AABB(
                    log.minPos().getX(), log.minPos().getY(), log.minPos().getZ(),
                    log.maxPos().getX() + 1.0D, log.maxPos().getY() + 1.0D, log.maxPos().getZ() + 1.0D)
                    .inflate(0.03D)
                    .move(-camera.x, -camera.y, -camera.z);
            float lr = log.undone() ? 0.90F : 0.28F;
            float lg = log.undone() ? 0.65F : 0.94F;
            float lb = log.undone() ? 0.25F : 1.00F;
            LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()), box, lr, lg, lb, 0.95F);
            buffers.endBatch(RenderType.lines());
        }

        byte mirror = ShipyardClient.mirrorAxis();
        int mirrorCoord = ShipyardClient.mirrorCoord();
        BlockPos target = ShipyardClient.target();
        if (target != null) {
            boolean eraseMode = inEditor
                    ? ShipyardClient.toolMode() == ShipyardClient.ToolMode.BOX_ERASE
                    : ShipyardClient.firstPersonBuildMode()
                    && ShipyardClient.fpTool() == ShipyardClient.FpTool.BOX_ERASE;
            float r = 1.0F;
            float g = eraseMode ? 0.25F : 0.92F;
            float b = eraseMode ? 0.25F : 0.65F;
            float a = eraseMode ? 0.90F : 0.78F;
            drawWireCube(pose, buffers, camera, target, 0.004D, r, g, b, a);
            if (mirror != ShipyardShapes.MIRROR_NONE) {
                BlockPos mTarget = ShipyardShapes.mirrorPos(target, mirror, mirrorCoord);
                if (!mTarget.equals(target)) {
                    drawWireCube(pose, buffers, camera, mTarget, 0.004D, 0.25F, 0.90F, 1.0F, 0.65F);
                }
            }
        }

        if (inFirstPerson && !ShipyardClient.firstPersonBuildMode()) {
            renderInteractHints(pose, buffers, camera, target, pulse);
            return;
        }
        if (inFirstPerson && ShipyardClient.firstPersonBuildMode()) {
            ShipyardClient.FpTool fp = ShipyardClient.fpTool();
            if (fp == ShipyardClient.FpTool.WAND_EXTRUDE) {
                List<BlockPos> cells = ShipyardClient.firstPersonWandPreview();
                if (!cells.isEmpty()) {
                    renderCellBatchPreview(pose, matrix, buffers, camera, cells,
                            0.28F, 0.88F, 0.72F, 0.16F + 0.10F * pulse, mirror, mirrorCoord);
                }
                return;
            }
            if (fp == ShipyardClient.FpTool.REPLACE_BRUSH) {
                List<BlockPos> cells = ShipyardClient.firstPersonReplacePreview();
                if (!cells.isEmpty()) {
                    renderCellBatchPreview(pose, matrix, buffers, camera, cells,
                            0.30F, 0.92F, 0.55F, 0.18F + 0.10F * pulse, mirror, mirrorCoord);
                }
                return;
            }
            if (fp == ShipyardClient.FpTool.BOX_ERASE || fp == ShipyardClient.FpTool.WIRE) {
                return;
            }
        }

        BlockPos pos = ShipyardClient.placePos();
        if (pos == null) {
            return;
        }
        if (inEditor && ShipyardClient.toolMode() == ShipyardClient.ToolMode.PASTE && ShipyardClient.hasClipboard()) {
            renderPastePreview(mc, pose, matrix, buffers, camera,
                    pos.offset(ShipyardClient.pasteNudgeOffset()), pulse, mirror, mirrorCoord);
            return;
        }

        if (ShipyardClient.ghostState() == null
                || (inEditor && (ShipyardClient.toolMode() == ShipyardClient.ToolMode.BOX_ERASE
                || ShipyardClient.toolMode() == ShipyardClient.ToolMode.REPLACE
                || ShipyardClient.toolMode() == ShipyardClient.ToolMode.COPY_SELECT
                || ShipyardClient.toolMode() == ShipyardClient.ToolMode.CUT_SELECT
                || ShipyardClient.toolMode() == ShipyardClient.ToolMode.WIRE))) {
            return;
        }
        float alpha = 0.10F + 0.09F * pulse;
        BlockState ghost = ShipyardClient.ghostState();
        renderGhostBlock(mc, pose, matrix, buffers, camera, pos, ghost, 1.0F, 0.55F, 0.18F, alpha);
        drawWireCube(pose, buffers, camera, pos, 0.003D, 1.0F, 0.68F, 0.25F, 0.85F);

        if (mirror != ShipyardShapes.MIRROR_NONE) {
            BlockPos mPos = ShipyardShapes.mirrorPos(pos, mirror, mirrorCoord);
            if (!mPos.equals(pos)) {
                BlockState mGhost = ShipyardShapes.mirrorState(ghost, mirror);
                renderGhostBlock(mc, pose, matrix, buffers, camera, mPos, mGhost,
                        0.25F, 0.85F, 1.0F, alpha * 0.9F);
                drawWireCube(pose, buffers, camera, mPos, 0.003D, 0.25F, 0.90F, 1.0F, 0.80F);
            }
        }
    }

    private static void renderDiagnostics(PoseStack pose, Matrix4f matrix,
                                          MultiBufferSource.BufferSource buffers,
                                          Vec3 camera, float pulse) {
        ShipyardStatusPacket status = ShipyardClient.status();
        if (status == null) {
            return;
        }
        List<BlockPos> disconnected = status.disconnectedPos();
        List<BlockPos> leaks = status.leakPos();
        if (disconnected.isEmpty() && leaks.isEmpty()) {
            return;
        }
        float alpha = 0.10F + 0.09F * pulse;
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        final double maxDistSq = 96.0D * 96.0D;
        for (BlockPos pos : disconnected) {
            if (pos.distToCenterSqr(camera.x, camera.y, camera.z) > maxDistSq) {
                continue;
            }
            drawBox(vertices, matrix, camera,
                    pos.getX() - 0.01F, pos.getY() - 0.01F, pos.getZ() - 0.01F,
                    pos.getX() + 1.01F, pos.getY() + 1.01F, pos.getZ() + 1.01F,
                    1.0F, 0.18F, 0.18F, alpha);
        }
        for (BlockPos pos : leaks) {
            if (pos.distToCenterSqr(camera.x, camera.y, camera.z) > maxDistSq) {
                continue;
            }
            drawBox(vertices, matrix, camera,
                    pos.getX() + 0.04F, pos.getY() + 0.04F, pos.getZ() + 0.04F,
                    pos.getX() + 0.96F, pos.getY() + 0.96F, pos.getZ() + 0.96F,
                    1.0F, 0.82F, 0.15F, alpha * 0.9F);
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        VertexConsumer diagLines = buffers.getBuffer(RenderType.lines());
        for (BlockPos pos : disconnected) {
            if (camera.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= maxDistSq) {
                drawWireCube(pose, diagLines, camera, pos, 0.015D, 1.0F, 0.22F, 0.22F, 0.90F);
            }
        }
        for (BlockPos pos : leaks) {
            if (camera.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= maxDistSq) {
                drawWireCube(pose, diagLines, camera, pos, -0.02D, 1.0F, 0.85F, 0.20F, 0.75F);
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void renderRuler(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        ShipyardStatusPacket status = ShipyardClient.status();
        if (status == null || status.minPos() == null || status.maxPos() == null) {
            return;
        }
        BlockPos min = status.minPos();
        BlockPos max = status.maxPos();
        drawWireBox(pose, buffers, camera,
                min.getX() - 0.02D, min.getY() - 0.02D, min.getZ() - 0.02D,
                max.getX() + 1.02D, max.getY() + 1.02D, max.getZ() + 1.02D,
                0.35F, 0.85F, 0.55F, 0.55F);
    }

    private static void renderCompartments(PoseStack pose, Matrix4f matrix, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        ShipyardStatusPacket status = ShipyardClient.status();
        if (status == null) {
            return;
        }
        List<BlockPos> ballast = status.ballastFloorCells();
        List<BlockPos> dry = status.dryFloorCells();
        if (ballast.isEmpty() && dry.isEmpty()) {
            // 尚无封闭舱室时用青色虚框高亮船体轮廓，明确反馈“舱室着色已开启但未形成封闭舱”。
            if (status.minPos() != null && status.maxPos() != null) {
                BlockPos min = status.minPos();
                BlockPos max = status.maxPos();
                drawWireBox(pose, buffers, camera,
                        min.getX() - 0.05D, min.getY() - 0.05D, min.getZ() - 0.05D,
                        max.getX() + 1.05D, max.getY() + 1.05D, max.getZ() + 1.05D,
                        0.30F, 0.85F, 1.00F, 0.78F);
            }
            return;
        }
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        double maxDistSq = 128.0D * 128.0D;
        for (BlockPos p : ballast) {
            if (camera.distanceToSqr(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D) > maxDistSq) {
                continue;
            }
            drawBox(vertices, matrix, camera,
                    p.getX() + 0.04F, p.getY() + 0.04F, p.getZ() + 0.04F,
                    p.getX() + 0.96F, p.getY() + 0.75F, p.getZ() + 0.96F,
                    0.20F, 0.62F, 1.00F, 0.42F);
        }
        for (BlockPos p : dry) {
            if (camera.distanceToSqr(p.getX() + 0.5D, p.getY() + 0.5D, p.getZ() + 0.5D) > maxDistSq) {
                continue;
            }
            drawBox(vertices, matrix, camera,
                    p.getX() + 0.06F, p.getY() + 0.04F, p.getZ() + 0.06F,
                    p.getX() + 0.94F, p.getY() + 0.65F, p.getZ() + 0.94F,
                    0.22F, 0.90F, 0.56F, 0.30F);
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void renderWiring(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        ShipyardStatusPacket status = ShipyardClient.status();
        List<com.opamb.barotrauma.world.shipyard.ShipyardValidator.WireLink> links =
                status == null ? List.of() : status.wireLinks();
        BlockPos wireAnchor = ShipyardClient.wireAnchor();
        if (links.isEmpty() && wireAnchor == null) {
            return;
        }
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f matrix = pose.last().pose();
        BlockPos hovered = ShipyardClient.target();
        for (var link : links) {
            boolean power = link.kind() == com.opamb.barotrauma.world.shipyard.ShipyardValidator.WIRE_POWER;
            boolean highlighted = hovered != null && (hovered.equals(link.from()) || hovered.equals(link.to()));
            float r = highlighted ? 1.00F : (power ? 1.0F : 0.35F);
            float g = highlighted ? 0.98F : (power ? 0.78F : 0.90F);
            float b = highlighted ? 0.62F : (power ? 0.20F : 1.00F);
            drawLine3D(lines, matrix, camera, link.from(), link.to(), r, g, b, highlighted ? 1.0F : 0.85F);
        }
        if (wireAnchor != null) {
            BlockPos end = ShipyardClient.target() != null ? ShipyardClient.target() : ShipyardClient.placePos();
            if (end != null && !end.equals(wireAnchor)) {
                drawLine3D(lines, matrix, camera, wireAnchor, end, 0.35F, 1.00F, 0.75F, 0.95F);
            }
        }
        buffers.endBatch(RenderType.lines());
        if (wireAnchor != null) {
            drawWireCube(pose, buffers, camera, wireAnchor, 0.015D, 0.35F, 1.00F, 0.75F, 0.95F);
        }
        // 沿导线流动的脉冲光点：仅在开启「3D 视图动画」时渲染
        if (ShipyardSettings.world3dAnim()
                && (!links.isEmpty() || (wireAnchor != null && ShipyardClient.target() != null))) {
            float flowT = (System.currentTimeMillis() % 1400L) / 1400.0F;
            VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            for (var link : links) {
                boolean power = link.kind() == com.opamb.barotrauma.world.shipyard.ShipyardValidator.WIRE_POWER;
                float r = power ? 1.0F : 0.45F;
                float g = power ? 0.88F : 0.96F;
                float b = power ? 0.32F : 1.00F;
                drawWirePulse(quads, matrix, camera, link.from(), link.to(), flowT, r, g, b, 0.92F);
                drawWirePulse(quads, matrix, camera, link.from(), link.to(), (flowT + 0.5F) % 1.0F, r, g, b, 0.92F);
            }
            if (wireAnchor != null) {
                BlockPos end = ShipyardClient.target() != null ? ShipyardClient.target() : ShipyardClient.placePos();
                if (end != null && !end.equals(wireAnchor)) {
                    drawWirePulse(quads, matrix, camera, wireAnchor, end, flowT, 0.45F, 1.0F, 0.82F, 0.95F);
                }
            }
            buffers.endBatch(RenderType.debugQuads());
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
        // 连线模式下高亮尚未通电的用电器：500ms 缓存扫描结果并合批绘制，避免每帧扫 1.6 万格。
        Minecraft mc = Minecraft.getInstance();
        if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.WIRE
                && mc.level != null && status != null
                && status.minPos() != null && status.maxPos() != null) {
            long now = System.currentTimeMillis();
            if (now - lastWireScanMs >= WIRE_SCAN_INTERVAL_MS) {
                lastWireScanMs = now;
                CACHED_UNWIRED_CONSUMERS.clear();
                java.util.Set<BlockPos> wired = new java.util.HashSet<>();
                for (var link : links) {
                    if (link.kind() == com.opamb.barotrauma.world.shipyard.ShipyardValidator.WIRE_POWER) {
                        wired.add(link.from());
                    }
                }
                BlockPos min = status.minPos();
                BlockPos max = status.maxPos();
                int minCx = min.getX() >> 4;
                int maxCx = max.getX() >> 4;
                int minCz = min.getZ() >> 4;
                int maxCz = max.getZ() >> 4;
                outer:
                for (int cx = minCx; cx <= maxCx; cx++) {
                    for (int cz = minCz; cz <= maxCz; cz++) {
                        if (!mc.level.hasChunk(cx, cz)) {
                            continue;
                        }
                        var chunk = mc.level.getChunk(cx, cz);
                        for (var be : chunk.getBlockEntities().values()) {
                            if (!(be instanceof com.opamb.barotrauma.ship.PowerConsumer)) {
                                continue;
                            }
                            BlockPos p = be.getBlockPos();
                            if (p.getX() < min.getX() || p.getX() > max.getX()
                                    || p.getY() < min.getY() || p.getY() > max.getY()
                                    || p.getZ() < min.getZ() || p.getZ() > max.getZ()) {
                                continue;
                            }
                            if (!wired.contains(p)) {
                                CACHED_UNWIRED_CONSUMERS.add(p.immutable());
                                if (CACHED_UNWIRED_CONSUMERS.size() >= 48) {
                                    break outer;
                                }
                            }
                        }
                    }
                }
            }
            if (!CACHED_UNWIRED_CONSUMERS.isEmpty()) {
                VertexConsumer wireLines = buffers.getBuffer(RenderType.lines());
                for (BlockPos p : CACHED_UNWIRED_CONSUMERS) {
                    LevelRenderer.renderLineBox(pose, wireLines,
                            p.getX() - 0.025D - camera.x, p.getY() - 0.025D - camera.y, p.getZ() - 0.025D - camera.z,
                            p.getX() + 1.025D - camera.x, p.getY() + 1.025D - camera.y, p.getZ() + 1.025D - camera.z,
                            1.0F, 0.85F, 0.15F, 0.95F);
                }
                buffers.endBatch(RenderType.lines());
            }
        }
    }

    private static void drawLine3D(VertexConsumer lines, Matrix4f matrix, Vec3 camera,
                                   BlockPos a, BlockPos b, float r, float g, float bCol, float alpha) {
        float x0 = (float) (a.getX() + 0.5D - camera.x);
        float y0 = (float) (a.getY() + 0.5D - camera.y);
        float z0 = (float) (a.getZ() + 0.5D - camera.z);
        float x1 = (float) (b.getX() + 0.5D - camera.x);
        float y1 = (float) (b.getY() + 0.5D - camera.y);
        float z1 = (float) (b.getZ() + 0.5D - camera.z);
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) {
            return;
        }
        float nx = dx / len;
        float ny = dy / len;
        float nz = dz / len;
        lines.vertex(matrix, x0, y0, z0).color(r, g, bCol, alpha).normal(nx, ny, nz).endVertex();
        lines.vertex(matrix, x1, y1, z1).color(r, g, bCol, alpha).normal(nx, ny, nz).endVertex();
    }

    private static void renderPastePreview(Minecraft mc, PoseStack pose, Matrix4f matrix,
                                           MultiBufferSource.BufferSource buffers,
                                           Vec3 camera, BlockPos anchor, float pulse,
                                           byte mirror, int mirrorCoord) {
        List<ShipyardClient.ClipboardBlock> entries = ShipyardClient.rotatedClipboard();
        if (entries.isEmpty()) {
            return;
        }
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        boolean anyConflict = false;
        for (ShipyardClient.ClipboardBlock entry : entries) {
            BlockPos p = anchor.offset(entry.rel());
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
            if (!anyConflict && (!ShipyardClient.insidePlot(p) || !mc.level.getBlockState(p).canBeReplaced())) {
                anyConflict = true;
            }
        }
        drawWireBox(pose, buffers, camera,
                minX - 0.006D, minY - 0.006D, minZ - 0.006D,
                maxX + 1.006D, maxY + 1.006D, maxZ + 1.006D,
                anyConflict ? 1.0F : 0.55F, anyConflict ? 0.25F : 0.48F, anyConflict ? 0.25F : 1.0F, 0.95F);

        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        float alpha = 0.18F + 0.12F * pulse;
        if (entries.size() <= DETAIL_PREVIEW_LIMIT) {
            for (ShipyardClient.ClipboardBlock entry : entries) {
                BlockPos p = anchor.offset(entry.rel());
                boolean conflict = !ShipyardClient.insidePlot(p) || !mc.level.getBlockState(p).canBeReplaced();
                float r = conflict ? 1.0F : 0.55F;
                float g = conflict ? 0.18F : 0.48F;
                float b = conflict ? 0.18F : 1.0F;
                drawBox(vertices, matrix, camera,
                        p.getX() + 0.02F, p.getY() + 0.02F, p.getZ() + 0.02F,
                        p.getX() + 0.98F, p.getY() + 0.98F, p.getZ() + 0.98F,
                        r, g, b, alpha);
                if (mirror != ShipyardShapes.MIRROR_NONE) {
                    BlockPos mp = ShipyardShapes.mirrorPos(p, mirror, mirrorCoord);
                    if (!mp.equals(p) && ShipyardClient.insidePlot(mp)) {
                        drawBox(vertices, matrix, camera,
                                mp.getX() + 0.02F, mp.getY() + 0.02F, mp.getZ() + 0.02F,
                                mp.getX() + 0.98F, mp.getY() + 0.98F, mp.getZ() + 0.98F,
                                0.25F, 0.85F, 1.0F, alpha * 0.85F);
                    }
                }
            }
        } else {
            drawBox(vertices, matrix, camera,
                    minX + 0.01F, minY + 0.01F, minZ + 0.01F,
                    maxX + 0.99F, maxY + 0.99F, maxZ + 0.99F,
                    0.55F, 0.48F, 1.0F, alpha);
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void renderDragPreview(PoseStack pose, Matrix4f matrix,
                                          MultiBufferSource.BufferSource buffers,
                                          Vec3 camera, float pulse) {
        BlockPos anchor = ShipyardClient.dragAnchor();
        BlockPos current = ShipyardClient.dragCurrent();
        byte mode = ShipyardClient.dragMode();
        int modeLimit = ShipyardShapes.maxVolumeForMode(mode);
        long count = mode == ShipyardShapes.MODE_ELLIPSOID
                ? ShipyardShapes.collectCells(anchor, current, mode, ShipyardShapes.MAX_VOLUME).size()
                : ShipyardShapes.estimateCount(anchor, current, mode);
        boolean overLimit = count > modeLimit || count <= 0;

        float r;
        float g;
        float b;
        if (overLimit) {
            r = 1.0F;
            g = 0.15F;
            b = 0.15F;
        } else if (mode == ShipyardShapes.MODE_CLEAR) {
            r = 1.0F;
            g = 0.30F;
            b = 0.25F;
        } else if (mode == ShipyardShapes.MODE_COPY) {
            r = 0.55F;
            g = 0.48F;
            b = 1.00F;
        } else if (mode == ShipyardShapes.MODE_REPLACE) {
            r = 0.25F;
            g = 0.88F;
            b = 0.65F;
        } else if (mode == ShipyardShapes.MODE_ELLIPSOID) {
            r = 0.35F;
            g = 0.90F;
            b = 0.75F;
        } else if (ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD) {
            r = 1.00F;
            g = 0.86F;
            b = 0.18F;
        } else if (mode == ShipyardShapes.MODE_LINE) {
            r = 0.30F;
            g = 0.90F;
            b = 1.0F;
        } else {
            r = 1.0F;
            g = 0.62F;
            b = 0.20F;
        }

        int minX = Math.min(anchor.getX(), current.getX());
        int minY = Math.min(anchor.getY(), current.getY());
        int minZ = Math.min(anchor.getZ(), current.getZ());
        int maxX = Math.max(anchor.getX(), current.getX());
        int maxY = Math.max(anchor.getY(), current.getY());
        int maxZ = Math.max(anchor.getZ(), current.getZ());

        drawWireBox(pose, buffers, camera,
                minX - 0.005D, minY - 0.005D, minZ - 0.005D,
                maxX + 1.005D, maxY + 1.005D, maxZ + 1.005D,
                r, g, b, 0.95F);

        byte mirror = ShipyardClient.mirrorAxis();
        int mirrorCoord = ShipyardClient.mirrorCoord();
        if (mirror != ShipyardShapes.MIRROR_NONE && mode != ShipyardShapes.MODE_COPY) {
            BlockPos ma = ShipyardShapes.mirrorPos(new BlockPos(minX, minY, minZ), mirror, mirrorCoord);
            BlockPos mb = ShipyardShapes.mirrorPos(new BlockPos(maxX, maxY, maxZ), mirror, mirrorCoord);
            drawWireBox(pose, buffers, camera,
                    Math.min(ma.getX(), mb.getX()) - 0.005D,
                    Math.min(ma.getY(), mb.getY()) - 0.005D,
                    Math.min(ma.getZ(), mb.getZ()) - 0.005D,
                    Math.max(ma.getX(), mb.getX()) + 1.005D,
                    Math.max(ma.getY(), mb.getY()) + 1.005D,
                    Math.max(ma.getZ(), mb.getZ()) + 1.005D,
                    0.25F, 0.90F, 1.0F, 0.85F);
        }

        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        float alpha = 0.16F + 0.12F * pulse;

        if (!overLimit && mode != ShipyardShapes.MODE_COPY && count <= DETAIL_PREVIEW_LIMIT) {
            List<BlockPos> cells = ShipyardShapes.collectCells(anchor, current, mode, DETAIL_PREVIEW_LIMIT);
            boolean scaffoldMode = ShipyardClient.toolMode() == ShipyardClient.ToolMode.SCAFFOLD;
            for (int i = 0; i < cells.size(); i++) {
                BlockPos cell = cells.get(i);
                boolean mark = scaffoldMode && i > 0 && (i + 1) % 5 == 0;
                boolean alt = scaffoldMode && !mark && (i % 2 == 1);
                float cr = mark ? 0.96F : alt ? 1.00F : r;
                float cg = mark ? 0.45F : alt ? 0.96F : g;
                float cb = mark ? 0.12F : alt ? 0.62F : b;
                float ca = mark ? Math.min(0.92F, alpha * 2.2F) : alt ? Math.max(0.10F, alpha * 0.72F) : alpha;
                drawBox(vertices, matrix, camera,
                        cell.getX() + 0.02F, cell.getY() + 0.02F, cell.getZ() + 0.02F,
                        cell.getX() + 0.98F, cell.getY() + 0.98F, cell.getZ() + 0.98F,
                        cr, cg, cb, ca);
                if (mirror != ShipyardShapes.MIRROR_NONE) {
                    BlockPos mCell = ShipyardShapes.mirrorPos(cell, mirror, mirrorCoord);
                    if (!mCell.equals(cell)) {
                        drawBox(vertices, matrix, camera,
                                mCell.getX() + 0.02F, mCell.getY() + 0.02F, mCell.getZ() + 0.02F,
                                mCell.getX() + 0.98F, mCell.getY() + 0.98F, mCell.getZ() + 0.98F,
                                mark ? 1.00F : 0.25F, mark ? 0.48F : 0.85F, mark ? 0.18F : 1.0F, alpha * 0.85F);
                    }
                }
            }
        } else {
            drawBox(vertices, matrix, camera,
                    minX + 0.01F, minY + 0.01F, minZ + 0.01F,
                    maxX + 0.99F, maxY + 0.99F, maxZ + 0.99F,
                    r, g, b, alpha);
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** 第一人称延展法杖与材质替换刷的逐格半透明 + 线框实时预览（同步渲染镜像投影）。 */
    private static void renderCellBatchPreview(PoseStack pose, Matrix4f matrix,
                                               MultiBufferSource.BufferSource buffers,
                                               Vec3 camera, List<BlockPos> cells,
                                               float r, float g, float b, float alpha,
                                               byte mirror, int mirrorCoord) {
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        for (BlockPos cell : cells) {
            drawBox(vertices, matrix, camera,
                    cell.getX() + 0.015F, cell.getY() + 0.015F, cell.getZ() + 0.015F,
                    cell.getX() + 0.985F, cell.getY() + 0.985F, cell.getZ() + 0.985F,
                    r, g, b, alpha);
            if (mirror != ShipyardShapes.MIRROR_NONE) {
                BlockPos mCell = ShipyardShapes.mirrorPos(cell, mirror, mirrorCoord);
                if (!mCell.equals(cell)) {
                    drawBox(vertices, matrix, camera,
                            mCell.getX() + 0.015F, mCell.getY() + 0.015F, mCell.getZ() + 0.015F,
                            mCell.getX() + 0.985F, mCell.getY() + 0.985F, mCell.getZ() + 0.985F,
                            0.25F, 0.85F, 1.0F, alpha * 0.85F);
                }
            }
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        int wireLimit = Math.min(cells.size(), 81);
        VertexConsumer cellLines = buffers.getBuffer(RenderType.lines());
        for (int i = 0; i < wireLimit; i++) {
            BlockPos cell = cells.get(i);
            drawWireCube(pose, cellLines, camera, cell, 0.004D, r, g, b, 0.88F);
            if (mirror != ShipyardShapes.MIRROR_NONE) {
                BlockPos mCell = ShipyardShapes.mirrorPos(cell, mirror, mirrorCoord);
                if (!mCell.equals(cell)) {
                    drawWireCube(pose, cellLines, camera, mCell, 0.004D, 0.25F, 0.90F, 1.0F, 0.68F);
                }
            }
        }
        buffers.endBatch(RenderType.lines());
    }

    private static void renderGhostBlock(Minecraft mc, PoseStack pose, Matrix4f matrix,
                                         MultiBufferSource.BufferSource buffers, Vec3 camera,
                                         BlockPos pos, BlockState ghost,
                                         float r, float g, float b, float alpha) {
        if (ghost.getRenderShape() == RenderShape.MODEL) {
            pose.pushPose();
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 0.55F);
            var ghostType = Sheets.translucentCullBlockSheet();
            mc.getBlockRenderer().renderSingleBlock(ghost, pose, buffers,
                    0xF000F0, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, ghostType);
            buffers.endBatch(ghostType);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            pose.popPose();
        }
        List<BlockPos> footprint = ShipyardShapes.footprintOffsets(ghost);
        if (footprint.size() > 1) {
            int minX = Integer.MAX_VALUE;
            int minY = Integer.MAX_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int maxY = Integer.MIN_VALUE;
            int maxZ = Integer.MIN_VALUE;
            VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            for (BlockPos off : footprint) {
                BlockPos part = pos.offset(off);
                minX = Math.min(minX, part.getX());
                minY = Math.min(minY, part.getY());
                minZ = Math.min(minZ, part.getZ());
                maxX = Math.max(maxX, part.getX());
                maxY = Math.max(maxY, part.getY());
                maxZ = Math.max(maxZ, part.getZ());
                boolean conflict = !mc.level.getBlockState(part).canBeReplaced();
                drawBox(vertices, matrix, camera,
                        part.getX() + 0.02F, part.getY() + 0.02F, part.getZ() + 0.02F,
                        part.getX() + 0.98F, part.getY() + 0.98F, part.getZ() + 0.98F,
                        conflict ? 1.0F : r, conflict ? 0.15F : g, conflict ? 0.15F : b,
                        conflict ? alpha * 1.4F : alpha * 0.85F);
            }
            buffers.endBatch(RenderType.debugQuads());
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            drawWireBox(pose, buffers, camera,
                    minX - 0.004D, minY - 0.004D, minZ - 0.004D,
                    maxX + 1.004D, maxY + 1.004D, maxZ + 1.004D,
                    r, g, b, 0.92F);
            if (ShipyardClient.editorActive()) {
                Direction dir = resolveGhostFacing(ghost);
                drawTopmostSurfaceArrow(matrix, buffers, camera,
                        minX, minY, minZ, maxX + 1.0D, maxY + 1.0D, maxZ + 1.0D,
                        dir, r, g, b);
            }
            return;
        }

        VoxelShape shape = ghost.getShape(mc.level, pos);
        AABB box = shape.isEmpty() ? new AABB(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D) : shape.bounds();
        VertexConsumer vertices = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        drawBox(vertices, matrix, camera,
                (float) (pos.getX() + box.minX + 0.005D),
                (float) (pos.getY() + box.minY + 0.005D),
                (float) (pos.getZ() + box.minZ + 0.005D),
                (float) (pos.getX() + box.maxX - 0.005D),
                (float) (pos.getY() + box.maxY - 0.005D),
                (float) (pos.getZ() + box.maxZ - 0.005D),
                r, g, b, alpha);
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        if (ShipyardClient.editorActive()) {
            Direction dir = resolveGhostFacing(ghost);
            drawTopmostSurfaceArrow(matrix, buffers, camera,
                    pos.getX() + box.minX, pos.getY() + box.minY, pos.getZ() + box.minZ,
                    pos.getX() + box.maxX, pos.getY() + box.maxY, pos.getZ() + box.maxZ,
                    dir, r, g, b);
        }
    }

    private static Direction resolveGhostFacing(BlockState ghost) {
        if (ghost != null) {
            if (ghost.hasProperty(BlockStateProperties.FACING)) {
                return ghost.getValue(BlockStateProperties.FACING);
            }
            if (ghost.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                return ghost.getValue(BlockStateProperties.HORIZONTAL_FACING);
            }
        }
        return ShipyardClient.placementDirection();
    }

    /**
     * 在最高渲染层（关闭深度测试）于方块表面绘制与方块绑定的三维朝向小箭头，支持六向（东南西北上下）。
     * 采用正交双面箭头（杆 + 三角尖），从任意角度与距离都不会被遮挡。
     */
    private static void drawTopmostSurfaceArrow(Matrix4f matrix, MultiBufferSource.BufferSource buffers,
                                                Vec3 camera,
                                                double minX, double minY, double minZ,
                                                double maxX, double maxY, double maxZ,
                                                Direction facing, float r, float g, float b) {
        double cx = (minX + maxX) * 0.5D;
        double cy = (minY + maxY) * 0.5D;
        double cz = (minZ + maxZ) * 0.5D;
        double hx = (maxX - minX) * 0.5D;
        double hy = (maxY - minY) * 0.5D;
        double hz = (maxZ - minZ) * 0.5D;

        double fx = facing.getStepX();
        double fy = facing.getStepY();
        double fz = facing.getStepZ();

        // 两个与朝向正交的局部侧轴 u, v，用于构建十字立体箭头
        double ux, uy, uz, vx, vy, vz;
        if (Math.abs(fy) > 0.5D) {
            ux = 1.0D; uy = 0.0D; uz = 0.0D;
            vx = 0.0D; vy = 0.0D; vz = 1.0D;
        } else {
            ux = -fz; uy = 0.0D; uz = fx;
            vx = 0.0D; vy = 1.0D; vz = 0.0D;
        }

        // 箭头贴合在方块目标朝向表面并明显放大外探，确保一眼看清六向朝向
        double surfaceDist = Math.abs(fx) * hx + Math.abs(fy) * hy + Math.abs(fz) * hz;
        double baseOffset = surfaceDist - 0.12D;
        double neckOffset = surfaceDist + 0.34D;
        double tipOffset = surfaceDist + 0.80D;
        double shaftHalf = 0.095D;
        double headHalf = 0.30D;

        // 提亮为高对比金黄/亮青箭头（先画暗色描边底层，再画亮色主体，亮/暗背景下都清晰）
        float ar = Math.min(1.0F, r * 0.45F + 0.55F);
        float ag = Math.min(1.0F, g * 0.45F + 0.50F);
        float ab = Math.min(1.0F, b * 0.45F + 0.20F);

        // 直接使用 Tesselator + BufferUploader 绕过 RenderType.debugQuads() 强制重开深度测试的问题，
        // 真正处于所有世界方块、虚影与线框的最高层，永不被方块自身或墙体遮挡。
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        try {
            BufferBuilder builder = Tesselator.getInstance().getBuilder();
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            // 暗色高对比底衬
            drawArrowPlane(builder, matrix, camera, cx, cy, cz, fx, fy, fz, ux, uy, uz,
                    baseOffset - 0.03D, neckOffset, tipOffset + 0.06D,
                    shaftHalf + 0.035D, headHalf + 0.055D, 0.05F, 0.07F, 0.09F, 0.88F);
            drawArrowPlane(builder, matrix, camera, cx, cy, cz, fx, fy, fz, vx, vy, vz,
                    baseOffset - 0.03D, neckOffset, tipOffset + 0.06D,
                    shaftHalf + 0.035D, headHalf + 0.055D, 0.05F, 0.07F, 0.09F, 0.88F);
            // 亮色箭头主体
            drawArrowPlane(builder, matrix, camera, cx, cy, cz, fx, fy, fz, ux, uy, uz,
                    baseOffset, neckOffset, tipOffset, shaftHalf, headHalf, ar, ag, ab, 0.98F);
            drawArrowPlane(builder, matrix, camera, cx, cy, cz, fx, fy, fz, vx, vy, vz,
                    baseOffset, neckOffset, tipOffset, shaftHalf, headHalf, ar, ag, ab, 0.98F);
            BufferUploader.drawWithShader(builder.end());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    private static void drawArrowPlane(VertexConsumer v, Matrix4f m, Vec3 cam,
                                       double cx, double cy, double cz,
                                       double fx, double fy, double fz,
                                       double sx, double sy, double sz,
                                       double d0, double d1, double d2,
                                       double sw, double hw,
                                       float r, float g, float b, float a) {
        float bx0 = (float) (cx + fx * d0 - sx * sw - cam.x);
        float by0 = (float) (cy + fy * d0 - sy * sw - cam.y);
        float bz0 = (float) (cz + fz * d0 - sz * sw - cam.z);

        float bx1 = (float) (cx + fx * d0 + sx * sw - cam.x);
        float by1 = (float) (cy + fy * d0 + sy * sw - cam.y);
        float bz1 = (float) (cz + fz * d0 + sz * sw - cam.z);

        float nx1 = (float) (cx + fx * d1 + sx * sw - cam.x);
        float ny1 = (float) (cy + fy * d1 + sy * sw - cam.y);
        float nz1 = (float) (cz + fz * d1 + sz * sw - cam.z);

        float nx0 = (float) (cx + fx * d1 - sx * sw - cam.x);
        float ny0 = (float) (cy + fy * d1 - sy * sw - cam.y);
        float nz0 = (float) (cz + fz * d1 - sz * sw - cam.z);

        quad(v, m, bx0, by0, bz0, bx1, by1, bz1, nx1, ny1, nz1, nx0, ny0, nz0, r, g, b, a);

        // 箭头三角尖（用退化 Quad 绘制）
        float hx0 = (float) (cx + fx * d1 - sx * hw - cam.x);
        float hy0 = (float) (cy + fy * d1 - sy * hw - cam.y);
        float hz0 = (float) (cz + fz * d1 - sz * hw - cam.z);

        float hx1 = (float) (cx + fx * d1 + sx * hw - cam.x);
        float hy1 = (float) (cy + fy * d1 + sy * hw - cam.y);
        float hz1 = (float) (cz + fz * d1 + sz * hw - cam.z);

        float tx = (float) (cx + fx * d2 - cam.x);
        float ty = (float) (cy + fy * d2 - cam.y);
        float tz = (float) (cz + fz * d2 - cam.z);

        quad(v, m, hx0, hy0, hz0, hx1, hy1, hz1, tx, ty, tz, tx, ty, tz, r, g, b, a);
    }

    private static void drawWireCube(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                     Vec3 camera, BlockPos pos, double inflate,
                                     float r, float g, float b, float a) {
        drawWireBox(pose, buffers, camera,
                pos.getX() - inflate, pos.getY() - inflate, pos.getZ() - inflate,
                pos.getX() + 1.0D + inflate, pos.getY() + 1.0D + inflate, pos.getZ() + 1.0D + inflate,
                r, g, b, a);
    }

    private static void drawWireCube(PoseStack pose, VertexConsumer lines,
                                     Vec3 camera, BlockPos pos, double inflate,
                                     float r, float g, float b, float a) {
        drawWireBox(pose, lines, camera,
                pos.getX() - inflate, pos.getY() - inflate, pos.getZ() - inflate,
                pos.getX() + 1.0D + inflate, pos.getY() + 1.0D + inflate, pos.getZ() + 1.0D + inflate,
                r, g, b, a);
    }

    private static void drawWireBox(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                    Vec3 camera,
                                    double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ,
                                    float r, float g, float b, float a) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        drawWireBox(pose, lines, camera, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a);
        buffers.endBatch(RenderType.lines());
    }

    private static void drawWireBox(PoseStack pose, VertexConsumer lines,
                                    Vec3 camera,
                                    double minX, double minY, double minZ,
                                    double maxX, double maxY, double maxZ,
                                    float r, float g, float b, float a) {
        LevelRenderer.renderLineBox(pose, lines,
                minX - camera.x, minY - camera.y, minZ - camera.z,
                maxX - camera.x, maxY - camera.y, maxZ - camera.z,
                r, g, b, a);
    }

    private static void drawBox(VertexConsumer vertices, Matrix4f matrix, Vec3 camera,
                                float wx0, float wy0, float wz0, float wx1, float wy1, float wz1,
                                float r, float g, float b, float a) {
        float x0 = (float) (wx0 - camera.x);
        float y0 = (float) (wy0 - camera.y);
        float z0 = (float) (wz0 - camera.z);
        float x1 = (float) (wx1 - camera.x);
        float y1 = (float) (wy1 - camera.y);
        float z1 = (float) (wz1 - camera.z);
        quad(vertices, matrix, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a);
        quad(vertices, matrix, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        quad(vertices, matrix, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, b, a);
        quad(vertices, matrix, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, r, g, b, a);
        quad(vertices, matrix, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, r, g, b, a);
        quad(vertices, matrix, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, b, a);
    }

    private static void renderBoxVfxs(PoseStack pose, Matrix4f matrix, MultiBufferSource.BufferSource buffers, Vec3 camera) {
        List<ShipyardAnim.BoxVfx> vfxs = ShipyardAnim.activeBoxVfxs();
        if (vfxs.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        VertexConsumer vfxLines = buffers.getBuffer(RenderType.lines());
        for (ShipyardAnim.BoxVfx vfx : vfxs) {
            float p = vfx.progress(now);
            float fade = 1.0F - ShipyardAnim.easeOutCubic(p);
            int c = vfx.color();
            float r = ((c >>> 16) & 0xFF) / 255.0F;
            float g = ((c >>> 8) & 0xFF) / 255.0F;
            float b = (c & 0xFF) / 255.0F;
            double expand = 0.04D * (1.0D - p);
            drawWireBox(pose, vfxLines, camera,
                    vfx.min().getX() - expand, vfx.min().getY() - expand, vfx.min().getZ() - expand,
                    vfx.max().getX() + 1.0D + expand, vfx.max().getY() + 1.0D + expand, vfx.max().getZ() + 1.0D + expand,
                    r, g, b, 0.88F * fade);
        }
        buffers.endBatch(RenderType.lines());
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        for (ShipyardAnim.BoxVfx vfx : vfxs) {
            if (!vfx.scanPlane()) {
                continue;
            }
            float p = vfx.progress(now);
            float fade = 1.0F - p * p;
            int c = vfx.color();
            float r = ((c >>> 16) & 0xFF) / 255.0F;
            float g = ((c >>> 8) & 0xFF) / 255.0F;
            float b = (c & 0xFF) / 255.0F;
            float scanY = Mth.lerp(ShipyardAnim.easeOutCubic(p), vfx.min().getY(), vfx.max().getY() + 1.0F);
            float x0 = (float) (vfx.min().getX() - camera.x);
            float z0 = (float) (vfx.min().getZ() - camera.z);
            float x1 = (float) (vfx.max().getX() + 1.0D - camera.x);
            float z1 = (float) (vfx.max().getZ() + 1.0D - camera.z);
            float y = (float) (scanY - camera.y);
            quad(quads, matrix, x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, r, g, b, 0.28F * fade);
        }
        buffers.endBatch(RenderType.debugQuads());
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    private static void drawWirePulse(VertexConsumer quads, Matrix4f matrix, Vec3 camera,
                                      BlockPos from, BlockPos to, float t,
                                      float r, float g, float b, float a) {
        double px = Mth.lerp(t, from.getX() + 0.5D, to.getX() + 0.5D);
        double py = Mth.lerp(t, from.getY() + 0.5D, to.getY() + 0.5D);
        double pz = Mth.lerp(t, from.getZ() + 0.5D, to.getZ() + 0.5D);
        float s = 0.085F;
        drawBox(quads, matrix, camera,
                (float) (px - s), (float) (py - s), (float) (pz - s),
                (float) (px + s), (float) (py + s), (float) (pz + s),
                r, g, b, a);
    }

    private static void renderInteractHints(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                            Vec3 camera, BlockPos target, float pulse) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        ShipyardClient.InteractTool tool = ShipyardClient.interactTool();
        if (tool == ShipyardClient.InteractTool.WRENCH && target != null) {
            BlockState state = mc.level.getBlockState(target);
            net.minecraft.core.Direction facing = null;
            if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
                facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
            } else if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING)) {
                facing = state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
            }
            if (facing != null) {
                double cx = target.getX() + 0.5D - camera.x;
                double cy = target.getY() + 0.5D - camera.y;
                double cz = target.getZ() + 0.5D - camera.z;
                double ex = cx + facing.getStepX() * 0.95D;
                double ey = cy + facing.getStepY() * 0.95D;
                double ez = cz + facing.getStepZ() * 0.95D;
                VertexConsumer lines = buffers.getBuffer(RenderType.lines());
                Matrix4f mat = pose.last().pose();
                lines.vertex(mat, (float) cx, (float) cy, (float) cz)
                        .color(0.95F, 0.65F, 0.25F, 0.95F).normal(0.0F, 1.0F, 0.0F).endVertex();
                lines.vertex(mat, (float) ex, (float) ey, (float) ez)
                        .color(0.95F, 0.88F, 0.35F, 0.95F).normal(0.0F, 1.0F, 0.0F).endVertex();
                buffers.endBatch(RenderType.lines());
            }
        } else if (tool == ShipyardClient.InteractTool.PROBE
                && ShipyardClient.probeUntilMs() > System.currentTimeMillis()
                && ShipyardClient.probeLeakPos() != null) {
            BlockPos leak = ShipyardClient.probeLeakPos();
            drawWireCube(pose, buffers, camera, leak, 0.015D, 1.0F, 0.28F, 0.24F, 0.65F + 0.30F * pulse);
        }
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float r, float g, float b, float a) {
        vertex(vertices, matrix, x0, y0, z0, r, g, b, a);
        vertex(vertices, matrix, x1, y1, z1, r, g, b, a);
        vertex(vertices, matrix, x2, y2, z2, r, g, b, a);
        vertex(vertices, matrix, x3, y3, z3, r, g, b, a);
    }

    private static void vertex(VertexConsumer vertices, Matrix4f matrix,
                               float x, float y, float z, float r, float g, float b, float a) {
        vertices.vertex(matrix, x, y, z).color(r, g, b, a).endVertex();
    }
}
