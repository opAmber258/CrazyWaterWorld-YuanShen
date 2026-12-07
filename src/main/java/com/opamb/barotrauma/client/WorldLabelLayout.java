package com.opamb.barotrauma.client;

import java.util.List;

final class WorldLabelLayout {
    record Rect(int x, int y, int width, int height) {
        int right() { return x + width; }
        int bottom() { return y + height; }

        boolean contains(double px, double py) {
            return x <= px && px < right() && y <= py && py < bottom();
        }

        boolean touches(Rect other) {
            return x <= other.right() && right() >= other.x && y <= other.bottom() && bottom() >= other.y;
        }
    }

    private WorldLabelLayout() {}

    static Rect place(int anchorX, int anchorY, int w, int h, int width, int height, List<Rect> occupied) {
        if (w + 4 > width || h + 4 > height) return null;
        // Start underneath the object. Fan out from the nearest candidates in screen space.
        int startX = anchorX - w / 2;
        int startY = anchorY + h / 2;
        int leftSide = anchorX < width / 2 ? -1 : 1;
        for (int distance = 0; distance < Math.max(width, height); distance += h + 2) {
            for (int dy = -distance; dy <= distance; dy += h + 2) {
                int dx = (distance - Math.abs(dy)) * leftSide;
                Rect first = free(startX + dx, startY + dy, w, h, width, height, occupied);
                if (first != null) return first;
                if (dx == 0) continue;
                Rect second = free(startX - dx, startY + dy, w, h, width, height, occupied);
                if (second != null) return second;
            }
        }
        return null;
    }

    private static Rect free(int x, int y, int w, int h, int width, int height, List<Rect> occupied) {
        Rect rect = new Rect(Math.max(2, Math.min(x, width - w - 2)),
                Math.max(2, Math.min(y, height - h - 2)), w, h);
        for (Rect other : occupied) if (rect.touches(other)) return null;
        return rect;
    }
}
