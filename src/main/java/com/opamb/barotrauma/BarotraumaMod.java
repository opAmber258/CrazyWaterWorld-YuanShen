package com.opamb.barotrauma;

import com.mojang.logging.LogUtils;
import com.opamb.barotrauma.registry.ModBlocks;
import com.opamb.barotrauma.registry.ModBlockEntities;
import com.opamb.barotrauma.registry.ModChunkGenerators;
import com.opamb.barotrauma.registry.ModCreativeTabs;
import com.opamb.barotrauma.registry.ModEntities;
import com.opamb.barotrauma.registry.ModItems;
import com.opamb.barotrauma.registry.ModMenus;
import com.opamb.barotrauma.registry.ModParticles;
import com.opamb.barotrauma.registry.ModRecipes;
import com.opamb.barotrauma.registry.ModShipBlocks;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * 模组入口。
 *
 * <p>Forge 在 1.20.1 上通过 {@link Mod} 注解发现这个类，构造器里拿到 mod 事件总线，
 * 把各类 DeferredRegister 挂上去。所有注册都必须在构造器阶段完成。</p>
 */
@Mod(BarotraumaMod.MOD_ID)
public final class BarotraumaMod {

    /** 模组 id，必须全小写，且与 mods.toml / 资源路径 / 数据包命名空间一致。 */
    public static final String MOD_ID = "barotrauma";

    public static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Forge 47.4.0 把 {@link FMLJavaModLoadingContext#get()} 标成了 forRemoval，但 1.20.1 官方文档
     * （gettingstarted/modfiles）给的仍是这一写法，且整条 47.x 线都在用；这里保留调用并压掉警告。
     */
    @SuppressWarnings("removal")
    public BarotraumaMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER,
                com.opamb.barotrauma.campaign.CampaignDeathConfig.SPEC);
        ModBlocks.register(modBus);
        ModItems.register(modBus);
        // 玩家装备栏（ID卡/耳机/头盔/护甲/腰带/潜水服/氧气瓶）的独立注册表。
        com.opamb.barotrauma.equipment.EquipmentItems.register(modBus);
        ModCreativeTabs.register(modBus);
        ModChunkGenerators.register(modBus);
        ModShipBlocks.register(modBus);
        ModBlockEntities.register(modBus);
        ModMenus.register(modBus);
        ModRecipes.register(modBus);
        ModEntities.register(modBus);
        modBus.addListener(ModEntities::onAttributes);
        ModParticles.register(modBus);
        com.opamb.barotrauma.registry.ModSounds.register(modBus);
        com.opamb.barotrauma.registry.ModEffects.register(modBus);
        com.opamb.barotrauma.medical.ModMedicalItems.register(modBus);
        com.opamb.barotrauma.network.ModNetwork.register();
        modBus.addListener(BarotraumaMod::onCommonSetup);

        LOGGER.info("[Barotrauma] loaded, 该上潜了。");
    }

    /**
     * 所有 mod 构造完之后、读世界之前：把物理船附件注册进 VS2。
     *
     * <p>必须早于读档，否则 VS2 反序列化船附件时找不到注册，会把该附件 key
     * 永久锁成失败状态，读档后的船推进器再也挂不上。</p>
     */
    private static void onCommonSetup(net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            if (com.opamb.barotrauma.ship.vs.VsSupport.available()) {
                com.opamb.barotrauma.ship.vs.VsBridge.registerAttachments();
            }
        });
    }
}
