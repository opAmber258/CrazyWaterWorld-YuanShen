package com.opamb.barotrauma.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Ambient news rotates while the chart is visible. */
final class CampaignNews {
    static final int TOP = 296;
    private static final int START = 73;
    private static final int END = CampaignChart.RIGHT;
    private static final int GAP = 22;
    private final List<Entry> entries = new ArrayList<>();
    private List<String> pool;
    private long lastDraw;

    private static final class Entry {
        final String text;
        double offset;
        int passes;

        Entry(String text, double offset) {
            this.text = text;
            this.offset = offset;
        }
    }

    void draw(GuiGraphics graphics, Font font, long now) {
        if (pool == null) pool = CampaignLocalText.randomNews();
        if (pool.isEmpty()) return;
        double elapsed = lastDraw == 0 ? 0 : Math.min(0.1, (now - lastDraw) / 1000.0);
        lastDraw = now;
        double tail = START + 6;
        for (Entry entry : entries) {
            entry.offset -= elapsed * 25;
            tail = Math.max(tail, entry.offset + font.width(entry.text) + GAP);
        }
        for (var iterator = entries.iterator(); iterator.hasNext(); ) {
            Entry entry = iterator.next();
            if (entry.offset + font.width(entry.text) < START) {
                if (++entry.passes >= 3) {
                    iterator.remove();
                } else {
                    entry.offset = Math.max(tail, END);
                    tail = entry.offset + font.width(entry.text) + GAP;
                }
            }
        }
        if (entries.size() < 5) {
            String text = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
            entries.add(new Entry(text, tail));
        }
        graphics.fill(CampaignChart.LEFT, TOP, END, CampaignChart.BOTTOM, 0xEC0D2125);
        for (Entry entry : entries) {
            int x = (int) Math.round(entry.offset);
            if (x >= END || x + font.width(entry.text) <= START) continue;
            graphics.drawString(font, entry.text, x, TOP + 4, 0xFFD3DCD8, false);
        }
        graphics.fill(CampaignChart.LEFT, TOP, START, CampaignChart.BOTTOM, 0xFF34474A);
        graphics.drawCenteredString(font, CampaignLocalText.breakingNews(), (CampaignChart.LEFT + START) / 2,
                TOP + 4, 0xFFDFC184);
    }
}
