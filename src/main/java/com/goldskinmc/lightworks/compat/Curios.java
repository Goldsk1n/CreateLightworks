package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.compat.curios.CuriosHeadlamps;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * Guard for Curios: only touches {@code compat.curios} when Curios is loaded, so its classes never load without it.
 * Create lets its goggles go in a Curios head slot; a headlamp fitted to them lights, switches and is drawn there too.
 */
public final class Curios {
    private static final String MOD_ID = "curios";

    private Curios() {
    }

    private static boolean loaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    /** The first headgear with a headlamp fitted that {@code entity} wears in a Curios slot; empty otherwise. */
    public static ItemStack fittedHeadgear(LivingEntity entity) {
        return loaded() ? CuriosHeadlamps.fitted(entity) : ItemStack.EMPTY;
    }

    /**
     * Create's goggles with a headlamp fitted as Curios draws them on {@code entity}: in a slot shown, the cosmetic stack
     * when there is one; empty otherwise. What the lamp drawn on the head follows.
     */
    public static ItemStack shownGoggles(LivingEntity entity) {
        return loaded() ? CuriosHeadlamps.shownGoggles(entity) : ItemStack.EMPTY;
    }
}
