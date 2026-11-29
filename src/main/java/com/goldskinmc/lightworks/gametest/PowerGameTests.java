package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.content.signal.SignalLampBlock;
import com.goldskinmc.lightworks.light.BeamLightBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

/**
 * Lights on electric power (server config {@code lightsNeedPower}): off, lights take no FE and offer cables nothing; on,
 * a placed light without power is dark, lights once fed, runs its buffer down and goes dark again, and on a short supply
 * dims to what the supply pays for rather than blinking.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PowerGameTests {
    private static final String EMPTY = "empty";
    private static final String POWER = "lights_need_power";
    /** Searchlight at x=1 shining east onto a wall at x=4: the spot at x=3 is at full strength. */
    private static final BlockPos LIGHT = new BlockPos(1, 2, 2);
    private static final BlockPos SPOT = new BlockPos(3, 2, 2);

    private PowerGameTests() {
    }

    @BeforeBatch(batch = POWER)
    public static void needPower(ServerLevel level) {
        LightworksConfig.setLightsNeedPower(true);
    }

    @AfterBatch(batch = POWER)
    public static void restorePower(ServerLevel level) {
        LightworksConfig.setLightsNeedPower(false);
    }

    private static void eastLightAtWall(GameTestHelper helper) {
        helper.setBlock(SPOT.east(), Blocks.STONE);
        helper.setBlock(LIGHT, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.EAST));
    }

    private static int spotLevel(GameTestHelper helper) {
        BlockState state = helper.getBlockState(SPOT);
        return state.is(LightworksBlocks.BEAM_LIGHT.get()) ? state.getValue(BeamLightBlock.LEVEL) : 0;
    }

    private static @Nullable IEnergyStorage energy(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, helper.absolutePos(pos), Direction.UP);
    }

    private static void feed(GameTestHelper helper, BlockPos pos, int fe) {
        IEnergyStorage storage = energy(helper, pos);
        helper.assertTrue(storage != null, "the light offers no energy storage");
        int taken = storage.receiveEnergy(fe, false);
        helper.assertTrue(taken == fe, "the light took " + taken + " of " + fe + " FE");
    }

    /** With the config off (the default) a light shines unfed and offers cables nothing to connect to. */
    @GameTest(template = EMPTY)
    public static void withoutTheConfigLightsNeedNoPower(GameTestHelper helper) {
        eastLightAtWall(helper);
        helper.succeedWhen(() -> {
            helper.assertTrue(spotLevel(helper) == 15, "an unfed light is dark with lightsNeedPower off");
            helper.assertTrue(energy(helper, LIGHT) == null, "the light offers energy storage with lightsNeedPower off");
        });
    }

    /** Unfed, a Searchlight is dark; 500 FE lights it, and at 10 FE a tick it is dark again within about 50 ticks. */
    @GameTest(template = EMPTY, batch = POWER, timeoutTicks = 1000)
    public static void searchlightRunsOnItsBuffer(GameTestHelper helper) {
        eastLightAtWall(helper);
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    DirectionalLightBlockEntity light = helper.getBlockEntity(LIGHT);
                    helper.assertTrue(light.lightState().unpowered(), "an unfed light is not marked as without power");
                    helper.assertTrue(spotLevel(helper) == 0, "an unfed light lights its spot");
                    feed(helper, LIGHT, 500);
                })
                .thenWaitUntil(() -> helper.assertTrue(spotLevel(helper) == 15, "500 FE did not light it"))
                .thenWaitUntil(() -> helper.assertTrue(spotLevel(helper) == 0, "the light did not go dark once its buffer ran down"))
                .thenExecute(() -> {
                    DirectionalLightBlockEntity light = helper.getBlockEntity(LIGHT);
                    helper.assertTrue(light.power().getEnergyStored() < 10, "dark with "
                            + light.power().getEnergyStored() + " FE left");
                })
                .thenSucceed();
    }

    /**
     * Fed half its cost every tick, a Searchlight settles at about half its light and stays there, taking what comes in;
     * fed its full cost, it is back at full strength.
     */
    @GameTest(template = EMPTY, batch = POWER, timeoutTicks = 1000)
    public static void shortSupplyDimsTheLight(GameTestHelper helper) {
        eastLightAtWall(helper);
        int[] perTick = {5};
        helper.onEachTick(() -> {
            if (helper.getBlockEntity(LIGHT) instanceof DirectionalLightBlockEntity) {
                feed(helper, LIGHT, perTick[0]);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(share(helper) == 7, "fed 5 of 10 FE a tick, the light is at "
                        + share(helper) + "/15 of its light, not 7"))
                .thenIdle(100)
                .thenExecute(() -> {
                    helper.assertTrue(share(helper) == 7, "the dimmed light moved to " + share(helper) + "/15");
                    helper.assertTrue(spotLevel(helper) == 7, "expected light 7 at the spot, got " + spotLevel(helper));
                    perTick[0] = 10;
                })
                .thenWaitUntil(() -> helper.assertTrue(share(helper) == LightState.FULL_POWER && spotLevel(helper) == 15,
                        "fed its full cost, the light stays at " + share(helper) + "/15"))
                .thenSucceed();
    }

    private static int share(GameTestHelper helper) {
        return helper.<DirectionalLightBlockEntity>getBlockEntity(LIGHT).lightState().powerShare();
    }

    /** A light dimmed by redstone takes less: signal 10 leaves brightness 5, a third of the full 10 FE a tick. */
    @GameTest(template = EMPTY, batch = POWER, timeoutTicks = 200)
    public static void dimmedLightTakesLess(GameTestHelper helper) {
        helper.setBlock(LIGHT.north().below(), Blocks.STONE);
        helper.setBlock(LIGHT.north(), Blocks.LIGHT_WEIGHTED_PRESSURE_PLATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.WeightedPressurePlateBlock.POWER, 10));
        eastLightAtWall(helper);
        int[] before = new int[1];
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    feed(helper, LIGHT, 2000);
                    before[0] = helper.<DirectionalLightBlockEntity>getBlockEntity(LIGHT).power().getEnergyStored();
                })
                .thenIdle(30)
                .thenExecute(() -> {
                    int used = before[0] - helper.<DirectionalLightBlockEntity>getBlockEntity(LIGHT).power().getEnergyStored();
                    // 30 ticks at 4 FE (10 x 5 / 15, rounded up), give or take a tick
                    helper.assertTrue(used >= 4 * 29 && used <= 4 * 31, "a light at brightness 5 used " + used + " FE in 30 ticks");
                    helper.assertTrue(spotLevel(helper) == 5, "expected light 5 at the spot, got " + spotLevel(helper));
                })
                .thenSucceed();
    }

    /** A Warning Light gives no block light unfed, and its usual 12 once fed. */
    @GameTest(template = EMPTY, batch = POWER, timeoutTicks = 200)
    public static void warningLightNeedsPowerToo(GameTestHelper helper) {
        BlockPos lamp = new BlockPos(2, 1, 2);
        helper.setBlock(lamp, LightworksBlocks.WARNING_LIGHT.getDefaultState());
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(helper.getBlockState(lamp).getValue(SignalLampBlock.LIGHT) == 0, "an unfed lamp gives light");
                    feed(helper, lamp, 500);
                })
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(lamp).getValue(SignalLampBlock.LIGHT) == 12,
                        "a fed lamp gives light " + helper.getBlockState(lamp).getValue(SignalLampBlock.LIGHT)))
                .thenSucceed();
    }

    /** A light saved while dark for want of power shines again as a contraption copy: moving lights need none. */
    @GameTest(template = EMPTY, batch = POWER)
    public static void contraptionCopiesNeedNoPower(GameTestHelper helper) {
        LightState dark = new LightState();
        dark.setPowerShare(0);
        CompoundTag data = new CompoundTag();
        dark.write(data);
        helper.assertTrue(LightState.of(null).brightness() == 15, "a default state is not at full brightness");
        LightState copy = LightState.of(data);
        helper.assertTrue(!copy.unpowered() && copy.brightness() == 15,
                "a contraption copy kept the missing power: brightness " + copy.brightness());
        helper.succeed();
    }
}
