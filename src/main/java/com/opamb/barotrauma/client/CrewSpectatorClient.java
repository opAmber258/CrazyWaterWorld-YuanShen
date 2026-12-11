package com.opamb.barotrauma.client;

import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.client.CrewSpectatorScreen.View;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket;
import com.opamb.barotrauma.network.CrewSpectatorActionPacket.Action;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket.Decision;
import com.opamb.barotrauma.network.CrewSpectatorStatePacket.State;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class CrewSpectatorClient {
    static final KeyMapping CREW = new KeyMapping("key.barotrauma.crew_list",
            GLFW.GLFW_KEY_C, "key.categories.barotrauma");
    private static final int PROMPT_DELAY = 20;
    private static final int CAMERA_LOCK = 40;

    private static State state = State.NONE;
    private static CrewSpectatorStatePacket update;
    private static boolean requestedVanillaRespawn;
    private static boolean prompted;
    private static boolean summaryOpened;
    private static boolean followSub = true;
    private static int deathTicks;
    private static int publishPort = -1;
    private static GameType publishMode;
    private static boolean publishCommands;

    private CrewSpectatorClient() {}

    public static void accept(CrewSpectatorStatePacket packet) {
        var mc = Minecraft.getInstance();
        if (packet.state() == State.DEAD && state != State.DEAD) {
            reset();
            if (mc.screen instanceof DeathScreen) mc.setScreen(null);
        }
        state = packet.state();
        update = packet;
        if (state == State.NONE) {
            reset();
            if (mc.screen instanceof CrewSpectatorScreen) mc.setScreen(null);
        }
    }

    private static void reset() {
        state = State.NONE;
        update = null;
        requestedVanillaRespawn = false;
        prompted = false;
        summaryOpened = false;
        deathTicks = CAMERA_LOCK;
    }

    static void republishAfterLoad(int port, @Nullable GameType mode, boolean commands) {
        publishPort = port;
        publishMode = mode;
        publishCommands = commands;
    }

    static CrewSpectatorStatePacket status() { return update; }
    static boolean followSub() { return followSub; }
    static void toggleFollowSub() { followSub = !followSub; }

    static void choose(boolean respawn) {
        ModNetwork.sendToServer(new CrewSpectatorActionPacket(respawn ? Action.RESPAWN : Action.WAIT));
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        followSub = true;
    }

    @SubscribeEvent
    public static void replaceDeathScreen(ScreenEvent.Opening event) {
        if (state == State.DEAD && event.getNewScreen() instanceof DeathScreen) {
            event.setNewScreen(null);
        }
    }

    @SubscribeEvent
    public static void lockCameraMovement(MovementInputUpdateEvent event) {
        if (state != State.SOLO && (state != State.MULTIPLAYER || deathTicks >= CAMERA_LOCK)) return;
        var input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || CampaignLobbyClient.status().open()) return;
        if (publishPort >= 0 && mc.getSingleplayerServer() != null) {
            mc.getSingleplayerServer().publishServer(publishMode, publishCommands, publishPort);
            publishPort = -1;
        }
        if (state == State.DEAD && !requestedVanillaRespawn && mc.player.isDeadOrDying()) {
            requestedVanillaRespawn = true;
            deathTicks = 0;
            mc.player.respawn();
        }
        if (state != State.NONE && deathTicks < CAMERA_LOCK && !mc.isPaused()) deathTicks++;
        if (state == State.SOLO_SUMMARY || state == State.MULTIPLAYER_SUMMARY) {
            if (!summaryOpened) {
                summaryOpened = true;
                mc.setScreen(new CrewSpectatorScreen(state == State.SOLO_SUMMARY
                        ? View.SOLO_SUMMARY : View.MULTIPLAYER_SUMMARY, update.cause()));
            }
            return;
        }
        if (state != State.MULTIPLAYER || !mc.player.isSpectator()) return;
        if (!prompted && deathTicks >= PROMPT_DELAY && update.decision() == Decision.UNDECIDED && mc.screen == null) {
            prompted = true;
            mc.setScreen(new CrewSpectatorScreen(View.MULTIPLAYER_DEATH, update.cause()));
        }
        if (followSub && deathTicks >= CAMERA_LOCK && mc.getCameraEntity() == mc.player && mc.screen == null) {
            Vec3 velocity = new Vec3(update.shipX(), update.shipY(), update.shipZ());
            if (velocity.lengthSqr() > 0) mc.player.setPos(mc.player.position().add(velocity.scale(1.0 / 20)));
        }
        while (CREW.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new CrewSpectatorScreen(View.CREW, null));
        }
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen == null) drawQueueStatus(mc, event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void chatHud(ScreenEvent.Render.Post event) {
        if (event.getScreen() instanceof ChatScreen) {
            drawQueueStatus(Minecraft.getInstance(), event.getGuiGraphics());
        }
    }

    private static void drawQueueStatus(Minecraft mc, GuiGraphics graphics) {
        if (state != State.MULTIPLAYER || mc.options.hideGui || update == null
                || update.decision() == Decision.UNDECIDED) return;

        int left = DepthOverlay.LEFT;
        int lineHeight = mc.font.lineHeight + DepthOverlay.LINE_GAP;
        int y = DepthOverlay.TOP + lineHeight;
        var lines = mc.font.split(queueStatus(), graphics.guiWidth() - 2 * left);
        for (var line : lines) {
            graphics.fill(left - 2, y - 1, left + mc.font.width(line) + 2, y + mc.font.lineHeight, 0xDA0A1820);
            graphics.drawString(mc.font, line, left, y, 0xFFDEEBF1, true);
            y += lineHeight;
        }
        if (update.canRespawn() && mc.screen == null) {
            graphics.drawString(mc.font, Component.translatable("crew.barotrauma.crew_shortcut",
                    CREW.getTranslatedKeyMessage()), left, y, 0xFFACBFC6);
        }
    }

    static Component queueStatus() {
        if (update.seconds() >= 0) {
            return Component.translatable("crew.barotrauma.countdown", update.seconds(), update.queued());
        }
        return Component.translatable(update.decision() == Decision.RESPAWN
                ? "crew.barotrauma.queued" : "crew.barotrauma.wait");
    }
}
