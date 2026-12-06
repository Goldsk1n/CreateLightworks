package com.goldskinmc.lightworks.ponder;

import com.simibubi.create.AllBlocks;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.beam.Aim;
import com.goldskinmc.lightworks.beam.Focus;
import com.simibubi.create.content.kinetics.deployer.DeployerBlockEntity;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.beacon.RotatingBeaconBlockEntity;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlockEntity;
import com.goldskinmc.lightworks.content.sensor.BeamSensorBlock;
import com.goldskinmc.lightworks.content.sensor.BeamSensorBlockEntity;
import com.goldskinmc.lightworks.content.signal.EdgeLightBlock;
import com.goldskinmc.lightworks.content.signal.SignalLampBlockEntity;
import com.goldskinmc.lightworks.content.signal.WarningPattern;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.goldskinmc.lightworks.registry.LightworksComponents;
import com.goldskinmc.lightworks.registry.LightworksItems;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.redstone.analogLever.AnalogLeverBlockEntity;
import com.simibubi.create.content.redstone.nixieTube.NixieTubeBlockEntity;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import com.simibubi.create.infrastructure.ponder.AllCreatePonderTags;
import com.tterrag.registrate.util.entry.ItemProviderEntry;
import com.tterrag.registrate.util.entry.RegistryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The Ponder scenes, one per block, built on the schematics from {@link PonderSchematics}. Ponder worlds
 * have no light and no redstone updates, so scenes set what a light would read (signal, brightness,
 * colour, aim) on its block entity directly; the beams are real, traced inside the scene.
 */
final class LightworksScenes {
    static final ResourceLocation LIGHTS = Lightworks.id("lights");

    private LightworksScenes() {
    }

    static void register(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        PonderSceneRegistrationHelper<ItemProviderEntry<?, ?>> scenes = helper.withKeyFunction(RegistryEntry::getId);
        scenes.forComponents(LightworksBlocks.SEARCHLIGHT).addStoryBoard("searchlight", LightworksScenes::searchlight, LIGHTS);
        scenes.forComponents(LightworksBlocks.FLOODLIGHT).addStoryBoard("floodlight", LightworksScenes::floodlight, LIGHTS);
        scenes.forComponents(LightworksBlocks.PAN_TILT_HEAD)
                .addStoryBoard("pan_tilt_head", LightworksScenes::panTiltHead, LIGHTS);
        scenes.forComponents(LightworksBlocks.ROTATING_BEACON)
                .addStoryBoard("rotating_beacon", LightworksScenes::rotatingBeacon, LIGHTS);
        scenes.forComponents(LightworksBlocks.WARNING_LIGHT)
                .addStoryBoard("warning_light", LightworksScenes::warningLight, LIGHTS);
        scenes.forComponents(LightworksBlocks.HEADLIGHT).addStoryBoard("headlight", LightworksScenes::headlight, LIGHTS);
        scenes.forComponents(LightworksBlocks.TAIL_LIGHT).addStoryBoard("tail_light", LightworksScenes::tailLight, LIGHTS);
        scenes.forComponents(LightworksBlocks.EDGE_LIGHT)
                .addStoryBoard("edge_light", LightworksScenes::edgeLight, LIGHTS);
        scenes.forComponents(LightworksBlocks.BEAM_SENSOR)
                .addStoryBoard("beam_sensor", LightworksScenes::beamSensor, LIGHTS);
        scenes.forComponents(LightworksItems.FLASHLIGHT).addStoryBoard("flashlight", LightworksScenes::flashlight, LIGHTS);
        // A second scene for every light that takes a housing, and under the casings that give one, as Create shows its
        // encasing scene under shafts and casings
        scenes.forComponents(LightworksBlocks.SEARCHLIGHT, LightworksBlocks.FLOODLIGHT, LightworksBlocks.HEADLIGHT,
                        LightworksBlocks.ROTATING_BEACON, LightworksBlocks.WARNING_LIGHT, LightworksBlocks.TAIL_LIGHT,
                        AllBlocks.ANDESITE_CASING, AllBlocks.COPPER_CASING, AllBlocks.INDUSTRIAL_IRON_BLOCK)
                .addStoryBoard("housing", LightworksScenes::housing, LIGHTS);
        // The lens: under both lens items, and after the housing for every light that takes one
        scenes.forComponents(LightworksItems.FOCUSING_LENS, LightworksItems.POLISHED_LENS, LightworksBlocks.SEARCHLIGHT,
                        LightworksBlocks.FLOODLIGHT, LightworksBlocks.HEADLIGHT)
                .addStoryBoard("focusing_lens", LightworksScenes::focusingLens, LIGHTS);
    }

    static void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag(LIGHTS)
                .addToIndex()
                .item(LightworksBlocks.SEARCHLIGHT.get(), true, false)
                .title("Lightworks")
                .description("Lights that keep working on anything Create builds")
                .register();
        PonderTagRegistrationHelper<ItemProviderEntry<?, ?>> tags = helper.withKeyFunction(RegistryEntry::getId);
        tags.addToTag(LIGHTS)
                .add(LightworksBlocks.SEARCHLIGHT)
                .add(LightworksBlocks.FLOODLIGHT)
                .add(LightworksBlocks.PAN_TILT_HEAD)
                .add(LightworksBlocks.ROTATING_BEACON)
                .add(LightworksBlocks.WARNING_LIGHT)
                .add(LightworksBlocks.HEADLIGHT)
                .add(LightworksBlocks.TAIL_LIGHT)
                .add(LightworksBlocks.EDGE_LIGHT)
                .add(LightworksBlocks.BEAM_SENSOR)
                .add(LightworksItems.FLASHLIGHT)
                .add(LightworksItems.FOCUSING_LENS);
        tags.addToTag(AllCreatePonderTags.KINETIC_APPLIANCES)
                .add(LightworksBlocks.PAN_TILT_HEAD)
                .add(LightworksBlocks.ROTATING_BEACON);
    }

    static void searchlight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("searchlight", "Lighting a spot with a Searchlight");
        scene.configureBasePlate(0, 0, Layouts.Searchlight.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos light = Layouts.Searchlight.LIGHT;
        BlockPos target = Layouts.Searchlight.TARGET;
        scene.world().showSection(util.select().fromTo(Layouts.Searchlight.WALL_FROM, Layouts.Searchlight.WALL_TO),
                Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(light), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.WHITE, "target", util.select().position(target), 80);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("Searchlights throw a long, narrow beam")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(target, Direction.WEST));
        scene.idle(70);
        Vec3 top = util.vector().topOf(light);
        scene.overlay().showText(60)
                .text("It lights the block it lands on")
                .placeNearTarget()
                .pointAt(top);
        scene.idle(70);

        Vec3 boards = util.vector().blockSurface(light, Direction.WEST).add(0, -0.25, 0);
        scene.overlay().showControls(boards, Pointing.LEFT, 40).rightClick();
        scene.idle(7);
        aim(scene, util, light, Direction.UP,
                PonderSchematics.face(Layouts.Searchlight.TARGET_AFTER_AIM, Direction.WEST));
        scene.overlay().showText(70).attachKeyFrame().sharedText("aim").placeNearTarget().pointAt(boards);
        scene.idle(80);

        BlockPos lever = Layouts.Searchlight.LEVER;
        scene.world().showSection(util.select().position(lever), Direction.DOWN);
        scene.idle(15);
        scene.world().toggleRedstonePower(util.select().position(lever));
        scene.effects().indicateRedstone(lever);
        power(scene, util, light, 15);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .sharedText("redstone")
                .placeNearTarget()
                .pointAt(util.vector().topOf(lever));
        scene.idle(80);
        scene.world().toggleRedstonePower(util.select().position(lever));
        power(scene, util, light, 0);
        scene.idle(20);

        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(new ItemStack(Items.LIGHT_BLUE_DYE));
        scene.idle(7);
        dye(scene, util, light, DyeColor.LIGHT_BLUE);
        scene.overlay().showText(60).attachKeyFrame().sharedText("dye").placeNearTarget().pointAt(top);
        scene.idle(70);

        scene.overlay().showText(80)
                .text("On moving vehicles, the beam still lands where it points")
                .placeNearTarget()
                .pointAt(top);
        scene.idle(90);
        scene.markAsFinished();
    }

    /** Housings ({@link Housing}): a casing gives a light its metal's finish, for free; sneak + Wrench takes it off. */
    static void housing(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("housing", "Housing a light");
        scene.configureBasePlate(0, 0, Layouts.Housing.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos searchlight = Layouts.Housing.SEARCHLIGHT;
        BlockPos warning = Layouts.Housing.WARNING;
        BlockPos beacon = Layouts.Housing.BEACON;
        // Unlit, so its finish is what catches the eye, not its beams
        edit(scene, util, beacon, RotatingBeaconBlockEntity.class, state -> state.setBrightness(0));
        scene.world().showSection(util.select().fromTo(Layouts.Housing.WALL_FROM, Layouts.Housing.WALL_TO), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(searchlight), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(warning), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(beacon), Direction.DOWN);
        scene.idle(20);

        Vec3 searchlightTop = util.vector().topOf(searchlight);
        scene.overlay().showText(60)
                .text("Lights can take the finish of Create's casings")
                .placeNearTarget()
                .pointAt(searchlightTop);
        scene.idle(70);

        scene.overlay().showControls(searchlightTop, Pointing.DOWN, 40).rightClick()
                .withItem(AllBlocks.ANDESITE_CASING.asStack());
        scene.idle(7);
        house(scene, searchlight, Housing.ANDESITE);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("Right-click one with a casing to put it on")
                .placeNearTarget()
                .pointAt(searchlightTop);
        scene.idle(70);

        Vec3 warningTop = util.vector().topOf(warning).add(0, -0.375, 0);
        scene.overlay().showControls(warningTop, Pointing.DOWN, 30).rightClick()
                .withItem(AllBlocks.COPPER_CASING.asStack());
        scene.idle(7);
        house(scene, warning, Housing.COPPER);
        scene.idle(30);

        Vec3 beaconTop = util.vector().topOf(beacon).add(0, -0.2, 0);
        scene.overlay().showControls(beaconTop, Pointing.DOWN, 40).rightClick()
                .withItem(AllBlocks.INDUSTRIAL_IRON_BLOCK.asStack());
        scene.idle(7);
        house(scene, beacon, Housing.INDUSTRIAL_IRON);
        scene.overlay().showText(50)
                .text("An Industrial Iron Block works too")
                .placeNearTarget()
                .pointAt(beaconTop);
        scene.idle(60);
        scene.overlay().showText(50)
                .text("The casing is not used up")
                .placeNearTarget()
                .pointAt(warningTop);
        scene.idle(60);

        scene.overlay().showControls(searchlightTop, Pointing.DOWN, 40).rightClick().whileSneaking()
                .withItem(AllItems.WRENCH.asStack());
        scene.idle(7);
        house(scene, searchlight, Housing.DEFAULT);
        scene.overlay().showText(50)
                .attachKeyFrame()
                .text("Sneak + Wrench takes it off")
                .placeNearTarget()
                .pointAt(searchlightTop);
        scene.idle(60);
        scene.markAsFinished();
    }

    /**
     * The Focusing Lens: polished from a Glass Pane by a Deployer with Sand Paper, then fitted to a Searchlight, whose
     * Focus box narrows and widens the beam; its second row hands the focus to redstone; sneak + Wrench takes it off.
     */
    static void focusingLens(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("focusing_lens", "Focusing a beam with a lens");
        scene.configureBasePlate(0, 0, Layouts.Lens.SIZE);
        scene.showBasePlate();
        scene.idle(10);

        BlockPos depot = Layouts.Lens.DEPOT;
        BlockPos deployer = Layouts.Lens.DEPLOYER;
        Selection press = util.select().position(deployer).add(util.select().position(Layouts.Lens.MOTOR));
        scene.world().showSection(util.select().position(depot), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(press, Direction.DOWN);
        scene.world().setKineticSpeed(press, 32);
        scene.idle(10);
        ItemStack paper = AllItems.SAND_PAPER.asStack();
        Vec3 deployerSide = util.vector().blockSurface(deployer, Direction.NORTH);
        scene.overlay().showControls(deployerSide, Pointing.LEFT, 30).withItem(paper);
        scene.idle(7);
        scene.world().modifyBlockEntityNBT(util.select().position(deployer), DeployerBlockEntity.class,
                nbt -> nbt.put("HeldItem", paper.saveOptional(scene.world().getHolderLookupProvider())));
        scene.idle(10);
        ItemStack pane = new ItemStack(Items.GLASS_PANE);
        scene.world().createItemOnBeltLike(depot, Direction.NORTH, pane);
        scene.idle(10);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Sand Paper polishes a Glass Pane into a Polished Lens")
                .placeNearTarget()
                .pointAt(deployerSide);
        scene.idle(20);
        scene.world().moveDeployer(deployer, 1, 25);
        scene.idle(25);
        scene.world().moveDeployer(deployer, -1, 25);
        scene.world().removeItemsFromBelt(depot);
        ItemStack polished = LightworksItems.POLISHED_LENS.asStack();
        scene.world().createItemOnBeltLike(depot, Direction.UP, polished);
        scene.idle(35);

        Vec3 depotTop = util.vector().topOf(depot);
        scene.overlay().showControls(depotTop, Pointing.DOWN, 50).withItem(LightworksItems.FOCUSING_LENS.asStack());
        scene.overlay().showText(60)
                .text("Four Brass Nuggets round it make a Focusing Lens")
                .placeNearTarget()
                .pointAt(depotTop);
        scene.idle(70);

        scene.world().hideSection(press, Direction.UP);
        scene.idle(5);
        scene.world().hideSection(util.select().position(depot), Direction.UP);
        scene.idle(15);
        // Hidden blocks are still in the scene's world, and the beam would stop on the Depot
        scene.world().setBlocks(press.add(util.select().position(depot)), Blocks.AIR.defaultBlockState(), false);

        BlockPos light = Layouts.Lens.LIGHT;
        scene.world().showSection(util.select().fromTo(Layouts.Lens.PILLAR_FROM, Layouts.Lens.PILLAR_TO), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(light), Direction.DOWN);
        scene.idle(20);

        Vec3 lens = util.vector().centerOf(light).add(0, -0.2, -0.4);
        scene.overlay().showControls(lens, Pointing.LEFT, 40).rightClick()
                .withItem(LightworksItems.FOCUSING_LENS.asStack());
        scene.idle(7);
        focus(scene, util, light, true, Focus.PLAIN, false);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Right-click a Searchlight, Floodlight or Headlight with a Focusing Lens")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(80);

        // Hold right-click on the lens, then its first row: the bubble shows one icon, so the row comes second
        scene.overlay().showControls(lens, Pointing.LEFT, 25).rightClick();
        scene.idle(25);
        scene.overlay().showControls(lens, Pointing.LEFT, 40).showing(FOCUS_ROW);
        scene.idle(7);
        slideFocus(scene, util, light, Focus.PLAIN, Focus.STEPS - 1);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Its Focus box on the lens sets the beam's width")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(80);
        Vec3 spot = util.vector().topOf(Layouts.Lens.TARGET);
        // Not in blocks: the server's maxBeamRange can shorten every beam
        scene.overlay().showText(60)
                .text("A narrow beam reaches nearly twice as far")
                .placeNearTarget()
                .pointAt(spot);
        scene.idle(70);
        slideFocus(scene, util, light, Focus.STEPS - 1, 0);
        scene.overlay().showText(50)
                .text("A wide beam lights more")
                .placeNearTarget()
                .pointAt(spot);
        scene.idle(60);

        BlockPos lever = Layouts.Lens.LEVER;
        scene.world().showSection(util.select().position(lever), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showControls(lens, Pointing.LEFT, 25).rightClick();
        scene.idle(25);
        scene.overlay().showControls(lens, Pointing.LEFT, 50).showing(REDSTONE_ROW);
        scene.idle(7);
        focus(scene, util, light, true, 0, true);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Hold right-click on the lens and pick the ⚡ row")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(80);
        scene.world().toggleRedstonePower(util.select().position(lever));
        scene.effects().indicateRedstone(lever);
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> {
            state.setSignal(15);
            state.setBrightness(15);
        });
        scene.overlay().showText(70)
                .text("A redstone signal narrows the beam; the light stays lit")
                .placeNearTarget()
                .pointAt(util.vector().topOf(lever));
        scene.idle(80);
        scene.world().toggleRedstonePower(util.select().position(lever));
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> state.setSignal(0));
        scene.idle(20);

        scene.overlay().showControls(lens, Pointing.LEFT, 40).rightClick().whileSneaking()
                .withItem(AllItems.WRENCH.asStack());
        scene.idle(7);
        focus(scene, util, light, false, Focus.PLAIN, false);
        scene.overlay().showText(50)
                .attachKeyFrame()
                .text("Sneak + Wrench takes the lens off")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(60);
        scene.markAsFinished();
    }

    /** The Focus box's two rows as its board marks them, for Ponder's control bubble. */
    private static final ScreenElement FOCUS_ROW = new Glyph("◎");
    private static final ScreenElement REDSTONE_ROW = new Glyph("⚡");

    /** A board row's sign drawn twice size in the bubble's 16-pixel icon square. */
    private record Glyph(String text) implements ScreenElement {
        @Override
        public void render(GuiGraphics graphics, int x, int y) {
            Font font = Minecraft.getInstance().font;
            // Plain: bold fills the ◎ in at this size
            Component label = Component.literal(text);
            graphics.pose().pushPose();
            graphics.pose().translate(x + 8 - font.width(label), y, 0);
            graphics.pose().scale(2, 2, 1);
            graphics.drawString(font, label, 0, 0, 0xFFFFFF, false);
            graphics.pose().popPose();
        }
    }

    private static void focus(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, boolean lens, int step,
            boolean byRedstone) {
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> {
            state.setLens(lens);
            state.setFocus(step);
            state.setFocusByRedstone(byRedstone);
        });
    }

    /** Steps the focus from one value to another a step every 2 ticks, as dragging the box's slider does. */
    private static void slideFocus(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, int from, int to) {
        int step = from < to ? 1 : -1;
        for (int value = from + step; value != to + step; value += step) {
            focus(scene, util, light, true, value, false);
            scene.idle(2);
        }
    }

    private static void house(CreateSceneBuilder scene, BlockPos light, Housing housing) {
        scene.world().modifyBlock(light, state -> state.setValue(Housing.PROPERTY, housing), false);
    }

    static void floodlight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("floodlight", "Lighting an area with a Floodlight");
        scene.configureBasePlate(0, 0, Layouts.Floodlight.SIZE);
        // Taller than the other scenes: the lamp hangs high enough for its whole beam to land on the plate
        scene.scaleSceneView(0.8f);
        scene.setSceneOffsetY(-1.5f);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos light = Layouts.Floodlight.LIGHT;
        BlockPos target = Layouts.Floodlight.TARGET;
        scene.world().showSection(util.select().fromTo(Layouts.Floodlight.PILLAR_FROM, Layouts.Floodlight.PILLAR_TO)
                .add(util.select().fromTo(Layouts.Floodlight.ARM_FROM, Layouts.Floodlight.ARM_TO)), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(light), Direction.WEST);
        scene.idle(20);

        scene.overlay().showOutline(PonderPalette.WHITE, "area", util.select().fromTo(target.offset(-2, 0, -2),
                target.offset(2, 0, 2)), 60);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("Floodlights spread a wide beam")
                .placeNearTarget()
                .pointAt(util.vector().topOf(target));
        scene.idle(70);
        Vec3 side = util.vector().blockSurface(light, Direction.WEST);
        scene.overlay().showText(80)
                .text("Mount one high and aim it down to light an area")
                .placeNearTarget()
                .pointAt(side);
        scene.idle(90);

        Vec3 front = side;
        Vec3 boards = side.add(0, -0.25, 0);
        scene.overlay().showControls(boards, Pointing.LEFT, 40).rightClick();
        scene.idle(7);
        aim(scene, util, light, Direction.DOWN,
                PonderSchematics.face(Layouts.Floodlight.TARGET_AFTER_AIM, Direction.UP));
        scene.overlay().showText(70).attachKeyFrame().sharedText("aim").placeNearTarget().pointAt(boards);
        scene.idle(80);
        scene.overlay().showText(60)
                .text("It mounts on floors, walls and ceilings")
                .placeNearTarget()
                .pointAt(side);
        scene.idle(70);

        scene.overlay().showControls(front, Pointing.LEFT, 40).rightClick().withItem(new ItemStack(Items.RED_DYE));
        scene.idle(7);
        dye(scene, util, light, DyeColor.RED);
        scene.overlay().showText(60).attachKeyFrame().sharedText("dye").placeNearTarget().pointAt(front);
        scene.idle(70);
        scene.markAsFinished();
    }

    static void headlight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("headlight", "Headlights on vehicles");
        scene.configureBasePlate(0, 0, Layouts.Cart.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos front = Layouts.Cart.FRONT;
        BlockPos rear = Layouts.Cart.REAR;
        ElementLink<WorldSectionElement> cart = scene.world().showIndependentSection(
                util.select().fromTo(rear, front), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showText(70)
                .text("Headlights light the way ahead of a vehicle")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(front, Direction.EAST));
        scene.idle(80);

        brightness(scene, util, rear, 0);
        scene.overlay().showText(90)
                .attachKeyFrame()
                .text("On the move, only those facing forward light up")
                .placeNearTarget()
                .pointAt(util.vector().topOf(front));
        scene.world().moveSection(cart, new Vec3(1, 0, 0), 40);
        scene.idle(100);

        brightness(scene, util, front, 0);
        brightness(scene, util, rear, 15);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("When it reverses, they swap over")
                .placeNearTarget()
                .pointAt(util.vector().topOf(rear.offset(1, 0, 0)));
        scene.world().moveSection(cart, new Vec3(-2, 0, 0), 60);
        scene.idle(80);

        power(scene, util, front, 4);
        power(scene, util, rear, 4);
        scene.overlay().showText(90)
                .attachKeyFrame()
                .text("Power one with redstone before assembly to keep it lit both ways")
                .placeNearTarget()
                .pointAt(util.vector().topOf(rear.offset(-1, 0, 0)));
        scene.world().moveSection(cart, new Vec3(1, 0, 0), 40);
        scene.idle(100);
        scene.markAsFinished();
    }

    static void tailLight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("tail_light", "Tail and Brake Lights");
        scene.configureBasePlate(0, 0, Layouts.Cart.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos front = Layouts.Cart.FRONT;
        BlockPos tail = Layouts.Cart.REAR;
        ElementLink<WorldSectionElement> cart = scene.world().showIndependentSection(
                util.select().fromTo(tail, front), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showText(80)
                .text("Tail and Brake Lights glow dim red at the back")
                .placeNearTarget()
                .pointAt(onLamp(tail, 13, 8, 8));
        scene.idle(90);

        scene.world().moveSection(cart, new Vec3(1, 0, 0), 40);
        scene.idle(40);
        brake(scene, tail);
        scene.overlay().showText(90)
                .attachKeyFrame()
                .text("They brighten for a second when the vehicle slows or stops")
                .placeNearTarget()
                .pointAt(onLamp(tail.offset(1, 0, 0), 13, 8, 8));
        scene.idle(100);

        brightness(scene, util, front, 0);
        scene.world().moveSection(cart, new Vec3(-2, 0, 0), 50);
        scene.idle(50);
        brake(scene, tail);
        scene.overlay().showText(70)
                .text("Placed in the world, they just glow")
                .placeNearTarget()
                .pointAt(onLamp(tail.offset(-1, 0, 0), 13, 8, 8));
        scene.idle(80);
        scene.markAsFinished();
    }

    static void panTiltHead(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pan_tilt_head", "Sweeping a light with the Pan-Tilt Head");
        scene.configureBasePlate(0, 0, Layouts.PanTilt.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos motor = Layouts.PanTilt.MOTOR;
        BlockPos head = Layouts.PanTilt.HEAD;
        BlockPos light = Layouts.PanTilt.LIGHT;
        scene.world().showSection(util.select().position(motor), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(head), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(light), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showText(80)
                .text("A Pan-Tilt Head turns the light on top of it")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(head, Direction.WEST));
        scene.idle(90);

        Selection kinetics = util.select().fromTo(motor, head);
        scene.world().setKineticSpeed(kinetics, 16);
        scene.effects().rotationSpeedIndicator(motor);
        scene.overlay().showText(80)
                .attachKeyFrame()
                .text("The shaft pans it, as fast as the shaft turns")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(motor, Direction.WEST));
        scene.idle(100);

        BlockPos lever = Layouts.PanTilt.LEVER;
        scene.world().showSection(util.select().fromTo(Layouts.PanTilt.LEVER_BASE, lever), Direction.DOWN);
        scene.idle(15);
        tilt(scene, util, head, lever, 5);
        scene.overlay().showText(130)
                .attachKeyFrame()
                .text("Redstone tilts it up: 6° per level, straight up at 15")
                .placeNearTarget()
                .pointAt(util.vector().topOf(lever));
        scene.idle(70);
        tilt(scene, util, head, lever, 10);
        scene.idle(70);

        scene.world().modifyBlockEntityNBT(util.select().position(head), PanTiltHeadBlockEntity.class,
                nbt -> nbt.putInt("ScrollValue", 9));
        scene.overlay().showControls(util.vector().blockSurface(head, Direction.NORTH), Pointing.RIGHT, 40).rightClick();
        scene.overlay().showText(100)
                .attachKeyFrame()
                .text("Hold right-click on its box to sweep back and forth")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(head, Direction.NORTH));
        scene.idle(120);

        scene.world().modifyBlockEntityNBT(util.select().position(head), PanTiltHeadBlockEntity.class,
                nbt -> nbt.putFloat("Pan", nbt.getFloat("Pan") - 90));
        scene.overlay().showControls(util.vector().blockSurface(light, Direction.NORTH), Pointing.RIGHT, 40).rightClick();
        scene.overlay().showText(100)
                .attachKeyFrame()
                .text("Its light's Pan box turns it, and the sweep centres there")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(light, Direction.NORTH));
        scene.idle(120);

        scene.world().setKineticSpeed(kinetics, 0);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("Stopped, the light holds its aim")
                .placeNearTarget()
                .pointAt(util.vector().topOf(light));
        scene.idle(70);
        scene.markAsFinished();
    }

    static void rotatingBeacon(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("rotating_beacon", "Rotating Beacons");
        scene.configureBasePlate(0, 0, Layouts.Beacon.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos motor = Layouts.Beacon.MOTOR;
        BlockPos beacon = Layouts.Beacon.BEACON;
        scene.world().showSection(util.select().position(motor), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(beacon), Direction.DOWN);
        scene.idle(20);

        Selection kinetics = util.select().fromTo(motor, beacon);
        scene.world().setKineticSpeed(kinetics, 8);
        scene.overlay().showText(70)
                .text("Rotating Beacons sweep two opposite beams round")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(beacon, Direction.WEST));
        scene.idle(80);

        scene.world().setKineticSpeed(kinetics, 32);
        scene.effects().rotationSpeedIndicator(motor);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("The faster the shaft, the faster the sweep")
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(motor, Direction.WEST));
        scene.idle(80);

        scene.world().setKineticSpeed(kinetics, 0);
        scene.overlay().showText(80)
                .attachKeyFrame()
                .text("Stopped, the beams hold still and light where they land")
                .placeNearTarget()
                .pointAt(util.vector().topOf(beacon));
        scene.idle(90);

        Vec3 top = util.vector().topOf(beacon);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(new ItemStack(Items.RED_DYE));
        scene.idle(7);
        dye(scene, util, beacon, RotatingBeaconBlockEntity.class, DyeColor.RED);
        scene.world().setKineticSpeed(kinetics, 16);
        scene.overlay().showText(60).attachKeyFrame().sharedText("dye").placeNearTarget().pointAt(top);
        scene.idle(70);
        scene.markAsFinished();
    }

    static void warningLight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("warning_light", "Warning Lights");
        scene.configureBasePlate(0, 0, Layouts.Warning.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos lamp = Layouts.Warning.LAMP;
        scene.world().showSection(util.select().position(lamp), Direction.DOWN);
        scene.idle(20);

        scene.overlay().showText(70)
                .text("Warning Lights glow amber and give block light")
                .placeNearTarget()
                .pointAt(onLamp(lamp, 8, 10, 8));
        scene.idle(80);

        scene.overlay().showCenteredScrollInput(lamp, Direction.WEST, 60);
        scene.idle(10);
        pattern(scene, lamp, WarningPattern.BLINK);
        scene.overlay().showText(190)
                .attachKeyFrame()
                .text("Hold right-click on its box to pick a pattern")
                .placeNearTarget()
                .pointAt(onLamp(lamp, 4, 5, 8));
        scene.idle(70);
        pattern(scene, lamp, WarningPattern.PULSE);
        scene.idle(60);
        pattern(scene, lamp, WarningPattern.DOUBLE_FLASH);
        scene.idle(60);
        pattern(scene, lamp, WarningPattern.STROBE);
        scene.overlay().showText(80)
                .text("The lower row runs the same patterns only at night")
                .placeNearTarget()
                .pointAt(onLamp(lamp, 4, 5, 8));
        scene.idle(90);

        scene.overlay().showText(60)
                .text("Its light follows the pattern too")
                .placeNearTarget()
                .pointAt(onLamp(lamp, 8, 10, 8));
        scene.idle(70);

        Vec3 top = onLamp(lamp, 8, 10, 8);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(new ItemStack(Items.RED_DYE));
        scene.idle(7);
        dye(scene, util, lamp, SignalLampBlockEntity.class, DyeColor.RED);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .sharedText("dye")
                .placeNearTarget()
                .pointAt(top);
        scene.idle(70);
        scene.markAsFinished();
    }

    static void edgeLight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("edge_light", "Edge Lights");
        scene.configureBasePlate(0, 0, Layouts.Edge.SIZE);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(Layouts.Edge.STRIP_FROM, Layouts.Edge.STRIP_TO), Direction.DOWN);
        scene.idle(10);
        for (int i = 0; i < Layouts.Edge.LEFT.length; i++) {
            scene.world().showSection(util.select().position(Layouts.Edge.LEFT[i]), Direction.DOWN);
            scene.world().showSection(util.select().position(Layouts.Edge.RIGHT[i]), Direction.DOWN);
            scene.idle(5);
        }
        scene.idle(10);

        BlockPos left = Layouts.Edge.LEFT[1];
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Edge Lights mark runways, taxiways and platforms")
                .placeNearTarget()
                .pointAt(onLamp(left, 8, 3, 8));
        scene.idle(80);
        scene.overlay().showText(70)
                .text("Vehicles and players pass over them")
                .placeNearTarget()
                .pointAt(onLamp(Layouts.Edge.RIGHT[1], 8, 3, 8));
        scene.idle(80);

        scene.overlay().showControls(onLamp(left, 8, 3, 8), Pointing.DOWN, 40).rightClick()
                .withItem(new ItemStack(Items.BLUE_DYE));
        scene.idle(7);
        for (BlockPos pos : Layouts.Edge.LEFT) {
            scene.world().modifyBlock(pos, state -> state.setValue(EdgeLightBlock.COLOUR, DyeColor.BLUE), false);
        }
        for (BlockPos pos : Layouts.Edge.RIGHT) {
            scene.world().modifyBlock(pos, state -> state.setValue(EdgeLightBlock.COLOUR, DyeColor.BLUE), false);
        }
        scene.overlay().showText(60)
                .attachKeyFrame()
                .sharedText("dye")
                .placeNearTarget()
                .pointAt(onLamp(left, 8, 3, 8));
        scene.idle(70);

        for (BlockPos pos : Layouts.Edge.LEFT) {
            scene.world().modifyBlock(pos, state -> state.setValue(EdgeLightBlock.BRIGHTNESS, 0), false);
        }
        for (BlockPos pos : Layouts.Edge.RIGHT) {
            scene.world().modifyBlock(pos, state -> state.setValue(EdgeLightBlock.BRIGHTNESS, 0), false);
        }
        scene.overlay().showText(70)
                .attachKeyFrame()
                .sharedText("redstone")
                .placeNearTarget()
                .pointAt(onLamp(left, 8, 3, 8));
        scene.idle(80);
        scene.markAsFinished();
    }

    /**
     * A point on a lamp smaller than its block, in sixteenths: {@code topOf} and {@code blockSurface} mean the whole
     * block's space, so a line aimed with them ends in the air beside the lamp.
     */
    private static Vec3 onLamp(BlockPos pos, double x, double y, double z) {
        return Vec3.atLowerCornerOf(pos).add(x / 16, y / 16, z / 16);
    }

    /**
     * The Beam Sensor: a Searchlight on its lens gives a signal, a dye makes it sense only that colour. Ponder worlds have
     * no redstone and no server to sense with, so the scene sets the sensor's signal and the lamp's light itself.
     */
    /**
     * The Flashlight and the headlamp it becomes (owner, Nov 25: players learned of the headlamp from the Flashlight's
     * tooltip alone). Ponder has no player to hold it, so the items lie on the plate and the controls show what to do;
     * a water cauldron comes up to wash a dyed one.
     */
    static void flashlight(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("flashlight", "Carrying light with the Flashlight");
        scene.configureBasePlate(0, 0, Layouts.Flashlight.SIZE);
        // A small plate seen close: the items are what this scene shows
        scene.scaleSceneView(1.6f);
        scene.showBasePlate();
        scene.idle(10);
        // Where items lie: on the plate's top. They float there without gravity (see lying)
        Vec3 spot = util.vector().topOf(Layouts.Flashlight.ITEM.below());
        // Bubbles above the item, texts pointing at the item itself as it lies there
        Vec3 above = spot.add(0, 0.7, 0);
        Vec3 item = spot.add(0, 0.25, 0);
        ItemStack lamp = LightworksItems.FLASHLIGHT.asStack();
        ItemStack lime = lamp.copy();
        lime.set(LightworksComponents.LAMP_COLOUR.get(), DyeColor.LIME);
        lying(scene, spot, lamp);
        scene.idle(15);

        scene.overlay().showText(60).attachKeyFrame().text("The Flashlight is a lamp you carry")
                .placeNearTarget().pointAt(item);
        scene.idle(70);
        scene.overlay().showControls(above, Pointing.DOWN, 60).rightClick().withItem(lamp);
        scene.overlay().showText(70).text("Right-click to switch it on or off, in either hand")
                .placeNearTarget().pointAt(item);
        scene.idle(80);

        scene.overlay().showControls(above, Pointing.DOWN, 50).withItem(new ItemStack(Items.LIME_DYE));
        scene.idle(10);
        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        lying(scene, spot, lime);
        scene.overlay().showText(60).attachKeyFrame().text("Crafted with a dye, its beam takes that colour")
                .placeNearTarget().pointAt(item);
        scene.idle(70);

        // Washing: a water cauldron comes up, the dyed one goes in and comes out plain
        BlockPos cauldronPos = Layouts.Flashlight.CAULDRON;
        Vec3 cauldron = util.vector().topOf(cauldronPos);
        scene.world().showSection(util.select().position(cauldronPos), Direction.DOWN);
        scene.idle(15);
        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        ElementLink<EntityElement> dropped = lying(scene, cauldron.add(0, 1.5, 0), lime);
        scene.overlay().showText(70).text("A water cauldron or a fan through water washes it off")
                .placeNearTarget().pointAt(cauldron);
        // Down into the cauldron, onto its floor a quarter block up its inside
        List<Vec3> fall = flight(cauldron.add(0, 1.5, 0), Vec3.ZERO, cauldron.y - 0.75, 20);
        follow(scene, dropped, fall);
        scene.idle(20 - fall.size());
        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        scene.effects().emitParticles(cauldron, scene.effects().simpleParticleEmitter(ParticleTypes.SPLASH, Vec3.ZERO), 6, 3);
        // Washed, it is thrown out to the plate's far corner: thrown to the middle, half a block from the cauldron's corner,
        // it always came down against the rim. At an item's gravity, drag and ground friction this throw comes to rest two
        // blocks over and two along, and never nears the rim
        Vec3 washed = util.vector().topOf(Layouts.Flashlight.WASHED.below());
        Vec3 away = washed.subtract(cauldron);
        Vec3 from = cauldron.add(0, 0.3, 0);
        ElementLink<EntityElement> thrown = lying(scene, from, lamp);
        List<Vec3> arc = flight(from, new Vec3(Math.signum(away.x) * 0.111, 0.25, Math.signum(away.z) * 0.111), washed.y, 60);
        follow(scene, thrown, arc);
        scene.idle(60 - arc.size());
        scene.world().hideSection(util.select().position(cauldronPos), Direction.UP);
        scene.idle(15);

        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        ItemStack goggles = AllItems.GOGGLES.asStack();
        lying(scene, spot, goggles);
        scene.idle(15);
        scene.overlay().showControls(above, Pointing.DOWN, 60).withItem(lamp);
        scene.overlay().showText(70).attachKeyFrame()
                .text("Crafted with Engineer's Goggles or a Diving Helmet, it becomes a headlamp")
                .placeNearTarget().pointAt(item);
        // While the text shows, the goggles give way to each diving helmet that takes one, so the helmets show too (owner,
        // Nov 26); the last stays for what follows. They lie as they are: fitted, a dropped item looks the same (the
        // lamp's badge shows in slots)
        scene.idle(27);
        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        lying(scene, spot, AllItems.COPPER_DIVING_HELMET.asStack());
        scene.idle(27);
        scene.world().modifyEntities(ItemEntity.class, Entity::discard);
        lying(scene, spot, AllItems.NETHERITE_DIVING_HELMET.asStack());
        scene.idle(26);
        scene.overlay().showText(60).text("Worn, it lights where you look, hands free")
                .placeNearTarget().pointAt(item);
        scene.idle(70);
        scene.overlay().showText(60).text("Press H to switch the headlamp on or off")
                .placeNearTarget().pointAt(item);
        scene.idle(70);
        scene.overlay().showText(60).attachKeyFrame().text("Craft the headgear alone to take the Flashlight back")
                .placeNearTarget().pointAt(item);
        scene.idle(70);
    }

    /**
     * An item lying at {@code at}, held there without gravity. Left to the game's physics, items fell through the plate in
     * packs with Lithium (All of Create Aeronautics, owner, Nov 26): its collisions read the world's chunks, and a Ponder
     * scene's world has none, so the plate stopped nothing.
     */
    private static ElementLink<EntityElement> lying(CreateSceneBuilder scene, Vec3 at, ItemStack stack) {
        return scene.world().createEntity(level -> {
            ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack);
            item.setDeltaMovement(Vec3.ZERO);
            item.setNoGravity(true);
            return item;
        });
    }

    /** Moves an item along {@code path}, a tick a step. */
    private static void follow(CreateSceneBuilder scene, ElementLink<EntityElement> item, List<Vec3> path) {
        for (Vec3 at : path) {
            scene.world().modifyEntity(item, entity -> {
                entity.setPos(at);
                entity.setDeltaMovement(Vec3.ZERO);
            });
            scene.idle(1);
        }
    }

    /**
     * Where a thrown item is each tick until it comes to rest on a floor at {@code floor}, at most {@code ticks} of them:
     * the game's own item motion (0.04 gravity, 0.98 drag, ground friction 0.6 times that), worked out here so it lands
     * where it did in a plain world whatever a pack does to entity physics ({@link #lying}).
     */
    private static List<Vec3> flight(Vec3 from, Vec3 motion, double floor, int ticks) {
        List<Vec3> path = new ArrayList<>();
        Vec3 at = from;
        Vec3 v = motion;
        boolean grounded = false;
        for (int i = 0; i < ticks; i++) {
            v = grounded ? v : v.add(0, -0.04, 0);
            at = at.add(v);
            if (at.y <= floor) {
                at = new Vec3(at.x, floor, at.z);
                grounded = true;
                v = new Vec3(v.x, 0, v.z);
            }
            double friction = grounded ? 0.6 * 0.98 : 0.98;
            v = new Vec3(v.x * friction, v.y * 0.98, v.z * friction);
            path.add(at);
            if (grounded && v.horizontalDistanceSqr() < 1e-6) {
                break;
            }
        }
        return path;
    }

    static void beamSensor(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("beam_sensor", "Sensing beams");
        scene.configureBasePlate(0, 0, Layouts.Sensor.SIZE);
        scene.scaleSceneView(1.15f);
        scene.showBasePlate();
        scene.idle(10);
        BlockPos light = Layouts.Sensor.LIGHT;
        BlockPos sensor = Layouts.Sensor.SENSOR;
        BlockPos nixie = Layouts.Sensor.NIXIE;
        brightness(scene, util, light, 0);
        signal(scene, sensor, nixie, 0);
        scene.world().showSection(util.select().fromTo(Layouts.Sensor.WALL_FROM, Layouts.Sensor.WALL_TO), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(sensor), Direction.WEST);
        scene.world().showSection(util.select().position(nixie), Direction.DOWN);
        scene.idle(20);

        // The lens itself, on the plate against the wall, not the air in front of the sensor's block
        Vec3 lens = util.vector().centerOf(sensor).add(0.25, 0, 0);
        Vec3 digits = util.vector().centerOf(nixie);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("A Beam Sensor gives a redstone signal")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(70);

        scene.world().showSection(util.select().position(light), Direction.DOWN);
        scene.idle(15);
        brightness(scene, util, light, 15);
        signal(scene, sensor, nixie, 15);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("It turns on while a beam lands on its lens")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(80);

        brightness(scene, util, light, 7);
        signal(scene, sensor, nixie, 7);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("The dimmer the beam, the weaker the signal")
                .placeNearTarget()
                .pointAt(digits);
        scene.idle(70);
        brightness(scene, util, light, 15);
        signal(scene, sensor, nixie, 15);
        scene.idle(20);

        // Beside the lens, gone before the text comes up in the same place (above, it covered Ponder's title)
        scene.overlay().showControls(lens, Pointing.LEFT, 30).rightClick().withItem(new ItemStack(Items.RED_DYE));
        scene.idle(7);
        dye(scene, util, sensor, BeamSensorBlockEntity.class, DyeColor.RED);
        signal(scene, sensor, nixie, 0);
        scene.idle(33);
        scene.overlay().showText(60)
                .attachKeyFrame()
                .text("Dyed, it senses only beams of that colour")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(70);
        Vec3 top = util.vector().topOf(light);
        scene.overlay().showControls(top, Pointing.DOWN, 40).rightClick().withItem(new ItemStack(Items.RED_DYE));
        scene.idle(7);
        dye(scene, util, light, DyeColor.RED);
        signal(scene, sensor, nixie, 15);
        scene.overlay().showText(60)
                .text("A red beam turns it on again")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(70);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .text("Moving and carried lights count too, but not lamps or torches")
                .placeNearTarget()
                .pointAt(lens);
        scene.idle(80);
        scene.markAsFinished();
    }

    /** The sensor's signal and the Nixie Tube under it showing it: Ponder worlds have no redstone of their own. */
    private static void signal(CreateSceneBuilder scene, BlockPos sensor, BlockPos nixie, int signal) {
        scene.world().modifyBlock(sensor, state -> state.setValue(BeamSensorBlock.POWER, signal), false);
        scene.world().modifyBlockEntity(nixie, NixieTubeBlockEntity.class, be -> {
            be.updateRedstoneStrength(signal);
            // Its digits follow on its own tick, which a Ponder world does not run for it
            be.updateDisplayedStrings();
        });
        if (signal > 0) {
            scene.effects().indicateRedstone(sensor);
        }
    }

    /** Changes a light's saved state the way a block entity would load it. */
    private static void edit(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos pos,
            Class<? extends BlockEntity> type, Consumer<LightState> change) {
        scene.world().modifyBlockEntityNBT(util.select().position(pos), type, (CompoundTag nbt) -> {
            LightState state = LightState.of(nbt);
            change.accept(state);
            state.write(nbt);
        });
    }

    private static void aim(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, Direction facing,
            Vec3 target) {
        Aim aim = PonderSchematics.aimAt(light, facing, target);
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> state.setAim(aim));
    }

    /** A redstone signal as the light would read it, with the default (not inverted) dimming. */
    private static void power(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, int signal) {
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> {
            state.setSignal(signal);
            state.setBrightness(15 - signal);
        });
    }

    /** Lit or dark without a signal: how a Headlight looks leading or trailing on a moving vehicle. */
    private static void brightness(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, int brightness) {
        edit(scene, util, light, DirectionalLightBlockEntity.class, state -> state.setBrightness(brightness));
    }

    private static void dye(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light, DyeColor colour) {
        dye(scene, util, light, DirectionalLightBlockEntity.class, colour);
    }

    private static void dye(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos light,
            Class<? extends BlockEntity> type, DyeColor colour) {
        edit(scene, util, light, type, state -> state.setColour(colour));
    }

    private static void tilt(CreateSceneBuilder scene, SceneBuildingUtil util, BlockPos head, BlockPos lever, int signal) {
        scene.world().modifyBlockEntityNBT(util.select().position(lever), AnalogLeverBlockEntity.class,
                nbt -> nbt.putInt("State", signal));
        scene.effects().indicateRedstone(lever);
        scene.world().modifyBlockEntityNBT(util.select().position(head), PanTiltHeadBlockEntity.class,
                nbt -> nbt.putInt("Signal", signal));
    }

    private static void pattern(CreateSceneBuilder scene, BlockPos lamp, WarningPattern pattern) {
        scene.world().modifyBlockEntity(lamp, SignalLampBlockEntity.class, be -> be.setPattern(pattern));
    }

    private static void brake(CreateSceneBuilder scene, BlockPos tail) {
        scene.world().modifyBlockEntity(tail, SignalLampBlockEntity.class, SignalLampBlockEntity::showBrake);
    }
}
