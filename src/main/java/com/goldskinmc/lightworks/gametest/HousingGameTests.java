package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.content.beacon.RotatingBeaconBlockEntity;
import com.goldskinmc.lightworks.content.directional.AimBoard;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.content.signal.SignalLampBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Housings: a casing gives a light its metal's finish for free, as Create encases a shaft; Brass and Train Casing are not
 * taken; sneak + Wrench takes the finish off, then picks the light up as before.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HousingGameTests {
    private HousingGameTests() {
    }

    private static Housing housing(GameTestHelper helper, BlockPos pos) {
        return helper.getBlockState(pos).getValue(Housing.PROPERTY);
    }

    private static Player holding(GameTestHelper helper, ItemStack stack) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return player;
    }

    /** Sneak + Wrench on the block, as Create's Wrench calls it. */
    private static void sneakWrench(GameTestHelper helper, BlockPos pos, Player player) {
        player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
        player.setShiftKeyDown(true);
        BlockPos world = helper.absolutePos(pos);
        BlockState state = helper.getBlockState(pos);
        UseOnContext context = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(world), Direction.UP, world, false));
        ((IWrenchable) state.getBlock()).onSneakWrenched(state, context);
    }

    @GameTest(template = "empty")
    public static void casingsGiveTheirFinishForFree(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP));
        helper.assertTrue(housing(helper, pos) == Housing.DEFAULT, "a placed light should have no housing");
        Object[][] cases = {{AllBlocks.ANDESITE_CASING.asStack(2), Housing.ANDESITE},
                {AllBlocks.COPPER_CASING.asStack(2), Housing.COPPER},
                {AllBlocks.INDUSTRIAL_IRON_BLOCK.asStack(2), Housing.INDUSTRIAL_IRON}};
        for (Object[] c : cases) {
            Player player = holding(helper, (ItemStack) c[0]);
            helper.useBlock(pos, player);
            helper.assertTrue(housing(helper, pos) == c[1], "expected " + c[1] + ", got " + housing(helper, pos));
            helper.assertTrue(player.getMainHandItem().getCount() == 2, "a casing should not be used up");
        }
        helper.assertTrue(helper.getBlockEntity(pos) instanceof DirectionalLightBlockEntity, "the light lost its block entity");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void brassAndTrainCasingAreNotTaken(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.FLOODLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP)
                .setValue(Housing.PROPERTY, Housing.COPPER));
        for (ItemStack stack : new ItemStack[] {AllBlocks.BRASS_CASING.asStack(), AllBlocks.RAILWAY_CASING.asStack()}) {
            helper.assertTrue(Housing.of(stack) == null, stack + " should give no housing");
            helper.useBlock(pos, holding(helper, stack));
            helper.assertTrue(housing(helper, pos) == Housing.COPPER, stack + " changed the housing");
        }
        helper.succeed();
    }

    /** Casings, like dyes, act on the light: its Pan and Tilt boxes let them through. */
    @GameTest(template = "empty")
    public static void casingsPassTheAimBoards(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.HEADLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP));
        DirectionalLightBlockEntity light = helper.getBlockEntity(pos);
        for (AimBoard board : new AimBoard[] {light.getBehaviour(AimBoard.PAN), light.getBehaviour(AimBoard.TILT)}) {
            helper.assertTrue(board.bypassesInput(AllBlocks.COPPER_CASING.asStack()), "a casing stops at a box");
            helper.assertFalse(board.bypassesInput(AllBlocks.BRASS_CASING.asStack()), "Brass Casing skips the box");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void sneakWrenchTakesTheFinishOffFirst(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP)
                .setValue(Housing.PROPERTY, Housing.ANDESITE));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        sneakWrench(helper, pos, player);
        helper.assertTrue(helper.getBlockState(pos).is(LightworksBlocks.SEARCHLIGHT.get()), "the light should stay");
        helper.assertTrue(housing(helper, pos) == Housing.DEFAULT, "sneak + Wrench should take the housing off");
        sneakWrench(helper, pos, player);
        helper.assertBlockNotPresent(LightworksBlocks.SEARCHLIGHT.get(), pos);
        helper.succeed();
    }

    /** The Rotating Beacon is kinetic: it changes housing as Create's encased blocks do, keeping its block entity. */
    @GameTest(template = "empty")
    public static void beaconTakesAndLosesAHousing(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.ROTATING_BEACON.getDefaultState());
        Player player = holding(helper, AllBlocks.COPPER_CASING.asStack());
        helper.useBlock(pos, player);
        helper.assertTrue(housing(helper, pos) == Housing.COPPER, "the beacon took no housing");
        helper.assertTrue(helper.getBlockEntity(pos) instanceof RotatingBeaconBlockEntity, "the beacon lost its block entity");
        sneakWrench(helper, pos, player);
        helper.assertTrue(housing(helper, pos) == Housing.DEFAULT, "sneak + Wrench left the beacon's housing on");
        helper.assertTrue(helper.getBlockState(pos).is(LightworksBlocks.ROTATING_BEACON.get()), "the beacon should stay");
        helper.succeed();
    }

    /** A Warning Light keeps its housing while its pattern sets its block light every tick. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void lampKeepsItsHousingWhileBlinking(GameTestHelper helper) {
        BlockPos pos = new BlockPos(2, 1, 2);
        helper.setBlock(pos, LightworksBlocks.WARNING_LIGHT.getDefaultState().setValue(SignalLampBlock.FACING, Direction.UP));
        helper.useBlock(pos, holding(helper, AllBlocks.INDUSTRIAL_IRON_BLOCK.asStack()));
        helper.assertTrue(housing(helper, pos) == Housing.INDUSTRIAL_IRON, "the lamp took no housing");
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(housing(helper, pos) == Housing.INDUSTRIAL_IRON, "the lamp lost its housing while blinking");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void housedPartsAreNamedByMetal(GameTestHelper helper) {
        helper.assertTrue(Housing.DEFAULT.part("searchlight/head").equals("searchlight/head"), "default keeps its part");
        helper.assertTrue(Housing.COPPER.part("searchlight/head").equals("searchlight/head_copper"), "copper part name");
        helper.assertTrue(Housing.INDUSTRIAL_IRON.part("tail_light/base").equals("tail_light/base_industrial_iron"),
                "industrial iron part name");
        helper.succeed();
    }
}
