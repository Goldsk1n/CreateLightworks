package com.goldskinmc.lightworks.compat.copycats;

import com.copycatsplus.copycats.foundation.copycat.ICopycatBlock;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which of Copycats+'s copycats are painted, by its public {@code ICopycatBlock} (its wiki: "the recommended way to
 * check for a copycat block"; multi-state ones such as slabs and bytes extend it): their outlines are boxes that follow
 * what they draw (blocks, slabs, layers, boards, beams, slices, panes, vertical steps and stairs). Slopes are told
 * apart ({@link #slanted}): their outline is a staircase of boxes under a smooth face, so paint on it would show steps,
 * and they are painted from their model. Left out: turning ones (shafts,
 * cogwheels), drawn by a renderer; fence gates, one box over the bars as the game's own; and fluid pipes, a rough box.
 * Slopes and pipes are told by their registry name, since their classes are not in the public package. Loaded only when
 * Copycats+ is installed ({@code compat/CopycatsPlus}).
 */
public final class CopycatsPlusBlocks {
    private CopycatsPlusBlocks() {
    }

    /** Its slopes, told by name: their outline is a staircase, so they are painted from their model instead. */
    public static boolean slanted(BlockState state) {
        return state.getBlock() instanceof ICopycatBlock
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("slope");
    }

    public static boolean paintable(BlockState state) {
        Block block = state.getBlock();
        if (!(block instanceof ICopycatBlock) || block instanceof KineticBlock || block instanceof FenceGateBlock) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        return !id.getPath().contains("slope") && !id.getPath().contains("pipe");
    }
}
