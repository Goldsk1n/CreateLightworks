package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.debug.Timer;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;

/**
 * Chunk sections the game was told to redraw since the last client tick, heard through
 * {@code mixin/LevelRendererMixin}. LambDynamicLights and Sodium Dynamic Lights mark the sections round a dynamic
 * light that moved or changed this way, and nothing else tells of their light: our Flywheel bodies read the light at
 * their block again only when their section is here (Dec 9: read every tick, 100 Floodlights asked LambDynamicLights
 * 3.4 million times in 8 seconds with no dynamic light near them).
 * <p>
 * Marked on the render thread; read by Flywheel's tick, which runs on its workers after the level ticked and ends
 * before the next frame. Swapped at the start of each client tick, so a tick sees what the frames before it marked.
 */
public final class DirtySections {
    private static volatile Set<Long> marking = ConcurrentHashMap.newKeySet();
    private static volatile Set<Long> sinceLastTick = Set.of();

    private DirtySections() {
    }

    public static void mark(int x, int y, int z) {
        long start = Timer.start();
        marking.add(SectionPos.asLong(x, y, z));
        Timer.SECTIONS_MARKED.stop(start);
    }

    /** At the start of each client tick. */
    static void startTick() {
        sinceLastTick = marking;
        marking = ConcurrentHashMap.newKeySet();
    }

    /** Whether the section holding {@code pos} was marked for redrawing in the frames before this tick. */
    public static boolean markedSinceLastTick(BlockPos pos) {
        return sinceLastTick.contains(SectionPos.asLong(pos));
    }
}
