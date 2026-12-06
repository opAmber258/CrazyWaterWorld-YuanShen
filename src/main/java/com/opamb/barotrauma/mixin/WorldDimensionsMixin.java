package com.opamb.barotrauma.mixin;

import com.mojang.serialization.Lifecycle;
import com.opamb.barotrauma.world.DeepSeaChunkGenerator;
import com.opamb.barotrauma.world.ModDimensions;
import com.opamb.barotrauma.world.ShipyardChunkGenerator;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.WorldDimensions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldDimensions.class)
abstract class WorldDimensionsMixin {
    @Shadow public abstract Registry<LevelStem> dimensions();

    @Inject(method = "checkStability", at = @At("HEAD"), cancellable = true)
    private static void barotrauma$stableBundledDimension(ResourceKey<LevelStem> key, LevelStem stem,
                                                          CallbackInfoReturnable<Lifecycle> callback) {
        if (barotrauma$isBundledDimension(key, stem)) callback.setReturnValue(Lifecycle.stable());
    }

    @ModifyVariable(method = "bake", at = @At("STORE"), ordinal = 0)
    private Lifecycle barotrauma$useRegisteredLifecycles(Lifecycle initial, Registry<LevelStem> datapackDimensions) {
        // Vanilla also uses the dimension count as an experimental flag. Let the individual
        // entries report their own lifecycle when a bundled dimension extends the vanilla set.
        if (initial == Lifecycle.stable()
                || !barotrauma$hasDimension(datapackDimensions, LevelStem.OVERWORLD)
                || !barotrauma$hasDimension(datapackDimensions, LevelStem.NETHER)
                || !barotrauma$hasDimension(datapackDimensions, LevelStem.END)) return initial;
        for (var dimension : datapackDimensions.entrySet()) {
            if (barotrauma$isBundledDimension(dimension.getKey(), dimension.getValue())) return Lifecycle.stable();
        }
        for (var dimension : dimensions().entrySet()) {
            if (!datapackDimensions.containsKey(dimension.getKey())
                    && barotrauma$isBundledDimension(dimension.getKey(), dimension.getValue())) return Lifecycle.stable();
        }
        return initial;
    }

    private boolean barotrauma$hasDimension(Registry<LevelStem> datapackDimensions, ResourceKey<LevelStem> key) {
        return datapackDimensions.containsKey(key) || dimensions().containsKey(key);
    }

    private static boolean barotrauma$isBundledDimension(ResourceKey<LevelStem> key, LevelStem stem) {
        var id = key.location();
        if (id.equals(ModDimensions.THE_DEEP.location())) {
            return stem.generator() instanceof DeepSeaChunkGenerator
                    && stem.type().unwrapKey().filter(type -> type.location().equals(id)).isPresent();
        }
        return (id.equals(ModDimensions.SHIPYARD.location()) || id.equals(ModDimensions.SHIPYARD_TEST.location()))
                && stem.generator() instanceof ShipyardChunkGenerator
                && stem.type().unwrapKey().filter(type -> type.location().equals(id)).isPresent();
    }
}
