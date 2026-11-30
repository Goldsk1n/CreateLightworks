package com.goldskinmc.lightworks.compat.curios;

import com.goldskinmc.lightworks.content.carried.Headlamps;
import com.simibubi.create.AllItems;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosCapability;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

/**
 * Headlamps in Curios slots, through its inventory capability: every slot, as Create looks for its goggles there. The
 * stacks are Curios' own, so switching one in place reaches clients as any change to it does.
 */
public final class CuriosHeadlamps {
    private CuriosHeadlamps() {
    }

    public static ItemStack fitted(LivingEntity entity) {
        ICuriosItemHandler inventory = entity.getCapability(CuriosCapability.INVENTORY);
        if (inventory == null) {
            return ItemStack.EMPTY;
        }
        for (ICurioStacksHandler handler : inventory.getCurios().values()) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStacks().getStackInSlot(slot);
                if (Headlamps.isFitted(stack)) {
                    return stack;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** As Curios' own layer picks what to draw: slots shown, their render toggle on, a cosmetic stack over the real one. */
    public static ItemStack shownGoggles(LivingEntity entity) {
        ICuriosItemHandler inventory = entity.getCapability(CuriosCapability.INVENTORY);
        if (inventory == null) {
            return ItemStack.EMPTY;
        }
        for (ICurioStacksHandler handler : inventory.getCurios().values()) {
            if (!handler.isVisible()) {
                continue;
            }
            NonNullList<Boolean> renders = handler.getRenders();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (slot < renders.size() && !renders.get(slot)) {
                    continue;
                }
                ItemStack shown = handler.getCosmeticStacks().getStackInSlot(slot);
                if (shown.isEmpty()) {
                    shown = handler.getStacks().getStackInSlot(slot);
                }
                if (AllItems.GOGGLES.isIn(shown) && Headlamps.isFitted(shown)) {
                    return shown;
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
