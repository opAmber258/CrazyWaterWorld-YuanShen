package com.opamb.barotrauma.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.List;

/** 统一的精神病实验入口；M1/M2 只控制本机画面与声音，不同步或写入世界。 */
public final class PsychosisEditorItem extends Item {
    public PsychosisEditorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isCreative() && !player.hasPermissions(2)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("psychosis.permission_denied"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) {
            if (player.isShiftKeyDown()) {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> com.opamb.barotrauma.client.psychosis.PsychosisClient.toggleMaster());
            } else {
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> com.opamb.barotrauma.client.psychosis.PsychosisEditorScreen.open());
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.barotrauma.psychosis_editor.controls").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.barotrauma.psychosis_editor.mute").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.barotrauma.psychosis_editor.scope").withStyle(ChatFormatting.DARK_GRAY));
    }
}
