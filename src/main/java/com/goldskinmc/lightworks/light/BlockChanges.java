package com.goldskinmc.lightworks.light;

import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Blocks that changed shape in the client world, for what is painted on them: a fixed beam finds its faces once, so
 * it has to hear when one goes. Changes a beam could not tell apart (a lamp lighting up, crops growing, its own light
 * blocks coming and going) are left out. Client thread only.
 */
public final class BlockChanges {
    /** Changes kept block by block; more between two looks (an explosion, a contraption assembling) go by section. */
    private static final int KEPT = 256;
    private static final long[] RECENT = new long[KEPT];
    /**
     * The 16-block sections changed, each with the count at its last change, so a light far from a big change does not
     * find its faces again too: past {@link #KEPT} changes every light in the world did, all in one frame. Only more
     * sections than this between two looks count as a change everywhere.
     */
    private static final int SECTIONS_KEPT = 1024;
    private static final long[] SECTIONS = new long[SECTIONS_KEPT];
    private static final long[] SECTION_AT = new long[SECTIONS_KEPT];
    private static long sectionCount;
    private static long count;

    /** From a section's middle block's centre to its farthest corner, rounded up. */
    static final double SECTION_REACH = 14;

    private BlockChanges() {
    }

    public static void changed(BlockGetter level, BlockPos pos, BlockState before, BlockState after) {
        if (before == after || !ClientSafety.works(ClientSafety.LAYERS)) {
            return;
        }
        try {
            // A model may follow its neighbours (connected textures, Copycats+ leaving out hidden faces)
            ModelFaces.forget(pos);
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
                ModelFaces.forget(pos.relative(side));
            }
            if (before.isSolidRender(level, pos) != after.isSolidRender(level, pos)
                    || before.getRenderShape() != after.getRenderShape()
                    || before.getVisualShape(level, pos, CollisionContext.empty()) != after.getVisualShape(level, pos, CollisionContext.empty())) {
                long section = SectionPos.asLong(pos);
                int last = (int) ((sectionCount - 1) % SECTIONS_KEPT);
                if (sectionCount == 0 || SECTIONS[last] != section) {
                    last = (int) (sectionCount++ % SECTIONS_KEPT);
                    SECTIONS[last] = section;
                }
                SECTION_AT[last] = count;
                RECENT[(int) (count++ % KEPT)] = pos.asLong();
            }
        } catch (RuntimeException e) {
            ClientSafety.failed(ClientSafety.LAYERS, e);
        }
    }

    /** How many changes there have been: pass it to {@link #any} next time. */
    static long count() {
        return count;
    }

    /**
     * True if a block changed since {@code since} that {@code matters}, given as {@link BlockPos#asLong}; past the changes
     * kept block by block, if a section changed whose middle {@code sectionMatters} (a {@link BlockPos#asLong} too, to be
     * judged with a margin of {@link #SECTION_REACH}).
     */
    static boolean any(long since, LongPredicate matters, LongPredicate sectionMatters) {
        if (count - since > KEPT) {
            // Newest first, until the sections reach back before it. A section changed again since is kept once, later
            for (long i = sectionCount - 1; i >= 0; i--) {
                if (sectionCount - i > SECTIONS_KEPT) {
                    return true;
                }
                int at = (int) (i % SECTIONS_KEPT);
                if (SECTION_AT[at] < since) {
                    return false;
                }
                long section = SECTIONS[at];
                if (sectionMatters.test(BlockPos.asLong(SectionPos.sectionToBlockCoord(SectionPos.x(section), 8),
                        SectionPos.sectionToBlockCoord(SectionPos.y(section), 8),
                        SectionPos.sectionToBlockCoord(SectionPos.z(section), 8)))) {
                    return true;
                }
            }
            return false;
        }
        for (long i = since; i < count; i++) {
            if (matters.test(RECENT[(int) (i % KEPT)])) {
                return true;
            }
        }
        return false;
    }
}
