package com.goldskinmc.lightworks.render;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.compat.Shaders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * The level's view frustum this frame, so a beam whose box lies wholly outside the view is skipped. Minecraft culls a
 * block entity by its render box, but our lights ask to be drawn off-screen (Sodium and Entity Culling lost beams whose
 * lamp was out of sight otherwise), so under Sodium every beam in range was built each frame, also looking away.
 */
@EventBusSubscriber(modid = Lightworks.MOD_ID, value = Dist.CLIENT)
public final class ViewFrustum {
    /** Rounding and the beam's soft edge: a box this much larger still counts. */
    private static final double MARGIN = 1;
    private static final float TURNED = 1e-4f;

    private static Frustum frustum;
    private static Vec3 camera = Vec3.ZERO;

    private ViewFrustum() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            frustum = event.getFrustum();
            camera = event.getCamera().getPosition();
        }
    }

    /**
     * False only when the block a renderer draws, in {@code level}, is wholly out of view. Only for the world the
     * player is in: contraptions and Ponder scenes draw in spaces of their own. Not under a shader pack, whose shadow
     * pass draws block entities out of view too, for their shadows.
     */
    public static boolean mayShowBlock(Level level, Matrix4f pose) {
        return level != Minecraft.getInstance().level || Shaders.inUse() || mayShow(pose, 0, 0, 0, 1, 1, 1);
    }

    /**
     * False only when the box, given in the space {@code pose} leads from, lies wholly outside the view. Answers true
     * when it cannot tell: no level drawn yet, or a pose that turns (Ponder, a shader pack's shadow pass), whose space is
     * not the world's moved to the camera.
     */
    public static boolean mayShow(Matrix4f pose, float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        Frustum view = frustum;
        if (view == null || Math.abs(pose.m00() - 1) > TURNED || Math.abs(pose.m11() - 1) > TURNED
                || Math.abs(pose.m22() - 1) > TURNED || Math.abs(pose.m01()) > TURNED || Math.abs(pose.m02()) > TURNED
                || Math.abs(pose.m10()) > TURNED || Math.abs(pose.m12()) > TURNED || Math.abs(pose.m20()) > TURNED
                || Math.abs(pose.m21()) > TURNED) {
            return true;
        }
        double x = camera.x + pose.m30();
        double y = camera.y + pose.m31();
        double z = camera.z + pose.m32();
        return view.isVisible(new AABB(x + minX - MARGIN, y + minY - MARGIN, z + minZ - MARGIN, x + maxX + MARGIN,
                y + maxY + MARGIN, z + maxZ + MARGIN));
    }
}
