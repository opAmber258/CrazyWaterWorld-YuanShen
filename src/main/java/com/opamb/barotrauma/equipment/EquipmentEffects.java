package com.opamb.barotrauma.equipment;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.registry.ModSounds;
import com.opamb.barotrauma.world.OceanEnvironment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * 装备系统的事件入口：
 *
 * <ul>
 *   <li>给每个玩家挂装备 Capability，并把腰带槽变化接到背包容器；</li>
 *   <li>死亡/换维度克隆时复制装备（装备不随死亡掉落）；</li>
 *   <li>登录时把旧存档的护甲/副手物品迁走；</li>
 *   <li>潜水服：内部氧气瓶供氧、低氧报警、陆上减速；</li>
 *   <li>每 tick 同步装备背包（工具带/背包）的绑定。</li>
 * </ul>
 *
 * <p>护甲减伤不在这里：原作没有"护甲点数"，头盔/防弹衣/潜水服是
 * {@link ArmorModifiers} 的按病症伤害倍率，由 {@code MedicalEvents}
 * 把伤害换算成病症时统一结算。</p>
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EquipmentEffects {

    private static final int LOW_BEEP_INTERVAL = 12;
    private static final int EMPTY_BEEP_INTERVAL = 8;
    /** 陆上减速：原作走 ×0.63 / 跑 ×0.53，这里取 ×0.6。 */
    private static final UUID SLOW_MODIFIER_ID =
            UUID.fromString("6f1d2a7e-7c83-4f5a-9d0c-2b8e4a6c1f37");
    private static final AttributeModifier SLOW_MODIFIER = new AttributeModifier(
            SLOW_MODIFIER_ID, "barotrauma.diving_suit", -0.4D,
            AttributeModifier.Operation.MULTIPLY_TOTAL);

    private EquipmentEffects() {
    }

    @SubscribeEvent
    public static void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event) {
        if (!(event.getObject() instanceof Player player)) {
            return;
        }
        // 菜单如果比 capability 先建，会留下一个 pending 容器；接管同一个实例。
        EquipmentInventory pending = EquipmentData.takePending(player);
        EquipmentInventory inventory = pending != null ? pending : new EquipmentInventory();
        // 腰带槽一换（背包/工具带）就立刻重绑，避免换包同 tick 点击丢东西。
        inventory.setBagListener(stack -> {
            if (!player.level().isClientSide) {
                BagManager.bindFromEquipment(player);
            }
        });
        EquipmentProvider provider = new EquipmentProvider(inventory);
        event.addCapability(new net.minecraft.resources.ResourceLocation(
                BarotraumaMod.MOD_ID, "equipment"), provider);
        // 注意：不要把 provider::invalidate 挂到 addListener 上。
        // PlayerEvent.Clone 的 reviveCaps() 只恢复 provider 的 valid 标志，
        // 不会复活已经 invalidate 的 LazyOptional；挂上去会导致死亡后读不到旧装备。
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        // 原实体的 capability 在 Clone 事件里默认已失效，先 revive 再读。
        event.getOriginal().reviveCaps();
        try {
            EquipmentInventory original = EquipmentData.getOrCreate(event.getOriginal());
            EquipmentInventory replacement = EquipmentData.getOrCreate(event.getEntity());
            replacement.copyFrom(original);
        } finally {
            event.getOriginal().invalidateCaps();
        }
        BagManager.bindFromEquipment(event.getEntity());
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            EquipmentData.migrateLegacy(player);
            BagManager.bindFromEquipment(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        BagManager.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide) {
            return;
        }
        Player player = event.player;
        // 背包绑定/潜水服减速每 tick 都要检查（状态变化要及时生效）。
        BagManager.bindFromEquipment(player);
        // 护甲渲染只需要"穿没穿/哪一套"：写进原版同步数据，客户端（含其他玩家视角）直接读。
        DivingSuitState.of(player).barotrauma$setWearingDivingSuit(EquipmentData.hasDivingSuit(player));
        DivingSuitState.of(player).barotrauma$setWearingGlassDivingSuit(EquipmentData.hasGlassDivingSuit(player));
        updateDivingSuitSlowdown(player);
        updateDivingSuitBeep(player);
        if (consumesSuitOxygenOnTick(player.tickCount)) updateDivingSuitOxygen(player);
    }

    /** 陆上减速：只在水面以上生效（原作潜水服只换行走/奔跑动画，游泳不减速）。 */
    private static void updateDivingSuitSlowdown(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        // 我们的大海是"空气海域"：isInWater() 在水里也是 false，必须同时问 OceanEnvironment。
        boolean submerged = player.isInWater()
                || player.isEyeInFluid(FluidTags.WATER)
                || OceanEnvironment.isOceanWaterAt(player.level(), player.getEyePosition());
        boolean shouldSlow = EquipmentData.hasDivingSuit(player)
                && !submerged
                && !player.getAbilities().flying
                && !player.isSpectator();
        if (shouldSlow) {
            if (!speed.hasModifier(SLOW_MODIFIER)) {
                speed.addTransientModifier(SLOW_MODIFIER);
            }
        } else if (speed.hasModifier(SLOW_MODIFIER)) {
            speed.removeModifier(SLOW_MODIFIER);
        }
    }

    /** 潜水服里是否有可用的氧气瓶（服务端/客户端都能算；供呼吸规则用）。 */
    public static boolean hasUsableSuitTank(Player player) {
        EquipmentInventory equipment = EquipmentData.get(player);
        if (equipment == null) {
            return false;
        }
        ItemStack suit = equipment.getStackInSlot(EquipmentSlotType.DIVING_SUIT);
        if (suit.isEmpty()) {
            return false;
        }
        ItemStack tank = ItemSubSlot.get(suit);
        return suitOxygenRemaining(tank) > 0;
    }

    /** FOV 修正用：当前是否挂着我们的潜水服减速。 */
    public static boolean hasDivingSuitSlowdown(Player player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        return speed != null && speed.hasModifier(SLOW_MODIFIER);
    }

    /**
     * 潜水服内部氧气瓶（照原作 {@code divinggear.xml}）：
     *
     * <p>氧气瓶 {@code OxygenAvailable="1000.0"} 让穿戴者能呼吸；
     * {@code <StatusEffect type="OnWearing" target="Contained" Condition="-0.3">} 在
     * 穿戴者 {@code NeedsAir} 时每秒扣 0.3 点 Condition（上限 200）。保留旧档的 300 点
     * 容量，相同百分比速率为 20 秒扣 9 点。耗气与穿戴者所在位置无关。</p>
     */
    static boolean consumesSuitOxygenOnTick(long tick) {
        return tick * 9 / 400 > (tick - 1) * 9 / 400;
    }

    private static void updateDivingSuitOxygen(Player player) {
        if (!needsSuitOxygen(player)) return;
        EquipmentInventory equipment = EquipmentData.getOrCreate(player);
        ItemStack suit = equipment.getStackInSlot(EquipmentSlotType.DIVING_SUIT);
        ItemStack tank = ItemSubSlot.get(suit);
        int remaining = suitOxygenRemaining(tank);
        if (remaining == 0) return;
        tank.setDamageValue(tank.getDamageValue() + 1);
        ItemSubSlot.set(suit, tank);
        equipment.setChanged();
        if (remaining == 1) {
            BarotraumaMod.LOGGER.debug("[diving-suit] exhausted player={} suit={} tank={} remaining=0 availableOxygen=0",
                    player.getScoreboardName(), suit.getHoverName().getString(), tank.getHoverName().getString());
        }
    }

    public static int suitOxygenRemaining(ItemStack tank) {
        return tank.is(EquipmentTags.OXYGEN_TANK)
                ? Math.max(0, tank.getMaxDamage() - tank.getDamageValue()) : 0;
    }

    private static boolean needsSuitOxygen(Player player) {
        return player.isAlive() && !player.isCreative() && !player.isSpectator()
                && !player.hasEffect(net.minecraft.world.effect.MobEffects.WATER_BREATHING);
    }

    private static void updateDivingSuitBeep(Player player) {
        if (!needsSuitOxygen(player) || !EquipmentData.hasDivingSuit(player)) return;
        ItemStack suit = EquipmentData.getStack(player, EquipmentSlotType.DIVING_SUIT);
        ItemStack tank = ItemSubSlot.get(suit);
        int left = suitOxygenRemaining(tank);
        boolean empty = left == 0;
        // 原作 Conditional condition="lt 5.0" 比较 200 点瓶的绝对 Condition。
        if ((empty || left * 40 < tank.getMaxDamage())
                && player.tickCount % (empty ? EMPTY_BEEP_INTERVAL : LOW_BEEP_INTERVAL) == 0) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    empty ? ModSounds.EMPTY_OXYGEN_BEEP.get() : ModSounds.LOW_OXYGEN_BEEP.get(),
                    SoundSource.PLAYERS, 0.7F, 1.0F);
        }
    }
}
