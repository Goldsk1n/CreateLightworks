package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.content.beacon.RotatingBeaconBlock;
import com.goldskinmc.lightworks.content.beacon.RotatingBeaconBlockEntity;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlock;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.light.BeamLightBlock;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import com.goldskinmc.lightworks.registry.LightworksItems;
import com.goldskinmc.lightworks.content.directional.FocusBoard;
import com.goldskinmc.lightworks.content.directional.LensFitting;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** A lens on a light, or on a Rotating Beacon, focuses its beam: set on its box; redstone still dims it. */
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
                .thenExecute(() -> light.setLens(true, Focus.PLAIN))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE))
                .thenExecute(() -> light.setLens(true, 15))
                .thenExecuteAfter(1, () -> {
                    assertCore(helper, light, SEARCHLIGHT_CORE * Focus.NARROWEST);
                    // Its own 64 blocks, or as far as the world's longest beam allows (an older config file keeps 48)
                    helper.assertTrue(light.beamShape().range() == Math.min(Focus.MAX_RANGE, LightworksConfig.maxBeamRange()),
                            "narrowest beam reaches " + light.beamShape().range());
                })
                .thenExecute(() -> light.setLens(true, 0))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE * Focus.WIDEST))
                .thenExecute(() -> light.setLens(false, 0))
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE))
                .thenSucceed();
    }

    /** Redstone dims a light with a lens as it dims every light: the focus stays on the box. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void signalDimsALightWithALens(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        // A lever on the light's side gives it signal 15, which turns a light without a lens off
        helper.setBlock(LIGHT.east(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                .setValue(LeverBlock.FACING, Direction.EAST).setValue(LeverBlock.POWERED, true));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(light.lightState().signal() == 15,
                        "light reads signal " + light.lightState().signal()))
                .thenExecute(() -> helper.assertTrue(light.lightState().brightness() == 0, "signal 15 did not dim the light"))
                .thenExecute(() -> light.setLens(true, Focus.STEPS - 1))
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(light.lightState().brightness() == 0,
                            "signal 15 left the light with a lens at " + light.lightState().brightness());
                    assertCore(helper, light, SEARCHLIGHT_CORE * Focus.NARROWEST);
                })
                .thenSucceed();
    }

    /** Contraptions, trains and Sable vehicles copy the light from its saved data: the lens and focus go with it. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void lensIsKeptInSavedData(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        helper.startSequence()
                .thenExecute(() -> light.setLens(true, 15))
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

    /** Right-clicked with a Focusing Lens, a light takes it (one used up) at its own cone; a second lens is refused. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void lensIsFittedByHand(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LightworksItems.FOCUSING_LENS.get(), 2));
        helper.startSequence()
                .thenExecute(() -> helper.useBlock(LIGHT, player))
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(light.lightState().lens(), "the light took no lens");
                    helper.assertTrue(light.lightState().focus() == Focus.PLAIN, "a new lens is not at the light's own cone");
                    helper.assertTrue(player.getMainHandItem().getCount() == 1, "fitting used "
                            + (2 - player.getMainHandItem().getCount()) + " lenses");
                    assertCore(helper, light, SEARCHLIGHT_CORE);
                })
                .thenExecute(() -> helper.useBlock(LIGHT, player))
                .thenExecuteAfter(1, () -> helper.assertTrue(player.getMainHandItem().getCount() == 1,
                        "a light with a lens took another"))
                .thenSucceed();
    }

    /** A light broken with a lens fitted drops the lens. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void brokenLightDropsItsLens(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        helper.startSequence()
                .thenExecute(() -> light.setLens(true, 12))
                .thenExecuteAfter(1, () -> helper.destroyBlock(LIGHT))
                .thenExecuteAfter(2, () -> {
                    AABB around = new AABB(helper.absolutePos(LIGHT)).inflate(2);
                    boolean dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).stream()
                            .anyMatch(e -> e.getItem().is(LightworksItems.FOCUSING_LENS.get()));
                    helper.assertTrue(dropped, "the lens was not dropped");
                })
                .thenSucceed();
    }

    /** Sand Paper's Polished Lens recipe loads on every Create in range: one of its two files, by Create's version. */
    @GameTest(template = EMPTY, timeoutTicks = 20)
    public static void polishedLensRecipeLoads(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        boolean newer = recipes.byKey(Lightworks.id("polishing/polished_lens")).isPresent();
        boolean older = recipes.byKey(Lightworks.id("polishing/polished_lens_before_create_6_0_3")).isPresent();
        helper.assertTrue(newer != older, "polishing recipes loaded: newer " + newer + ", older " + older);
        helper.succeed();
    }

    /**
     * The Focus box shows only with a lens, sits on the lens (a click on the lens's face finds it, one on the light's side
     * does not) and sets the focus.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void focusBoxSitsOnTheLensAndSetsFocus(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.startSequence()
                .thenExecute(() -> {
                    FocusBoard board = light.getBehaviour(FocusBoard.TYPE);
                    helper.assertTrue(board != null && !board.isActive(), "the Focus box shows without a lens");
                    light.setLens(true, Focus.PLAIN);
                })
                .thenExecuteAfter(1, () -> {
                    FocusBoard board = light.getBehaviour(FocusBoard.TYPE);
                    helper.assertTrue(board.isActive(), "the Focus box does not show with a lens");
                    Vec3 centre = Vec3.atCenterOf(helper.absolutePos(LIGHT));
                    Vec3 axis = light.beamDirection();
                    Vec3 onLens = centre.add(axis.scale(light.lightType().lensDistance() + 0.5 / 16));
                    helper.assertTrue(board.testHit(onLens), "a click on the lens misses its box");
                    // Placed directly on the floor it points straight up: its base, below the lens, is not the box
                    Vec3 base = centre.add(0, -0.45, 0);
                    helper.assertTrue(!board.testHit(base), "a click on the light's base finds the Focus box");
                    board.setValueSettings(player, new ValueSettings(0, 15), false);
                })
                .thenExecuteAfter(1, () -> assertCore(helper, light, SEARCHLIGHT_CORE * Focus.NARROWEST))
                .thenSucceed();
    }

    /** The beam starts at the light's own lens, with a fitted lens at any focus too (its glass slides in front). */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void beamStartsAtTheOwnLens(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        Vec3 centre = Vec3.atCenterOf(helper.absolutePos(LIGHT));
        double own = LightType.SEARCHLIGHT.lensDistance();
        helper.startSequence()
                .thenExecute(() -> assertStart(helper, light, centre, own))
                .thenExecute(() -> light.setLens(true, 0))
                .thenExecuteAfter(1, () -> assertStart(helper, light, centre, own))
                .thenExecute(() -> light.setLens(true, 15))
                .thenExecuteAfter(1, () -> assertStart(helper, light, centre, own))
                .thenSucceed();
    }

    private static void assertStart(GameTestHelper helper, DirectionalLightBlockEntity light, Vec3 centre, double expected) {
        double distance = light.beamOrigin().distanceTo(centre);
        helper.assertTrue(Math.abs(distance - expected) < 1e-6, "beam starts " + distance + " from the centre, not " + expected);
    }

    /**
     * A new focus moves the server's light blocks at once (the beam is traced again), not at the next periodic search: a
     * Floodlight on a wall shining at a stone wall 12 blocks east, from its widest focus to its narrowest.
     */
    @GameTest(template = "empty_long", timeoutTicks = 200)
    public static void newFocusMovesTheLightAtOnce(GameTestHelper helper) {
        BlockPos at = new BlockPos(0, 2, 2);
        helper.setBlock(at, LightworksBlocks.FLOODLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.EAST));
        for (int y = 0; y < 5; y++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(12, y, z), Blocks.STONE);
            }
        }
        DirectionalLightBlockEntity light = helper.getBlockEntity(at);
        java.util.List<java.util.Set<BlockPos>> seen = new java.util.ArrayList<>();
        // Checked one tick after each of three changes: the periodic re-trace (every few ticks) cannot meet all three
        int[] steps = {Focus.STEPS - 1, 0, Focus.STEPS - 1};
        var sequence = helper.startSequence()
                .thenExecute(() -> light.setLens(true, 0))
                .thenExecuteAfter(5, () -> seen.add(beamLights(helper)));
        for (int step : steps) {
            sequence = sequence.thenExecute(() -> light.setLens(true, step))
                    .thenExecuteAfter(1, () -> {
                        var now = beamLights(helper);
                        helper.assertTrue(!now.equals(seen.get(seen.size() - 1)),
                                "the light blocks stayed where the last focus put them: " + now);
                        seen.add(now);
                    });
        }
        sequence.thenSucceed();
    }

    private static java.util.Set<BlockPos> beamLights(GameTestHelper helper) {
        java.util.Set<BlockPos> found = new java.util.HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(1, 0, 0), new BlockPos(11, 4, 4))) {
            if (helper.getBlockState(pos).is(LightworksBlocks.BEAM_LIGHT.get())) {
                found.add(pos.immutable());
            }
        }
        return found;
    }

    /**
     * Fitting a lens by hand and taking it off with sneak + Wrench trace the beam again within one tick: fitting moves the
     * beam's start to the lens glass (at the plain focus the cone stays), taking it off from a set focus also changes the
     * cone. Three changes in a row, each checked one tick later, so the periodic trace cannot meet all of them.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void fittingAndRemovingTraceAtOnce(GameTestHelper helper) {
        DirectionalLightBlockEntity light = searchlight(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LightworksItems.FOCUSING_LENS.get(), 4));
        int[] before = new int[1];
        Runnable mark = () -> before[0] = light.traceCount();
        Runnable fit = () -> helper.useBlock(LIGHT, player);
        Runnable remove = () -> {
            Vec3 hit = Vec3.atCenterOf(helper.absolutePos(LIGHT));
            LensFitting.remove(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(hit, Direction.UP, helper.absolutePos(LIGHT), false)));
        };
        helper.startSequence()
                .thenExecuteAfter(5, mark)
                .thenExecute(fit)
                .thenExecuteAfter(1, () -> assertTraced(helper, light, before[0], "fitting", true))
                .thenExecuteAfter(2, () -> light.setLens(true, Focus.STEPS - 1))
                .thenExecuteAfter(3, mark)
                .thenExecute(remove)
                .thenExecuteAfter(1, () -> {
                    assertTraced(helper, light, before[0], "taking it off", false);
                    assertCore(helper, light, SEARCHLIGHT_CORE);
                })
                .thenExecuteAfter(4, mark)
                .thenExecute(fit)
                .thenExecuteAfter(1, () -> assertTraced(helper, light, before[0], "fitting again", true))
                .thenSucceed();
    }

    private static void assertTraced(GameTestHelper helper, DirectionalLightBlockEntity light, int before, String what,
            boolean fitted) {
        helper.assertTrue(light.lightState().lens() == fitted, what + " left the lens " + (fitted ? "off" : "on"));
        helper.assertTrue(light.traceCount() > before, "no trace in the tick after " + what);
    }

    private static RotatingBeaconBlockEntity beacon(GameTestHelper helper) {
        helper.setBlock(LIGHT, LightworksBlocks.ROTATING_BEACON.getDefaultState().setValue(RotatingBeaconBlock.FACING, Direction.UP));
        return helper.getBlockEntity(LIGHT);
    }

    /**
     * A Rotating Beacon takes one Focusing Lens for both its beams (owner, Dec 12): one is used, a second is refused,
     * and its Focus box, on the base's sides, not on the spinning rotor, narrows the beams.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void beaconTakesOneLensForBothBeams(GameTestHelper helper) {
        RotatingBeaconBlockEntity beacon = beacon(helper);
        double own = LightType.ROTATING_BEACON.beam().coreDegrees();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(LightworksItems.FOCUSING_LENS.get(), 2));
        helper.startSequence()
                .thenExecute(() -> {
                    FocusBoard board = beacon.getBehaviour(FocusBoard.TYPE);
                    helper.assertTrue(board != null && !board.isActive(), "the beacon's Focus box shows without a lens");
                    helper.useBlock(LIGHT, player);
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(beacon.lightState().lens(), "the beacon took no lens");
                    helper.assertTrue(player.getMainHandItem().getCount() == 1, "fitting used "
                            + (2 - player.getMainHandItem().getCount()) + " lenses");
                    helper.useBlock(LIGHT, player);
                })
                .thenExecuteAfter(1, () -> {
                    helper.assertTrue(player.getMainHandItem().getCount() == 1, "a beacon with a lens took another");
                    FocusBoard board = beacon.getBehaviour(FocusBoard.TYPE);
                    helper.assertTrue(board.isActive(), "the beacon's Focus box does not show with a lens");
                    Vec3 centre = Vec3.atCenterOf(helper.absolutePos(LIGHT));
                    // The base is 4 pixels high and 14 wide: a click on its east side's outline, halfway up
                    ValueBoxTransform.Sided slot = (ValueBoxTransform.Sided) board.getSlotPositioning();
                    slot.fromSide(Direction.EAST);
                    Vec3 onBase = new Vec3(centre.x + 7.0 / 16, centre.y - 0.5 + 2.0 / 16, centre.z);
                    helper.assertTrue(board.testHit(onBase), "a click on the base's side misses the Focus box");
                    slot.fromSide(Direction.SOUTH);
                    Vec3 onRotor = new Vec3(centre.x, centre.y + 0.3, centre.z + 7.0 / 16);
                    helper.assertTrue(!board.testHit(onRotor), "a click on the rotor finds the Focus box");
                    slot.fromSide(Direction.UP);
                    Vec3 onTop = new Vec3(centre.x, centre.y - 0.5 + 13.5 / 16, centre.z);
                    helper.assertTrue(!board.testHit(onTop), "a click on the rotor's top finds the Focus box");
                    board.setValueSettings(player, new ValueSettings(0, 15), false);
                })
                .thenExecuteAfter(1, () -> {
                    double core = beacon.beamShape().coreDegrees();
                    helper.assertTrue(Math.abs(core - own * Focus.NARROWEST) < 1e-6,
                            "the beacon's beams are " + core + " degrees at the narrowest, not " + own * Focus.NARROWEST);
                })
                .thenSucceed();
    }

    /** A beacon's lens is kept when it is saved and loaded, and a broken beacon drops it. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void beaconKeepsAndDropsItsLens(GameTestHelper helper) {
        RotatingBeaconBlockEntity beacon = beacon(helper);
        helper.startSequence()
                .thenExecute(() -> beacon.setLens(true, 11))
                .thenExecuteAfter(1, () -> {
                    CompoundTag saved = beacon.saveWithoutMetadata(helper.getLevel().registryAccess());
                    LightState state = LightState.of(saved);
                    helper.assertTrue(state.lens() && state.focus() == 11,
                            "saved data has lens " + state.lens() + ", focus " + state.focus());
                    helper.destroyBlock(LIGHT);
                })
                .thenExecuteAfter(2, () -> {
                    AABB around = new AABB(helper.absolutePos(LIGHT)).inflate(2);
                    long dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, around).stream()
                            .filter(e -> e.getItem().is(LightworksItems.FOCUSING_LENS.get()))
                            .mapToInt(e -> e.getItem().getCount()).sum();
                    helper.assertTrue(dropped == 1, "the broken beacon dropped " + dropped + " lenses");
                })
                .thenSucceed();
    }

    /**
     * A narrowed beam keeps its light in its spot and spills less round it (owner, Dec 12): a Searchlight 10 blocks from a
     * wall leaves a light block of 15 at its own cone, and 10 at the narrowest focus.
     */
    @GameTest(template = "empty_long", timeoutTicks = 100)
    public static void narrowBeamSpillsLess(GameTestHelper helper) {
        BlockPos at = new BlockPos(0, 2, 2);
        helper.setBlock(at, LightworksBlocks.SEARCHLIGHT.getDefaultState().setValue(DirectionalLightBlock.FACING, Direction.EAST));
        for (int y = 0; y < 5; y++) {
            for (int z = 0; z < 5; z++) {
                helper.setBlock(new BlockPos(10, y, z), Blocks.STONE);
            }
        }
        DirectionalLightBlockEntity light = helper.getBlockEntity(at);
        helper.startSequence()
                .thenExecute(() -> light.setLens(true, Focus.PLAIN))
                .thenExecuteAfter(5, () -> assertBrightestBeamLight(helper, 15, "at the light's own cone"))
                .thenExecute(() -> light.setLens(true, Focus.STEPS - 1))
                .thenExecuteAfter(5, () -> assertBrightestBeamLight(helper, 10, "at the narrowest"))
                .thenExecute(() -> light.setLens(true, 0))
                .thenExecuteAfter(5, () -> assertBrightestBeamLight(helper, 15, "at the widest"))
                .thenSucceed();
    }

    private static void assertBrightestBeamLight(GameTestHelper helper, int expected, String when) {
        int brightest = 0;
        for (BlockPos pos : beamLights(helper)) {
            brightest = Math.max(brightest, helper.getBlockState(pos).getValue(BeamLightBlock.LEVEL));
        }
        helper.assertTrue(brightest == expected, "brightest light block " + when + " is " + brightest + ", not " + expected);
    }
}
