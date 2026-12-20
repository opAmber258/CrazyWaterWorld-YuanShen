package com.opamb.barotrauma.client.psychosis;

import com.opamb.barotrauma.client.ClientMedicalCache;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.psychosis.PsychosisChannel;
import com.opamb.barotrauma.psychosis.PsychosisConfig;
import com.opamb.barotrauma.psychosis.PsychosisDirector;
import com.opamb.barotrauma.psychosis.PsychosisPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 580×350 的本地幻觉导演工作台，绘制与命中只使用设计坐标。 */
public final class PsychosisEditorScreen extends ScaledScreen {
    private static final int W = 580;
    private static final int H = 350;
    private static final int BG = 0xF20B1018;
    private static final int PANEL = 0xE8151D29;
    private static final int ROW = 0xE81B2431;
    private static final int EDGE = 0xFF3B4C62;
    private static final int TEXT = 0xFFE5ECF3;
    private static final int DIM = 0xFF8D9CAD;
    private static final int ACCENT = 0xFF9A88DF;
    private static final int CYAN = 0xFF63C7C3;
    private static final int WARN = 0xFFE1976B;
    private static final int LIST_X = 8;
    private static final int LIST_Y = 80;
    private static final int LIST_W = 304;
    private static final int LIST_H = 216;
    private static final int ROW_H = 54;
    private static final int SLIDER_X = 78;
    private static final int SLIDER_W = 92;

    private int channelScroll;
    private int presetPage;
    private DragSlider dragging;
    private long copiedAt;

    public PsychosisEditorScreen() {
        super(Component.translatable("psychosis.editor.title"), W, H);
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.setScreen(new PsychosisEditorScreen());
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        PsychosisConfig config = PsychosisClient.config();
        g.fill(0, 0, W, H, BG);
        outline(g, 0, 0, W, H, EDGE);
        g.drawString(font, Component.translatable("psychosis.editor.title"), 10, 9, ACCENT, false);
        var snapshot = minecraft.player == null ? null : ClientMedicalCache.snapshot(minecraft.player.getUUID());
        String points = "—";
        String percent = "—";
        if (snapshot != null) {
            float value = snapshot.resistancePoints();
            points = value == (int) value ? Integer.toString((int) value) : String.format(Locale.ROOT, "%.1f", value);
            percent = String.format(Locale.ROOT, "%.1f%%", 100 * AfflictionContainer.resistanceForPoints(value));
        }
        Component resistance = Component.translatable("psychosis.resistance", points, percent);
        g.drawString(font, resistance, 10, 70, CYAN, false);

        g.drawString(font, Component.translatable("psychosis.intensity"), 10, 26, TEXT, false);
        slider(g, 70, 25, 170, config.intensity() / 100.0, CYAN);
        g.drawString(font, String.format(Locale.ROOT, "%.0f%%", config.intensity()), 246, 26, TEXT, false);
        smallButton(g, 282, 22, 82, 16,
                Component.translatable(config.intensityLocked() ? "psychosis.locked" : "psychosis.decaying").getString(),
                config.intensityLocked(), mouseX, mouseY);
        smallButton(g, 372, 22, 88, 16,
                Component.translatable(config.autoCloseEditor() ? "psychosis.auto_close" : "psychosis.keep_open").getString(),
                config.autoCloseEditor(), mouseX, mouseY);
        smallButton(g, 468, 22, 102, 16,
                Component.translatable(config.masterEnabled() ? "psychosis.running" : "psychosis.muted").getString(),
                config.masterEnabled(), mouseX, mouseY);

        smallButton(g, 8, 46, 20, 20, "‹", presetPage > 0, mouseX, mouseY);
        smallButton(g, 552, 46, 20, 20, "›", presetPage + 1 < PsychosisPreset.pageCount(), mouseX, mouseY);
        PsychosisPreset activePreset = PsychosisClient.activePreset();
        PsychosisPreset hoveredPreset = null;
        for (int slot = 0; slot < PsychosisPreset.PAGE_SIZE; slot++) {
            PsychosisPreset preset = PsychosisPreset.at(presetPage, slot);
            if (preset != null) {
                int px = presetX(slot);
                boolean selected = preset == activePreset;
                smallButton(g, px, 46, 96, 20,
                        Component.translatable(preset.translationKey()).getString(), selected, mouseX, mouseY);
                if (in(mouseX, mouseY, px, 46, 96, 20)) {
                    hoveredPreset = preset;
                }
            }
        }
        g.drawCenteredString(font, Component.translatable("psychosis.preset_page",
                presetPage + 1, PsychosisPreset.pageCount()), W / 2, 70, DIM);

        g.fill(LIST_X, LIST_Y, LIST_X + LIST_W, LIST_Y + LIST_H, PANEL);
        outline(g, LIST_X, LIST_Y, LIST_W, LIST_H, EDGE);
        enableDesignScissor(g, LIST_X + 1, LIST_Y + 1, LIST_X + LIST_W - 1, LIST_Y + LIST_H - 1);
        PsychosisChannel[] channels = PsychosisChannel.values();
        for (int i = 0; i < channels.length; i++) {
            int y = LIST_Y + 2 + i * ROW_H - channelScroll;
            if (y + ROW_H < LIST_Y || y > LIST_Y + LIST_H) {
                continue;
            }
            drawChannelRow(g, channels[i], y, mouseX, mouseY);
        }
        g.disableScissor();

        drawMonitor(g, mouseX, mouseY);
        actionButton(g, 8, 304, 134, "psychosis.random", mouseX, mouseY);
        actionButton(g, 150, 304, 134, "psychosis.clear_active", mouseX, mouseY);
        actionButton(g, 292, 304, 134, "psychosis.reset", mouseX, mouseY);
        actionButton(g, 434, 304, 138, "psychosis.copy_json", mouseX, mouseY);
        String footer;
        int footerColor = DIM;
        if (System.currentTimeMillis() - copiedAt < 1600L) {
            footer = Component.translatable("psychosis.copied").getString();
            footerColor = CYAN;
        } else if (hoveredPreset != null) {
            footer = fontPlain(Component.translatable(hoveredPreset.descriptionKey()).getString(), W - 20);
            footerColor = CYAN;
        } else {
            footer = Component.translatable("psychosis.editor.footer").getString();
        }
        g.drawCenteredString(font, footer, W / 2, 332, footerColor);
    }

    private void drawChannelRow(GuiGraphics g, PsychosisChannel channel, int y,
                                int mouseX, int mouseY) {
        PsychosisConfig.ChannelSettings settings = PsychosisClient.config().channel(channel);
        g.fill(12, y, 308, y + ROW_H - 3, ROW);
        boolean enabled = settings.enabled();
        g.fill(17, y + 7, 28, y + 18, enabled ? CYAN : 0xFF35404D);
        if (enabled) {
            g.fill(20, y + 10, 25, y + 15, 0xFF102729);
        }
        g.drawString(font, Component.translatable(channel.translationKey()), 34, y + 8,
                enabled ? TEXT : DIM, false);
        String unlock = String.format(Locale.ROOT, "%.0f%%", channel.unlockIntensity());
        g.drawString(font, unlock, 249, y + 8, DIM, false);
        smallButton(g, 278, y + 4, 23, 15, "▶", true, mouseX, mouseY);

        g.drawString(font, Component.translatable("psychosis.weight"), 34, y + 25, DIM, false);
        slider(g, SLIDER_X, y + 24, SLIDER_W, settings.weight() / 4.0, ACCENT);
        g.drawString(font, String.format(Locale.ROOT, "%.0f", settings.weight() * 25), 174, y + 25, DIM, false);
        smallButton(g, 210, y + 20, 15, 14, "−", false, mouseX, mouseY);
        g.drawCenteredString(font, String.format(Locale.ROOT, "%.1fs", settings.durationTicks() / 20.0),
                239, y + 23, DIM);
        smallButton(g, 256, y + 20, 15, 14, "+", false, mouseX, mouseY);

        g.drawString(font, parameterName(channel), 34, y + 39, DIM, false);
        slider(g, SLIDER_X, y + 38, SLIDER_W, settings.parameter(), CYAN);
        String value = parameterValue(channel, settings);
        g.drawString(font, font.plainSubstrByWidth(value, 97), 174, y + 39, DIM, false);
    }

    private void drawMonitor(GuiGraphics g, int mouseX, int mouseY) {
        PsychosisConfig config = PsychosisClient.config();
        PsychosisDirector director = PsychosisClient.director();
        g.fill(320, LIST_Y, 572, LIST_Y + LIST_H, PANEL);
        outline(g, 320, LIST_Y, 252, LIST_H, EDGE);
        g.drawString(font, Component.translatable("psychosis.monitor"), 330, 88, CYAN, false);
        g.drawString(font, Component.translatable("psychosis.frequency"), 330, 107, DIM, false);
        smallButton(g, 492, 101, 24, 15, "−", false, mouseX, mouseY);
        g.drawCenteredString(font, String.format(Locale.ROOT, "%.2fx", config.frequencyMultiplier()),
                534, 105, TEXT);
        smallButton(g, 552, 101, 16, 15, "+", false, mouseX, mouseY);
        g.drawString(font, Component.translatable("psychosis.max_concurrent"), 330, 127, DIM, false);
        smallButton(g, 492, 121, 24, 15, "−", false, mouseX, mouseY);
        g.drawCenteredString(font, Integer.toString(config.maxConcurrent()), 534, 125, TEXT);
        smallButton(g, 552, 121, 16, 15, "+", false, mouseX, mouseY);
        String stage = Component.translatable("psychosis.stage." + director.stage().name().toLowerCase(Locale.ROOT)).getString();
        g.drawString(font, stage, 330, 147, WARN, false);
        String next = Component.translatable("psychosis.next_trigger",
                String.format(Locale.ROOT, "%.1f", director.nextAutoTicks() / 20.0)).getString();
        g.drawString(font, next, 330, 162, DIM, false);
        g.drawString(font, Component.translatable("psychosis.active", director.activeCount(), config.maxConcurrent()),
                330, 180, TEXT, false);
        int y = 194;
        for (var effect : director.active()) {
            if (y > 274) {
                break;
            }
            String name = Component.translatable(effect.channel().translationKey()).getString();
            String line = font.plainSubstrByWidth(name, 115) + "  "
                    + String.format(Locale.ROOT, "%.1fs", effect.remainingTicks() / 20.0);
            g.drawString(font, line, 334, y, DIM, false);
            smallButton(g, 548, y - 3, 16, 14, "×", false, mouseX, mouseY);
            y += 17;
        }
        g.drawString(font, Component.translatable("psychosis.shader_coexist"), 330, 286, DIM, false);
    }

    @Override
    public boolean mouseClicked(double screenX, double screenY, int button) {
        double x = designX(screenX);
        double y = designY(screenY);
        PsychosisConfig config = PsychosisClient.config();
        if (button == 0) {
            if (in(x, y, 70, 23, 170, 16)) {
                dragging = new DragSlider(null, 0);
                updateDrag(x);
                return true;
            }
            if (in(x, y, 282, 22, 82, 16)) {
                config.setIntensityLocked(!config.intensityLocked());
                PsychosisClient.markCustomConfig();
                return true;
            }
            if (in(x, y, 372, 22, 88, 16)) {
                config.setAutoCloseEditor(!config.autoCloseEditor());
                return true;
            }
            if (in(x, y, 468, 22, 102, 16)) {
                PsychosisClient.toggleMaster();
                return true;
            }
            if (in(x, y, 8, 46, 20, 20)) {
                presetPage = PsychosisPreset.clampPage(presetPage - 1);
                return true;
            }
            if (in(x, y, 552, 46, 20, 20)) {
                presetPage = PsychosisPreset.clampPage(presetPage + 1);
                return true;
            }
            for (int slot = 0; slot < PsychosisPreset.PAGE_SIZE; slot++) {
                PsychosisPreset preset = PsychosisPreset.at(presetPage, slot);
                if (preset != null && in(x, y, presetX(slot), 46, 96, 20)) {
                    PsychosisClient.applyPreset(preset);
                    return true;
                }
            }
            if (in(x, y, 492, 101, 24, 15)) {
                config.setFrequencyMultiplier(Math.round((config.frequencyMultiplier() - 0.25) * 100.0) / 100.0);
                PsychosisClient.markCustomConfig();
                return true;
            }
            if (in(x, y, 552, 101, 16, 15)) {
                config.setFrequencyMultiplier(Math.round((config.frequencyMultiplier() + 0.25) * 100.0) / 100.0);
                PsychosisClient.markCustomConfig();
                return true;
            }
            if (in(x, y, 492, 121, 24, 15)) {
                config.setMaxConcurrent(config.maxConcurrent() - 1);
                PsychosisClient.markCustomConfig();
                return true;
            }
            if (in(x, y, 552, 121, 16, 15)) {
                config.setMaxConcurrent(config.maxConcurrent() + 1);
                PsychosisClient.markCustomConfig();
                return true;
            }
            int activeY = 194;
            for (var effect : PsychosisClient.director().active()) {
                if (activeY > 274) {
                    break;
                }
                if (in(x, y, 548, activeY - 3, 16, 14)) {
                    PsychosisClient.cancel(effect.id());
                    return true;
                }
                activeY += 17;
            }
            if (in(x, y, 8, 304, 134, 18)) {
                randomTrigger();
                return true;
            }
            if (in(x, y, 150, 304, 134, 18)) {
                PsychosisClient.clearActive();
                return true;
            }
            if (in(x, y, 292, 304, 134, 18)) {
                PsychosisClient.applyPreset(PsychosisPreset.CLEAR);
                return true;
            }
            if (in(x, y, 434, 304, 138, 18)) {
                if (minecraft != null) {
                    minecraft.keyboardHandler.setClipboard(config.toJson());
                }
                copiedAt = System.currentTimeMillis();
                return true;
            }
            if (x >= LIST_X && x < LIST_X + LIST_W && y >= LIST_Y && y < LIST_Y + LIST_H) {
                return clickChannel(x, y);
            }
        }
        return super.mouseClicked(screenX, screenY, button);
    }

    private boolean clickChannel(double x, double y) {
        int index = (int) ((y - LIST_Y - 2 + channelScroll) / ROW_H);
        if (index < 0 || index >= PsychosisChannel.values().length) {
            return true;
        }
        PsychosisChannel channel = PsychosisChannel.values()[index];
        int rowY = LIST_Y + 2 + index * ROW_H - channelScroll;
        PsychosisConfig.ChannelSettings settings = PsychosisClient.config().channel(channel);
        if (in(x, y, 15, rowY + 5, 15, 15)) {
            settings.setEnabled(!settings.enabled());
            PsychosisClient.markCustomConfig();
            if (!settings.enabled()) {
                PsychosisClient.director().cancelChannel(channel);
            }
            return true;
        }
        if (in(x, y, 276, rowY + 3, 27, 17)) {
            if (PsychosisClient.trigger(channel) && PsychosisClient.config().autoCloseEditor()) {
                onClose();
            }
            return true;
        }
        if (in(x, y, SLIDER_X - 2, rowY + 20, SLIDER_W + 4, 16)) {
            dragging = new DragSlider(channel, 1);
            updateDrag(x);
            return true;
        }
        if (in(x, y, SLIDER_X - 2, rowY + 34, SLIDER_W + 4, 16)) {
            dragging = new DragSlider(channel, 2);
            updateDrag(x);
            return true;
        }
        if (in(x, y, 208, rowY + 19, 19, 16)) {
            settings.setDurationTicks(settings.durationTicks() - 20);
            PsychosisClient.markCustomConfig();
            return true;
        }
        if (in(x, y, 254, rowY + 19, 19, 16)) {
            settings.setDurationTicks(settings.durationTicks() + 20);
            PsychosisClient.markCustomConfig();
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double screenX, double screenY, int button,
                                double dragX, double dragY) {
        if (dragging != null) {
            updateDrag(designX(screenX));
            return true;
        }
        return super.mouseDragged(screenX, screenY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double screenX, double screenY, int button) {
        dragging = null;
        return super.mouseReleased(screenX, screenY, button);
    }

    @Override
    public boolean mouseScrolled(double screenX, double screenY, double delta) {
        double x = designX(screenX);
        double y = designY(screenY);
        if (x >= LIST_X && x < LIST_X + LIST_W && y >= LIST_Y && y < LIST_Y + LIST_H) {
            int max = Math.max(0, PsychosisChannel.values().length * ROW_H + 4 - LIST_H);
            channelScroll = Math.max(0, Math.min(max, channelScroll - (int) Math.signum(delta) * 27));
            return true;
        }
        return super.mouseScrolled(screenX, screenY, delta);
    }

    private void updateDrag(double mouseX) {
        double value = Math.max(0.0, Math.min(1.0,
                (mouseX - (dragging.channel == null ? 70 : SLIDER_X))
                        / (dragging.channel == null ? 170.0 : SLIDER_W)));
        PsychosisClient.markCustomConfig();
        if (dragging.channel == null) {
            PsychosisClient.config().setIntensity(value * 100.0);
        } else if (dragging.kind == 1) {
            PsychosisClient.config().channel(dragging.channel).setWeight(value * 4.0);
        } else {
            PsychosisClient.config().channel(dragging.channel).setParameter(value);
        }
    }

    private void randomTrigger() {
        List<PsychosisChannel> eligible = new ArrayList<>();
        for (PsychosisChannel channel : PsychosisChannel.values()) {
            if (PsychosisClient.config().channel(channel).enabled()
                    && channel.unlockIntensity() <= PsychosisClient.config().intensity()) {
                eligible.add(channel);
            }
        }
        if (eligible.isEmpty()) {
            return;
        }
        PsychosisChannel channel = eligible.get((int) Math.floorMod(System.nanoTime(), (long) eligible.size()));
        if (PsychosisClient.trigger(channel) && PsychosisClient.config().autoCloseEditor()) {
            onClose();
        }
    }

    private String parameterName(PsychosisChannel channel) {
        return Component.translatable(switch (channel) {
            case PHANTOM_BROWNOUT -> "psychosis.param.dim";
            case PHANTOM_TELEMETRY -> "psychosis.param.drift";
            case PHANTOM_FLOOD -> "psychosis.param.water";
            case PHANTOM_SONAR -> "psychosis.param.count";
            case PERIPHERAL_SHADOW -> "psychosis.param.angle";
            default -> "psychosis.param.strength";
        }).getString();
    }

    private String parameterValue(PsychosisChannel channel, PsychosisConfig.ChannelSettings settings) {
        return switch (channel) {
            case PHANTOM_BROWNOUT -> String.format(Locale.ROOT, "-%.0f%%", settings.brownoutDepth() * 100.0);
            case PHANTOM_TELEMETRY -> String.format(Locale.ROOT, "%.0f%%", settings.telemetrySeverity() * 100.0);
            case PHANTOM_FLOOD -> String.format(Locale.ROOT, "%.2fm", settings.floodHeight());
            case PHANTOM_SONAR -> Integer.toString(settings.sonarTargets());
            case PERIPHERAL_SHADOW -> String.format(Locale.ROOT, "%.0f°", settings.shadowOffsetDegrees());
            default -> String.format(Locale.ROOT, "%.0f%%", settings.parameter() * 100.0);
        };
    }

    private static int presetX(int slot) {
        return 34 + slot * 103;
    }

    private static void slider(GuiGraphics g, int x, int y, int width, double value, int color) {
        g.fill(x, y + 4, x + width, y + 8, 0xFF354250);
        int knob = x + (int) Math.round(Math.max(0.0, Math.min(1.0, value)) * (width - 4));
        g.fill(knob, y + 1, knob + 4, y + 11, color);
    }

    private static void smallButton(GuiGraphics g, int x, int y, int width, int height,
                                    String label, boolean selected, int mouseX, int mouseY) {
        boolean hover = in(mouseX, mouseY, x, y, width, height);
        int color = selected ? 0xFF354956 : hover ? 0xFF303B4C : 0xFF202936;
        g.fill(x, y, x + width, y + height, color);
        g.fill(x, y, x + width, y + 1, selected ? CYAN : EDGE);
        g.drawCenteredString(guiFont(), fontPlain(label, width - 3), x + width / 2,
                y + Math.max(2, (height - 8) / 2), selected ? TEXT : DIM);
    }

    private static void actionButton(GuiGraphics g, int x, int y, int width, String key,
                                     int mouseX, int mouseY) {
        smallButton(g, x, y, width, 18, Component.translatable(key).getString(), false, mouseX, mouseY);
    }

    private static void outline(GuiGraphics g, int x, int y, int width, int height, int color) {
        g.fill(x, y, x + width, y + 1, color);
        g.fill(x, y + height - 1, x + width, y + height, color);
        g.fill(x, y, x + 1, y + height, color);
        g.fill(x + width - 1, y, x + width, y + height, color);
    }

    private static boolean in(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    private static net.minecraft.client.gui.Font guiFont() {
        return Minecraft.getInstance().font;
    }

    private static String fontPlain(String value, int width) {
        return Minecraft.getInstance().font.plainSubstrByWidth(value, width);
    }

    private record DragSlider(PsychosisChannel channel, int kind) {
    }
}
