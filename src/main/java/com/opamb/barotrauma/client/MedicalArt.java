package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

final class MedicalArt {

    private static final ResourceLocation PANEL = new ResourceLocation(BarotraumaMod.MOD_ID,
            "textures/gui/medical/panel.png");
    private static final ResourceLocation AFFLICTIONS = new ResourceLocation(BarotraumaMod.MOD_ID,
            "textures/gui/medical/afflictions.png");
    private static final int PANEL_ATLAS_SIZE = 128;
    private static final int AFFLICTION_ATLAS_SIZE = 32;
    private static final int AFFLICTION_ICON_SIZE = 8;
    private static final int REFERENCE_ICON_SIZE = 12;
    private static final int BODY_WIDTH = 52;
    private static final int BODY_HEIGHT = 120;
    private static final int SCAN_FRAMES = 16;
    private static final int HEALTHY_LIMB = 0xFFFFA500;
    private static final int INJURED_LIMB = 0xFFFF0000;
    private static final Part[] PARTS = {
            new Part(Limb.HEAD, 15, 0, 37, 22),
            new Part(Limb.TORSO, 12, 24, 40, 67),
            // The patient's left is on the viewer's right.
            new Part(Limb.LEFT_ARM, 42, 24, 52, 68),
            new Part(Limb.RIGHT_ARM, 0, 24, 10, 68),
            new Part(Limb.LEFT_LEG, 28, 69, 40, 120),
            new Part(Limb.RIGHT_LEG, 12, 69, 24, 120)
    };

    private record Part(Limb limb, int left, int top, int right, int bottom) {
    }

    static int bodyWidth(int height) {
        return height * BODY_WIDTH / BODY_HEIGHT;
    }

    private MedicalArt() {
    }

    static void frame(GuiGraphics graphics, int x, int y, int width, int height) {
        int[] sourceCuts = {0, 8, 24, 32};
        int[] xCuts = {0, 5, width - 5, width};
        int[] yCuts = {0, 5, height - 5, height};
        RenderSystem.enableBlend();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                panelBlit(graphics, x + xCuts[col], y + yCuts[row], xCuts[col + 1] - xCuts[col],
                        yCuts[row + 1] - yCuts[row], sourceCuts[col], sourceCuts[row],
                        sourceCuts[col + 1] - sourceCuts[col], sourceCuts[row + 1] - sourceCuts[row]);
            }
        }
        RenderSystem.disableBlend();
    }

    static void well(GuiGraphics graphics, int x, int y, int width, int height) {
        RenderSystem.enableBlend();
        panelBlit(graphics, x, y, width, height, 0, 32, 64, 80);
        RenderSystem.disableBlend();
    }

    static void medicineSlot(GuiGraphics graphics, int x, int y, boolean hovered) {
        RenderSystem.enableBlend();
        panelBlit(graphics, x, y, 18, 18, 64, 0, 32, 32);
        if (hovered) {
            panelBlit(graphics, x, y, 18, 18, 96, 0, 32, 32);
        }
        RenderSystem.disableBlend();
    }

    private static void panelBlit(GuiGraphics graphics, int x, int y, int width, int height,
                                  int u, int v, int spriteWidth, int spriteHeight) {
        graphics.blit(PANEL, x, y, width, height, u, v, spriteWidth, spriteHeight,
                PANEL_ATLAS_SIZE, PANEL_ATLAS_SIZE);
    }

    static void body(GuiGraphics graphics, int x, int y, int width, int height,
                     List<String> rows, Limb hovered, Limb selected, int scanTick) {
        int frame = Math.floorMod(scanTick, SCAN_FRAMES * 2);
        int scanFrame = frame < SCAN_FRAMES ? frame : SCAN_FRAMES * 2 - 1 - frame;
        int scanY = y + scanFrame * height / (SCAN_FRAMES - 1);
        for (Part part : PARTS) {
            int left = x + scaleX(part.left(), width);
            int right = x + scaleX(part.right(), width);
            int top = y + scaleY(part.top(), height);
            int bottom = y + scaleY(part.bottom(), height);
            int color = limbColor(rows, part.limb());
            int highlights = (part.limb() == selected ? 1 : 0) + (part.limb() == hovered ? 1 : 0);
            int border = BaroHud.lerpColor(color, 0xFFFFE9C9, highlights * 0.35F);
            drawPart(graphics, left, top, right, bottom, color, border, scanY);
        }
    }

    static int limbColor(List<String> rows, Limb limb) {
        double visibleStrength = 0;
        for (AfflictionType type : AfflictionType.ALL) {
            if (type.limbSpecific()) {
                double strength = MedicalBodyRenderer.strengthOf(rows, type, limb);
                if (strength >= type.showThreshold()) {
                    visibleStrength += strength * displayMultiplier(type, limb);
                }
            }
        }
        if (visibleStrength > 0 && visibleStrength < 5) {
            visibleStrength = 10;
        }
        return BaroHud.lerpColor(HEALTHY_LIMB, INJURED_LIMB, (float) (visibleStrength / 25));
    }

    private static double displayMultiplier(AfflictionType type, Limb limb) {
        // Human.xml multipliers are applied here to the scanner colour only.
        if (type == AfflictionType.BLEEDING && limb == Limb.TORSO) {
            return 2;
        }
        if (type == AfflictionType.BLUNT_TRAUMA || type == AfflictionType.LACERATIONS
                || type == AfflictionType.ORGAN_DAMAGE) {
            return limb == Limb.HEAD ? 2 : limb == Limb.TORSO ? 1 : 0.5;
        }
        return 1;
    }

    static void drawAfflictions(GuiGraphics graphics, Font font, int x, int y, int width, int height,
                                List<String> rows, List<String> previousRows) {
        for (Part part : PARTS) {
            Marker marker = marker(rows, previousRows, part.limb());
            if (marker == null) {
                continue;
            }
            int cx = x + scaleX((part.left() + part.right()) / 2, width);
            int cy = y + scaleY((part.top() + part.bottom()) / 2, height);
            int iconSize = drawCenteredAfflictionIcon(graphics, marker.type(),
                    visibleStrength(rows, marker.type(), part.limb()), cx, cy);
            if (marker.count() > 1) {
                graphics.drawString(font, "+" + (marker.count() - 1), cx + iconSize / 2 + 1, cy - 3, 0xFFF7EBDC);
            }
        }
    }

    record Marker(AfflictionType type, int count) {}

    static Marker marker(List<String> rows, List<String> previousRows, Limb limb) {
        AfflictionType strongest = null;
        double maxIncrease = Double.NEGATIVE_INFINITY;
        double maxRatio = 0;
        int count = 0;
        for (AfflictionType type : AfflictionType.ALL) {
            Limb source = type.limbSpecific() ? limb : null;
            double strength = visibleStrength(rows, type, limb);
            if (strength == 0) {
                continue;
            }
            count++;
            double last = MedicalBodyRenderer.strengthOf(previousRows, type, source);
            double increase = (type.vitalityDecrease(strength, 100) - type.vitalityDecrease(last, 100))
                    * displayMultiplier(type, limb);
            double ratio = strength / type.maxStrength();
            if (increase > maxIncrease || (increase == maxIncrease && ratio > maxRatio)) {
                strongest = type;
                maxIncrease = increase;
                maxRatio = ratio;
            }
        }
        return strongest == null ? null : new Marker(strongest, count);
    }

    static double visibleStrength(List<String> rows, AfflictionType type, Limb limb) {
        if (limb == null || !type.limbSpecific() && indicatorLimb(type) != limb) {
            return 0;
        }
        double strength = MedicalBodyRenderer.strengthOf(rows, type, type.limbSpecific() ? limb : null);
        return strength >= Math.max(0.05, type.showThreshold()) ? strength : 0;
    }

    private static Limb indicatorLimb(AfflictionType type) {
        // Vanilla stun's icon threshold is above its usable strength.
        if (type == AfflictionType.STUN) {
            return null;
        }
        return type.headIndicator() ? Limb.HEAD : Limb.TORSO;
    }

    static int drawCenteredAfflictionIcon(GuiGraphics graphics, AfflictionType type, double strength,
                                           int cx, int cy) {
        int size = REFERENCE_ICON_SIZE;
        drawAfflictionIcon(graphics, type, strength, cx - size / 2, cy - size / 2, size);
        return size;
    }

    static void drawAfflictionIcon(GuiGraphics graphics, AfflictionType type, double strength,
                                   int x, int y, int size) {
        int tint = MedicalStatusStyle.color(type, strength);
        graphics.setColor(((tint >> 16) & 0xff) / 255f, ((tint >> 8) & 0xff) / 255f,
                (tint & 0xff) / 255f, 1f);
        RenderSystem.enableBlend();
        try {
            if (!MedicalReferenceIcons.draw(graphics, type, x, y, size)) {
                drawFallbackAfflictionIcon(graphics, type, x, y, size);
            }
        } finally {
            RenderSystem.disableBlend();
            graphics.setColor(1f, 1f, 1f, 1f);
        }
    }

    private static void drawFallbackAfflictionIcon(GuiGraphics graphics, AfflictionType type,
                                                   int x, int y, int size) {
        int cell = switch (type.id()) {
            case "blunttrauma" -> 0;
            case "lacerations" -> 1;
            case "bleeding" -> 2;
            case "bloodloss" -> 3;
            case "burn" -> 4;
            case "oxygenlow" -> 5;
            case "organdamage" -> 6;
            case "radiationsickness" -> 7;
            case "opiateoverdose" -> 8;
            case "opiateaddiction" -> 9;
            case "opiatewithdrawal" -> 10;
            default -> 11;
        };
        int columns = AFFLICTION_ATLAS_SIZE / AFFLICTION_ICON_SIZE;
        int u = cell % columns * AFFLICTION_ICON_SIZE;
        int v = cell / columns * AFFLICTION_ICON_SIZE;
        graphics.blit(AFFLICTIONS, x, y, size, size, u, v,
                AFFLICTION_ICON_SIZE, AFFLICTION_ICON_SIZE, AFFLICTION_ATLAS_SIZE, AFFLICTION_ATLAS_SIZE);
    }

    private static void drawPart(GuiGraphics graphics, int left, int top, int right, int bottom,
                                 int color, int border, int scanY) {
        graphics.fill(left, top, right, bottom, shade(border, 62));
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, border);
        if (right - left <= 4 || bottom - top <= 4) {
            return;
        }
        graphics.fillGradient(left + 2, top + 2, right - 2, bottom - 2, shade(color, 38), shade(color, 58));
        for (int line = top + 4; line < bottom - 2; line += 3) {
            graphics.fill(left + 2, line, right - 2, line + 1, shade(color, 64));
        }
        int bandTop = Math.max(top + 2, scanY - 3);
        int bandBottom = Math.min(bottom - 2, scanY + 4);
        if (bandTop < bandBottom) {
            graphics.fill(left + 2, bandTop, right - 2, bandBottom, 0x22000000);
        }
    }

    private static int shade(int color, int percent) {
        int red = ((color >> 16) & 255) * percent / 100;
        int green = ((color >> 8) & 255) * percent / 100;
        int blue = (color & 255) * percent / 100;
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    static Limb limbAt(double x, double y, int width, int height) {
        for (Part part : PARTS) {
            if (x >= scaleX(part.left(), width) && x < scaleX(part.right(), width)
                    && y >= scaleY(part.top(), height) && y < scaleY(part.bottom(), height)) {
                return part.limb();
            }
        }
        return null;
    }

    private static int scaleX(int x, int width) {
        return x * width / BODY_WIDTH;
    }

    private static int scaleY(int y, int height) {
        return y * height / BODY_HEIGHT;
    }
}
