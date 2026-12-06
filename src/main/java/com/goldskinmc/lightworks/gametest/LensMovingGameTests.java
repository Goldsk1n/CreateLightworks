package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.SensedMovingBeam;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.goldskinmc.lightworks.registry.LightworksItems;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.deployer.DeployerBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * A lens on the move and in the making: a contraption carries a light's focus and gives it back, and a Deployer with
 * Sand Paper polishes a Glass Pane into a Polished Lens.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LensMovingGameTests {
    private static final String EMPTY = "empty";
    private static final double SEARCHLIGHT_CORE = 6;

    private LensMovingGameTests() {
    }

    /**
     * A Searchlight with a lens at the narrowest on a Mechanical Bearing: once assembled, its beam on the contraption
     * (the server's copy, the one Beam Sensors read; the client's is made from the same data) is as narrow, and the
     * light placed back on disassembly still has its lens and focus. Trains carry lights the same way.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void focusKeptOnAssembledContraption(GameTestHelper helper) {
        BlockPos motor = new BlockPos(2, 1, 2);
        BlockPos bearingPos = motor.above();
        BlockPos lightPos = bearingPos.above();
        helper.setBlock(bearingPos, AllBlocks.MECHANICAL_BEARING.getDefaultState().setValue(BearingBlock.FACING, Direction.UP));
        helper.setBlock(lightPos, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP));
        DirectionalLightBlockEntity light = helper.getBlockEntity(lightPos);
        light.setLens(true, Focus.STEPS - 1, false);
        double narrow = SEARCHLIGHT_CORE * Focus.NARROWEST;
        helper.startSequence()
                // Turned, a bearing assembles; stopped, it puts the blocks back, as for a player
                .thenExecuteAfter(1, () -> helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                        .setValue(CreativeMotorBlock.FACING, Direction.UP)))
                .thenExecuteAfter(5, () -> {
                    MechanicalBearingBlockEntity bearing = helper.getBlockEntity(bearingPos);
                    helper.assertTrue(bearing.getMovedContraption() != null, "the bearing did not assemble");
                    MovementContext context = bearing.getMovedContraption().getContraption().getActors().stream()
                            .map(actor -> actor.getRight())
                            .filter(c -> c.state.is(LightworksBlocks.SEARCHLIGHT.get()))
                            .findFirst().orElse(null);
                    helper.assertTrue(context != null, "the contraption has no Searchlight actor");
                    LightState state = LightState.of(context.blockEntityData);
                    helper.assertTrue(state.lens() && state.focus() == Focus.STEPS - 1,
                            "the contraption's copy has lens " + state.lens() + ", focus " + state.focus());
                    helper.assertTrue(context.temporaryData instanceof SensedMovingBeam, "the moving light made no beam");
                    double core = ((SensedMovingBeam) context.temporaryData).shape().coreDegrees();
                    helper.assertTrue(Math.abs(core - narrow) < 1e-6, "the moving beam's core is " + core + " degrees, not "
                            + narrow);
                })
                .thenExecute(() -> helper.setBlock(motor, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(5, () -> {
                    helper.assertBlockPresent(LightworksBlocks.SEARCHLIGHT.get(), lightPos);
                    DirectionalLightBlockEntity placed = helper.getBlockEntity(lightPos);
                    LightState state = placed.lightState();
                    helper.assertTrue(state.lens() && state.focus() == Focus.STEPS - 1,
                            "placed back with lens " + state.lens() + ", focus " + state.focus());
                    double core = placed.beamShape().coreDegrees();
                    helper.assertTrue(Math.abs(core - narrow) < 1e-6, "placed back, the beam's core is " + core + " degrees");
                })
                .thenSucceed();
    }

    /** A Deployer holding Sand Paper over a Depot with a Glass Pane polishes it into a Polished Lens. */
    @GameTest(template = EMPTY, timeoutTicks = 400)
    public static void deployerPolishesTheLens(GameTestHelper helper) {
        BlockPos depot = new BlockPos(2, 1, 2);
        BlockPos deployer = new BlockPos(2, 3, 2);
        BlockPos motor = deployer.west();
        helper.setBlock(depot, AllBlocks.DEPOT.getDefaultState());
        // Facing down, its shaft runs east and west: driven from the west
        helper.setBlock(deployer, AllBlocks.DEPLOYER.getDefaultState().setValue(DeployerBlock.FACING, Direction.DOWN)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.EAST));
        helper.runAfterDelay(2, () -> {
                    ItemStack paperLeft = ItemHandlerHelper.insertItem(items(helper, deployer),
                            new ItemStack(AllItems.SAND_PAPER.get()), false);
                    helper.assertTrue(paperLeft.isEmpty(), "the Deployer took no Sand Paper");
                    ItemStack paneLeft = ItemHandlerHelper.insertItem(items(helper, depot), new ItemStack(Items.GLASS_PANE), false);
                    helper.assertTrue(paneLeft.isEmpty(), "the Depot took no Glass Pane");
                });
        helper.succeedWhen(() -> {
            IItemHandler held = items(helper, depot);
            boolean polished = false;
            for (int slot = 0; slot < held.getSlots(); slot++) {
                polished |= held.getStackInSlot(slot).is(LightworksItems.POLISHED_LENS.get());
            }
            helper.assertTrue(polished, "no Polished Lens on the Depot yet");
        });
    }

    private static IItemHandler items(GameTestHelper helper, BlockPos pos) {
        IItemHandler handler = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(pos), null);
        helper.assertTrue(handler != null, "no item handler at " + pos);
        return handler;
    }
}
