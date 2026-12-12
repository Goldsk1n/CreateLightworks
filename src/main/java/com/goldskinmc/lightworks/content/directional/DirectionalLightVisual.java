package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.compat.DynamicLights;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.light.DirtySections;
import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartRenderer;
import com.goldskinmc.lightworks.render.PartVisuals;
import com.goldskinmc.lightworks.render.Partials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.visual.DynamicVisual;
import dev.engine_room.flywheel.api.visual.TickableVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.instance.FlatLit;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual;
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual;
import dev.engine_room.flywheel.lib.visual.SimpleTickableVisual;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A Searchlight's, Floodlight's or Headlight's body drawn by Flywheel, as Create draws its shafts: the parts are on the
 * graphics card once and each light is a pose, a colour and a light level, touched only when one of them changes. Drawn
 * every frame by {@link DirectionalLightRenderer} instead, a hundred lights in view cost 3.3 ms a frame (Dec 8). The
 * renderer still draws the beam, and draws the body itself wherever Flywheel does not (its backend off, Ponder).
 * <p>
 * A still light is looked at once a tick ({@link #tick}: aim, colour, lit, housing, lens), and posed every frame only
 * while it moves (a turning Pan-Tilt Head, a lens gliding to a new focus), however far off. Flywheel relights a visual
 * only when the light engine changes, which never hears of LambDynamicLights' or Sodium Dynamic Lights' light, so while
 * one of them is on the light is read again each tick ({@link #followDynamicLight}); a body kept the light it had when
 * a dynamic light passed (Dec 9, the tile comparison).
 * <p>
 * The poses are the renderer's, built with {@link MountFrame}. In a contraption the lens is left out: the movement
 * behaviour draws it there, since only it knows whether the light is lit.
 */
public class DirectionalLightVisual extends AbstractBlockEntityVisual<DirectionalLightBlockEntity>
        implements SimpleDynamicVisual, SimpleTickableVisual {
    private final boolean inContraption;
    private final PoseStack poseStack = new PoseStack();
    private final float[] colour = new float[3];

    private Housing housing;
    private boolean onHead;
    @Nullable
    private TransformedInstance base;
    @Nullable
    private TransformedInstance yoke;
    private TransformedInstance head;
    @Nullable
    private TransformedInstance lens;
    @Nullable
    private TransformedInstance lensCore;
    @Nullable
    private TransformedInstance ring;
    @Nullable
    private TransformedInstance rods;
    @Nullable
    private TransformedInstance glass;
    @Nullable
    private TransformedInstance glassCore;

    /** What the instances show now; NaN or -1 until first set, so the first frame sets everything. */
    private float shownYaw = Float.NaN;
    private float shownElevation = Float.NaN;
    private float shownSlide = Float.NaN;
    private float shownLit = Float.NaN;
    private int shownRgb = -1;
    private int blockLight;
    /**
     * For comparisons: moving lights take Flywheel's distance limit again, posed on
     * fewer frames the farther they are, as on Dec 8 before this was changed.
     */
    public static volatile boolean limitFarUpdates;

    /** Moving since the last tick: posed every frame in view. Set by {@link #tick}. */
    private boolean moving;

    public DirectionalLightVisual(VisualizationContext context, DirectionalLightBlockEntity light, float partialTick) {
        super(context, light, partialTick);
        inContraption = level instanceof VirtualRenderWorld;
        blockLight = computePackedLight();
        createParts();
        show(partialTick);
    }

    private void createParts() {
        BlockState state = blockEntity.getBlockState();
        housing = state.getValue(Housing.PROPERTY);
        onHead = state.getValue(DirectionalLightBlock.ON_HEAD);
        String name = blockEntity.lightType().name();
        base = onHead ? body(housing.part(name + "/base")) : null;
        yoke = Partials.has(name + "/yoke") ? body(housing.part(name + "/yoke")) : null;
        head = body(housing.part(name + "/head"));
        if (!inContraption) {
            lens = instance(PartVisuals.lens(name + "/lens"));
            lensCore = Partials.has(name + "/lens_core") ? instance(PartVisuals.lens(name + "/lens_core")) : null;
        }
    }

    private TransformedInstance body(String part) {
        return instance(PartVisuals.body(part));
    }

    private TransformedInstance instance(dev.engine_room.flywheel.api.model.Model model) {
        return PartVisuals.instance(instancerProvider(), model);
    }

    /** The Focusing Lens's ring and glass, made when one is fitted and dropped when it is taken off. */
    private void focusParts(boolean fitted) {
        if (fitted == (ring != null)) {
            return;
        }
        if (fitted) {
            LightType type = blockEntity.lightType();
            ring = body("focusing_lens/" + type.name() + "_ring");
            rods = body("focusing_lens/" + type.name() + "_rods");
            if (!inContraption) {
                // The Floodlight's glass lets its own lens's grid show through
                boolean translucent = type == LightType.FLOODLIGHT;
                glass = instance(PartVisuals.lens("focusing_lens/" + type.name() + "_glass", translucent));
                String core = "focusing_lens/" + type.name() + "_glass_core";
                glassCore = Partials.has(core) ? instance(PartVisuals.lens(core, translucent)) : null;
            }
        } else {
            for (TransformedInstance part : focus()) {
                part.delete();
            }
            ring = rods = glass = glassCore = null;
        }
    }

    /**
     * Once a tick: whether the light moves between ticks, and, while it does not, anything that changed on it since. A
     * head that just stopped is posed here where it stopped.
     */
    @Override
    public void tick(TickableVisual.Context context) {
        followDynamicLight();
        moving = blockEntity.turnedByHead() || blockEntity.lensGliding();
        if (!moving) {
            show(1);
        }
    }

    @Override
    public void beginFrame(DynamicVisual.Context context) {
        // Every frame only while moving and in view (behind the camera a hundred lights cost more than the renderer they
        // replace, Dec 8). Not Flywheel's distance limit, which Create's visuals take: past 45 blocks it posed a turning
        // head on every 2nd frame, at 96 every 7th, while its beam, drawn by the renderer, moved every frame (far-sweep)
        if (!moving || !isVisible(context.frustum()) || limitFarUpdates && doDistanceLimitThisFrame(context)) {
            return;
        }
        show(context.partialTick());
    }

    /** Poses, colours and light, where they changed since the last frame. */
    private void show(float partialTick) {
        BlockState state = blockEntity.getBlockState();
        boolean rebuilt = false;
        if (state.getValue(Housing.PROPERTY) != housing || state.getValue(DirectionalLightBlock.ON_HEAD) != onHead) {
            deleteParts();
            createParts();
            rebuilt = true;
        }
        float[] aim = blockEntity.aimAngles(partialTick);
        float slide = blockEntity.lensSlide(partialTick);
        boolean focusChanged = (slide >= 0) != (ring != null);
        focusParts(slide >= 0);
        float lit = inContraption ? -1 : blockEntity.beam().brightness() / 15f;
        int rgb = blockEntity.lightState().rgb(blockEntity.lightType());
        // Lighting up or going out shows or hides the cores, which is a pose
        boolean flipped = PartRenderer.lensLit(lit) != PartRenderer.lensLit(shownLit);
        boolean tinted = lit != shownLit || rgb != shownRgb;
        shownLit = lit;
        shownRgb = rgb;
        if (rebuilt || focusChanged || flipped || aim[0] != shownYaw || aim[1] != shownElevation || slide != shownSlide) {
            pose(aim[0], aim[1], slide);
            shownYaw = aim[0];
            shownElevation = aim[1];
            shownSlide = slide;
            relightAll();
        }
        if (!inContraption && (rebuilt || focusChanged || tinted)) {
            tintLenses();
        }
    }

    private void pose(float yaw, float elevation, float slide) {
        Direction facing = blockEntity.mountFacing();
        BlockPos at = getVisualPosition();
        poseStack.setIdentity();
        poseStack.translate(at.getX(), at.getY(), at.getZ());
        MountFrame.enter(poseStack, facing);
        MountFrame.yaw(poseStack, yaw);
        if (base != null || yoke != null) {
            poseStack.pushPose();
            MountFrame.toCorner(poseStack);
            if (base != null) {
                base.setTransform(poseStack).setChanged();
            }
            if (yoke != null) {
                yoke.setTransform(poseStack).setChanged();
            }
            poseStack.popPose();
        }
        MountFrame.tilt(poseStack, elevation);
        MountFrame.toCorner(poseStack);
        head.setTransform(poseStack).setChanged();
        place(lens, false);
        place(lensCore, true);
        if (slide >= 0) {
            if (DirectionalLightRenderer.enterRods(poseStack, blockEntity.lightType(), slide)) {
                place(rods, false);
                poseStack.popPose();
            } else if (rods != null) {
                rods.setZeroTransform().setChanged();
            }
            // Parts are modelled pointing up: the lens slides along the beam
            poseStack.translate(0, slide, 0);
            place(ring, false);
            place(glass, false);
            place(glassCore, true);
        }
    }

    /** At the current pose; a core only while the light is lit, hidden by a zero pose otherwise. */
    private void place(@Nullable TransformedInstance part, boolean core) {
        if (part == null) {
            return;
        }
        if (core && !PartRenderer.lensLit(shownLit)) {
            part.setZeroTransform().setChanged();
        } else {
            part.setTransform(poseStack).setChanged();
        }
    }

    /** The light's lens and a fitted lens's glass: tinted, full-bright while lit, the cores only then. */
    private void tintLenses() {
        boolean lit = PartRenderer.lensLit(shownLit);
        tint(lens, 0, false, lit);
        tint(lensCore, 0, true, lit);
        tint(glass, 0.5f, false, lit);
        tint(glassCore, 0.5f, true, lit);
    }

    private void tint(@Nullable TransformedInstance part, float toWhite, boolean core, boolean lit) {
        if (part == null || core && !lit) {
            return;
        }
        PartRenderer.lensColour(shownRgb, toWhite, shownLit, core, colour);
        part.color(colour[0], colour[1], colour[2]).light(lit ? LightTexture.FULL_BRIGHT : blockLight);
        part.setChanged();
    }

    @Override
    public void updateLight(float partialTick) {
        blockLight = computePackedLight();
        relightAll();
    }

    /**
     * While a dynamic lights mod adds its light, the light at the block again when the mod marked the block's section for
     * redrawing ({@link DirtySections}), the parts touched only when it changed.
     * On a contraption the light where the block is in the world, handed over by {@link DirectionalLightMovement}:
     * Flywheel lights a contraption's instances from the light engine, the brighter of that and their own light.
     */
    private void followDynamicLight() {
        if (!DynamicLights.addsToLightColor()) {
            return;
        }
        // Placed: only when the mod marked this section for redrawing, as it does round a light that moved or changed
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
        relightAll();
    }

    /** The body takes the light at the block; unlit lenses too (lit ones are full-bright, set by {@link #tint}). */
    private void relightAll() {
        List<FlatLit> parts = new ArrayList<>(bodyParts());
        if (!PartRenderer.lensLit(shownLit) || inContraption) {
            for (TransformedInstance part : new TransformedInstance[] {lens, glass}) {
                if (part != null) {
                    parts.add(part);
                }
            }
        }
        for (FlatLit part : parts) {
            part.light(blockLight);
            ((TransformedInstance) part).setChanged();
        }
    }

    private List<TransformedInstance> bodyParts() {
        List<TransformedInstance> parts = new ArrayList<>(4);
        for (TransformedInstance part : new TransformedInstance[] {base, yoke, head, ring, rods}) {
            if (part != null) {
                parts.add(part);
            }
        }
        return parts;
    }

    private List<TransformedInstance> focus() {
        List<TransformedInstance> parts = new ArrayList<>(4);
        for (TransformedInstance part : new TransformedInstance[] {ring, rods, glass, glassCore}) {
            if (part != null) {
                parts.add(part);
            }
        }
        return parts;
    }

    private List<TransformedInstance> all() {
        List<TransformedInstance> parts = new ArrayList<>(8);
        for (TransformedInstance part : new TransformedInstance[] {base, yoke, head, lens, lensCore, ring, rods, glass,
                glassCore}) {
            if (part != null) {
                parts.add(part);
            }
        }
        return parts;
    }

    private void deleteParts() {
        for (TransformedInstance part : all()) {
            part.delete();
        }
        base = yoke = lens = lensCore = ring = rods = glass = glassCore = null;
        head = null;
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        for (TransformedInstance part : bodyParts()) {
            consumer.accept(part);
        }
    }

    @Override
    protected void _delete() {
        deleteParts();
    }
}
