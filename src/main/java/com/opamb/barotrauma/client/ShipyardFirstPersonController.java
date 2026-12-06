package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.blockentity.TurretStationBlockEntity;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardEditPacket;
import com.opamb.barotrauma.network.ShipyardFillPacket;
import com.opamb.barotrauma.network.ShipyardInteractPacket;
import com.opamb.barotrauma.network.ShipyardPastePacket;
import com.opamb.barotrauma.network.ShipyardStatusPacket;
import com.opamb.barotrauma.network.ShipyardWirePacket;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import com.opamb.barotrauma.world.shipyard.ShipyardShapes;
import com.opamb.barotrauma.world.shipyard.ShipyardValidator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 第一人称沉浸式工程模式：
 * 1) 替换原版快捷栏/生命饥饿条为 9 格造船厂工程快捷栏；
 * 2) 拦截 E 键原版背包为造船厂工程方块库（ShipyardInventoryScreen）；
 * 3) 无缝继承编辑器的选材、旋转、镜像、连线、吸管、撤销栈与 3D 诊断视野。
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardFirstPersonController {

    private static boolean altHeld;
    private static boolean altUsedWithScroll;
    private static boolean suppressAttackUntilRelease;
    private static float smoothSlotIndex;
    private static float smoothInteractSlot;
    private static long lastHudMs;
    private static boolean wasFirstPersonActive;
    private static long fpEnteredAtMs;
    private static boolean wasEditorActive;
    private static long editorExitPulseMs;

    private ShipyardFirstPersonController() {
    }

    @SubscribeEvent
    public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        boolean ed = ShipyardClient.editorActive();
        if (wasEditorActive && !ed && ShipyardClient.firstPersonActive()) {
            editorExitPulseMs = System.currentTimeMillis();
        }
        wasEditorActive = ed;
        boolean fp = ShipyardClient.firstPersonActive();
        if (fp && !wasFirstPersonActive) {
            fpEnteredAtMs = System.currentTimeMillis();
        }
        wasFirstPersonActive = fp;
        Minecraft mc = Minecraft.getInstance();
        if (!ShipyardClient.inShipyard() || mc.screen != null) {
            suppressAttackUntilRelease = false;
            return;
        }
        if (suppressAttackUntilRelease && (mc.options == null || !mc.options.keyAttack.isDown())) {
            suppressAttackUntilRelease = false;
        }
    }

    /** 在船厂第一人称下按 E 键：建造模式打开方块库，交互模式提示不可打开方块库。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!ShipyardClient.inShipyard() || ShipyardClient.editorActive()) {
            return;
        }
        Screen next = event.getNewScreen();
        if (next instanceof InventoryScreen || next instanceof CreativeModeInventoryScreen) {
            if (!ShipyardClient.firstPersonBuildMode()) {
                event.setCanceled(true);
                ShipyardClient.showToast("交互模式下不打开方块库（按 Shift+B 切回建造）");
                return;
            }
            event.setNewScreen(new ShipyardInventoryScreen());
        }
    }

    /** 拦截造船厂/试航的服务端系统反馈，转入造船厂专属顶层横幅，不再写入原版左下角聊天栏避免被 UI 遮挡。 */
    @SubscribeEvent
    public static void onSystemMessage(ClientChatReceivedEvent.System event) {
        if (!ShipyardClient.inShipyard() && !ShipyardClient.inTest()) {
            return;
        }
        String key = event.getMessage().getContents() instanceof TranslatableContents tc ? tc.getKey() : "";
        String text = event.getMessage().getString();
        boolean isShipyardMsg = key.startsWith("shipyard.")
                || text.startsWith("船厂")
                || text.startsWith("试航")
                || text.startsWith("没有可撤销")
                || text.startsWith("没有可重做")
                || text.startsWith("只能在")
                || text.startsWith("这里只能")
                || text.startsWith("当前地块")
                || text.startsWith("已一键清除")
                || text.startsWith("正在分批")
                || text.startsWith("大范围框选")
                || text.startsWith("已新开")
                || text.startsWith("已克隆")
                || text.startsWith("已重命名")
                || text.startsWith("克隆蓝图")
                || text.startsWith("重命名");
        // 只拦截船厂自身反馈，绝不吞掉进水/氧气/炮塔/服务器广播等跨模块系统消息。
        if (!isShipyardMsg) {
            return;
        }
        event.setCanceled(true);
        Integer rgb = event.getMessage().getStyle().getColor() != null
                ? event.getMessage().getStyle().getColor().getValue() : null;
        boolean isRed = rgb != null && ChatFormatting.RED.getColor() != null
                && rgb.intValue() == ChatFormatting.RED.getColor().intValue();
        boolean isError = isRed
                || key.contains("failed")
                || key.contains("disconnected")
                || key.contains("no_")
                || key.contains("busy")
                || key.contains("exists")
                || key.contains("too_tall")
                || key.contains("outside")
                || key.contains("not_")
                || text.contains("失败")
                || text.contains("不能")
                || text.contains("不连通")
                || text.contains("被拒绝");
        if ("shipyard.test.disconnected".equals(key)) {
            text = text + "（已在 3D 视口用红框高亮悬空船体）";
        } else if ("shipyard.test.no_core".equals(key)) {
            text = text + "（请先放置导航终端或潜艇核心）";
        }
        ShipyardClient.showAlertToast(text, isError);
    }

    /** 船厂第一人称下隐藏原版物品栏、血条、饥饿条、经验条；船厂界面打开时同时隐藏底层原版聊天面板。 */
    @SubscribeEvent
    public static void onRenderVanillaOverlay(RenderGuiOverlayEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        var ov = event.getOverlay();
        if (ShipyardClient.inShipyard() && ov == VanillaGuiOverlay.CHAT_PANEL.type()
                && (mc.screen instanceof ShipyardEditorScreen
                || mc.screen instanceof ShipyardLibraryScreen
                || mc.screen instanceof ShipyardInventoryScreen
                || mc.screen instanceof ShipyardManualScreen
                || mc.screen instanceof ShipyardFpToolWheelScreen)) {
            event.setCanceled(true);
            return;
        }
        boolean inShipyardFp = ShipyardClient.inShipyard() && !ShipyardClient.editorActive()
                && (mc.screen == null || mc.screen instanceof ShipyardInventoryScreen
                || mc.screen instanceof ShipyardFpToolWheelScreen);
        if (!inShipyardFp) {
            return;
        }
        if (ov == VanillaGuiOverlay.HOTBAR.type()
                || ov == VanillaGuiOverlay.PLAYER_HEALTH.type()
                || ov == VanillaGuiOverlay.ARMOR_LEVEL.type()
                || ov == VanillaGuiOverlay.FOOD_LEVEL.type()
                || ov == VanillaGuiOverlay.AIR_LEVEL.type()
                || ov == VanillaGuiOverlay.EXPERIENCE_BAR.type()
                || ov == VanillaGuiOverlay.JUMP_BAR.type()
                || ov == VanillaGuiOverlay.ITEM_NAME.type()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        if (ShipyardTransitionOverlay.isActive() || ShipyardLaunchOverlay.isBlockingTitleInput()) {
            event.setCanceled(true);
            return;
        }
        if (!ShipyardClient.firstPersonActive()) {
            return;
        }
        if (!ShipyardClient.firstPersonBuildMode()) {
            handleInteractModeInput(event);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }

        if (event.isPickBlock()) {
            event.setCanceled(true);
            ShipyardClient.updateFirstPersonTarget();
            BlockPos target = ShipyardClient.target();
            if (target != null) {
                ShipyardClient.selectBlockStateInFirstPerson(mc.level.getBlockState(target));
            }
            return;
        }

        if (event.isUseItem()) {
            // Shift + 右键放行给原版交互（用于第一人称开关舱门、舱口、测试控制台等）
            if (mc.player.isShiftKeyDown()) {
                return;
            }
            event.setCanceled(true);
            event.setSwingHand(false);
            ShipyardClient.updateFirstPersonTarget();
            ShipyardClient.FpTool fp = ShipyardClient.fpTool();

            if (fp == ShipyardClient.FpTool.WIRE) {
                BlockPos target = ShipyardClient.target();
                if (target != null) {
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    BlockPos anchor = ShipyardClient.wireAnchor();
                    if (anchor == null) {
                        ShipyardClient.setWireAnchor(target);
                        ShipyardClient.showToast("连线起点已锁定，请右键目标设备");
                    } else {
                        if (!anchor.equals(target)) {
                            ModNetwork.sendToServer(new ShipyardWirePacket(anchor, target));
                            ShipyardClient.showToast("已发送设备连线/解绑请求");
                        }
                        ShipyardClient.setWireAnchor(null);
                    }
                }
                return;
            }

            if (fp == ShipyardClient.FpTool.WAND_EXTRUDE) {
                ShipyardPalette.Entry entry = ShipyardClient.selectedEntry();
                List<BlockPos> cells = ShipyardClient.firstPersonWandPreview();
                if (entry != null && !cells.isEmpty()) {
                    BlockState placed = ShipyardClient.resolveFirstPersonPlacement(entry.state());
                    if (placed != null) {
                        BlockPos anchor = cells.get(0);
                        CompoundTag stateTag = NbtUtils.writeBlockState(placed);
                        List<ShipyardPastePacket.Entry> batch = new ArrayList<>(cells.size());
                        for (BlockPos cell : cells) {
                            batch.add(new ShipyardPastePacket.Entry(cell.subtract(anchor), stateTag));
                        }
                        mc.player.swing(InteractionHand.MAIN_HAND);
                        mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
                        playPlaceSound(mc, anchor, placed);
                        ModNetwork.sendToServer(new ShipyardPastePacket(
                                anchor, batch, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                        ShipyardClient.showToast("延展法杖已放置 " + cells.size() + " 格");
                    }
                } else {
                    ShipyardClient.showToast("请将准星指向可延展的方块表面");
                }
                return;
            }

            if (fp == ShipyardClient.FpTool.REPLACE_BRUSH) {
                ShipyardPalette.Entry entry = ShipyardClient.selectedEntry();
                BlockPos target = ShipyardClient.target();
                if (entry != null && target != null && ShipyardClient.hitDirection() != null) {
                    BlockState src = mc.level.getBlockState(target);
                    BlockState placed = ShipyardClient.resolveFirstPersonPlacement(entry.state());
                    BlockPos[] bounds = ShipyardShapes.planarBrushBounds(
                            target, ShipyardClient.hitDirection(), ShipyardClient.fpReplaceRadius());
                    if (placed != null && bounds != null && !src.isAir()) {
                        if (src.is(placed.getBlock())) {
                            ShipyardClient.showToast("目标方块与当前选中材质相同");
                            return;
                        }
                        mc.player.swing(InteractionHand.MAIN_HAND);
                        mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
                        playPlaceSound(mc, target, placed);
                        ModNetwork.sendToServer(ShipyardFillPacket.replace(
                                bounds[0], bounds[1],
                                ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord(),
                                placed, src));
                        ShipyardClient.showToast("材质替换刷（" + ShipyardClient.fpReplaceSizeLabel() + "）已应用");
                    }
                }
                return;
            }

            if (fp.isTwoPoint()) {
                BlockPos point = fp == ShipyardClient.FpTool.BOX_ERASE
                        ? (ShipyardClient.target() != null ? ShipyardClient.target() : ShipyardClient.placePos())
                        : ShipyardClient.placePos();
                if (point == null) {
                    ShipyardClient.showToast("请将准星指向目标位置（或开启凌空放置）");
                    return;
                }
                if (!ShipyardClient.dragActive()) {
                    ShipyardClient.beginDrag(point, fp.shapeMode());
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    ShipyardClient.showToast(fp.label + "：已锁定起点 " + point.toShortString() + "（再次右键确认，左键取消）");
                    return;
                }
                BlockPos a = ShipyardClient.dragAnchor();
                BlockPos b = point;
                byte mode = fp.shapeMode();
                int limit = ShipyardShapes.maxVolumeForMode(mode);
                long est = ShipyardShapes.estimateCount(a, b, mode);
                if (est <= 0 || est > limit) {
                    ShipyardClient.showAlertToast(fp.label + " 选区体积 " + est + " 超出上限 " + limit, true);
                    ShipyardClient.cancelDrag();
                    return;
                }
                mc.player.swing(InteractionHand.MAIN_HAND);
                mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
                if (fp == ShipyardClient.FpTool.BOX_ERASE) {
                    BlockState old = mc.level.getBlockState(b);
                    if (!old.isAir()) {
                        playBreakSound(mc, b, old);
                    }
                    ModNetwork.sendToServer(ShipyardFillPacket.clear(
                            a, b, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                    ShipyardClient.showToast("框选拆除已发送（选区 " + est + " 格）");
                } else {
                    ShipyardPalette.Entry entry = ShipyardClient.selectedEntry();
                    if (entry != null) {
                        BlockState placed = ShipyardClient.resolveFirstPersonPlacement(entry.state());
                        if (placed != null) {
                            playPlaceSound(mc, b, placed);
                            ModNetwork.sendToServer(ShipyardFillPacket.of(
                                    a, b, mode,
                                    ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord(), placed));
                            ShipyardClient.showToast(fp.label + " 已应用（约 " + est + " 格）");
                        }
                    }
                }
                ShipyardClient.cancelDrag();
                return;
            }

            ShipyardPalette.Entry entry = ShipyardClient.selectedEntry();
            BlockPos place = ShipyardClient.placePos();
            if (entry != null && place != null) {
                BlockState placed = ShipyardClient.resolveFirstPersonPlacement(entry.state());
                if (placed != null) {
                    mc.player.swing(InteractionHand.MAIN_HAND);
                    mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
                    playPlaceSound(mc, place, placed);
                    ModNetwork.sendToServer(ShipyardEditPacket.place(
                            place, placed, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
                }
            }
            return;
        }

        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (suppressAttackUntilRelease) {
                return;
            }
            if (ShipyardClient.dragActive()) {
                ShipyardClient.cancelDrag();
                suppressAttackUntilRelease = true;
                ShipyardClient.showToast("已取消两点选区");
                return;
            }
            if (ShipyardClient.wireAnchor() != null) {
                ShipyardClient.setWireAnchor(null);
                suppressAttackUntilRelease = true;
                ShipyardClient.showToast("已取消连线起点");
                return;
            }
            mc.player.swing(InteractionHand.MAIN_HAND);
            ShipyardClient.updateFirstPersonTarget();
            BlockPos target = ShipyardClient.target();
            if (target != null) {
                BlockState old = mc.level.getBlockState(target);
                if (!old.isAir()) {
                    playBreakSound(mc, target, old);
                }
                ModNetwork.sendToServer(ShipyardEditPacket.remove(
                        target, ShipyardClient.mirrorAxis(), ShipyardClient.mirrorCoord()));
            }
        }
    }

    private static void handleInteractModeInput(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            event.setCanceled(true);
            return;
        }
        ShipyardClient.InteractTool tool = ShipyardClient.interactTool();

        if (event.isPickBlock()) {
            event.setCanceled(true);
            if (tool == ShipyardClient.InteractTool.PAINTER) {
                sampleBlockConfig(mc);
            }
            return;
        }

        if (event.isAttack()) {
            event.setCanceled(true);
            event.setSwingHand(false);
            if (suppressAttackUntilRelease) {
                return;
            }
            if (tool == ShipyardClient.InteractTool.PAINTER) {
                suppressAttackUntilRelease = true;
                sampleBlockConfig(mc);
                return;
            }
            if (tool == ShipyardClient.InteractTool.WIRE && ShipyardClient.wireAnchor() != null) {
                ShipyardClient.setWireAnchor(null);
                suppressAttackUntilRelease = true;
                ShipyardClient.showToast("已取消连线起点");
                return;
            }
            suppressAttackUntilRelease = true;
            ShipyardClient.showToast("交互模式下不可破坏方块（Shift+B 切回建造）");
            return;
        }

        if (!event.isUseItem()) {
            return;
        }

        ShipyardClient.updateFirstPersonTarget();
        BlockPos target = ShipyardClient.target();

        if (tool == ShipyardClient.InteractTool.HAND) {
            if (mc.player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem) {
                event.setCanceled(true);
                ShipyardClient.showToast("交互模式下不可放置方块（主手请勿持方块）");
                return;
            }
            if (target != null && !mc.level.getBlockState(target).isAir()) {
                ShipyardClient.triggerInteractPulse();
            }
            return;
        }

        // 其余 5 件专属工具均拦截原版放置/默认交互，改走造船厂交互通道
        event.setCanceled(true);
        event.setSwingHand(false);
        if (target == null || mc.level.getBlockState(target).isAir()) {
            return;
        }
        mc.player.swing(InteractionHand.MAIN_HAND);
        boolean shift = mc.player.isShiftKeyDown();

        switch (tool) {
            case WIRE -> {
                if (shift) {
                    ShipyardClient.setWireAnchor(null);
                    ModNetwork.sendToServer(ShipyardInteractPacket.clearWires(target));
                    ShipyardClient.triggerInteractPulse();
                    playInteractClick(mc, 0.85F);
                } else {
                    BlockPos anchor = ShipyardClient.wireAnchor();
                    if (anchor == null) {
                        ShipyardClient.setWireAnchor(target);
                        ShipyardClient.triggerInteractPulse();
                        playInteractClick(mc, 1.15F);
                        ShipyardClient.showToast("连线起点已锁定，请右键目标设备（Shift+右键清空）");
                    } else {
                        if (!anchor.equals(target)) {
                            ModNetwork.sendToServer(new ShipyardWirePacket(anchor, target));
                            ShipyardClient.triggerInteractPulse();
                            playInteractClick(mc, 1.32F);
                            ShipyardClient.showToast("已发送设备连线/解绑请求");
                        }
                        ShipyardClient.setWireAnchor(null);
                    }
                }
            }
            case WRENCH -> {
                ModNetwork.sendToServer(shift
                        ? ShipyardInteractPacket.flipProp(target)
                        : ShipyardInteractPacket.rotateCw(target));
                ShipyardClient.triggerInteractPulse();
                playInteractClick(mc, shift ? 0.92F : 1.08F);
            }
            case TUNER -> {
                if (shift) {
                    ModNetwork.sendToServer(ShipyardInteractPacket.flipProp(target));
                    ShipyardClient.triggerInteractPulse();
                    playInteractClick(mc, 1.05F);
                } else {
                    ShipyardClient.triggerInteractPulse();
                    playInteractClick(mc, 1.20F);
                    mc.setScreen(new ShipyardBlockPropertyScreen(target));
                }
            }
            case PAINTER -> {
                net.minecraft.world.level.block.Block copiedBlock = ShipyardClient.copiedConfigBlock();
                CompoundTag copiedTag = ShipyardClient.copiedConfigTag();
                if (copiedBlock == null || copiedTag == null) {
                    ShipyardClient.showToast("请先左键吸取目标方块的属性或供电配置");
                    return;
                }
                if (mc.level.getBlockState(target).getBlock() != copiedBlock) {
                    ShipyardClient.showAlertToast("目标方块类型与已吸取的「" + ShipyardClient.copiedConfigLabel() + "」不同", true);
                    return;
                }
                ModNetwork.sendToServer(ShipyardInteractPacket.applyConfig(target, copiedTag));
                ShipyardClient.triggerInteractPulse();
                playInteractClick(mc, 1.26F);
            }
            case PROBE -> {
                runProbeAt(mc, target);
                ShipyardClient.triggerInteractPulse();
                playInteractClick(mc, 1.35F);
            }
            default -> {
            }
        }
    }

    private static void sampleBlockConfig(Minecraft mc) {
        ShipyardClient.updateFirstPersonTarget();
        BlockPos target = ShipyardClient.target();
        if (target == null || mc.level == null) {
            return;
        }
        BlockState state = mc.level.getBlockState(target);
        if (state.isAir()) {
            return;
        }
        CompoundTag payload = new CompoundTag();
        CompoundTag props = new CompoundTag();
        for (var prop : state.getProperties()) {
            String name = prop.getName();
            if (!ShipyardServer.isProtectedProperty(name)) {
                props.putString(name, propertyValueString(state, prop));
            }
        }
        payload.put("Props", props);
        var be = mc.level.getBlockEntity(target);
        String powerSuffix = "";
        if (be instanceof PowerConsumer pc && pc.powerBox() != null) {
            payload.put("PowerBox", NbtUtils.writeBlockPos(pc.powerBox()));
            powerSuffix = " + 供电绑定";
        }
        String label = state.getBlock().getName().getString();
        ShipyardClient.setCopiedConfig(state.getBlock(), payload, label);
        ShipyardClient.triggerInteractPulse();
        playInteractClick(mc, 1.42F);
        ShipyardClient.showToast("已吸取配置：" + label + powerSuffix);
    }

    private static void runProbeAt(Minecraft mc, BlockPos target) {
        if (mc.level == null) {
            return;
        }
        BlockState state = mc.level.getBlockState(target);
        String name = state.getBlock().getName().getString();
        var be = mc.level.getBlockEntity(target);
        StringBuilder detail = new StringBuilder();
        if (be instanceof PowerConsumer pc) {
            detail.append(pc.powerBox() != null ? "供电:已连 " + pc.powerBox().toShortString() : "供电:未接线");
        } else if (be instanceof TurretStationBlockEntity ts) {
            detail.append(ts.turretPos() != null ? "炮塔:已绑 " + ts.turretPos().toShortString() : "炮塔:未绑定");
        } else if (be instanceof JunctionBoxBlockEntity) {
            detail.append("类型:配电接线盒");
        } else {
            detail.append("坐标:").append(target.toShortString());
        }

        BlockPos nearestLeak = null;
        double bestDist = Double.MAX_VALUE;
        ShipyardStatusPacket st = ShipyardClient.status();
        if (st != null) {
            if (!st.leakPos().isEmpty()) {
                for (BlockPos lp : st.leakPos()) {
                    double d = lp.distSqr(target);
                    if (d < bestDist) {
                        bestDist = d;
                        nearestLeak = lp;
                    }
                }
                detail.append(" · 船体漏水:").append(st.leakPos().size()).append("处");
                if (nearestLeak != null) {
                    detail.append(" (最近 ").append(Math.round(Math.sqrt(bestDist))).append("m)");
                }
            } else {
                detail.append(" · 水密:正常");
            }
        }
        ShipyardClient.setProbeResult(target, name, detail.toString(), nearestLeak);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String propertyValueString(BlockState state,
                                                                       net.minecraft.world.level.block.state.properties.Property<T> prop) {
        return prop.getName(state.getValue(prop));
    }

    private static void playInteractClick(Minecraft mc, float pitch) {
        if (mc.getSoundManager() != null) {
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.get(), pitch, 0.16F));
        }
    }

    private static void playPlaceSound(Minecraft mc, BlockPos pos, BlockState state) {
        if (mc.level == null || pos == null || state == null) {
            return;
        }
        var sound = state.getSoundType();
        mc.level.playLocalSound(pos, sound.getPlaceSound(),
                net.minecraft.sounds.SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) * 0.5F, sound.getPitch() * 0.82F, false);
    }

    private static void playBreakSound(Minecraft mc, BlockPos pos, BlockState state) {
        if (mc.level == null || pos == null || state == null) {
            return;
        }
        var sound = state.getSoundType();
        mc.level.playLocalSound(pos, sound.getBreakSound(),
                net.minecraft.sounds.SoundSource.BLOCKS,
                (sound.getVolume() + 1.0F) * 0.45F, sound.getPitch() * 0.85F, false);
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        if (ShipyardTransitionOverlay.isActive() || ShipyardLaunchOverlay.isBlockingTitleInput()) {
            event.setCanceled(true);
            return;
        }
        if (!ShipyardClient.firstPersonActive()) {
            return;
        }
        event.setCanceled(true);
        int dir = event.getScrollDelta() > 0 ? -1 : 1;
        if (Screen.hasControlDown()) {
            ShipyardClient.adjustFpParam(event.getScrollDelta() > 0 ? 1 : -1);
        } else if (!ShipyardClient.firstPersonBuildMode()) {
            ShipyardClient.stepInteractTool(dir);
        } else if (Screen.hasAltDown()) {
            altUsedWithScroll = true;
            ShipyardClient.cycleSelectedEntry(dir);
        } else {
            ShipyardClient.stepHotbarSlot(dir);
        }
    }

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (ShipyardTransitionOverlay.isActive()) {
            if (event.getKey() == GLFW.GLFW_KEY_ESCAPE
                    && event.getAction() == GLFW.GLFW_PRESS
                    && ShipyardTransitionOverlay.canEscCancel()) {
                ShipyardTransitionOverlay.cancel();
            }
            return;
        }
        if (!ShipyardClient.firstPersonActive()) {
            altHeld = false;
            return;
        }
        int key = event.getKey();
        if (key == GLFW.GLFW_KEY_LEFT_ALT || key == GLFW.GLFW_KEY_RIGHT_ALT) {
            if (event.getAction() == GLFW.GLFW_PRESS) {
                altHeld = true;
                altUsedWithScroll = false;
            } else if (event.getAction() == GLFW.GLFW_RELEASE) {
                if (altHeld && !altUsedWithScroll) {
                    ShipyardClient.toggleHotbarSet();
                }
                altHeld = false;
                altUsedWithScroll = false;
            }
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        if (Screen.hasControlDown() && key == GLFW.GLFW_KEY_Z) {
            boolean redo = Screen.hasShiftDown();
            ModNetwork.sendToServer(redo ? ShipyardEditPacket.redo() : ShipyardEditPacket.undo());
            ShipyardClient.showToast(redo ? "已重做" : "已撤销");
            return;
        }
        if (Screen.hasControlDown() && key == GLFW.GLFW_KEY_Y) {
            ModNetwork.sendToServer(ShipyardEditPacket.redo());
            ShipyardClient.showToast("已重做");
            return;
        }
        if (!Screen.hasControlDown() && !Screen.hasAltDown()
                && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            if (!ShipyardClient.firstPersonBuildMode()) {
                int idx = key - GLFW.GLFW_KEY_1;
                if (idx < ShipyardClient.InteractTool.values().length) {
                    ShipyardClient.selectInteractTool(idx);
                }
            } else {
                ShipyardClient.selectHotbarSlot(key - GLFW.GLFW_KEY_1);
            }
            return;
        }
        // 长按 G 键弹出第一人称圆形工具轮盘（拖到扇区松手即刻切换）
        if (!Screen.hasControlDown() && !Screen.hasAltDown()
                && ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_GRID, key)) {
            Minecraft.getInstance().setScreen(new ShipyardFpToolWheelScreen(true));
            return;
        }
        // Z 键（非 Ctrl）：一键切换延展法杖（Construction Wand）
        if (!Screen.hasControlDown() && !Screen.hasAltDown() && key == GLFW.GLFW_KEY_Z) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.WAND_EXTRUDE);
            return;
        }
        if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.MIRROR, key)) {
            if (Screen.hasShiftDown()) {
                ShipyardClient.updateFirstPersonTarget();
                ShipyardClient.pickMirrorCenterFromTarget();
            } else {
                ShipyardClient.cycleMirror();
                ShipyardClient.showToast("对称镜像：" + mirrorLabel());
            }
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_SINGLE, key)) {
            ShipyardClient.setFpTool(ShipyardClient.FpTool.SINGLE);
            ShipyardClient.showToast("已切回单块建造");
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_FILL, key)) {
            if (Screen.hasShiftDown()) {
                ShipyardClient.toggleFirstPersonBuildMode();
            } else {
                selectFpToolOrToggleSingle(ShipyardClient.FpTool.BOX_FILL);
            }
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_HOLLOW, key)) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.BOX_HOLLOW);
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_LINE, key)) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.LINE);
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_REPLACE, key)) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.REPLACE_BRUSH);
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_ERASE, key)) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.BOX_ERASE);
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOOL_WIRE, key)) {
            selectFpToolOrToggleSingle(ShipyardClient.FpTool.WIRE);
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_DIAGNOSTICS, key)) {
            ShipyardClient.toggleDiagnostics();
            ShipyardClient.showToast("问题诊断高亮：" + (ShipyardClient.showDiagnostics() ? "开启" : "关闭"));
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.TOGGLE_COMPARTMENTS, key)) {
            ShipyardClient.toggleCompartments();
            ShipyardClient.showToast("舱室分区着色：" + (ShipyardClient.showCompartments() ? "开启" : "关闭"));
        } else if (ShipyardKeybinds.matches(ShipyardKeybinds.Action.FOCUS_ISSUE, key)) {
            ShipyardClient.teleportToNextIssue();
        }
    }

    private static void selectFpToolOrToggleSingle(ShipyardClient.FpTool tool) {
        if (ShipyardClient.firstPersonBuildMode() && ShipyardClient.fpTool() == tool) {
            ShipyardClient.setFpTool(ShipyardClient.FpTool.SINGLE);
            ShipyardClient.showToast("已切回单块建造");
        } else {
            ShipyardClient.setFpTool(tool);
            ShipyardClient.showToast("第一人称工具：" + tool.label + "（" + tool.desc + "）");
        }
    }

    private static String mirrorLabel() {
        return switch (ShipyardClient.mirrorAxis()) {
            case ShipyardShapes.MIRROR_X -> "X 轴";
            case ShipyardShapes.MIRROR_Z -> "Z 轴";
            default -> "关";
        };
    }

    private static void renderHud(GuiGraphics g, int screenW, int screenH) {
        if (!ShipyardClient.firstPersonActive()) {
            return;
        }
        long now = System.currentTimeMillis();
        float enterT = ShipyardAnim.easeOutCubic((now - fpEnteredAtMs) / 150.0F);
        boolean build = ShipyardClient.firstPersonBuildMode();
        long exitElapsed = now - editorExitPulseMs;
        long modeElapsed = now - ShipyardClient.modeSwitchMs();
        long pulseElapsed = (modeElapsed >= 0L && modeElapsed < 180L) ? modeElapsed : exitElapsed;
        if (pulseElapsed >= 0L && pulseElapsed < 180L) {
            float p = 1.0F - ShipyardAnim.easeOutCubic(pulseElapsed / 180.0F);
            int edgeCol = ShipyardAnim.withAlpha(build ? 0x366FD3FF : 0x4434C8AD, p);
            g.fill(0, 0, screenW, 2, edgeCol);
            g.fill(0, screenH - 2, screenW, screenH, edgeCol);
            g.fill(0, 2, 2, screenH - 2, edgeCol);
            g.fill(screenW - 2, 2, screenW, screenH - 2, edgeCol);
        }
        if (enterT < 0.999F) {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            ShipyardAnim.setShaderAlpha(enterT);
        }
        int topSlideY = -Math.round((1.0F - enterT) * 6.0F);
        int botSlideY = Math.round((1.0F - enterT) * 10.0F);
        g.pose().pushPose();
        g.pose().translate(0.0F, topSlideY, 0.0F);

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;

        ShipyardClient.FpTool fp = ShipyardClient.fpTool();
        ShipyardClient.InteractTool it = ShipyardClient.interactTool();
        String modeTag = build ? fp.label : "交互 · " + it.label;
        int modeColor = build ? fp.color : it.color;

        ShipyardPalette.Entry entry = ShipyardClient.selectedEntry();
        String blockName = entry == null ? "未选方块" : entry.name();
        StringBuilder infoSb = new StringBuilder();
        if (build) {
            infoSb.append(ShipyardClient.fpParamBadge());
            if (ShipyardClient.fpAirPlace()) {
                infoSb.append(" · 凌空");
            }
            infoSb.append(" · 镜:").append(mirrorLabel());
            if (ShipyardClient.dragActive()) {
                BlockPos a = ShipyardClient.dragAnchor();
                BlockPos b = ShipyardClient.dragCurrent();
                long cnt = ShipyardShapes.estimateCount(a, b, ShipyardClient.dragMode());
                int dx = Math.abs(b.getX() - a.getX()) + 1;
                int dy = Math.abs(b.getY() - a.getY()) + 1;
                int dz = Math.abs(b.getZ() - a.getZ()) + 1;
                infoSb.append(" · ").append(dx).append("×").append(dy).append("×").append(dz)
                        .append("(").append(cnt).append("格)");
            } else if (fp == ShipyardClient.FpTool.WAND_EXTRUDE) {
                int n = ShipyardClient.firstPersonWandPreview().size();
                if (n > 0) {
                    infoSb.append(" · 预览").append(n).append("格");
                }
            } else if (fp == ShipyardClient.FpTool.REPLACE_BRUSH) {
                int n = ShipyardClient.firstPersonReplacePreview().size();
                if (n > 0) {
                    infoSb.append(" · 匹配").append(n).append("格");
                }
            }
        } else {
            infoSb.append(it.desc);
        }
        String info = infoSb.toString();

        ShipyardStatusPacket st = ShipyardClient.status();
        String statusTxt = "";
        int statusColor = 0xFF7BE38B;
        if (st != null) {
            int ok = (int) st.requirements().stream()
                    .filter(r -> r.state() == ShipyardValidator.State.OK).count();
            int total = Math.max(1, st.requirements().size());
            statusTxt = ok + "/" + total + "就绪";
            if (!st.leakPos().isEmpty()) {
                statusTxt += " · " + st.leakPos().size() + "漏水";
                statusColor = 0xFFE6B85C;
            } else if (ok < total) {
                statusColor = 0xFFE6B85C;
            }
        }

        // 顶部紧凑状态栏
        int tagW = font.width(modeTag) + 12;
        int blockW = build ? ((entry != null ? 18 : 0) + font.width(blockName) + 8) : 20;
        int infoW = font.width(info) + 12;
        int statW = statusTxt.isEmpty() ? 0 : font.width(statusTxt) + 12;
        int barW = tagW + blockW + infoW + statW + 12;
        int x0 = (screenW - barW) / 2;
        int y0 = 6;
        int barH = 22;

        g.fill(x0, y0, x0 + barW, y0 + barH, build ? 0xCC0E1314 : 0xD40A1619);
        frame(g, x0, y0, barW, barH, build ? 0xFF2B3838 : 0xFF285852);

        int x = x0 + 4;
        g.fill(x, y0 + 3, x + tagW, y0 + barH - 3, modeColor);
        g.drawCenteredString(font, modeTag, x + tagW / 2, y0 + 7, 0xFF111314);
        x += tagW + 6;

        if (build) {
            if (entry != null) {
                g.renderItem(entry.icon(), x, y0 + 3);
                x += 18;
            }
            g.drawString(font, blockName, x, y0 + 7, 0xFFEAEFE9, false);
            x += font.width(blockName) + 10;
        } else {
            g.blit(it.iconTexture, x, y0 + 3, 0, 0, 16, 16, 16, 16);
            x += 20;
        }

        g.drawString(font, info, x, y0 + 7, 0xFFACB8B2, false);
        x += font.width(info) + 10;

        if (!statusTxt.isEmpty()) {
            g.drawString(font, statusTxt, x, y0 + 7, statusColor, false);
        }

        String hints = !build
                ? "滚轮 / 1-6 切工具 · 禁止破坏与放置 · Ctrl+Z撤销 · Shift+B切建造 · Tab上帝"
                : (ShipyardClient.dragActive()
                ? "右键确认 " + fp.label + " · 左键取消起点 · Ctrl+滚轮调射程 · Ctrl+Z撤销"
                : "长按" + ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_GRID)
                + "轮盘 · Alt切双快捷栏 · Ctrl+滚轮调参数 · E方块库 · Tab上帝");
        int hw = font.width(hints) + 14;
        int hx = (screenW - hw) / 2;
        int hy = y0 + barH + 3;
        g.fill(hx, hy, hx + hw, hy + 13, 0x990B1012);
        g.drawCenteredString(font, hints, screenW / 2, hy + 3, 0xFF8DA09A);

        String toast = ShipyardClient.activeToast();
        ShipyardValidator.Requirement tracked = ShipyardClient.trackedRequirement();
        int extraY = hy + 17;
        if (tracked != null) {
            String tMsg = "◎ 正在跟踪：" + tracked.detail() + "（按 E 查看◎满足条件方块）";
            int tw = font.width(tMsg) + 18;
            int tx = (screenW - tw) / 2;
            g.fill(tx, extraY, tx + tw, extraY + 15, 0xDC141812);
            frame(g, tx, extraY, tw, 15, 0xFFFFD24C);
            g.drawCenteredString(font, tMsg, screenW / 2, extraY + 4, 0xFFFFE57A);
            extraY += 18;
        }
        if (!toast.isEmpty()) {
            boolean err = ShipyardClient.isToastError();
            String disp = (err ? "⚠ " : "") + toast;
            int tw = font.width(disp) + 18;
            int tx = (screenW - tw) / 2;
            g.fill(tx, extraY, tx + tw, extraY + 16, err ? 0xEE261113 : 0xDC0F181C);
            frame(g, tx, extraY, tw, 16, err ? 0xFFFF5E4D : 0xFF6FD3FF);
            g.drawCenteredString(font, disp, screenW / 2, extraY + 4, err ? 0xFFFFD8D2 : 0xFF6FD3FF);
        }

        g.pose().popPose();

        // 底部快捷栏：建造模式 9 格方块栏 / 交互模式 6 格专属工具坞
        g.pose().pushPose();
        g.pose().translate(0.0F, botSlideY, 0.0F);
        if (build) {
            renderShipyardHotbar(g, font, screenW, screenH, entry);
        } else {
            renderInteractHotbar(g, font, screenW, screenH, now);
        }
        g.pose().popPose();
        if (!build) {
            renderProbeCard(g, font, screenW, screenH, now);
        }
        if (enterT < 0.999F) {
            ShipyardAnim.resetShaderColor();
        }
    }

    private static void renderInteractHotbar(GuiGraphics g, Font font, int screenW, int screenH, long now) {
        float dt = lastHudMs == 0L ? 0.016F : Math.max(0.001F, Math.min(0.06F, (now - lastHudMs) / 1000.0F));
        lastHudMs = now;
        ShipyardClient.InteractTool[] tools = ShipyardClient.InteractTool.values();
        ShipyardClient.InteractTool cur = ShipyardClient.interactTool();
        float glideRate = 1.0F - (float) Math.exp(-dt * 24.0F);
        smoothInteractSlot += (cur.ordinal() - smoothInteractSlot) * glideRate;

        // 切入交互模式时的底部弹性上滑动画
        float modeT = Math.min(1.0F, (now - ShipyardClient.modeSwitchMs()) / 240.0F);
        float modeEase = modeT < 1.0F ? ShipyardAnim.easeOutBack(modeT) : 1.0F;
        int dockOffsetY = Math.round((1.0F - modeEase) * 14.0F);

        int slotSize = 28;
        int gap = 4;
        int count = tools.length;
        int totalW = count * slotSize + (count - 1) * gap;
        int startX = (screenW - totalW) / 2;
        int y = screenH - slotSize - 8 + dockOffsetY;

        // 工具切换横幅动画
        float swT = Math.min(1.0F, (now - ShipyardClient.interactToolSwitchMs()) / 200.0F);
        float swEase = ShipyardAnim.easeOutCubic(swT);
        int titleY = y - 18 + Math.round((1.0F - swEase) * 4.0F);
        String title = cur.label + "  ·  " + cur.desc;
        int tw = font.width(title) + 18;
        int tx = (screenW - tw) / 2;
        g.fill(tx, titleY, tx + tw, titleY + 14, 0xCC0A1518);
        frame(g, tx, titleY, tw, 14, ShipyardAnim.withAlpha(cur.color, 0.78F));
        g.drawCenteredString(font, title, screenW / 2, titleY + 3, 0xFFEAF7FF);

        // 左侧模式切换徽章：[Shift+B] 切回建造
        String backTxt = "Shift+B 建造";
        int backW = font.width(backTxt) + 12;
        int backX = startX - 8 - backW - 6;
        int dockH = slotSize + 8;
        int dockY = y - 4;
        g.fill(backX, dockY + 4, backX + backW, dockY + dockH - 4, 0xCC0D181B);
        frame(g, backX, dockY + 4, backW, dockH - 8, 0xFF2B4C52);
        g.drawCenteredString(font, backTxt, backX + backW / 2, dockY + (dockH - 8) / 2, 0xFF9AC2C9);

        // 交互工具坞主底板（带极光青绿顶部光带）
        g.fill(startX - 6, dockY, startX + totalW + 6, dockY + dockH, 0xDE091215);
        frame(g, startX - 6, dockY, totalW + 12, dockH, 0xFF24494E);
        g.fill(startX - 4, dockY, startX + totalW + 4, dockY + 2, 0xFF34C8AD);

        long pulseElapsed = now - ShipyardClient.interactActionPulseMs();
        float actionPulse = (pulseElapsed >= 0L && pulseElapsed < 260L)
                ? 1.0F - ShipyardAnim.easeOutCubic(pulseElapsed / 260.0F)
                : 0.0F;

        for (int i = 0; i < count; i++) {
            ShipyardClient.InteractTool t = tools[i];
            int sx = startX + i * (slotSize + gap);
            boolean active = i == cur.ordinal();
            float lift = active ? 3.0F : 0.0F;
            float bounce = active && swT < 1.0F ? (float) Math.sin(swT * Math.PI) * 3.5F : 0.0F;
            int sy = y - Math.round(lift + bounce);

            g.fill(sx, sy, sx + slotSize, sy + slotSize,
                    active ? ShipyardAnim.withAlpha(t.color, 0.18F) : 0xD8111B1E);
            if (i == ShipyardClient.interactActionSlot() && actionPulse > 0.02F) {
                g.fill(sx, sy, sx + slotSize, sy + slotSize,
                        ShipyardAnim.withAlpha(t.color, 0.35F * actionPulse));
            }
            frame(g, sx, sy, slotSize, slotSize, active ? t.color : 0xFF233A3F);
            g.blit(t.iconTexture, sx + 4, sy + 4, 0, 0, 20, 20, 20, 20);
            g.drawString(font, t.keyHint, sx + 2, sy + 2, active ? t.color : 0xFF6B858C, false);
        }

        // 平滑滑动高亮框与底部光条
        int glideX = Math.round(startX + smoothInteractSlot * (slotSize + gap));
        int glideY = y - 3;
        frame(g, glideX, glideY, slotSize, slotSize, cur.color);
        g.fill(glideX + 3, glideY + slotSize - 2, glideX + slotSize - 3, glideY + slotSize, cur.color);

        // 右侧附加状态徽章（连线起点 / 吸管样本）
        String extra = "";
        int extraCol = 0xFF6FD3FF;
        if (cur == ShipyardClient.InteractTool.WIRE && ShipyardClient.wireAnchor() != null) {
            extra = "起点已锁定";
            extraCol = 0xFF6FD3FF;
        } else if (cur == ShipyardClient.InteractTool.PAINTER && !ShipyardClient.copiedConfigLabel().isEmpty()) {
            extra = "样本: " + font.plainSubstrByWidth(ShipyardClient.copiedConfigLabel(), 56);
            extraCol = 0xFFB87EFF;
        }
        if (!extra.isEmpty()) {
            int ex = startX + totalW + 12;
            int ew = font.width(extra) + 12;
            g.fill(ex, dockY + 4, ex + ew, dockY + dockH - 4, 0xCC0D181B);
            frame(g, ex, dockY + 4, ew, dockH - 8, extraCol);
            g.drawCenteredString(font, extra, ex + ew / 2, dockY + (dockH - 8) / 2, extraCol);
        }
    }

    private static void renderProbeCard(GuiGraphics g, Font font, int screenW, int screenH, long now) {
        long remain = ShipyardClient.probeUntilMs() - now;
        if (remain <= 0L || ShipyardClient.probeTitle().isEmpty()) {
            return;
        }
        float alpha = remain < 350L ? ShipyardAnim.clamp01(remain / 350.0F) : 1.0F;
        String t1 = "◎ 探针读数：" + ShipyardClient.probeTitle();
        String t2 = ShipyardClient.probeDetail();
        int bw = Math.max(font.width(t1), font.width(t2)) + 16;
        int bh = 30;
        int bx = Math.max(8, Math.min(screenW - bw - 8, screenW / 2 + 16));
        int by = screenH / 2 - bh / 2;
        int accent = ShipyardClient.probeLeakPos() != null ? 0xFFF2A444 : 0xFF55D98C;
        g.fill(bx, by, bx + bw, by + bh, ShipyardAnim.withAlpha(0xE00A1417, alpha));
        frame(g, bx, by, bw, bh, ShipyardAnim.withAlpha(accent, 0.85F * alpha));
        g.drawString(font, t1, bx + 8, by + 5, ShipyardAnim.withAlpha(0xFFEAF7FF, alpha), false);
        g.drawString(font, t2, bx + 8, by + 17, ShipyardAnim.withAlpha(accent, alpha), false);
    }

    private static void renderShipyardHotbar(GuiGraphics g, Font font, int screenW, int screenH,
                                             ShipyardPalette.Entry activeEntry) {
        long now = System.currentTimeMillis();
        float dt = lastHudMs == 0L ? 0.016F : Math.max(0.001F, Math.min(0.06F, (now - lastHudMs) / 1000.0F));
        lastHudMs = now;
        float glideRate = 1.0F - (float) Math.exp(-dt * 24.0F);
        smoothSlotIndex += (ShipyardClient.hotbarSlot() - smoothSlotIndex) * glideRate;

        int slotSize = 24;
        int gap = 3;
        int totalW = ShipyardClient.HOTBAR_SIZE * slotSize + (ShipyardClient.HOTBAR_SIZE - 1) * gap;
        int startX = (screenW - totalW) / 2;
        int y = screenH - slotSize - 6;

        // 双套快捷栏切换平滑垂直滑入动画（约 190ms ease-out）
        float setSwitchT = Math.min(1.0F, (now - ShipyardClient.hotbarSetSwitchMs()) / 190.0F);
        float setEase = 1.0F - (1.0F - setSwitchT) * (1.0F - setSwitchT) * (1.0F - setSwitchT);
        int setSlideY = Math.round((1.0F - setEase) * 7.0F * ShipyardClient.hotbarSetSwitchDir());

        // 快捷栏上方当前方块名 + 套数 + E 键提示
        String label = (activeEntry != null ? activeEntry.name() : "空槽")
                + "  [套" + (ShipyardClient.hotbarSet() + 1) + "/2 · Alt]  [E] 方块库";
        int lw = font.width(label) + 14;
        int lx = (screenW - lw) / 2;
        g.fill(lx, y - 16, lx + lw, y - 3, 0xB80E1314);
        frame(g, lx, y - 16, lw, 13, 0xFF2B3838);
        g.drawCenteredString(font, label, screenW / 2, y - 13, 0xFFEAEFE9);

        // 物品栏左下角：当前第一人称快捷工具专属图标徽章（切换工具时弹性上浮）
        boolean build = ShipyardClient.firstPersonBuildMode();
        ShipyardClient.FpTool fp = ShipyardClient.fpTool();
        float toolPopT = Math.min(1.0F, (now - ShipyardClient.fpToolSwitchMs()) / 220.0F);
        float toolBounce = toolPopT < 1.0F ? (float) Math.sin(toolPopT * Math.PI) * 3.2F : 0.0F;
        int toolW = 30;
        int toolH = slotSize + 6;
        int toolX = startX - 4 - toolW - 5;
        int toolY = y - 3 - Math.round(toolBounce);
        int toolAccent = build ? fp.color : 0xFF7B8B9E;
        int toolBg = build ? ((toolAccent & 0x00FFFFFF) | 0x26000000) : 0xD4141A1D;
        g.fill(toolX, toolY, toolX + toolW, toolY + toolH, 0xDC0E1314);
        g.fill(toolX + 1, toolY + 1, toolX + toolW - 1, toolY + toolH - 1, toolBg);
        frame(g, toolX, toolY, toolW, toolH, toolAccent);
        g.fill(toolX + 2, toolY + toolH - 2, toolX + toolW - 2, toolY + toolH, toolAccent);
        ShipyardIcons.drawFpTool(g, fp, toolX + (toolW - 12) / 2, toolY + 5,
                build ? 0xFFFFFFFF : 0xFF8C9BA6, toolAccent);
        g.drawString(font, ShipyardKeybinds.label(ShipyardKeybinds.Action.TOGGLE_GRID),
                toolX + 2, toolY + 2, toolAccent, false);
        String miniTag = build ? shortToolParam(fp) : "漫游";
        g.drawCenteredString(font, miniTag, toolX + toolW / 2, toolY + toolH - 10, 0xFFD9E6E2);

        // 9 格工程快捷栏底板
        g.fill(startX - 4, y - 3, startX + totalW + 4, y + slotSize + 3, 0xD40E1314);
        frame(g, startX - 4, y - 3, totalW + 8, slotSize + 6, 0xFF2B3838);

        String trackedId = ShipyardClient.trackedRequirementId();
        int recBorder = ShipyardClient.trackedBorderColor();
        int recTop = ShipyardClient.trackedGlowTop();
        int recBot = ShipyardClient.trackedGlowBottom();
        for (int i = 0; i < ShipyardClient.HOTBAR_SIZE; i++) {
            int sx = startX + i * (slotSize + gap);
            boolean active = i == ShipyardClient.hotbarSlot();
            ShipyardPalette.Entry slotEntry = ShipyardClient.hotbarEntry(i);
            boolean rec = slotEntry != null && trackedId != null
                    && ShipyardPalette.satisfiesRequirement(slotEntry.state(), trackedId);
            g.fill(sx, y, sx + slotSize, y + slotSize, active ? 0x26F08A2C : 0xD8171F21);
            if (rec && !active) {
                g.fillGradient(sx, y, sx + slotSize, y + slotSize, recTop, recBot);
            }
            int border = rec && !active ? recBorder : 0xFF2E3D3E;
            frame(g, sx, y, slotSize, slotSize, border);
            if (slotEntry != null) {
                float popT = Math.min(1.0F, (now - ShipyardClient.hotbarSlotPopMs(i)) / 180.0F);
                int popY = popT < 1.0F ? -Math.round((float) Math.sin(popT * Math.PI) * 3.0F) : 0;
                g.renderItem(slotEntry.icon(), sx + 4, y + 4 + setSlideY + popY);
            }
            g.drawString(font, String.valueOf(i + 1), sx + 2, y + 2, active ? 0xFFF08A2C : 0xFF7D8B85, false);
            if (rec) {
                g.fill(sx + slotSize - 5, y + 2, sx + slotSize - 2, y + 5, recBorder);
            }
        }

        // 顺滑滑动的当前槽位高亮框
        int glideX = Math.round(startX + smoothSlotIndex * (slotSize + gap));
        g.fill(glideX, y, glideX + slotSize, y + slotSize, 0x2AF08A2C);
        frame(g, glideX, y, slotSize, slotSize, 0xFFF08A2C);
        g.fill(glideX + 2, y + slotSize - 2, glideX + slotSize - 2, y + slotSize, 0xFFF08A2C);

        // 物品栏右下角：双套快捷栏指示器（套1 / 套2 · Alt）
        int setX = startX + totalW + 4 + 5;
        int setW = 24;
        int setH = slotSize + 6;
        int setY = y - 3;
        int setFlash = setSwitchT < 1.0F
                ? ShipyardClient.lerpColor(0xFF6FD3FF, 0xFF2B3838, setEase)
                : 0xFF2B3838;
        g.fill(setX, setY, setX + setW, setY + setH, 0xD40E1314);
        frame(g, setX, setY, setW, setH, setFlash);
        int curSet = ShipyardClient.hotbarSet();
        for (int s = 0; s < ShipyardClient.HOTBAR_SETS; s++) {
            int sy = setY + 3 + s * 12;
            boolean isCur = s == curSet;
            g.fill(setX + 3, sy, setX + setW - 3, sy + 10, isCur ? 0x486FD3FF : 0x60171F21);
            frame(g, setX + 3, sy, setW - 6, 10, isCur ? 0xFF6FD3FF : 0xFF2E3D3E);
            g.drawCenteredString(font, s == 0 ? "I" : "II", setX + setW / 2, sy + 1,
                    isCur ? 0xFF6FD3FF : 0xFF7D8B85);
        }
    }

    private static String shortToolParam(ShipyardClient.FpTool fp) {
        if (fp == ShipyardClient.FpTool.WAND_EXTRUDE) {
            return "≤" + ShipyardClient.fpWandLimit();
        }
        if (fp == ShipyardClient.FpTool.REPLACE_BRUSH) {
            return ShipyardClient.fpReplaceSizeLabel();
        }
        return (int) ShipyardClient.fpReach() + "m";
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    @Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class OverlayRegistration {
        private OverlayRegistration() {
        }

        @SubscribeEvent
        public static void onRegisterOverlays(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("shipyard_first_person_hud",
                    (gui, graphics, partialTick, screenW, screenH) -> renderHud(graphics, screenW, screenH));
        }
    }
}
