package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.host.SableHost;
import com.goldskinmc.lightworks.light.BeamTrace;
import com.goldskinmc.lightworks.light.BeamVisual;
import com.goldskinmc.lightworks.render.ViewFrustum;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartRenderer;
import com.goldskinmc.lightworks.render.Partials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Draws a directional light's moving parts: the yoke turned by the aim's yaw, the head and lens turned by
 * yaw and elevation (the base is the block model, except on a Pan-Tilt Head, where it turns with the rest). A placed light also draws its lens glow and cosmetic
 * beam; on a Sable vehicle, Sable applies the vehicle's pose. Inside a contraption Create draws this
 * renderer for the block entity copy, which shows the head; lens and beam come from the movement
 * behaviour there, which knows whether the light is lit.
 */
public class DirectionalLightRenderer implements BlockEntityRenderer<DirectionalLightBlockEntity> {
    public DirectionalLightRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(DirectionalLightBlockEntity light, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        float[] aim = light.aimAngles(partialTick);
        boolean inContraption = light.getLevel() instanceof VirtualRenderWorld;
        float lit = inContraption ? -1 : light.beam().brightness() / 15f;
        Housing housing = light.getBlockState().getValue(Housing.PROPERTY);
        long bodyStart = Timer.start();
        // Flywheel draws the lamp where it runs (DirectionalLightVisual). Otherwise, asked to be drawn off-screen for its
        // beam, the lamp itself only while its block is in view
        if (!VisualizationManager.supportsVisualization(light.getLevel())
                && ViewFrustum.mayShowBlock(light.getLevel(), poseStack.last().pose())) {
            if (light.getBlockState().getValue(DirectionalLightBlock.ON_HEAD)) {
                renderBase(poseStack, buffers, light.lightType(), housing, light.mountFacing(), aim[0], packedLight);
            }
            renderHead(poseStack, buffers, light.lightType(), housing, light.mountFacing(), aim[0], aim[1],
                    light.lightState().rgb(light.lightType()), lit, light.lensSlide(partialTick), packedLight);
        }
        Timer.LIGHT_BODY.stop(bodyStart);
        if (inContraption) {
            return;
        }
        long start = Timer.start();
        Vec3 direction = light.beamDirection(partialTick);
        Vector3f axis = new Vector3f((float) direction.x, (float) direction.y, (float) direction.z);
        Vector3f lens = new Vector3f(0.5f).add(new Vector3f(axis).mul((float) light.renderLensDistance(partialTick)));
        BeamVisual.render(poseStack, buffers, lens, axis, light.beam(), light.lightState().rgb(light.lightType()));
        Timer.LIGHT_RENDER.stop(start);
    }

    /** The base of a light on a Pan-Tilt Head, bolted to the turntable; on anything else it is the block model. */
    private static void renderBase(PoseStack poseStack, MultiBufferSource buffers, LightType type, Housing housing,
            Direction facing, float yaw, int packedLight) {
        poseStack.pushPose();
        MountFrame.enter(poseStack, facing);
        MountFrame.yaw(poseStack, yaw);
        MountFrame.toCorner(poseStack);
        PartRenderer.solid(poseStack, buffers, Partials.get(housing.part(type.name() + "/base")), packedLight);
        poseStack.popPose();
    }

    /**
     * Yoke, head and lens at the given aim, in block coordinates, with a fitted Focusing Lens's ring (and its glass with
     * the lens).
     *
     * @param lit       lens brightness 0 to 1, or negative to leave the lens out
     * @param lensSlide how far a fitted Focusing Lens is slid out, in blocks, or negative without one
     */
    static void renderHead(PoseStack poseStack, MultiBufferSource buffers, LightType type, Housing housing,
            Direction facing, float yaw, float elevation, int rgb, float lit, float lensSlide, int packedLight) {
        String name = type.name();
        poseStack.pushPose();
        MountFrame.enter(poseStack, facing);
        MountFrame.yaw(poseStack, yaw);
        if (Partials.has(name + "/yoke")) {
            poseStack.pushPose();
            MountFrame.toCorner(poseStack);
            PartRenderer.solid(poseStack, buffers, Partials.get(housing.part(name + "/yoke")), packedLight);
            poseStack.popPose();
        }
        MountFrame.tilt(poseStack, elevation);
        MountFrame.toCorner(poseStack);
        PartRenderer.solid(poseStack, buffers, Partials.get(housing.part(name + "/head")), packedLight);
        if (lit >= 0) {
            PartRenderer.lens(poseStack, buffers, name + "/lens", rgb, lit, packedLight);
        }
        if (lensSlide >= 0) {
            if (enterRods(poseStack, type, lensSlide)) {
                PartRenderer.solid(poseStack, buffers, Partials.get("focusing_lens/" + name + "_rods"), packedLight);
                poseStack.popPose();
            }
            poseStack.pushPose();
            // Parts are modelled pointing up: the lens slides along the beam
            poseStack.translate(0, lensSlide, 0);
            PartRenderer.solid(poseStack, buffers, Partials.get("focusing_lens/" + name + "_ring"), packedLight);
            if (lit >= 0) {
                focusGlass(poseStack, buffers, type, rgb, lit, packedLight);
            }
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    /**
     * Pushes a pose that stretches a Focusing Lens's guide rods (modelled one pixel long from the bezel's top) to
     * {@code lensSlide}, from the bezel to the ring; false, with nothing pushed, while the lens sits on the bezel.
     */
    static boolean enterRods(PoseStack poseStack, LightType type, float lensSlide) {
        if (lensSlide < 0.05f / 16) {
            return false;
        }
        float from = bezelTop(type);
        poseStack.pushPose();
        poseStack.translate(0, from, 0);
        poseStack.scale(1, lensSlide * 16, 1);
        poseStack.translate(0, -from, 0);
        return true;
    }

    /** Where a light's bezel ends and its lens begins, in blocks from the bottom of its upright model. */
    private static float bezelTop(LightType type) {
        return type == LightType.FLOODLIGHT ? 11.5f / 16 : type == LightType.HEADLIGHT ? 12.5f / 16 : 15f / 16;
    }

    /** A fitted Focusing Lens's glass, at the current pose; the Floodlight's lets its own lens's grid show through. */
    private static void focusGlass(PoseStack poseStack, MultiBufferSource buffers, LightType type, int rgb, float lit,
            int packedLight) {
        PartRenderer.focusLens(poseStack, buffers, "focusing_lens/" + type.name() + "_glass", rgb, lit, packedLight,
                type == LightType.FLOODLIGHT);
    }

    /**
     * Lens only, with a fitted Focusing Lens's glass ({@code lensSlide} as for {@link #renderHead}), for lights drawn
     * inside a contraption (the head and the Focusing Lens's ring come from the block entity copy).
     */
    static void renderLens(PoseStack poseStack, MultiBufferSource buffers, LightType type, Direction facing, float yaw,
            float elevation, int rgb, float lit, float lensSlide, int packedLight) {
        poseStack.pushPose();
        MountFrame.enter(poseStack, facing);
        MountFrame.yaw(poseStack, yaw);
        MountFrame.tilt(poseStack, elevation);
        MountFrame.toCorner(poseStack);
        PartRenderer.lens(poseStack, buffers, type.name() + "/lens", rgb, lit, packedLight);
        if (lensSlide >= 0) {
            poseStack.translate(0, lensSlide, 0);
            focusGlass(poseStack, buffers, type, rgb, lit, packedLight);
        }
        poseStack.popPose();
    }

    /**
     * Drawn while the beam is on screen, not only while the lamp's own section is: Sodium draws a block entity only with
     * its section, and Entity Culling only while the block itself can be seen, unless asked like this, as the vanilla
     * beacon does. Looking along a beam with the lamp out of sight, the beam went with it.
     */
    @Override
    public boolean shouldRenderOffScreen(DirectionalLightBlockEntity light) {
        return true;
    }

    /** The beam reaches far outside the block; keep drawing it while any of it is on screen. */
    @Override
    public AABB getRenderBoundingBox(DirectionalLightBlockEntity light) {
        // In the vehicle's own blocks on a resized one
        double range = BeamTrace.range(light.beam().shape()) / SableHost.scale(light.getLevel(), light.getBlockPos());
        Vec3 centre = Vec3.atCenterOf(light.getBlockPos());
        if (light.head() != null) {
            // A head can turn the beam anywhere in front of it
            return new AABB(centre, centre).inflate(range);
        }
        Vec3 lens = light.beamOrigin();
        return new AABB(light.getBlockPos()).minmax(new AABB(lens, lens.add(light.beamDirection().scale(range))))
                .inflate(range * 0.2);
    }

    /** Minecraft and Sodium skip the renderer, beams and all, farther off: client config {@code beamViewDistance}. */
    @Override
    public int getViewDistance() {
        return LightworksClientConfig.beamViewDistance();
    }
}
