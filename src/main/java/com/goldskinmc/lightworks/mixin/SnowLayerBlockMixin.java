package com.goldskinmc.lightworks.mixin;

import com.goldskinmc.lightworks.light.SnowAndIce;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.SnowLayerBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Snow layers melt above block light 11; light our blocks alone give does not count (server config lightsMeltSnow). */
@Mixin(SnowLayerBlock.class)
abstract class SnowLayerBlockMixin {
    @WrapOperation(method = "randomTick", require = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"))
    private int lightworks$withoutOurLight(ServerLevel level, LightLayer layer, BlockPos pos, Operation<Integer> original) {
        return SnowAndIce.blockLight(level, pos, original.call(level, layer, pos));
    }
}
