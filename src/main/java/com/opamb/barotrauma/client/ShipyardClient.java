package com.opamb.barotrauma.client;

import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardRequestPacket;
import com.opamb.barotrauma.network.ShipyardStatePacket;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

/**
 * 造船厂编辑器客户端状态：轨道相机、目标方块、工具模式、对称轴、工作平面与打开/关闭。
 */
@Mod.EventBusSubscriber(modid = com.opamb.barotrauma.BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardClient {

    public static final KeyMapping TOGGLE_EDITOR = new KeyMapping(
            "key.barotrauma.shipyard_editor", GLFW.GLFW_KEY_TAB, "key.categories.barotrauma");

    public enum ViewMode {
        PERSPECTIVE,
        FRONT,
        BACK,
        SIDE,
        LEFT,
        TOP,
        BOTTOM
    }

    public enum GridMode {
        OFF,
        ALL,
        AXES_AND_CURSOR
    }

    public enum ToolMode {
        SINGLE,
        BOX_FILL,
        BOX_HOLLOW,
        ELLIPSOID,
        BOX_WALLS,
        LINE,
        REPLACE,
        BOX_ERASE,
        COPY_SELECT,
        CUT_SELECT,
        PASTE,
        WIRE,
        EYEDROPPER,
        SCAFFOLD
    }

    /** 第一人称快捷建筑工具（汲取 Construction Wand / Building Gadgets / Effortless Building 灵感）。 */
    public enum FpTool {
        SINGLE("单块建造", "V", 0xFFF08A2C, "原版朝向单块放置与拆除"),
        WAND_EXTRUDE("延展法杖", "Z", 0xFF47D8B0, "沿点击面自动延展整片同类方块"),
        REPLACE_BRUSH("材质替换", "Y", 0xFF55D98C, "共面刷子批量替换同类方块"),
        LINE("两点直线", "L", 0xFF5AD4FF, "右键定起点与终点拉出三维直线"),
        BOX_FILL("两点填充", "B", 0xFFF2A444, "右键定对角快速铺设甲板或舱壁"),
        BOX_HOLLOW("空心舱室", "N", 0xFFFFB84D, "右键定对角一键生成水密空心舱壳"),
        BOX_ERASE("框选拆除", "X", 0xFFFF6659, "右键定对角大范围清除船体区域"),
        WIRE("设备连线", "J", 0xFF6FD3FF, "右键两台设备快速绑定电力或炮台");

        public final String label;
        public final String keyHint;
        public final int color;
        public final String desc;

        FpTool(String label, String keyHint, int color, String desc) {
            this.label = label;
            this.keyHint = keyHint;
            this.color = color;
            this.desc = desc;
        }

        public boolean isTwoPoint() {
            return this == LINE || this == BOX_FILL || this == BOX_HOLLOW || this == BOX_ERASE;
        }

        public byte shapeMode() {
            return switch (this) {
                case LINE -> ShipyardShapes.MODE_LINE;
                case BOX_HOLLOW -> ShipyardShapes.MODE_FILL_HOLLOW;
                case BOX_ERASE -> ShipyardShapes.MODE_CLEAR;
                default -> ShipyardShapes.MODE_FILL_SOLID;
            };
        }
    }

    /** 第一人称交互模式专用工具（不可破坏或放置方块）。 */
    public enum InteractTool {
        HAND("原生交互手", "1", 0xFF34C8AD, "右键直接开关舱门、爬梯、使用设备", "tool_hand.png"),
        WIRE("设备连线器", "2", 0xFF6FD3FF, "右键绑定/解绑 · Shift+右键清空连线", "tool_wire.png"),
        WRENCH("朝向扳手", "3", 0xFFF2A444, "右键顺时针旋转 · Shift+右键上下/合页翻转", "tool_wrench.png"),
        TUNER("属性调节器", "4", 0xFF5AD4FF, "右键打开属性面板 · Shift+右键快切开关", "tool_tuner.png"),
        PAINTER("属性涂刷器", "5", 0xFFB87EFF, "左键吸取状态/供电 · 右键刷入同类方块", "tool_painter.png"),
        PROBE("诊断探针", "6", 0xFF55D98C, "右键体检舱室水密、供电与最近破口", "tool_probe.png");

        public final String label;
        public final String keyHint;
        public final int color;
        public final String desc;
        public final net.minecraft.resources.ResourceLocation iconTexture;

        InteractTool(String label, String keyHint, int color, String desc, String texName) {
            this.label = label;
            this.keyHint = keyHint;
            this.color = color;
            this.desc = desc;
            this.iconTexture = new net.minecraft.resources.ResourceLocation(
                    com.opamb.barotrauma.BarotraumaMod.MOD_ID,
                    "textures/gui/shipyard_interact/" + texName);
        }
    }

    public record ClipboardBlock(BlockPos rel, BlockState state, net.minecraft.nbt.CompoundTag beTag) {
        public ClipboardBlock(BlockPos rel, BlockState state) {
            this(rel, state, null);
        }
    }

    private static volatile ShipyardStatePacket state;
    private static com.opamb.barotrauma.network.ShipyardStatusPacket status;
    private static volatile boolean editorOpen;
    private static Vec3 focus = Vec3.ZERO;
    private static float yaw = 45.0F;
    private static float pitch = 25.0F;
    private static double distance = 48.0D;
    private static BlockPos target;
    private static BlockPos targetFace;
    private static BlockPos lastValidTarget;
    private static BlockPos hitFace;
    private static Direction hitDirection = Direction.UP;
    private static BlockHitResult lastFirstPersonHit;
    private static boolean hitOnPlane;
    private static BlockState ghostState;
    private static boolean autoOpened;
    private static boolean hideGuiPrevious;
    private static java.util.List<com.opamb.barotrauma.network.ShipyardLibraryListPacket.Entry> library
            = java.util.List.of();
    private static int libraryTotalCount;
    private static java.util.List<BlockPos> repairPreviewCells = java.util.List.of();
    private static int lastSliceSectionY = Integer.MIN_VALUE;
    private static boolean lastSliceEnabled;
    private static Direction.Axis lastSliceAxis = Direction.Axis.Y;

    private static ViewMode viewMode = ViewMode.PERSPECTIVE;
    private static GridMode gridMode = GridMode.ALL;
    private static int gridRadius = 32;
    private static int gridIntensity = 1; // 0=柔和 1=标准 2=高对比
    private static ToolMode toolMode = ToolMode.SINGLE;
    private static int rotationSteps;
    private static int verticalFacing; // 0=水平四向(R) 1=朝上(T) 2=朝下(T)
    private static byte mirrorAxis = ShipyardShapes.MIRROR_NONE;
    private static volatile int workPlaneOffset;
    private static boolean pointerOverUi;
    private static boolean showDiagnostics = true;
    private static boolean showRuler = true;
    private static boolean showCompartments;
    private static boolean showWiring = true;
    private static volatile boolean sliceEnabled;
    private static volatile Direction.Axis sliceAxis = Direction.Axis.Y;
    private static volatile int sliceAxisOffset;
    private static int mirrorCenterMode; // 0=船坞原点 1=潜艇中心 2=自定义方块
    private static int customMirrorX;
    private static int customMirrorZ;
    private static Direction scaffoldDragDir;
    private static boolean settingsSynced;
    private static int diagnosticCursor;
    private static BlockState replaceFilter;
    private static BlockPos wireAnchor;
    private static BlockPos pasteNudgeOffset = BlockPos.ZERO;
    private static java.util.List<ClipboardBlock> clipboard = java.util.List.of();
    private static int pasteRotation;
    private static java.util.List<ClipboardBlock> cachedRotatedClip = java.util.List.of();
    private static java.util.List<ClipboardBlock> cachedRotatedSource;
    private static int cachedRotatedTurns = -1;

    private static boolean dragActive;
    private static BlockPos dragAnchor;
    private static BlockPos dragCurrent;
    private static byte dragMode;

    public static final int HOTBAR_SIZE = 9;
    public static final int HOTBAR_SETS = 2;
    private static final ShipyardPalette.Entry[][] hotbars = new ShipyardPalette.Entry[HOTBAR_SETS][HOTBAR_SIZE];
    private static int hotbarSet;
    private static int hotbarSlot;
    private static boolean hotbarInitialized;
    private static long hotbarSetSwitchMs;
    private static int hotbarSetSwitchDir = 1;
    private static final long[] hotbarSlotPopMs = new long[HOTBAR_SIZE];
    private static long fpToolSwitchMs;
    private static ShipyardPalette.Entry selectedEntry;
    private static net.minecraft.world.item.ItemStack wireVisualStack;
    private static String toastMessage = "";
    private static boolean toastIsError;
    private static long toastUntilMs;
    private static int toastSeq;
    private static boolean firstPersonBuildMode = true;
    private static FpTool fpTool = FpTool.SINGLE;
    private static InteractTool interactTool = InteractTool.HAND;
    private static long interactToolSwitchMs;
    private static long interactActionPulseMs;
    private static int interactActionSlot = -1;
    private static long modeSwitchMs;
    private static net.minecraft.world.level.block.Block copiedConfigBlock;
    private static net.minecraft.nbt.CompoundTag copiedConfigTag;
    private static String copiedConfigLabel = "";
    private static BlockPos probeTargetPos;
    private static String probeTitle = "";
    private static String probeDetail = "";
    private static BlockPos probeLeakPos;
    private static long probeUntilMs;
    private static final int[] FP_WAND_LIMITS = {4, 8, 16, 32, 64};
    private static int fpWandLimitIdx = 2;
    private static int fpReplaceRadius = 1; // 0..4 => 1x1..9x9
    private static final double[] FP_REACH_LEVELS = {6.0D, 12.0D, 20.0D, 32.0D};
    private static int fpReachIdx = 1;
    private static boolean fpAirPlace;
    private static String trackedRequirementId;

    private static float perspectiveYaw = 45.0F;
    private static float perspectivePitch = 25.0F;
    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 lastCamera = Vec3.ZERO;
    private static boolean matricesReady;
    private static int lastMouseX;
    private static int lastMouseY;

    private ShipyardClient() {
    }

    public static void accept(ShipyardStatePacket packet) {
        syncSettingsOnce();
        boolean first = state == null;
        state = packet;
        if (first) {
            focus = new Vec3(packet.originX() + 0.5D, packet.originY() + 6.0D,
                    packet.originZ() + 0.5D);
            distance = 48.0D;
        }
    }

    public static void acceptStatus(com.opamb.barotrauma.network.ShipyardStatusPacket packet) {
        status = packet;
        if (trackedRequirementId != null && packet != null) {
            for (var req : packet.requirements()) {
                if (trackedRequirementId.equals(req.id())
                        && req.state() == com.opamb.barotrauma.world.shipyard.ShipyardValidator.State.OK) {
                    showToast("✓ 条件已满足：" + req.detail());
                    trackedRequirementId = null;
                    break;
                }
            }
        }
        if (floodPreviewEnabled) {
            recomputeFloodPreview();
        }
    }

    public static String trackedRequirementId() {
        return trackedRequirementId;
    }

    public static com.opamb.barotrauma.world.shipyard.ShipyardValidator.Requirement trackedRequirement() {
        if (trackedRequirementId == null || status == null) {
            return null;
        }
        for (var req : status.requirements()) {
            if (trackedRequirementId.equals(req.id())) {
                return req;
            }
        }
        return null;
    }

    public static boolean toggleTrackedRequirement(String reqId) {
        if (reqId == null || reqId.isEmpty() || reqId.equals(trackedRequirementId)) {
            trackedRequirementId = null;
            return false;
        }
        trackedRequirementId = reqId;
        return true;
    }

    public static void clearTrackedRequirement() {
        trackedRequirementId = null;
    }

    public static com.opamb.barotrauma.network.ShipyardStatusPacket status() {
        return status;
    }

    public static boolean inShipyard() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension().equals(ModDimensions.SHIPYARD);
    }

    public static void acceptLibrary(com.opamb.barotrauma.network.ShipyardLibraryListPacket packet) {
        library = packet.entries();
        libraryTotalCount = packet.totalCount();
        if (Minecraft.getInstance().screen instanceof ShipyardLibraryScreen screen) {
            screen.refresh();
        }
    }

    public static java.util.List<com.opamb.barotrauma.network.ShipyardLibraryListPacket.Entry> library() {
        return library;
    }

    public static int libraryTotalCount() {
        return libraryTotalCount;
    }

    public static void openLibrary() {
        if (!inShipyard()) {
            return;
        }
        ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardLibraryActionPacket.list());
        Minecraft.getInstance().setScreen(new ShipyardLibraryScreen());
    }

    public static void returnToEditor() {
        Minecraft mc = Minecraft.getInstance();
        if (!inShipyard()) {
            // 被传送/命令带离船厂后，船库界面也必须能关掉，不能把玩家卡在 Screen 里。
            mc.setScreen(null);
            return;
        }
        mc.setScreen(new ShipyardEditorScreen());
    }

    public static boolean inTest() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension().equals(ModDimensions.SHIPYARD_TEST);
    }

    public static boolean editorActive() {
        return editorOpen && inShipyard();
    }

    /** 玩家在船厂维度且已退出轨道界面，处于第一人称沉浸式工程模式。 */
    public static boolean firstPersonActive() {
        return inShipyard() && !editorOpen && Minecraft.getInstance().screen == null;
    }

    public static boolean firstPersonBuildMode() {
        return firstPersonBuildMode;
    }

    public static void toggleFirstPersonBuildMode() {
        setFirstPersonBuildMode(!firstPersonBuildMode);
    }

    public static void setFirstPersonBuildMode(boolean buildMode) {
        if (firstPersonBuildMode == buildMode) {
            return;
        }
        firstPersonBuildMode = buildMode;
        modeSwitchMs = System.currentTimeMillis();
        cancelDrag();
        wireAnchor = null;
        if (inShipyard() && !editorActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
        showToast(firstPersonBuildMode
                ? "第一人称：工程建造模式（" + fpTool.label + "）"
                : "第一人称：交互模式 · " + interactTool.label + "（不可破坏/放置）");
    }

    public static long modeSwitchMs() {
        return modeSwitchMs;
    }

    public static InteractTool interactTool() {
        return interactTool;
    }

    public static long interactToolSwitchMs() {
        return interactToolSwitchMs;
    }

    public static long interactActionPulseMs() {
        return interactActionPulseMs;
    }

    public static int interactActionSlot() {
        return interactActionSlot;
    }

    public static void triggerInteractPulse() {
        interactActionPulseMs = System.currentTimeMillis();
        interactActionSlot = interactTool.ordinal();
    }

    public static void selectInteractTool(int idx) {
        InteractTool[] all = InteractTool.values();
        if (idx < 0 || idx >= all.length) {
            return;
        }
        InteractTool next = all[idx];
        boolean changed = next != interactTool || firstPersonBuildMode;
        interactTool = next;
        if (firstPersonBuildMode) {
            setFirstPersonBuildMode(false);
        }
        if (changed) {
            interactToolSwitchMs = System.currentTimeMillis();
            wireAnchor = null;
            if (inShipyard() && !editorActive()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
            }
        }
    }

    public static void stepInteractTool(int delta) {
        InteractTool[] all = InteractTool.values();
        int next = Math.floorMod(interactTool.ordinal() + delta, all.length);
        selectInteractTool(next);
    }

    public static void setCopiedConfig(net.minecraft.world.level.block.Block block,
                                       net.minecraft.nbt.CompoundTag tag, String label) {
        copiedConfigBlock = block;
        copiedConfigTag = tag == null ? null : tag.copy();
        copiedConfigLabel = label == null ? "" : label;
    }

    public static net.minecraft.world.level.block.Block copiedConfigBlock() {
        return copiedConfigBlock;
    }

    public static net.minecraft.nbt.CompoundTag copiedConfigTag() {
        return copiedConfigTag;
    }

    public static String copiedConfigLabel() {
        return copiedConfigLabel;
    }

    public static void setProbeResult(BlockPos pos, String title, String detail, BlockPos leakPos) {
        probeTargetPos = pos == null ? null : pos.immutable();
        probeTitle = title == null ? "" : title;
        probeDetail = detail == null ? "" : detail;
        probeLeakPos = leakPos == null ? null : leakPos.immutable();
        probeUntilMs = System.currentTimeMillis() + 4500L;
    }

    public static BlockPos probeTargetPos() {
        return probeTargetPos;
    }

    public static String probeTitle() {
        return probeTitle;
    }

    public static String probeDetail() {
        return probeDetail;
    }

    public static BlockPos probeLeakPos() {
        return probeLeakPos;
    }

    public static long probeUntilMs() {
        return probeUntilMs;
    }

    public static FpTool fpTool() {
        return fpTool;
    }

    public static void setFpTool(FpTool next) {
        FpTool chosen = next == null ? FpTool.SINGLE : next;
        boolean changed = chosen != fpTool || !firstPersonBuildMode;
        fpTool = chosen;
        firstPersonBuildMode = true;
        cancelDrag();
        wireAnchor = null;
        if (chosen == FpTool.WIRE) {
            toolMode = ToolMode.WIRE;
        } else if (toolMode == ToolMode.WIRE) {
            toolMode = ToolMode.SINGLE;
        }
        if (changed) {
            fpToolSwitchMs = System.currentTimeMillis();
            if (inShipyard() && !editorActive()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player != null) {
                    mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
                }
            }
        }
    }

    public static long fpToolSwitchMs() {
        return fpToolSwitchMs;
    }

    public static int fpWandLimit() {
        return FP_WAND_LIMITS[Mth.clamp(fpWandLimitIdx, 0, FP_WAND_LIMITS.length - 1)];
    }

    public static int fpReplaceRadius() {
        return Mth.clamp(fpReplaceRadius, 0, 4);
    }

    public static String fpReplaceSizeLabel() {
        int size = fpReplaceRadius() * 2 + 1;
        return size + "×" + size;
    }

    public static double fpReach() {
        return FP_REACH_LEVELS[Mth.clamp(fpReachIdx, 0, FP_REACH_LEVELS.length - 1)];
    }

    public static boolean fpAirPlace() {
        return fpAirPlace;
    }

    public static void toggleFpAirPlace() {
        fpAirPlace = !fpAirPlace;
        showToast("凌空起手放置：" + (fpAirPlace ? "开启（指向虚空可在眼前 5 格直接放块）" : "关闭"));
    }

    /** Ctrl + 滚轮调节当前第一人称工具参数（延展格数 / 替换刷半径 / 工程射程）。 */
    public static void adjustFpParam(int delta) {
        if (delta == 0) {
            return;
        }
        int step = delta > 0 ? 1 : -1;
        if (fpTool == FpTool.WAND_EXTRUDE) {
            fpWandLimitIdx = Mth.clamp(fpWandLimitIdx + step, 0, FP_WAND_LIMITS.length - 1);
            showToast("延展法杖上限：" + fpWandLimit() + " 格");
        } else if (fpTool == FpTool.REPLACE_BRUSH) {
            fpReplaceRadius = Mth.clamp(fpReplaceRadius + step, 0, 4);
            showToast("材质替换刷范围：" + fpReplaceSizeLabel());
        } else {
            fpReachIdx = Mth.clamp(fpReachIdx + step, 0, FP_REACH_LEVELS.length - 1);
            showToast("第一人称工程射程：" + (int) fpReach() + " 格");
        }
    }

    public static String fpParamBadge() {
        if (fpTool == FpTool.WAND_EXTRUDE) {
            return "延展≤" + fpWandLimit();
        }
        if (fpTool == FpTool.REPLACE_BRUSH) {
            return "刷" + fpReplaceSizeLabel();
        }
        return "射程" + (int) fpReach() + "m";
    }

    /** 计算第一人称延展法杖当前准星下的实时预览格列表。 */
    public static java.util.List<BlockPos> firstPersonWandPreview() {
        if (!firstPersonBuildMode || fpTool != FpTool.WAND_EXTRUDE || target == null || hitDirection == null) {
            return java.util.List.of();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return java.util.List.of();
        }
        BlockState src = mc.level.getBlockState(target);
        if (src.isAir()) {
            return java.util.List.of();
        }
        net.minecraft.world.level.block.Block srcBlock = src.getBlock();
        return ShipyardShapes.collectExtrudeFace(
                target, hitDirection, fpWandLimit(),
                p -> insideClientPlot(p) && mc.level.getBlockState(p).is(srcBlock),
                p -> insideClientPlot(p) && mc.level.getBlockState(p).canBeReplaced());
    }

    /** 计算第一人称材质替换刷当前准星下将被替换的匹配格列表。 */
    public static java.util.List<BlockPos> firstPersonReplacePreview() {
        if (!firstPersonBuildMode || fpTool != FpTool.REPLACE_BRUSH || target == null || hitDirection == null) {
            return java.util.List.of();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return java.util.List.of();
        }
        BlockState src = mc.level.getBlockState(target);
        if (src.isAir()
                || (!com.opamb.barotrauma.registry.ModShipBlocks.isShipBlock(src)
                && !com.opamb.barotrauma.registry.ModShipBlocks.isEquipment(src))) {
            return java.util.List.of();
        }
        BlockPos[] bounds = ShipyardShapes.planarBrushBounds(target, hitDirection, fpReplaceRadius());
        if (bounds == null) {
            return java.util.List.of();
        }
        net.minecraft.world.level.block.Block srcBlock = src.getBlock();
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(bounds[0], bounds[1])) {
            if (!insideClientPlot(p)) {
                continue;
            }
            BlockState st = mc.level.getBlockState(p);
            if (st.is(srcBlock) && isMasterOrSinglePart(st)) {
                out.add(p.immutable());
            }
        }
        return out;
    }

    private static void ensureHotbarInit() {
        if (hotbarInitialized) {
            return;
        }
        var all = ShipyardPalette.entries();
        if (all.isEmpty()) {
            return;
        }
        hotbarInitialized = true;
        // 第 1 套：核心船体与主动力/泵类
        String[] preferredSet1 = {
                "hull", "glass", "bulkhead_door", "hatch",
                "reactor", "engine", "drain_pump", "ballast_pump", "junction_box"
        };
        // 第 2 套：导航/维生/储能/武器/通道等常用设备
        String[] preferredSet2 = {
                "navigation_terminal", "oxygen_generator", "vent", "battery",
                "supercapacitor", "periscope", "coilgun", "turret", "ladder"
        };
        fillHotbarSet(0, preferredSet1, all);
        fillHotbarSet(1, preferredSet2, all);
        if (selectedEntry == null && hotbars[0][0] != null) {
            selectedEntry = hotbars[0][0];
        }
    }

    private static void fillHotbarSet(int setIdx, String[] preferred, java.util.List<ShipyardPalette.Entry> all) {
        int filled = 0;
        for (String key : preferred) {
            if (filled >= HOTBAR_SIZE) {
                break;
            }
            for (ShipyardPalette.Entry entry : all) {
                String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                        .getKey(entry.state().getBlock()).getPath();
                if (path.contains(key) && !containsInHotbar(setIdx, entry, filled)) {
                    hotbars[setIdx][filled++] = entry;
                    break;
                }
            }
        }
        for (ShipyardPalette.Entry entry : all) {
            if (filled >= HOTBAR_SIZE) {
                break;
            }
            if (!containsInHotbar(setIdx, entry, filled)
                    && (setIdx == 0 || !containsInHotbar(0, entry, HOTBAR_SIZE))) {
                hotbars[setIdx][filled++] = entry;
            }
        }
        for (ShipyardPalette.Entry entry : all) {
            if (filled >= HOTBAR_SIZE) {
                break;
            }
            if (!containsInHotbar(setIdx, entry, filled)) {
                hotbars[setIdx][filled++] = entry;
            }
        }
    }

    private static boolean containsInHotbar(int setIdx, ShipyardPalette.Entry entry, int limit) {
        for (int i = 0; i < limit; i++) {
            if (hotbars[setIdx][i] != null && hotbars[setIdx][i].state().getBlock() == entry.state().getBlock()) {
                return true;
            }
        }
        return false;
    }

    public static int hotbarSet() {
        return hotbarSet;
    }

    public static long hotbarSetSwitchMs() {
        return hotbarSetSwitchMs;
    }

    public static int hotbarSetSwitchDir() {
        return hotbarSetSwitchDir;
    }

    public static long hotbarSlotPopMs(int slot) {
        if (slot < 0 || slot >= HOTBAR_SIZE) {
            return 0L;
        }
        return hotbarSlotPopMs[slot];
    }

    public static void selectHotbarSet(int set) {
        ensureHotbarInit();
        int next = Math.floorMod(set, HOTBAR_SETS);
        if (next == hotbarSet) {
            return;
        }
        hotbarSetSwitchDir = next > hotbarSet ? 1 : -1;
        hotbarSet = next;
        hotbarSetSwitchMs = System.currentTimeMillis();
        selectedEntry = hotbars[hotbarSet][hotbarSlot];
        if (inShipyard() && !editorActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
        showToast("工程快捷栏：第 " + (hotbarSet + 1) + " 套 / 共 " + HOTBAR_SETS + " 套");
    }

    public static void toggleHotbarSet() {
        selectHotbarSet((hotbarSet + 1) % HOTBAR_SETS);
    }

    public static int hotbarSlot() {
        return hotbarSlot;
    }

    public static ShipyardPalette.Entry hotbarEntry(int slot) {
        return hotbarEntry(hotbarSet, slot);
    }

    public static ShipyardPalette.Entry hotbarEntry(int set, int slot) {
        ensureHotbarInit();
        if (set < 0 || set >= HOTBAR_SETS || slot < 0 || slot >= HOTBAR_SIZE) {
            return null;
        }
        return hotbars[set][slot];
    }

    public static void selectHotbarSlot(int slot) {
        ensureHotbarInit();
        int next = Math.floorMod(slot, HOTBAR_SIZE);
        boolean changed = next != hotbarSlot;
        hotbarSlot = next;
        selectedEntry = hotbars[hotbarSet][hotbarSlot];
        if (changed && inShipyard() && !editorActive()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
    }

    /** 第一人称主手视觉物品：建造模式手持当前工程槽方块，交互模式手持对应专属工具（原生手露右手）。 */
    public static net.minecraft.world.item.ItemStack firstPersonHeldVisual() {
        if (!inShipyard() || editorActive()) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }
        if (!firstPersonBuildMode) {
            return switch (interactTool) {
                case HAND -> net.minecraft.world.item.ItemStack.EMPTY;
                case WIRE -> new net.minecraft.world.item.ItemStack(
                        com.opamb.barotrauma.registry.ModItems.SCREWDRIVER.get());
                case WRENCH -> new net.minecraft.world.item.ItemStack(
                        com.opamb.barotrauma.registry.ModItems.WRENCH.get());
                case TUNER -> new net.minecraft.world.item.ItemStack(
                        com.opamb.barotrauma.registry.ModItems.CONDITION_TOOL.get());
                case PAINTER -> new net.minecraft.world.item.ItemStack(
                        net.minecraft.world.item.Items.BRUSH);
                case PROBE -> new net.minecraft.world.item.ItemStack(
                        com.opamb.barotrauma.registry.ModItems.FLASHLIGHT.get());
            };
        }
        if (fpTool == FpTool.BOX_ERASE) {
            return net.minecraft.world.item.ItemStack.EMPTY;
        }
        if (fpTool == FpTool.WIRE || toolMode == ToolMode.WIRE) {
            if (wireVisualStack == null) {
                wireVisualStack = new net.minecraft.world.item.ItemStack(
                        com.opamb.barotrauma.registry.ModItems.SCREWDRIVER.get());
            }
            return wireVisualStack;
        }
        ShipyardPalette.Entry entry = selectedEntry();
        return entry != null ? entry.icon() : net.minecraft.world.item.ItemStack.EMPTY;
    }

    /** 平滑呼吸渐变相位（0..1，约 2.8 秒一个周期），替代刺眼的硬切闪烁。 */
    public static float trackedBreath() {
        return 0.5F + 0.5F * (float) Math.sin(System.currentTimeMillis() * (Math.PI * 2.0D / 2800.0D));
    }

    public static int lerpColor(int c0, int c1, float t) {
        float k = Mth.clamp(t, 0.0F, 1.0F);
        int a = Math.round(((c0 >>> 24) & 0xFF) + (((c1 >>> 24) & 0xFF) - ((c0 >>> 24) & 0xFF)) * k);
        int r = Math.round(((c0 >>> 16) & 0xFF) + (((c1 >>> 16) & 0xFF) - ((c0 >>> 16) & 0xFF)) * k);
        int g = Math.round(((c0 >>> 8) & 0xFF) + (((c1 >>> 8) & 0xFF) - ((c0 >>> 8) & 0xFF)) * k);
        int b = Math.round((c0 & 0xFF) + ((c1 & 0xFF) - (c0 & 0xFF)) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public static int trackedBorderColor() {
        return lerpColor(0x94B58D42, 0xDCEBC260, trackedBreath());
    }

    public static int trackedGlowTop() {
        return lerpColor(0x10B58D42, 0x26EBC260, trackedBreath());
    }

    public static int trackedGlowBottom() {
        return lerpColor(0x22987330, 0x42DCA84A, trackedBreath());
    }

    public static void stepHotbarSlot(int delta) {
        selectHotbarSlot(hotbarSlot + delta);
    }

    public static void setHotbarSlot(int slot, ShipyardPalette.Entry entry) {
        setHotbarSlot(hotbarSet, slot, entry);
    }

    public static void setHotbarSlot(int set, int slot, ShipyardPalette.Entry entry) {
        ensureHotbarInit();
        if (set < 0 || set >= HOTBAR_SETS || slot < 0 || slot >= HOTBAR_SIZE) {
            return;
        }
        hotbars[set][slot] = entry;
        if (set == hotbarSet) {
            hotbarSlotPopMs[slot] = System.currentTimeMillis();
            if (slot == hotbarSlot) {
                selectedEntry = entry;
                if (inShipyard() && !editorActive()) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player != null) {
                        mc.gameRenderer.itemInHandRenderer.itemUsed(net.minecraft.world.InteractionHand.MAIN_HAND);
                    }
                }
            }
        }
    }

    /** 若方块已在当前套快捷栏则切到该格，否则装入当前快捷栏格。 */
    public static void equipInHotbar(ShipyardPalette.Entry entry) {
        if (entry == null) {
            return;
        }
        ensureHotbarInit();
        for (int i = 0; i < HOTBAR_SIZE; i++) {
            if (hotbars[hotbarSet][i] != null && hotbars[hotbarSet][i].state().getBlock() == entry.state().getBlock()) {
                selectHotbarSlot(i);
                return;
            }
        }
        setHotbarSlot(hotbarSlot, entry);
    }

    public static ShipyardPalette.Entry selectedEntry() {
        ensureHotbarInit();
        return selectedEntry;
    }

    public static void setSelectedEntry(ShipyardPalette.Entry entry) {
        if (entry != null) {
            setHotbarSlot(hotbarSlot, entry);
        }
    }

    public static void selectBlockState(BlockState state) {
        if (state == null) {
            return;
        }
        syncRotationFromBlock(state);
        for (ShipyardPalette.Entry entry : ShipyardPalette.entries()) {
            if (entry.state().getBlock() == state.getBlock()) {
                equipInHotbar(entry);
                showToast("已吸取：" + entry.name() + "（槽" + (hotbarSlot + 1) + " · 朝" + rotationLabel() + "）");
                return;
            }
        }
    }

    /** 第一人称吸取方块：只装入快捷栏槽位，不覆盖手动朝向（第一人称朝向随原版玩家视角）。 */
    public static void selectBlockStateInFirstPerson(BlockState state) {
        if (state == null) {
            return;
        }
        for (ShipyardPalette.Entry entry : ShipyardPalette.entries()) {
            if (entry.state().getBlock() == state.getBlock()) {
                equipInHotbar(entry);
                showToast("已吸取：" + entry.name() + "（槽" + (hotbarSlot + 1) + "）");
                return;
            }
        }
    }

    public static void cycleSelectedEntry(int delta) {
        var all = ShipyardPalette.entries();
        if (all.isEmpty()) {
            return;
        }
        ShipyardPalette.Entry cur = selectedEntry();
        int idx = 0;
        for (int i = 0; i < all.size(); i++) {
            if (cur != null && all.get(i).state().getBlock() == cur.state().getBlock()) {
                idx = i;
                break;
            }
        }
        int next = Math.floorMod(idx + delta, all.size());
        setSelectedEntry(all.get(next));
        showToast("槽" + (hotbarSlot + 1) + " 切换为：" + selectedEntry.name());
    }

    public static void showToast(String msg) {
        showAlertToast(msg, false);
    }

    public static void showAlertToast(String msg, boolean isError) {
        toastMessage = msg == null ? "" : msg;
        toastIsError = isError;
        toastUntilMs = System.currentTimeMillis() + (isError ? 4600L : 2600L);
        toastSeq++;
        if (isError && toastMessage.contains("不连通") && !showDiagnostics) {
            showDiagnostics = true;
            ShipyardSettings.setShowDiagnostics(true);
        }
    }

    public static String activeToast() {
        return System.currentTimeMillis() <= toastUntilMs ? toastMessage : "";
    }

    public static boolean isToastError() {
        return toastIsError;
    }

    public static int toastSeq() {
        return toastSeq;
    }

    /** 第一人称准星射线拾取（射程可调，支持凌空起手与两点选区实时拉框），供虚影、法杖、替换刷与工程建造共用。 */
    public static void updateFirstPersonTarget() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            lastFirstPersonHit = null;
            clearTarget();
            return;
        }
        Vec3 eye = mc.player.getEyePosition(1.0F);
        Vec3 dir = mc.player.getViewVector(1.0F);
        double reach = fpReach();
        Vec3 end = eye.add(dir.scale(reach));
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            net.minecraft.world.item.context.BlockPlaceContext ctx =
                    new net.minecraft.world.item.context.BlockPlaceContext(
                            mc.player, net.minecraft.world.InteractionHand.MAIN_HAND,
                            net.minecraft.world.item.ItemStack.EMPTY, hit);
            target = hit.getBlockPos();
            hitFace = hit.getBlockPos();
            hitDirection = hit.getDirection();
            lastFirstPersonHit = hit;
            targetFace = ctx.getClickedPos();
            hitOnPlane = false;
        } else if (fpAirPlace && firstPersonBuildMode
                && fpTool != FpTool.WAND_EXTRUDE && fpTool != FpTool.REPLACE_BRUSH
                && fpTool != FpTool.WIRE && fpTool != FpTool.BOX_ERASE) {
            BlockPos airPos = BlockPos.containing(eye.add(dir.scale(Math.min(5.0D, reach))));
            if (insideClientPlot(airPos) && mc.level.getBlockState(airPos).canBeReplaced()) {
                Direction face = Direction.getNearest(-dir.x, -dir.y, -dir.z);
                target = null;
                hitFace = null;
                hitDirection = face;
                targetFace = airPos;
                lastFirstPersonHit = new BlockHitResult(Vec3.atCenterOf(airPos), face, airPos, false);
                hitOnPlane = true;
            } else {
                lastFirstPersonHit = null;
                clearTarget();
            }
        } else {
            lastFirstPersonHit = null;
            clearTarget();
        }
        if (dragActive()) {
            BlockPos cur = fpTool == FpTool.BOX_ERASE
                    ? (target != null ? target : targetFace)
                    : targetFace;
            if (cur != null) {
                updateDrag(cur);
            }
        }
        ShipyardPalette.Entry entry = selectedEntry();
        if (firstPersonBuildMode && fpTool != FpTool.WIRE && fpTool != FpTool.BOX_ERASE
                && entry != null && (targetFace != null || (fpTool == FpTool.REPLACE_BRUSH && target != null))) {
            ghostState = resolveFirstPersonPlacement(entry.state());
        } else {
            ghostState = null;
        }
    }

    /** 第一人称放置状态：直接复用方块自身的 getStateForPlacement(BlockPlaceContext)，完全遵循原版玩家视角与点击面逻辑。 */
    public static BlockState resolveFirstPersonPlacement(BlockState base) {
        if (base == null) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || lastFirstPersonHit == null) {
            return base;
        }
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(base.getBlock().asItem());
        net.minecraft.world.item.context.BlockPlaceContext ctx =
                new net.minecraft.world.item.context.BlockPlaceContext(
                        mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, stack, lastFirstPersonHit);
        BlockState placed = base.getBlock().getStateForPlacement(ctx);
        if (placed != null) {
            return placed;
        }
        // 多方块设备在空中侧面/悬空点击导致 getStateForPlacement 返回 null 时，仍按玩家原版朝向回退预览与放置。
        BlockState fallback = base;
        Direction playerHorizOpp = mc.player.getDirection().getOpposite();
        if (fallback.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            fallback = fallback.setValue(BlockStateProperties.HORIZONTAL_FACING, playerHorizOpp);
        }
        if (fallback.hasProperty(BlockStateProperties.FACING)) {
            Direction lookOpp = ctx.getNearestLookingDirection().getOpposite();
            Direction chosen = fallback.getBlock().getStateDefinition()
                    .getProperty("facing") != null
                    && BlockStateProperties.FACING.getPossibleValues().contains(lookOpp)
                    ? lookOpp : playerHorizOpp;
            try {
                fallback = fallback.setValue(BlockStateProperties.FACING, chosen);
            } catch (IllegalArgumentException ignored) {
                fallback = fallback.setValue(BlockStateProperties.FACING, playerHorizOpp);
            }
        }
        if (fallback.hasProperty(BlockStateProperties.AXIS)) {
            fallback = fallback.setValue(BlockStateProperties.AXIS, lastFirstPersonHit.getDirection().getAxis());
        }
        if (fallback.hasProperty(BlockStateProperties.HALF)) {
            Direction face = lastFirstPersonHit.getDirection();
            boolean topHalf = face == Direction.DOWN
                    || (face != Direction.UP
                    && lastFirstPersonHit.getLocation().y - lastFirstPersonHit.getBlockPos().getY() > 0.5D);
            fallback = fallback.setValue(BlockStateProperties.HALF,
                    topHalf ? net.minecraft.world.level.block.state.properties.Half.TOP
                            : net.minecraft.world.level.block.state.properties.Half.BOTTOM);
        }
        return fallback;
    }

    public static ShipyardStatePacket state() {
        return state;
    }

    public static BlockPos target() {
        return target;
    }

    public static BlockPos placePos() {
        return targetFace;
    }

    public static BlockPos hitFace() {
        return hitFace;
    }

    public static boolean hitOnPlane() {
        return hitOnPlane;
    }

    public static void clearTarget() {
        target = null;
        targetFace = null;
        hitFace = null;
        hitOnPlane = false;
    }

    public static void setPointerOverUi(boolean over) {
        pointerOverUi = over;
    }

    public static boolean isPointerOverUi() {
        return pointerOverUi;
    }

    public static Vec3 focus() {
        return focus;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    public static double distance() {
        return distance;
    }

    public static ViewMode viewMode() {
        return viewMode;
    }

    public static void setViewMode(ViewMode mode) {
        ViewMode next = mode == null ? ViewMode.PERSPECTIVE : mode;
        if (viewMode != ViewMode.PERSPECTIVE && next == ViewMode.PERSPECTIVE) {
            // 回到透视时恢复进入正交前的轨道角度，而不是停在 0/90/180。
            yaw = perspectiveYaw;
            pitch = perspectivePitch;
        } else if (viewMode == ViewMode.PERSPECTIVE && next != ViewMode.PERSPECTIVE) {
            perspectiveYaw = yaw;
            perspectivePitch = pitch;
        }
        viewMode = next;
        switch (viewMode) {
            case FRONT -> {
                yaw = 180.0F;
                pitch = 0.0F;
            }
            case BACK -> {
                yaw = 0.0F;
                pitch = 0.0F;
            }
            case SIDE -> {
                yaw = 90.0F;
                pitch = 0.0F;
            }
            case LEFT -> {
                yaw = -90.0F;
                pitch = 0.0F;
            }
            case TOP -> {
                yaw = 0.0F;
                // Minecraft 的 pitch 正值向下；相机在焦点上方，必须向下看。
                pitch = 90.0F;
            }
            case BOTTOM -> {
                yaw = 0.0F;
                pitch = -90.0F;
            }
            case PERSPECTIVE -> {
            }
        }
    }

    public static void resetView() {
        if (state != null) {
            focus = new Vec3(state.originX() + 0.5D, state.originY() + 6.0D,
                    state.originZ() + 0.5D);
        }
        distance = 48.0D;
        workPlaneOffset = 0;
        viewMode = ViewMode.PERSPECTIVE;
        yaw = 45.0F;
        pitch = 25.0F;
        perspectiveYaw = yaw;
        perspectivePitch = pitch;
    }

    /** 新开造船厂或载入新蓝图时将相机平滑归位到船台中心。 */
    public static void centerCameraOnPlot() {
        if (state != null) {
            focus = new Vec3(state.originX() + 0.5D, state.originY() + 4.0D,
                    state.originZ() + 0.5D);
        }
        distance = 28.0D;
        workPlaneOffset = 0;
        if (sliceEnabled) {
            sliceEnabled = false;
            refreshSliceChunks();
        }
    }

    private static java.util.List<com.opamb.barotrauma.network.ShipyardLogPacket.Entry> buildLog = java.util.List.of();
    private static int serverUndoLimit = 64;
    private static com.opamb.barotrauma.network.ShipyardLogPacket.Entry hoveredLogEntry;

    public static void updateBuildLog(com.opamb.barotrauma.network.ShipyardLogPacket packet) {
        if (packet == null) {
            return;
        }
        serverUndoLimit = packet.undoLimit();
        buildLog = java.util.List.copyOf(packet.entries());
    }

    public static java.util.List<com.opamb.barotrauma.network.ShipyardLogPacket.Entry> buildLog() {
        return buildLog;
    }

    public static int serverUndoLimit() {
        return serverUndoLimit;
    }

    public static void setHoveredLogEntry(com.opamb.barotrauma.network.ShipyardLogPacket.Entry entry) {
        hoveredLogEntry = entry;
    }

    public static com.opamb.barotrauma.network.ShipyardLogPacket.Entry hoveredLogEntry() {
        return hoveredLogEntry;
    }

    private static boolean floodPreviewEnabled;
    private static java.util.List<BlockPos> floodPreviewCells = java.util.List.of();

    public static boolean floodPreviewEnabled() {
        return floodPreviewEnabled;
    }

    public static java.util.List<BlockPos> floodPreviewCells() {
        return floodPreviewCells;
    }

    public static void toggleFloodPreview() {
        if (floodPreviewEnabled) {
            floodPreviewEnabled = false;
            floodPreviewCells = java.util.List.of();
            showToast("已关闭模拟进水预览");
            return;
        }
        recomputeFloodPreview();
        floodPreviewEnabled = true;
        showToast(floodPreviewCells.isEmpty()
                ? "未检测到可进水封闭舱室"
                : "模拟进水：将波及 " + floodPreviewCells.size() + " 格连通舱室");
    }

    private static void recomputeFloodPreview() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || status == null || status.minPos() == null || status.maxPos() == null) {
            floodPreviewCells = java.util.List.of();
            return;
        }
        java.util.Set<BlockPos> interior = new java.util.HashSet<>(status.dryFloorCells());
        interior.addAll(status.ballastFloorCells());
        BlockPos p = placePos();
        BlockPos seed = p != null && interior.contains(p) ? p : null;
        if (seed == null && !status.dryFloorCells().isEmpty()) {
            seed = findNearest(status.dryFloorCells(), focus);
        }
        if (seed == null && !status.ballastFloorCells().isEmpty()) {
            seed = findNearest(status.ballastFloorCells(), focus);
        }
        if (seed == null) {
            floodPreviewCells = java.util.List.of();
            return;
        }
        BlockPos min = status.minPos();
        BlockPos max = status.maxPos();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        java.util.Set<BlockPos> visited = new java.util.HashSet<>();
        queue.add(seed);
        visited.add(seed);
        while (!queue.isEmpty() && visited.size() < 4096) {
            BlockPos cur = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                if (next.getX() < min.getX() || next.getX() > max.getX()
                        || next.getY() < min.getY() || next.getY() > max.getY()
                        || next.getZ() < min.getZ() || next.getZ() > max.getZ()) {
                    continue;
                }
                var bs = mc.level.getBlockState(next);
                boolean passable = bs.isAir()
                        || (bs.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)
                        && bs.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN));
                if (passable) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        floodPreviewCells = java.util.List.copyOf(visited);
    }

    private static BlockPos findNearest(java.util.List<BlockPos> cells, Vec3 pos) {
        BlockPos best = cells.get(0);
        double bestDist = Double.MAX_VALUE;
        for (BlockPos c : cells) {
            double d = pos.distanceToSqr(c.getX() + 0.5D, c.getY() + 0.5D, c.getZ() + 0.5D);
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    public static int wireLinkCountFor(BlockPos pos) {
        if (pos == null || status == null) {
            return 0;
        }
        int count = 0;
        for (var link : status.wireLinks()) {
            if (pos.equals(link.from()) || pos.equals(link.to())) {
                count++;
            }
        }
        return count;
    }

    public static void focusOnHovered() {
        if (target != null) {
            setFocus(target);
        } else if (targetFace != null) {
            setFocus(targetFace);
        }
    }

    public static boolean orthographic() {
        return viewMode != ViewMode.PERSPECTIVE;
    }

    public static float orthoHalfHeight() {
        // 与透视相机同一 FOV 基准，切换时不会突然放大/缩小。
        double fov = Minecraft.getInstance().options.fov().get();
        double half = Math.tan(Math.toRadians(fov * 0.5D)) * distance;
        return (float) Math.max(1.2D, half);
    }

    public static GridMode gridMode() {
        return gridMode;
    }

    private static void syncSettingsOnce() {
        if (settingsSynced) {
            return;
        }
        settingsSynced = true;
        ShipyardSettings.ensureLoaded();
        gridMode = switch (ShipyardSettings.gridModeIndex()) {
            case 0 -> GridMode.OFF;
            case 2 -> GridMode.AXES_AND_CURSOR;
            default -> GridMode.ALL;
        };
        gridIntensity = Mth.clamp(ShipyardSettings.gridIntensity(), 0, 2);
        gridRadius = Mth.clamp(ShipyardSettings.gridRadius(), 12, 64);
        cursorGridRadius = Mth.clamp(ShipyardSettings.cursorGridRadius(), 4, 24);
        showRuler = ShipyardSettings.showRuler();
        showWiring = ShipyardSettings.showWiring();
        showDiagnostics = ShipyardSettings.showDiagnostics();
        showCompartments = ShipyardSettings.showCompartments();
    }

    public static Direction hitDirection() {
        return hitDirection;
    }

    public static void fitToShip() {
        if (status == null || status.minPos() == null || status.maxPos() == null) {
            resetView();
            return;
        }
        BlockPos min = status.minPos();
        BlockPos max = status.maxPos();
        focus = new Vec3(
                (min.getX() + max.getX() + 1) * 0.5D,
                (min.getY() + max.getY() + 1) * 0.5D,
                (min.getZ() + max.getZ() + 1) * 0.5D);
        double dx = max.getX() - min.getX() + 1;
        double dy = max.getY() - min.getY() + 1;
        double dz = max.getZ() - min.getZ() + 1;
        double diag = Math.sqrt(dx * dx + dy * dy + dz * dz);
        distance = Mth.clamp(diag * 0.95D, 8.0D, 180.0D);
        showToast("已框住整艇（" + (int) dx + "×" + (int) dy + "×" + (int) dz + "）");
    }

    public static void alignWorkPlaneToTarget() {
        if (state == null) {
            return;
        }
        BlockPos p = target != null ? target : (targetFace != null ? targetFace : lastValidTarget);
        if (p == null) {
            showToast("请将准星指向方块再对齐工作层");
            return;
        }
        int next = Mth.clamp(p.getY() - state.originY(), 0, ModDimensions.SHIPYARD_PLOT_RADIUS);
        workPlaneOffset = next;
        if (sliceEnabled) {
            refreshSliceChunks();
        }
        showToast("工作层已对齐至 Y=" + workPlaneY());
    }

    private static long gridRippleStartMs;

    public static long gridRippleStartMs() {
        return gridRippleStartMs;
    }

    public static float gridRippleProgress() {
        if (gridRippleStartMs <= 0L) {
            return -1.0F;
        }
        float t = (System.currentTimeMillis() - gridRippleStartMs) / 650.0F;
        if (t >= 1.0F) {
            gridRippleStartMs = 0L;
            return -1.0F;
        }
        return Math.max(0.0F, t);
    }

    public static void setGridMode(GridMode mode) {
        gridMode = mode == null ? GridMode.OFF : mode;
        ShipyardSettings.setGridModeIndex(gridMode.ordinal());
        gridRippleStartMs = System.currentTimeMillis();
    }

    public static void cycleGrid() {
        gridMode = switch (gridMode) {
            case OFF -> GridMode.ALL;
            case ALL -> GridMode.AXES_AND_CURSOR;
            case AXES_AND_CURSOR -> GridMode.OFF;
        };
        ShipyardSettings.setGridModeIndex(gridMode.ordinal());
        gridRippleStartMs = System.currentTimeMillis();
        String label = switch (gridMode) {
            case OFF -> "网格：关闭";
            case ALL -> "网格：全部显示";
            case AXES_AND_CURSOR -> "网格：XZ轴常亮 + 鼠标单格";
        };
        showToast(label);
    }

    private static int cursorGridRadius = 10;

    public static int gridRadius() {
        return gridRadius;
    }

    public static void setGridRadius(int radius) {
        gridRadius = Mth.clamp(radius, 12, 64);
        ShipyardSettings.setGridRadius(gridRadius);
    }

    public static int cursorGridRadius() {
        return cursorGridRadius;
    }

    public static void setCursorGridRadius(int radius) {
        cursorGridRadius = Mth.clamp(radius, 4, 24);
        ShipyardSettings.setCursorGridRadius(cursorGridRadius);
    }

    public static int gridIntensity() {
        return gridIntensity;
    }

    public static void setGridIntensity(int intensity) {
        gridIntensity = Mth.clamp(intensity, 0, 2);
        ShipyardSettings.setGridIntensity(gridIntensity);
    }

    public static ToolMode toolMode() {
        return toolMode;
    }

    public static void setToolMode(ToolMode mode) {
        toolMode = mode == null ? ToolMode.SINGLE : mode;
        wireAnchor = null;
        pasteNudgeOffset = BlockPos.ZERO;
        floodPreviewEnabled = false;
        floodPreviewCells = java.util.List.of();
        hoveredLogEntry = null;
        cancelDrag();
    }

    public static int rotationSteps() {
        return toolMode == ToolMode.PASTE ? pasteRotation : rotationSteps;
    }

    public static void rotatePlacement(boolean clockwise) {
        int delta = clockwise ? 1 : -1;
        if (toolMode == ToolMode.PASTE) {
            pasteRotation = Math.floorMod(pasteRotation + delta, 4);
        } else if (verticalFacing != 0) {
            // 从上下朝向按 R 立即切回水平四向
            verticalFacing = 0;
        } else {
            rotationSteps = Math.floorMod(rotationSteps + delta, 4);
        }
    }

    /** 按 T 快速切到朝上/朝下交替；再按 R 回到水平四向。 */
    public static void toggleVerticalFacing() {
        verticalFacing = verticalFacing == 1 ? 2 : 1;
    }

    public static int verticalFacing() {
        return verticalFacing;
    }

    public static Direction placementDirection() {
        if (toolMode != ToolMode.PASTE) {
            if (verticalFacing == 1) {
                return Direction.UP;
            }
            if (verticalFacing == 2) {
                return Direction.DOWN;
            }
        }
        return switch (Math.floorMod(rotationSteps(), 4)) {
            case 1 -> Direction.EAST;
            case 2 -> Direction.SOUTH;
            case 3 -> Direction.WEST;
            default -> Direction.NORTH;
        };
    }

    public static BlockState applyPlacementRotation(BlockState base) {
        BlockState rotated = ShipyardShapes.rotateState(base, rotationSteps);
        if (rotated == null) {
            return null;
        }
        if (verticalFacing == 0 && rotationSteps == 0
                && hitDirection != null && hitDirection.getAxis().isHorizontal()
                && com.opamb.barotrauma.registry.ModShipBlocks.isEquipment(rotated)) {
            if (rotated.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                return rotated.setValue(BlockStateProperties.HORIZONTAL_FACING, hitDirection);
            }
            if (rotated.hasProperty(BlockStateProperties.FACING)) {
                return rotated.setValue(BlockStateProperties.FACING, hitDirection);
            }
        }
        if (verticalFacing == 0) {
            return rotated;
        }
        Direction vDir = verticalFacing == 1 ? Direction.UP : Direction.DOWN;
        if (rotated.hasProperty(BlockStateProperties.FACING)) {
            return rotated.setValue(BlockStateProperties.FACING, vDir);
        }
        if (rotated.hasProperty(BlockStateProperties.AXIS)) {
            return rotated.setValue(BlockStateProperties.AXIS, Direction.Axis.Y);
        }
        if (rotated.hasProperty(BlockStateProperties.HALF)) {
            return rotated.setValue(BlockStateProperties.HALF,
                    verticalFacing == 1
                            ? net.minecraft.world.level.block.state.properties.Half.BOTTOM
                            : net.minecraft.world.level.block.state.properties.Half.TOP);
        }
        return rotated;
    }

    public static String rotationLabel() {
        if (toolMode != ToolMode.PASTE) {
            if (verticalFacing == 1) {
                return "上";
            }
            if (verticalFacing == 2) {
                return "下";
            }
        }
        return switch (Math.floorMod(rotationSteps(), 4)) {
            case 1 -> "东";
            case 2 -> "南";
            case 3 -> "西";
            default -> "北";
        };
    }

    public static boolean showDiagnostics() {
        return showDiagnostics;
    }

    public static void toggleDiagnostics() {
        showDiagnostics = !showDiagnostics;
        ShipyardSettings.setShowDiagnostics(showDiagnostics);
    }

    public static boolean showRuler() {
        return showRuler;
    }

    public static void toggleRuler() {
        showRuler = !showRuler;
        ShipyardSettings.setShowRuler(showRuler);
    }

    public static BlockState replaceFilter() {
        return replaceFilter;
    }

    public static void setReplaceFilter(BlockState filter) {
        replaceFilter = filter;
    }

    public static boolean focusNextIssue() {
        BlockPos issue = nextIssuePos();
        if (issue == null) {
            return false;
        }
        setFocus(issue);
        return true;
    }

    /** 第一人称下瞬移到下一个诊断问题（漏水/悬空/缺失设备）附近，便于直接修补。 */
    public static boolean teleportToNextIssue() {
        BlockPos issue = nextIssuePos();
        if (issue == null || !inShipyard()) {
            showToast("当前没有可定位的坐标问题");
            return false;
        }
        BlockPos stand = issue.offset(0, 1, 2);
        ModNetwork.sendToServer(new com.opamb.barotrauma.network.ShipyardTeleportPacket(
                stand, 180.0F, 15.0F));
        showToast("已定位至问题点 (" + issue.getX() + "," + issue.getY() + "," + issue.getZ() + ")");
        return true;
    }

    private static BlockPos nextIssuePos() {
        if (status == null) {
            return null;
        }
        java.util.List<BlockPos> targets = new java.util.ArrayList<>();
        targets.addAll(status.disconnectedPos());
        targets.addAll(status.leakPos());
        for (var req : status.requirements()) {
            if (req.target() != null && req.state() != com.opamb.barotrauma.world.shipyard.ShipyardValidator.State.OK) {
                targets.add(req.target());
            }
        }
        if (targets.isEmpty()) {
            return null;
        }
        diagnosticCursor = Math.floorMod(diagnosticCursor, targets.size());
        BlockPos chosen = targets.get(diagnosticCursor);
        diagnosticCursor = (diagnosticCursor + 1) % targets.size();
        return chosen;
    }

    public static void flipClipboard(boolean flipX) {
        if (clipboard.isEmpty()) {
            return;
        }
        byte axis = flipX ? ShipyardShapes.MIRROR_X : ShipyardShapes.MIRROR_Z;
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        java.util.List<ClipboardBlock> flipped = new java.util.ArrayList<>(clipboard.size());
        for (ClipboardBlock entry : clipboard) {
            BlockPos r = entry.rel();
            BlockPos fPos = flipX
                    ? new BlockPos(-r.getX(), r.getY(), r.getZ())
                    : new BlockPos(r.getX(), r.getY(), -r.getZ());
            BlockState fState = ShipyardShapes.mirrorState(entry.state(), axis);
            minX = Math.min(minX, fPos.getX());
            minZ = Math.min(minZ, fPos.getZ());
            flipped.add(new ClipboardBlock(fPos, fState, entry.beTag()));
        }
        java.util.List<ClipboardBlock> normalized = new java.util.ArrayList<>(flipped.size());
        for (ClipboardBlock entry : flipped) {
            normalized.add(new ClipboardBlock(
                    new BlockPos(entry.rel().getX() - minX, entry.rel().getY(),
                            entry.rel().getZ() - minZ),
                    entry.state(), entry.beTag()));
        }
        clipboard = java.util.List.copyOf(normalized);
        pasteRotation = 0;
    }

    public static void clearClipboard() {
        clipboard = java.util.List.of();
        pasteRotation = 0;
        if (toolMode == ToolMode.PASTE) {
            toolMode = ToolMode.SINGLE;
        }
    }

    public static boolean hasClipboard() {
        return !clipboard.isEmpty();
    }

    public static int clipboardSize() {
        return clipboard.size();
    }

    public static boolean captureClipboard(BlockPos a, BlockPos b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || a == null || b == null) {
            return false;
        }
        int minX = Math.min(a.getX(), b.getX());
        int minY = Math.min(a.getY(), b.getY());
        int minZ = Math.min(a.getZ(), b.getZ());
        int maxX = Math.max(a.getX(), b.getX());
        int maxY = Math.max(a.getY(), b.getY());
        int maxZ = Math.max(a.getZ(), b.getZ());
        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume <= 0 || volume > ShipyardShapes.MAX_COPY_VOLUME) {
            return false;
        }
        java.util.List<ClipboardBlock> captured = new java.util.ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            BlockState blockState = mc.level.getBlockState(pos);
            if (blockState.isAir()
                    || (!com.opamb.barotrauma.registry.ModShipBlocks.isShipBlock(blockState)
                    && !com.opamb.barotrauma.registry.ModShipBlocks.isEquipment(blockState))) {
                continue;
            }
            if (!isMasterOrSinglePart(blockState)) {
                continue;
            }
            if (captured.size() >= ShipyardShapes.MAX_VOLUME) {
                showAlertToast("选区内非空船体方块超过 " + ShipyardShapes.MAX_VOLUME + " 块，请缩小复制范围", true);
                return false;
            }
            net.minecraft.world.level.block.entity.BlockEntity be = mc.level.getBlockEntity(pos);
            net.minecraft.nbt.CompoundTag beTag = be == null ? null : be.saveWithoutMetadata();
            captured.add(new ClipboardBlock(
                    new BlockPos(pos.getX() - minX, pos.getY() - minY, pos.getZ() - minZ),
                    blockState, beTag));
        }
        if (captured.isEmpty()) {
            return false;
        }
        clipboard = java.util.List.copyOf(captured);
        pasteRotation = 0;
        toolMode = ToolMode.PASTE;
        return true;
    }

    public static void loadClipboardEntries(java.util.List<ClipboardBlock> entries) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        clipboard = java.util.List.copyOf(entries);
        pasteRotation = 0;
        toolMode = ToolMode.PASTE;
    }

    private static boolean isMasterOrSinglePart(BlockState state) {
        for (var prop : state.getProperties()) {
            if ("part".equals(prop.getName())) {
                return java.util.Objects.equals(state.getValue(prop),
                        state.getBlock().defaultBlockState().getValue(prop));
            }
        }
        return true;
    }

    public static java.util.List<ClipboardBlock> rotatedClipboard() {
        if (clipboard.isEmpty()) {
            return java.util.List.of();
        }
        if (cachedRotatedSource == clipboard && cachedRotatedTurns == pasteRotation) {
            return cachedRotatedClip;
        }
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        java.util.List<ClipboardBlock> rotated = new java.util.ArrayList<>(clipboard.size());
        for (ClipboardBlock entry : clipboard) {
            BlockPos rPos = ShipyardShapes.rotateOffset(entry.rel(), pasteRotation);
            BlockState rState = ShipyardShapes.rotateState(entry.state(), pasteRotation);
            minX = Math.min(minX, rPos.getX());
            minZ = Math.min(minZ, rPos.getZ());
            rotated.add(new ClipboardBlock(rPos, rState, entry.beTag()));
        }
        java.util.List<ClipboardBlock> normalized = new java.util.ArrayList<>(rotated.size());
        for (ClipboardBlock entry : rotated) {
            normalized.add(new ClipboardBlock(
                    new BlockPos(entry.rel().getX() - minX, entry.rel().getY(),
                            entry.rel().getZ() - minZ),
                    entry.state(), entry.beTag()));
        }
        cachedRotatedSource = clipboard;
        cachedRotatedTurns = pasteRotation;
        cachedRotatedClip = java.util.List.copyOf(normalized);
        return cachedRotatedClip;
    }

    public static void syncRotationFromBlock(BlockState picked) {
        if (picked == null) {
            return;
        }
        BlockState base = picked.getBlock().defaultBlockState();
        if (picked.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            verticalFacing = 0;
            Direction want = picked.getValue(BlockStateProperties.HORIZONTAL_FACING);
            for (int turns = 0; turns < 4; turns++) {
                if (ShipyardShapes.rotateState(base, turns)
                        .getValue(BlockStateProperties.HORIZONTAL_FACING) == want) {
                    rotationSteps = turns;
                    return;
                }
            }
        } else if (picked.hasProperty(BlockStateProperties.FACING)) {
            Direction want = picked.getValue(BlockStateProperties.FACING);
            if (want == Direction.UP) {
                verticalFacing = 1;
                return;
            }
            if (want == Direction.DOWN) {
                verticalFacing = 2;
                return;
            }
            verticalFacing = 0;
            for (int turns = 0; turns < 4; turns++) {
                if (ShipyardShapes.rotateState(base, turns)
                        .getValue(BlockStateProperties.FACING) == want) {
                    rotationSteps = turns;
                    return;
                }
            }
        }
    }

    public static byte mirrorAxis() {
        return mirrorAxis;
    }

    public static void cycleMirror() {
        mirrorAxis = switch (mirrorAxis) {
            case ShipyardShapes.MIRROR_NONE -> ShipyardShapes.MIRROR_X;
            case ShipyardShapes.MIRROR_X -> ShipyardShapes.MIRROR_Z;
            default -> ShipyardShapes.MIRROR_NONE;
        };
    }

    public static void setMirrorAxis(byte axis) {
        if (axis == ShipyardShapes.MIRROR_X || axis == ShipyardShapes.MIRROR_Z) {
            mirrorAxis = axis;
        } else {
            mirrorAxis = ShipyardShapes.MIRROR_NONE;
        }
    }

    public static void resetRotation() {
        if (toolMode == ToolMode.PASTE) {
            pasteRotation = 0;
        } else {
            rotationSteps = 0;
        }
    }

    public static int mirrorCenterMode() {
        return mirrorCenterMode;
    }

    public static void setMirrorCenterMode(int mode) {
        mirrorCenterMode = Math.floorMod(mode, 3);
    }

    public static String mirrorCenterLabel() {
        return switch (mirrorCenterMode) {
            case 1 -> "潜艇中";
            case 2 -> "自定义";
            default -> "原点";
        };
    }

    public static void pickMirrorCenterFromTarget() {
        BlockPos p = target != null ? target : (targetFace != null ? targetFace : lastValidTarget);
        if (p == null) {
            showToast("请指向方块以吸取镜像中心");
            return;
        }
        customMirrorX = p.getX();
        customMirrorZ = p.getZ();
        mirrorCenterMode = 2;
        showToast("镜像中心已设至 (" + customMirrorX + ", " + customMirrorZ + ")");
    }

    public static int mirrorCoord() {
        if (state == null) {
            return 0;
        }
        if (mirrorAxis == ShipyardShapes.MIRROR_X) {
            if (mirrorCenterMode == 1 && status != null && status.minPos() != null && status.maxPos() != null) {
                return Math.floorDiv(status.minPos().getX() + status.maxPos().getX(), 2);
            }
            if (mirrorCenterMode == 2) {
                return customMirrorX;
            }
            return state.originX();
        }
        if (mirrorAxis == ShipyardShapes.MIRROR_Z) {
            if (mirrorCenterMode == 1 && status != null && status.minPos() != null && status.maxPos() != null) {
                return Math.floorDiv(status.minPos().getZ() + status.maxPos().getZ(), 2);
            }
            if (mirrorCenterMode == 2) {
                return customMirrorZ;
            }
            return state.originZ();
        }
        return 0;
    }

    /** 判断世界坐标是否落在当前客户端已知的地块可编辑范围内。 */
    public static boolean insidePlot(BlockPos pos) {
        if (state == null || pos == null) {
            return true;
        }
        int r = com.opamb.barotrauma.world.shipyard.ShipyardServer.PLOT_RADIUS;
        return Math.abs(pos.getX() - state.originX()) <= r
                && Math.abs(pos.getZ() - state.originZ()) <= r
                && pos.getY() >= state.originY()
                && pos.getY() <= state.originY() + r;
    }

    public static int workPlaneOffset() {
        return workPlaneOffset;
    }

    public static int workPlaneY() {
        return (state != null ? state.originY() : 0) + workPlaneOffset;
    }

    public static void adjustWorkPlane(int delta) {
        if (sliceEnabled && sliceAxis != Direction.Axis.Y) {
            sliceAxisOffset = Mth.clamp(sliceAxisOffset + delta, -ModDimensions.SHIPYARD_PLOT_RADIUS,
                    ModDimensions.SHIPYARD_PLOT_RADIUS);
            refreshSliceChunks();
            return;
        }
        int next = Mth.clamp(workPlaneOffset + delta, 0, ModDimensions.SHIPYARD_PLOT_RADIUS);
        if (next != workPlaneOffset) {
            workPlaneOffset = next;
            if (sliceEnabled) {
                refreshSliceChunks();
            }
        }
    }

    public static Direction.Axis sliceAxis() {
        return sliceAxis;
    }

    public static void cycleSliceAxis() {
        sliceAxis = switch (sliceAxis) {
            case Y -> Direction.Axis.X;
            case X -> Direction.Axis.Z;
            default -> Direction.Axis.Y;
        };
        sliceAxisOffset = 0;
        if (sliceEnabled) {
            refreshSliceChunks();
        }
    }

    public static int sliceCoord() {
        if (sliceAxis == Direction.Axis.Y) {
            return workPlaneY();
        }
        int base = state == null ? 0 : (sliceAxis == Direction.Axis.X ? state.originX() : state.originZ());
        if (status != null && status.minPos() != null && status.maxPos() != null) {
            base = sliceAxis == Direction.Axis.X
                    ? (status.minPos().getX() + status.maxPos().getX()) / 2
                    : (status.minPos().getZ() + status.maxPos().getZ()) / 2;
        }
        return base + sliceAxisOffset;
    }

    public static boolean showCompartments() {
        return showCompartments;
    }

    public static void toggleCompartments() {
        showCompartments = !showCompartments;
        ShipyardSettings.setShowCompartments(showCompartments);
    }

    public static boolean showWiring() {
        return showWiring;
    }

    public static void toggleWiring() {
        showWiring = !showWiring;
        ShipyardSettings.setShowWiring(showWiring);
    }

    public static boolean sliceEnabled() {
        return sliceEnabled;
    }

    public static void toggleSlice() {
        sliceEnabled = !sliceEnabled;
        refreshSliceChunks();
    }

    public static boolean isSlicedOut(BlockPos pos) {
        if (!sliceEnabled || !editorActive() || pos == null) {
            return false;
        }
        return switch (sliceAxis) {
            case X -> pos.getX() > sliceCoord();
            case Z -> pos.getZ() > sliceCoord();
            default -> pos.getY() > workPlaneY();
        };
    }

    /** 临时脚手架沿单轴拖拽：顶/底面放置垂直向上延展，侧面放置沿面法向水平延展。 */
    public static void beginScaffoldDrag(BlockPos anchor, Direction faceDir) {
        if (anchor == null) {
            return;
        }
        scaffoldDragDir = (faceDir == null || faceDir.getAxis() == Direction.Axis.Y)
                ? Direction.UP : faceDir;
        beginDrag(anchor, ShipyardShapes.MODE_LINE);
    }

    public static Direction scaffoldDragDir() {
        return scaffoldDragDir;
    }

    /** 将屏幕鼠标射线投影到脚手架单轴直线 anchor + t*dir 上，返回沿轴延伸后的端点。 */
    public static void updateScaffoldDrag(int mouseX, int mouseY, int width, int height) {
        if (!dragActive || dragAnchor == null || scaffoldDragDir == null || !matricesReady) {
            return;
        }
        double ndcX = mouseX / (double) Math.max(1, width) * 2.0D - 1.0D;
        double ndcY = 1.0D - mouseY / (double) Math.max(1, height) * 2.0D;
        Matrix4f inverse = new Matrix4f(PROJECTION).mul(VIEW).invert();
        Vector4f near = inverse.transform(new Vector4f((float) ndcX, (float) ndcY, -1.0F, 1.0F));
        Vector4f far = inverse.transform(new Vector4f((float) ndcX, (float) ndcY, 1.0F, 1.0F));
        near.div(near.w);
        far.div(far.w);
        Vec3 r0 = new Vec3(near.x, near.y, near.z).add(lastCamera);
        Vec3 r1 = new Vec3(far.x, far.y, far.z).add(lastCamera);
        Vec3 d2 = r1.subtract(r0).normalize();

        Vec3 p0 = new Vec3(dragAnchor.getX() + 0.5D, dragAnchor.getY() + 0.5D, dragAnchor.getZ() + 0.5D);
        Vec3 d1 = new Vec3(scaffoldDragDir.getStepX(), scaffoldDragDir.getStepY(), scaffoldDragDir.getStepZ());
        Vec3 w0 = p0.subtract(r0);
        double b = d1.dot(d2);
        double denom = 1.0D - b * b;
        double t = 0.0D;
        if (Math.abs(denom) > 1.0E-5D) {
            double d = d1.dot(w0);
            double e = d2.dot(w0);
            t = (b * e - d) / denom;
        }
        int steps = Mth.clamp((int) Math.round(t), 0, 48);
        updateDrag(dragAnchor.relative(scaffoldDragDir, steps));
    }

    /** 一键清除当前地块内全部临时脚手架（可 Ctrl+Z 撤销）。 */
    public static void clearAllScaffolds() {
        if (state == null) {
            return;
        }
        BlockPos origin = new BlockPos(state.originX(), state.originY(), state.originZ());
        ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardFillPacket.replace(
                origin, origin, ShipyardShapes.MIRROR_NONE, 0,
                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                net.minecraft.world.level.block.Blocks.YELLOW_STAINED_GLASS.defaultBlockState()));
        showToast("正在一键清除临时脚手架…");
    }

    /** 一键将当前指向的用电器（或全艇未连线设备）连接到最近的配电箱。 */
    public static void autoWireNearestJunction() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || status == null || status.minPos() == null || status.maxPos() == null) {
            showToast("暂无可用船体数据");
            return;
        }
        // 以服务端权威下发的 wireLinks 判定已连线用电器（客户端 BE 的 powerBox 未同步恒为 null，直接判 null 会二次点击反向解绑）。
        java.util.Set<BlockPos> alreadyWired = new java.util.HashSet<>();
        for (var link : status.wireLinks()) {
            if (link.kind() == com.opamb.barotrauma.world.shipyard.ShipyardValidator.WIRE_POWER) {
                alreadyWired.add(link.from());
            }
        }
        java.util.List<BlockPos> junctions = new java.util.ArrayList<>();
        java.util.List<BlockPos> unpowered = new java.util.ArrayList<>();
        int scanned = 0;
        for (BlockPos p : BlockPos.betweenClosed(status.minPos(), status.maxPos())) {
            if (++scanned > 65_536) {
                break;
            }
            if (!mc.level.hasChunkAt(p)) {
                continue;
            }
            BlockState st = mc.level.getBlockState(p);
            if (st.is(com.opamb.barotrauma.registry.ModBlocks.JUNCTION_BOX.get())) {
                junctions.add(p.immutable());
            } else if (mc.level.getBlockEntity(p) instanceof com.opamb.barotrauma.ship.PowerConsumer
                    && !alreadyWired.contains(p)) {
                unpowered.add(p.immutable());
            }
        }
        if (junctions.isEmpty()) {
            showToast("船上还没有配电箱，请先放置配电箱");
            return;
        }
        if (unpowered.isEmpty()) {
            showToast("全部用电器均已连线");
            return;
        }
        int count = 0;
        for (BlockPos dev : unpowered) {
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (BlockPos jb : junctions) {
                double d = dev.distSqr(jb);
                if (d < bestDist) {
                    bestDist = d;
                    best = jb;
                }
            }
            if (best != null) {
                ModNetwork.sendToServer(new com.opamb.barotrauma.network.ShipyardWirePacket(dev, best, true));
                count++;
                if (count >= 16) {
                    break;
                }
            }
        }
        showToast("已一键连接 " + count + " 台未通电设备至最近配电箱");
    }

    public static void refreshSliceChunks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.levelRenderer == null || state == null) {
            return;
        }
        int cx = state.originX() >> 4;
        int cz = state.originZ() >> 4;
        int minCx = cx - 4;
        int maxCx = cx + 4;
        int minCz = cz - 4;
        int maxCz = cz + 4;
        int maxBlockY = state.originY() + 48;
        if (status != null && status.minPos() != null && status.maxPos() != null) {
            minCx = Math.min(minCx, status.minPos().getX() >> 4);
            maxCx = Math.max(maxCx, status.maxPos().getX() >> 4);
            minCz = Math.min(minCz, status.minPos().getZ() >> 4);
            maxCz = Math.max(maxCz, status.maxPos().getZ() >> 4);
            maxBlockY = Math.max(maxBlockY, status.maxPos().getY() + 8);
        }
        // 限制最大刷新半径（±10 区块、高度最多 +128），兼顾大型潜艇覆盖与切片流畅度。
        minCx = Math.max(cx - 10, minCx);
        maxCx = Math.min(cx + 10, maxCx);
        minCz = Math.max(cz - 10, minCz);
        maxCz = Math.min(cz + 10, maxCz);
        int minY = Math.max(mc.level.getMinSection(), (state.originY() - 8) >> 4);
        int maxY = Math.min(mc.level.getMaxSection() - 1,
                Math.min(state.originY() + 128, maxBlockY) >> 4);
        int curSecY = Mth.clamp(workPlaneY() >> 4, minY, maxY);
        if (sliceEnabled && sliceAxis == Direction.Axis.Y
                && lastSliceEnabled && lastSliceAxis == Direction.Axis.Y
                && lastSliceSectionY != Integer.MIN_VALUE) {
            int yLo = Math.max(minY, Math.min(lastSliceSectionY, curSecY));
            int yHi = Math.min(maxY, Math.max(lastSliceSectionY, curSecY));
            minY = yLo;
            maxY = yHi;
        }
        lastSliceEnabled = sliceEnabled;
        lastSliceAxis = sliceAxis;
        lastSliceSectionY = curSecY;
        for (int sx = minCx; sx <= maxCx; sx++) {
            for (int sz = minCz; sz <= maxCz; sz++) {
                for (int sy = minY; sy <= maxY; sy++) {
                    mc.levelRenderer.setSectionDirty(sx, sy, sz);
                }
            }
        }
    }

    private static boolean onboardingDismissed;

    public static boolean showOnboarding() {
        return !onboardingDismissed && state != null && !state.onboarded();
    }

    public static void dismissOnboarding() {
        onboardingDismissed = true;
        if (state != null && !state.onboarded()) {
            ModNetwork.sendToServer(com.opamb.barotrauma.network.ShipyardEditPacket.markOnboarded());
        }
    }

    public static void resetOnboarding() {
        onboardingDismissed = false;
    }

    public static void acceptRepairPreview(java.util.List<BlockPos> cells) {
        repairPreviewCells = cells == null ? java.util.List.of() : java.util.List.copyOf(cells);
        if (repairPreviewCells.isEmpty()) {
            showToast("暂无可预览的诊断修复格");
        } else {
            showToast("已预览 " + repairPreviewCells.size() + " 格修复路径，点击「确认修复」落地");
        }
    }

    public static java.util.List<BlockPos> repairPreviewCells() {
        return repairPreviewCells;
    }

    public static void clearRepairPreview() {
        repairPreviewCells = java.util.List.of();
    }

    public static BlockPos wireAnchor() {
        return wireAnchor;
    }

    public static void setWireAnchor(BlockPos pos) {
        wireAnchor = pos == null ? null : pos.immutable();
    }

    public static BlockPos pasteNudgeOffset() {
        return pasteNudgeOffset;
    }

    public static void nudgePaste(int dx, int dy, int dz) {
        pasteNudgeOffset = pasteNudgeOffset.offset(dx, dy, dz);
    }

    public static void resetPasteNudge() {
        pasteNudgeOffset = BlockPos.ZERO;
    }

    public static void beginDrag(BlockPos anchor, byte mode) {
        if (anchor == null) {
            return;
        }
        dragActive = true;
        dragAnchor = anchor.immutable();
        dragCurrent = anchor.immutable();
        dragMode = mode;
    }

    public static void updateDrag(BlockPos current) {
        if (dragActive && current != null) {
            dragCurrent = current.immutable();
        }
    }

    public static void cancelDrag() {
        dragActive = false;
        dragAnchor = null;
        dragCurrent = null;
    }

    public static boolean dragActive() {
        return dragActive && dragAnchor != null && dragCurrent != null;
    }

    public static BlockPos dragAnchor() {
        return dragAnchor;
    }

    public static BlockPos dragCurrent() {
        return dragCurrent;
    }

    public static byte dragMode() {
        return dragMode;
    }

    public static void orbit(double dx, double dy) {
        if (viewMode == ViewMode.FRONT) {
            yaw = 0.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.BACK) {
            yaw = 180.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.SIDE) {
            yaw = 90.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.LEFT) {
            yaw = -90.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.TOP) {
            yaw = 0.0F;
            pitch = 85.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.BOTTOM) {
            yaw = 0.0F;
            pitch = -85.0F;
            viewMode = ViewMode.PERSPECTIVE;
        }
        yaw = (float) (yaw - dx * 0.45D);
        pitch = (float) Mth.clamp(pitch + dy * 0.35D, -88.0D, 88.0D);
        perspectiveYaw = yaw;
        perspectivePitch = pitch;
    }

    /**
     * 右下角方向 gizmo 的拖拽：极高灵敏度（贴合小轴球半径 1:1 拨动感），始终直接驱动真实视口相机。
     *
     * <p>正交视图下先以当前正交方向为起点切到透视，再继续轨道旋转，
     * 这样拖起来不会突然跳到上一次透视角度。</p>
     */
    public static void orbitFromGizmo(double dx, double dy) {
        if (viewMode == ViewMode.FRONT) {
            yaw = 0.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.BACK) {
            yaw = 180.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.SIDE) {
            yaw = 90.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.LEFT) {
            yaw = -90.0F;
            pitch = 0.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.TOP) {
            yaw = 0.0F;
            pitch = 85.0F;
            viewMode = ViewMode.PERSPECTIVE;
        } else if (viewMode == ViewMode.BOTTOM) {
            yaw = 0.0F;
            pitch = -85.0F;
            viewMode = ViewMode.PERSPECTIVE;
        }
        yaw = (float) (yaw - dx * 2.4D);
        pitch = (float) Mth.clamp(pitch + dy * 2.1D, -88.0D, 88.0D);
        perspectiveYaw = yaw;
        perspectivePitch = pitch;
    }

    /** 单击 gizmo 轴：吸附到对应正交视图；重复点击同一轴则在正反视图间切换。 */
    public static void snapToAxis(int axis) {
        if (axis == 0) {
            setViewMode(viewMode == ViewMode.SIDE ? ViewMode.LEFT : ViewMode.SIDE);
        } else if (axis == 1) {
            setViewMode(viewMode == ViewMode.TOP ? ViewMode.BOTTOM : ViewMode.TOP);
        } else if (axis == 2) {
            setViewMode(viewMode == ViewMode.FRONT ? ViewMode.BACK : ViewMode.FRONT);
        }
    }

    /**
     * 世界轴在屏幕上的方向（单位：像素方向，未归一化）。
     *
     * @return {dx, dy, 投影长度, 相机空间深度}；投影长度接近 0 表示轴正对镜头。
     */
    public static double[] projectAxis(double x, double y, double z) {
        double vx;
        double vy;
        double vz;
        if (matricesReady) {
            org.joml.Vector3f dir = VIEW.transformDirection(
                    new org.joml.Vector3f((float) x, (float) y, (float) z));
            vx = dir.x;
            vy = dir.y;
            vz = dir.z;
        } else {
            double ry = Math.toRadians(yaw);
            double rp = Math.toRadians(pitch);
            Vec3 forward = new Vec3(-Math.sin(ry) * Math.cos(rp), -Math.sin(rp),
                    -Math.cos(ry) * Math.cos(rp));
            Vec3 right = new Vec3(-forward.z, 0.0D, forward.x).normalize();
            Vec3 up = new Vec3(-Math.sin(ry) * Math.sin(rp), Math.cos(rp),
                    -Math.cos(ry) * Math.sin(rp)).normalize();
            vx = x * right.x + y * right.y + z * right.z;
            vy = x * up.x + y * up.y + z * up.z;
            vz = -(x * forward.x + y * forward.y + z * forward.z);
        }
        return new double[]{vx, -vy, Math.hypot(vx, vy), vz};
    }

    public static void zoom(double delta) {
        distance = Mth.clamp(distance * (delta > 0 ? 0.88D : 1.14D), 1.5D, 200.0D);
    }

    /** WASD/空格/Shift 的连续移动；正交视图按屏幕方向，透视按当前水平视角。 */
    public static void moveFocus(double rightAmount, double forwardAmount, double upAmount) {
        Vec3 forward;
        Vec3 right;
        switch (viewMode) {
            case FRONT -> {
                forward = new Vec3(0.0D, 0.0D, -1.0D);
                right = new Vec3(1.0D, 0.0D, 0.0D);
            }
            case BACK -> {
                forward = new Vec3(0.0D, 0.0D, 1.0D);
                right = new Vec3(-1.0D, 0.0D, 0.0D);
            }
            case SIDE -> {
                forward = new Vec3(-1.0D, 0.0D, 0.0D);
                right = new Vec3(0.0D, 0.0D, -1.0D);
            }
            case LEFT -> {
                forward = new Vec3(1.0D, 0.0D, 0.0D);
                right = new Vec3(0.0D, 0.0D, 1.0D);
            }
            case TOP -> {
                forward = new Vec3(0.0D, 0.0D, -1.0D);
                right = new Vec3(1.0D, 0.0D, 0.0D);
            }
            case BOTTOM -> {
                forward = new Vec3(0.0D, 0.0D, 1.0D);
                right = new Vec3(1.0D, 0.0D, 0.0D);
            }
            default -> {
                double ry = Math.toRadians(yaw);
                forward = new Vec3(-Math.sin(ry), 0.0D, -Math.cos(ry));
                right = new Vec3(-forward.z, 0.0D, forward.x);
            }
        }
        focus = focus.add(right.scale(rightAmount))
                .add(forward.scale(forwardAmount))
                .add(0.0D, upAmount, 0.0D);
    }

    /**
     * 建模软件风格 1:1 屏幕平移（抓手模式）：
     * 鼠标向右拖时场景随光标右移（焦点向左），鼠标向下拖时场景随光标下移（焦点向上）。
     */
    public static void pan(double dx, double dy) {
        Vec3 right;
        Vec3 up;
        if (matricesReady) {
            right = new Vec3(VIEW.m00(), VIEW.m10(), VIEW.m20());
            up = new Vec3(VIEW.m01(), VIEW.m11(), VIEW.m21());
            if (right.lengthSqr() > 1.0E-6D) {
                right = right.normalize();
            }
            if (up.lengthSqr() > 1.0E-6D) {
                up = up.normalize();
            }
        } else {
            switch (viewMode) {
                case FRONT -> {
                    right = new Vec3(1.0D, 0.0D, 0.0D);
                    up = new Vec3(0.0D, 1.0D, 0.0D);
                }
                case BACK -> {
                    right = new Vec3(-1.0D, 0.0D, 0.0D);
                    up = new Vec3(0.0D, 1.0D, 0.0D);
                }
                case SIDE -> {
                    right = new Vec3(0.0D, 0.0D, -1.0D);
                    up = new Vec3(0.0D, 1.0D, 0.0D);
                }
                case LEFT -> {
                    right = new Vec3(0.0D, 0.0D, 1.0D);
                    up = new Vec3(0.0D, 1.0D, 0.0D);
                }
                case TOP -> {
                    right = new Vec3(1.0D, 0.0D, 0.0D);
                    up = new Vec3(0.0D, 0.0D, -1.0D);
                }
                case BOTTOM -> {
                    right = new Vec3(1.0D, 0.0D, 0.0D);
                    up = new Vec3(0.0D, 0.0D, 1.0D);
                }
                default -> {
                    double ry = Math.toRadians(yaw);
                    Vec3 forward = new Vec3(-Math.sin(ry), 0.0D, -Math.cos(ry));
                    right = new Vec3(-forward.z, 0.0D, forward.x).normalize();
                    double rp = Math.toRadians(pitch);
                    up = new Vec3(-Math.sin(ry) * Math.sin(rp), Math.cos(rp),
                            -Math.cos(ry) * Math.sin(rp)).normalize();
                }
            }
        }
        Minecraft mc = Minecraft.getInstance();
        int screenH = mc.getWindow() != null ? Math.max(1, mc.getWindow().getGuiScaledHeight()) : 360;
        double unitsPerPixel = (2.0D * orthoHalfHeight()) / screenH;
        focus = focus.add(right.scale(-dx * unitsPerPixel)).add(up.scale(dy * unitsPerPixel));
    }

    public static void setFocus(BlockPos pos) {
        if (pos != null) {
            focus = new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
        }
    }

    /** 相机实际位置：透视轨道球面，或六向正交视图的轴向相机。 */
    public static Vec3 cameraPosition() {
        return switch (viewMode) {
            case FRONT -> focus.add(0.0D, 0.0D, distance);
            case BACK -> focus.add(0.0D, 0.0D, -distance);
            case SIDE -> focus.add(distance, 0.0D, 0.0D);
            case LEFT -> focus.add(-distance, 0.0D, 0.0D);
            case TOP -> focus.add(0.0D, distance, 0.001D);
            case BOTTOM -> focus.add(0.0D, -distance, 0.001D);
            case PERSPECTIVE -> {
                double ry = Math.toRadians(yaw);
                double rp = Math.toRadians(pitch);
                yield focus.add(Math.sin(ry) * Math.cos(rp) * distance,
                        Math.sin(rp) * distance,
                        Math.cos(ry) * Math.cos(rp) * distance);
            }
        };
    }

    /** 相机看向 focus 的 yaw/pitch。 */
    public static float cameraYaw() {
        return switch (viewMode) {
            case FRONT -> 180.0F;
            case BACK, TOP, BOTTOM -> 0.0F;
            case SIDE -> 90.0F;
            case LEFT -> -90.0F;
            case PERSPECTIVE -> {
                Vec3 eye = cameraPosition();
                double dx = focus.x - eye.x;
                double dz = focus.z - eye.z;
                yield (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
            }
        };
    }

    public static float cameraPitch() {
        return switch (viewMode) {
            case TOP -> 90.0F;
            case BOTTOM -> -90.0F;
            case FRONT, BACK, SIDE, LEFT -> 0.0F;
            case PERSPECTIVE -> {
                Vec3 eye = cameraPosition();
                double dx = focus.x - eye.x;
                double dy = focus.y - eye.y;
                double dz = focus.z - eye.z;
                yield (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
            }
        };
    }

    /** 从世界渲染阶段抓取本帧的 view/projection，用于正交和透视统一的鼠标拾取。 */
    public static void setCameraMatrices(Matrix4f view, Matrix4f projection, Vec3 camera) {
        VIEW.set(view);
        PROJECTION.set(projection);
        lastCamera = camera;
        matricesReady = true;
    }

    public static boolean matricesReady() {
        return matricesReady;
    }

    public static int lastMouseX() {
        return lastMouseX;
    }

    public static int lastMouseY() {
        return lastMouseY;
    }

    /** 屏幕鼠标 → 世界射线 → 目标方块（或当前施工网格平面的回退交点）。 */
    public static void updateTarget(int mouseX, int mouseY, int width, int height) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            clearTarget();
            return;
        }
        double ndcX = mouseX / (double) Math.max(1, width) * 2.0D - 1.0D;
        double ndcY = 1.0D - mouseY / (double) Math.max(1, height) * 2.0D;
        Vec3 eye;
        Vec3 dir;
        if (matricesReady) {
            Matrix4f inverse = new Matrix4f(PROJECTION).mul(VIEW).invert();
            Vector4f near = inverse.transform(new Vector4f((float) ndcX, (float) ndcY, -1.0F, 1.0F));
            Vector4f far = inverse.transform(new Vector4f((float) ndcX, (float) ndcY, 1.0F, 1.0F));
            near.div(near.w);
            far.div(far.w);
            eye = new Vec3(near.x, near.y, near.z).add(lastCamera);
            Vec3 end = new Vec3(far.x, far.y, far.z).add(lastCamera);
            dir = end.subtract(eye).normalize();
        } else {
            // 首帧/矩阵尚未捕获时的保守回退。
            eye = cameraPosition();
            Vec3 forward = Vec3.directionFromRotation(cameraPitch(), cameraYaw());
            Vec3 right = forward.cross(new Vec3(0.0D, 1.0D, 0.0D));
            if (right.lengthSqr() < 1.0E-6D) {
                right = new Vec3(1.0D, 0.0D, 0.0D);
            }
            right = right.normalize();
            Vec3 up = right.cross(forward).normalize();
            double tan = Math.tan(Math.toRadians(mc.options.fov().get() * 0.5D));
            double aspect = width / (double) Math.max(1, height);
            dir = forward.add(right.scale(ndcX * tan * aspect))
                    .add(up.scale(ndcY * tan)).normalize();
        }
        Vec3 reachEnd = eye.add(dir.scale(512.0D));
        BlockHitResult hit = sliceEnabled
                ? clipSkippingSliced(mc.level, eye, reachEnd)
                : mc.level.clip(new ClipContext(eye, reachEnd,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            target = hit.getBlockPos();
            lastValidTarget = target;
            hitFace = hit.getBlockPos();
            hitDirection = hit.getDirection();
            targetFace = hit.getBlockPos().relative(hit.getDirection());
            hitOnPlane = false;
            return;
        }
        BlockPos planePos = fallbackPlaneHit(eye, dir);
        if (planePos != null && insideClientPlot(planePos)) {
            target = null;
            hitFace = null;
            hitDirection = Direction.UP;
            targetFace = planePos;
            hitOnPlane = true;
        } else {
            clearTarget();
        }
    }

    private static BlockHitResult clipSkippingSliced(net.minecraft.world.level.Level level, Vec3 start, Vec3 end) {
        return net.minecraft.world.level.BlockGetter.traverseBlocks(start, end, null, (ignored, pos) -> {
            if (isSlicedOut(pos)) {
                return null;
            }
            BlockState blockState = level.getBlockState(pos);
            if (blockState.isAir()) {
                return null;
            }
            BlockHitResult hit = blockState.getShape(level, pos).clip(start, end, pos);
            return hit != null && hit.getType() == HitResult.Type.BLOCK ? hit : null;
        }, ignored -> BlockHitResult.miss(end, Direction.UP, BlockPos.containing(end)));
    }

    private static BlockPos fallbackPlaneHit(Vec3 eye, Vec3 dir) {
        if (viewMode == ViewMode.FRONT || viewMode == ViewMode.BACK) {
            return ShipyardShapes.intersectGridPlane(eye, dir, Direction.Axis.Z,
                    Math.floor(focus.z), 512.0D);
        }
        if (viewMode == ViewMode.SIDE || viewMode == ViewMode.LEFT) {
            return ShipyardShapes.intersectGridPlane(eye, dir, Direction.Axis.X,
                    Math.floor(focus.x), 512.0D);
        }
        return ShipyardShapes.intersectGridPlane(eye, dir, Direction.Axis.Y,
                workPlaneY(), 512.0D);
    }

    private static boolean insideClientPlot(BlockPos pos) {
        if (state == null) {
            return true;
        }
        int r = ModDimensions.SHIPYARD_PLOT_RADIUS;
        return Math.abs(pos.getX() - state.originX()) <= r
                && Math.abs(pos.getZ() - state.originZ()) <= r
                && pos.getY() >= state.originY()
                && pos.getY() <= state.originY() + r;
    }

    public static BlockState ghostState() {
        return ghostState;
    }

    public static void setGhostState(BlockState state) {
        ghostState = state;
    }

    public static void openEditor() {
        if (!inShipyard()) {
            return;
        }
        ModNetwork.sendToServer(new ShipyardRequestPacket());
        Minecraft mc = Minecraft.getInstance();
        if (!editorOpen) {
            cancelDrag();
            wireAnchor = null;
            // 从第一人称切回上帝视角时，把轨道焦点同步到玩家当前站立位置，避免跳回老坐标。
            if (mc.player != null && autoOpened) {
                focus = mc.player.position().add(0.0D, 1.4D, 0.0D);
            }
            hideGuiPrevious = mc.options.hideGui;
            mc.options.hideGui = true;
        }
        editorOpen = true;
        mc.setScreen(new ShipyardEditorScreen());
    }

    public static void closeEditor() {
        closeEditor(false);
    }

    /** @param teleportToFocus true 只在玩家明确按 Tab 切第一人称时使用；Esc 不应移动玩家。 */
    public static void closeEditor(boolean teleportToFocus) {
        if (sliceEnabled) {
            sliceEnabled = false;
            refreshSliceChunks();
        }
        wireAnchor = null;
        pasteNudgeOffset = BlockPos.ZERO;
        floodPreviewEnabled = false;
        floodPreviewCells = java.util.List.of();
        hoveredLogEntry = null;
        cancelDrag();
        pointerOverUi = false;
        if (teleportToFocus && inShipyard()) {
            BlockPos focusPos = BlockPos.containing(focus);
            ModNetwork.sendToServer(new com.opamb.barotrauma.network.ShipyardTeleportPacket(
                    focusPos, cameraYaw(), cameraPitch()));
            showToast("第一人称工程模式 · Tab 返回上帝视角");
        }
        editorOpen = false;
        ghostState = null;
        Minecraft mc = Minecraft.getInstance();
        mc.options.hideGui = hideGuiPrevious;
        mc.setScreen(null);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (inTest()) {
            if (editorOpen) {
                editorOpen = false;
                ghostState = null;
                wireAnchor = null;
                cancelDrag();
                pointerOverUi = false;
                mc.options.hideGui = hideGuiPrevious;
            }
            if (mc.screen instanceof ShipyardEditorScreen
                    || mc.screen instanceof ShipyardLibraryScreen) {
                mc.setScreen(null);
            }
            // 试航维度没有编辑器；Tab 直接请求返回船厂，避免只能手打命令。
            while (TOGGLE_EDITOR.consumeClick()) {
                if (!ShipyardTransitionOverlay.isActive()) {
                    ShipyardTransitionOverlay.start(false);
                    ModNetwork.sendToServer(new com.opamb.barotrauma.network.ShipyardTestPacket(false));
                }
            }
            return;
        }
        if (!inShipyard()) {
            state = null;
            status = null;
            autoOpened = false;
            ghostState = null;
            clearTarget();
            lastValidTarget = null;
            wireAnchor = null;
            repairPreviewCells = java.util.List.of();
            probeTitle = "";
            probeDetail = "";
            probeUntilMs = 0L;
            probeLeakPos = null;
            copiedConfigBlock = null;
            copiedConfigTag = null;
            copiedConfigLabel = "";
            ShipyardGhostRenderer.clearCache();
            ShipyardGridRenderer.reset();
            buildLog = java.util.List.of();
            cancelDrag();
            pointerOverUi = false;
            if (editorOpen) {
                editorOpen = false;
                mc.options.hideGui = hideGuiPrevious;
            }
            if (mc.screen instanceof ShipyardEditorScreen
                    || mc.screen instanceof ShipyardLibraryScreen) {
                mc.setScreen(null);
            }
            TOGGLE_EDITOR.consumeClick();
            return;
        }
        if (mc.screen != null) {
            // 编辑器被其它非编辑器子界面（死亡、容器等）替换后，轨道相机不应继续生效。
            if (editorOpen && !(mc.screen instanceof ShipyardEditorScreen)
                    && !(mc.screen instanceof ShipyardLibraryScreen)
                    && !(mc.screen instanceof ShipyardManualScreen)) {
                editorOpen = false;
                mc.options.hideGui = hideGuiPrevious;
            }
            TOGGLE_EDITOR.consumeClick();
            return;
        }
        if (ShipyardLaunchOverlay.isActive() || ShipyardTransitionOverlay.isActive()) {
            TOGGLE_EDITOR.consumeClick();
            return;
        }
        // 进入造船厂且加载/过场屏关闭后自动打开一次编辑器；退出后后续状态包不再触发自动打开。
        if (!autoOpened && state != null) {
            openEditor();
            if (mc.screen instanceof ShipyardEditorScreen) {
                autoOpened = true;
            }
            return;
        }
        while (TOGGLE_EDITOR.consumeClick()) {
            openEditor();
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        status = null;
        editorOpen = false;
        sliceEnabled = false;
        library = java.util.List.of();
        libraryTotalCount = 0;
        clipboard = java.util.List.of();
        cachedRotatedClip = java.util.List.of();
        cachedRotatedSource = null;
        cachedRotatedTurns = -1;
        repairPreviewCells = java.util.List.of();
        buildLog = java.util.List.of();
        ShipyardGhostRenderer.clearCache();
        ShipyardGridRenderer.reset();
    }
}
