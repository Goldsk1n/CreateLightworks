package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.light.BeamLightBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import com.tterrag.registrate.util.entry.BlockEntry;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Our blocks placed in water keep the water (asked for on Discord: a light placed underwater left a dry block, which
 * shader packs showed as a clear window). Placed by a player in a water source, each is waterlogged; placed in air, it is
 * not; broken, the water is left behind; a waterlogged Searchlight still lights its spot.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WaterloggedGameTests {
    private static final String EMPTY = "empty";
    private static final BlockPos FLOOR = new BlockPos(2, 1, 2);
    private static final BlockPos AT = FLOOR.above();

    private WaterloggedGameTests() {
    }

    private static List<BlockEntry<?>> blocks() {
        return List.of(LightworksBlocks.SEARCHLIGHT, LightworksBlocks.FLOODLIGHT, LightworksBlocks.HEADLIGHT,
                LightworksBlocks.PAN_TILT_HEAD, LightworksBlocks.ROTATING_BEACON, LightworksBlocks.WARNING_LIGHT,
                LightworksBlocks.TAIL_LIGHT, LightworksBlocks.BEAM_SENSOR, LightworksBlocks.EDGE_LIGHT);
    }

    /** Places {@code block} on top of the floor as a creative player's right-click does. */
    private static void place(GameTestHelper helper, BlockEntry<?> block) {
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        ItemStack stack = new ItemStack(block.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos floor = helper.absolutePos(FLOOR);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false)));
    }

    private static void check(GameTestHelper helper, boolean inWater) {
        for (BlockEntry<?> block : blocks()) {
            helper.setBlock(FLOOR, Blocks.STONE);
            helper.setBlock(AT, inWater ? Blocks.WATER : Blocks.AIR);
            place(helper, block);
            BlockState state = helper.getBlockState(AT);
            String name = block.getId().getPath();
            helper.assertTrue(state.is(block.get()), name + " was not placed (" + state + ")");
            helper.assertTrue(state.getValue(ProperWaterloggedBlock.WATERLOGGED) == inWater,
                    name + " placed " + (inWater ? "in water" : "in air") + " is waterlogged " + !inWater);
            helper.assertTrue(helper.getLevel().getFluidState(helper.absolutePos(AT)).is(Fluids.WATER) == inWater,
                    name + " holds the wrong fluid");
            helper.getLevel().destroyBlock(helper.absolutePos(AT), false);
            boolean water = helper.getLevel().getFluidState(helper.absolutePos(AT)).is(Fluids.WATER);
            helper.assertTrue(water == inWater, name + " broken leaves " + (water ? "water" : "no water"));
        }
    }

    /** Every block placed in a water source keeps it, and leaves it when broken. */
    @GameTest(template = EMPTY)
    public static void blocksPlacedInWaterAreWaterlogged(GameTestHelper helper) {
        check(helper, true);
        helper.succeed();
    }

    /** Placed in air, nothing is waterlogged and nothing leaves water behind. */
    @GameTest(template = EMPTY)
    public static void blocksPlacedInAirAreDry(GameTestHelper helper) {
        check(helper, false);
        helper.succeed();
    }

    /** A Searchlight in water shining east still lights its spot in front of the wall, in the water there too. */
    @GameTest(template = EMPTY, timeoutTicks = 1000)
    public static void waterloggedSearchlightStillShines(GameTestHelper helper) {
        BlockPos light = new BlockPos(1, 2, 2);
        BlockPos spot = new BlockPos(3, 2, 2);
        helper.setBlock(spot.east(), Blocks.STONE);
        // Without neighbour updates, so its water does not spread and fill the beam's path with flowing water
        helper.getLevel().setBlock(helper.absolutePos(light), LightworksBlocks.SEARCHLIGHT.getDefaultState()
                .setValue(DirectionalLightBlock.FACING, Direction.EAST).setValue(ProperWaterloggedBlock.WATERLOGGED, true),
                Block.UPDATE_CLIENTS);
        helper.succeedWhen(() -> {
            BlockState state = helper.getBlockState(spot);
            helper.assertTrue(state.is(LightworksBlocks.BEAM_LIGHT.get()) && state.getValue(BeamLightBlock.LEVEL) == 15,
                    "the spot is " + state);
            helper.assertTrue(helper.getBlockState(light).getValue(ProperWaterloggedBlock.WATERLOGGED),
                    "the Searchlight lost its water");
        });
    }
}
