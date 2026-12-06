package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** 主菜单「造船厂」快捷入口：创建或直接进入独立的造船厂存档，与主线/原版存档完全隔离。 */
@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class ShipyardTitleMenu {

    public static final String STANDALONE_FOLDER = "barotrauma_shipyard";
    public static final String STANDALONE_NAME = "潜渊症 · 独立造船厂";

    private ShipyardTitleMenu() {
    }

    @SubscribeEvent
    public static void onTitleInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof TitleScreen title)) {
            return;
        }
        int x = Math.min(title.width - 76, title.width / 2 + 104);
        int y = title.height / 4 + 48;
        Button btn = Button.builder(Component.literal("造船厂"), b -> openStandaloneShipyard(title))
                .bounds(x, y, 72, 20)
                .tooltip(Tooltip.create(Component.literal(
                        "直接进入独立造船厂存档（与普通存档解绑，船库蓝图跨存档共享）\n⚠ 免责声明：当前造船厂的船体存放与逻辑都有可能在未来发生重大改变，请妥善保存您的产物。")))
                .build();
        event.addListener(btn);
    }

    private static void openStandaloneShipyard(TitleScreen screen) {
        ShipyardLaunchOverlay.beginFromTitle(() -> launchStandaloneShipyard(screen));
    }

    private static void launchStandaloneShipyard(TitleScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getLevelSource().levelExists(STANDALONE_FOLDER)) {
            mc.createWorldOpenFlows().loadLevel(screen, STANDALONE_FOLDER);
            return;
        }
        LevelSettings settings = new LevelSettings(
                STANDALONE_NAME,
                GameType.CREATIVE,
                false,
                Difficulty.PEACEFUL,
                true,
                new GameRules(),
                WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(0L, false, false);
        mc.createWorldOpenFlows().createFreshLevel(
                STANDALONE_FOLDER,
                settings,
                options,
                WorldPresets::createNormalWorldDimensions);
    }
}
