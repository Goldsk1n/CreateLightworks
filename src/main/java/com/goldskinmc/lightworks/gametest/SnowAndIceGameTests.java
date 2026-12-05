package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Snow and ice in a Searchlight's spot (server config {@code lightsMeltSnow}, GitHub issue #4). The Searchlight at x=1
 * shines east onto a wall at x=4, its beam light at x=3, y=2; snow or ice lies on the floor below it at x=3, y=1. Off (the
 * default), our light leaves them alone, but a brighter Glowstone beside them still melts them; on, our light melts them
 * as a torch's does. Random ticks are run by hand once the light has spread.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SnowAndIceGameTests {
    private static final String EMPTY = "empty";
    private static final String MELT = "lights_melt_snow";
    private static final BlockPos LIGHT = new BlockPos(1, 2, 2);
    private static final BlockPos SPOT = new BlockPos(3, 2, 2);
    private static final BlockPos UNDER = new BlockPos(3, 1, 2);

    private SnowAndIceGameTests() {
    }

    @BeforeBatch(batch = MELT)
    public static void lightsMelt(ServerLevel level) {
        LightworksConfig.setLightsMeltSnow(true);
    }

    @AfterBatch(batch = MELT)
    public static void lightsDoNotMelt(ServerLevel level) {
        LightworksConfig.setLightsMeltSnow(false);
    }

    /** The Searchlight and its wall, with {@code block} on stone under the spot. */
    private static void lightOver(GameTestHelper helper, BlockPos at, Block block) {
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at, block);
        helper.setBlock(SPOT.east(), Blocks.STONE);
        helper.setBlock(LIGHT, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.EAST));
    }

    private static int blockLight(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getBrightness(LightLayer.BLOCK, helper.absolutePos(pos));
    }

    private static void randomTicks(GameTestHelper helper, BlockPos pos, int ticks) {
        ServerLevel level = helper.getLevel();
        for (int i = 0; i < ticks; i++) {
            BlockState state = helper.getBlockState(pos);
            state.randomTick(level, helper.absolutePos(pos), level.random);
        }
    }

    /** Off (the default): a snow layer lit to 14 by our beam alone stays. */
    @GameTest(template = EMPTY, timeoutTicks = 1000)
    public static void snowStaysInTheSpot(GameTestHelper helper) {
        lightOver(helper, UNDER, Blocks.SNOW);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(blockLight(helper, UNDER) > 11,
                        "the snow is lit to " + blockLight(helper, UNDER) + ", not above 11"))
                .thenExecute(() -> {
                    randomTicks(helper, UNDER, 10);
                    helper.assertBlockPresent(Blocks.SNOW, UNDER);
                })
                .thenSucceed();
    }

    /** Off: ice lit by our beam alone stays ice. */
    @GameTest(template = EMPTY, timeoutTicks = 1000)
    public static void iceStaysInTheSpot(GameTestHelper helper) {
        lightOver(helper, UNDER, Blocks.ICE);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(blockLight(helper, SPOT) == 15 && blockLight(helper, UNDER) > 9,
                        "spot lit to " + blockLight(helper, SPOT) + ", ice to " + blockLight(helper, UNDER)))
                .thenExecute(() -> {
                    randomTicks(helper, UNDER, 10);
                    helper.assertBlockPresent(Blocks.ICE, UNDER);
                })
                .thenSucceed();
    }

    /**
     * Off: snow two blocks from the spot (our light gives it 12) melts all the same when Glowstone beside it gives it 14:
     * a brighter light of another kind still counts.
     */
    @GameTest(template = EMPTY, timeoutTicks = 1000)
    public static void brighterGlowstoneStillMeltsSnow(GameTestHelper helper) {
        BlockPos snow = new BlockPos(3, 1, 0);
        lightOver(helper, snow, Blocks.SNOW);
        helper.setBlock(new BlockPos(2, 1, 0), Blocks.GLOWSTONE);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(blockLight(helper, SPOT) == 15 && blockLight(helper, snow) == 14,
                        "spot lit to " + blockLight(helper, SPOT) + ", snow to " + blockLight(helper, snow)))
                .thenExecute(() -> {
                    randomTicks(helper, snow, 1);
                    helper.assertBlockNotPresent(Blocks.SNOW, snow);
                })
                .thenSucceed();
    }

    /** On: the snow in the spot melts, as near a torch. */
    @GameTest(template = EMPTY, batch = MELT, timeoutTicks = 1000)
    public static void snowMeltsWithTheConfigOn(GameTestHelper helper) {
        lightOver(helper, UNDER, Blocks.SNOW);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(blockLight(helper, UNDER) > 11,
                        "the snow is lit to " + blockLight(helper, UNDER) + ", not above 11"))
                .thenExecute(() -> {
                    randomTicks(helper, UNDER, 1);
                    helper.assertBlockNotPresent(Blocks.SNOW, UNDER);
                })
                .thenSucceed();
    }

    /** On: the ice in the spot melts to water. */
    @GameTest(template = EMPTY, batch = MELT, timeoutTicks = 1000)
    public static void iceMeltsWithTheConfigOn(GameTestHelper helper) {
        lightOver(helper, UNDER, Blocks.ICE);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(blockLight(helper, SPOT) == 15 && blockLight(helper, UNDER) > 9,
                        "spot lit to " + blockLight(helper, SPOT) + ", ice to " + blockLight(helper, UNDER)))
                .thenExecute(() -> {
                    randomTicks(helper, UNDER, 1);
                    helper.assertBlockNotPresent(Blocks.ICE, UNDER);
                })
                .thenSucceed();
    }
}
