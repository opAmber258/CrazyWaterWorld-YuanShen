package com.opamb.barotrauma.mixin;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.server.level.progress.StoringChunkProgressListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取原版区块加载界面的真实进度监听器，用于造船厂进入动画进度条驱动。
 */
@Mixin(LevelLoadingScreen.class)
public interface LevelLoadingScreenAccessor {

    @Accessor("progressListener")
    StoringChunkProgressListener barotrauma$getProgressListener();
}
