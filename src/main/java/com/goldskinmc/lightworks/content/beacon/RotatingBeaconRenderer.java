package com.goldskinmc.lightworks.content.beacon;

import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.host.SableHost;
import com.goldskinmc.lightworks.light.BeamTrace;
import com.goldskinmc.lightworks.light.BeamVisual;
import com.goldskinmc.lightworks.render.ViewFrustum;
import com.goldskinmc.lightworks.render.KineticParts;
import com.goldskinmc.lightworks.render.MountFrame;
import com.goldskinmc.lightworks.render.PartRenderer;
import com.goldskinmc.lightworks.render.Partials;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Draws the input shaft, the rotor at its angle, its two lenses and, for a placed beacon, both cosmetic
 * beams. Inside a contraption lenses and beams come from the movement behaviour.
 */
public class RotatingBeaconRenderer implements BlockEntityRenderer<RotatingBeaconBlockEntity> {
    public RotatingBeaconRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(RotatingBeaconBlockEntity beacon, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, int packedLight, int packedOverlay) {
        boolean inContraption = beacon.getLevel() instanceof VirtualRenderWorld;
        int rgb = beacon.lightState().rgb(beacon.lightType());
        float lit = inContraption ? -1 : beacon.beams()[0].beam().brightness() / 15f;
        // Flywheel draws the beacon where it runs (RotatingBeaconVisual). Otherwise, asked to be drawn off-screen for its
        // beams: the beacon itself only while its block is in view
        long bodyStart = Timer.start();
        if (!VisualizationManager.supportsVisualization(beacon.getLevel())
                && ViewFrustum.mayShowBlock(beacon.getLevel(), poseStack.last().pose())) {
            KineticParts.shaftHalf(beacon, beacon.facing().getOpposite(), poseStack, buffers, packedLight);
            renderRotor(poseStack, buffers, beacon.getBlockState().getValue(Housing.PROPERTY), beacon.facing(),
                    beacon.angle(partialTick), rgb, lit, beacon.lensSlide(partialTick), packedLight, true);
        }
        Timer.LIGHT_BODY.stop(bodyStart);
        if (inContraption) {
            return;
        }
        for (RotatingBeaconBlockEntity.Beam beam : beacon.beams()) {
            Vec3 d = beam.direction(partialTick);
            Vector3f axis = new Vector3f((float) d.x, (float) d.y, (float) d.z);
            Vector3f lens = new Vector3f(0.5f).add(new Vector3f(axis).mul((float) beacon.lightType().lensDistance()));
            BeamVisual.render(poseStack, buffers, lens, axis, beam.beam(), rgb);
        }
    }

    /**
     * Rotor and lenses at {@code angle}, with a fitted Focusing Lens on both: its rings and rods with the rotor, its
     * glass with the lenses.
     *
     * @param lit       lens brightness 0 to 1, or negative to leave the lenses out
     * @param lensSlide how far a fitted lens is slid out, in blocks, or negative without one
     * @param rotor     false to draw only the lenses (contraptions, where the block entity copy draws the rotor)
     */
    static void renderRotor(PoseStack poseStack, MultiBufferSource buffers, Housing housing, Direction facing,
            float angle, int rgb, float lit, float lensSlide, int packedLight, boolean rotor) {
        poseStack.pushPose();
        MountFrame.enter(poseStack, facing);
        MountFrame.yaw(poseStack, angle);
        MountFrame.toCorner(poseStack);
        if (rotor) {
            PartRenderer.solid(poseStack, buffers, Partials.get(housing.part("rotating_beacon/rotor")), packedLight);
        }
        if (lit >= 0) {
            PartRenderer.lens(poseStack, buffers, "rotating_beacon/lens", rgb, lit, packedLight);
        }
        if (lensSlide >= 0) {
            for (int side = 0; side < 2; side++) {
                poseStack.pushPose();
                enterLensSide(poseStack, side);
                if (rotor && enterRods(poseStack, lensSlide)) {
                    PartRenderer.solid(poseStack, buffers, Partials.get(RODS), packedLight);
                    poseStack.popPose();
                }
                poseStack.translate(0, 0, lensSlide);
                if (rotor) {
                    PartRenderer.solid(poseStack, buffers, Partials.get(RING), packedLight);
                }
                if (lit >= 0) {
                    PartRenderer.focusLens(poseStack, buffers, GLASS, rgb, lit, packedLight, false);
                }
                poseStack.popPose();
            }
        }
        poseStack.popPose();
    }

    static final String RING = "focusing_lens/rotating_beacon_ring";
    static final String RODS = "focusing_lens/rotating_beacon_rods";
    static final String GLASS = "focusing_lens/rotating_beacon_glass";
    /** Where the rotor's bezel ends and its south lens begins, in blocks, as in its model. */
    private static final float BEZEL = 12.5f / 16;

    /** In the rotor's frame: side 0 is its south lens, as the parts are modelled; side 1 its north one. */
    static void enterLensSide(PoseStack poseStack, int side) {
        if (side == 1) {
            poseStack.translate(0.5, 0, 0.5);
            poseStack.mulPose(Axis.YP.rotationDegrees(180));
            poseStack.translate(-0.5, 0, -0.5);
        }
    }

    /** Pushes a pose stretching the rods (one pixel long from the bezel) to {@code lensSlide}; false, none pushed, at 0. */
    static boolean enterRods(PoseStack poseStack, float lensSlide) {
        if (lensSlide < 0.05f / 16) {
            return false;
        }
        poseStack.pushPose();
        poseStack.translate(0, 0, BEZEL);
        poseStack.scale(1, 1, lensSlide * 16);
        poseStack.translate(0, 0, -BEZEL);
        return true;
    }

    /** Its beams reach far outside the block: drawn while they are on screen, as the Searchlight's are. */
    @Override
    public boolean shouldRenderOffScreen(RotatingBeaconBlockEntity beacon) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(RotatingBeaconBlockEntity beacon) {
        Vec3 centre = Vec3.atCenterOf(beacon.getBlockPos());
        // In the vehicle's own blocks on a resized one
        return new AABB(centre, centre).inflate(BeamTrace.range(beacon.beams()[0].beam().shape())
                / SableHost.scale(beacon.getLevel(), beacon.getBlockPos()));
    }

    /** Minecraft and Sodium skip the renderer, beams and all, farther off: client config {@code beamViewDistance}. */
    @Override
    public int getViewDistance() {
        return LightworksClientConfig.beamViewDistance();
    }
}
