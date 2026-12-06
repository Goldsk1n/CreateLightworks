package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A lens on a light focuses its beam: set on its box, or by the redstone signal, which then does not dim it. */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LensGameTests {
    private static final String EMPTY = "empty";
    private static final BlockPos LIGHT = new BlockPos(2, 1, 2);
    private static final double SEARCHLIGHT_CORE = 6;

    private LensGameTests() {
    }

    private static DirectionalLightBlockEntity searchlight(GameTestHelper helper) {
        helper.setBlock(LIGHT, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP));
        return helper.getBlockEntity(LIGHT);
    }

    private static void assertCore(GameTestHelper helper, DirectionalLightBlockEntity light, double expected) {
        double core = light.beamShape().coreDegrees();
        helper.assertTrue(Math.abs(core - expected) < 1e-6, "beam core is " + core + " degrees, not " + expected);
    }

    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void fittedLensFocusesTheBeam(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        helper.startSequence()
                .thenExecute(() -> assertCore(helper, light, SEARCHLIGHT_CORE))
                .thenExecute(() -> light.setLens(true, Focus.PLAIN, false))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE))
                .thenExecute(() -> light.setLens(true, 15, false))
                .thenExecuteAfter(1, () -> {
                    assertCore(helper, light, SEARCHLIGHT_CORE * Focus.NARROWEST);
                    helper.assertTrue(light.beamShape().range() == Focus.MAX_RANGE,
                            "narrowest beam reaches " + light.beamShape().range());
                })
                .thenExecute(() -> light.setLens(true, 0, false))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE * Focus.WIDEST))
                .thenExecute(() -> light.setLens(false, 0, false))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE))
                .thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void signalFocusesInsteadOfDimming(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        // A lever on the light's side gives it signal 15, which turns a light without a lens off
        helper.setBlock(LIGHT.east(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, Direction.EAST).setValue(LeverBlock.POWERED, true));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(light.lightState().signal() == 15,
                        "light reads signal " + light.lightState().signal()))
                .thenExecute(() -> helper.assertTrue(light.lightState().brightness() == 0, "signal 15 did not dim the light"))
                .thenExecute(() -> light.setLens(true, Focus.PLAIN, true))
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(light.lightState().brightness() == 15,
                            "focusing signal dimmed the light to " + light.lightState().brightness());
                    assertCore(helper, light, SEARCHLIGHT_CORE * Focus.NARROWEST);
                })
                .thenSucceed();
    }

    /** Contraptions, trains and Sable vehicles copy the light from its saved data: the lens and focus go with it. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void lensIsKeptInSavedData(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        helper.startSequence()
                .thenExecute(() -> light.setLens(true, 15, false))
                .thenExecuteAfter(1, () -> {
                    CompoundTag tag = light.saveWithoutMetadata(helper.getLevel().registryAccess());
                    LightState copy = LightState.of(tag);
                    helper.assertTrue(copy.lens() && copy.focus() == 15, "copy lost the lens or its focus");
                    double core = copy.shape(LightType.SEARCHLIGHT).coreDegrees();
                    helper.assertTrue(Math.abs(core - SEARCHLIGHT_CORE * Focus.NARROWEST) < 1e-6,
                            "copy's beam core is " + core + " degrees");
                })
                .thenSucceed();
    }
}
