package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Properties;

/**
 * 造船厂可实时改键的快捷键注册表（轨道编辑器与第一人称工程模式共用），支持本地持久化。
 */
public final class ShipyardKeybinds {

    public enum Action {
        ROTATE_HORIZ("水平四向旋转", "朝向", GLFW.GLFW_KEY_R),
        ROTATE_VERT("上下朝向交替", "朝向", GLFW.GLFW_KEY_T),
        MIRROR("切换对称镜像", "朝向", GLFW.GLFW_KEY_M),
        TOOL_SINGLE("单块放置", "工具", GLFW.GLFW_KEY_V),
        TOOL_FILL("实心填充 / 第一人称切交互模式", "工具", GLFW.GLFW_KEY_B),
        TOOL_HOLLOW("空心方壳", "工具", GLFW.GLFW_KEY_N),
        TOOL_ELLIPSOID("椭球艇壳", "工具", GLFW.GLFW_KEY_O),
        TOOL_LINE("三维直线", "工具", GLFW.GLFW_KEY_L),
        TOOL_REPLACE("区域替换", "工具", GLFW.GLFW_KEY_Y),
        TOOL_ERASE("框选删除", "工具", GLFW.GLFW_KEY_X),
        TOOL_COPY("框选复制", "工具", GLFW.GLFW_KEY_C),
        TOOL_WIRE("设备连线", "工具", GLFW.GLFW_KEY_J),
        TOOL_EYEDROPPER("取色吸管", "工具", GLFW.GLFW_KEY_0),
        TOGGLE_GRID("开关单方块网格", "视野", GLFW.GLFW_KEY_G),
        TOGGLE_SLICE("开关 Y 轴水平剖面", "视野", GLFW.GLFW_KEY_U),
        TOGGLE_COMPARTMENTS("开关舱室分区着色", "视野", GLFW.GLFW_KEY_P),
        TOGGLE_DIAGNOSTICS("开关问题诊断高亮", "视野", GLFW.GLFW_KEY_K),
        FOCUS_ISSUE("聚焦准星 / 第一人称找问题", "视口", GLFW.GLFW_KEY_F),
        RESET_VIEW("重置轨道相机", "视口", GLFW.GLFW_KEY_HOME),
        PLANE_DOWN("降低工作层 Y", "视口", GLFW.GLFW_KEY_LEFT_BRACKET),
        PLANE_UP("升高工作层 Y", "视口", GLFW.GLFW_KEY_RIGHT_BRACKET),
        TOGGLE_DOCK("折叠底部方块库", "界面", GLFW.GLFW_KEY_Q),
        TOGGLE_INSPECTOR("折叠右侧属性栏", "界面", GLFW.GLFW_KEY_I),
        TOGGLE_HIDE_UI("隐藏/显示全部面板", "界面", GLFW.GLFW_KEY_H);

        public final String title;
        public final String group;
        public final int defaultKey;

        Action(String title, String group, int defaultKey) {
            this.title = title;
            this.group = group;
            this.defaultKey = defaultKey;
        }
    }

    private static final EnumMap<Action, Integer> BINDINGS = new EnumMap<>(Action.class);
    private static boolean loaded;

    private ShipyardKeybinds() {
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (Action a : Action.values()) {
            BINDINGS.put(a, a.defaultKey);
        }
        Path file = configFile();
        if (file != null && Files.isRegularFile(file)) {
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
                for (Action a : Action.values()) {
                    String raw = props.getProperty(a.name());
                    if (raw != null) {
                        try {
                            int code = Integer.parseInt(raw.trim());
                            if (code > 0) {
                                BINDINGS.put(a, code);
                            }
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
            } catch (IOException ignored) {
            }
        }
    }

    public static int key(Action action) {
        ensureLoaded();
        return BINDINGS.getOrDefault(action, action.defaultKey);
    }

    public static boolean matches(Action action, int keyCode) {
        return key(action) == keyCode;
    }

    public static boolean isReservedKey(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ESCAPE
                || keyCode == GLFW.GLFW_KEY_TAB
                || (keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4);
    }

    public static void rebind(Action action, int newKeyCode) {
        if (action == null || newKeyCode <= 0 || isReservedKey(newKeyCode)) {
            return;
        }
        ensureLoaded();
        int oldKey = BINDINGS.getOrDefault(action, action.defaultKey);
        // 若新按键已被其他动作占用，互换两者避免快捷键冲突遮蔽。
        for (Action other : Action.values()) {
            if (other != action && BINDINGS.getOrDefault(other, other.defaultKey) == newKeyCode) {
                BINDINGS.put(other, oldKey);
                break;
            }
        }
        BINDINGS.put(action, newKeyCode);
        save();
    }

    public static void resetAll() {
        ensureLoaded();
        for (Action a : Action.values()) {
            BINDINGS.put(a, a.defaultKey);
        }
        save();
    }

    public static String label(Action action) {
        return keyName(key(action));
    }

    public static String keyName(int keyCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT_BRACKET -> "[";
            case GLFW.GLFW_KEY_RIGHT_BRACKET -> "]";
            case GLFW.GLFW_KEY_HOME -> "Home";
            case GLFW.GLFW_KEY_SPACE -> "Space";
            case GLFW.GLFW_KEY_TAB -> "Tab";
            case GLFW.GLFW_KEY_MINUS -> "-";
            case GLFW.GLFW_KEY_EQUAL -> "=";
            case GLFW.GLFW_KEY_SEMICOLON -> ";";
            case GLFW.GLFW_KEY_COMMA -> ",";
            case GLFW.GLFW_KEY_PERIOD -> ".";
            case GLFW.GLFW_KEY_SLASH -> "/";
            default -> {
                String s = InputConstants.Type.KEYSYM.getOrCreate(keyCode).getDisplayName().getString();
                yield s.length() <= 3 ? s.toUpperCase(Locale.ROOT) : s;
            }
        };
    }

    private static void save() {
        Path file = configFile();
        if (file == null) {
            return;
        }
        Properties props = new Properties();
        for (Action a : Action.values()) {
            props.setProperty(a.name(), Integer.toString(key(a)));
        }
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                props.store(out, "Barotrauma Shipyard Editor Keybinds");
            }
        } catch (IOException ignored) {
        }
    }

    private static Path configFile() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gameDirectory == null) {
            return null;
        }
        return mc.gameDirectory.toPath().resolve("config").resolve("barotrauma-shipyard-keys.properties");
    }
}
