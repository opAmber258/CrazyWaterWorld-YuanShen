package com.opamb.barotrauma.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.opamb.barotrauma.BarotraumaMod;
import com.opamb.barotrauma.entity.HammerheadEntity;
import com.opamb.barotrauma.network.CorpseDragPacket;
import com.opamb.barotrauma.network.ModNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = BarotraumaMod.MOD_ID, value = Dist.CLIENT)
public final class CorpseDragClient {
    static final KeyMapping GRAB = new KeyMapping("key.barotrauma.hammerhead_corpse",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.barotrauma");

    private CorpseDragClient() {}

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS
                || !GRAB.isActiveAndMatches(InputConstants.getKey(event.getKey(), event.getScanCode()))) return;
        sendDragRequest();
    }

    @SubscribeEvent
    public static void onMouse(InputEvent.MouseButton.Post event) {
        if (event.getAction() != GLFW.GLFW_PRESS
                || !GRAB.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))) return;
        sendDragRequest();
    }

    private static void sendDragRequest() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.isAlive() || minecraft.player.isSpectator()
                || minecraft.screen != null || minecraft.isPaused() || !minecraft.mouseHandler.isMouseGrabbed()) return;
        int entityId = CorpseDragPacket.NO_TARGET;
        if (minecraft.hitResult instanceof EntityHitResult hit) {
            Entity target = hit.getEntity();
            if (target instanceof HammerheadEntity || target instanceof HammerheadEntity.HammerheadPart) {
                entityId = target.getId();
            }
        }
        ModNetwork.sendToServer(new CorpseDragPacket(entityId));
    }
}
