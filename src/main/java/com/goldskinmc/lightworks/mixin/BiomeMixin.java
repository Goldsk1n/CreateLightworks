package com.goldskinmc.lightworks.mixin;

import com.goldskinmc.lightworks.light.SnowAndIce;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * No snow settles and no water freezes at block light 10 or more; light our blocks alone give does not count (server
 * config lightsMeltSnow), so snow falls round a light as round no light at all.
 */
@Mixin(Biome.class)
abstract class BiomeMixin {
    @WrapOperation(method = {"shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z",
            "shouldSnow(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"},
            require = 2, at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/LevelReader;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"))
    private int lightworks$withoutOurLight(LevelReader level, LightLayer layer, BlockPos pos, Operation<Integer> original) {
        return SnowAndIce.blockLight(level, pos, original.call(level, layer, pos));
    }
}
