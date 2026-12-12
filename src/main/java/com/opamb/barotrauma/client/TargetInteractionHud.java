package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/** A single stack of actions for the current crosshair hit. */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
final class TargetInteractionHud {
    private static final int ACTION_COLOR = 0xFF9AD5A3;
    private static Entity projectedTarget;
    private static Vec2 projectedPosition;

    private TargetInteractionHud() {}

    @SubscribeEvent
    public static void hideFocusedNameTag(RenderNameTagEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.options.hideGui && event.getEntity() == MedicalClientHooks.focusedPatient(minecraft)) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public static void projectTarget(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        projectedTarget = null;
        projectedPosition = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.hitResult instanceof EntityHitResult hit) || WorldLabelClient.active()
                || minecraft.screen != null) return;
        var target = hit.getEntity();
        var center = target.getPosition(event.getPartialTick()).add(0, target.getBbHeight() * 0.5, 0);
        var camera = event.getCamera().getPosition();
        var matrix = new Matrix4f(event.getProjectionMatrix()).mul(event.getPoseStack().last().pose());
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        projectedPosition = WorldLabelClient.projectAnchor(matrix, center.subtract(camera), width, height);
        if (projectedPosition == null) {
            projectedPosition = WorldLabelClient.projectAnchor(matrix, hit.getLocation().subtract(camera), width, height);
        }
        projectedTarget = target;
    }

    static void render(Minecraft minecraft, GuiGraphics graphics) {
        if (WorldLabelClient.active() || minecraft.screen != null
                || !(minecraft.hitResult instanceof EntityHitResult hit)) return;
        var patient = MedicalClientHooks.focusedPatient(minecraft);
        var corpse = CorpseDragClient.focusedDraggableCorpse(minecraft);
        if (patient == null && corpse == null) return;

        Component target = patient != null ? patient.getName()
                : Component.translatable("container.barotrauma.hammerhead_corpse");
        Component drag = corpse == null ? null : action(CorpseDragClient.GRAB,
                "hud.barotrauma.drag.target", "hud.barotrauma.drag.bind_target");
        Component heal = patient == null ? null : action(MedicalClientHooks.OPEN_HEALTH,
                "hud.barotrauma.health.target", "hud.barotrauma.health.bind_target");
        var position = projectedTarget == hit.getEntity() ? projectedPosition : null;
        int x = position == null ? graphics.guiWidth() / 2 : Math.round(position.x);
        int y = position == null ? graphics.guiHeight() / 2 : Math.round(position.y);
        draw(graphics, minecraft.font, target, drag, heal, x, y);
    }

    private static Component action(KeyMapping binding, String action, String unbound) {
        return binding.isUnbound() ? Component.translatable(unbound)
                : Component.translatable(action, binding.getTranslatedKeyMessage());
    }

    private static void draw(GuiGraphics graphics, Font font, Component title,
                             @Nullable Component drag, @Nullable Component heal, int anchorX, int anchorY) {
        int width = font.width(title);
        int rows = 1;
        if (drag != null) {
            width = Math.max(width, 6 + font.width(drag));
            rows++;
        }
        if (heal != null) {
            width = Math.max(width, 6 + font.width(heal));
            rows++;
        }

        int left = Math.max(4, Math.min(anchorX + 12, graphics.guiWidth() - width - 4));
        int y = Math.max(4, Math.min(anchorY - font.lineHeight, graphics.guiHeight() - rows * (font.lineHeight + 2) - 4));
        int lineHeight = font.lineHeight + 2;
        graphics.drawString(font, title, left, y, 0xFFFFFFFF);
        y += lineHeight;
        // CharacterHUD lists grab before heal when both are offered.
        if (drag != null) {
            graphics.drawString(font, drag, left + 6, y, ACTION_COLOR);
            y += lineHeight;
        }
        if (heal != null) {
            graphics.drawString(font, heal, left + 6, y, ACTION_COLOR);
        }
    }
}
