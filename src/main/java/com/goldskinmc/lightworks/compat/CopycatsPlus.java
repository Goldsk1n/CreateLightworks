package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.compat.copycats.CopycatsPlusBlocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * Guard for Create: Copycats+, optional: only touches {@code compat.copycats} when it is installed. Its copycats take the
 * lit square and dye colour of our beams and lamps, as Create's own copycat panels and steps do. Only its
 * {@code foundation} package is used, the part its wiki calls public and stable (ArchitectureTest).
 */
public final class CopycatsPlus {
    private static final String MOD_ID = "copycats";
    private static final boolean LOADED = ModList.get() != null && ModList.get().isLoaded(MOD_ID);

    private CopycatsPlus() {
    }

    /**
     * Whether {@code state} is one of Copycats+'s slopes (slope, vertical slope, slope layer), whose outline is a staircase
     * of boxes under a smooth slanted face: painted on the faces their model draws instead.
     */
    public static boolean slanted(BlockState state) {
        return LOADED && CopycatsPlusBlocks.slanted(state);
    }

    /** Whether {@code state} is one of Copycats+'s copycats whose outline is the shape it draws. */
    public static boolean paintable(BlockState state) {
        return LOADED && CopycatsPlusBlocks.paintable(state);
    }
}
