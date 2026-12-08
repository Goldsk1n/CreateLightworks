package com.goldskinmc.lightworks.content.pantilt;

import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartVisuals;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.OrientedRotatingVisual;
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
 * Flywheel does not. Looked at once a tick; posed every frame only while the head turns.
 */
public class PanTiltHeadVisual extends OrientedRotatingVisual<PanTiltHeadBlockEntity>
        implements SimpleDynamicVisual, SimpleTickableVisual {
    private final PoseStack poseStack = new PoseStack();
    private final TransformedInstance turntable;
    private float shownYaw = Float.NaN;
    private boolean moving;

    public PanTiltHeadVisual(VisualizationContext context, PanTiltHeadBlockEntity head, float partialTick) {
        super(context, head, partialTick, Direction.SOUTH, head.facing().getOpposite(),
                Models.partial(AllPartialModels.SHAFT_HALF));
        turntable = PartVisuals.instance(instancerProvider(), PartVisuals.body("pan_tilt_head/turntable"));
        turntable.light(computePackedLight());
        show(partialTick);
    }

    @Override
    public void tick(TickableVisual.Context context) {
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
        turntable.light(computePackedLight()).setChanged();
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
