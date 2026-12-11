package com.opamb.barotrauma.mixin;

import com.opamb.barotrauma.campaign.CampaignLobby;
import com.opamb.barotrauma.campaign.DedicatedCheckpointRestore;
import net.minecraft.server.Main;
import net.minecraft.server.dedicated.DedicatedServerSettings;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.validation.ContentValidationException;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.io.IOException;
import java.nio.file.Path;

@Mixin(Main.class)
public abstract class DedicatedCampaignLoadMixin {
    @Redirect(method = "main", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelStorageSource;validateAndCreateAccess(Ljava/lang/String;)Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"))
    private static LevelStorageSource.LevelStorageAccess barotrauma$restoreBeforeOpeningWorld(
            LevelStorageSource storage, String levelName) throws IOException, ContentValidationException {
        Path world = storage.getBaseDir().resolve(levelName).toAbsolutePath().normalize();
        boolean hardcore = new DedicatedServerSettings(Path.of("server.properties")).getProperties().hardcore;
        CampaignLobby.recordStartupOutcome(DedicatedCheckpointRestore.beforeOpen(world, hardcore));
        return storage.validateAndCreateAccess(levelName);
    }
}
