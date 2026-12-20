package com.opamb.barotrauma.medical.bridge;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.campaign.CampaignLobby;
import com.opamb.barotrauma.equipment.ArmorModifiers;
import com.opamb.barotrauma.medical.MedicalCapabilities;
import com.opamb.barotrauma.medical.MedicalDamageTypes;
import com.opamb.barotrauma.medical.MedicalItem;
import com.opamb.barotrauma.medical.MedicalProvider;
import com.opamb.barotrauma.medical.affliction.AfflictionContainer;
import com.opamb.barotrauma.medical.affliction.AfflictionType;
import com.opamb.barotrauma.medical.affliction.DamageConversions;
import com.opamb.barotrauma.network.MedicalSyncPacket;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 医疗系统的 Forge 总线桥接——**病症即血量**（2026-11-07 设计指令）。
 *
 * <p>原作语义（源码 CharacterHealth.CalculateVitality）：
 * {@code vitality = MaxVitality − Σ GetVitalityDecrease(affliction)}——
 * 血量是从病症实时算出来的，没有独立的扣血积分。因此：</p>
 * <ol>
 *   <li>取消原版 MC 对玩家的一切伤害结算（@{code setCanceled}），全部转成病症；
 *       未映射来源（生物/武器等）过渡期折算为躯干钝器伤——武器模块接入后替换。</li>
 *   <li>取消原版自然回血/药水治疗——治疗权归医疗系统（M2 的药品）。</li>
 *   <li>每秒推进强度自然变化 + 缺氧写入，然后把 vitality 镜像到 MC 心数
 *       （M3 换成专属 HUD）；vitality≤0 用 {@link MedicalDamageTypes#MEDICAL}
 *       伤害源结算死亡（转化器对该来源放行，防止死循环）。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MedicalEvents {

    private static final ResourceLocation MEDICAL_KEY =
            new ResourceLocation(BarotraumaMod.MOD_ID, "medical");

    /** 原作 vitality 满值（CharacterHealth 构造：vitality = 100.0f）。 */
    public static final double MAX_VITALITY = 100.0;

    /**
     * 原作 {@code CharacterHealth.UpdateOxygen}：可用氧不足时 {@code OxygenAmount} 每秒 -5，
     * 有可用氧时每秒 +10。{@code oxygenlow} 强度 = {@code 100 - OxygenAmount}，
     * 所以强度 100 = 氧气耗尽（开始扣活力），200 = 憋死上限。
     */
    private static final double OXYGEN_DRAIN_PER_SECOND = 5.0;
    private static final double OXYGEN_RECOVERY_PER_SECOND = 10.0;

    /** 每个玩家上次同步的签名（行+活力），变化才发包。 */
    private static final Map<UUID, String> lastSyncSignatures = new HashMap<>();

    /** 本模组确实施加过倒地效果的玩家；清理时只动自己加的效果。 */
    private static final Set<UUID> DOWNED_APPLIED = ConcurrentHashMap.newKeySet();

    private MedicalEvents() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        lastSyncSignatures.remove(id);
        DOWNED_APPLIED.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        lastSyncSignatures.clear();
        DOWNED_APPLIED.clear();
    }

    /** 世界加载时强制关闭自然回血 gamerule——本模组所有治疗归医疗系统（原作同款哲学）。 */
    @SubscribeEvent
    public static void onServerStarted(net.minecraftforge.event.server.ServerStartedEvent event) {
        var server = event.getServer();
        server.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_NATURAL_REGENERATION)
                .set(false, server);
        BarotraumaMod.LOGGER.info("[medical] 已关闭自然回血（gamerule naturalRegeneration=false）");
    }

    /** 给每个玩家挂上医疗容器（其他实体不挂）。 */
    @SubscribeEvent
    public static void onAttachCapabilities(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof Player) {
            event.addCapability(MEDICAL_KEY, new MedicalProvider());
        }
    }

    /**
     * 服务端每秒（每 20 tick）：缺氧写入 → 强度自然变化 → 生命状态机（正常/倒地/真死）。
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || event.player.level().isClientSide()) {
            return;
        }
        Player player = event.player;
        // 移除饱食度机制（用户指令 2026-11-07：原作潜渊症不吃东西）——
        // 饱食度锁满、饱和度锁 0：饥饿永不消耗、饱食度回血的驱动源彻底消失
        if (!player.isCreative() && !player.isSpectator()) {
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(0.0F);
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        // The dedicated lobby temporarily uses spectator mode. Keep the saved patient
        // state and pause treatment until the player rejoins the campaign.
        if (player instanceof ServerPlayer serverPlayer && CampaignLobby.waiting(serverPlayer)) {
            return;
        }
        if (player.isSpectator()
                || (player.isCreative() && !carriesMedicalDebugger(player))) {
            // 切创造/旁观 = 上帝模式：清空医疗状态并解除倒地效果，并回发快照
            //（修复“切创造无法恢复”：不清签名的话客户端缓存一直是倒地态）
            // 例外：身上带着医疗调试器（开发者工具）时不清理，否则调试面板每秒被重置一次。
            clearDownedEffects(player);
            AfflictionContainer c = MedicalCapabilities.container(player);
            if (c != null) {
                if (player.isCreative()) {
                    c.clearConditions();
                    c.tickSecond();
                } else {
                    c.clear();
                }
                if (player instanceof ServerPlayer serverPlayer) {
                    lastSyncSignatures.remove(serverPlayer.getUUID());
                    syncIfChanged(serverPlayer, c);
                }
            }
            return;
        }
        AfflictionContainer container = MedicalCapabilities.container(player);
        if (container == null) {
            return;
        }
        // 调试器安全阀：生存玩家（且无权限 2）已经无法再打开调试面板，
        // 残留的活力覆盖会把血条永远钉在调试值上，这里自动取消。
        if (container.vitalityOverride() != null
                && !player.isCreative() && !player.hasPermissions(2)) {
            container.clearVitalityOverride();
        }
        // 氧气模型（原作 CharacterHealth.UpdateOxygen）：不再用原版空气值/氧气条。
        // 可用氧 ≥ InsufficientOxygenThreshold(30) → oxygenlow 每秒 -10；不足 → +5。
        // 可用氧来自潜水服瓶/所在船舱室的氧气百分比/是否泡在海里。
        // 强度 100 时对应原作 OxygenAmount=0，开始按 50..200 档扣活力。
        double availableOxygen = com.opamb.barotrauma.ship.ShipBreathing.availableOxygen(player);
        container.addStrength(AfflictionType.OXYGEN_LOW, null,
                availableOxygen >= com.opamb.barotrauma.ship.ShipBreathing.INSUFFICIENT_OXYGEN
                        ? -OXYGEN_RECOVERY_PER_SECOND : OXYGEN_DRAIN_PER_SECOND);
        container.tickSecond();
        updateLifeState(player, container);
    }

    /**
     * 取消原版 MC 对玩家的伤害，全部转成病症（叠加的"立即掉血"语义由
     * 病症强度本身承担：强度上去了，vitality 立刻按公式下降——原作同款）。
     *
     * <p>用 LivingDamageEvent 而不是 LivingHurtEvent：它在护甲/附魔/抗性减伤之后触发，
     * 转换时拿到的就是最终伤害。护甲不再走原版点数，而是在换算成病症后按
     * {@link ArmorModifiers}（原作 {@code damagemodifier}）缩放；压力/环境持续伤害
     * 与原作一致，不吃这层倍率。</p>
     */
    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || player.level().isClientSide()) {
            return;
        }
        DamageSource source = event.getSource();
        // 自己的死亡结算放行；/kill、虚空等 bypass 类放行（保留调试与兜底手段）
        if (source.is(MedicalDamageTypes.MEDICAL)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        AfflictionContainer container = MedicalCapabilities.container(player);
        if (container == null) {
            return;
        }
        event.setCanceled(true);
        if (player.isDeadOrDying()) {
            return;
        }
        double amount = event.getAmount();
        List<DamageConversions.Application> plan = null;
        // 原作护甲只作用于"有来源的攻击"（Limb.AddDamage）；压力/环境/魔法兜底不吃护甲倍率。
        boolean armorApplies = false;
        if (source.is(DamageTypeTags.IS_FALL)) {
            plan = DamageConversions.fromFall(amount);
            armorApplies = true;
        } else if (source.is(DamageTypeTags.IS_FIRE)) {
            plan = List.of(DamageConversions.fromFire(amount, player.getRandom().nextDouble()));
            armorApplies = true;
        } else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            plan = DamageConversions.fromExplosion(amount, player.getRandom().nextDouble());
            armorApplies = true;
        } else if (source.is(DamageTypeTags.IS_DROWNING)) {
            // 缺氧已由憋气管线按秒写入（onPlayerTick），溺水伤害本身不再重复折算
        } else if (source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.WITHER)) {
            // 这些来源没有攻击者，但被取消的原版伤害必须转成病症，否则完全不掉血。
            // 非近战来源不出血（压力/凋零类原作无出血；持续伤害每秒掷骰会滚雪球）。
            plan = DamageConversions.fromBluntOnly(amount);
        } else if (source.is(MedicalDamageTypes.PRESSURE)) {
            // 深海挤压是 UnderwaterSurvival 的持续伤害；取消原版结算后必须转成病症。
            plan = DamageConversions.fromBluntOnly(amount);
        } else if (source.is(DamageTypes.INDIRECT_MAGIC)) {
            // 瞬间伤害药水（ThrownPotion）和唤魔者尖牙是魔法伤害，不是穿刺/咬击：
            // 必须先于投射物/攻击者分支拦下，否则会被当成箭或近战附加出血。
            plan = DamageConversions.fromBluntOnly(amount);
        } else if (source.getDirectEntity() instanceof Projectile projectile) {
            // limbByHeightRatio 的 0 = 头顶、1 = 脚底；实体高度比例是 0=脚、1=头，先反转。
            double heightRatio = 1.0 - (projectile.getY() - player.getY()) / player.getBbHeight();
            var look = player.getLookAngle();
            double leftDot = (projectile.getX() - player.getX()) * look.z
                    - (projectile.getZ() - player.getZ()) * look.x;
            plan = projectile instanceof com.opamb.barotrauma.entity.CoilgunBolt
                    ? DamageConversions.fromCoilgun(heightRatio, leftDot > 0.0)
                    : DamageConversions.fromProjectile(amount, heightRatio, leftDot > 0.0);
            armorApplies = true;
        } else if (source.getEntity() != null) {
            // 有攻击者的近战伤害：原作三件套过渡版（钝 + 概率出血；失血由出血推进自动产生；
            // 武器模块接入后按部位归属替换）
            plan = DamageConversions.fromGeneric(amount, player.getRandom().nextDouble());
            armorApplies = true;
        } else if (source.is(DamageTypes.STARVE) || source.is(DamageTypes.FREEZE)) {
            // 饥饿/冻伤：原版持续伤害，保持只取消、不转病症。
        } else {
            // 其余无主伤害（中毒/魔法等）兜底转成钝器伤，避免取消后完全不掉血。
            plan = DamageConversions.fromBluntOnly(amount);
            BarotraumaMod.LOGGER.debug("[medical] 未映射的无主伤害 {} 兜底转为钝器伤",
                    source.getMsgId());
        }
        if (plan != null) {
            apply(container, plan, armorApplies ? player : null);
            BarotraumaMod.LOGGER.debug("[medical] {} 受到 {}（{}）→ 注入 {} 条病症",
                    player.getName().getString(), source.getMsgId(), amount, plan.size());
        }
        updateLifeState(player, container);
    }

    /**
     * 非原版伤害源的直接命中（目前是炮塔）：原版 {@code Player#hurt} 在创造模式下
     * 会在事件前就拒绝，医疗转换器根本收不到 {@link LivingDamageEvent}。炮塔作为
     * 开发者测试武器需要能看到命中效果，因此由调用方确认“确实是创造模式拦截”后，
     * 直接按近战通用规则注入病症。
     *
     * <p>无敌效果等其它原版拒绝路径不在这里绕过——那是玩家/服务器自己开的无敌，
     * 应保留原版语义。只在服务端调用；目标没有医疗容器时返回 {@code false}。</p>
     */
    public static boolean applyDirectDamage(Player player, double amount) {
        if (player.level().isClientSide() || player.isDeadOrDying() || player.isSpectator()) {
            return false;
        }
        AfflictionContainer container = MedicalCapabilities.container(player);
        if (container == null) {
            return false;
        }
        List<DamageConversions.Application> plan =
                DamageConversions.fromGeneric(amount, player.getRandom().nextDouble());
        apply(container, plan, player);
        updateLifeState(player, container);
        return true;
    }

    /** 手持药品误点队友时，服务端也要阻止近战伤害。 */
    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker)) {
            return;
        }
        if (!(event.getTarget() instanceof Player target) || target == attacker) {
            return;
        }
        if (attacker.getMainHandItem().getItem() instanceof MedicalItem) {
            event.setCanceled(true);
        }
    }

    /** 病症即血量：一切原版治疗（自然回血/药水）一律作废，治疗权归 M2 的医疗物品。 */
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof Player player
                && !player.level().isClientSide()
                && !player.isCreative()) {
            event.setCanceled(true);
        }
    }

    /** 死亡清空全部病症（REQUIREMENTS §5.5 验收点）。 */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) {
            DOWNED_APPLIED.remove(player.getUUID());
            AfflictionContainer container = MedicalCapabilities.container(player);
            if (container != null) {
                container.clear();
            }
        }
    }

    /**
     * 生命状态机（原作 MinVitality 语义，无布娃娃——倒地表现为缓慢爬行+发光轮廓）：
     * <ul>
     *   <li>raw &gt; 0：正常，心数镜像 vitality；被救回时清掉倒地效果。</li>
     *   <li>0 ≥ raw &gt; −100：**重伤倒地**——缓慢爬行（缓慢Ⅴ）+ 虚弱 + 发光轮廓（队友能找到），
     *       心数压到半颗心；此状态下活力随伤口 dynamics 继续下坠（原版同款：出血按强度/60 推失血、
     *       失血再扣活力），队友把伤口治到 vitality &gt; 0 即起死回生。</li>
     *   <li>raw ≤ −100：**真死**——{@code die()} 直调（0 血状态下 hurt() 会被
     *       isDeadOrDying 拒绝——上一版"躺地无法恢复"卡死 bug 的根因）。</li>
     * </ul>
     *
     * <p>原版 0 以下**没有**额外流失机制（CharacterHealth.Update → RecalculateVitality →
     * KillIfOutOfVitality 只判 ≤ MinVitality）；2026-11-08 按用户指令"以原版数值为准"移除了
     * v1 自加的 downedDrain，倒地后的活力变化完全由病症强度决定。</p>
     */
    private static void updateLifeState(Player player, AfflictionContainer container) {
        if (player.isDeadOrDying()) {
            return; // 已死实体不做任何镜像（修复死亡循环/鞭尸）
        }
        double raw = container.rawVitality(MAX_VITALITY);
        if (raw <= AfflictionContainer.MIN_VITALITY) {
            // 真死：0 血状态下 hurt() 会被 isDeadOrDying 拒绝——先把心数抬到 2 再结算
            //（修"持续死亡/无法重生"：die() 直调不会给客户端发死亡屏）
            player.setHealth(2.0F);
            Holder<DamageType> holder = player.level().registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(MedicalDamageTypes.MEDICAL);
            player.hurt(new DamageSource(holder), Float.MAX_VALUE);
            return;
        }
        if (raw <= 0) {
            // 进入倒地：清掉倒地前的残余治疗（只清一次）
            container.enterDowned();
            DOWNED_APPLIED.add(player.getUUID());
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 45, 4, true, false));
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 45, 2, true, false));
            player.addEffect(new MobEffectInstance(MobEffects.GLOWING, 45, 0, true, false));
            // 屏幕模糊：由客户端 blur.json 后处理着色器实现（MedicalClientHooks）；
            // 黑暗脉冲（濒死压迫感）。CONFUSION 恶心扭曲按用户指令移除（会转动视角）
            player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200, 0, true, false));
            // 强制游泳姿态：视角压低 + 呈趴伏状（不是布娃娃，只是姿态数据）
            player.setSwimming(true);
            player.setPose(net.minecraft.world.entity.Pose.SWIMMING);
            if (player.getHealth() > 1.0F) {
                player.setHealth(1.0F);
            }
        } else {
            // 被救回（vitality 回到正数）：恢复治疗能力并解除倒地效果
            container.exitDowned();
            clearDownedEffects(player);
            // 心数无条件镜像 vitality：任何不被病症支撑的血量变化（漏网回血等）一秒内回正
            player.setHealth((float) Math.max(1.0F,
                    Math.min(player.getMaxHealth(), raw / MAX_VITALITY * player.getMaxHealth())));
        }
        if (player instanceof ServerPlayer serverPlayer) {
            syncIfChanged(serverPlayer, container);
        }
    }

    /** 背包里是否带着医疗调试器（开发者工具）——带着就保留创造模式下的医疗状态。 */
    private static boolean carriesMedicalDebugger(Player player) {
        var expected = com.opamb.barotrauma.registry.ModItems.MEDICAL_DEBUGGER.get();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(expected)) {
                return true;
            }
        }
        return false;
    }

    /** 解除倒地效果（只清本模组确实施加过的那四种，避免误删药水/其他模组的同名效果）。 */
    private static void clearDownedEffects(Player player) {
        if (!DOWNED_APPLIED.remove(player.getUUID())) {
            return;
        }
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        player.removeEffect(MobEffects.WEAKNESS);
        player.removeEffect(MobEffects.GLOWING);
        player.removeEffect(MobEffects.DARKNESS);
    }

    public static boolean isIncapacitated(Player player) {
        var container = MedicalCapabilities.container(player);
        return container != null && container.rawVitality(MAX_VITALITY) <= 0;
    }

    /** 病症行 / raw 活力 / 倒地状态 任一变化时才发包（登录/重生/换维度由 lastSync 置空强制触发）。 */
    private static void syncIfChanged(ServerPlayer player, AfflictionContainer container) {
        double raw = container.rawVitality(MAX_VITALITY);
        boolean downed = raw <= 0;
        String signature = String.join(";", container.rows())
                + "|" + String.format("%.1f", raw) + "|" + downed + "|" + container.mentalResistancePoints();
        if (!signature.equals(lastSyncSignatures.get(player.getUUID()))) {
            lastSyncSignatures.put(player.getUUID(), signature);
            ModNetwork.sendToPlayer(player, new MedicalSyncPacket(player.getUUID(),
                    container.rows().toArray(String[]::new), (float) raw, downed, (float) container.mentalResistancePoints(), true));
        }
    }

    /** 非死亡克隆（换维度等）复制医疗状态；死亡克隆保持空容器。 */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            DOWNED_APPLIED.remove(event.getOriginal().getUUID());
            return;
        }
        // Forge 在 Clone 前会失效旧实体的 capability，读取旧容器前必须临时恢复。
        event.getOriginal().reviveCaps();
        try {
            AfflictionContainer old = MedicalCapabilities.container(event.getOriginal());
            AfflictionContainer fresh = MedicalCapabilities.container(event.getEntity());
            if (old != null && fresh != null) {
                fresh.copyFrom(old);
            }
        } finally {
            event.getOriginal().invalidateCaps();
        }
        if (DOWNED_APPLIED.remove(event.getOriginal().getUUID())) {
            DOWNED_APPLIED.add(event.getEntity().getUUID());
        }
    }

    /** 登录 / 重生 / 换维度：清签名强制发一次全量。 */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        resetSync(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        resetSync(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        resetSync(event.getEntity());
    }

    private static void resetSync(Entity entity) {
        if (entity instanceof ServerPlayer player && !player.level().isClientSide()) {
            lastSyncSignatures.remove(player.getUUID());
            AfflictionContainer container = MedicalCapabilities.container(player);
            if (container != null) {
                syncIfChanged(player, container);
            }
        }
    }

    /**
     * 把换算结果写进病症容器；{@code armorWearer} 非空时按原作 {@code damagemodifier}
     * 缩放强度（所有命中病症的倍率连乘，例如头盔 + 防弹衣的钝器伤 = 0.3 × 0.3）。
     */
    private static void apply(AfflictionContainer container, List<DamageConversions.Application> plan,
                              @Nullable Player armorWearer) {
        for (DamageConversions.Application application : plan) {
            double strength = application.strength();
            if (armorWearer != null && strength > 0.0D) {
                strength *= ArmorModifiers.damageMultiplier(armorWearer, application.type(),
                        application.armorLimb());
            }
            container.add(application.type(), application.limb(), strength);
        }
    }
}
