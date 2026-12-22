package com.opamb.barotrauma.medical.bridge;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.equipment.ArmorModifiers;
import com.opamb.barotrauma.equipment.BagContainer;
import com.opamb.barotrauma.equipment.BagManager;
import com.opamb.barotrauma.equipment.CrateContainer;
import com.opamb.barotrauma.equipment.EquipmentData;
import com.opamb.barotrauma.item.CrateItem;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 服务端每秒按携带数量结算。只读随身物品，不扫描附近实体或打开的外部容器。 */
public final class CarriedRadiation {
    private static final TagKey<Item> RADIOACTIVE = TagKey.create(Registries.ITEM,
            new ResourceLocation(BarotraumaMod.MOD_ID, "radioactive"));
    private static final double PER_ITEM_PER_SECOND = 1.0D;

    private CarriedRadiation() {}

    public static void applySecond(Player player, AfflictionContainer patient) {
        // 主手就是选中的快捷栏格，副手也在 Inventory 中，不能再单独计数。
        int count = countIn(player.getInventory(), true);
        var equipment = EquipmentData.get(player);
        if (equipment != null) {
            count += countIn(equipment, true);
        }
        count += countStack(player.containerMenu.getCarried(), true);
        // 个人合成输入格不在 Inventory 内。跳过结果预览（0）和外部工作台。
        for (int slot = 1; slot <= 4; slot++) {
            count += countStack(player.inventoryMenu.getSlot(slot).getItem(), true);
        }
        if (count > 0) {
            double multiplier = ArmorModifiers.damageMultiplier(player, AfflictionType.RADIATION, null);
            patient.add(AfflictionType.RADIATION, null, count * PER_ITEM_PER_SECOND * multiplier);
        }
    }

    private static int countIn(Container container, boolean inspectContents) {
        int count = 0;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            count += countStack(container.getItem(slot), inspectContents);
        }
        return count;
    }

    private static int countStack(ItemStack stack, boolean inspectContents) {
        if (stack.isEmpty()) return 0;
        int count = stack.is(RADIOACTIVE) ? stack.getCount() : 0;
        // 背包、工具带和手提箱不允许嵌套。只读物品上的内容，避免同时统计菜单镜像。
        if (!inspectContents || !stack.hasTag()) return count;
        if (stack.getItem() instanceof CrateItem crate) {
            return count + countIn(new CrateContainer(stack, crate.capacity()), false);
        }
        int capacity = BagManager.capacityOf(stack);
        if (capacity > 0) {
            BagContainer bag = new BagContainer();
            bag.bind(stack, capacity);
            count += countIn(bag, false);
        }
        return count;
    }
}
