package com.opamb.barotrauma.client;

import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** 造船厂编辑器客户端外观与显示偏好持久化（config/barotrauma-shipyard-settings.properties）。 */
public final class ShipyardSettings {

    private static boolean loaded;
    private static int themeIndex;
    private static int opacityMode = 1;
    private static boolean dockOpen = true;
    private static boolean inspectorOpen = true;
    private static boolean gridEnabled = true;
    private static int gridModeIndex = 1; // 0=关闭, 1=全部网格, 2=XZ轴常亮+鼠标单格
    private static int gridIntensity = 1;
    private static int gridRadius = 32;
    private static int cursorGridRadius = 10;
    private static boolean showRuler = true;
    private static boolean showWiring = true;
    private static boolean showDiagnostics = true;
    private static boolean showCompartments;
    private static int testTransitionStyle;
    private static boolean world3dAnim;
    private static int undoLimit = 64;
    private static boolean showBuildLog;

    private ShipyardSettings() {
    }

    public static void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = configFile();
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
            themeIndex = parseInt(p, "themeIndex", 0);
            opacityMode = parseInt(p, "opacityMode", 1);
            dockOpen = parseBool(p, "dockOpen", true);
            inspectorOpen = parseBool(p, "inspectorOpen", true);
            gridEnabled = parseBool(p, "gridEnabled", true);
            gridModeIndex = Math.max(0, Math.min(2, parseInt(p, "gridModeIndex", gridEnabled ? 1 : 0)));
            gridIntensity = parseInt(p, "gridIntensity", 1);
            gridRadius = parseInt(p, "gridRadius", 32);
            cursorGridRadius = Math.max(4, Math.min(24, parseInt(p, "cursorGridRadius", 10)));
            showRuler = parseBool(p, "showRuler", true);
            showWiring = parseBool(p, "showWiring", true);
            showDiagnostics = parseBool(p, "showDiagnostics", true);
            showCompartments = parseBool(p, "showCompartments", false);
            testTransitionStyle = Math.max(0, Math.min(3, parseInt(p, "testTransitionStyle", 0)));
            world3dAnim = parseBool(p, "world3dAnim", false);
            undoLimit = Math.max(16, Math.min(512, parseInt(p, "undoLimit", 64)));
            showBuildLog = parseBool(p, "showBuildLog", false);
        } catch (IOException ignored) {
        }
    }

    public static void save() {
        Path file = configFile();
        if (file == null) {
            return;
        }
        Properties p = new Properties();
        p.setProperty("themeIndex", Integer.toString(themeIndex));
        p.setProperty("opacityMode", Integer.toString(opacityMode));
        p.setProperty("dockOpen", Boolean.toString(dockOpen));
        p.setProperty("inspectorOpen", Boolean.toString(inspectorOpen));
        p.setProperty("gridEnabled", Boolean.toString(gridEnabled));
        p.setProperty("gridModeIndex", Integer.toString(gridModeIndex));
        p.setProperty("gridIntensity", Integer.toString(gridIntensity));
        p.setProperty("gridRadius", Integer.toString(gridRadius));
        p.setProperty("cursorGridRadius", Integer.toString(cursorGridRadius));
        p.setProperty("showRuler", Boolean.toString(showRuler));
        p.setProperty("showWiring", Boolean.toString(showWiring));
        p.setProperty("showDiagnostics", Boolean.toString(showDiagnostics));
        p.setProperty("showCompartments", Boolean.toString(showCompartments));
        p.setProperty("testTransitionStyle", Integer.toString(testTransitionStyle));
        p.setProperty("world3dAnim", Boolean.toString(world3dAnim));
        p.setProperty("undoLimit", Integer.toString(undoLimit));
        p.setProperty("showBuildLog", Boolean.toString(showBuildLog));
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                p.store(out, "Barotrauma Shipyard Editor Settings");
            }
        } catch (IOException ignored) {
        }
    }

    public static int themeIndex() { ensureLoaded(); return themeIndex; }
    public static void setThemeIndex(int v) { ensureLoaded(); themeIndex = v; save(); }
    public static int opacityMode() { ensureLoaded(); return opacityMode; }
    public static void setOpacityMode(int v) { ensureLoaded(); opacityMode = v; save(); }
    public static boolean dockOpen() { ensureLoaded(); return dockOpen; }
    public static void setDockOpen(boolean v) { ensureLoaded(); dockOpen = v; save(); }
    public static boolean inspectorOpen() { ensureLoaded(); return inspectorOpen; }
    public static void setInspectorOpen(boolean v) { ensureLoaded(); inspectorOpen = v; save(); }
    public static boolean gridEnabled() { ensureLoaded(); return gridEnabled; }
    public static void setGridEnabled(boolean v) { ensureLoaded(); gridEnabled = v; save(); }
    public static int gridModeIndex() { ensureLoaded(); return gridModeIndex; }
    public static void setGridModeIndex(int v) {
        ensureLoaded();
        gridModeIndex = Math.max(0, Math.min(2, v));
        gridEnabled = gridModeIndex != 0;
        save();
    }
    public static int gridIntensity() { ensureLoaded(); return gridIntensity; }
    public static void setGridIntensity(int v) { ensureLoaded(); gridIntensity = v; save(); }
    public static int gridRadius() { ensureLoaded(); return gridRadius; }
    public static void setGridRadius(int v) { ensureLoaded(); gridRadius = v; save(); }
    public static int cursorGridRadius() { ensureLoaded(); return cursorGridRadius; }
    public static void setCursorGridRadius(int v) { ensureLoaded(); cursorGridRadius = Math.max(4, Math.min(24, v)); save(); }
    public static boolean showRuler() { ensureLoaded(); return showRuler; }
    public static void setShowRuler(boolean v) { ensureLoaded(); showRuler = v; save(); }
    public static boolean showWiring() { ensureLoaded(); return showWiring; }
    public static void setShowWiring(boolean v) { ensureLoaded(); showWiring = v; save(); }
    public static boolean showDiagnostics() { ensureLoaded(); return showDiagnostics; }
    public static void setShowDiagnostics(boolean v) { ensureLoaded(); showDiagnostics = v; save(); }
    public static boolean showCompartments() { ensureLoaded(); return showCompartments; }
    public static void setShowCompartments(boolean v) { ensureLoaded(); showCompartments = v; save(); }
    public static int testTransitionStyle() { ensureLoaded(); return testTransitionStyle; }
    public static void setTestTransitionStyle(int v) { ensureLoaded(); testTransitionStyle = Math.max(0, Math.min(3, v)); save(); }
    public static boolean world3dAnim() { ensureLoaded(); return world3dAnim; }
    public static void setWorld3dAnim(boolean v) { ensureLoaded(); world3dAnim = v; save(); }
    public static int undoLimit() { ensureLoaded(); return undoLimit; }
    public static void setUndoLimit(int v) { ensureLoaded(); undoLimit = Math.max(16, Math.min(512, v)); save(); }
    public static boolean showBuildLog() { ensureLoaded(); return showBuildLog; }
    public static void setShowBuildLog(boolean v) { ensureLoaded(); showBuildLog = v; save(); }

    private static int parseInt(Properties p, String k, int def) {
        String s = p.getProperty(k);
        if (s == null) return def;
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return def; }
    }

    private static boolean parseBool(Properties p, String k, boolean def) {
        String s = p.getProperty(k);
        return s == null ? def : Boolean.parseBoolean(s.trim());
    }

    private static Path configFile() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameDirectory == null) {
            return null;
        }
        return mc.gameDirectory.toPath().resolve("config").resolve("barotrauma-shipyard-settings.properties");
    }
}
