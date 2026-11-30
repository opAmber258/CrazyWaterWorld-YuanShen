package com.opamb.barotrauma.client.equipment;

import net.minecraft.client.gui.screens.Screen;

import java.lang.ref.WeakReference;

/** Captures the release belonging to a popup press, even after the pointer moves away. */
public final class PopupMouseGesture {
    private static WeakReference<Screen> owner = new WeakReference<>(null);
    private static int pressedButtons;

    private PopupMouseGesture() {}

    public static void capture(Screen screen, int button) {
        if (owner.get() != screen) {
            owner = new WeakReference<>(screen);
            pressedButtons = 0;
        }
        pressedButtons |= 1 << button;
    }

    public static boolean release(Screen screen, int button) {
        if (owner.get() != screen) return false;
        int bit = 1 << button;
        boolean captured = (pressedButtons & bit) != 0;
        pressedButtons &= ~bit;
        return captured;
    }
}
