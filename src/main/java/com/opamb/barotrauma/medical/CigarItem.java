package com.opamb.barotrauma.medical;

import com.opamb.barotrauma.network.CigarPacket;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;

public final class CigarItem extends Item {
    private static final int DURATION = 72000;

    public CigarItem() {
        super(new Properties().durability(CigarEffects.DURABILITY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(player.getItemInHand(hand));
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return DURATION;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !oldStack.is(newStack.getItem());
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remaining) {
        // Forge 在递减 remaining 前调用。
        int ticks = DURATION - remaining + 1;
        if (!(user instanceof ServerPlayer player) || !CigarEffects.consumeAt(ticks)) return;
        var medical = MedicalCapabilities.container(player);
        if (medical != null) medical.addMentalResistance(CigarEffects.RESISTANCE);
        ModNetwork.sendToPlayer(player, new CigarPacket(player.getId(), 0, player.getUsedItemHand()));
        // 固定每秒一点，不触发原版物品破碎音或耐久附魔。
        if (stack.getDamageValue() + 1 < stack.getMaxDamage()) {
            stack.setDamageValue(stack.getDamageValue() + 1);
        } else {
            exhale(player, ticks);
            stack.shrink(1);
            player.stopUsingItem();
            level.playSound(null, player.getX(), player.getEyeY(), player.getZ(),
                    SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.45f, 1.85f);
        }
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remaining) {
        if (user instanceof ServerPlayer player && !stack.isEmpty()) {
            exhale(player, DURATION - remaining);
        }
    }

    private static void exhale(ServerPlayer player, int ticks) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new CigarPacket(player.getId(), Math.max(1, ticks), player.getUsedItemHand()));
    }
}
