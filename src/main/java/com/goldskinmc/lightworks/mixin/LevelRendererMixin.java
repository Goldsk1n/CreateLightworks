package com.goldskinmc.lightworks.mixin;

import com.goldskinmc.lightworks.light.DirtySections;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every section the game is told to redraw, dynamic lights mods' included ({@link DirtySections}). Applied after
 * Sodium's (priority 1100), which replaces this method's body.
 */
@Mixin(value = LevelRenderer.class, priority = 1100)
abstract class LevelRendererMixin {
    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void lightworks$sectionDirty(int x, int y, int z, boolean important, CallbackInfo info) {
        DirtySections.mark(x, y, z);
    }
}
