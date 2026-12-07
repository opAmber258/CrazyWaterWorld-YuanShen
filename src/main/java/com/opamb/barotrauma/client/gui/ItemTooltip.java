package com.opamb.barotrauma.client.gui;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.equipment.BagContainer;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.CrateContainer;
import com.opamb.barotrauma.item.CrateItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ItemTooltip {
    private static final int TEXT = 0xE4D9A7;
    private static final int EMPTY = 0xF56969;
    private static final int HALF = 0xF3A232;
    private static final int FULL = 0x60DE92;
    private static final int PADDING_X = 8;
    private static final int PADDING_Y = 5;
    private static final int MARGIN = 4;
    private static final int MAX_WIDTH = 240;
    private static final Set<String> CRATES_SHOWING_CONTENTS = Set.of(
            "metalcrate", "mediccrate", "chemicalcrate", "explosivecrate", "magneticsuspensioncrate");
    private static final Set<String> REPLACED_LINES = Set.of(
            "tooltip.barotrauma.plasma_cutter", "tooltip.barotrauma.welding_tool",
            "tooltip.barotrauma.diving_knife", "tooltip.barotrauma.oxygen_tank",
            "tooltip.barotrauma.crate_slots", "tooltip.barotrauma.crate_sealed",
            "gui.barotrauma.battery_cell.charge", "item.barotrauma.coilgun_ammo_box.shots");

    private ItemTooltip() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void build(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        List<Component> lines = event.getToolTip();
        if (!isModItem(stack) || lines.isEmpty()) {
            return;
        }

        MutableComponent title = lines.get(0).copy();
        title.setStyle(title.getStyle().withColor(0xFFFFFF).withItalic(stack.hasCustomHoverName()));
        if (stack.getMaxDamage() > 0 && stack.getDamageValue() > 0) {
            float condition = Mth.clamp(1.0F - (float) stack.getDamageValue() / stack.getMaxDamage(), 0, 1);
            int percent = (int) (100L * Math.max(0, stack.getMaxDamage() - stack.getDamageValue())
                    / stack.getMaxDamage());
            title.append(conditionText(percent, condition));
        }
        lines.set(0, title);

        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        String description = "tooltip.barotrauma.description." + id;
        boolean hasDescription = Language.getInstance().has(description);
        for (int i = lines.size() - 1; i >= 1; i--) {
            Component line = lines.get(i);
            if (line.getContents() instanceof TranslatableContents translation) {
                String key = translation.getKey();
                if (!event.getFlags().isAdvanced() && hasDescription && REPLACED_LINES.contains(key)) {
                    lines.remove(i);
                    continue;
                }
            }
            if (line.getStyle().getColor() == null || line.getStyle().getColor().getValue() == 0x555555
                    || line.getStyle().getColor().getValue() == 0xAAAAAA) {
                lines.set(i, line.copy().withStyle(s -> s.withColor(TEXT)));
            }
        }

        int index = 1;
        if (hasDescription) {
            lines.add(index++, Component.translatable(description).withStyle(s -> s.withColor(TEXT)));
        }
        Map<String, Integer> contents = contents(stack, id);
        for (var entry : contents.entrySet()) {
            String label = "    " + entry.getKey();
            if (entry.getValue() > 1) {
                label += " ×" + entry.getValue();
            }
            lines.add(index++, Component.literal(label).withStyle(s -> s.withColor(TEXT)));
        }
    }

    public static Component conditionText(int percent, float condition) {
        int color = condition < 0.5F
                ? lerpColor(condition * 2, EMPTY, HALF)
                : lerpColor((condition - 0.5F) * 2, HALF, FULL);
        return Component.translatable("tooltip.barotrauma.item_condition", percent)
                .withStyle(style -> style.withColor(color).withItalic(false));
    }

    private static int lerpColor(float fraction, int from, int to) {
        int red = Mth.lerpInt(fraction, from >> 16, to >> 16);
        int green = Mth.lerpInt(fraction, (from >> 8) & 255, (to >> 8) & 255);
        int blue = Mth.lerpInt(fraction, from & 255, to & 255);
        return red << 16 | green << 8 | blue;
    }

    private static Map<String, Integer> contents(ItemStack stack, String id) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        CompoundTag tag = stack.getTag();
        if (tag == null) {
            return counts;
        }
        if (CRATES_SHOWING_CONTENTS.contains(id) && stack.getItem() instanceof CrateItem crate) {
            CrateContainer container = new CrateContainer(stack, crate.capacity());
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                count(counts, container.getItem(slot));
            }
        }
        int bagCapacity = BagManager.capacityOf(stack);
        if (bagCapacity > 0) {
            BagContainer bag = new BagContainer();
            bag.bind(stack, bagCapacity);
            for (int slot = 0; slot < bag.capacity(); slot++) {
                count(counts, bag.getItem(slot));
            }
        }
        return counts;
    }

    private static void count(Map<String, Integer> counts, ItemStack entry) {
        if (!entry.isEmpty()) {
            counts.merge(entry.getHoverName().getString(), entry.getCount(), Integer::sum);
        }
    }

    @SubscribeEvent
    public static void wrap(RenderTooltipEvent.GatherComponents event) {
        if (isModItem(event.getItemStack())) {
            int available = Math.max(1, event.getScreenWidth() - 2 * (PADDING_X + MARGIN));
            int limit = Math.min(MAX_WIDTH, available);
            event.setMaxWidth(event.getMaxWidth() > 0 ? Math.min(limit, event.getMaxWidth()) : limit);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void draw(RenderTooltipEvent.Pre event) {
        if (!isModItem(event.getItemStack()) || event.getTooltipPositioner() != DefaultTooltipPositioner.INSTANCE
                || event.getComponents().isEmpty()) {
            return;
        }
        event.setCanceled(true);
        GuiGraphics graphics = event.getGraphics();
        Font font = event.getFont();
        List<ClientTooltipComponent> lines = event.getComponents();
        int width = lines.stream().mapToInt(line -> line.getWidth(font)).max().orElse(0) + 2 * PADDING_X;
        int height = lines.stream().mapToInt(ClientTooltipComponent::getHeight).sum() + 2 * PADDING_Y;
        Rect2i anchor = anchor(event);
        int x = anchor.getX() + anchor.getWidth();
        int y = anchor.getY() + anchor.getHeight();
        if (x + width > graphics.guiWidth() - MARGIN) {
            x = anchor.getX() - width;
        }
        if (y + height > graphics.guiHeight() - MARGIN) {
            y = anchor.getY() - height;
        }
        x = Mth.clamp(x, MARGIN, Math.max(MARGIN, graphics.guiWidth() - MARGIN - width));
        y = Mth.clamp(y, MARGIN, Math.max(MARGIN, graphics.guiHeight() - MARGIN - height));

        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, 0, 400);
            int right = x + width;
            int bottom = Math.min(y + height, graphics.guiHeight() - MARGIN);
            graphics.fill(x + 1, y, right - 1, bottom, 0xFF766E55);
            graphics.fill(x, y + 1, right, bottom - 1, 0xFF766E55);
            graphics.fill(x + 1, y + 1, right - 1, bottom - 1, 0xFF333025);
            graphics.fill(x + 2, y + 2, right - 2, bottom - 2, 0xFF0B0B09);
            int lineY = y + PADDING_Y;
            for (ClientTooltipComponent line : lines) {
                if (lineY + line.getHeight() > bottom - PADDING_Y) {
                    break;
                }
                line.renderText(font, x + PADDING_X, lineY, graphics.pose().last().pose(), graphics.bufferSource());
                line.renderImage(font, x + PADDING_X, lineY, graphics);
                lineY += line.getHeight();
            }
            graphics.flush();
        } finally {
            graphics.pose().popPose();
        }
    }


    private static Rect2i anchor(RenderTooltipEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen) {
            Slot slot = screen.getSlotUnderMouse();
            if (slot != null && slot.getItem() == event.getItemStack()) {
                if (screen instanceof ScaledContainerScreen<?> scaled) {
                    return scaled.tooltipAnchor(slot);
                }
                return new Rect2i(screen.getGuiLeft() + slot.x, screen.getGuiTop() + slot.y, 16, 16);
            }
        }
        return new Rect2i(event.getX(), event.getY() - 4, 10, 0);
    }

    private static boolean isModItem(ItemStack stack) {
        return !stack.isEmpty()
                && BarotraumaMod.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }
}
