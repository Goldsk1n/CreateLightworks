package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.beam.BeamFrame;
import com.goldskinmc.lightworks.compat.Shaders;
import com.goldskinmc.lightworks.render.ViewFrustum;
import com.goldskinmc.lightworks.render.MainTarget;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The cosmetic beam: a faint additive square beam from the lens to where it stops. It needs no client
 * mods, so it is what players without LambDynamicLights see of a moving light. Drawn in the light block's
 * own coordinates (block from 0 to 1 on each axis). Its opacity follows the light's brightness and the
 * client config ({@code beamVisual}, {@code beamVisualWithShaders}). Client only.
 */
public final class BeamVisual {
    /** Opacity at the lens; it fades with the beam's falloff. Additive, so this is brightness. */
    private static final float ALPHA = 0.18f;
    /**
     * How much of the beam daylight washes out under open sky at noon, like a real searchlight's. At 70% a beam's colour
     * and aim were hard to read by day (by day, from the side).
     */
    static final float DAY_FADE = 0.5f;
    /** How far a dyed beam is lifted toward white, so dark dyes still read as light. */
    private static final float WHITE_MIX = 0.3f;
    /** Spread (tangent of the half-angle) of a 10-degree beam: beams up to this wide keep their full haze. */
    static final double NARROW_SPREAD = Math.tan(Math.toRadians(10));
    /** How much of the beam's brightness is lost over its full range, on top of its falloff. */
    private static final float HAZE = 0.6f;
    private static final float GLASS_LIFT = 0.01f;
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector3f EDGE = new Vector3f();
    private static final Vector3f VIEW = new Vector3f();
    private static final Vector3f OTHER_NORMAL = new Vector3f();
    private static final Vector3f EYE_A = new Vector3f();
    private static final Vector3f EYE_B = new Vector3f();
    private static final Vector3f EYE_C = new Vector3f();
    private static final Vector3f EYE_D = new Vector3f();
    /**
     * How far (blocks) a side runs past where its ray stopped on a block. The part inside the block is hidden by the
     * depth test, so the block's own face cuts the beam: a crisp edge along every step and corner, where a side that
     * ended at its ray's stop drew a line across the blocks at whatever angle the rays gave it. Short of a block, so a
     * beam stopped by one shows no more than a sliver behind it.
     */
    private static final float INTO_BLOCK = 0.8f;
    /** How far (blocks) a carried lamp's sides fade out past {@link ClientBeam#sideReach}. */
    private static final float SIDE_FADE = 2.5f;
    /**
     * A carried lamp's sides never run at full strength past this share of its range, and are gone by the second: aimed
     * far or into the open they thin out between the two. Faded to the range's end, they still stood in the sky as a
     * sheet seen from down the beam.
     */
    private static final float OPEN_FADE_FROM = 0.4f;
    private static final float OPEN_FADE_TO = 0.75f;
    /** ...but the fade starts no nearer than this (blocks), or 0.6 of a shorter range. */
    private static final float OPEN_FADE_MIN = 10f;
    /** A carried lamp's ray that runs on past {@link ClientBeam#sideReach} as far again plus this (blocks) has no haze. */
    private static final float OVERSHOOT_PAST = 2f;
    /** A torn side's strip starts at this share of the beam's haze where the shorter ray stopped. */
    private static final float TORN_SHARE = 0.5f;
    /** Neighbouring rays whose lengths differ by more than this (blocks) are drawn as a torn side. */
    private static final float TORN_LENGTH = 1.5f;
    /** Distance in front of the lens where the beam is at full strength, to compare its falloff against. */
    private static final double LENS_SAMPLE = 1e-3;
    /** Haze closer to the camera than this (blocks) is at its faintest... */
    private static final float NEAR_FADE_START = 0.75f;
    /** ...and from this far on at full strength. */
    private static final float NEAR_FADE_END = 4f;
    /**
     * For another player's carried lamp the haze is at full strength from this close: standing beside them, every bit of
     * their beam in view was within the 4 blocks and it looked switched off (owner, Dec 2). Your own keeps the 4 blocks,
     * where it stops the beam from the hand filling the view.
     */
    private static final float OTHERS_NEAR_FADE_END = 1.5f;
    private static final float NEAR_FLOOR = 0.1f;
    /** The near fade's end for the beam being drawn; render thread only, set by {@link #draw}. */
    private static float nearFadeEnd = NEAR_FADE_END;
    /**
     * A side within {@link #NEAR_FADE_END} of the camera is drawn in squares about this big (blocks), each corner faded
     * by its own distance: faded only at its far-off corners, a long side the camera flew through stayed at full haze
     * right up to it and came or went across the whole view in one frame (in testing).
     */
    private static final float NEAR_CELL = 0.75f;
    private static final int MAX_NEAR_CELLS = 64;
    /** Points per side of the grid that finds how near the camera a side comes. */
    private static final int NEAR_SAMPLES = 8;
    private static final Vector3f CELL_A = new Vector3f();
    private static final Vector3f CELL_B = new Vector3f();
    private static final Vector3f CELL_C = new Vector3f();
    private static final Vector3f CELL_D = new Vector3f();
    /** A face seen exactly edge-on keeps this share of its haze. */
    private static final float EDGE_FLOOR = 0.4f;
    /** The closed lens end is fainter than the sides, which overlap along the view. */
    private static final float CAP_ALPHA = 0.5f;
    /**
     * Vanilla's lightning (additive, untextured) without depth writes, so a beam never hides what is drawn
     * after it: particles and water in the world, the whole scene in Ponder, which draws blocks last.
     */
    private static final RenderType BEAM = RenderType.create("lightworks_beam", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setOutputState(MainTarget.OUTPUT)
                    .setCullState(RenderStateShard.CULL)
                    .createCompositeState(false));
    /**
     * The same without culling, each face drawn once: about half the vertices of drawing both windings. {@link #side}
     * picks what culling would have shown, triangle by triangle, each winding with its own normal, so the picture stays
     * the same also where a side is not flat. Only without a shader pack, which may cull on its own.
     */
    private static final RenderType BEAM_OPEN = RenderType.create("lightworks_beam_open",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setOutputState(MainTarget.OUTPUT)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));
    private static final Vector3f[] RAY_NEAR = vectors(BeamFrame.RIM);
    private static final Vector3f[] RAY_FAR = vectors(BeamFrame.RIM);
    private static final Vector3f[] RAY_DIRECTIONS = vectors(BeamFrame.RIM);
    private static final float[] RAY_LENGTHS = new float[BeamFrame.RIM];
    private static final float[] RAY_FAR_ALPHA = new float[BeamFrame.RIM];
    private static final float[] RAY_NEAR_ALPHA = new float[BeamFrame.RIM];
    private static final Vector3f OFFSET = new Vector3f();
    /** True while the beam being built goes into {@link #BEAM_OPEN}. Render thread only. */
    private static boolean oneWinding;

    /** Strongest the lens glow gets, looking straight into a beam at full brightness. */
    private static final float GLOW_ALPHA = 0.5f;
    /** Its size: some of the lens round it, and more with distance, so it stays a similar size on screen. */
    private static final float GLOW_LENS = 2.5f;
    private static final float GLOW_PER_BLOCK = 0.06f;
    /** Drawn this far in front of the lens, toward the eye, so the lamp's own frame does not cut it. */
    private static final float GLOW_LIFT = 0.3f;
    private static final int GLOW_SEGMENTS = 16;
    /** A carried lamp's glow shows to an eye this far off where it points (radians), fading to none there. */
    private static final double CARRIED_GLOW_ANGLE = Math.toRadians(30);
    /** A carried lamp's glow is at least this big (blocks). */
    private static final float CARRIED_GLOW_RADIUS = 0.5f;
    /** Brightest share of the glow, its core, out to this fraction of its size. */
    private static final float GLOW_CORE = 0.3f;

    /**
     * The glow's own render type: the beam's, drawn over everything, since round a low lamp the ground would cut it in
     * half. Whether a wall hides it is decided by {@link #seen} instead.
     */
    private static final RenderType GLOW = RenderType.create("lightworks_lens_glow", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 512, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_LIGHTNING_SHADER)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setOutputState(MainTarget.OUTPUT)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));
    /**
     * The world's beams and lens glows, held back from Minecraft's shared buffer until every light's body is drawn
     * ({@link #drawHeld}). In that buffer a body and a beam took turns (a render type drawn whenever the next one asked for
     * it, {@code RenderType.cutout()} having no buffer of its own), so a lamp's body drawn after a beam in front of it
     * covered that beam's haze and a body drawn before it did not: which lamps in a beam looked dark depended on the order
     * Minecraft walks the lights (Dec 8). Flywheel draws the bodies before every block entity, and the late pass draws the
     * beams after the level: both haze every lamp behind a beam, and now this path does too. Without a shader pack only;
     * with one, beams go to the late pass or the pack routes as before.
     */
    private static final MultiBufferSource.BufferSource HELD = MultiBufferSource.immediateWithBuffers(
            net.minecraft.Util.make(new it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap<RenderType,
                    com.mojang.blaze3d.vertex.ByteBufferBuilder>(), map -> {
                map.put(BEAM, new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 16));
                map.put(BEAM_OPEN, new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 16));
                map.put(GLOW, new com.mojang.blaze3d.vertex.ByteBufferBuilder(1 << 12));
            }), new com.mojang.blaze3d.vertex.ByteBufferBuilder(256));
    /** How finely the line from the eye to the lens is checked for blocks, in blocks. */
    private static final double SIGHT_STEP = 0.25;

    private BeamVisual() {
    }

    /**
     * The beam as a square truncated pyramid from the lens, its four sides made of the rays traced round its rim
     * ({@link ClientBeam#rimLength}), so a beam partly blocked by a wall or rough ground stops on it there. Its start is closed with the lens-sized square. It fades with the beam's own falloff, so it
     * stays visible right up to where it lands.
     *
     * @param lens where the beam leaves the light, in block coordinates
     * @param axis unit vector the beam points along, in block coordinates
     * @param rgb  beam colour, 0xRRGGBB
     */
    public static void render(PoseStack poseStack, MultiBufferSource buffers, Vector3f lens, Vector3f axis,
            ClientBeam beam, int rgb) {
        // The late pass redraws the world's beams after the level; a Ponder scene's draw at once, or they were taken
        // into the world's pass and never shown (with Create: Sky or Atmospherics loaded, or under a shader pack)
        if (!beam.preview() && LateBeams.capturing()) {
            LateBeams.record(poseStack, lens, axis, beam, rgb);
            return;
        }
        if (!beam.preview() && !Shaders.inUse() && buffers == Minecraft.getInstance().renderBuffers().bufferSource()) {
            buffers = HELD;
        }
        // A resized Sable vehicle's pose (Create: Pocket Sized) scales what is drawn in it, but the beam was traced in the
        // world's blocks: drawn in the pose as it came, a light a quarter the size had a beam a quarter as long, and one
        // three times the size shone through the wall. A Ponder scene's beam is traced in the scene it is drawn in
        float scale = beam.preview() ? 1 : scale(poseStack.last().pose());
        if (scale != 1) {
            Matrix4f unscaled = new Matrix4f(poseStack.last().pose()).scale(1 / scale);
            poseStack = new PoseStack();
            poseStack.last().pose().set(unscaled);
            lens = new Vector3f(lens).mul(scale);
        }
        if (ClientSafety.works(ClientSafety.BEAMS)) {
            try {
                nearFadeEnd = beam.shortSides() && !beam.own() ? OTHERS_NEAR_FADE_END : NEAR_FADE_END;
                draw(poseStack, buffers, lens, axis, beam, rgb);
                glow(poseStack, buffers, lens, axis, beam, rgb);
            } catch (RuntimeException e) {
                ClientSafety.failed(ClientSafety.BEAMS, e);
            } finally {
                nearFadeEnd = NEAR_FADE_END;
                oneWinding = false;
            }
        }
    }

    /** How many times larger than the world {@code pose} draws; exactly 1 unless it plainly is not. */
    private static float scale(Matrix4f pose) {
        float scale = (float) Math.sqrt(pose.m00() * pose.m00() + pose.m01() * pose.m01() + pose.m02() * pose.m02());
        return scale > 1e-3f && Math.abs(scale - 1) > 1e-3f ? scale : 1;
    }

    private static void draw(PoseStack poseStack, MultiBufferSource buffers, Vector3f lens, Vector3f axis,
            ClientBeam beam, int rgb) {
        float alpha = ALPHA * LightworksClientConfig.beamAlpha() * beam.brightness() / 15f
                * (1 - DAY_FADE * daylight() * beam.skyExposure());
        if (beam.length() <= 0 || alpha <= 0) {
            return;
        }
        float red = mix((rgb >> 16 & 0xFF) / 255f);
        float green = mix((rgb >> 8 & 0xFF) / 255f);
        float blue = mix((rgb & 0xFF) / 255f);
        ConeFalloff shape = beam.shape();
        double[] su = BeamFrame.side(axis.x, axis.y, axis.z, beam.sideHint());
        double[] sv = BeamFrame.up(axis.x, axis.y, axis.z, su);
        Vector3f u = new Vector3f((float) su[0], (float) su[1], (float) su[2]);
        Vector3f v = new Vector3f((float) sv[0], (float) sv[1], (float) sv[2]);
        float spread = (float) Math.tan(BeamTrace.visibleHalfAngle(shape));
        // Starts on the lens glass, lifted just off it so the closed end never fights the glass for depth
        lens = new Vector3f(axis).mul(GLASS_LIFT).add(lens);
        // A wide beam spreads the same light over more air, so its haze is fainter than a narrow one's. Not in a Ponder
        // scene: it has no darkness to show up against, and the beam is all that shows the light
        if (!beam.preview()) {
            alpha *= (float) Math.min(1, Math.sqrt(NARROW_SPREAD / spread));
        }

        // Lens and far points of every ray round the rim, and how bright the beam still is at each far point
        // Scratch arrays (render thread only): a hundred beams made some 15000 small objects a frame
        int rays = BeamFrame.RIM;
        Vector3f[] near = RAY_NEAR;
        Vector3f[] far = RAY_FAR;
        Vector3f[] directions = RAY_DIRECTIONS;
        float[] lengths = RAY_LENGTHS;
        float[] farAlpha = RAY_FAR_ALPHA;
        Vector3f offset = OFFSET;
        for (int k = 0; k < rays; k++) {
            float ru = (float) BeamFrame.rimU(k);
            float rv = (float) BeamFrame.rimV(k);
            offset.set(u.x * ru + v.x * rv, u.y * ru + v.y * rv, u.z * ru + v.z * rv);
            near[k].set(offset).mul(beam.lensHalf()).add(lens);
            directions[k].set(offset).mul(spread).add(axis).normalize();
            lengths[k] = beam.rimLength(k) + (beam.rimHit(k) ? INTO_BLOCK : 0);
        }
        // A carried lamp's rays that land on nothing end a little past where its centre lands (sideReach): aimed from the
        // hand at a block close by, its beam is nearly level, and its upper rays went on into the sky as a sheet bending
        // away from the view (owner, Nov 24; handheld-strip). Full strength up to fadeFrom, then a fringe fading out by
        // fadeTo. Rays that land keep their length, so the haze still reaches the ground behind a block the crosshair is on;
        // every ray far past the centre's landing also fades from the lens on (overshoot)
        float fadeFrom = Float.MAX_VALUE;
        float fadeTo = Float.MAX_VALUE;
        float[] outer = null;
        boolean cut = false;
        float reach = beam.sideReach();
        if (reach > 0) {
            // Aimed far or into the open, the sides thin out from partway along the range to its end, rather than running
            // on to it at full strength and ending there as a wall with the top across the sky (owner, Dec 2, watching
            // another player's Flashlight). Aimed close, the fade past the landing comes first
            float range = (float) BeamTrace.range(shape);
            // At least OPEN_FADE_MIN out where the range allows: a headlamp reaches 16 blocks, and from 0.4 of that its
            // beam into the sky was gone close by, where the haze near the camera fades too (owner, Dec 2)
            float openFrom = Math.max(range * OPEN_FADE_FROM, Math.min(OPEN_FADE_MIN, range * 0.6f));
            float openTo = Math.max(range * OPEN_FADE_TO, Math.min(range, openFrom + 6));
            fadeFrom = Math.min(reach, openFrom);
            fadeTo = Math.min(openTo, reach + SIDE_FADE);
            // Faded that far out, rays that land on something past it fade too: aimed a little up, the lower rays met the
            // ground far out at full strength beside faded upper ones, and the sides between showed as triangles
            boolean open = reach > fadeFrom + SIDE_FADE;
            outer = lengths.clone();
            for (int k = 0; k < rays; k++) {
                if (lengths[k] > fadeFrom && (open || !beam.rimHit(k))) {
                    lengths[k] = fadeFrom;
                    cut = true;
                }
            }
        }
        // A ray that ran on far past it keeps less haze from the lens on, not only toward its end: see overshoot
        float[] nearAlpha = RAY_NEAR_ALPHA;
        for (int k = 0; k < rays; k++) {
            far[k].set(directions[k]).mul(lengths[k]).add(near[k]);
            float kept = overshoot(outer, k, reach);
            nearAlpha[k] = alpha * kept;
            farAlpha[k] = alphaAt(alpha, shape, lengths[k]) * kept;
        }

        Matrix4f pose = poseStack.last().pose();
        // Wholly out of view: nothing to build (the light asks to be drawn off-screen, so nothing else culls it)
        if (!beam.preview() && !inView(pose, near, directions, outer != null ? outer : lengths)) {
            return;
        }
        // Ponder draws block entities before the scene's blocks: there the beam goes in the late phase. In the End under a
        // shader pack it goes another way, which the pack does not break up (EndPackBeam)
        oneWinding = false;
        VertexConsumer out = buffers instanceof SuperRenderTypeBuffer phased ? phased.getLateBuffer(BEAM)
                : !beam.preview() && PackParticleBeam.active()
                        ? PackParticleBeam.wrap(buffers.getBuffer(PackParticleBeam.BEAM))
                : !beam.preview() && PackBeaconBeam.active() ? PackBeaconBeam.wrap(buffers.getBuffer(PackBeaconBeam.BEAM))
                : !beam.preview() && EndPackBeam.active() ? EndPackBeam.wrap(buffers.getBuffer(EndPackBeam.BEAM))
                : buffers.getBuffer((oneWinding = !Shaders.inUse()) ? BEAM_OPEN : BEAM);
        // The four sides, walking the square's rim from ray to ray
        for (int k = 0; k < rays; k++) {
            int a = k;
            int b = (k + 1) % rays;
            float shorter = Math.min(lengths[a], lengths[b]);
            if (Math.max(lengths[a], lengths[b]) - shorter < TORN_LENGTH) {
                twoSided(out, pose, near[a], near[b], far[b], far[a], nearAlpha[a], farAlpha[b], farAlpha[a], red, green,
                        blue, nearAlpha[b]);
                continue;
            }
            // One ray stopped on something and its neighbour went on: the face runs to where the first
            // stopped, then only a strip along the longer ray goes on, fading in from the obstacle at part of the
            // beam's haze there (one skewed face from the obstacle to the far end at full haze would lie as a bright
            // sheet along the ground; from nothing, ground of thin layers left dark wedges in the beam: owner, Dec 2)
            int stop = lengths[a] < lengths[b] ? a : b;
            int go = stop == a ? b : a;
            Vector3f level = new Vector3f(directions[go]).mul(shorter).add(near[go]);
            float levelAlpha = alphaAt(alpha, shape, shorter) * overshoot(outer, go, reach);
            Vector3f farA = a == go ? level : far[a];
            Vector3f farB = b == go ? level : far[b];
            twoSided(out, pose, near[a], near[b], farB, farA, nearAlpha[a], b == go ? levelAlpha : farAlpha[b],
                    a == go ? levelAlpha : farAlpha[a], red, green, blue, nearAlpha[b]);
            float tornAlpha = farAlpha[stop] * TORN_SHARE;
            twoSided(out, pose, far[stop], level, far[go], far[stop], tornAlpha, farAlpha[go], tornAlpha, red, green,
                    blue, levelAlpha);
        }
        if (cut) {
            fringe(out, pose, near, far, directions, lengths, farAlpha, outer, fadeFrom, fadeTo, reach, alpha, shape, red,
                    green, blue);
        }
        // The lens end, closed so the beam has no dark hole where it starts
        Vector3f c0 = near[0];
        Vector3f c1 = near[BeamFrame.RIM_PER_SIDE];
        Vector3f c2 = near[2 * BeamFrame.RIM_PER_SIDE];
        Vector3f c3 = near[3 * BeamFrame.RIM_PER_SIDE];
        float capAlpha = alpha * CAP_ALPHA;
        twoSided(out, pose, c0, c1, c2, c3, capAlpha, capAlpha, capAlpha, red, green, blue);
    }

    /**
     * A soft halo round the lens while the eye is inside the beam, strongest looking straight down it: what a lamp
     * shining at you looks like, without hiding anything. A solid block between the eye and the lens hides it; glass,
     * leaves and the like do not.
     */
    private static void glow(PoseStack poseStack, MultiBufferSource buffers, Vector3f lens, Vector3f axis,
            ClientBeam beam, int rgb) {
        if (beam.preview() || beam.brightness() <= 0 || beam.length() <= 0 || !LightworksClientConfig.lensGlow()) {
            return;
        }
        Matrix4f pose = poseStack.last().pose();
        // The camera sits at the origin of the space the pose leads to
        Vector3f eye = new Matrix4f(pose).invert().transformPosition(new Vector3f());
        Vector3f toEye = new Vector3f(eye).sub(lens);
        float distance = toEye.length();
        if (distance < 0.5f) {
            return;
        }
        ConeFalloff shape = beam.shape();
        double[] su = BeamFrame.side(axis.x, axis.y, axis.z, beam.sideHint());
        double[] sv = BeamFrame.up(axis.x, axis.y, axis.z, su);
        double inBeam = shape.lightInBeam(toEye.x, toEye.y, toEye.z, axis.x, axis.y, axis.z,
                su[0], su[1], su[2], sv[0], sv[1], sv[2], beam.lensHalf()) / 15;
        toEye.div(distance);
        float cos = Math.max(0, toEye.dot(axis));
        if (beam.shortSides()) {
            // A carried lamp aims where its holder's crosshair meets a block, past a player it points at, and its beam is
            // narrow close by: looking into another player's lit Flashlight from a few blocks off, the eye was just
            // outside it and the lamp looked switched off (owner, Dec 2). Its glow shows to anyone it points roughly at
            double off = Math.acos(Math.min(1, cos)) / CARRIED_GLOW_ANGLE;
            inBeam = Math.max(inBeam, Mth.clamp(1 - off * off, 0, 1));
        }
        float onAxis = (float) Math.pow(cos, 16);
        // Faded by day under open sky as the beam is, never more: a lamp pointed at you still shows in the sun
        float alpha = GLOW_ALPHA * (float) inBeam * beam.brightness() / 15f * (0.35f + 0.65f * onAxis)
                * (1 - DAY_FADE * daylight() * beam.skyExposure());
        if (alpha < 0.01f) {
            return;
        }
        // The pose only moves and turns from the camera, so where it puts the lens is the lens from the eye in the world
        Vector3f fromEye = pose.transformPosition(new Vector3f(lens));
        if (!seen(new Vec3(fromEye.x, fromEye.y, fromEye.z))) {
            return;
        }
        float radius = (beam.lensHalf() * GLOW_LENS + distance * GLOW_PER_BLOCK) * (0.6f + 0.4f * onAxis);
        if (beam.shortSides()) {
            // A Flashlight's lens is small: a glow sized by it hid behind the lamp itself
            radius = Math.max(radius, CARRIED_GLOW_RADIUS);
        }
        Vector3f centre = new Vector3f(toEye).mul(Math.min(GLOW_LIFT, distance * 0.5f)).add(lens);
        Vector3f right = new Vector3f(toEye).cross(Math.abs(toEye.y) > 0.99f ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0))
                .normalize();
        Vector3f up = new Vector3f(right).cross(toEye).normalize();
        float red = mix((rgb >> 16 & 0xFF) / 255f);
        float green = mix((rgb >> 8 & 0xFF) / 255f);
        float blue = mix((rgb & 0xFF) / 255f);
        VertexConsumer out = PackParticleBeam.active() ? PackParticleBeam.wrap(buffers.getBuffer(PackParticleBeam.GLOW))
                : PackBeaconBeam.active() ? PackBeaconBeam.wrap(buffers.getBuffer(PackBeaconBeam.GLOW))
                : EndPackBeam.active() ? EndPackBeam.wrap(buffers.getBuffer(EndPackBeam.GLOW))
                : buffers.getBuffer(GLOW);
        float[] rings = {0, GLOW_CORE, 1};
        float[] ringAlpha = {alpha, alpha * 0.45f, 0};
        for (int ring = 0; ring < 2; ring++) {
            for (int i = 0; i < GLOW_SEGMENTS; i++) {
                Vector3f[] quad = new Vector3f[4];
                float[] a = {ringAlpha[ring], ringAlpha[ring], ringAlpha[ring + 1], ringAlpha[ring + 1]};
                int[] step = {i, i + 1, i + 1, i};
                float[] at = {rings[ring], rings[ring], rings[ring + 1], rings[ring + 1]};
                for (int k = 0; k < 4; k++) {
                    double angle = 2 * Math.PI * step[k] / GLOW_SEGMENTS;
                    quad[k] = new Vector3f(right).mul((float) Math.cos(angle) * radius * at[k])
                            .add(new Vector3f(up).mul((float) Math.sin(angle) * radius * at[k])).add(centre);
                }
                for (int k = 0; k < 4; k++) {
                    out.addVertex(pose, quad[k].x, quad[k].y, quad[k].z).setColor(red, green, blue, a[k]);
                }
            }
        }
    }

    /** False when a block that hides what is behind it stands between the eye and the lens, {@code fromEye} away. */
    private static boolean seen(Vec3 fromEye) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return false;
        }
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        BlockPos lamp = BlockPos.containing(eye.add(fromEye));
        double length = fromEye.length();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (double t = SIGHT_STEP; t < length; t += SIGHT_STEP) {
            Vec3 point = eye.add(fromEye.scale(t / length));
            at.set(point.x, point.y, point.z);
            if (at.equals(lamp)) {
                return true;
            }
            if (level.getBlockState(at).canOcclude()) {
                return false;
            }
        }
        return true;
    }

    /** The light's own falloff, and a little haze, so the far end never outshines the lens. */
    /**
     * The part of a carried lamp's sides past {@code fadeFrom}, fading out by {@code fadeTo}: from each ray's end at
     * {@code fadeFrom} on along it, to where it stopped or {@code fadeTo}. A ray that stopped before {@code fadeFrom} has
     * none, and the fringe beside it starts from part of the haze where it stopped, as a torn side does.
     */
    private static void fringe(VertexConsumer out, Matrix4f pose, Vector3f[] near, Vector3f[] far, Vector3f[] directions,
            float[] lengths, float[] farAlpha, float[] outer, float fadeFrom, float fadeTo, float reach, float alpha,
            ConeFalloff shape, float red, float green, float blue) {
        int rays = lengths.length;
        Vector3f[] end = new Vector3f[rays];
        float[] innerAlpha = new float[rays];
        float[] endAlpha = new float[rays];
        boolean[] goesOn = new boolean[rays];
        for (int k = 0; k < rays; k++) {
            goesOn[k] = outer[k] > lengths[k];
            if (goesOn[k]) {
                float length = Math.min(outer[k], fadeTo);
                end[k] = new Vector3f(directions[k]).mul(length).add(near[k]);
                innerAlpha[k] = farAlpha[k];
                endAlpha[k] = alphaAt(alpha, shape, length) * (fadeTo - length) / (fadeTo - fadeFrom)
                        * overshoot(outer, k, reach);
            } else {
                // Where it stopped, at part of the haze there, as a torn side starts: from nothing, the strip beside a
                // ray that landed short of the fade was a dark wedge
                end[k] = far[k];
                innerAlpha[k] = farAlpha[k] * TORN_SHARE;
                endAlpha[k] = innerAlpha[k];
            }
        }
        for (int k = 0; k < rays; k++) {
            int a = k;
            int b = (k + 1) % rays;
            if (goesOn[a] || goesOn[b]) {
                twoSided(out, pose, far[a], far[b], end[b], end[a], innerAlpha[a], endAlpha[b], endAlpha[a], red, green,
                        blue, innerAlpha[b]);
            }
        }
    }

    /**
     * How much of its haze a carried lamp's ray keeps along its whole length, by how far it ran on past {@code reach}
     * ({@code outer}: its full length, landed or not): all of it within, none once it ran on as far again plus
     * {@link #OVERSHOOT_PAST}. Aimed nearly level at a block close by, the beam's upper half rises well above the
     * crosshair over the first few blocks and its sides run on to ground far behind, which no cut past the landing
     * removes; faded from the lens on, they thin out and the beam goes to the spot it lights (owner, Nov 24). A block a
     * few steps before the ground keeps the haze round it: its sides land not far past it.
     */
    private static float overshoot(float[] outer, int k, float reach) {
        if (outer == null || outer[k] <= reach) {
            return 1;
        }
        return Math.max(0, 1 - (outer[k] - reach) / (reach + OVERSHOOT_PAST));
    }

    private static float alphaAt(float alpha, ConeFalloff shape, float length) {
        // onAxis is 0 at the origin itself, so compare against just in front of it
        double atLens = shape.onAxis(LENS_SAMPLE);
        double share = atLens > 0 ? Math.min(1, shape.onAxis(length) / atLens) : 0;
        return alpha * (float) (share * Math.max(0, 1 - HAZE * length / shape.range()));
    }

    private static Vector3f[] vectors(int count) {
        Vector3f[] vectors = new Vector3f[count];
        for (int i = 0; i < count; i++) {
            vectors[i] = new Vector3f();
        }
        return vectors;
    }

    /** Whether the box round every ray, from the lens to as far as any of it is drawn, may be in view. */
    private static boolean inView(Matrix4f pose, Vector3f[] near, Vector3f[] directions, float[] lengths) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int k = 0; k < near.length; k++) {
            Vector3f n = near[k];
            float length = lengths[k] + INTO_BLOCK;
            float fx = n.x + directions[k].x * length;
            float fy = n.y + directions[k].y * length;
            float fz = n.z + directions[k].z * length;
            minX = Math.min(minX, Math.min(n.x, fx));
            minY = Math.min(minY, Math.min(n.y, fy));
            minZ = Math.min(minZ, Math.min(n.z, fz));
            maxX = Math.max(maxX, Math.max(n.x, fx));
            maxY = Math.max(maxY, Math.max(n.y, fy));
            maxZ = Math.max(maxZ, Math.max(n.z, fz));
        }
        return ViewFrustum.mayShow(pose, minX, minY, minZ, maxX, maxY, maxZ);
    }

    /**
     * Both windings, so the beam shows from inside and outside whatever the culling state; one into {@link #BEAM_OPEN},
     * which does not cull.
     */
    private static void twoSided(VertexConsumer out, Matrix4f pose, Vector3f nearA, Vector3f nearB, Vector3f farB,
            Vector3f farA, float nearAlpha, float farAlphaB, float farAlphaA, float red, float green, float blue) {
        twoSided(out, pose, nearA, nearB, farB, farA, nearAlpha, farAlphaB, farAlphaA, red, green, blue, nearAlpha);
    }

    /** As above, with its own opacity at {@code nearB}. */
    private static void twoSided(VertexConsumer out, Matrix4f pose, Vector3f nearA, Vector3f nearB, Vector3f farB,
            Vector3f farA, float nearAlphaA, float farAlphaB, float farAlphaA, float red, float green, float blue,
            float nearAlphaB) {
        // One face, two windings: whether it comes near the camera is the same for both
        boolean close = nearCamera(pose, nearA, nearB, farB, farA);
        side(out, pose, nearA, nearB, farB, farA, nearAlphaA, nearAlphaB, farAlphaB, farAlphaA, red, green, blue, close);
        if (oneWinding) {
            return;
        }
        side(out, pose, nearB, nearA, farA, farB, nearAlphaB, nearAlphaA, farAlphaA, farAlphaB, red, green, blue, close);
    }

    /** 0 at night to 1 at a clear noon, in the player's world; rain and storms darken it. */
    static float daylight() {
        ClientLevel level = Minecraft.getInstance().level;
        return level == null ? 0 : Mth.clamp((level.getSkyDarken(1) - 0.2f) / 0.8f, 0, 1);
    }

    /**
     * The beam of a moving light, drawn in the world from its pose this frame rather than inside its contraption: Minecraft
     * skips a contraption whose box is out of view, and its beams went with it when the lamps left the screen.
     *
     * @param poseStack placed at the camera
     * @param lens      where the beam leaves the light, in the world
     * @param axis      unit vector the beam points along, in the world
     */
    public static void renderInWorld(PoseStack poseStack, MultiBufferSource buffers, Vec3 camera, Vec3 lens, Vec3 axis,
            ClientBeam beam, int rgb) {
        poseStack.pushPose();
        // Taken off in double, so a beam far from the world's origin stays steady
        poseStack.translate(lens.x - camera.x, lens.y - camera.y, lens.z - camera.z);
        render(poseStack, buffers, new Vector3f(), new Vector3f((float) axis.x, (float) axis.y, (float) axis.z), beam, rgb);
        poseStack.popPose();
    }

    /**
     * Draws the held beams ({@link #HELD}) after what Minecraft's buffer still holds (the last light bodies drawn). Called
     * once the block entities are drawn, and by {@link #flush}.
     */
    public static void drawHeld() {
        Minecraft.getInstance().renderBuffers().bufferSource().endLastBatch();
        HELD.endBatch();
    }

    /** Draws what {@link #renderInWorld} queued at once, so none of it waits for the next frame. */
    public static void flush(MultiBufferSource.BufferSource buffers) {
        if (buffers == Minecraft.getInstance().renderBuffers().bufferSource()) {
            drawHeld();
        }
        buffers.endBatch(BEAM);
        buffers.endBatch(BEAM_OPEN);
        buffers.endBatch(GLOW);
        buffers.endBatch(EndPackBeam.BEAM);
        buffers.endBatch(EndPackBeam.GLOW);
        buffers.endBatch(PackParticleBeam.BEAM);
        buffers.endBatch(PackParticleBeam.GLOW);
        buffers.endBatch(PackBeaconBeam.BEAM);
        buffers.endBatch(PackBeaconBeam.GLOW);
    }

    static float mix(float channel) {
        return channel + (1 - channel) * WHITE_MIX;
    }


    /**
     * One quad of the beam. Each corner's opacity is softened by how the camera sees it: haze within a few
     * blocks of the camera fades out (standing in or beside a beam, its faces would otherwise stack into a
     * white wall), and a face seen edge-on fades a little, so the beam's outline is soft.
     */
    private static void side(VertexConsumer out, Matrix4f pose, Vector3f nearA, Vector3f nearB, Vector3f farB,
            Vector3f farA, float nearAlphaA, float nearAlphaB, float farAlphaB, float farAlphaA, float red,
            float green, float blue, boolean close) {
        // Render thread only: scratch vectors, so 50 beams make no garbage every frame
        Vector3f normal = faceNormal(pose, nearA, nearB, farA);
        // The other winding's, from its own first corner as when both were drawn: a side that is not flat has another
        // normal there, and the edge-on fade follows it
        Vector3f otherNormal = oneWinding ? OTHER_NORMAL.set(faceNormal(pose, nearB, nearA, farB)) : null;
        if (oneWinding) {
            faceNormal(pose, nearA, nearB, farA);
        }
        int along = 1;
        int across = 1;
        if (close) {
            along = Mth.clamp(Mth.ceil(Math.max(nearA.distance(farA), nearB.distance(farB)) / NEAR_CELL), 1, MAX_NEAR_CELLS);
            across = Mth.clamp(Mth.ceil(Math.max(nearA.distance(nearB), farA.distance(farB)) / NEAR_CELL), 1, MAX_NEAR_CELLS);
        }
        for (int i = 0; i < along; i++) {
            float s0 = (float) i / along;
            float s1 = (float) (i + 1) / along;
            for (int j = 0; j < across; j++) {
                float t0 = (float) j / across;
                float t1 = (float) (j + 1) / across;
                point(CELL_A, nearA, nearB, farB, farA, s0, t0);
                point(CELL_B, nearA, nearB, farB, farA, s0, t1);
                point(CELL_C, nearA, nearB, farB, farA, s1, t1);
                point(CELL_D, nearA, nearB, farB, farA, s1, t0);
                float alphaA = blend(nearAlphaA, nearAlphaB, farAlphaB, farAlphaA, s0, t0);
                float alphaB = blend(nearAlphaA, nearAlphaB, farAlphaB, farAlphaA, s0, t1);
                float alphaC = blend(nearAlphaA, nearAlphaB, farAlphaB, farAlphaA, s1, t1);
                float alphaD = blend(nearAlphaA, nearAlphaB, farAlphaB, farAlphaA, s1, t0);
                if (!oneWinding) {
                    quad(out, pose, normal, CELL_A, alphaA, CELL_B, alphaB, CELL_C, alphaC, CELL_D, alphaD, red, green, blue);
                    continue;
                }
                // Drawn once, without culling, as culling showed both windings: each quad is two triangles, a b c and
                // c d a, the other winding b a d and d c b, and culling kept those that face the camera, each winding
                // with its own normal. A side whose rays end at different lengths is not flat: its windings split it
                // along different diagonals and fade it edge-on by different normals, and drawing one winding always
                // left hard wedges where a beam grazed the ground (Dec 8)
                pose.transformPosition(EYE_A.set(CELL_A));
                pose.transformPosition(EYE_B.set(CELL_B));
                pose.transformPosition(EYE_C.set(CELL_C));
                pose.transformPosition(EYE_D.set(CELL_D));
                boolean abc = frontFacing(EYE_A, EYE_B, EYE_C);
                boolean cda = frontFacing(EYE_C, EYE_D, EYE_A);
                boolean bad = frontFacing(EYE_B, EYE_A, EYE_D);
                boolean dcb = frontFacing(EYE_D, EYE_C, EYE_B);
                if (abc && cda && !bad && !dcb) {
                    quad(out, pose, normal, CELL_A, alphaA, CELL_B, alphaB, CELL_C, alphaC, CELL_D, alphaD, red, green, blue);
                } else if (bad && dcb && !abc && !cda) {
                    quad(out, pose, otherNormal, CELL_B, alphaB, CELL_A, alphaA, CELL_D, alphaD, CELL_C, alphaC, red, green, blue);
                } else {
                    // Folded and seen near its fold: each triangle that faces the camera, as a quad with a repeated corner
                    if (abc) {
                        quad(out, pose, normal, CELL_A, alphaA, CELL_B, alphaB, CELL_C, alphaC, CELL_C, alphaC, red, green, blue);
                    }
                    if (cda) {
                        quad(out, pose, normal, CELL_C, alphaC, CELL_D, alphaD, CELL_A, alphaA, CELL_A, alphaA, red, green, blue);
                    }
                    if (bad) {
                        quad(out, pose, otherNormal, CELL_B, alphaB, CELL_A, alphaA, CELL_D, alphaD, CELL_D, alphaD, red, green, blue);
                    }
                    if (dcb) {
                        quad(out, pose, otherNormal, CELL_D, alphaD, CELL_C, alphaC, CELL_B, alphaB, CELL_B, alphaB, red, green, blue);
                    }
                }
            }
        }
    }

    private static void quad(VertexConsumer out, Matrix4f pose, Vector3f normal, Vector3f a, float alphaA, Vector3f b,
            float alphaB, Vector3f c, float alphaC, Vector3f d, float alphaD, float red, float green, float blue) {
        vertex(out, pose, a, normal, alphaA, red, green, blue);
        vertex(out, pose, b, normal, alphaB, red, green, blue);
        vertex(out, pose, c, normal, alphaC, red, green, blue);
        vertex(out, pose, d, normal, alphaD, red, green, blue);
    }

    /**
     * Whether the triangle a, b, c (relative to the camera) faces the camera, as culling judges it: its normal by the
     * right hand points back toward the camera at the origin. Turning that space changes no dot product, so the pose's
     * missing camera turn does not matter. A triangle with no area faces nowhere, as culling draws nothing of it.
     */
    private static boolean frontFacing(Vector3f a, Vector3f b, Vector3f c) {
        float abx = b.x - a.x;
        float aby = b.y - a.y;
        float abz = b.z - a.z;
        float acx = c.x - a.x;
        float acy = c.y - a.y;
        float acz = c.z - a.z;
        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        return nx * a.x + ny * a.y + nz * a.z < 0;
    }

    /** True when some of the side comes within {@link #nearFadeEnd} of the camera, where its haze fades. */
    private static boolean nearCamera(Matrix4f pose, Vector3f nearA, Vector3f nearB, Vector3f farB, Vector3f farA) {
        float limit = nearFadeEnd + NEAR_CELL;
        // The camera sits at the origin of the space the pose leads to. The side lies within the sphere round its corners'
        // middle that holds all four: if even that sphere's nearest point is that far off, so is every point sampled below.
        // Most sides end here; from high over many beams the plane test below let most through, and the samples cost
        // nearly all of the beams' time (Dec 7, a hundred Floodlights)
        Vector3f middle = VIEW.set(nearA).add(nearB).add(farB).add(farA).mul(0.25f);
        float radius = (float) Math.sqrt(Math.max(Math.max(middle.distanceSquared(nearA), middle.distanceSquared(nearB)),
                Math.max(middle.distanceSquared(farB), middle.distanceSquared(farA))));
        // Scaled by the pose's largest stretch, for a Ponder scene's
        Vector3f scale = pose.getScale(EDGE);
        radius *= Math.max(scale.x, Math.max(scale.y, scale.z));
        if (pose.transformPosition(middle).length() - radius >= limit) {
            return false;
        }
        // A side whose plane is that far off is too
        Vector3f normal = faceNormal(pose, nearA, nearB, farA);
        if (Math.abs(pose.transformPosition(VIEW.set(nearA)).dot(normal)) >= nearFadeEnd) {
            return false;
        }
        for (int i = 0; i <= NEAR_SAMPLES; i++) {
            for (int j = 0; j <= NEAR_SAMPLES; j++) {
                point(VIEW, nearA, nearB, farB, farA, (float) i / NEAR_SAMPLES, (float) j / NEAR_SAMPLES);
                if (pose.transformPosition(VIEW).length() < limit) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The side's unit normal as the camera sees it, in a scratch vector. */
    private static Vector3f faceNormal(Matrix4f pose, Vector3f nearA, Vector3f nearB, Vector3f farA) {
        Vector3f normal = NORMAL.set(nearB).sub(nearA).cross(EDGE.set(farA).sub(nearA));
        pose.transformDirection(normal);
        if (normal.lengthSquared() > 1e-12f) {
            normal.normalize();
        }
        return normal;
    }

    /** The point {@code s} of the way from the lens end to the far end and {@code t} of the way from A to B. */
    private static Vector3f point(Vector3f into, Vector3f nearA, Vector3f nearB, Vector3f farB, Vector3f farA, float s,
            float t) {
        float nx = nearA.x + (nearB.x - nearA.x) * t;
        float ny = nearA.y + (nearB.y - nearA.y) * t;
        float nz = nearA.z + (nearB.z - nearA.z) * t;
        return into.set(nx + (farA.x + (farB.x - farA.x) * t - nx) * s, ny + (farA.y + (farB.y - farA.y) * t - ny) * s,
                nz + (farA.z + (farB.z - farA.z) * t - nz) * s);
    }

    private static float blend(float nearA, float nearB, float farB, float farA, float s, float t) {
        float near = nearA + (nearB - nearA) * t;
        return near + (farA + (farB - farA) * t - near) * s;
    }

    private static void vertex(VertexConsumer out, Matrix4f pose, Vector3f at, Vector3f normal, float alpha,
            float red, float green, float blue) {
        // Camera-relative position: the poses here only move and turn, so its length is the distance
        Vector3f view = pose.transformPosition(VIEW.set(at));
        float distance = view.length();
        float near = Mth.clamp((distance - NEAR_FADE_START) / (nearFadeEnd - NEAR_FADE_START), 0, 1);
        near = NEAR_FLOOR + (1 - NEAR_FLOOR) * near * near * (3 - 2 * near);
        float facing = distance > 1e-4f ? Math.abs(view.dot(normal)) / distance : 1;
        float edge = EDGE_FLOOR + (1 - EDGE_FLOOR) * facing;
        out.addVertex(pose, at.x, at.y, at.z).setColor(red, green, blue, alpha * near * edge);
    }
}
