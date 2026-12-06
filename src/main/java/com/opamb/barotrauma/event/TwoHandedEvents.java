package com.opamb.barotrauma.event;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.item.TwoHanded;
import com.opamb.barotrauma.registry.ModBlocks;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 抱着双手持物品时两只手都占着：不能用主手物品、不能攻击。
 *
 * <p><b>方块右键不拦</b>：抱着箱子照样要能开机器/舱门/柜子。以前这里一刀切取消
 * 所有方块交互，取消后原版会继续走"使用手上的物品"，于是点加工台反而打开了箱子
 * （货架因为有特判才正常）。</p>
 *
 * <p>服务端和客户端都会收到这些事件，两边一起取消，避免客户端先播动画。</p>
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TwoHandedEvents {

    private TwoHandedEvents() {
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (TwoHanded.isCarrying(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!TwoHanded.isCarrying(event.getEntity())) {
            return;
        }
        // 抱着箱子对空气右键，打开带箱格的物品栏。
        if (event.getItemStack().getItem() instanceof com.opamb.barotrauma.item.CrateItem crate
                && crate.capacity() > 0) {
            return;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        var state = event.getLevel().getBlockState(event.getPos());
        if (state.is(ModBlocks.CRATE_SHELF.get())
                && event.getUseBlock() == Event.Result.DEFAULT) {
            // Sneak-use with a held item normally bypasses blocks. On a rack it selects the top crate.
            event.setUseBlock(Event.Result.ALLOW);
        }
        if (!TwoHanded.isCarrying(event.getEntity())) {
            return;
        }
        // 方块交互放行（开机器/舱门/柜子），但主手物品的使用路径全部拒绝：
        // 焊接工具等不是 BlockItem，也会走 useOn。
        event.setUseItem(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (TwoHanded.isCarrying(player)) {
            event.setCanceled(true);
        }
    }
}
