package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Searchlight without a lens keeps the light it had in 1.2.0 near the end of its 48 blocks: aimed straight out of a
 * wall, in the middle of a space 21 blocks high and wide so its beam meets only a stone wall about 40 or 46 blocks off,
 * the brightest block before that wall gets 7 and 2 (measured with 1.2.0 itself), whatever the longest beam is set to.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NoLensReachGameTests {
    private static final String EMPTY_50 = "empty_50";
    private static final int MIDDLE = 10;
    private static final BlockPos LIGHT = new BlockPos(1, MIDDLE, MIDDLE);

    private NoLensReachGameTests() {
    }

    // Each alone in its batch: light from other tests' lights nearby would add to what is measured
    @GameTest(template = EMPTY_50, timeoutTicks = 1000, batch = "no_lens_reach_40")
    public static void noLensSearchlightAt40(GameTestHelper helper) {
        lightOnWall(helper, 42, 7);
    }

    @GameTest(template = EMPTY_50, timeoutTicks = 1000, batch = "no_lens_reach_46")
    public static void noLensSearchlightAt46(GameTestHelper helper) {
        lightOnWall(helper, 48, 2);
    }

    /** A wall at x = {@code wallX} (its face about wallX - 2 blocks from the lens), then the light before it. */
    private static void lightOnWall(GameTestHelper helper, int wallX, int expected) {
        for (int y = 1; y <= 2 * MIDDLE - 1; y++) {
            for (int z = 1; z <= 2 * MIDDLE - 1; z++) {
                helper.setBlock(new BlockPos(wallX, y, z), Blocks.STONE);
            }
        }
        helper.setBlock(LIGHT.west(), Blocks.STONE);
        helper.setBlock(LIGHT, LightworksBlocks.SEARCHLIGHT.getDefaultState()
                .setValue(DirectionalLightBlock.FACING, Direction.EAST));
        // The light engine works in real time, far slower than these ticks: wait until what it gives has settled
        int[] seen = {-1};
        int[] steady = {0};
        helper.onEachTick(() -> {
            int light = brightestBefore(helper, wallX);
            steady[0] = light == seen[0] ? steady[0] + 1 : 0;
            seen[0] = light;
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(seen[0] > 0 && steady[0] >= 100, "light before the wall still settling: " + seen[0]);
            Lightworks.LOGGER.info("No-lens Searchlight, wall at x {}: brightest block before it {}", wallX, seen[0]);
            helper.assertTrue(seen[0] == expected, "brightest before the wall " + seen[0] + ", expected " + expected);
        });
    }

    /** The most block light in the layer just before the wall. */
    private static int brightestBefore(GameTestHelper helper, int wallX) {
        int most = 0;
        for (int y = 1; y <= 2 * MIDDLE - 1; y++) {
            for (int z = 1; z <= 2 * MIDDLE - 1; z++) {
                most = Math.max(most, helper.getLevel().getBrightness(LightLayer.BLOCK,
                        helper.absolutePos(new BlockPos(wallX - 1, y, z))));
            }
        }
        return most;
    }
}
