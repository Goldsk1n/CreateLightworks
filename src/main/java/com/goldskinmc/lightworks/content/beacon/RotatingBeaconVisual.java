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

    private TransformedInstance instance(dev.engine_room.flywheel.api.model.Model model) {
        return PartVisuals.instance(instancerProvider(), model);
    }

    @Override
    public void tick(TickableVisual.Context context) {
        followDynamicLight();
        moving = blockEntity.getSpeed() != 0;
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
        float lit = inContraption ? -1 : blockEntity.beams()[0].beam().brightness() / 15f;
        int rgb = blockEntity.lightState().rgb(blockEntity.lightType());
        boolean flipped = PartRenderer.lensLit(lit) != PartRenderer.lensLit(shownLit);
        boolean tinted = lit != shownLit || rgb != shownRgb;
        shownLit = lit;
        shownRgb = rgb;
        if (rebuilt || flipped || angle != shownAngle) {
            pose(angle);
            shownAngle = angle;
            relightAll();
        }
        if (!inContraption && (rebuilt || tinted)) {
            tint(lens, false);
            tint(lensCore, true);
        }
    }

    private void pose(float angle) {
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
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        super.collectCrumblingInstances(consumer);
        consumer.accept(rotor);
    }

    @Override
    protected void _delete() {
        super._delete();
        deleteParts();
    }
}
