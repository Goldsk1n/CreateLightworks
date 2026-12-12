package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.FocusedLight;
import com.goldskinmc.lightworks.registry.LightworksItems;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * A Focusing Lens on a Searchlight, Floodlight, Headlight or Rotating Beacon ({@link FocusedLight}): right-clicked on
 * the light it is fitted (one lens, used up outside creative, a beacon's two beams included), starting at the light's
 * own cone; sneak + Wrench takes it off first and gives it back; a broken light drops it.
 */
public final class LensFitting {
    private LensFitting() {
    }

    public static boolean isLens(ItemStack stack) {
        return stack.is(LightworksItems.FOCUSING_LENS.get());
    }

    /** Fits {@code stack} to the light at {@code pos}; passes on anything else, or on a light that has a lens. */
    public static ItemInteractionResult apply(ItemStack stack, Level level, BlockPos pos, @Nullable Player player) {
        if (!isLens(stack) || !(level.getBlockEntity(pos) instanceof FocusedLight light)
                || light.lightState().lens()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            light.setLens(true, Focus.PLAIN);
            if (player == null || !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, pos, SoundEvents.SPYGLASS_USE, SoundSource.BLOCKS, 1, 1.2f);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Sneak + Wrench: takes a fitted lens off and gives it back. False when there is none. */
    public static boolean remove(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof FocusedLight light) || !light.lightState().lens()) {
            return false;
        }
        if (!level.isClientSide) {
            light.setLens(false, Focus.PLAIN);
            Player player = context.getPlayer();
            ItemStack lens = new ItemStack(LightworksItems.FOCUSING_LENS.get());
            if (player == null) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, lens);
            } else if (!player.getAbilities().instabuild) {
                player.getInventory().placeItemBackInInventory(lens);
            }
            level.playSound(null, pos, SoundEvents.SPYGLASS_STOP_USING, SoundSource.BLOCKS, 1, 1.2f);
        }
        return true;
    }

    /** A light broken with a lens fitted drops the lens. */
    public static void drop(Level level, BlockPos pos, FocusedLight light) {
        if (!level.isClientSide && light.lightState().lens()) {
            Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    new ItemStack(LightworksItems.FOCUSING_LENS.get()));
        }
    }
}
