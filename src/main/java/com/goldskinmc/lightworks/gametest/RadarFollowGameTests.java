package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlock;
import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlockEntity;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A Pan-Tilt Head linked to a radar network turns the light on top toward the contact the network has selected, only
 * while its shaft turns. Create: Radars is not needed: the head's stand-in contact takes the radar's place.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RadarFollowGameTests {
    private static final String EMPTY = "empty";
    private static final BlockPos MOTOR = new BlockPos(2, 1, 2);
    private static final BlockPos HEAD = MOTOR.above();
    private static final BlockPos LIGHT = HEAD.above();
    /** Where the stand-in contact is, from the light's centre: east and up. */
    private static final Vec3 OFFSET = new Vec3(10, 5, 0);

    private RadarFollowGameTests() {
    }

    /** A motor under a head under a Searchlight, all facing up; the head linked, following a point east and up. */
    private static PanTiltHeadBlockEntity build(GameTestHelper helper, int rpm) {
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.UP));
        helper.setBlock(HEAD, LightworksBlocks.PAN_TILT_HEAD.getDefaultState().setValue(PanTiltHeadBlock.FACING, Direction.UP));
        helper.setBlock(LIGHT, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.UP));
        if (helper.getBlockEntity(MOTOR) instanceof SmartBlockEntity motor) {
            ScrollValueBehaviour speed = motor.getBehaviour(ScrollValueBehaviour.TYPE);
            if (speed != null) {
                speed.setValue(rpm);
            }
        }
        PanTiltHeadBlockEntity head = helper.getBlockEntity(HEAD);
        head.linkRadarNetwork(helper.absolutePos(HEAD));
        head.setTestContact(Vec3.atCenterOf(helper.absolutePos(LIGHT)).add(OFFSET));
        return head;
    }

    private static double degreesOff(DirectionalLightBlockEntity light) {
        return Math.toDegrees(Math.acos(Math.min(1, light.beamDirection().dot(OFFSET.normalize()))));
    }

    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void linkedHeadTurnsTheLightToTheContact(GameTestHelper helper) {
        build(helper, 32);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    PanTiltHeadBlockEntity head = helper.getBlockEntity(HEAD);
                    DirectionalLightBlockEntity light = helper.getBlockEntity(LIGHT);
                    helper.assertTrue(head.following(), "head does not follow");
                    helper.assertTrue(degreesOff(light) < 1, "beam is " + degreesOff(light) + " degrees off the contact");
                })
                .thenSucceed();
    }

    /** No rotation, no movement: the head follows but cannot turn, and the beam stays where it was. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void headWithoutRotationHoldsStill(GameTestHelper helper) {
        build(helper, 0);
        Vec3[] before = new Vec3[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(((PanTiltHeadBlockEntity) helper.getBlockEntity(HEAD)).following(),
                        "head does not follow"))
                .thenExecute(() -> before[0] = ((DirectionalLightBlockEntity) helper.getBlockEntity(LIGHT)).beamDirection())
                .thenExecuteAfter(20, () -> {
                    DirectionalLightBlockEntity light = helper.getBlockEntity(LIGHT);
                    helper.assertTrue(light.beamDirection().distanceTo(before[0]) < 1e-6,
                            "beam moved without rotation: " + before[0] + " then " + light.beamDirection());
                    helper.assertTrue(!((PanTiltHeadBlockEntity) helper.getBlockEntity(HEAD)).turning(),
                            "a head that cannot move counts as turning");
                })
                .thenSucceed();
    }

    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void unlinkedHeadStopsFollowing(GameTestHelper helper) {
        build(helper, 32);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(((PanTiltHeadBlockEntity) helper.getBlockEntity(HEAD)).following(),
                        "head does not follow"))
                .thenExecute(() -> ((PanTiltHeadBlockEntity) helper.getBlockEntity(HEAD)).linkRadarNetwork(null))
                .thenExecuteAfter(2, () -> helper.assertTrue(!((PanTiltHeadBlockEntity) helper.getBlockEntity(HEAD)).following(),
                        "unlinked head still follows"))
                .thenSucceed();
    }
}
