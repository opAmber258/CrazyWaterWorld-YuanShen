package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.event.WorldInteractionTargets;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.WorldLabelSelectPacket;
import com.opamb.barotrauma.ship.vs.VsBlockHit;
import com.opamb.barotrauma.ship.vs.VsClientTurret;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHighlightEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class WorldLabelClient {
    static final KeyMapping SHOW = new KeyMapping("key.barotrauma.interaction_labels",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT,
            "key.categories.barotrauma");

    private static final int WHITE = 0xFFFFFFFF;
    private static final int CYAN = 0xFF00FFFF;
    private static final int PADDING = 4;
    private static boolean active;
    private static boolean requireRelease;
    private static boolean restoreGrab;
    private static List<Label> labels = List.of();
    private static ClientLevel ownerLevel;
    private static int drawnWidth;
    private static int drawnHeight;

    private record Candidate(Component name, Vec3 anchor, double distanceSq, BlockPos owner,
                             WorldLabelSelectPacket target, boolean selectable) {}

    private record Label(Candidate candidate, int anchorX, int anchorY, WorldLabelLayout.Rect bounds) {}

    private WorldLabelClient() {}

    static boolean active() {
        return active;
    }

    public static void lostFocus() {
        // GLFW can deliver a synthetic release on blur, or return with the key still held.
        requireRelease = true;
        end(Minecraft.getInstance(), false);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) update(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) update(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (active || SHOW.getKey().equals(InputConstants.getKey(event.getKey(), event.getScanCode()))) {
            update(Minecraft.getInstance());
        }
    }

    private static void update(Minecraft mc) {
        if (mc.getWindow() == null || !mc.isWindowActive()) return;
        boolean down = keyHeld(mc);
        boolean inWorld = mc.screen == null && mc.getOverlay() == null && mc.player != null
                && mc.player.isAlive() && !mc.isPaused();
        boolean inPlay = inWorld && !mc.player.isSpectator()
                && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && !ShipyardClient.inShipyard() && !TurretClient.isActive() && !mc.options.hideGui;
        if (active && (!inPlay || mc.level != ownerLevel)) {
            requireRelease = down;
            end(mc, inWorld && mc.level == ownerLevel);
        }
        if (!down) requireRelease = false;
        if (inWorld && !active && !down && restoreGrab) {
            restoreGrab = false;
            mc.mouseHandler.grabMouse();
        }
        if (!inPlay || requireRelease) return;
        if (!down && active) {
            end(mc, true);
        } else if (down && !active) {
            active = true;
            ownerLevel = mc.level;
            restoreGrab |= mc.mouseHandler.isMouseGrabbed();
            clearClick(mc.options.keyAttack);
            clearClick(mc.options.keyUse);
            mc.mouseHandler.releaseMouse();
            mc.mouseHandler.cursorEntered();
            BarotraumaMod.LOGGER.debug("[world-label] held key={} camera={}/{} restoreGrab={}",
                    SHOW.saveString(), mc.player.getYRot(), mc.player.getXRot(), restoreGrab);
        }
    }

    private static boolean keyHeld(Minecraft mc) {
        var key = SHOW.getKey();
        if (SHOW.isUnbound() || !SHOW.getKeyModifier().isActive(KeyConflictContext.IN_GAME)) return false;
        long window = mc.getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> SHOW.isDown();
        };
    }

    private static void clearClick(KeyMapping key) {
        key.setDown(false);
        while (key.consumeClick()) {
            // Don't send a world action queued just before the pointer was released.
        }
    }

    private static void end(Minecraft mc, boolean recapture) {
        if (!active) return;
        active = false;
        ownerLevel = null;
        labels = List.of();
        if (recapture && restoreGrab) {
            restoreGrab = false;
            mc.mouseHandler.grabMouse();
        } else if (mc.screen != null || mc.getOverlay() != null || mc.level == null) {
            // Screens manage their own cursor and vanilla grabs it when returning to play.
            restoreGrab = false;
        }
        BarotraumaMod.LOGGER.debug("[world-label] released grabbed={} screen={} camera={}/{}",
                mc.mouseHandler.isMouseGrabbed(), mc.screen == null ? "world" : mc.screen.getClass().getSimpleName(),
                mc.player == null ? null : mc.player.getYRot(), mc.player == null ? null : mc.player.getXRot());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        update(mc);
        if (!active || mc.screen != null) return;
        // Vanilla reacquires on any world mouse press if ungrabbed. Replace that action here.
        event.setCanceled(true);
        var key = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
        if (event.getAction() == GLFW.GLFW_PRESS && !SHOW.isActiveAndMatches(key)
                && mc.options.keyAttack.isActiveAndMatches(key)) select(mc);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!active || mc.screen != null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
        if (event.isAttack() && !mc.options.keyAttack.getKey().equals(SHOW.getKey())) select(mc);
    }

    private static void select(Minecraft mc) {
        Label label = hovered(mc);
        if (label == null || !label.candidate.selectable) return;
        BarotraumaMod.LOGGER.debug("[world-label] click name={} request={}",
                label.candidate.name.getString(), label.candidate.target);
        ModNetwork.sendToServer(label.candidate.target);
    }

    @SubscribeEvent
    public static void onCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (active && event.getOverlay() == VanillaGuiOverlay.CROSSHAIR.type()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onBlockOutline(RenderHighlightEvent.Block event) {
        if (active) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void renderWorld(RenderLevelStageEvent event) {
        if (!active || event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.level != ownerLevel || mc.player == null) return;
        Vec3 eye = mc.player.getEyePosition();
        ArrayList<Candidate> visible = new ArrayList<>();
        double blockReach = mc.player.getBlockReach();
        if (blockReach > 0) {
            // Include shapes that stick out of the cell they belong to. The hit itself must be in reach.
            int radius = Mth.ceil(blockReach) + 1;
            findBlocks(mc, BlockPos.containing(eye), radius, visible);
            VsClientTurret.nearbyYardCenters(mc.level, eye, pos -> findBlocks(mc, pos, radius, visible));
        }
        double entityReach = mc.player.getEntityReach();
        for (ItemEntity item : mc.level.getEntitiesOfClass(ItemEntity.class,
                new AABB(eye, eye).inflate(entityReach))) {
            if (!WorldInteractionTargets.loose(mc.player, item)) continue;
            Vec3 anchor = item.getPosition(event.getPartialTick()).add(0, item.getBbHeight() / 2, 0);
            visible.add(new Candidate(item.getItem().getItem().getDescription(), anchor,
                    eye.distanceToSqr(item.getBoundingBox().getCenter()), null,
                    new WorldLabelSelectPacket(null, item.getId()), true));
        }
        visible.sort(Comparator.comparingDouble(Candidate::distanceSq)
                .thenComparingDouble(value -> value.anchor.x)
                .thenComparingDouble(value -> value.anchor.y)
                .thenComparingDouble(value -> value.anchor.z)
                .thenComparingInt(value -> value.target.id()));
        project(event, mc, visible);
        Label hovered = hovered(mc);
        if (hovered != null) outline(event, mc, hovered.candidate);
    }

    private static void findBlocks(Minecraft mc, BlockPos center, int radius, List<Candidate> candidates) {
        BlockPos min = center.offset(-radius, -radius, -radius);
        BlockPos max = center.offset(radius, radius, radius);
        int minY = Math.max(min.getY(), mc.level.getMinBuildHeight());
        int maxY = Math.min(max.getY(), mc.level.getMaxBuildHeight() - 1);
        for (int x = min.getX() >> 4; x <= max.getX() >> 4; x++) {
            for (int z = min.getZ() >> 4; z <= max.getZ() >> 4; z++) {
                var chunk = mc.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int y = minY >> 4; y <= maxY >> 4; y++) {
                    var section = chunk.getSection(chunk.getSectionIndex(y << 4));
                    if (!section.getStates().maybeHas(WorldInteractionTargets::hasLabel)) continue;
                    for (BlockPos pos : BlockPos.betweenClosed(
                            Math.max(min.getX(), x << 4), Math.max(minY, y << 4), Math.max(min.getZ(), z << 4),
                            Math.min(max.getX(), (x << 4) + 15), Math.min(maxY, (y << 4) + 15),
                            Math.min(max.getZ(), (z << 4) + 15))) {
                        var state = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        if (!WorldInteractionTargets.hasLabel(state)) continue;
                        var target = WorldInteractionTargets.block(mc.player, pos, state);
                        if (target == null) continue;
                        candidates.add(new Candidate(state.getBlock().getName(), target.anchor(),
                                target.distanceSq(), target.owner(),
                                new WorldLabelSelectPacket(pos.immutable(), BuiltInRegistries.BLOCK.getId(state.getBlock())),
                                WorldInteractionTargets.canSelect(state)));
                    }
                }
            }
        }
    }

    private static void project(RenderLevelStageEvent event, Minecraft mc, List<Candidate> candidates) {
        drawnWidth = mc.getWindow().getGuiScaledWidth();
        drawnHeight = mc.getWindow().getGuiScaledHeight();
        var matrix = new Matrix4f(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
        var camera = event.getCamera().getPosition();
        var occupied = new ArrayList<WorldLabelLayout.Rect>();
        var projected = new ArrayList<Label>();
        var drawnBlocks = new HashSet<BlockPos>();
        for (Candidate candidate : candidates) {
            if (drawnBlocks.contains(candidate.owner)) continue;
            Vec2 screen = projectAnchor(matrix, candidate.anchor.subtract(camera), drawnWidth, drawnHeight);
            if (screen == null) continue;
            int x = Math.round(screen.x);
            int y = Math.round(screen.y);
            int h = mc.font.lineHeight + 2 * PADDING;
            int w = mc.font.width(candidate.name) + 2 * PADDING;
            var box = WorldLabelLayout.place(x, y, w, h, drawnWidth, drawnHeight - 24, occupied);
            if (box == null) continue;
            occupied.add(box);
            projected.add(new Label(candidate, x, y, box));
            if (candidate.owner != null) drawnBlocks.add(candidate.owner);
        }
        labels = projected;
    }

    @org.jetbrains.annotations.Nullable
    static Vec2 projectAnchor(Matrix4f matrix, Vec3 relative, int width, int height) {
        var point = matrix.transform(new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1));
        if (point.w <= 0 || Math.abs(point.x) > point.w || Math.abs(point.y) > point.w
                || Math.abs(point.z) > point.w) return null;
        return new Vec2((point.x / point.w + 1) * width / 2, (1 - point.y / point.w) * height / 2);
    }

    private static void outline(RenderLevelStageEvent event, Minecraft mc, Candidate candidate) {
        var buffers = mc.renderBuffers().bufferSource();
        var pose = event.getPoseStack().last();
        var camera = event.getCamera().getPosition();
        BlockPos pos = candidate.target.block();
        if (pos != null) {
            var state = mc.level.getBlockState(pos);
            var shape = state.getShape(mc.level, pos, CollisionContext.of(mc.player));
            var lines = buffers.getBuffer(RenderType.lines());
            shape.forAllEdges((x1, y1, z1, x2, y2, z2) -> {
                Vec3 from = VsBlockHit.interactionPoint(mc.level, pos, new Vec3(pos.getX() + x1,
                        pos.getY() + y1, pos.getZ() + z1), true).subtract(camera);
                Vec3 to = VsBlockHit.interactionPoint(mc.level, pos, new Vec3(pos.getX() + x2,
                        pos.getY() + y2, pos.getZ() + z2), true).subtract(camera);
                Vec3 normal = to.subtract(from).normalize();
                for (Vec3 point : new Vec3[]{from, to}) {
                    lines.vertex(pose.pose(), (float) point.x, (float) point.y, (float) point.z)
                            .color(0, 255, 255, 130)
                            .normal(pose.normal(), (float) normal.x, (float) normal.y, (float) normal.z)
                            .endVertex();
                }
            });
        } else if (mc.level.getEntity(candidate.target.id()) instanceof ItemEntity item) {
            Vec3 offset = candidate.anchor.subtract(item.getBoundingBox().getCenter()).subtract(camera);
            LevelRenderer.renderLineBox(event.getPoseStack(), buffers.getBuffer(RenderType.lines()),
                    item.getBoundingBox().move(offset).inflate(.04), 0, 1, 1, .5f);
        }
        buffers.endBatch(RenderType.lines());
    }

    private static Label hovered(Minecraft mc) {
        var window = mc.getWindow();
        if (drawnWidth != window.getGuiScaledWidth() || drawnHeight != window.getGuiScaledHeight()) return null;
        double x = mc.mouseHandler.xpos() * drawnWidth / window.getScreenWidth();
        double y = mc.mouseHandler.ypos() * drawnHeight / window.getScreenHeight();
        for (Label label : labels) {
            if (label.bounds.contains(x, y)) return label;
        }
        return null;
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.level != ownerLevel) return;
        GuiGraphics graphics = event.getGuiGraphics();
        Label hovered = hovered(mc);
        for (Label label : labels) if (label != hovered) drawLine(graphics, label, 0x80FFFFFF);
        for (Label label : labels) if (label != hovered) drawLabel(mc, graphics, label, WHITE);
        if (hovered != null) {
            drawLine(graphics, hovered, 0x8000FFFF);
            drawLabel(mc, graphics, hovered, CYAN);
        }
    }

    private static void drawLine(GuiGraphics graphics, Label label, int color) {
        var r = label.bounds;
        if (r.contains(label.anchorX, label.anchorY)) return;
        int x = Math.max(r.x(), Math.min(label.anchorX, r.right()));
        int y = Math.max(r.y(), Math.min(label.anchorY, r.bottom()));
        double dx = label.anchorX - x;
        double dy = label.anchorY - y;
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        graphics.fill(0, 0, (int) Math.ceil(Math.hypot(dx, dy)), 1, color);
        graphics.pose().popPose();
    }

    private static void drawLabel(Minecraft mc, GuiGraphics graphics, Label label, int color) {
        var r = label.bounds;
        graphics.fill(r.x(), r.y(), r.right(), r.bottom(), 0xB3000000);
        graphics.renderOutline(r.x(), r.y(), r.width(), r.height(), (color & 0xFFFFFF) | 0x90000000);
        graphics.drawString(mc.font, label.candidate.name, r.x() + PADDING, r.y() + PADDING, color, false);
    }
}
