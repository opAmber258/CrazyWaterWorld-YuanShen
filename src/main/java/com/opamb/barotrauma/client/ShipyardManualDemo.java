package com.opamb.barotrauma.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModShipBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.List;

/**
 * 造船厂说明书真 3D 游戏模型 + 真实 UI 控件 + 精确投影虚拟鼠标实时演练引擎：
 * 不仅用于「3D工具演练」全部 16 个工具，也为「30秒上手」「第一人称工程」提供真 3D 场景与真 UI 动画演示。
 */
public final class ShipyardManualDemo {

    public record DemoTool(
            String id,
            String name,
            String hotkey,
            int accent,
            String summary,
            String[] steps,
            String tip
    ) {
    }

    public static final List<DemoTool> TOOLS = List.of(
            new DemoTool("SINGLE", "单块放置", "V", 0xFFF08A2C,
                    "精准逐格摆设、Alt 连涂铺板与 Shift 快速拉框。",
                    new String[]{
                            "1. 右键点击准星高亮位置放单块；左键拆除；中键吸取材质。",
                            "2. 示例（铺设甲板）：按住 Alt + 右键横向拖动，自动连续涂抹铺出一整排装甲板。",
                            "3. 进阶：按住 Shift + 左键拖拽，可在单块模式下临时快速拉框填充。"
                    },
                    "提示：按 R 水平四向旋转朝向，按 T 切换上/下朝向。"),
            new DemoTool("BOX_FILL", "实心填充", "B", 0xFFF08A2C,
                    "两点拉出实心长方体，用来铺底板、封隔断墙最快。",
                    new String[]{
                            "1. 在起点位置按住右键不放，拖动指针到对角终点。",
                            "2. 示例（铺 7×1×5 船底）：选中潜艇装甲板，从一角拖至对角，松手立即填满。",
                            "3. 拖拽中点左键可随时取消当前选区。"
                    },
                    "提示：配合对称镜像（M）一次铺好左右两舷。"),
            new DemoTool("BOX_HOLLOW", "空心方壳", "N", 0xFFF08A2C,
                    "一键生成六面封死的空心舱室盒，内部留空可直接摆设备。",
                    new String[]{
                            "1. 右键按住起点，斜向拉出带长宽高的三维框体。",
                            "2. 示例（快速建压载舱）：用 5×4×4 拉出空心方壳，开一扇舱壁门放压载泵即可。",
                            "3. 封闭后系统会自动识别为干燥舱或压载舱。"
                    },
                    "提示：非常适合先搭模块化舱室再往里填设备。"),
            new DemoTool("ELLIPSOID", "椭球艇壳", "O", 0xFF4CD9A0,
                    "生成流线型耐压潜艇外壳，最适合打造真实潜渊症艇身。",
                    new String[]{
                            "1. 右键拖动拉出包络长方体，系统实时预览流线椭球壳。",
                            "2. 示例（主艇壳成型）：拉出 9×5×5 弧形壳体，流线主壳一步到位。",
                            "3. 成型后开 U 键切 Y 轴剖面，直接飞进艇内修隔墙。"
                    },
                    "提示：外扩范围越大，艇首艇尾弧度越圆润。"),
            new DemoTool("BOX_WALLS", "四壁舱壁", "", 0xFFF08A2C,
                    "只生成四面立墙、不封顶不封底，用于划分内部功能区。",
                    new String[]{
                            "1. 在已有甲板上方按住右键拖拽出范围。",
                            "2. 示例（隔出反应堆室）：快速围出四面舱壁而不会盖住现有地板与天花板。",
                            "3. 再用舱壁门（或带梯舱口）打通相邻舱室。"
                    },
                    "提示：不会覆盖上下两层原有甲板。"),
            new DemoTool("LINE", "三维直线", "L", 0xFFF08A2C,
                    "在三维空间任意两点间拉出连续直线或斜撑。",
                    new String[]{
                            "1. 右键点击起点并拖向任意高度的终点。",
                            "2. 示例（船首斜坡/龙骨）：从下层龙骨斜拉到上层甲板，自动逐格衔接。",
                            "3. 切换正交视图（2/3/4）拉斜线更准。"
                    },
                    "提示：可跨不同 Y 高度斜向连接。"),
            new DemoTool("REPLACE", "区域替换", "Y", 0xFF4CD9A0,
                    "只替换选区框内与起手源方块同类的材质，不误伤其他方块。",
                    new String[]{
                            "1. 先在底部方块库选好新材质（例如舷窗玻璃）。",
                            "2. 示例（批量开舷窗）：右键点住旧装甲板开始拖拽，只把框内同款装甲板换成舷窗。",
                            "3. 门、灯、设备等异类方块会原封不动保留。"
                    },
                    "提示：翻新潜艇外壳涂装或开窗的神器。"),
            new DemoTool("BOX_ERASE", "框选删除", "X", 0xFFE06A5A,
                    "左键拉框批量拆除选区内的全部船体方块与设备。",
                    new String[]{
                            "1. 切到框选删除后，按住左键拖出红色清除区。",
                            "2. 示例（拆废旧舱段）：框住多余船壳松手，一次性清空并计入撤销栈。",
                            "3. 删错了随时 Ctrl+Z 整批撤回。"
                    },
                    "提示：多方块设备会整台安全拆干净，不留残片。"),
            new DemoTool("COPY_SELECT", "框选复制", "C", 0xFF9585FF,
                    "把整间标准舱室或武器模组捕获进三维剪贴板。",
                    new String[]{
                            "1. 左键按住起点拖出紫色选区框住目标舱室。",
                            "2. 示例（复用标准反应堆舱）：框选松手后底部「剪贴板」自动载入。",
                            "3. 可在剪贴板卡片点击「存为预设」永久保存。"
                    },
                    "提示：会连同方块朝向与容器属性一起复制。"),
            new DemoTool("CUT_SELECT", "框选剪切", "^X", 0xFF9585FF,
                    "把已建好的舱室整体挪位：捕获进剪贴板并清空原区域。",
                    new String[]{
                            "1. 按 Ctrl+X 切入剪切模式，左键拖框选中要挪动的舱段。",
                            "2. 示例（后移反应堆室）：松手后原位置清空并自动进入粘贴预览。",
                            "3. 移到新位置点右键 + Enter 落地即完成整舱搬家。"
                    },
                    "提示：搬家过程中若按 Ctrl+Z 可恢复原位置。"),
            new DemoTool("PASTE", "三维粘贴", "^V", 0xFF9585FF,
                    "把剪贴板或舱室预设贴到船坞任意位置，支持旋转与微调。",
                    new String[]{
                            "1. 按 Ctrl+V 或点舱室预设进入粘贴预览，右键把虚影先放到目标处。",
                            "2. 示例（对齐接口）：按 R 顺转90°、方向键微调（Shift+上下调Y）。",
                            "3. 对齐无误后按 Enter 确认落地。"
                    },
                    "提示：粘贴设备会自动清掉旧接线，避免错连原船电箱。"),
            new DemoTool("WIRE", "设备连线", "J", 0xFF6FD3FF,
                    "绑定配电箱→用电器（金色电线）或炮台控制台→炮塔（青线）。",
                    new String[]{
                            "1. 切到连线模式，未通电设备会显示黄色待绑定边框。",
                            "2. 示例（接通电磁炮）：右键先点接线盒定起点，再右键点电磁炮/装弹器即连出金线。",
                            "3. 再次点击同一对设备即可解绑。"
                    },
                    "提示：金线绑定后，电流脉冲会沿导线从配电箱流向设备。"),
            new DemoTool("EYEDROPPER", "取色吸管", "0", 0xFF6FD3FF,
                    "直接吸取视口里已有方块的材质与摆放朝向。",
                    new String[]{
                            "1. 切到吸管后左键点击场景中任意方块（或在单块模式按中键单击）。",
                            "2. 示例（快速续建）：点一下已摆好的舱壁门，立刻同步同款门和朝向。",
                            "3. 吸取后自动切回单块建造模式，无需手动翻方块库。"
                    },
                    "提示：单块建造模式下「中键单击」就是快捷吸管。"),
            new DemoTool("SCAFFOLD", "临时脚手架", "", 0xFFFFD24C,
                    "带 5 格标尺的临时搭建脚手架，一键全清且绝不混入蓝图。",
                    new String[]{
                            "1. 指向地面按住右键向上拖出立柱，或指向侧面按住右键水平拉横梁（光标实时显格数）。",
                            "2. 示例（量船高/船长）：拉出10格，黄/白玻璃交替，第5/10格自动放橙色实心混凝土。",
                            "3. 建完点顶栏黄色「清脚手架」一键清空。"
                    },
                    "提示：保存蓝图时会自动过滤所有脚手架方块。"),
            new DemoTool("WAND_EXTRUDE", "延展法杖 (第一人称)", "Z", 0xFF55D98C,
                    "第一人称专属：对准方块表面右键，整片同类共面方块一键外扩。",
                    new String[]{
                            "1. Tab 进入第一人称后，长按 G 轮盘选「延展法杖」（或按 Z）。",
                            "2. 示例（加厚船壳）：准星对准一块 3×3 船壳侧面，看到绿色共面框后点右键外扩。",
                            "3. 按 Ctrl+滚轮 可调单次最大延展格数（4～64 格）。"
                    },
                    "提示：适合站在舱内快速拉长整条走廊或封甲板。"),
            new DemoTool("REPLACE_BRUSH", "替换刷 (第一人称)", "Y", 0xFF6FD3FF,
                    "第一人称专属：按 1×1～9×9 平面刷子批量替换同类墙面材质。",
                    new String[]{
                            "1. 长按 G 轮盘选「材质替换刷」，底部快捷栏选好目标方块。",
                            "2. 示例（舱壁改舷窗）：Ctrl+滚轮调成 3×3 刷子，右键一点整片同款船壳变舷窗。",
                            "3. 只替换点击平面内与中心同材质的方块。"
                    },
                    "提示：配合 9 格双套快捷栏（Alt 切换）装修飞快。")
    );

    private record CursorPlan(
            float ax, float ay, float az,
            float bx, float by, float bz,
            boolean leftBtn,
            boolean singleClick
    ) {
    }

    private ShipyardManualDemo() {
    }

    /* =====================================================================
     *  一、「3D工具演练」主视口（真 3D 模型 + 3D 线框 + 3D 导线 + 精确虚拟鼠标）
     * ===================================================================== */

    public static void renderViewport(GuiGraphics g, Font font, DemoTool tool,
                                      int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xCC0A1114);
        frame(g, x, y, w, h, 0xFF2E3E40);
        g.fill(x, y, x + w, y + 1, tool.accent);

        float t = (System.currentTimeMillis() % 3800L) / 3800.0F;
        Minecraft mc = Minecraft.getInstance();

        boolean isScaffold = "SCAFFOLD".equals(tool.id);
        float blockScale = isScaffold ? 7.6F : 9.4F;
        float centerX = x + w * 0.50F;
        float centerY = isScaffold ? (y + h * 0.72F) : (y + h * 0.56F);
        float yawDeg = -36.0F + Mth.sin(t * Mth.TWO_PI) * 4.0F;

        g.flush();
        RenderSystem.enableDepthTest();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(centerX, centerY, 150.0F);
        pose.scale(blockScale, -blockScale, blockScale);
        pose.mulPose(Axis.XP.rotationDegrees(27.0F));
        pose.mulPose(Axis.YP.rotationDegrees(yawDeg));

        Matrix4f projMatrix = new Matrix4f()
                .translate(centerX, centerY, 150.0F)
                .scale(blockScale, -blockScale, blockScale)
                .rotate(Axis.XP.rotationDegrees(27.0F))
                .rotate(Axis.YP.rotationDegrees(yawDeg));

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        renderSceneAndBoxForTool(mc, pose, buffers, tool.id, t);
        buffers.endBatch();
        pose.popPose();
        RenderSystem.disableDepthTest();

        g.drawString(font, "实时 3D 演练 · " + tool.name
                        + (tool.hotkey.isEmpty() ? "" : " [" + tool.hotkey + "]"),
                x + 8, y + 6, tool.accent, false);
        g.drawString(font, demoPhaseLabel(tool.id, t), x + 8, y + h - 13, 0xFFACB8B2, false);

        // 将虚拟鼠标推到 Z=+400 最顶层并关闭深度写入，确保 100% 浮在 Z=150 的 3D 方块上方
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 400.0F);
        renderProjectedCursor(g, font, tool.id, projMatrix, x, y, w, h, t);
        g.flush();
        g.pose().popPose();
    }

    /* =====================================================================
     *  二、「30秒上手」真实界面 + 真 3D 场景动态演示
     * ===================================================================== */

    /** 1. 真实编辑器微缩界面 + 中央真 3D 潜艇旋转 + 轮流高亮引导。 */
    public static void renderEditorOverviewDemo(GuiGraphics g, Font font, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xCC0D1316);
        frame(g, x, y, w, h, 0xFF4D5E5F);

        float cyc = (System.currentTimeMillis() % 4800L) / 4800.0F;
        int focusZone = (int) (cyc * 4.0F) % 4; // 0=工具条 1=3D视口 2=右校验 3=底方块库

        // 真实顶栏
        int ix = x + 6;
        int iy = y + 6;
        int iw = w - 12;
        g.fill(ix, iy, ix + iw, iy + 16, 0xE2151B1C);
        frame(g, ix, iy, iw, 16, 0xFF2B3838);
        g.fill(ix + 3, iy + 3, ix + 5, iy + 13, 0xFFF08A2C);
        g.drawString(font, "造船厂", ix + 8, iy + 4, 0xFFEAEFE9, false);
        g.drawString(font, "v2.1", ix + 8 + font.width("造船厂"), iy + 4, 0xFF6FD3FF, false);
        g.fill(ix + iw - 42, iy + 2, ix + iw - 2, iy + 14, 0xFFF08A2C);
        ShipyardIcons.drawPlay(g, ix + iw - 40, iy + 4, 0xFF111314);
        g.drawString(font, "试航", ix + iw - 28, iy + 4, 0xFF111314, false);

        // 真实左侧工具图标条
        int midY = iy + 19;
        int midH = h - 31;
        int railW = 24;
        g.fill(ix, midY, ix + railW, midY + midH, 0xE2151B1C);
        frame(g, ix, midY, railW, midH, focusZone == 0 ? 0xFF6FD3FF : 0xFF2B3838);
        ShipyardClient.ToolMode[] sampleTools = {
                ShipyardClient.ToolMode.SINGLE,
                ShipyardClient.ToolMode.BOX_HOLLOW,
                ShipyardClient.ToolMode.ELLIPSOID,
                ShipyardClient.ToolMode.WIRE,
                ShipyardClient.ToolMode.SCAFFOLD
        };
        for (int i = 0; i < sampleTools.length; i++) {
            int ty = midY + 4 + i * 16;
            boolean sel = i == (focusZone == 0 ? 2 : 0);
            g.fill(ix + 3, ty, ix + railW - 3, ty + 14, sel ? 0x40F08A2C : 0xE01C2324);
            ShipyardIcons.drawTool(g, sampleTools[i], ix + 6, ty + 2,
                    sel ? 0xFFF08A2C : 0xFFEAEFE9, 0xFFACB8B2);
        }

        // 真实右侧属性与校验栏
        int rightW = 128;
        int rightX = ix + iw - rightW;
        g.fill(rightX, midY, rightX + rightW, midY + midH, 0xE2151B1C);
        frame(g, rightX, midY, rightW, midH, focusZone == 2 ? 0xFFFFD24C : 0xFF2B3838);
        g.drawString(font, "11项适航校验", rightX + 6, midY + 5, 0xFFFFD24C, false);
        g.drawString(font, "✓ 核心 / 反应堆 / 引擎", rightX + 6, midY + 19, 0xFF55D98C, false);
        g.drawString(font, "✓ 水密 / 压载 / 供氧", rightX + 6, midY + 31, 0xFF55D98C, false);
        g.drawString(font, "✗ 缺排水泵 (点击跟踪)", rightX + 6, midY + 43, 0xFFE06A5A, false);
        g.drawString(font, "M 镜像 · R/T 六向旋转", rightX + 6, midY + 60, 0xFFACB8B2, false);

        // 中央：真 3D 迷你潜艇模型 + 底部真实方块图标条
        int cenX = ix + railW + 4;
        int cenW = rightX - cenX - 4;
        int dockH = 30;
        int viewH = midH - dockH - 3;
        g.fill(cenX, midY, cenX + cenW, midY + viewH, 0xCC0A1114);
        frame(g, cenX, midY, cenW, viewH, focusZone == 1 ? 0xFF6FD3FF : 0xFF2B3838);

        // 真 3D 迷你潜艇
        Minecraft mc = Minecraft.getInstance();
        g.flush();
        RenderSystem.enableDepthTest();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(cenX + cenW * 0.5F, midY + viewH * 0.62F, 130.0F);
        pose.scale(6.8F, -6.8F, 6.8F);
        pose.mulPose(Axis.XP.rotationDegrees(25.0F));
        pose.mulPose(Axis.YP.rotationDegrees(-35.0F + cyc * 360.0F));
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState glass = ModShipBlocks.HULL_GLASS.get().defaultBlockState();
        for (int bx = -2; bx <= 2; bx++) {
            for (int bz = -1; bz <= 1; bz++) {
                drawBlock(mc, pose, buffers, hull, bx, 0, bz);
                if (Math.abs(bx) <= 1) {
                    drawBlock(mc, pose, buffers, Math.abs(bz) == 1 ? glass : hull, bx, 1, bz);
                }
            }
        }
        buffers.endBatch();
        pose.popPose();
        RenderSystem.disableDepthTest();

        // 底部真实方块图标条（使用真实 renderItem）
        int dockY = midY + viewH + 3;
        g.fill(cenX, dockY, cenX + cenW, dockY + dockH, 0xE2151B1C);
        frame(g, cenX, dockY, cenW, dockH, focusZone == 3 ? 0xFF55D98C : 0xFF2B3838);
        ItemStack[] sampleItems = {
                new ItemStack(ModBlocks.SUBMARINE_PLATING.get()),
                new ItemStack(ModShipBlocks.HULL_GLASS.get()),
                new ItemStack(ModShipBlocks.BULKHEAD_DOOR.get()),
                new ItemStack(ModBlocks.REACTOR.get()),
                new ItemStack(ModBlocks.ENGINE.get()),
                new ItemStack(ModBlocks.COILGUN.get()),
                new ItemStack(ModBlocks.BALLAST_PUMP.get()),
                new ItemStack(ModBlocks.DRAIN_PUMP.get()),
                new ItemStack(ModBlocks.JUNCTION_BOX.get())
        };
        int sx = cenX + 6;
        for (int i = 0; i < sampleItems.length && sx + 20 < cenX + cenW - 4; i++) {
            g.fill(sx, dockY + 6, sx + 18, dockY + 24, i == 0 ? 0x40F08A2C : 0xE01C2324);
            frame(g, sx, dockY + 6, 18, 18, i == 0 ? 0xFFF08A2C : 0xFF2B3838);
            g.renderItem(sampleItems[i], sx + 1, dockY + 7);
            sx += 20;
        }

        // 底部高亮导览提示
        String[] zoneDesc = {
                "① 左侧 14 种建模工具：单块 / 方壳 / 椭球 / 连线 / 脚手架",
                "② 中央 3D 视口：左键平移 · 中键旋转 · 红X/蓝Z中心对齐线",
                "③ 右侧校验卡：11 项实时检查，点红字自动筛选可修方块",
                "④ 底部 7 分类方块库：2 行平滑滚动，支持搜索与舱室预设"
        };
        g.drawString(font, zoneDesc[focusZone], cenX + 4, midY + 4, 0xFFFFD24C, false);
    }

    /** 2. 造船 3 步闭环真 3D 演示（① 围合船壳 → ② 设备连线 → ③ 试航下水）。 */
    public static void renderThreeStepFlowDemo(GuiGraphics g, Font font, int x, int y, int w) {
        int h = 68;
        int gap = 8;
        int cw = (w - gap * 2) / 3;
        float t = (System.currentTimeMillis() % 3600L) / 3600.0F;
        String[] titles = {"① 围出密闭船壳", "② 摆齐设备并连线", "③ 校验全绿即试航"};
        String[] subs = {"船壳+舱门+压载泵", "核心/堆/引擎+J连线", "点「试航」下水物理船"};
        int[] cols = {0xFF6FD3FF, 0xFFF08A2C, 0xFF55D98C};

        Minecraft mc = Minecraft.getInstance();
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState door = ModShipBlocks.BULKHEAD_DOOR.get().defaultBlockState();
        BlockState reactor = ModBlocks.REACTOR.get().defaultBlockState();
        BlockState junction = ModBlocks.JUNCTION_BOX.get().defaultBlockState();
        BlockState coilgun = ModBlocks.COILGUN.get().defaultBlockState();
        BlockState nav = ModShipBlocks.NAVIGATION_TERMINAL.get().defaultBlockState();

        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cw + gap);
            g.fill(cx, y, cx + cw, y + h, 0xE2151D20);
            frame(g, cx, y, cw, h, cols[i]);
            g.drawString(font, titles[i], cx + 6, y + 5, cols[i], false);
            g.drawString(font, subs[i], cx + 6, y + h - 12, 0xFFACB8B2, false);

            g.flush();
            RenderSystem.enableDepthTest();
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(cx + cw * 0.5F, y + 40.0F, 120.0F);
            pose.scale(6.8F, -6.8F, 6.8F);
            pose.mulPose(Axis.XP.rotationDegrees(24.0F));
            pose.mulPose(Axis.YP.rotationDegrees(-34.0F + Mth.sin(t * Mth.TWO_PI) * 14.0F));
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            if (i == 0) {
                for (int bx = -1; bx <= 1; bx++) {
                    for (int bz = -1; bz <= 1; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, 0, bz);
                    }
                }
                drawBlock(mc, pose, buffers, door, 0, 1, 1);
                drawBlock(mc, pose, buffers, hull, -1, 1, 0);
                drawBlock(mc, pose, buffers, hull, 1, 1, 0);
            } else if (i == 1) {
                drawBlock(mc, pose, buffers, reactor, -1, 0, 0);
                drawBlock(mc, pose, buffers, junction, 0, 0, 0);
                drawBlock(mc, pose, buffers, coilgun, 1, 0, 0);
                drawWire3D(pose, buffers, 0, 0.35F, 0, 1, 0.35F, 0, 1.0F, 0.82F, 0.25F, t);
            } else {
                drawBlock(mc, pose, buffers, hull, -1, 0, 0);
                drawBlock(mc, pose, buffers, nav, 0, 0, 0);
                drawBlock(mc, pose, buffers, hull, 1, 0, 0);
            }
            buffers.endBatch();
            pose.popPose();
            RenderSystem.disableDepthTest();

            if (i < 2) {
                g.drawCenteredString(font, "→", cx + cw + gap / 2, y + 30, 0xFFFFD24C);
            }
        }
    }

    /** 3. 真实「条件跟踪 → 金色 ◎满足条件 + 真实物品图标」交互动画演示。 */
    public static void renderTrackerDemo(GuiGraphics g, Font font, int x, int y, int w) {
        int h = 44;
        g.fill(x, y, x + w, y + h, 0xE2151D20);
        frame(g, x, y, w, h, 0xFFFFD24C);

        float t = (System.currentTimeMillis() % 2800L) / 2800.0F;
        boolean clicked = t >= 0.42F;

        // 左侧真实红色条件芯片
        int bx = x + 8;
        int by = y + 12;
        g.fill(bx, by, bx + 116, by + 20, clicked ? 0x55E06A5A : 0x2AE06A5A);
        frame(g, bx, by, 116, 20, clicked ? 0xFFFFD24C : 0xFFE06A5A);
        g.drawCenteredString(font, "✗ 缺少压载泵 (点击)", bx + 58, by + 6, 0xFFFFC4BC);

        g.drawCenteredString(font, "→", bx + 128, by + 6, 0xFFFFD24C);

        // 右侧弹出真实「◎满足条件」+ 真实压载泵/排水泵物品图标
        int rx = bx + 142;
        g.fill(rx, by - 4, x + w - 8, by + 24, clicked ? 0x30FFD24C : 0xCC101618);
        frame(g, rx, by - 4, (x + w - 8) - rx, 28, clicked ? 0xFFFFD24C : 0xFF2E3E40);
        g.drawString(font, "◎满足条件", rx + 6, by + 6, clicked ? 0xFFFFD24C : 0xFF7D8B85, false);
        if (clicked) {
            int ix = rx + 68;
            g.fill(ix, by, ix + 20, by + 20, 0x40F08A2C);
            frame(g, ix, by, 20, 20, 0xFFFFD24C);
            g.renderItem(new ItemStack(ModBlocks.BALLAST_PUMP.get()), ix + 2, by + 2);
            g.drawString(font, "只高亮可满足的方块，放好自动解除！", ix + 26, by + 6, 0xFFEAEFE9, false);
        } else {
            g.drawString(font, "单击任意红/黄校验项自动筛选…", rx + 68, by + 6, 0xFF7D8B85, false);
        }

        // 虚拟鼠标点击左侧红色芯片（置顶 Z=+400）
        int mx = Math.round(Mth.lerp(Mth.clamp(t / 0.35F, 0.0F, 1.0F), bx + 18, bx + 70));
        int my = by + 12;
        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 400.0F);
        g.fill(mx, my, mx + 2, my + 8, 0xFF101314);
        g.fill(mx + 1, my + 1, mx + 6, my + 5, 0xFFFFFFFF);
        g.flush();
        g.pose().popPose();
    }

    /** 4. 3 个真 3D 迷你舱室剖面：绿色干燥舱 / 蓝色压载舱 / 黄色漏水口脉冲。 */
    public static void renderCompartment3dDemo(GuiGraphics g, Font font, int x, int y, int w) {
        int h = 68;
        int gap = 8;
        int cw = (w - gap * 2) / 3;
        float t = (System.currentTimeMillis() % 2800L) / 2800.0F;
        float pulse = 0.5F + 0.5F * Mth.sin(t * Mth.TWO_PI);

        String[] titles = {"干燥舱（绿色）", "压载舱（蓝色）", "漏水口（黄色框）"};
        String[] subs = {"全封闭且无压载泵", "封闭且含压载泵(10~25%)", "未封死缺口(按F瞬移修)"};
        int[] cols = {0xFF55D98C, 0xFF4AA8FF, 0xFFFFD24C};

        Minecraft mc = Minecraft.getInstance();
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState pump = ModBlocks.BALLAST_PUMP.get().defaultBlockState();

        for (int i = 0; i < 3; i++) {
            int cx = x + i * (cw + gap);
            g.fill(cx, y, cx + cw, y + h, 0xE2151D20);
            frame(g, cx, y, cw, h, cols[i]);
            g.drawString(font, titles[i], cx + 6, y + 5, cols[i], false);
            g.drawString(font, font.plainSubstrByWidth(subs[i], cw - 10), cx + 6, y + h - 12, 0xFFACB8B2, false);

            g.flush();
            RenderSystem.enableDepthTest();
            PoseStack pose = g.pose();
            pose.pushPose();
            pose.translate(cx + cw * 0.5F, y + 40.0F, 120.0F);
            pose.scale(7.2F, -7.2F, 7.2F);
            pose.mulPose(Axis.XP.rotationDegrees(25.0F));
            pose.mulPose(Axis.YP.rotationDegrees(-35.0F));
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            for (int bx = -1; bx <= 1; bx++) {
                for (int bz = -1; bz <= 1; bz++) {
                    drawBlock(mc, pose, buffers, hull, bx, 0, bz);
                }
            }
            if (i == 1) {
                drawBlock(mc, pose, buffers, pump, 0, 1, 0);
            }
            if (i == 2) {
                drawBlock(mc, pose, buffers, hull, -1, 1, 0);
                drawBlock(mc, pose, buffers, hull, 1, 1, 0);
                // 缺口高亮脉冲黄框
                drawWireBox3D(pose, buffers, 0, 1, 0, 0, 1, 0, 1.0F, 0.85F, 0.25F);
            } else {
                // 绿色或蓝色半透明舱室着色块
                VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                float cr = i == 0 ? 0.22F : 0.20F;
                float cg = i == 0 ? 0.90F : 0.62F;
                float cb = i == 0 ? 0.55F : 1.00F;
                drawUnitCube(quads, pose.last().pose(), 0, 1, 0, cr, cg, cb, 0.30F + 0.12F * pulse);
                buffers.endBatch(RenderType.debugQuads());
                RenderSystem.disableBlend();
            }
            buffers.endBatch();
            pose.popPose();
            RenderSystem.disableDepthTest();
        }
    }

    /* =====================================================================
     *  三、「第一人称工程」真实 G 轮盘动画 + 真实 9 格方块图标快捷栏
     * ===================================================================== */

    public static void renderFpWheelAndHotbarDemo(GuiGraphics g, Font font, int x, int y, int w) {
        int h = 84;
        g.fill(x, y, x + w, y + h, 0xE2151D20);
        frame(g, x, y, w, h, 0xFF53696B);

        float t = (System.currentTimeMillis() % 3600L) / 3600.0F;
        int activeSector = (int) (t * 8.0F) % 8;

        // 左侧：真实图标 8 扇区轮盘动画
        int wx = x + 46;
        int wy = y + 42;
        ShipyardClient.FpTool[] fpTools = ShipyardClient.FpTool.values();
        for (int i = 0; i < 8 && i < fpTools.length; i++) {
            double ang = i * (Math.PI / 4.0D) - Math.PI * 0.5D;
            boolean hot = i == activeSector;
            double r = hot ? 28.0D : 24.0D;
            int sx = wx + (int) Math.round(Math.cos(ang) * r);
            int sy = wy + (int) Math.round(Math.sin(ang) * r);
            g.fill(sx - 7, sy - 7, sx + 8, sy + 8, hot ? 0x55F08A2C : 0xE01C2324);
            frame(g, sx - 7, sy - 7, 15, 15, hot ? fpTools[i].color : 0xFF2E3E40);
            g.drawCenteredString(font, fpTools[i].label.substring(0, 1), sx, sy - 4,
                    hot ? fpTools[i].color : 0xFFACB8B2);
        }
        g.drawCenteredString(font, "G", wx, wy - 4, 0xFFFFD24C);
        g.drawString(font, "长按 G 辐射轮盘", x + 92, y + 10, 0xFF6FD3FF, false);
        g.drawString(font, "当前：" + fpTools[activeSector].label, x + 92, y + 23, fpTools[activeSector].color, false);

        // 右侧：真实 9 格双套工程快捷栏（含真实方块图标 + Alt 切换指示）
        int hx = x + 92;
        int hy = y + 42;
        boolean set2 = ((System.currentTimeMillis() / 1800L) & 1L) == 1L;
        g.drawString(font, "双套 9 格工程快捷栏 [套 " + (set2 ? "2" : "1") + "/2 · 轻按 Alt 切换]",
                hx, hy - 11, 0xFFF08A2C, false);
        ItemStack[] set1Items = {
                new ItemStack(ModBlocks.SUBMARINE_PLATING.get()),
                new ItemStack(ModShipBlocks.HULL_GLASS.get()),
                new ItemStack(ModShipBlocks.BULKHEAD_DOOR.get()),
                new ItemStack(ModShipBlocks.HATCH_LADDER.get()),
                new ItemStack(ModBlocks.BALLAST_PUMP.get()),
                new ItemStack(ModBlocks.DRAIN_PUMP.get()),
                new ItemStack(ModBlocks.REACTOR.get()),
                new ItemStack(ModBlocks.ENGINE.get()),
                new ItemStack(ModBlocks.JUNCTION_BOX.get())
        };
        ItemStack[] set2Items = {
                new ItemStack(ModBlocks.COILGUN.get()),
                new ItemStack(ModBlocks.COILGUN_LOADER.get()),
                new ItemStack(ModBlocks.PERISCOPE.get()),
                new ItemStack(ModBlocks.OXYGEN_GENERATOR.get()),
                new ItemStack(ModBlocks.VENT.get()),
                new ItemStack(ModBlocks.FABRICATOR.get()),
                new ItemStack(ModBlocks.FLUORESCENT_LIGHT.get()),
                new ItemStack(ModBlocks.DIVING_SUIT_LOCKER.get()),
                new ItemStack(Blocks.YELLOW_STAINED_GLASS)
        };
        ItemStack[] curSet = set2 ? set2Items : set1Items;
        int selSlot = activeSector % 9;
        for (int i = 0; i < 9; i++) {
            int sx = hx + i * 24;
            boolean sel = i == selSlot;
            g.fill(sx, hy, sx + 22, hy + 22, sel ? 0x42F08A2C : 0xE01C2324);
            frame(g, sx, hy, 22, 22, sel ? 0xFFF08A2C : 0xFF53696B);
            g.renderItem(curSet[i], sx + 3, hy + 3);
        }
    }

    /* =====================================================================
     *  内部 3D 场景与投影实现
     * ===================================================================== */

    private static CursorPlan cursorPlanFor(String id, float t) {
        float drag = Mth.clamp((t - 0.16F) / 0.52F, 0.0F, 1.0F);
        return switch (id) {
            case "SINGLE" -> new CursorPlan(-3, 0, 0, 3, 0, 0, false, false);
            case "BOX_FILL" -> new CursorPlan(-3, 0, -2,
                    Mth.lerp(drag, -3, 3), 0, Mth.lerp(drag, -2, 2), false, false);
            case "BOX_HOLLOW", "BOX_WALLS" -> new CursorPlan(-2, -1, -2,
                    Mth.lerp(drag, -2, 2), Mth.lerp(drag, -1, 2), Mth.lerp(drag, -2, 2), false, false);
            case "ELLIPSOID" -> new CursorPlan(-4, -1, -2,
                    Mth.lerp(drag, -4, 4), Mth.lerp(drag, -1, 2), Mth.lerp(drag, -2, 2), false, false);
            case "LINE" -> new CursorPlan(-3, -1, -1,
                    Mth.lerp(drag, -3, 3), Mth.lerp(drag, -1, 2), Mth.lerp(drag, -1, 1), false, false);
            case "REPLACE" -> new CursorPlan(-1, 0, 0,
                    Mth.lerp(drag, -1, 3), Mth.lerp(drag, 0, 2), 0, false, false);
            case "REPLACE_BRUSH" -> new CursorPlan(1, 1, 0, 1, 1, 0, false, true);
            case "BOX_ERASE" -> new CursorPlan(0, 0, -2,
                    Mth.lerp(drag, 0, 3), Mth.lerp(drag, 0, 2), Mth.lerp(drag, -2, 2), true, false);
            case "COPY_SELECT", "CUT_SELECT" -> new CursorPlan(-2, -1, -1,
                    Mth.lerp(drag, -2, 2), Mth.lerp(drag, -1, 1), Mth.lerp(drag, -1, 1), true, false);
            case "PASTE" -> new CursorPlan(0, 0, 1, 2, 0, 1, false, false);
            case "WIRE" -> new CursorPlan(-2, 0.35F, 0, 2, 0.35F, 0, false, false);
            case "EYEDROPPER" -> new CursorPlan(0, 0, 0, 0, 0, 0, true, true);
            case "SCAFFOLD" -> new CursorPlan(0, 0, 0, 0, Mth.lerp(drag, 0, 9), 0, false, false);
            case "WAND_EXTRUDE" -> new CursorPlan(0, 1, 0, 0, 1, 1, false, true);
            default -> new CursorPlan(-2, 0, 0, 2, 0, 0, false, false);
        };
    }

    private static void renderSceneAndBoxForTool(Minecraft mc, PoseStack pose,
                                                 MultiBufferSource.BufferSource buffers,
                                                 String id, float t) {
        BlockState hull = ModBlocks.SUBMARINE_PLATING.get().defaultBlockState();
        BlockState glass = ModShipBlocks.HULL_GLASS.get().defaultBlockState();
        BlockState yellow = Blocks.YELLOW_STAINED_GLASS.defaultBlockState();
        BlockState white = Blocks.WHITE_STAINED_GLASS.defaultBlockState();
        BlockState orange = Blocks.ORANGE_CONCRETE.defaultBlockState();
        BlockState junction = ModBlocks.JUNCTION_BOX.get().defaultBlockState();
        BlockState coilgun = ModBlocks.COILGUN.get().defaultBlockState();
        BlockState reactor = ModBlocks.REACTOR.get().defaultBlockState();
        BlockState door = ModShipBlocks.BULKHEAD_DOOR.get().defaultBlockState();

        float drag = Mth.clamp((t - 0.16F) / 0.52F, 0.0F, 1.0F);
        boolean committed = t >= 0.70F;

        switch (id) {
            case "SINGLE" -> {
                for (int bx = -3; bx <= 3; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                    }
                }
                int count = t < 0.18F ? 1 : 1 + Math.round(drag * 6.0F);
                for (int i = 0; i < count; i++) {
                    drawBlock(mc, pose, buffers, hull, -3 + i, 0, 0);
                }
            }
            case "BOX_FILL" -> {
                int maxX = committed ? 3 : -3 + Math.round(drag * 6.0F);
                int maxZ = committed ? 2 : -2 + Math.round(drag * 4.0F);
                if (committed) {
                    for (int bx = -3; bx <= 3; bx++) {
                        for (int bz = -2; bz <= 2; bz++) {
                            drawBlock(mc, pose, buffers, hull, bx, 0, bz);
                        }
                    }
                } else {
                    drawBlock(mc, pose, buffers, hull, -3, 0, -2);
                    drawWireBox3D(pose, buffers, -3, 0, -2, maxX, 0, maxZ, 1.0F, 0.54F, 0.17F);
                }
            }
            case "BOX_HOLLOW", "BOX_WALLS" -> {
                boolean hollow = "BOX_HOLLOW".equals(id);
                for (int bx = -2; bx <= 2; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                    }
                }
                int maxX = committed ? 2 : -2 + Math.round(drag * 4.0F);
                int maxY = committed ? 2 : -1 + Math.round(drag * 3.0F);
                int maxZ = committed ? 2 : -2 + Math.round(drag * 4.0F);
                if (committed) {
                    for (int by = 0; by <= 2; by++) {
                        for (int bx = -2; bx <= 2; bx++) {
                            for (int bz = -2; bz <= 2; bz++) {
                                boolean edge = Math.abs(bx) == 2 || Math.abs(bz) == 2 || (hollow && by == 2);
                                if (edge && !(bx == 0 && bz == 2 && by <= 1)) {
                                    drawBlock(mc, pose, buffers, hull, bx, by, bz);
                                }
                            }
                        }
                    }
                } else {
                    drawWireBox3D(pose, buffers, -2, -1, -2, maxX, maxY, maxZ, 1.0F, 0.54F, 0.17F);
                }
            }
            case "ELLIPSOID" -> {
                if (committed) {
                    for (int bx = -4; bx <= 4; bx++) {
                        for (int by = -1; by <= 2; by++) {
                            for (int bz = -2; bz <= 2; bz++) {
                                double nx = bx / 4.2D;
                                double ny = (by - 0.5D) / 1.8D;
                                double nz = bz / 2.2D;
                                double d = nx * nx + ny * ny + nz * nz;
                                if (d <= 1.08D && d >= 0.42D) {
                                    boolean win = Math.abs(bx) <= 2 && by == 1 && Math.abs(bz) >= 1;
                                    drawBlock(mc, pose, buffers, win ? glass : hull, bx, by, bz);
                                }
                            }
                        }
                    }
                } else {
                    int maxX = -4 + Math.round(drag * 8.0F);
                    int maxY = -1 + Math.round(drag * 3.0F);
                    int maxZ = -2 + Math.round(drag * 4.0F);
                    drawWireBox3D(pose, buffers, -4, -1, -2, maxX, maxY, maxZ, 0.30F, 0.85F, 0.63F);
                }
            }
            case "LINE" -> {
                for (int bx = -3; bx <= 3; bx++) {
                    drawBlock(mc, pose, buffers, hull, bx, -2, 0);
                }
                int len = committed ? 7 : 1 + Math.round(drag * 6.0F);
                if (committed) {
                    for (int i = 0; i < 7; i++) {
                        int y = -1 + (i * 3) / 6;
                        int z = -1 + (i * 2) / 6;
                        drawBlock(mc, pose, buffers, hull, -3 + i, y, z);
                    }
                } else {
                    int ex = -3 + len - 1;
                    int ey = -1 + ((len - 1) * 3) / 6;
                    int ez = -1 + ((len - 1) * 2) / 6;
                    drawWireBox3D(pose, buffers, -3, -1, -1, ex, ey, ez, 0.43F, 0.83F, 1.0F);
                }
            }
            case "REPLACE", "REPLACE_BRUSH" -> {
                boolean isBrush = "REPLACE_BRUSH".equals(id);
                int maxX = isBrush ? 3 : -1 + Math.round(drag * 4.0F);
                int maxY = isBrush ? 2 : Math.round(drag * 2.0F);
                for (int bx = -3; bx <= 3; bx++) {
                    for (int by = 0; by <= 2; by++) {
                        boolean inZone = isBrush ? (bx >= 0 && bx <= 2 && by >= 0 && by <= 2)
                                : (bx >= -1 && bx <= 3 && by >= 0 && by <= 2);
                        boolean swap = committed && inZone;
                        drawBlock(mc, pose, buffers, swap ? glass : hull, bx, by, 0);
                    }
                }
                if (!committed) {
                    if (isBrush) {
                        drawWireBox3D(pose, buffers, 0, 0, 0, 2, 2, 0, 0.43F, 0.83F, 1.0F);
                    } else {
                        drawWireBox3D(pose, buffers, -1, 0, 0, maxX, maxY, 0, 0.30F, 0.85F, 0.63F);
                    }
                }
            }
            case "BOX_ERASE" -> {
                for (int bx = -3; bx <= 3; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                        if (!committed || bx < 0) {
                            drawBlock(mc, pose, buffers, hull, bx, 0, bz);
                            if (Math.abs(bz) == 2 || bx == -3 || bx == 3) {
                                drawBlock(mc, pose, buffers, hull, bx, 1, bz);
                            }
                        }
                    }
                }
                if (!committed && t >= 0.16F) {
                    drawWireBox3D(pose, buffers, 0, 0, -2,
                            Math.round(drag * 3.0F), Math.round(drag * 2.0F), -2 + Math.round(drag * 4.0F),
                            0.88F, 0.42F, 0.35F);
                }
            }
            case "COPY_SELECT", "CUT_SELECT", "PASTE" -> {
                boolean cutGone = "CUT_SELECT".equals(id) && committed;
                for (int bx = -3; bx <= 3; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                    }
                }
                if (!cutGone) {
                    drawBlock(mc, pose, buffers, hull, -2, 0, -1);
                    drawBlock(mc, pose, buffers, hull, -1, 0, -1);
                    drawBlock(mc, pose, buffers, reactor, 0, 0, 0);
                    drawBlock(mc, pose, buffers, door, -2, 0, 1);
                }
                if ("PASTE".equals(id)) {
                    if (committed) {
                        drawBlock(mc, pose, buffers, hull, 1, 0, 0);
                        drawBlock(mc, pose, buffers, reactor, 2, 0, 1);
                        drawBlock(mc, pose, buffers, door, 1, 0, 2);
                    } else {
                        drawWireBox3D(pose, buffers, 1, 0, 0, 3, 1, 2, 0.58F, 0.52F, 1.0F);
                    }
                } else if (!committed && t >= 0.16F) {
                    drawWireBox3D(pose, buffers, -2, -1, -1,
                            -2 + Math.round(drag * 4.0F), -1 + Math.round(drag * 2.0F), -1 + Math.round(drag * 2.0F),
                            0.58F, 0.52F, 1.0F);
                }
            }
            case "WIRE" -> {
                for (int bx = -3; bx <= 3; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                    }
                }
                drawBlock(mc, pose, buffers, junction, -2, 0, 0);
                drawBlock(mc, pose, buffers, coilgun, 2, 0, 0);
                drawWireBox3D(pose, buffers, -2, 0, 0, -2, 0, 0, 1.0F, 0.82F, 0.30F);
                if (!committed) {
                    drawWireBox3D(pose, buffers, 2, 0, 0, 2, 0, 0, 1.0F, 0.82F, 0.30F);
                }
                // 在真 3D 空间内绘制金色/青色导线及流动脉冲光点
                if (t >= 0.16F) {
                    float endX = committed ? 2.0F : Mth.lerp(drag, -2.0F, 2.0F);
                    drawWire3D(pose, buffers, -2.0F, 0.35F, 0.0F, endX, 0.35F, 0.0F,
                            committed ? 1.0F : 0.43F, committed ? 0.82F : 0.96F, committed ? 0.25F : 1.0F, t);
                }
            }
            case "EYEDROPPER" -> {
                for (int bx = -2; bx <= 2; bx++) {
                    drawBlock(mc, pose, buffers, hull, bx, -1, 0);
                }
                drawBlock(mc, pose, buffers, hull, -1, 0, 0);
                drawBlock(mc, pose, buffers, door, 0, 0, 0);
                drawBlock(mc, pose, buffers, glass, 1, 0, 0);
                drawWireBox3D(pose, buffers, 0, 0, 0, 0, 0, 0, 0.43F, 0.83F, 1.0F);
            }
            case "SCAFFOLD" -> {
                for (int bx = -2; bx <= 2; bx++) {
                    for (int bz = -2; bz <= 2; bz++) {
                        drawBlock(mc, pose, buffers, hull, bx, -1, bz);
                    }
                }
                int count = t < 0.16F ? 0 : committed ? 10 : 1 + Math.round(drag * 9.0F);
                count = Mth.clamp(count, 0, 10);
                for (int i = 0; i < count; i++) {
                    boolean fifth = (i + 1) % 5 == 0;
                    BlockState st = fifth ? orange : (i % 2 == 1) ? white : yellow;
                    drawBlock(mc, pose, buffers, st, 0, i, 0);
                }
                if (count > 0 && !committed) {
                    drawWireBox3D(pose, buffers, 0, 0, 0, 0, count - 1, 0, 1.0F, 0.82F, 0.30F);
                }
            }
            case "WAND_EXTRUDE" -> {
                for (int bx = -2; bx <= 1; bx++) {
                    for (int by = 0; by <= 2; by++) {
                        drawBlock(mc, pose, buffers, hull, bx, by, -1);
                        if (committed) {
                            drawBlock(mc, pose, buffers, hull, bx, by, 0);
                        }
                    }
                }
                if (!committed) {
                    drawWireBox3D(pose, buffers, -2, 0, 0, 1, 2, 0, 0.33F, 0.85F, 0.55F);
                }
            }
            default -> {
            }
        }
    }

    private static void drawWire3D(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                   float x0, float y0, float z0, float x1, float y1, float z1,
                                   float r, float g, float b, float t) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Matrix4f m = pose.last().pose();
        lines.vertex(m, x0, y0, z0).color(r, g, b, 1.0F).normal(0, 1, 0).endVertex();
        lines.vertex(m, x1, y1, z1).color(r, g, b, 1.0F).normal(0, 1, 0).endVertex();
        buffers.endBatch(RenderType.lines());

        // 沿导线流动的脉冲高亮光点
        float flow = (t * 2.5F) % 1.0F;
        float px = Mth.lerp(flow, x0, x1);
        float py = Mth.lerp(flow, y0, y1);
        float pz = Mth.lerp(flow, z0, z1);
        VertexConsumer quads = buffers.getBuffer(RenderType.debugQuads());
        drawUnitCube(quads, m, px, py, pz, r, g, b, 0.95F, 0.14F);
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void drawWireBox3D(PoseStack pose, MultiBufferSource.BufferSource buffers,
                                      int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                                      float r, float g, float b) {
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        LevelRenderer.renderLineBox(pose, lines,
                Math.min(minX, maxX) - 0.52D, Math.min(minY, maxY) - 0.52D, Math.min(minZ, maxZ) - 0.52D,
                Math.max(minX, maxX) + 0.52D, Math.max(minY, maxY) + 0.52D, Math.max(minZ, maxZ) + 0.52D,
                r, g, b, 0.95F);
        buffers.endBatch(RenderType.lines());
    }

    private static void drawUnitCube(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                                     float r, float g, float b, float a) {
        drawUnitCube(v, m, cx, cy, cz, r, g, b, a, 0.45F);
    }

    private static void drawUnitCube(VertexConsumer v, Matrix4f m, float cx, float cy, float cz,
                                     float r, float g, float b, float a, float half) {
        float x0 = cx - half, x1 = cx + half;
        float y0 = cy - half, y1 = cy + half;
        float z0 = cz - half, z1 = cz + half;
        quad(v, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        quad(v, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, b, a);
        quad(v, m, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, z1, r, g, b, a);
        quad(v, m, x0, y0, z1, x0, y1, z1, x0, y1, z0, x0, y0, z0, r, g, b, a);
        quad(v, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, b, a);
    }

    private static void quad(VertexConsumer v, Matrix4f m,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float r, float g, float b, float a) {
        v.vertex(m, x0, y0, z0).color(r, g, b, a).endVertex();
        v.vertex(m, x1, y1, z1).color(r, g, b, a).endVertex();
        v.vertex(m, x2, y2, z2).color(r, g, b, a).endVertex();
        v.vertex(m, x3, y3, z3).color(r, g, b, a).endVertex();
    }

    private static void drawBlock(Minecraft mc, PoseStack pose, MultiBufferSource.BufferSource buffers,
                                  BlockState state, float x, float y, float z) {
        pose.pushPose();
        pose.translate(x - 0.5F, y - 0.5F, z - 0.5F);
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        mc.getBlockRenderer().renderSingleBlock(
                state, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        buffers.endBatch();
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        pose.popPose();
    }

    private static String demoPhaseLabel(String id, float t) {
        return switch (id) {
            case "SCAFFOLD" -> t < 0.16F ? "步骤1：右键点住地面起点"
                    : t < 0.70F ? "步骤2：按住右键向上拖（黄/白交替 + 第5/10格橙色实心）"
                    : "步骤3：松手成型，10格标尺清晰可数";
            case "WIRE" -> t < 0.40F ? "步骤1：右键点击配电箱确定起点"
                    : t < 0.70F ? "步骤2：移到电磁炮再点右键"
                    : "步骤3：金线绑定完成（电流脉冲实时流动）";
            case "PASTE" -> t < 0.35F ? "步骤1：Ctrl+V 出现虚影框"
                    : t < 0.70F ? "步骤2：按 R 旋转 / 方向键微调"
                    : "步骤3：按 Enter 确认落地成型";
            case "BOX_ERASE", "COPY_SELECT", "CUT_SELECT" -> t < 0.16F ? "步骤1：左键按住起点"
                    : t < 0.70F ? "步骤2：拖动拉出三维线框选区"
                    : "步骤3：松开左键完成操作";
            case "EYEDROPPER" -> t < 0.50F ? "步骤1：对准目标方块左键吸取"
                    : "步骤2：已同步材质与朝向，自动回单块建造";
            default -> t < 0.16F ? "步骤1：对准起点按住右键"
                    : t < 0.70F ? "步骤2：拖动/点击实时显示三维选区框"
                    : "步骤3：松手落地，真 3D 方块成型";
        };
    }

    private static void renderProjectedCursor(GuiGraphics g, Font font, String id, Matrix4f projMatrix,
                                              int x, int y, int w, int h, float t) {
        CursorPlan plan = cursorPlanFor(id, t);
        Vector4f pA = new Vector4f(plan.ax, plan.ay, plan.az, 1.0F).mul(projMatrix);
        Vector4f pB = new Vector4f(plan.bx, plan.by, plan.bz, 1.0F).mul(projMatrix);

        float moveT = plan.singleClick ? 0.0F : Mth.clamp((t - 0.16F) / 0.52F, 0.0F, 1.0F);
        float ease = ShipyardAnim.easeInOutCubic(moveT);
        int cx = Mth.clamp(Math.round(Mth.lerp(ease, pA.x, pB.x)), x + 8, x + w - 42);
        int cy = Mth.clamp(Math.round(Mth.lerp(ease, pA.y, pB.y)), y + 18, y + h - 20);

        boolean pressing = !plan.singleClick && t >= 0.16F && t <= 0.70F;
        boolean clickPulse = (t >= 0.14F && t <= 0.26F) || (t >= 0.66F && t <= 0.78F);

        if (clickPulse) {
            int r = 7;
            int ring = 0xCCFFD24C;
            g.fill(cx - r, cy - r, cx + r, cy - r + 1, ring);
            g.fill(cx - r, cy + r, cx + r, cy + r + 1, ring);
            g.fill(cx - r, cy - r, cx - r + 1, cy + r, ring);
            g.fill(cx + r, cy - r, cx + r + 1, cy + r, ring);
        }

        if ("SCAFFOLD".equals(id) && t >= 0.16F && t <= 0.88F) {
            float drag = Mth.clamp((t - 0.16F) / 0.52F, 0.0F, 1.0F);
            int n = t >= 0.70F ? 10 : Math.min(10, 1 + Math.round(drag * 9.0F));
            String badge = n + " 格";
            int bw = font.width(badge) + 8;
            g.fill(cx - bw / 2, cy - 17, cx + bw / 2, cy - 5, 0xE8121618);
            g.fill(cx - bw / 2, cy - 17, cx + bw / 2, cy - 16, 0xFFFFD24C);
            g.fill(cx - bw / 2, cy - 6, cx + bw / 2, cy - 5, 0xFFFFD24C);
            g.drawCenteredString(font, badge, cx, cy - 15, 0xFFFFE67A);
        }

        // 矢量白色虚拟鼠标箭头
        g.fill(cx, cy, cx + 2, cy + 9, 0xFF101314);
        g.fill(cx + 1, cy + 1, cx + 7, cy + 6, 0xFFFFFFFF);
        g.fill(cx + 1, cy + 1, cx + 3, cy + 8, 0xFFFFFFFF);
        g.fill(cx + 3, cy + 6, cx + 5, cy + 9, 0xFFEAEFE9);

        String btnTag = pressing ? (plan.leftBtn ? "按住左键" : "按住右键")
                : (plan.leftBtn ? "左键" : "右键");
        int tagW = font.width(btnTag) + 8;
        int tx = cx + 9;
        int ty = cy + 6;
        g.fill(tx, ty, tx + tagW, ty + 12, pressing ? 0xE8F08A2C : 0xCC161E20);
        g.drawString(font, btnTag, tx + 4, ty + 2, pressing ? 0xFF111314 : 0xFFEAEFE9, false);
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
