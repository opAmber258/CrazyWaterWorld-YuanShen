package com.opamb.barotrauma.client;

import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.Limb;
import com.opamb.barotrauma.medical.bridge.MedicalEvents;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The affliction list occupies the left gutter of the existing scanner. */
final class MedicalAfflictionPanel {
    private static final int ROW_WIDTH = 18;
    private static final int ROW_HEIGHT = 16;
    private static final int ACTIVE_COLOR = 0xFF91D479;
    private static final int HARM_COLOR = 0xFFF26B60;
    private static final int TEXT_COLOR = 0xFFDFE6EB;

    private record Treatment(AfflictionType type, Limb limb) {}

    private record Entry(AfflictionType type, double strength) {}

    private List<String> rows = List.of();
    private List<String> previousRows = List.of();
    private Map<Treatment, Integer> active = Map.of();
    private final Map<Treatment, Long> flashes = new HashMap<>();
    private List<Entry> entries = List.of();
    private Limb limb;
    private AfflictionType selected;
    private int offset;
    private int left;
    private int top;
    private int slots;

    void clear() {
        rows = List.of();
        previousRows = rows;
        active = Map.of();
        flashes.clear();
        entries = List.of();
        limb = null;
        selected = null;
        offset = 0;
        slots = 0;
    }

    void update(List<String> snapshot, Limb viewed, long tick) {
        boolean changedSnapshot = snapshot != rows;
        if (changedSnapshot) {
            Map<Treatment, Integer> latest = activeTreatments(snapshot);
            if (!rows.isEmpty()) {
                latest.forEach((treatment, count) -> {
                    if (count > active.getOrDefault(treatment, 0)) {
                        flashes.put(treatment, tick + 20);
                    }
                });
            }
            flashes.values().removeIf(end -> end <= tick);
            active = latest;
            previousRows = rows;
            rows = snapshot;
        }
        if (viewed == limb && !changedSnapshot) {
            return;
        }
        if (viewed != limb) {
            offset = 0;
            var marker = MedicalArt.marker(rows, previousRows, viewed);
            selected = marker == null ? null : marker.type();
        }
        limb = viewed;
        List<Entry> visible = new ArrayList<>();
        for (AfflictionType type : AfflictionType.ALL) {
            double strength = MedicalArt.visibleStrength(rows, type, limb);
            if (strength > 0) {
                visible.add(new Entry(type, strength));
            }
        }
        entries = List.copyOf(visible);
        if (selected != null && entries.stream().noneMatch(entry -> entry.type() == selected)) {
            selected = null;
        }
    }

    void render(GuiGraphics graphics, Font font, int x, int y, int height, int mouseX, int mouseY,
                boolean canHover, boolean viewingSelf, long tick) {
        left = x;
        top = y;
        slots = Math.min(entries.size(), height / ROW_HEIGHT);
        offset = Math.min(offset, entries.size() - slots);
        int hovered = canHover ? hitIndex(mouseX, mouseY) : -1;
        for (int index = 0; index < slots; index++) {
            Entry entry = entries.get(offset + index);
            int rowY = y + index * ROW_HEIGHT;
            boolean flashing = treatmentFlash(entry.type(), tick);
            int frame = flashing ? ACTIVE_COLOR : entry.type() == selected ? 0xFFD9AA61
                    : index == hovered ? 0xFFB9C8CB : 0xFF414B50;
            graphics.fill(x, rowY, x + ROW_WIDTH, rowY + ROW_HEIGHT - 1, frame);
            graphics.fill(x + 1, rowY + 1, x + ROW_WIDTH - 1, rowY + ROW_HEIGHT - 2, 0xFF161B21);
            MedicalArt.drawCenteredAfflictionIcon(graphics, entry.type(), entry.strength(),
                    x + ROW_WIDTH / 2, rowY + 7);
            drawStrength(graphics, entry, x + 2, rowY + ROW_HEIGHT - 3);
        }
        if (entries.size() > slots && slots > 0) {
            int scrollbarHeight = slots * ROW_HEIGHT - 2;
            int thumbHeight = Math.max(3, scrollbarHeight * slots / entries.size());
            int thumbY = y + (scrollbarHeight - thumbHeight) * offset / (entries.size() - slots);
            graphics.fill(x + ROW_WIDTH + 1, y, x + ROW_WIDTH + 3, y + scrollbarHeight, 0xFF303C40);
            graphics.fill(x + ROW_WIDTH + 1, thumbY, x + ROW_WIDTH + 3, thumbY + thumbHeight, 0xFFB9C8CB);
        }
        if (hovered >= 0) {
            drawTooltip(graphics, font, entries.get(offset + hovered), viewingSelf, mouseX, mouseY);
        }
    }

    boolean click(double x, double y) {
        int index = hitIndex(x, y);
        if (index < 0) {
            return false;
        }
        AfflictionType type = entries.get(offset + index).type();
        selected = selected == type ? null : type;
        return true;
    }

    boolean scroll(double x, double y, double delta) {
        if (hitIndex(x, y) < 0 || entries.size() <= slots || delta == 0) {
            return false;
        }
        offset = Mth.clamp(offset - (delta > 0 ? 1 : -1), 0, entries.size() - slots);
        return true;
    }

    private int hitIndex(double x, double y) {
        if (x < left || x >= left + ROW_WIDTH || y < top || y >= top + slots * ROW_HEIGHT) {
            return -1;
        }
        return (int) (y - top) / ROW_HEIGHT;
    }

    private void drawStrength(GuiGraphics graphics, Entry entry, int x, int y) {
        int width = ROW_WIDTH - 4;
        double max = entry.type().maxStrength();
        int actual = Mth.clamp((int) Math.round(entry.strength() * width / max), 1, width);
        graphics.fill(x, y, x + width, y + 1, 0xFF39444F);
        int currentColor = active(entry.type()) ? ACTIVE_COLOR : vitalityImpact(entry) > 0 ? HARM_COLOR : TEXT_COLOR;
        graphics.fill(x, y, x + actual, y + 1, currentColor);
    }

    private void drawTooltip(GuiGraphics graphics, Font font, Entry entry, boolean self, int x, int y) {
        AfflictionType type = entry.type();
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("affliction.barotrauma." + type.id()));
        lines.add(Component.translatable(severityKey(entry.strength(), type.maxStrength())));
        int vitality = (int) vitalityImpact(entry);
        if (vitality != 0) {
            lines.add(Component.translatable("medical.barotrauma.affliction_vitality", -vitality));
        }
        Component description = Component.translatable(descriptionKey(type, entry.strength(), self));
        for (var line : font.getSplitter().splitLines(description.getString(),
                Math.min(185, graphics.guiWidth() - 26), Style.EMPTY)) {
            lines.add(Component.literal(line.getString()));
        }
        if (active(type)) {
            lines.add(Component.translatable("medical.barotrauma.treatment_active"));
        }
        graphics.renderTooltip(font, lines, Optional.empty(), x, y);
    }

    boolean active(AfflictionType type) {
        return active.containsKey(new Treatment(type, null))
                || type.limbSpecific() && active.containsKey(new Treatment(type, limb));
    }

    private boolean treatmentFlash(AfflictionType type, long tick) {
        return flashes.getOrDefault(new Treatment(type, null), 0L) > tick
                || type.limbSpecific() && flashes.getOrDefault(new Treatment(type, limb), 0L) > tick;
    }

    private static double vitalityImpact(Entry entry) {
        return entry.type().vitalityDecrease(entry.strength(), MedicalEvents.MAX_VITALITY);
    }

    private static Map<Treatment, Integer> activeTreatments(List<String> rows) {
        Map<Treatment, Integer> treatments = new HashMap<>();
        for (String row : rows) {
            if (!row.startsWith("t|")) {
                continue;
            }
            String[] fields = row.split("\\|");
            if (fields.length != 5) {
                continue;
            }
            AfflictionType type = AfflictionType.byId(fields[1]);
            try {
                if (type != null && Double.parseDouble(fields[3]) > 0 && Double.parseDouble(fields[4]) > 0) {
                    Limb limb = fields[2].equals("-") ? null : Limb.valueOf(fields[2]);
                    treatments.merge(new Treatment(type, limb), 1, Integer::sum);
                }
            } catch (IllegalArgumentException ignored) {
                // Same snapshot format as the existing vitality tooltip.
            }
        }
        return treatments;
    }

    static String severityKey(double strength, double maxStrength) {
        String stage = strength * 3 < maxStrength ? "low" : strength * 3 < maxStrength * 2 ? "medium" : "high";
        return "medical.barotrauma.affliction_" + stage;
    }

    static String descriptionKey(AfflictionType type, double strength, boolean self) {
        String stage = switch (type.id()) {
            case "bleeding" -> strength <= 20 ? ".low" : strength <= 60 ? "" : ".high";
            case "burn" -> strength <= 30 ? ".low" : strength <= 60 ? "" : ".high";
            case "blunttrauma", "lacerations" -> strength <= 40 ? ".low" : "";
            case "oxygenlow", "opiatewithdrawal" -> strength <= 50 ? ".low" : "";
            case "bloodloss" -> (strength <= 30 ? ".low" : "") + (self ? ".self" : "");
            case "radiationsickness" -> (strength <= 75 ? "" : ".high") + (self ? ".self" : "");
            case "organdamage", "opiateoverdose", "opiateaddiction" -> self ? ".self" : "";
            default -> "";
        };
        return "medical.barotrauma.affliction_description." + type.id() + stage;
    }

}
