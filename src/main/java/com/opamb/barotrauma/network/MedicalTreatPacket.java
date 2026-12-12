package com.opamb.barotrauma.network;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.medical.MedicalCapabilities;
import com.opamb.barotrauma.medical.MedicalItem;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.medical.affliction.Limb;
import com.opamb.barotrauma.medical.affliction.TreatmentSpec;
import com.opamb.barotrauma.medical.bridge.MedicalEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：在治疗面板里对某部位用药。
 *
 * <p>itemId 为空 = 使用主手的药品；否则在背包里查找指定药品（原作：从背包取药）。
 * 服务端校验（手持/背包有药、使用者未倒地、目标在线、距离 ≤ 6 格、倒地者只能由他人治疗）
 * 后按部位登记治疗并消耗物品。用药后面板保持打开（用户指令），并回发双方最新快照。</p>
 */
public record MedicalTreatPacket(UUID target, String limb, String itemId, boolean fromCarried) {

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(target);
        buf.writeUtf(limb, 32);
        buf.writeUtf(itemId, 128);
        buf.writeBoolean(fromCarried);
    }

    public static MedicalTreatPacket decode(FriendlyByteBuf buf) {
        return new MedicalTreatPacket(buf.readUUID(), buf.readUtf(32), buf.readUtf(128), buf.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer user = context.getSender();
            if (user == null || !user.isAlive() || user.isSpectator()) {
                return;
            }
            ServerPlayer targetPlayer = user.server.getPlayerList().getPlayer(target);
            if (targetPlayer == null) {
                user.displayClientMessage(Component.literal("目标不在线"), true);
                return;
            }
            if (targetPlayer.isDeadOrDying()) {
                user.displayClientMessage(Component.literal("目标已死亡"), true);
                return;
            }
            if (targetPlayer.isSpectator()) {
                user.displayClientMessage(Component.translatable("medical.barotrauma.patient_unavailable"), true);
                return;
            }
            if (targetPlayer != user && (targetPlayer.level() != user.level()
                    || user.distanceToSqr(targetPlayer) > MedicalRequestPacket.MAX_DISTANCE_SQUARED)) {
                user.displayClientMessage(Component.literal("距离太远"), true);
                return;
            }
            AfflictionContainer userContainer = MedicalCapabilities.container(user);
            if (userContainer == null
                    || userContainer.rawVitality(MedicalEvents.MAX_VITALITY) <= 0) {
                user.displayClientMessage(Component.literal("你重伤倒地，无法用药"), true);
                return;
            }
            AfflictionContainer targetContainer = MedicalCapabilities.container(targetPlayer);
            if (targetContainer == null) {
                return;
            }
            // 找药：fromCarried = 拖拽（消耗光标上的物品）；itemId 空 = 主手；否则主手优先，其次背包
            ItemStack stack;
            if (fromCarried) {
                stack = user.containerMenu.getCarried();
                if (!isItem(stack, itemId) || !(stack.getItem() instanceof MedicalItem)) {
                    return;
                }
            } else {
                stack = user.getMainHandItem();
                if (!itemId.isEmpty() && !isItem(stack, itemId)) {
                    stack = findInInventory(user, itemId);
                    if (stack.isEmpty()) {
                        user.displayClientMessage(Component.literal("背包里没有该药品"), true);
                        return;
                    }
                }
            }
            if (!(stack.getItem() instanceof MedicalItem medicalItem)) {
                return;
            }
            TreatmentSpec spec = medicalItem.spec();
            Limb chosenLimb = null;
            if (!"-".equals(limb)) {
                try {
                    chosenLimb = Limb.valueOf(limb);
                } catch (IllegalArgumentException e) {
                    user.displayClientMessage(Component.literal("无效的部位"), true);
                    return;
                }
            }
            if (targetPlayer != user && spec == TreatmentSpec.BANDAGE && chosenLimb == null) {
                user.displayClientMessage(Component.translatable("medical.barotrauma.select_bandage_limb"), true);
                return;
            }
            for (TreatmentSpec.Effect effect : spec.effects()) {
                targetContainer.applyTreatment(effect.type(),
                        effect.type().limbSpecific() ? chosenLimb : null,
                        effect.perSecond(), effect.seconds());
            }
            if (spec.multiUse()) {
                stack.hurtAndBreak(1, user, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
            } else {
                stack.shrink(1);
            }
            // 药品可能在装备背包里：直接改的是背包容器里的物品堆，写回物品 NBT。
            com.opamb.barotrauma.equipment.BagManager.commit(user);
            if (fromCarried) {
                user.containerMenu.broadcastChanges();
                BarotraumaMod.LOGGER.info("[medical] drag treatment tick={} user={} patient={} limb={} item={} cursorRemaining={}",
                        user.level().getGameTime(), user.getGameProfile().getName(), targetPlayer.getGameProfile().getName(),
                        chosenLimb, itemId, stack.getCount());
            }
            targetPlayer.displayClientMessage(Component.literal(
                    (targetPlayer == user ? "使用了 " : user.getName().getString() + " 为你使用了 ")
                            + spec.displayName()
                            + (chosenLimb == null ? "" : "（" + limbDisplayName(chosenLimb) + "）")), true);
            // The patient and the treating player can both have a panel open.
            MedicalSyncPacket.respondSnapshot(user, targetPlayer);
            if (targetPlayer != user) {
                MedicalSyncPacket.respondSnapshot(targetPlayer, targetPlayer);
            }
        });
        context.setPacketHandled(true);
    }

    private static boolean isItem(ItemStack stack, String itemId) {
        ResourceLocation key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key != null && key.toString().equals(itemId);
    }

    /** 在背包里找第一个匹配的药品堆。 */
    private static ItemStack findInInventory(ServerPlayer user, String itemId) {
        var inventory = user.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && isItem(stack, itemId)) {
                return stack;
            }
        }
        // 装备背包（工具带/背包）里的药品也允许使用。
        var bag = com.opamb.barotrauma.equipment.BagManager.container(user);
        for (int i = 0; i < bag.capacity(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && isItem(stack, itemId)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private static String limbDisplayName(Limb limb) {
        return switch (limb) {
            case HEAD -> "头部";
            case TORSO -> "胸部";
            case LEFT_ARM -> "左臂";
            case RIGHT_ARM -> "右臂";
            case LEFT_LEG -> "左腿";
            case RIGHT_LEG -> "右腿";
        };
    }
}
