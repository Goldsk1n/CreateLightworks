package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Snow and ice near our lights (server config {@code lightsMeltSnow}, off by default; GitHub issue #4). The game melts snow
 * layers and ice above block light 11, and lets no snow settle or water freeze at 10 or more, whatever gives the light.
 * Block light does not say where it came from, so the game's checks ask here: light our blocks alone could give is
 * treated as none. Light falls by at least one a block, so a block of ours {@code d} blocks away gives at most its own
 * light minus {@code d}; when that reaches what is measured, the light may be ours alone and the snow stays. A brighter
 * torch or lamp of another mod still melts it. Our lights on contraptions, vehicles and in hands give client light only,
 * which the server's checks never see.
 */
public final class SnowAndIce {
    /** The lowest light any of the game's snow and ice checks cares about. */
    private static final int LOWEST = 10;

    private SnowAndIce() {
    }

    /** Block light at {@code pos} for snow and ice: {@code light}, or 0 when blocks of ours could give it all. */
    public static int blockLight(LevelReader level, BlockPos pos, int light) {
        if (light < LOWEST || LightworksConfig.lightsMeltSnow()) {
            return light;
        }
        return oursCouldGive(level, pos, light) ? 0 : light;
    }

    /** True if one of our blocks near {@code pos} could light it to {@code light} on its own. */
    static boolean oursCouldGive(LevelReader level, BlockPos pos, int light) {
        int reach = 15 - light;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            int restY = reach - Math.abs(dx);
            for (int dy = -restY; dy <= restY; dy++) {
                int restZ = restY - Math.abs(dy);
                for (int dz = -restZ; dz <= restZ; dz++) {
                    at.setWithOffset(pos, dx, dy, dz);
                    if (!level.hasChunkAt(at)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(at);
                    int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    if (state.getLightEmission(level, at) - distance >= light && ours(state)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean ours(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(Lightworks.MOD_ID);
    }
}
