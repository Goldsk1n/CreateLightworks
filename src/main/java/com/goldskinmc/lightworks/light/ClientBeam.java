package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.beam.BeamFrame;
import com.goldskinmc.lightworks.beam.BeamSpot;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.compat.DynamicLights;
import com.goldskinmc.lightworks.compat.DynamicSpot;
import com.goldskinmc.lightworks.host.BeamPose;
import com.goldskinmc.lightworks.host.SableHost;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The client half of one beam: traces it, moves its dynamic spot to where it lands, and remembers how far
 * it reaches for the cosmetic beam. The visible beam is a square truncated pyramid ({@link BeamFrame}), so
 * besides its centre a beam traces the rays along its corners and edge middles: a beam grazing a wall
 * stops on it where it touches it and goes on beside it. Client thread only.
 */
public final class ClientBeam {
    /**
     * Each spot change makes LambDynamicLights rebuild every chunk section the spot touches, so a spot is
     * only moved once it is this far (in blocks) from where it was last published.
     */
    private static final double MIN_SPOT_MOVE = 0.25;
    /** How long a moved light also stays at its old place, in ticks ({@link #handoff}). */
    private static final int HANDOFF_TICKS = 1;
    /**
     * Handoffs only for lights this near the camera, and at most this many a tick: each is a second change for the
     * dynamic lights mod to mesh, and with one for every light 50 flying Searchlights cost LambDynamicLights 6 s of its
     * threads a second against 1.8, frames 14 ms against 10 (load, Nov 21). A dip far off or among many lights is not seen.
     */
    private static final double HANDOFF_DISTANCE = 32;
    private static final int HANDOFFS_PER_TICK = 2;
    private static long handoffTick = Long.MIN_VALUE;
    private static int handoffsThisTick;
    private static final double MIN_PEAK_CHANGE = 0.5;
    /** About 1 degree. */
    private static final double MIN_DIRECTION_DOT = 0.99985;
    /** Longest beam outside the real world (Ponder scenes), so beams stay inside the scene. */
    private static final double PREVIEW_RANGE = 8;
    /** Moving lights further from the camera than this trace only their centre (corners would not show). */
    private static final double CORNER_TRACE_DISTANCE = 32;
    /**
     * A moving light whose centre ray lands traces its corner rays only every this many ticks (lights take
     * turns); in between each corner keeps its last length relative to the centre, which holds while the beam
     * sweeps one surface.
     */
    private static final int MOVING_CORNER_INTERVAL = 8;
    private static final int CORNERS = BeamFrame.GRID * BeamFrame.GRID;
    private static final int CENTRE = BeamFrame.corner(0, 0);
    /** Blocks of tinted glow round the spot per level of light there: block light fades one level a block. */
    private static final double GLOW_PER_LEVEL = 0.5;
    /** An undyed beam's spot, warm white like its lens. */
    private static final int WHITE_SPOT = 0xFFF4DC;
    /**
     * Time all moving lights together may spend finding their lit faces each tick. Over it they take turns, each
     * refreshing less often, so a scene full of them keeps its frame rate and only their spots step. Past
     * {@link #MAX_LAYERS_INTERVAL} ticks a spot would no longer follow its beam, so they go without until fewer want one.
     */
    private static final long LAYERS_BUDGET_NANOS = 1_500_000;
    private static final int MAX_LAYERS_INTERVAL = 10;
    private static final int LAYERS_SAMPLE_TICKS = 20;
    private static final int TOO_BIG_RETRY_TICKS = 10;
    /** How far beyond a moving beam's edge its faces are looked for, in blocks, at least and at most. */
    private static final double LIVE_MARGIN_MIN = 0.3;
    private static final double LIVE_MARGIN_MAX = 1.5;
    /** A carried lamp's faces are found again between ticks at most this often, when its beam has gone this share of the margin. */
    private static final int MAX_REFINDS_PER_TICK = 3;
    private static final double REFIND_SHARE = 0.8;
    /**
     * Faces of moving beams lit again per frame, all lights together: about 25 beam-shape sums each. Over it, the rest
     * keep their light from the tick.
     */
    private static final int RELIGHT_FACES_PER_FRAME = 6000;
    /** A moving light's colour and spot fade from this far from the camera, in blocks, and are gone at the next. */
    private static final double LAYER_FADE_DISTANCE = 48;
    private static final double LAYER_DISTANCE = 64;
    /** Blocks past the lit area whose change still counts, for the faces they cover or uncover. */
    private static final double CHANGE_MARGIN = 2;
    private static long layersTick;
    private static int layersWanted;
    private static int layersInterval = 1;
    private static boolean layersOff;
    private static boolean layersSampled;
    private static double layersAverageNanos;

    /** The moving lights' average time to find their lit faces, in milliseconds (for measurements). */
    public static double layersAverageMillis() {
        return layersAverageNanos / 1e6;
    }

    private ConeFalloff shape;
    /** Half the lens's width, in blocks: the square the beam starts as, flush on the glass. */
    private final float ownLensHalf;
    /** The same at the size its vehicle gives it ({@link BeamPose#scale}). */
    private float lensHalf;
    @Nullable
    private DynamicSpot spot;
    @Nullable
    private ProjectedTint tint;
    @Nullable
    private ProjectedTint spotLayer;
    /** The same two layers on the Sable vehicle the beam lands on, if any. */
    @Nullable
    private ProjectedTint vehicleTint;
    @Nullable
    private ProjectedTint vehicleSpot;
    /** The light itself on that vehicle's blocks, which get no block light. */
    @Nullable
    private ProjectedTint vehicleLight;
    /** Where rays stopped on a Sable vehicle at the last trace, in its own coordinates, and one such world point. */
    private final List<Vec3> vehicleEnds = new ArrayList<>();
    @Nullable
    private Vec3 vehicleSky;
    private int layersRgb = -1;
    private int layersBrightness;
    private boolean layersShown;
    /** The local player's own carried lamp: finds its faces every tick, outside the turns other moving lights take. */
    private boolean own;

    /** A beam found too big for the limit tries again at this game time. */
    private long retryAt;
    /** Moved since its lit faces were last found, waiting for its turn. */
    private boolean layersStale;
    private long changesSeen = BlockChanges.count();
    @Nullable
    private BeamSpot lastSpot;
    /** For a light that follows its beam each frame: the tick's spot when its painted faces were last found. */
    @Nullable
    private BeamSpot tickSpot;
    private double length;
    /** Corner length over centre length at the last corner trace, by {@link BeamFrame#corner} index. */
    private final float[] cornerRatios = new float[CORNERS];
    /** How far each ray round the visible beam's rim reached ({@link BeamFrame#rimU}), and that over the centre's length. */
    private final float[] rimLengths = new float[BeamFrame.RIM];
    private final float[] rimRatios = new float[BeamFrame.RIM];
    /** Whether each rim ray stopped on a block, rather than running out of range. */
    private final boolean[] rimHits = new boolean[BeamFrame.RIM];
    private int ticksToCorners;
    /**
     * Each corner and edge ray's last trace, by {@link BeamFrame#corner} index: how far it reached, whether it landed
     * usefully, and the normal of the face it struck. Between traces a moving light carries them with its beam (the same
     * distance along the same ray of the beam as it is now), so its light and its painted square come from every ray on
     * every tick, not from the centre alone on seven ticks in eight.
     */
    private final double[] cornerDistances = new double[CORNERS];
    private final boolean[] cornerLanded = new boolean[CORNERS];
    private final Vec3[] cornerNormals = new Vec3[CORNERS];
    /** Where the corner and edge rays landed this tick, traced or carried, for the light's weighted middle. */
    private final List<BeamTrace.Landing> edgeLandings = new ArrayList<>();
    /**
     * For a light that follows its beam each frame: how far the tick's weighted middle lay from its centre landing, kept
     * the same for the frames until the next tick.
     */
    private Vec3 middleOffset = Vec3.ZERO;
    /**
     * With {@link #middleOffset}: how far the tick's middle cut its light (at its deepest landing) lay from the centre
     * landing, and the middle's struck-face normal. The frames keep them: moved with the middle, the cut came forward
     * with it, and a headlamp aimed low down a tunnel left the wall it pointed at dark, the floor having pulled the
     * middle 1.6 blocks back from it (owner, Nov 25; handheld-seam).
     */
    private Vec3 cutOffset = Vec3.ZERO;
    private Vec3 middleNormal = Vec3.ZERO;
    /** The tick's middle's strength, kept for the frames as its place and cut are. */
    private double middlePeak;
    /** The tick's centre ray landed: frames move the light only then ({@link #followFrame}). */
    private boolean tickCentreLanded;
    /**
     * A moving light's handoff: when its light moves, a second light stays where it was for {@value #HANDOFF_TICKS} tick.
     * Minecraft re-meshes the chunk sections round a moved light one by one, and the sections under the old and the new
     * place came up a frame apart: for that frame a lit patch spanning them had neither light, and dipped (the ship
     * clip's one-frame dips, the same frames whatever the dynamic lights mod). With both lights there for a tick, every
     * section meshed in between has one of them. Only with a dynamic lights mod: two of our client light blocks for a
     * tick, then one, made the lit patch pulse.
     */
    @Nullable
    private DynamicSpot handoff;
    private int handoffTicks;
    /** Nearest place a corner or edge ray landed at the last corner trace, for when the centre ray misses. */
    @Nullable
    private BeamTrace.Landing landing;
    private int brightness;
    private int tintRgb = -1;
    private float skyExposure;
    private boolean preview;
    /** Whether the last update was of a moving light. */
    private boolean moving;
    /** Where a moving light's centre landed when its faces were last found, for how far to look beyond its edge. */
    @Nullable
    private Vec3 layersEnd;
    /** How far beyond its edge the faces were looked for when last found. */
    private double layersMargin = LIVE_MARGIN_MIN;
    /** Faces found again between ticks this tick ({@link #refindIfLeft}), and whether that is happening now. */
    private int refindsThisTick;
    private boolean refinding;

    /**
     * Set by carried lamps: LambDynamicLights' light follows the beam as it is drawn each frame, not once a tick. A
     * lamp turned with the mouse otherwise left the light a tick behind (owner, Nov 18: "light jumps from block to
     * block"); under LambDynamicLights the turning test clips blinked about half as often.
     */
    private boolean spotEveryFrame;
    /** Which way the side of the beam's square faces, from its pose ({@link BeamPose#side}); null for the usual. */
    private double @Nullable [] sideHint;
    /** A carried lamp: see {@link #endSidesNearLanding}. */
    private boolean shortSides;
    /** The eased {@link #sideReach}, -1 before the first frame, and the time it was last eased. */
    private float sideReach = -1;
    private long sideReachAt;
    /** A carried lamp's sides run at full strength to this share of the centre's landing distance plus this many blocks... */
    private static final double SIDE_REACH_SCALE = 1.15;
    private static final double SIDE_REACH_PAST = 1;
    /** ...eased with this time constant, in seconds. */
    private static final float SIDE_REACH_EASE = 0.08f;
    /** A carried lamp's grid of client light blocks, in {@link #poolMode}. */
    @Nullable
    private ClientLightPool pool;
    /** The world the pool's blocks stand in, to take them away again (never the client's world fetched here: see followSpots). */
    @Nullable
    private Level poolLevel;
    /** Where the carried lamp's beam was at the last pool update, for how far it moves in a tick. */
    @Nullable
    private Vec3 poolOrigin;
    @Nullable
    private Vec3 poolDirection;
    /** A beam that turned and moved less than this in a tick counts as held still. */
    private static final double POOL_STILL_DEGREES = 0.5;
    private static final double POOL_STILL_BLOCKS = 0.05;
    /**
     * The level of each of a carried lamp's pool blocks at full brightness (owner, Nov 20: chosen over 10 and 15, and
     * over one block at 15).
     */
    private static final int POOL_LEVEL = 12;
    /** Neighbouring pool rays landing further apart than this get one between them, at most this many times over. */
    private static final double POOL_GAP = 2;
    private static final int POOL_SPLITS = 3;
    private static final int POOL_MAX_RAYS = 64;

    public ClientBeam(ConeFalloff shape, float lensHalf) {
        this.shape = shape;
        this.ownLensHalf = lensHalf;
        this.lensHalf = lensHalf;
    }

    /**
     * Marks a carried lamp, whose visible sides end a little past where its centre lands ({@link #sideReach}). Aimed from
     * the hand at the crosshair, its beam is nearly level at a block close by, and its upper rays ran on into the sky.
     */
    public void endSidesNearLanding() {
        this.shortSides = true;
    }

    /** True for a carried lamp ({@link #endSidesNearLanding}). */
    public boolean shortSides() {
        return shortSides;
    }

    /**
     * How far a carried lamp's visible sides run at full strength, eased over a few frames as the centre's landing comes
     * nearer or goes further, so the beam does not jump in length when the crosshair crosses an edge; 0 for every other
     * light. It may reach past the beam's range: aimed far or into the open, {@code BeamVisual} still thins the sides
     * out before the range ends (they ran on to it at full strength and ended there as a wall; owner, Dec 2).
     */
    public float sideReach() {
        if (!shortSides || length <= 0) {
            sideReach = -1;
            return 0;
        }
        float target = (float) (length * SIDE_REACH_SCALE + SIDE_REACH_PAST);
        long now = System.nanoTime();
        if (sideReach < 0) {
            sideReach = target;
        } else {
            float seconds = Math.min(0.25f, (now - sideReachAt) / 1e9f);
            sideReach += (target - sideReach) * (1 - (float) Math.exp(-seconds / SIDE_REACH_EASE));
        }
        sideReachAt = now;
        return sideReach;
    }

    /** Which way the side of the beam's square faces, from its last pose ({@link BeamPose#side}); null for the usual. */
    public double @Nullable [] sideHint() {
        return sideHint;
    }

    /** The dynamic light follows the beam every frame (carried lamps); see {@link #spotEveryFrame}. */
    public void followSpotEveryFrame() {
        this.spotEveryFrame = true;
    }

    /**
     * Moves the dynamic light of every light that follows its beam each frame to where the beam lands this frame. Handed
     * the client's world by {@link ClientBeamFrames}: this class is loaded on dedicated servers too (every light makes
     * one), and storing {@code Minecraft.getInstance().level} in a {@code Level} here made Java load the client-only
     * {@code ClientLevel} with it, which crashed a dedicated server as soon as a light was placed (game tests, Nov 20).
     */
    static void followSpots(Level level, float partialTick) {
        for (BeamSource source : ClientBeams.snapshot()) {
            ClientBeam beam = source.beam();
            if (!beam.spotEveryFrame || !beam.moving || beam.brightness <= 0) {
                continue;
            }
            BeamPose at = source.renderBeam(partialTick);
            BeamTrace.Hit hit = BeamTrace.trace(level, at.origin(), at.direction(), BeamTrace.range(beam.shape));
            if (beam.followsFrames() && ClientSafety.works(ClientSafety.DYNAMIC_LIGHT)) {
                try {
                    beam.followFrame(at, hit);
                } catch (RuntimeException e) {
                    ClientSafety.failed(ClientSafety.DYNAMIC_LIGHT, e);
                }
            }
            if (ClientSafety.works(ClientSafety.LAYERS)) {
                try {
                    beam.refindIfLeft(level, at, hit);
                } catch (RuntimeException e) {
                    ClientSafety.failed(ClientSafety.LAYERS, e);
                    beam.clearLayers();
                }
            }
        }
    }

    /**
     * A carried lamp turned fast: its painted faces are found once a tick, a little beyond its edge, and a flick (20
     * degrees a tick, its spot 5 blocks a tick 15 blocks away) ran the drawn beam past them, so the lit square went out or
     * showed in part for a frame or two (carried-light test clips, Nov 18). When the beam drawn this frame has gone most
     * of that margin from where they were found, they are found again now, from where it lands, at most
     * {@value #MAX_REFINDS_PER_TICK} times a tick. A wider margin instead reached the face limit and cost more on every tick.
     */
    private void refindIfLeft(Level level, BeamPose at, BeamTrace.Hit hit) {
        if (!layersShown || layersEnd == null || !hit.hitBlock() || refindsThisTick >= MAX_REFINDS_PER_TICK) {
            return;
        }
        Vec3 end = hit.end();
        if (end.distanceTo(layersEnd) <= layersMargin * REFIND_SHARE) {
            return;
        }
        refindsThisTick++;
        refinding = true;
        try {
            updateLayers(level, at, new BeamTrace.Landing(hit, at.direction(), shape.onAxis(hit.distance())),
                    List.of(end), brightness, tintRgb, true);
        } finally {
            refinding = false;
        }
    }

    /**
     * True when the dynamic light follows the beam each frame: a carried lamp under LambDynamicLights
     * ({@link DynamicSpot#movesEveryFrame}). A client light block stays at once a tick and a whole block: every move
     * makes Minecraft relight and re-mesh the sections round it, finished over several frames, and moved every frame,
     * or in half blocks (two blocks a level lower near a border), the ground pulsed brighter and darker far more often.
     * Sodium Dynamic Lights moved every frame halved the frame rate and blinked more (carried-light test clips, Nov 18).
     */
    private boolean followsFrames() {
        return spotEveryFrame && spot != null && spot.movesEveryFrame();
    }

    private void followFrame(BeamPose at, BeamTrace.Hit hit) {
        if (!hit.hitBlock() || !tickCentreLanded) {
            // Landing nowhere, this frame or this tick: the tick's light from its landed rays stands. Taken from the
            // frame's centre while the tick's landed nowhere, the light leapt for a frame to the far wall the turn had just
            // brought into reach, at the strength of that dim end, and the hall went dark (headlamp-sweep, Nov 25)
            return;
        }
        BeamSpot next = BeamTrace.spotFor(hit, at.direction(), shape.onAxis(hit.distance()) * brightness / 15.0);
        if (next != null && middleOffset != Vec3.ZERO) {
            // The light where the tick's middle put it, cut where the tick's middle cut it, both carried with the beam
            next = new BeamSpot(next.spotX() + middleOffset.x, next.spotY() + middleOffset.y, next.spotZ() + middleOffset.z,
                    next.surfaceX() + cutOffset.x, next.surfaceY() + cutOffset.y, next.surfaceZ() + cutOffset.z,
                    next.dirX(), next.dirY(), next.dirZ(), middlePeak, middleNormal.x, middleNormal.y, middleNormal.z);
        }
        if (worthPublishing(lastSpot, next)) {
            lastSpot = next;
            setSpot(next);
        }
    }

    public float lensHalf() {
        return lensHalf;
    }

    /** A lens refocused the light: the next trace uses {@code shape}. */
    public void setShape(ConeFalloff shape) {
        this.shape = shape;
    }

    public ConeFalloff shape() {
        return shape;
    }

    /** Drawn in a Ponder scene, not the world. */
    public boolean preview() {
        return preview;
    }

    /**
     * @param beam  the beam as of this tick
     * @param drawn for a moving light, where its host will draw it halfway to the next tick. The dynamic
     *              light changes 20 times a second while the beam is drawn every frame, so the spot is
     *              placed where the beam will be on average until the next update. Hosts interpolate
     *              differently (Sable vehicles lag a tick behind, bearings extrapolate ahead), so this
     *              comes from the host's own render pose.
     * @param brightness 0 (off) to 15; scales the spot and the cosmetic beam
     * @param tintRgb    a dyed light's colour, 0xRRGGBB, painted onto what the beam lights
     *                   ({@link ProjectedTint}); -1 for an undyed light, whose light stays white
     */
    public void update(Level level, BeamPose beam, BeamPose drawn, int brightness, int tintRgb) {
        refindsThisTick = 0;
        if (handoffTicks > 0 && --handoffTicks == 0 && handoff != null) {
            setHandoff(null);
        }
        if (!ClientBeams.enabled() || brightness <= 0) {
            off();
            return;
        }
        if (spot == null) {
            // Ponder scenes and contraption render worlds draw beams too, but only the real world gets light
            spot = ClientBeams.isRealWorld(level) ? DynamicLights.createSpot() : DynamicSpot.NONE;
        } else if (spot != DynamicSpot.NONE && (spot instanceof ClientLightSpot) != DynamicLights.usesClientBlocks()) {
            // A shader pack lit by light blocks came or went (DynamicLights.usesClientBlocks): over to the other path
            switchSpotPath();
        }
        BeamPose at = beam.moving() ? drawn : beam;
        moving = at.moving();
        sideHint = at.sideHint();
        lensHalf = (float) (ownLensHalf * at.scale());
        double range = BeamTrace.range(shape);
        BeamTrace.Hit hit = BeamTrace.trace(level, at.origin(), at.direction(),
                ClientBeams.isRealWorld(level) ? range : Math.min(range, PREVIEW_RANGE));
        // The cosmetic beam follows every tick; the lit spot only when it has moved enough to show
        length = hit.distance();
        List<Vec3> ends = traceCorners(level, at, hit, ClientBeams.isRealWorld(level) ? range : Math.min(range, PREVIEW_RANGE));
        // Centre ray in the open but part of the beam on something: light where that part lands
        BeamTrace.Landing lit = hit.hitBlock()
                ? new BeamTrace.Landing(hit, at.direction(), shape.onAxis(hit.distance()))
                : landing;
        // The dynamic light is block light round the spot: a lens narrowing the beam spills less (ConeFalloff.spill)
        BeamSpot next = lit == null ? null
                : BeamTrace.spotFor(lit.hit(), lit.direction(), shape.spillOf(lit.light()) * brightness / 15.0);
        middleOffset = Vec3.ZERO;
        tickCentreLanded = hit.hitBlock();
        // Not for our client light block: a whole block at a whole level, it only stepped more often from a middle that
        // drifts, and the ship clip's patch blinked more with it than without (Nov 21)
        if (moving && next != null && hit.hitBlock() && !edgeLandings.isEmpty() && !(spot instanceof ClientLightSpot)) {
            // On terraced ground the centre ray jumps from step to step as the light moves, and its light jumped with it
            // (the ship clip's dip, since 1.0.0): the light goes to the middle of every ray's landing, weighted by its light
            // and by how near it lands to the centre's depth: down a hall, the lower rays' floor pulled it off the wall
            // Its strength too: from the centre's distance alone, a tick where the centre ray slipped past a step and
            // landed further back weakened the whole light, and the lit patch dipped for that tick (ship clip, Nov 21)
            // A carried lamp's centre dims toward the end of its reach, and the nearer rays, landing in full light, count
            // more and more: at a grazing tilt the light jumped from the dim far end back to them once the centre landed
            // nowhere (owner, Nov 25; handheld-tilt). Placed and vehicle lights as before
            double relax = spotEveryFrame ? Math.max(0, Math.min(1, 1 - lit.light() / 15.0)) : 0;
            double weight = BeamTrace.weight(lit, lit, relax);
            double distance = weight * lit.hit().distance();
            for (BeamTrace.Landing edge : edgeLandings) {
                double w = BeamTrace.weight(lit, edge, relax);
                weight += w;
                distance += w * edge.hit().distance();
            }
            double peak = weight > 0 ? shape.onAxis(distance / weight) : lit.light();
            BeamSpot middle = BeamTrace.middleSpot(lit, edgeLandings, shape.spillOf(peak) * brightness / 15.0, relax);
            if (middle != null) {
                middleOffset = new Vec3(middle.spotX() - next.spotX(), middle.spotY() - next.spotY(),
                        middle.spotZ() - next.spotZ());
                cutOffset = new Vec3(middle.surfaceX() - next.surfaceX(), middle.surfaceY() - next.surfaceY(),
                        middle.surfaceZ() - next.surfaceZ());
                middleNormal = new Vec3(middle.normalX(), middle.normalY(), middle.normalZ());
                middlePeak = middle.peak();
                next = middle;
            }
        } else if (spotEveryFrame && moving && !hit.hitBlock() && !edgeLandings.isEmpty()
                && !(spot instanceof ClientLightSpot)) {
            // A carried lamp whose centre lands nowhere: the middle of its landed rays by their light, as the centre's
            // own light left it, not one ray picked from them; a ray nearing the end of its reach counts for little, so
            // none drops out with a jump
            double weight = 0;
            double distance = 0;
            for (BeamTrace.Landing edge : edgeLandings) {
                weight += edge.light();
                distance += edge.light() * edge.hit().distance();
            }
            if (weight > 0) {
                BeamSpot middle = BeamTrace.middleOf(edgeLandings, shape.onAxis(distance / weight) * brightness / 15.0);
                if (middle != null) {
                    next = middle;
                }
            }
        }
        this.brightness = brightness;
        this.tintRgb = tintRgb;
        preview = !ClientBeams.isRealWorld(level);
        // Open sky at the lens: daylight washes the visible beam out there (Ponder scenes never)
        skyExposure = ClientBeams.isRealWorld(level)
                ? level.getBrightness(LightLayer.SKY, BlockPos.containing(at.origin())) / 15f : 0;
        updatePool(level, at, brightness);
        boolean moved;
        if (followsFrames()) {
            // The dynamic light is moved each frame (followFrame), so lastSpot no longer says whether the painted faces
            // need finding again: judged from the tick's own spot. From lastSpot they were never found again once the
            // frames had moved it, and the square stayed on old faces with a stepped edge (owner, Nov 18)
            moved = worthPublishing(tickSpot, next);
            if (moved) {
                tickSpot = next;
            }
            // Where the centre ray lands nowhere, the tick's edge landing is the light's
            if (!hit.hitBlock() && worthPublishing(lastSpot, next)) {
                lastSpot = next;
                setSpot(next);
            }
        } else {
            moved = worthPublishing(lastSpot, next);
            if (moved) {
                if (moving && lastSpot != null && next != null && !(spot instanceof ClientLightSpot)
                        && cameraDistanceSqr(at) < HANDOFF_DISTANCE * HANDOFF_DISTANCE && takeHandoff(level)) {
                    setHandoff(lastSpot);
                    handoffTicks = HANDOFF_TICKS;
                }
                lastSpot = next;
                setSpot(next);
            }
        }
        if (ClientSafety.works(ClientSafety.LAYERS)) {
            try {
                updateLayers(level, at, lit, ends, brightness, tintRgb, moved);
            } catch (RuntimeException e) {
                ClientSafety.failed(ClientSafety.LAYERS, e);
                clearLayers();
            }
        }
    }

    /**
     * With no dynamic lights mod, a carried lamp lights the blocks its beam lands in ({@link ClientLightPool}) rather than
     * one bright block at its spot, which stepped a block at a time after the square (owner, Nov 18-20).
     */
    private boolean poolMode() {
        return spotEveryFrame && spot instanceof ClientLightSpot;
    }

    /** The carried lamp's grid of client light blocks, from a 3x3 spread of rays over its whole visible beam (corners, edges, centre). */
    private void updatePool(Level level, BeamPose at, int brightness) {
        if (!poolMode() || !ClientBeams.isRealWorld(level) || !ClientSafety.works(ClientSafety.DYNAMIC_LIGHT)) {
            clearPool();
            return;
        }
        try {
            if (pool == null || poolLevel != level) {
                clearPool();
                pool = new ClientLightPool();
                poolLevel = level;
            }
            int lightLevel = Math.max(1, Math.min(15, POOL_LEVEL * brightness / 15));
            // Block light changes 20 times a second and shows a frame or two later, so a lamp spun round left its light
            // behind (owner, Nov 20). While it moves, the cells go where the beam will be a tick on, by how far it moved
            // in the last tick, and a cell the beam has left goes at once; held still, cells keep their light a few ticks
            // so the beam's edge does not blink
            Vec3 origin = at.origin();
            Vec3 direction = at.direction().normalize();
            boolean still = true;
            if (poolOrigin != null && poolDirection != null) {
                double turned = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, direction.dot(poolDirection)))));
                double moved = origin.distanceTo(poolOrigin);
                still = turned < POOL_STILL_DEGREES && moved < POOL_STILL_BLOCKS;
                if (!still) {
                    Vec3 aheadOrigin = origin.add(origin.subtract(poolOrigin));
                    Vec3 aheadDirection = direction.add(direction.subtract(poolDirection)).normalize();
                    poolOrigin = origin;
                    poolDirection = direction;
                    origin = aheadOrigin;
                    direction = aheadDirection;
                }
            }
            if (still) {
                poolOrigin = origin;
                poolDirection = direction;
            }
            List<BeamTrace.Landing> landings = poolLandings(level, origin, direction);
            pool.update(level, landings, lightLevel, level.getGameTime(), still ? ClientLightPool.HOLD_TICKS : 0);
        } catch (RuntimeException e) {
            ClientSafety.failed(ClientSafety.DYNAMIC_LIGHT, e);
            clearPool();
        }
    }

    /**
     * Where the carried lamp's beam lands, for its light blocks: a 3x3 spread of rays over its whole visible beam, and
     * between any two neighbouring rays that land more than {@value #POOL_GAP} blocks apart, more rays, halving the gap
     * up to {@value #POOL_SPLITS} times. On ground seen at a slant the three rows of the spread landed several blocks
     * apart, block light fell a level or two between them, and the lit area had dark bands across it (owner, Nov 20).
     */
    private List<BeamTrace.Landing> poolLandings(Level level, Vec3 origin, Vec3 axis) {
        double[] u = BeamFrame.side(axis.x, axis.y, axis.z, sideHint);
        double[] v = BeamFrame.up(axis.x, axis.y, axis.z, u);
        double spread = Math.tan(BeamTrace.visibleHalfAngle(shape)) / 2;
        double range = BeamTrace.range(shape);
        int size = 2 << POOL_SPLITS;   // lattice points per side minus one: rays at multiples of 1/(size/2)
        BeamTrace.Hit[][] hits = new BeamTrace.Hit[size + 1][size + 1];
        int[] traced = {0};
        java.util.function.BiFunction<Integer, Integer, BeamTrace.Hit> cast = (i, j) -> {
            if (hits[i][j] == null) {
                double cu = i * 2.0 / size - 1;
                double cv = j * 2.0 / size - 1;
                Vec3[] ray = BeamTrace.ray(cu, cv, origin, axis, u, v, spread, lensHalf / 2);
                hits[i][j] = BeamTrace.trace(level, ray[0], ray[1], range);
                traced[0]++;
            }
            return hits[i][j];
        };
        int step = size / 2;
        for (int i = 0; i <= size; i += step) {
            for (int j = 0; j <= size; j += step) {
                cast.apply(i, j);
            }
        }
        // Halve the gaps along the rows and columns of the spread wherever two neighbours landed far apart
        for (; step > 1 && traced[0] < POOL_MAX_RAYS; step /= 2) {
            for (int line = 0; line <= size; line += step) {
                for (int k = 0; k + step <= size; k += step) {
                    for (boolean alongV : new boolean[] {true, false}) {
                        int ai = alongV ? line : k, aj = alongV ? k : line;
                        int bi = alongV ? line : k + step, bj = alongV ? k + step : line;
                        BeamTrace.Hit a = hits[ai][aj];
                        BeamTrace.Hit b = hits[bi][bj];
                        if (a == null || b == null || !BeamTrace.landsUsefully(a) || !BeamTrace.landsUsefully(b)
                                || a.end().distanceTo(b.end()) <= POOL_GAP || traced[0] >= POOL_MAX_RAYS) {
                            continue;
                        }
                        int mi = (ai + bi) / 2, mj = (aj + bj) / 2;
                        cast.apply(mi, mj);
                    }
                }
            }
        }
        List<BeamTrace.Landing> landings = new ArrayList<>();
        for (int i = 0; i <= size; i++) {
            for (int j = 0; j <= size; j++) {
                BeamTrace.Hit hit = hits[i][j];
                if (hit != null && BeamTrace.landsUsefully(hit)) {
                    landings.add(new BeamTrace.Landing(hit, hit.end().subtract(origin).normalize(), shape.onAxis(hit.distance())));
                }
            }
        }
        return landings;
    }

    /** Gives up the dynamic light and its handoff for new ones on the path {@link DynamicLights} picks now. */
    private void switchSpotPath() {
        clearPool();
        if (ClientSafety.works(ClientSafety.DYNAMIC_LIGHT)) {
            try {
                spot.remove();
                if (handoff != null) {
                    handoff.remove();
                }
            } catch (RuntimeException e) {
                ClientSafety.failed(ClientSafety.DYNAMIC_LIGHT, e);
            }
        }
        handoff = null;
        handoffTicks = 0;
        spot = DynamicLights.createSpot();
        lastSpot = null;
        tickSpot = null;
    }

    private void clearPool() {
        poolOrigin = null;
        poolDirection = null;
        if (pool != null && poolLevel != null) {
            pool.clear(poolLevel);
        }
        pool = null;
        poolLevel = null;
    }

    /** True while this tick's handoffs last; counts this one. */
    private static boolean takeHandoff(Level level) {
        long now = level.getGameTime();
        if (now != handoffTick) {
            handoffTick = now;
            handoffsThisTick = 0;
        }
        return handoffsThisTick++ < HANDOFFS_PER_TICK;
    }

    /** The handoff light at {@code to}, or off; made when first needed, only in the real world. */
    private void setHandoff(@Nullable BeamSpot to) {
        if (!ClientSafety.works(ClientSafety.DYNAMIC_LIGHT) || spot == null || spot == DynamicSpot.NONE) {
            return;
        }
        try {
            if (handoff == null) {
                if (to == null) {
                    return;
                }
                handoff = DynamicLights.createSpot();
            }
            handoff.set(to);
        } catch (RuntimeException e) {
            ClientSafety.failed(ClientSafety.DYNAMIC_LIGHT, e);
        }
    }

    private void setSpot(@Nullable BeamSpot to) {
        if (ClientSafety.works(ClientSafety.DYNAMIC_LIGHT)) {
            try {
                // A client light block only for a moving light: a fixed one has the server's light blocks
                // A carried lamp with a client light block lights through its pool instead
                spot.set(spot instanceof ClientLightSpot && (!moving || poolMode()) ? null : to);
            } catch (RuntimeException e) {
                ClientSafety.failed(ClientSafety.DYNAMIC_LIGHT, e);
            }
        }
    }

    /**
     * What is painted on the faces the beam lights, its colour and its spot. Found again when the light changed, its
     * spot moved enough to be republished or a block in its way changed; moving lights take turns at this. A moving
     * light far off fades out.
     */
    private void updateLayers(Level level, BeamPose at, @Nullable BeamTrace.Landing lit, List<Vec3> ends, int brightness,
            int tintRgb, boolean moved) {
        double camera = at.moving() ? Math.sqrt(cameraDistanceSqr(at)) : 0;
        if (ends.isEmpty() && vehicleEnds.isEmpty() || !ClientBeams.isRealWorld(level) || !LightworksClientConfig.colouredLight()
                || camera >= LAYER_DISTANCE) {
            clearLayers();
            return;
        }
        layersStale |= moved;
        if (changesSeen != BlockChanges.count()) {
            layersStale |= BlockChanges.any(changesSeen, pos -> reaches(at, lit, brightness, pos, CHANGE_MARGIN),
                    section -> reaches(at, lit, brightness, section, CHANGE_MARGIN + BlockChanges.SECTION_REACH));
            changesSeen = BlockChanges.count();
        }
        if (!layersStale && tintRgb == layersRgb && brightness == layersBrightness && layersShown) {
            return;
        }
        long tick = level.getGameTime();
        boolean sample = false;
        if (at.moving() && own) {
            // The player's own lamp takes no turns: it is what they look at, and beside busy moving lights its colour
            // came on late or not at all (owner, Nov 24; headlamp-busy)
            if (tick < retryAt) {
                return;
            }
        } else if (at.moving()) {
            // Found again between ticks: outside the turns lights take, which are counted once a tick
            boolean turn = refinding || layersTurn(tick);
            if (layersOff) {
                clearLayers();
                // One light a second still times the work, or the lights would never find out they fit again
                sample = tick % LAYERS_SAMPLE_TICKS == 0 && !layersSampled;
                if (!sample) {
                    return;
                }
                layersSampled = true;
            } else if (!turn || tick < retryAt) {
                return;
            }
        }
        long start = System.nanoTime();
        ProjectedTint.newBeam();
        float strength = brightness / 15f
                * (float) Math.min(1, (LAYER_DISTANCE - camera) / (LAYER_DISTANCE - LAYER_FADE_DISTANCE));
        // The white light the beam leaves round its spot (light block or dynamic light)
        double glowRadius = lit == null ? 0 : shape.spillOf(lit.light()) * brightness / 15.0 * GLOW_PER_LEVEL;
        Vec3 glowCentre = lit == null ? at.origin() : lit.hit().end().subtract(lit.direction().scale(0.5));
        // A moving light's faces are lit again every frame where its beam is drawn; looked for as far beyond its edge as
        // its spot moved since they were last found, half again, for the frames until they are found again
        Vec3 end = ends.isEmpty() ? null : ends.get(0);
        double margin = at.moving() && end != null && layersEnd != null
                ? Math.min(LIVE_MARGIN_MAX, LIVE_MARGIN_MIN + 1.5 * end.distanceTo(layersEnd)) : LIVE_MARGIN_MIN;
        layersEnd = at.moving() ? end : null;
        layersMargin = margin;
        if (tintRgb < 0 || ends.isEmpty()) {
            if (tint != null) {
                tint.clear();
            }
        } else {
            if (tint == null) {
                tint = new ProjectedTint();
            }
            tint.live(at.moving() ? shape : null, lensHalf, margin);
            // That light is tinted too
            tint.beam(level, at.origin(), at.direction(), at.sideHint(), shape, lensHalf, ends, glowCentre, glowRadius, tintRgb, strength,
                    at.moving());
        }
        if (spotLayer == null) {
            spotLayer = new ProjectedTint();
        }
        if (ends.isEmpty()) {
            spotLayer.clear();
        } else {
            spotLayer.live(at.moving() ? shape : null, lensHalf, margin);
            // A lens that keeps light from spilling round the spot dims what the spot brightens: it makes up for that
            float spotStrength = lit == null ? strength : strength * ProjectedTint.spillMakeUp(level,
                    lit.light() * brightness / 15.0, shape.spillOf(lit.light()) * brightness / 15.0, strength);
            spotLayer.spot(level, at.origin(), at.direction(), at.sideHint(), shape, lensHalf, ends, tintRgb < 0 ? WHITE_SPOT : tintRgb,
                    spotStrength, at.moving(), at.moving() && !DynamicLights.present(), glowCentre, glowRadius);
        }
        paintVehicle(level, at, tintRgb, strength, brightness / 15f, glowCentre, glowRadius);
        if (at.moving()) {
            int painted = spotLayer.faces() + (vehicleSpot == null ? 0 : vehicleSpot.faces());
            if (painted > 0) {
                layersAverageNanos += (System.nanoTime() - start - layersAverageNanos) * (sample ? 0.5 : 0.1);
            } else {
                // Too big for the limit, as a beam over open ground usually stays for a while
                retryAt = tick + TOO_BIG_RETRY_TICKS;
            }
        }
        if (sample) {
            clearLayers();
            return;
        }
        layersStale = false;
        layersShown = true;
        layersRgb = tintRgb;
        layersBrightness = brightness;
    }

    /**
     * The light, colour and spot on the Sable vehicle the beam lands on. A vehicle's blocks live in its plot, far from where it is
     * drawn, so its faces are found there, with the beam brought into its coordinates, and drawn where the vehicle is
     * each frame. The rays that stopped on the world paint the world as before.
     */
    private void paintVehicle(Level level, BeamPose at, int tintRgb, float strength, float brightness, Vec3 glowCentre,
            double glowRadius) {
        BlockPos block = vehicleEnds.isEmpty() ? null : BlockPos.containing(vehicleEnds.get(0));
        Vec3 origin = block == null ? null : SableHost.intoVehicle(level, block, at.origin());
        Vec3 direction = block == null ? null : SableHost.intoVehicleDirection(level, block, at.direction());
        if (origin == null || direction == null) {
            clearVehicleLayers();
            return;
        }
        Vec3 glow = SableHost.intoVehicle(level, block, glowCentre);
        // Its blocks are smaller or larger than the world's when another mod resized it: the same beam in its own blocks
        double unit = 1 / SableHost.scale(level, block);
        ConeFalloff shape = this.shape;
        if (unit != 1) {
            if (vehicleShape == null || vehicleShapeOf != shape || vehicleUnit != unit) {
                vehicleShape = shape.stretched(unit);
                vehicleShapeOf = shape;
                vehicleUnit = unit;
            }
            shape = vehicleShape;
        }
        double lensHalf = this.lensHalf * unit;
        ProjectedTint.newBeam();
        if (tintRgb < 0) {
            if (vehicleTint != null) {
                vehicleTint.clear();
            }
        } else {
            if (vehicleTint == null) {
                vehicleTint = new ProjectedTint();
            }
            vehicleTint.onVehicle(block, unit);
            vehicleTint.beam(level, origin, direction, null, shape, lensHalf, vehicleEnds, glow, glowRadius, tintRgb, strength,
                    at.moving());
            vehicleTint.skyAt(level, vehicleSky);
        }
        if (vehicleSpot == null) {
            vehicleSpot = new ProjectedTint();
        }
        vehicleSpot.onVehicle(block, unit);
        vehicleSpot.spot(level, origin, direction, null, shape, lensHalf, vehicleEnds, tintRgb < 0 ? WHITE_SPOT : tintRgb, strength,
                at.moving(), false, glow, glowRadius);
        vehicleSpot.skyAt(level, vehicleSky);
        if (ProjectedTint.vehicleLight && brightness > 0 && glow != null) {
            if (vehicleLight == null) {
                vehicleLight = new ProjectedTint();
            }
            vehicleLight.onVehicle(block, unit);
            vehicleLight.light(level, origin, direction, shape, lensHalf, vehicleEnds, vehicleSpot, glow,
                    glowRadius / GLOW_PER_LEVEL, brightness, strength / brightness, at.moving());
            vehicleLight.skyAt(level, vehicleSky);
        } else if (vehicleLight != null) {
            vehicleLight.clear();
        }
    }

    /** {@link #shape} in the blocks of the resized vehicle it lands on, for which shape and at how many blocks a world block. */
    @Nullable
    private ConeFalloff vehicleShape;
    @Nullable
    private ConeFalloff vehicleShapeOf;
    private double vehicleUnit;

    private void clearVehicleLayers() {
        if (vehicleTint != null) {
            vehicleTint.clear();
        }
        if (vehicleSpot != null) {
            vehicleSpot.clear();
        }
        if (vehicleLight != null) {
            vehicleLight.clear();
        }
    }

    /** True if a block here could change what the layers paint: inside the beam's square or the glow round its spot. */
    private boolean reaches(BeamPose at, @Nullable BeamTrace.Landing lit, int brightness, long pos, double margin) {
        Vec3 centre = Vec3.atCenterOf(BlockPos.of(pos));
        if (lit != null) {
            double glow = shape.spillOf(lit.light()) * brightness / 15.0 * GLOW_PER_LEVEL + margin;
            if (lit.hit().end().distanceToSqr(centre) < glow * glow) {
                return true;
            }
        }
        Vec3 fromLens = centre.subtract(at.origin());
        double along = fromLens.dot(at.direction());
        if (along < -margin || along > BeamTrace.range(shape) + margin) {
            return false;
        }
        double across = fromLens.subtract(at.direction().scale(along)).length();
        // The square's corners are further out than its sides
        return across < Math.tan(BeamTrace.visibleHalfAngle(shape)) * Math.max(0, along) * Math.sqrt(2) + lensHalf + margin;
    }

    /**
     * Lights every moving light's colour and spot again for where its beam is drawn this frame, in turn until
     * the budget runs out: found 20 times a second, they stood still between ticks while the beam turned on.
     */
    static void relightMoving(float partialTick) {
        int budget = RELIGHT_FACES_PER_FRAME;
        for (BeamSource source : ClientBeams.snapshot()) {
            ClientBeam beam = source.beam();
            if (!beam.moving || beam.preview || !beam.layersShown || budget <= 0) {
                continue;
            }
            BeamPose pose = source.renderBeam(partialTick);
            if (beam.spotLayer != null) {
                budget -= beam.spotLayer.relight(pose.origin(), pose.direction(), pose.sideHint(), true);
            }
            if (beam.tint != null) {
                budget -= beam.tint.relight(pose.origin(), pose.direction(), pose.sideHint(), true);
            }
        }
    }

    /** True when this moving light may find its faces this tick. */
    private boolean layersTurn(long tick) {
        if (tick != layersTick) {
            layersTick = tick;
            // Beside the first, which always fits: a lone light follows its beam every tick, however big its beam
            layersInterval = (int) Math.max(1, Math.ceil((layersWanted - 1) * layersAverageNanos / LAYERS_BUDGET_NANOS));
            layersWanted = 0;
            layersSampled = false;
            // Back on only well under the limit, so a scene near it does not flicker
            layersOff = layersInterval > MAX_LAYERS_INTERVAL || (layersOff && layersInterval > MAX_LAYERS_INTERVAL / 2);
        }
        layersWanted++;
        return (tick + System.identityHashCode(this)) % Math.min(layersInterval, MAX_LAYERS_INTERVAL) == 0;
    }

    private void clearLayers() {
        if (tint != null) {
            tint.clear();
        }
        if (spotLayer != null) {
            spotLayer.clear();
        }
        clearVehicleLayers();
        layersShown = false;
    }

    private static double cameraDistanceSqr(BeamPose at) {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(at.origin());
    }

    private static boolean farFromCamera(BeamPose at) {
        return cameraDistanceSqr(at) > CORNER_TRACE_DISTANCE * CORNER_TRACE_DISTANCE;
    }


    /**
     * Traces the corner and edge-middle rays of the square beam; returns where every ray that hit a block
     * ended (the centre's hit included), for the coloured spot.
     */
    private List<Vec3> traceCorners(Level level, BeamPose at, BeamTrace.Hit centre, double range) {
        List<Vec3> ends = new ArrayList<>(CORNERS);
        vehicleEnds.clear();
        vehicleSky = null;
        edgeLandings.clear();
        if (centre.hitBlock()) {
            addEnd(ends, centre);
        }
        Vec3 a = at.direction();
        boolean far = at.moving() && farFromCamera(at);
        // A centre ray that lands nowhere gives corners no length to keep, and the light goes where they land
        if (at.moving() && !far && centre.hitBlock() && --ticksToCorners > 0) {
            for (int k = 0; k < BeamFrame.RIM; k++) {
                rimLengths[k] = (float) Math.min(range, rimRatios[k] * centre.distance());
            }
            carryCorners(at, ends);
            return ends;
        }
        // Lights on one vehicle start their turns on different ticks
        ticksToCorners = MOVING_CORNER_INTERVAL + (ticksToCorners < 0 ? (System.identityHashCode(this) & 7) : 0);
        double[] u = BeamFrame.side(a.x, a.y, a.z, at.sideHint());
        double[] v = BeamFrame.up(a.x, a.y, a.z, u);
        double spread = Math.tan(BeamTrace.visibleHalfAngle(shape));
        landing = null;
        float[] cornerLengths = new float[CORNERS];
        boolean[] cornerHits = new boolean[CORNERS];
        for (int i = 0; i < CORNERS; i++) {
            if (i == CENTRE || far) {
                cornerRatios[i] = 1;
                cornerLengths[i] = (float) centre.distance();
                cornerHits[i] = centre.hitBlock();
                cornerLanded[i] = false;
                continue;
            }
            Vec3[] ray = BeamTrace.cornerRay(i, at.origin(), a, u, v, spread, lensHalf);
            BeamTrace.Hit hit = BeamTrace.trace(level, ray[0], ray[1], range);
            cornerRatios[i] = (float) (hit.distance() / Math.max(0.01, centre.distance()));
            cornerLengths[i] = (float) hit.distance();
            cornerHits[i] = hit.hitBlock();
            cornerDistances[i] = hit.distance();
            cornerNormals[i] = hit.normal();
            // Landings on a Sable vehicle ride with it, not with the beam: not carried
            cornerLanded[i] = BeamTrace.landsUsefully(hit) && hit.onVehicle() == null;
            if (cornerLanded[i]) {
                edgeLandings.add(new BeamTrace.Landing(hit, ray[1], BeamTrace.edgeLight(shape, hit.distance())));
            }
            if (hit.hitBlock()) {
                addEnd(ends, hit);
                if (BeamTrace.landsUsefully(hit) && (landing == null || hit.distance() < landing.hit().distance())) {
                    landing = new BeamTrace.Landing(hit, ray[1], BeamTrace.edgeLight(shape, hit.distance()));
                }
            }
        }
        if (!centre.hitBlock() && !far) {
            // Through a gap: the full-strength inner rays come before the weaker edge
            BeamTrace.Landing inner = BeamTrace.halfLanding(level, at.origin(), a, at.sideHint(), shape, lensHalf, range);
            if (inner != null) {
                landing = inner;
            }
        }
        traceRim(level, at, centre, range, u, v, spread, cornerLengths, cornerHits);
        return ends;
    }

    /**
     * Between corner traces: each corner and edge ray that landed at the last trace is taken the same distance along the
     * same ray of the beam as it is this tick, its end added to where the painted square is looked for and its landing
     * to the light's weighted middle. On ground the beam moves over slowly this is close to a trace; the next trace, at
     * most {@value #MOVING_CORNER_INTERVAL} ticks on, puts it right.
     */
    private void carryCorners(BeamPose at, List<Vec3> ends) {
        Vec3 a = at.direction();
        double[] u = BeamFrame.side(a.x, a.y, a.z, at.sideHint());
        double[] v = BeamFrame.up(a.x, a.y, a.z, u);
        double spread = Math.tan(BeamTrace.visibleHalfAngle(shape));
        for (int i = 0; i < CORNERS; i++) {
            if (i == CENTRE || !cornerLanded[i]) {
                continue;
            }
            Vec3[] ray = BeamTrace.cornerRay(i, at.origin(), a, u, v, spread, lensHalf);
            Vec3 end = ray[0].add(ray[1].scale(cornerDistances[i]));
            ends.add(end);
            BeamTrace.Hit carried = new BeamTrace.Hit(end, BlockPos.containing(end.add(ray[1].scale(0.01))),
                    cornerDistances[i], cornerNormals[i]);
            edgeLandings.add(new BeamTrace.Landing(carried, ray[1], BeamTrace.edgeLight(shape, cornerDistances[i])));
        }
    }

    /**
     * The visible beam's outline. A fixed light traces every rim ray: it does so only when it changes or every few
     * ticks. A moving light takes them between its corner and edge rays instead: traced each time its corners are, 50
     * turning level beams ran their client work from 5 to 12 ms a tick (in testing).
     */
    private void traceRim(Level level, BeamPose at, BeamTrace.Hit centre, double range, double[] u, double[] v,
            double spread, float[] cornerLengths, boolean[] cornerHits) {
        for (int k = 0; k < BeamFrame.RIM; k++) {
            double ru = BeamFrame.rimU(k);
            double rv = BeamFrame.rimV(k);
            if (at.moving()) {
                // Along the side the ray sits on, between the corner or edge rays either side of it
                boolean alongU = Math.abs(rv) == 1;
                double t = alongU ? ru : rv;
                int from = t <= 0 ? -1 : 0;
                double share = t - from;
                int a = alongU ? BeamFrame.corner(from, (int) rv) : BeamFrame.corner((int) ru, from);
                int b = alongU ? BeamFrame.corner(from + 1, (int) rv) : BeamFrame.corner((int) ru, from + 1);
                rimLengths[k] = (float) (cornerLengths[a] + (cornerLengths[b] - cornerLengths[a]) * share);
                rimHits[k] = share < 0.5 ? cornerHits[a] : cornerHits[b];
            } else {
                Vec3[] ray = BeamTrace.ray(ru, rv, at.origin(), at.direction(), u, v, spread, lensHalf);
                BeamTrace.Hit rim = BeamTrace.trace(level, ray[0], ray[1], range);
                rimLengths[k] = (float) rim.distance();
                rimHits[k] = rim.hitBlock();
            }
            rimRatios[k] = (float) (rimLengths[k] / Math.max(0.01, centre.distance()));
        }
    }

    /** A ray's end goes to the world's layers, or the vehicle's when it stopped on one. */
    private void addEnd(List<Vec3> ends, BeamTrace.Hit hit) {
        if (hit.onVehicle() == null) {
            ends.add(hit.end());
            return;
        }
        vehicleEnds.add(hit.onVehicle());
        if (vehicleSky == null) {
            vehicleSky = hit.end();
        }
    }

    private static boolean worthPublishing(@Nullable BeamSpot current, @Nullable BeamSpot next) {
        if (current == null || next == null) {
            return current != next;
        }
        return next.differsFrom(current, MIN_SPOT_MOVE, MIN_PEAK_CHANGE, MIN_DIRECTION_DOT);
    }

    /** Light switched off (disabled by Contraption Controls, say): no spot and no beam until the next update. */
    public void off() {
        clearPool();
        lastSpot = null;
        tickSpot = null;
        length = 0;
        brightness = 0;
        if (spot != null) {
            setSpot(null);
        }
        handoffTicks = 0;
        setHandoff(null);
        clearLayers();
    }

    /** Removes the dynamic light for good. */
    public void release() {
        clearPool();
        if (spot != null) {
            spot.remove();
            spot = null;
        }
        if (handoff != null) {
            handoff.remove();
            handoff = null;
        }
        handoffTicks = 0;
        clearLayers();
        tint = null;
        spotLayer = null;
        vehicleTint = null;
        vehicleSpot = null;
        vehicleLight = null;
        lastSpot = null;
        tickSpot = null;
        length = 0;
        brightness = 0;
    }

    /** The spot as last handed to the dynamic light: within {@link #MIN_SPOT_MOVE} of the traced one. */
    public @Nullable BeamSpot lastSpot() {
        return lastSpot;
    }

    /** How far the beam reached at the last update: to the hit, or its full range. 0 when off. */
    public double length() {
        return length;
    }

    /** How far rim ray {@code k} ({@link BeamFrame#rimU}) reached at the last update, for the visible beam's sides. */
    public float rimLength(int k) {
        return length <= 0 ? 0 : rimLengths[k];
    }

    /** True when rim ray {@code k} stopped on a block at the last update, so the visible beam may run into it. */
    public boolean rimHit(int k) {
        return rimHits[k];
    }

    /** A dyed light's colour at the last update, 0xRRGGBB; -1 for an undyed light. */
    /** Marks this the local player's own carried lamp ({@link #own}). */
    public void setOwn(boolean own) {
        this.own = own;
    }

    /** True for the local player's own carried lamp. */
    public boolean own() {
        return own;
    }

    public int tintRgb() {
        return tintRgb;
    }

    /** Brightness at the last update, 0 to 15; 0 when off. */
    public int brightness() {
        return brightness;
    }

    /** Sky light at the lens at the last update, 0 (cave, Ponder) to 1 (open sky). */
    public float skyExposure() {
        return skyExposure;
    }
}
