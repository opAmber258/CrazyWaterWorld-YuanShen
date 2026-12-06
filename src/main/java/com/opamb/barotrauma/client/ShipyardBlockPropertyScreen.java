package com.opamb.barotrauma.client;

import com.opamb.barotrauma.blockentity.JunctionBoxBlockEntity;
import com.opamb.barotrauma.blockentity.TurretStationBlockEntity;
import com.opamb.barotrauma.client.gui.ScaledScreen;
import com.opamb.barotrauma.network.ModNetwork;
import com.opamb.barotrauma.network.ShipyardInteractPacket;
import com.opamb.barotrauma.ship.PowerConsumer;
import com.opamb.barotrauma.world.shipyard.ShipyardServer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;

/**
 * 交互模式「属性调节器」轻量浮窗（继承 ScaledScreen，右侧停靠不挡中央准星预览）：
 * 支持实时切换方块安全 BlockState 属性、快捷旋转/翻转及查看/清空设备连线。
 */
public final class ShipyardBlockPropertyScreen extends ScaledScreen {

    private record ChipButton(int x, int y, int w, int h, String label, boolean active,
                              int accent, Runnable onClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx <= x + w && my >= y && my <= y + h;
        }
    }

    private static final int CARD_X = 224;
    private static final int CARD_Y = 12;
    private static final int CARD_W = 210;
    private static final int CARD_H = 226;

    private final BlockPos targetPos;
    private final ShipyardAnim.Animator anim = new ShipyardAnim.Animator();
    private final List<ChipButton> buttons = new ArrayList<>();

    public ShipyardBlockPropertyScreen(BlockPos targetPos) {
        super(Component.literal("方块属性调节"), 446, 250);
        this.targetPos = targetPos.immutable();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void renderDesign(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        anim.beginFrame();
        buttons.clear();

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ShipyardClient.inShipyard()) {
            onClose();
            return;
        }
        BlockState state = mc.level.getBlockState(targetPos);
        if (state.isAir()) {
            onClose();
            return;
        }

        // 右侧半透明深海工业浮窗卡片
        g.fill(CARD_X, CARD_Y, CARD_X + CARD_W, CARD_Y + CARD_H, 0xE80C1417);
        int bd = 0xFF34C8AD;
        g.fill(CARD_X, CARD_Y, CARD_X + CARD_W, CARD_Y + 1, bd);
        g.fill(CARD_X, CARD_Y + CARD_H - 1, CARD_X + CARD_W, CARD_Y + CARD_H, bd);
        g.fill(CARD_X, CARD_Y, CARD_X + 1, CARD_Y + CARD_H, bd);
        g.fill(CARD_X + CARD_W - 1, CARD_Y, CARD_X + CARD_W, CARD_Y + CARD_H, bd);
        g.fill(CARD_X + 1, CARD_Y + 1, CARD_X + CARD_W - 1, CARD_Y + 22, 0xFF102229);

        // 标题栏：方块图标 + 名称 + 坐标 + 关闭按钮
        ItemStack icon = new ItemStack(state.getBlock().asItem());
        if (!icon.isEmpty()) {
            g.renderItem(icon, CARD_X + 6, CARD_Y + 3);
        }
        String name = font.plainSubstrByWidth(state.getBlock().getName().getString(), CARD_W - 56);
        g.drawString(font, name, CARD_X + 26, CARD_Y + 5, 0xFFEAF7FF, false);
        g.drawString(font, targetPos.toShortString(), CARD_X + 26, CARD_Y + 14, 0xFF7CA4AF, false);

        ChipButton closeBtn = new ChipButton(CARD_X + CARD_W - 22, CARD_Y + 4, 16, 14, "×",
                false, 0xFFFF6659, this::onClose);
        buttons.add(closeBtn);
        drawChip(g, closeBtn, mouseX, mouseY);

        int cy = CARD_Y + 28;
        int innerX = CARD_X + 8;
        int innerW = CARD_W - 16;

        // 1. 快捷朝向与翻转
        g.drawString(font, "朝向与翻转", innerX, cy, 0xFF8FB4BE, false);
        cy += 11;
        int bw3 = (innerW - 8) / 3;
        ChipButton cwBtn = new ChipButton(innerX, cy, bw3, 15, "↻ 顺时针", false, 0xFFF2A444, () -> {
            ModNetwork.sendToServer(ShipyardInteractPacket.rotateCw(targetPos));
            ShipyardClient.triggerInteractPulse();
        });
        ChipButton ccwBtn = new ChipButton(innerX + bw3 + 4, cy, bw3, 15, "↺ 逆时针", false, 0xFFF2A444, () -> {
            ModNetwork.sendToServer(ShipyardInteractPacket.rotateCcw(targetPos));
            ShipyardClient.triggerInteractPulse();
        });
        ChipButton flipBtn = new ChipButton(innerX + (bw3 + 4) * 2, cy, bw3, 15, "⇅ 翻转", false, 0xFF5AD4FF, () -> {
            ModNetwork.sendToServer(ShipyardInteractPacket.flipProp(targetPos));
            ShipyardClient.triggerInteractPulse();
        });
        buttons.add(cwBtn);
        buttons.add(ccwBtn);
        buttons.add(flipBtn);
        drawChip(g, cwBtn, mouseX, mouseY);
        drawChip(g, ccwBtn, mouseX, mouseY);
        drawChip(g, flipBtn, mouseX, mouseY);
        cy += 22;

        // 2. BlockState 安全属性列表
        g.drawString(font, "方块状态属性", innerX, cy, 0xFF8FB4BE, false);
        cy += 11;
        int propCount = 0;
        for (Property<?> prop : state.getProperties()) {
            String propName = prop.getName();
            if (ShipyardServer.isProtectedProperty(propName)) {
                continue;
            }
            if (cy + 26 > CARD_Y + CARD_H - 38) {
                break;
            }
            propCount++;
            String curVal = propertyValueName(state, prop);
            g.drawString(font, propName + ":", innerX, cy + 2, 0xFFB8CFD6, false);
            int vx = innerX + Math.min(54, font.width(propName + ": ") + 2);
            int rowY = cy;
            for (Object valObj : prop.getPossibleValues()) {
                String valName = valueName(prop, valObj);
                int cw = Math.max(24, font.width(valName) + 8);
                if (vx + cw > CARD_X + CARD_W - 8) {
                    vx = innerX + 8;
                    rowY += 16;
                    if (rowY + 18 > CARD_Y + CARD_H - 38) {
                        break;
                    }
                }
                boolean isCur = curVal.equals(valName);
                ChipButton chip = new ChipButton(vx, rowY, cw, 14, valName, isCur, 0xFF34C8AD, () -> {
                    ModNetwork.sendToServer(ShipyardInteractPacket.setProperty(targetPos, propName, valName));
                    ShipyardClient.triggerInteractPulse();
                });
                buttons.add(chip);
                drawChip(g, chip, mouseX, mouseY);
                vx += cw + 3;
            }
            cy = rowY + 18;
        }
        if (propCount == 0) {
            g.drawString(font, "（该方块无可调节的状态属性）", innerX, cy, 0xFF5D747C, false);
            cy += 14;
        }

        // 3. 底部设备连接信息与清空按钮
        int footerY = CARD_Y + CARD_H - 32;
        g.fill(innerX, footerY - 4, CARD_X + CARD_W - 8, footerY - 3, 0xFF20343B);
        BlockEntity be = mc.level.getBlockEntity(targetPos);
        String wireInfo = "无设备连接";
        boolean canClear = false;
        if (be instanceof PowerConsumer pc) {
            BlockPos box = pc.powerBox();
            wireInfo = box != null ? "供电接线盒: " + box.toShortString() : "供电: 未绑定";
            canClear = box != null;
        } else if (be instanceof TurretStationBlockEntity ts) {
            wireInfo = ts.turretPos() != null ? "绑定炮塔: " + ts.turretPos().toShortString() : "炮塔: 未绑定";
            canClear = ts.turretPos() != null;
        } else if (be instanceof JunctionBoxBlockEntity) {
            wireInfo = "接线盒（可清空全部输出）";
            canClear = true;
        }
        g.drawString(font, font.plainSubstrByWidth(wireInfo, innerW - 56), innerX, footerY + 3, 0xFF9EC4CF, false);
        if (canClear) {
            ChipButton clearBtn = new ChipButton(CARD_X + CARD_W - 60, footerY, 52, 15, "清空连线",
                    false, 0xFFFF6659, () -> {
                ModNetwork.sendToServer(ShipyardInteractPacket.clearWires(targetPos));
                ShipyardClient.triggerInteractPulse();
            });
            buttons.add(clearBtn);
            drawChip(g, clearBtn, mouseX, mouseY);
        }
        g.drawString(font, "Ctrl+Z 可撤销 · Esc 或点击外部关闭", innerX, CARD_Y + CARD_H - 12, 0xFF607B84, false);
    }

    private void drawChip(GuiGraphics g, ChipButton b, int mx, int my) {
        boolean hover = b.contains(mx, my);
        float hoverT = anim.trackKey(ShipyardAnim.Animator.chipKey(1, b.x, b.y, b.label), hover, 18.0F);
        ShipyardAnim.drawAnimatedChip(g, font, b.x, b.y, b.w, b.h, b.label, b.active, b.accent,
                0xD0152126, 0xE81C2E35, 0xFF133A36, 0xFF28424A, 0xFF4C7E8C, 0xFF9BB4BC,
                hoverT, 0.0F);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        double dx = designX(mx);
        double dy = designY(my);
        if (button != 0) {
            return super.mouseClicked(mx, my, button);
        }
        for (ChipButton b : buttons) {
            if (b.contains(dx, dy)) {
                b.onClick.run();
                return true;
            }
        }
        if (dx < CARD_X || dx > CARD_X + CARD_W || dy < CARD_Y || dy > CARD_Y + CARD_H) {
            onClose();
            return true;
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String propertyValueName(BlockState state, Property<T> prop) {
        return prop.getName(state.getValue(prop));
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String valueName(Property<T> prop, Object value) {
        return prop.getName((T) value);
    }
}
