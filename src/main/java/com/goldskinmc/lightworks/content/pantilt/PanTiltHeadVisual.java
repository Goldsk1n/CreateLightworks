package com.goldskinmc.lightworks.content.pantilt;

import com.goldskinmc.lightworks.compat.DynamicLights;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.light.DirtySections;
import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartVisuals;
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
import net.minecraft.core.Direction;

/**
 * A Pan-Tilt Head drawn by Flywheel: Create's half shaft, turned by Create as its own shafts are, and the turntable at
 * the head's pan. The light on top is a visual of its own ({@code DirectionalLightVisual}). Fifty sweeping heads drawn by
 * {@link PanTiltHeadRenderer} cost 1.3 ms a frame (Dec 8, {@code load-bodies}); the renderer draws it only where
 * Flywheel does not. Looked at once a tick; posed every frame only while the head turns. While a dynamic lights mod
 * is on, the light is read again each tick, as {@code DirectionalLightVisual} does, the shaft's too.
 */
public class PanTiltHeadVisual extends OrientedRotatingVisual<PanTiltHeadBlockEntity>
        implements SimpleDynamicVisual, SimpleTickableVisual {
    private final PoseStack poseStack = new PoseStack();
    private final TransformedInstance turntable;
    private float shownYaw = Float.NaN;
    private int blockLight;
    private boolean moving;

    public PanTiltHeadVisual(VisualizationContext context, PanTiltHeadBlockEntity head, float partialTick) {
        super(context, head, partialTick, Direction.SOUTH, head.facing().getOpposite(),
                Models.partial(AllPartialModels.SHAFT_HALF));
        turntable = PartVisuals.instance(instancerProvider(), PartVisuals.body("pan_tilt_head/turntable"));
        blockLight = computePackedLight();
        turntable.light(blockLight);
        show(partialTick);
    }

    @Override
    public void tick(TickableVisual.Context context) {
        // Not on a contraption: no movement behaviour hands over where the head is in the world, and Flywheel lights
        // it from the light engine there, as Create's own kinetic blocks
        if (DynamicLights.addsToLightColor() && !(level instanceof VirtualRenderWorld)
                && DirtySections.markedSinceLastTick(pos)) {
            long start = Timer.start();
            int light = computePackedLight();
            Timer.BODY_RELIGHT.stop(start);
            if (light != blockLight) {
                blockLight = light;
                rotatingModel.light(light).setChanged();
                turntable.light(light).setChanged();
            }
        }
        moving = blockEntity.turning();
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
        float yaw = blockEntity.yaw(partialTick);
        if (yaw == shownYaw) {
            return;
        }
        shownYaw = yaw;
        poseStack.setIdentity();
        poseStack.translate(getVisualPosition().getX(), getVisualPosition().getY(), getVisualPosition().getZ());
        MountFrame.enter(poseStack, blockEntity.facing());
        MountFrame.yaw(poseStack, yaw);
        MountFrame.toCorner(poseStack);
        turntable.setTransform(poseStack).setChanged();
    }

    @Override
    public void updateLight(float partialTick) {
        super.updateLight(partialTick);
        blockLight = computePackedLight();
        turntable.light(blockLight).setChanged();
    }

    @Override
    public void collectCrumblingInstances(Consumer<Instance> consumer) {
        super.collectCrumblingInstances(consumer);
        consumer.accept(turntable);
    }

    @Override
    protected void _delete() {
        super._delete();
        turntable.delete();
    }
}
