package com.goldskinmc.lightworks.content.beacon;

import com.goldskinmc.lightworks.compat.DynamicLights;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.light.DirtySections;
import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartRenderer;
import com.goldskinmc.lightworks.render.PartVisuals;
import com.goldskinmc.lightworks.render.Partials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visual.TickableVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.engine_room.flywheel.lib.visual.SimpleTickableVisual;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.Direction;

/**
 * A Rotating Beacon's body drawn by Flywheel: Create's half shaft, turned by Create as its own shafts are, and the rotor
 * with its lenses. {@link RotatingBeaconRenderer} still draws the beams, and the body wherever Flywheel does not. Fifty
 * turning beacons drawn by the renderer cost 1.6 ms a frame (Dec 8, {@code load-bodies}).
 * <p>
 * Looked at once a tick ({@link #tick}); posed every frame only while the shaft turns. In a contraption the lenses are
 * left out: the movement behaviour draws them there, since only it knows whether the beacon is lit. While a dynamic
 * lights mod is on, the light is read again each tick, as {@code DirectionalLightVisual} does, the shaft's too.
 */
public class RotatingBeaconVisual extends OrientedRotatingVisual<RotatingBeaconBlockEntity>
        implements SimpleDynamicVisual, SimpleTickableVisual {
    private final boolean inContraption;
    private final PoseStack poseStack = new PoseStack();
    private final float[] colour = new float[3];

    private Housing housing;
    private TransformedInstance rotor;
    @Nullable
    private TransformedInstance lens;
    @Nullable
    private TransformedInstance lensCore;
    /** A fitted Focusing Lens on each of the rotor's lenses (index 0 south, as modelled; 1 north); null without one. */
    @Nullable
    private TransformedInstance[] rings, rods, glass, glassCores;
    private float shownSlide = Float.NaN;

    private float shownAngle = Float.NaN;
    private float shownLit = Float.NaN;
    private int shownRgb = -1;
    private int blockLight;
    private boolean moving;

    public RotatingBeaconVisual(VisualizationContext context, RotatingBeaconBlockEntity beacon, float partialTick) {
        super(context, beacon, partialTick, Direction.SOUTH, beacon.facing().getOpposite(),
                Models.partial(AllPartialModels.SHAFT_HALF));
        inContraption = level instanceof VirtualRenderWorld;
        blockLight = computePackedLight();
        createParts();
        show(partialTick);
    }

    private void createParts() {
        housing = blockEntity.getBlockState().getValue(Housing.PROPERTY);
        rotor = instance(PartVisuals.body(housing.part("rotating_beacon/rotor")));
        if (!inContraption) {
            lens = instance(PartVisuals.lens("rotating_beacon/lens"));
            lensCore = Partials.has("rotating_beacon/lens_core")
                    ? instance(PartVisuals.lens("rotating_beacon/lens_core")) : null;
        }
    }

    /** The Focusing Lens's rings, rods and glass, made when one is fitted and dropped when it is taken off. */
    private void focusParts(boolean fitted) {
        if (fitted == (rings != null)) {
            return;
        }
        if (fitted) {
            rings = new TransformedInstance[2];
            rods = new TransformedInstance[2];
            glass = inContraption ? null : new TransformedInstance[2];
            boolean cores = !inContraption && Partials.has(RotatingBeaconRenderer.GLASS + "_core");
            glassCores = cores ? new TransformedInstance[2] : null;
            for (int side = 0; side < 2; side++) {
                rings[side] = instance(PartVisuals.body(RotatingBeaconRenderer.RING));
                rods[side] = instance(PartVisuals.body(RotatingBeaconRenderer.RODS));
                if (glass != null) {
                    glass[side] = instance(PartVisuals.lens(RotatingBeaconRenderer.GLASS));
                }
                if (glassCores != null) {
                    glassCores[side] = instance(PartVisuals.lens(RotatingBeaconRenderer.GLASS + "_core"));
                }
            }
        } else {
            for (TransformedInstance part : focus()) {
                part.delete();
            }
            rings = rods = glass = glassCores = null;
        }
    }

    private List<TransformedInstance> focus() {
        List<TransformedInstance> parts = new ArrayList<>(8);
        for (TransformedInstance[] set : new TransformedInstance[][] {rings, rods, glass, glassCores}) {
            if (set != null) {
                parts.addAll(Arrays.asList(set));
            }
        }
        return parts;
    }

    private TransformedInstance instance(dev.engine_room.flywheel.api.model.Model model) {
        return PartVisuals.instance(instancerProvider(), model);
    }

    @Override
    public void tick(TickableVisual.Context context) {
        followDynamicLight();
        // A lens gliding to a new focus moves between ticks too
        moving = blockEntity.getSpeed() != 0 || blockEntity.lensGliding();
        if (!moving) {
            show(1);
        }
    }

    @Override
    public void beginFrame(DynamicVisual.Context context) {
        if (!moving || !isVisible(context.frustum())) {
            return;
        }
        show(context.partialTick());
    }

    private void show(float partialTick) {
        boolean rebuilt = false;
        if (blockEntity.getBlockState().getValue(Housing.PROPERTY) != housing) {
            deleteParts();
            createParts();
            rebuilt = true;
        }
        float angle = blockEntity.angle(partialTick);
        float slide = blockEntity.lensSlide(partialTick);
        boolean focusChanged = (slide >= 0) != (rings != null);
        focusParts(slide >= 0);
        float lit = inContraption ? -1 : blockEntity.beams()[0].beam().brightness() / 15f;
        int rgb = blockEntity.lightState().rgb(blockEntity.lightType());
        boolean flipped = PartRenderer.lensLit(lit) != PartRenderer.lensLit(shownLit);
        boolean tinted = lit != shownLit || rgb != shownRgb;
        shownLit = lit;
        shownRgb = rgb;
        if (rebuilt || focusChanged || flipped || angle != shownAngle || slide != shownSlide) {
            pose(angle, slide);
            shownAngle = angle;
            shownSlide = slide;
            relightAll();
        }
        if (!inContraption && (rebuilt || focusChanged || tinted)) {
            tint(lens, false);
            tint(lensCore, true);
            for (int side = 0; glass != null && side < 2; side++) {
                tintGlass(glass[side], false);
                tintGlass(glassCores == null ? null : glassCores[side], true);
            }
        }
    }

    private void pose(float angle, float slide) {
        poseStack.setIdentity();
        poseStack.translate(getVisualPosition().getX(), getVisualPosition().getY(), getVisualPosition().getZ());
        MountFrame.enter(poseStack, blockEntity.facing());
        MountFrame.yaw(poseStack, angle);
        MountFrame.toCorner(poseStack);
        rotor.setTransform(poseStack).setChanged();
        if (lens != null) {
            lens.setTransform(poseStack).setChanged();
        }
        if (lensCore != null) {
            if (PartRenderer.lensLit(shownLit)) {
                lensCore.setTransform(poseStack).setChanged();
            } else {
                lensCore.setZeroTransform().setChanged();
            }
        }
        if (slide < 0 || rings == null) {
            return;
        }
        for (int side = 0; side < 2; side++) {
            poseStack.pushPose();
            RotatingBeaconRenderer.enterLensSide(poseStack, side);
            if (RotatingBeaconRenderer.enterRods(poseStack, slide)) {
                rods[side].setTransform(poseStack).setChanged();
                poseStack.popPose();
            } else {
                rods[side].setZeroTransform().setChanged();
            }
            poseStack.translate(0, 0, slide);
            rings[side].setTransform(poseStack).setChanged();
            if (glass != null) {
                glass[side].setTransform(poseStack).setChanged();
            }
            if (glassCores != null) {
                if (PartRenderer.lensLit(shownLit)) {
                    glassCores[side].setTransform(poseStack).setChanged();
                } else {
                    glassCores[side].setZeroTransform().setChanged();
                }
            }
            poseStack.popPose();
        }
    }

    /** A fitted lens's glass: tinted halfway to white, as on a Searchlight; full-bright while lit, the core only then. */
    private void tintGlass(@Nullable TransformedInstance part, boolean core) {
        boolean lit = PartRenderer.lensLit(shownLit);
        if (part == null || core && !lit) {
            return;
        }
        PartRenderer.lensColour(shownRgb, 0.5f, shownLit, core, colour);
        part.color(colour[0], colour[1], colour[2]).light(lit ? LightTexture.FULL_BRIGHT : blockLight);
        part.setChanged();
    }

    private void tint(@Nullable TransformedInstance part, boolean core) {
        boolean lit = PartRenderer.lensLit(shownLit);
        if (part == null || core && !lit) {
            return;
        }
        PartRenderer.lensColour(shownRgb, 0, shownLit, core, colour);
        part.color(colour[0], colour[1], colour[2]).light(lit ? LightTexture.FULL_BRIGHT : blockLight);
        part.setChanged();
    }

    @Override
    public void updateLight(float partialTick) {
        super.updateLight(partialTick);
        blockLight = computePackedLight();
        relightAll();
    }

    /** See {@code DirectionalLightVisual.followDynamicLight}; on a contraption from {@link RotatingBeaconMovement}. */
    private void followDynamicLight() {
        if (!DynamicLights.addsToLightColor()) {
            return;
        }
        if (!inContraption && !DirtySections.markedSinceLastTick(pos)) {
            return;
        }
        long start = Timer.start();
        int light = inContraption ? blockEntity.contraptionLight() : computePackedLight();
        Timer.BODY_RELIGHT.stop(start);
        if (light < 0 || light == blockLight) {
            return;
        }
        blockLight = light;
        rotatingModel.light(light).setChanged();
        relightAll();
    }

    /** The rotor takes the light at the block; an unlit lens too (a lit one is full-bright, set by {@link #tint}). */
    private void relightAll() {
        rotor.light(blockLight).setChanged();
        if (lens != null && !PartRenderer.lensLit(shownLit)) {
            lens.light(blockLight).setChanged();
        }
        for (TransformedInstance[] set : new TransformedInstance[][] {rings, rods}) {
            for (int side = 0; set != null && side < 2; side++) {
                set[side].light(blockLight).setChanged();
            }
        }
        for (int side = 0; glass != null && (inContraption || !PartRenderer.lensLit(shownLit)) && side < 2; side++) {
            glass[side].light(blockLight).setChanged();
        }
    }

    private void deleteParts() {
        rotor.delete();
        if (lens != null) {
            lens.delete();
        }
        if (lensCore != null) {
            lensCore.delete();
        }
        lens = lensCore = null;
        for (TransformedInstance part : focus()) {
            part.delete();
        }
        rings = rods = glass = glassCores = null;
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        super.collectCrumblingInstances(consumer);
        consumer.accept(rotor);
        for (int side = 0; rings != null && side < 2; side++) {
            consumer.accept(rings[side]);
        }
    }

    @Override
    protected void _delete() {
        super._delete();
        deleteParts();
    }
}
