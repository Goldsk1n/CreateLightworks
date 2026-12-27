package com.goldskinmc.lightworks.light;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.beam.BeamFrame;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.beam.LightColour;
import com.goldskinmc.lightworks.beam.LightMix;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.host.SableHost;
import com.goldskinmc.lightworks.render.MainTarget;
import com.goldskinmc.lightworks.compat.CopycatsPlus;
import com.simibubi.create.content.decoration.copycat.CopycatPanelBlock;
import com.simibubi.create.content.decoration.copycat.CopycatStepBlock;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BasePressurePlateBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DirtPathBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Coloured light painted onto the world. Minecraft's block light and LambDynamicLights are colourless, so
 * a dyed beam, or a signal lamp, tints the block faces it lights. Every frame the colours of all the lights
 * reaching a face are added up ({@link LightMix}) and the one result is multiplied over what is already
 * drawn, after the world (like the visible beam, it needs no client mod and works with Sodium). Under a shader
 * pack it is drawn on the pack's finished picture by {@link LateBeams}, and left out with that off (client config
 * {@code colouredLight}).
 * <p>
 * Block light cannot draw a beam's square either, so every beam, dyed or not, also has a {@linkplain #spot spot}:
 * the same faces brightened in proportion to what they show, after the colours.
 * <p>
 * The lit faces are found in world space when the light changes (a moving light: when its spot has
 * moved), only on faces that see the light, so a tint never shows through a wall. They are the faces blocks are drawn
 * with ({@link ModelFaces}), and the paint's own shader ({@code shaders/core/paint}) leaves out what their textures leave
 * out: a flower is lit on its petals, glass on its frame. Client thread only.
 */
@EventBusSubscriber(modid = Lightworks.MOD_ID, value = Dist.CLIENT)
public final class ProjectedTint {
    private static final Set<ProjectedTint> ACTIVE = new LinkedHashSet<>();
    /** Squares per face side: the falloff is sampled at their corners, so the tint fades smoothly. */
    private static final int GRID = 4;
    private static final int CORNERS_PER_FACE = (GRID + 1) * (GRID + 1);
    private static final int FLOATS_PER_FACE = CORNERS_PER_FACE * 4;
    /** Furthest a point of a face lies from its middle, in blocks: half a slope's slanted face's diagonal. */
    private static final double FACE_RADIUS = 0.8661;
    /** Largest tinted patch, in blocks from its centre; wider cones are cut off here. */
    private static final double MAX_RADIUS = 6;
    private static final int MAX_FACES = 400;
    /** A moving beam finds its faces all the time; this covers a Floodlight on flat ground at its full range. */
    private static final int MAX_FACES_MOVING = 1000;
    /** A fixed light finds its faces only when it changes, so it may tint more. */
    private static final int MAX_FACES_FIXED = 1600;
    /** A beam nearing its limit fades over this last share of it, so it never vanishes at once. */
    private static final float LIMIT_FADE_SHARE = 0.2f;
    private static final int NOT_SHARED = -1;
    private static final List<PaintFace> FULL_BLOCK_FACES = java.util.Arrays.stream(Direction.values())
            .map(side -> PaintFace.ofBox(new AABB(0, 0, 0, 1, 1, 1), side)).toList();
    /** Faces painted per block and side: a stair has up to three boxes, a plant up to four crossed faces. */
    private static final int MAX_PARTS = 16;
    /** What a beam's light keeps on a face it only grazes. */
    private static final double SLANT_FLOOR = 0.55;
    /**
     * How far the colour can go: at 1 a lit white block takes the light's colour exactly. This layer also takes
     * away light the beam did not bring, so at much more than this a beam darkens the ground it lights.
     */
    private static final float STRENGTH = 0.5f;
    /** As the visible beam's: at 80% a dye seemed to do nothing in the sun, at 60% it was faint (in daylight tests). */
    private static final float DAY_FADE = 0.5f;
    /** The glow round a beam's spot is softer than the spot itself. */
    private static final float GLOW_WEIGHT = 0.6f;
    private static final long EXPIRY_TICKS = 5;
    /** How much a spot brightens what it falls on, at full strength: 1 doubles it. */
    private static final float SPOT_STRENGTH = 0.45f;
    /**
     * Share of that on walls. Minecraft shades a block's faces by the way they face, north and south 0.8, east and west
     * 0.6, as if lit by the sun. A lamp is not, and brightening keeps the difference: these bring both to the same light, measured on andesite by wall-sides.
     */
    private static final float NORTH_SOUTH_SPOT = 0.25f / SPOT_STRENGTH;
    private static final float EAST_WEST_SPOT = 0.58f / SPOT_STRENGTH;
    /**
     * How much of a beam goes straight onto what it falls on. Brightening alone leaves what is dark dark: green grass
     * has little red to brighten, and a block no ray landed on, with no block light, has nothing to brighten at all.
     */
    private static final float DIRECT_STRENGTH = 0.12f;
    /**
     * Lights whose spot stands in for a dynamic light when no mod gives them one: on dark ground one go shows little, and
     * going over it again adds up the way light would, keeping the texture. Its glow adds many faces a light, redrawn
     * every frame, so a vehicle's few lights get this, and a scene of fifty keeps its frame rate with plain spots.
     */
    private static final int MAX_STAND_INS = 8;

    /*
     * The layers lie on the faces themselves and win the depth test by the polygon offset Minecraft gives its block
     * cracks, which grows with how steeply a face's depth changes across the screen. Lifting them off the face along its
     * normal did next to nothing for a face seen at a slant: along a hillside a spot went out for whole frames while the
     * camera moved (in testing), and the lifted faces of a block's edge overlapped, brightened twice in a
     * thin line. Drawing them nearer the camera instead put a strip of a face that goes behind a nearer block over that
     * block's edge, a bright line too; at a share small enough to hide that, the spot went out again.
     */
    private static final RenderType TINT = layer("lightworks_tint", GlStateManager.SourceFactor.DST_COLOR,
            GlStateManager.DestFactor.ZERO, false);
    /** The same for the mix kept on the graphics card while only still lights are in it ({@link #mixBuffer}). */
    private static final RenderType TINT_STILL = layer("lightworks_tint_still", GlStateManager.SourceFactor.DST_COLOR,
            GlStateManager.DestFactor.ZERO, true);

    /** Adds to what is drawn in proportion to it, like light falling on a surface. */
    private static final RenderType SPOT = layer("lightworks_spot", GlStateManager.SourceFactor.DST_COLOR,
            GlStateManager.DestFactor.ONE, false);
    /** Adds to what is drawn, whatever it is. */
    private static final RenderType DIRECT = layer("lightworks_direct", GlStateManager.SourceFactor.ONE,
            GlStateManager.DestFactor.ONE, false);
    /**
     * The same for a still light's faces, drawn from a buffer kept on the graphics card ({@link #stillSpot}): the card
     * leaves out the faces turned away from the camera, which a moving light's are left out of while they are written.
     */
    private static final RenderType SPOT_STILL = layer("lightworks_spot_still", GlStateManager.SourceFactor.DST_COLOR,
            GlStateManager.DestFactor.ONE, true);
    private static final RenderType DIRECT_STILL = layer("lightworks_direct_still", GlStateManager.SourceFactor.ONE,
            GlStateManager.DestFactor.ONE, true);
    /**
     * Adds light to what is dark and little to what is bright already, so a vehicle lit by its own lamps, or by a mod that
     * gives vehicles dynamic light, is not lit twice over ({@link #light}).
     */
    private static final RenderType LIGHT = layer("lightworks_vehicle_light", GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
            GlStateManager.DestFactor.ONE, false);
    private static final RenderType LIGHT_STILL = layer("lightworks_vehicle_light_still",
            GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE, true);
    /** How far before its landing the light a beam spills on a vehicle is seen from, in blocks. */
    private static final double SPILL_SEEN_FROM = 2.5;
    /** How far a moving beam's spilled light reaches on a vehicle at most, in blocks: its faces are found every few ticks. */
    private static final double MAX_SPILL_MOVING = 9;
    /** On a shrunken vehicle the light round the spot covers more of its small blocks, up to this many of them out. */
    private static final double MAX_VEHICLE_RADIUS = 24;
    /** Rays to a face start at most this far from it: farther, in a shrunken vehicle's blocks, lie other vehicles' plots. */
    private static final double MAX_SIGHT = 64;
    /** Off ({@code -Dlightworks.noVehicleLight=true}), vehicles get only colour and spot, as before Dec 26, for comparisons. */
    public static volatile boolean vehicleLight = !Boolean.getBoolean("lightworks.noVehicleLight");
    /** The largest share of a spot's light a face takes by the way it faces ({@link #wallShare}): kept colours stay under 1. */
    private static final float MOST_WALL_SHARE = Math.max(1, Math.max(NORTH_SOUTH_SPOT, EAST_WEST_SPOT));
    /** Still tints holding buffers on the graphics card, released once they no longer draw. */
    private static final Set<ProjectedTint> STILL = new HashSet<>();

    /**
     * The layers' shader ({@code shaders/core/paint}): the colour as given, left out where the block's texture is clear.
     * Until it loads, or if it fails to, vanilla's textured one, which multiplies by the texture instead.
     */
    @Nullable
    private static ShaderInstance paintShader;
    /**
     * Blocks painted as their models draw them ({@link ModelFaces}); off ({@code -Dlightworks.paintBoxesOnly=true}), by
     * their outline boxes for a list of blocks, as before Dec 6, for comparisons.
     */
    public static volatile boolean modelFaces = !Boolean.getBoolean("lightworks.paintBoxesOnly");

    static void registerShaders(net.neoforged.neoforge.client.event.RegisterShadersEvent event) throws java.io.IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Lightworks.MOD_ID, "paint"),
                DefaultVertexFormat.POSITION_TEX_COLOR), shader -> paintShader = shader);
    }

    /** A layer on the faces, blended as {@code source} and {@code destination} say; {@code cull} for kept buffers. */
    private static RenderType layer(String name, GlStateManager.SourceFactor source, GlStateManager.DestFactor destination,
            boolean cull) {
        return RenderType.create(name, DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 4096, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(
                                () -> paintShader != null ? paintShader : net.minecraft.client.renderer.GameRenderer.getPositionTexColorShader()))
                        // Without mipmaps, as plants are drawn: blurred, the cut-out spread past their edges
                        .setTextureState(new RenderStateShard.TextureStateShard(
                                net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS, false, false))
                        .setTransparencyState(new RenderStateShard.TransparencyStateShard(name + "_blend", () -> {
                            RenderSystem.enableBlend();
                            RenderSystem.blendFunc(source, destination);
                        }, () -> {
                            RenderSystem.disableBlend();
                            RenderSystem.defaultBlendFunc();
                        }))
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(cull ? RenderStateShard.CULL : RenderStateShard.NO_CULL)
                        .setLayeringState(RenderStateShard.POLYGON_OFFSET_LAYERING)
                        .setOutputState(MainTarget.OUTPUT)
                        .createCompositeState(false));
    }

    /**
     * Whether a beam's lens sees a block, per side, while one beam finds its faces: the colour and the spot ask about
     * the same faces, and a ray to each is most of the work. A moving beam asks once per cell of two blocks, and per
     * face in cells along a shadow's edge.
     */
    private static final Long2BooleanOpenHashMap[] SEEN_BY_BEAM = new Long2BooleanOpenHashMap[Direction.values().length];
    /** The same per face, for faces in cells along a shadow's edge, asked of each face on its own. */
    private static final Long2BooleanOpenHashMap[] SEEN_FACE = new Long2BooleanOpenHashMap[Direction.values().length];
    /** The same for blocks of thin faces lit both ways ({@link #seesThin}), per block. */
    private static final Long2BooleanOpenHashMap SEEN_THIN = new Long2BooleanOpenHashMap();

    /** Which faces are in the mix, per part and side: block position to place in the two arrays below. */
    private static final Long2IntOpenHashMap[] MIXED_FACES = new Long2IntOpenHashMap[MAX_PARTS * Direction.values().length];
    /** Per mixed face: its corners' x, y, z and sums of red, green, blue and strength. */
    private static float[] mixedPlaces = new float[0];
    private static float[] mixedLight = new float[0];
    /** Per mixed face: its corners' places on the block atlas, as {@link #uvs}. */
    private static float[] mixedUvs = new float[0];
    private static byte[] mixedSides = new byte[0];
    /**
     * The mix as last drawn from still lights in the world only, kept on the graphics card with its corners from
     * {@link #mixOriginX}: built again when one of those lights changes or comes or goes, or its strength moves. While a
     * moving light or one on a vehicle is in the mix, the mix is written every frame as before, so where it crosses a
     * still light's colour the two still add up as light.
     */
    @Nullable
    private static VertexBuffer mixBuffer;
    private static final List<ProjectedTint> MIX_TINTS = new ArrayList<>();
    private static final it.unimi.dsi.fastutil.floats.FloatArrayList MIX_AMOUNTS = new it.unimi.dsi.fastutil.floats.FloatArrayList();
    private static final it.unimi.dsi.fastutil.longs.LongArrayList MIX_VERSIONS = new it.unimi.dsi.fastutil.longs.LongArrayList();
    private static double mixOriginX;
    private static double mixOriginY;
    private static double mixOriginZ;
    /** How far a light's strength may move before the kept mix is built again: under a step of the colour's 255. */
    private static final float MIX_AMOUNT_STEP = 1 / 512f;

    static {
        for (int side = 0; side < SEEN_BY_BEAM.length; side++) {
            SEEN_BY_BEAM[side] = new Long2BooleanOpenHashMap();
            SEEN_FACE[side] = new Long2BooleanOpenHashMap();
        }
        for (int face = 0; face < MIXED_FACES.length; face++) {
            MIXED_FACES[face] = new Long2IntOpenHashMap();
            MIXED_FACES[face].defaultReturnValue(-1);
        }
    }

    /** Per face: (GRID + 1)^2 corners of x, y, z and light 0 to 1. */
    /**
     * Each face's corners, from {@link #originX}: a float holds a world position to a four-thousandth of a block at
     * 2048, and the faces lie exactly on the blocks, so they are kept small and the camera taken off in double.
     */
    private float[] corners = new float[0];
    /**
     * Each corner's place on the block atlas, u and v, at half its index in {@link #corners}: the paint is left out where
     * the texture is clear. Below 0 for faces painted whole.
     */
    private float[] uvs = new float[0];
    /** A block of the Sable vehicle these faces lie on, in its plot; null for faces in the world. */
    @Nullable
    private BlockPos vehicle;
    /** How many of the vehicle's blocks are as long as a block of the world; 1 but on a vehicle another mod resized. */
    private double unit = 1;
    /** This frame: from the faces' own coordinates to the camera's, and the camera in the faces' own coordinates. */
    private final Matrix4f framePose = new Matrix4f();
    private Vec3 frameCamera = Vec3.ZERO;
    private boolean frameShown;
    private double originX;
    private double originY;
    private double originZ;
    /** Per face: which block it is on, and which part of the block and side, as one number. */
    private long[] facePositions = new long[0];
    private byte[] faceSides = new byte[0];
    /** Per face: the same light at all its corners, so a spot draws it as one quad. */
    private boolean[] faceEven = new boolean[0];
    /** Per face: the way it looks out, x, y, z; a slope's slanted face looks out at a slant to its side. */
    private float[] faceNormals = new float[0];
    /**
     * A moving beam's shape, while its faces are lit again every frame from where the beam is drawn ({@link #relight}):
     * they are found 20 times a second, and a spot lit only then stood still between ticks while the beam turned on, and
     * jumped after it. Null for a fixed light.
     */
    @Nullable
    private ConeFalloff liveShape;
    private double liveLensHalf;
    /** How much wider than the beam a moving beam's faces are looked for: the beam turns on before they are found again. */
    private double liveMargin;
    /** Per face of a moving beam: the share of the beam's light it takes at its slant, 0 where the beam does not see it. */
    private float[] faceShare = new float[0];
    /** Per corner of a moving beam's faces: the light from its other sources (the glow round the spot), kept from the tick. */
    private float[] otherLight = new float[0];
    private int faces;
    private float red;
    private float green;
    private float blue;
    private float strength;
    private float skyExposure;
    /** A {@linkplain #spot spot}: brightens its faces rather than joining the mix of colours. */
    private boolean brightens;
    /** The {@linkplain #light light} itself on a vehicle's blocks, drawn before colours and spots. */
    private boolean lights;
    /** Whether that light's beam moves: its faces are then written every frame rather than kept. */
    private boolean lightMoves;
    /** The blocks a {@linkplain #spot spot} was last found on, for the {@linkplain #light light} of the same beam. */
    @Nullable
    private LongOpenHashSet litBlocks;
    /** The lightmap colours the kept faces were written with ({@link #lightColoursVersion}). */
    private int stillLightColours;
    /** Per face of such a light: what its texture is multiplied by, red, green and blue: its tint and the game's shading. */
    private float[] faceShades = new float[0];
    /** A spot with no dynamic light under it, which has to stand in for one. */
    private boolean standsIn;
    /** The colour's brightest channel, 0 to 1: a dark dye gives a faint spot. */
    private float dyeLevel = 1;
    /**
     * A still light's spot as drawn, its light at full strength in the vertices' colours, kept on the graphics card and
     * built again only when its faces or colour change; how strong it is this frame goes in as the shader's colour. Written
     * afresh every frame, the faces of ten Floodlights took a quarter of a player's frame (spark, Nov 27). Null until drawn,
     * and for a moving light, whose faces are lit again every frame.
     */
    @Nullable
    private VertexBuffer stillSpot;
    @Nullable
    private VertexBuffer stillDirect;
    private boolean stillStale = true;
    /** Counts changes to the faces or colour, so the kept mix knows when to be built again. */
    private long version;
    /** Client game time after which this tint stops drawing unless refreshed; MAX for owned tints. */
    private long expires = Long.MAX_VALUE;

    /**
     * Tints the faces a beam lights: a square spot (matching the visible beam) round every place one of
     * its rays landed, and the softer glow its white light leaves round the spot.
     *
     * @param origin     lens position
     * @param axis       unit vector the beam points along
     * @param lensHalf   half the lens's width, in blocks
     * @param ends       where the beam's centre, corner and edge rays stopped on blocks
     * @param glowCentre where the beam's white light sits, just in front of the spot
     * @param glowRadius how far that light reaches, in blocks (0 for none)
     * @param brightness 0 to 1
     * @param moving     a moving light, which finds its faces all the time and keeps to the smaller limits
     */
    public void beam(Level level, Vec3 origin, Vec3 axis, double @Nullable [] sideHint, ConeFalloff shape,
            double lensHalf, List<Vec3> ends, Vec3 glowCentre, double glowRadius, int rgb, float brightness,
            boolean moving) {
        int maxFaces = moving ? MAX_FACES_MOVING : MAX_FACES_FIXED;
        List<Region> regions = new ArrayList<>(1);
        List<Source> sources = new ArrayList<>(2);
        Source beam = beamSource(origin, axis, sideHint, shape, lensHalf + searchMargin(), moving);
        sources.add(beam);
        if (glowRadius > 0.5) {
            double radius = inUnits(Math.min(MAX_RADIUS, glowRadius));
            regions.add(new Region(glowCentre, radius));
            sources.add(new Source(glowCentre, glowFalloff(glowCentre, radius, GLOW_WEIGHT), NOT_SHARED));
        }
        if (!project(level, litBlocks(level, ends, beam, maxFaces, false), regions, sources, maxFaces)) {
            faces = 0;
        }
        relight(origin, axis, sideHint, false);
        show(level, inFrontOf(ends.get(0), origin), rgb, brightness * limitFade(maxFaces));
    }

    /**
     * A landing point moved a little toward the lamp, into the air. On the face itself it counts as inside the block when
     * the face looks north, west or down, where the sky light reads nothing: such a wall would not fade by day.
     */
    private static Vec3 inFrontOf(Vec3 end, Vec3 lamp) {
        return end.add(lamp.subtract(end).normalize().scale(0.1));
    }

    /** Call before finding one beam's faces: what its lens saw last time no longer holds. */
    static void newBeam() {
        for (Long2BooleanOpenHashMap seen : SEEN_BY_BEAM) {
            seen.clear();
        }
        for (Long2BooleanOpenHashMap seen : SEEN_FACE) {
            seen.clear();
        }
        SEEN_THIN.clear();
    }

    /** Block light round {@code landing}: {@code spill} (0 to 15) there, none from {@code radius} blocks away. */
    private static Falloff spillFalloff(Vec3 landing, double radius, double spill) {
        return (x, y, z) -> {
            double dx = x - landing.x;
            double dy = y - landing.y;
            double dz = z - landing.z;
            return (float) (spill / 15 * Math.max(0, 1 - Math.sqrt(dx * dx + dy * dy + dz * dz) / radius));
        };
    }

    /** 1 well inside the limit, down to 0 at it. */
    private float limitFade(int maxFaces) {
        return Math.min(1, (maxFaces - faces) / (LIMIT_FADE_SHARE * maxFaces));
    }

    /**
     * Brightens the faces a beam lights, in the same square as {@link #beam}: a beam's white light on them is
     * block light, which cannot show the beam's shape. A spot too big for the limit fades out and is left out whole:
     * a cut one would show its jagged edge, and the block light is still there.
     *
     * @param rgb        the light's colour, 0xRRGGBB
     * @param moving     a moving light, which finds its faces all the time and keeps to the smaller limits
     * @param standIn    no dynamic light lights the world under this spot: brighter, and with the glow one would leave
     * @param glowCentre where that light would sit, just in front of the spot
     * @param glowRadius how far it would reach, in blocks
     */
    public void spot(Level level, Vec3 origin, Vec3 axis, double @Nullable [] sideHint, ConeFalloff shape,
            double lensHalf, List<Vec3> ends, int rgb, float brightness, boolean moving, boolean standIn, Vec3 glowCentre,
            double glowRadius) {
        brightens = true;
        standsIn = standIn && (standsIn && ACTIVE.contains(this) || standIns() < MAX_STAND_INS);
        int maxFaces = moving ? MAX_FACES_MOVING : MAX_FACES_FIXED;
        Source beam = beamSource(origin, axis, sideHint, shape, lensHalf + searchMargin(), moving);
        List<Region> regions = new ArrayList<>(1);
        List<Source> sources = new ArrayList<>(2);
        sources.add(beam);
        if (standsIn && glowRadius > 0.5) {
            double radius = Math.min(MAX_RADIUS, glowRadius);
            regions.add(new Region(glowCentre, radius));
            sources.add(new Source(glowCentre, glowFalloff(glowCentre, radius, GLOW_WEIGHT), NOT_SHARED));
        }
        litBlocks = litBlocks(level, ends, beam, maxFaces, false);
        if (!project(level, litBlocks, regions, sources, maxFaces)) {
            faces = 0;
        }
        relight(origin, axis, sideHint, false);
        show(level, inFrontOf(ends.get(0), origin), rgb, brightness * limitFade(maxFaces));
    }

    /**
     * Lights the blocks of a Sable vehicle a beam lands on, as Minecraft's block light lights the world's: no light block
     * reaches a vehicle's blocks, and the colour and spot only change what is already seen, so an unlit vehicle stayed
     * nearly black in the beam, all black with True Darkness (Discord, Dec 22). Each face shows its own texture, by the
     * lightmap's colour for its light: the beam's in its square, and round where it lands the light it spills.
     *
     * @param spot       this beam's {@linkplain #spot spot}, just found: the light is on the same blocks
     * @param landing    where the beam's centre landed, just in front of the face
     * @param spill      the block light the beam leaves there, 0 to 15
     * @param brightness 0 to 1
     * @param fade       how far a distant moving light has faded, 1 for not at all
     */
    void light(Level level, Vec3 origin, Vec3 axis, ConeFalloff shape, double lensHalf, List<Vec3> ends,
            ProjectedTint spot, Vec3 landing, double spill, float brightness, float fade, boolean moving) {
        brightens = true;
        lights = true;
        lightMoves = moving;
        int maxFaces = moving ? MAX_FACES_MOVING : MAX_FACES_FIXED;
        Source square = beamSource(origin, axis, null, shape, lensHalf, moving);
        Source beam = new Source(origin, (x, y, z) -> brightness * square.falloff().at(x, y, z), square.cellBits());
        LongOpenHashSet lit = spot.litBlocks != null ? spot.litBlocks : litBlocks(level, ends, beam, maxFaces, true);
        // Seen from a little nearer the lamp: from the landing itself, whatever stands out from the wall showed it no face
        Vec3 back = origin.subtract(landing);
        Vec3 from = landing.add(back.normalize().scale(Math.min(SPILL_SEEN_FROM * unit, back.length() / 2)));
        double radius = inUnits(Math.min(moving ? MAX_SPILL_MOVING : MAX_RADIUS, spill));
        boolean fits = false;
        // Too much of a big vehicle within reach: the light round the square draws in, and the square itself keeps its light
        for (int tries = 0; tries < 3 && radius > 1 && !fits; tries++, radius *= 0.6) {
            fits = project(level, lit, List.of(new Region(landing, radius)),
                    List.of(beam, new Source(from, spillFalloff(landing, radius, spill), NOT_SHARED)), maxFaces)
                    && limitFade(maxFaces) >= 1;
        }
        if (!fits && !project(level, lit, List.of(), List.of(beam), maxFaces)) {
            faces = 0;
        }
        show(level, inFrontOf(ends.get(0), origin), 0xFFFFFF, fade * limitFade(maxFaces));
    }

    /**
     * Makes the next {@link #beam} or {@link #spot} a moving beam's, lit again every frame ({@link #relight}): its faces
     * are looked for {@code margin} blocks beyond the beam's edge, where it will reach before they are found again. Null
     * for a fixed light.
     */
    void live(@Nullable ConeFalloff shape, double lensHalf, double margin) {
        liveShape = shape;
        liveLensHalf = lensHalf;
        liveMargin = shape == null ? 0 : margin;
    }

    private double searchMargin() {
        return liveShape == null ? 0 : liveMargin;
    }

    /**
     * Lights a moving beam's faces again for the beam at this pose: the beam's light on each corner, at the face's slant,
     * and the glow kept from the tick; {@code thisFrame}, only the faces the camera sees. Gives the number of faces lit, 0
     * for a fixed light.
     */
    int relight(Vec3 origin, Vec3 axis, double @Nullable [] sideHint, boolean thisFrame) {
        ConeFalloff shape = liveShape;
        if (shape == null || faces == 0) {
            return 0;
        }
        double[] u = BeamFrame.side(axis.x, axis.y, axis.z, sideHint);
        double[] v = BeamFrame.up(axis.x, axis.y, axis.z, u);
        double ox = origin.x - originX;
        double oy = origin.y - originY;
        double oz = origin.z - originZ;
        int middle = (GRID / 2 * (GRID + 1) + GRID / 2) * 4;
        int lit = 0;
        for (int f = 0; f < faces; f++) {
            // Nothing draws a face turned away from the camera this frame
            if (thisFrame && !facesCamera(f)) {
                continue;
            }
            lit++;
            float share = faceShare[f];
            int base = f * FLOATS_PER_FACE;
            int other = f * CORNERS_PER_FACE;
            // A face wholly outside the beam (most of those found beyond its edge) keeps only the other light
            if (share > 0 && shape.outsideBeam(corners[base + middle] - ox, corners[base + middle + 1] - oy,
                    corners[base + middle + 2] - oz, axis.x, axis.y, axis.z, u[0], u[1], u[2], v[0], v[1], v[2],
                    liveLensHalf, FACE_RADIUS)) {
                share = 0;
            }
            float brightest = 0;
            float least = Float.MAX_VALUE;
            for (int c = 0; c < CORNERS_PER_FACE; c++) {
                int i = base + c * 4;
                float light = otherLight[other + c];
                if (share > 0) {
                    float beam = (float) (shape.lightInBeam(corners[i] - ox, corners[i + 1] - oy, corners[i + 2] - oz,
                            axis.x, axis.y, axis.z, u[0], u[1], u[2], v[0], v[1], v[2], liveLensHalf) / 15) * share;
                    light = Math.max(light, beam);
                }
                corners[i + 3] = light;
                brightest = Math.max(brightest, light);
                least = Math.min(least, light);
            }
            faceEven[f] = least == brightest;
        }
        return lit;
    }

    /**
     * The blocks with a face in a beam's light: spreads from where its rays landed, across blocks that have one,
     * so it covers the whole lit shape however slanted the surface. Stops soon after {@code maxFaces} blocks.
     */
    private static LongOpenHashSet litBlocks(Level level, List<Vec3> ends, Source beam, int maxFaces,
            boolean textured) {
        LongOpenHashSet lit = new LongOpenHashSet();
        LongOpenHashSet visited = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        for (Vec3 end : ends) {
            enqueueAround(BlockPos.containing(end), visited, queue);
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty() && lit.size() <= maxFaces) {
            pos.set(queue.dequeueLong());
            if (level.isLoaded(pos) && hasLitFace(level, pos, neighbour, beam, textured)) {
                lit.add(pos.asLong());
                enqueueAround(pos, visited, queue);
            }
        }
        return lit;
    }

    private static void enqueueAround(BlockPos centre, LongOpenHashSet visited, LongArrayFIFOQueue queue) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    long next = BlockPos.asLong(centre.getX() + x, centre.getY() + y, centre.getZ() + z);
                    if (visited.add(next)) {
                        queue.enqueue(next);
                    }
                }
            }
        }
    }

    private static boolean hasLitFace(Level level, BlockPos pos, BlockPos.MutableBlockPos neighbour, Source source,
            boolean textured) {
        for (PaintFace face : faces(level, pos, textured)) {
            if (!face.facesLight(source.position(), face.centre(pos)) || coveredByNeighbour(level, pos, face, neighbour)) {
                continue;
            }
            for (int a = 0; a <= GRID; a++) {
                for (int b = 0; b <= GRID; b++) {
                    double[] p = face.point(pos, a, b, GRID);
                    if (source.falloff().at(p[0], p[1], p[2]) > 0.01f) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The faces of a block that can be painted, relative to it: a solid full block's six; for a block drawn from its model,
     * the faces the model draws there ({@link ModelFaces}), but none for leaves and plants while they may sway; for one its
     * renderer draws (chests, beds), its boxes' faces from a list ({@link #boxes}); none for the rest.
     */
    private static List<PaintFace> faces(Level level, BlockPos pos, boolean textured) {
        BlockState state = level.getBlockState(pos);
        // To light a vehicle's blocks a full block's textures are needed too (light)
        if (state.isSolidRender(level, pos) && !(textured && modelFaces
                && state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL)) {
            return FULL_BLOCK_FACES;
        }
        if (modelFaces) {
            if (state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL) {
                return sways(state) && plantsMove() ? List.of() : ModelFaces.of(level, pos, state);
            }
            if (state.getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE) {
                return List.of();
            }
        } else if (CopycatsPlus.slanted(state)) {
            return ModelFaces.of(level, pos, state);
        }
        List<PaintFace> kept = BOX_FACES.get(state);
        if (kept != null) {
            return kept;
        }
        List<AABB> boxes = boxes(level, pos, state);
        List<PaintFace> faces = new ArrayList<>(Math.min(boxes.size(), MAX_PARTS) * 6);
        for (int part = 0; part < Math.min(boxes.size(), MAX_PARTS); part++) {
            for (Direction side : Direction.values()) {
                faces.add(PaintFace.ofBox(boxes.get(part), side));
            }
        }
        faces = List.copyOf(faces);
        BOX_FACES.put(state, faces);
        return faces;
    }

    /** Leaves and plants, which shader packs and Create: Atmospherics sway: the paint cannot follow them. */
    private static boolean sways(BlockState state) {
        Block block = state.getBlock();
        return state.is(net.minecraft.tags.BlockTags.LEAVES) || block instanceof net.minecraft.world.level.block.BushBlock
                || block instanceof net.minecraft.world.level.block.VineBlock
                || block instanceof net.minecraft.world.level.block.SugarCaneBlock;
    }

    /**
     * True while plants may be drawn swaying: under a shader pack (most wave leaves and grass) or with Create:
     * Atmospherics' wind. Painted as they stand still, they showed a coloured rim on one side (Dec 6); they go unpainted,
     * as before.
     */
    private static boolean plantsMove() {
        return com.goldskinmc.lightworks.compat.Shaders.inUse() || ATMOSPHERICS;
    }

    private static final boolean ATMOSPHERICS = net.neoforged.fml.ModList.get() != null
            && net.neoforged.fml.ModList.get().isLoaded("aeronauticswinds");

    /**
     * The faces of each block state painted by its boxes, kept: the blocks painted have shapes that follow their state
     * alone, and a beam asks for a block's faces several times.
     */
    private static final Map<BlockState, List<PaintFace>> BOX_FACES = new IdentityHashMap<>();

    /**
     * The boxes of a block that can be painted, relative to it. Only blocks drawn just as their shape says, or a flower
     * would get a box of colour round it; none for the rest. Since blocks are painted from their models this list serves
     * blocks their renderers draw (chests, beds), and every block with {@link #modelFaces} off.
     */
    private static List<AABB> boxes(Level level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        // Blocks whose outline is what is drawn (owner, Nov 18: a door in a green beam stayed brown). Fences and walls,
        // whose posts and arms the outline follows; pressure plates, buttons, beds and chests (normal, trapped, ender),
        // boxes inside their block; ladders (Create's metal ones too), Create's copycat panels and steps, and Copycats+'s
        // copycats (its slopes go by their model, above). A door's
        // window, a ladder's rungs and a bed's legs get paint over the gaps, which only tints the dark or the wall right
        // behind. Not fence gates (one box over the bars), glass, panes, bars, leaves, plants, or blocks whose outline is
        // a rough box round their model (cauldrons, hoppers, anvils, Create's cogwheels)
        if (block instanceof SlabBlock || block instanceof StairBlock || block instanceof CarpetBlock
                || block instanceof SnowLayerBlock || block instanceof FarmBlock || block instanceof DirtPathBlock
                || block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceBlock
                || block instanceof WallBlock || block instanceof BasePressurePlateBlock || block instanceof ButtonBlock
                || block instanceof BedBlock || block instanceof AbstractChestBlock || block instanceof LadderBlock
                || block instanceof CopycatPanelBlock || block instanceof CopycatStepBlock || CopycatsPlus.paintable(state)) {
            return state.getShape(level, pos).toAabbs();
        }
        return List.of();
    }

    /**
     * A face on the block's edge that the block against it hides, by the game's own test: a full block, and also a dirt
     * path, farmland or slab lying on it. What other blocks hide, the depth test hides. Counting only full blocks, the
     * dirt under a path counted as open; a moving light asks one ray per two-block cell, and the ray to that buried face,
     * stopped by the path, left the path's own faces in the cell unpainted (dark squares on a path, Nov 11).
     */
    private static boolean coveredByNeighbour(Level level, BlockPos pos, PaintFace face, BlockPos.MutableBlockPos neighbour) {
        Direction side = face.cull();
        if (side == null) {
            return false;
        }
        neighbour.setWithOffset(pos, side);
        return level.getBlockState(neighbour).isSolidRender(level, neighbour)
                || !Block.shouldRenderFace(level.getBlockState(pos), level, pos, side, neighbour);
    }

    private static Source beamSource(Vec3 origin, Vec3 axis, double @Nullable [] sideHint, ConeFalloff shape,
            double lensHalf, boolean moving) {
        double[] u = BeamFrame.side(axis.x, axis.y, axis.z, sideHint);
        double[] v = BeamFrame.up(axis.x, axis.y, axis.z, u);
        return new Source(origin, (x, y, z) -> (float) (shape.lightInBeam(x - origin.x, y - origin.y,
                z - origin.z, axis.x, axis.y, axis.z, u[0], u[1], u[2], v[0], v[1], v[2], lensHalf) / 15),
                moving ? 1 : 0);
    }

    /** Tints the faces round a signal lamp, fading to nothing {@code radius} blocks away. */
    public void glow(Level level, Vec3 centre, double radius, int rgb, float brightness) {
        project(level, new LongOpenHashSet(), List.of(new Region(centre, radius)),
                List.of(new Source(centre, glowFalloff(centre, radius, 1), NOT_SHARED)), MAX_FACES);
        show(level, centre, rgb, brightness);
    }

    /** Light round a point, falling off with the square of the distance's fraction of {@code radius}. */
    private static Falloff glowFalloff(Vec3 centre, double radius, float weight) {
        return (x, y, z) -> {
            double d = Math.sqrt((x - centre.x) * (x - centre.x) + (y - centre.y) * (y - centre.y)
                    + (z - centre.z) * (z - centre.z));
            double t = Math.max(0, 1 - d / radius);
            return (float) (weight * t * t);
        };
    }

    /**
     * The faces found next lie on the Sable vehicle holding {@code plotBlock}, found in its own coordinates and drawn
     * where the vehicle is each frame; null for the world.
     *
     * @param unit how many of its blocks are as long as a block of the world: the beam handed over next is measured in them
     */
    public void onVehicle(@Nullable BlockPos plotBlock, double unit) {
        vehicle = plotBlock == null ? null : plotBlock.immutable();
        this.unit = vehicle == null ? 1 : unit;
    }

    /** A radius in blocks of the world, in the blocks the faces are looked for in. */
    private double inUnits(double radius) {
        return unit == 1 ? radius : Math.min(MAX_VEHICLE_RADIUS, radius * unit);
    }

    /** Daylight at a world point, for faces on a vehicle: its plot has a sky of its own. */
    public void skyAt(Level level, Vec3 world) {
        skyExposure = level.getBrightness(LightLayer.SKY, BlockPos.containing(world)) / 15f;
    }

    /** Where the faces are drawn this frame; false when their vehicle is gone. */
    private boolean prepare(Vec3 camera, float partialTick) {
        if (vehicle == null) {
            framePose.translation((float) (originX - camera.x), (float) (originY - camera.y), (float) (originZ - camera.z));
            frameCamera = camera;
            return true;
        }
        org.joml.Matrix4d toWorld = SableHost.renderMatrix(vehicle, partialTick);
        if (toWorld == null) {
            return false;
        }
        // In double, so a vehicle far from the origin keeps its faces on its blocks
        framePose.set(new org.joml.Matrix4d().translation(-camera.x, -camera.y, -camera.z).mul(toWorld)
                .translate(originX, originY, originZ));
        org.joml.Vector3d local = new org.joml.Matrix4d(toWorld).invert()
                .transformPosition(new org.joml.Vector3d(camera.x, camera.y, camera.z));
        frameCamera = new Vec3(local.x, local.y, local.z);
        return true;
    }

    /** Changes how strong the tint is without finding the faces again (a blinking pattern). */
    public void setBrightness(float brightness) {
        strength = brightness;
    }

    /**
     * Keeps this tint drawing for a few more ticks. For lamps on contraptions, which can be discarded or
     * unloaded without a word: their tint fades out by itself when nothing refreshes it.
     */
    public void keepAlive(Level level) {
        expires = level.getGameTime() + EXPIRY_TICKS;
    }

    /** Stops drawing until the next {@link #beam} or {@link #glow}. */
    public void clear() {
        ACTIVE.remove(this);
        faces = 0;
    }

    public int faces() {
        return faces;
    }

    private static int standIns() {
        int count = 0;
        for (ProjectedTint tint : ACTIVE) {
            if (tint.standsIn) {
                count++;
            }
        }
        return count;
    }

    /** Every tinted face being drawn, for debugging. */
    public static int activeFaces() {
        int total = 0;
        for (ProjectedTint tint : ACTIVE) {
            total += tint.faces;
        }
        return total;
    }

    @FunctionalInterface
    private interface Falloff {
        float at(double x, double y, double z);
    }

    /** Blocks within {@code radius} of {@code centre} are looked at. */
    private record Region(Vec3 centre, double radius) {
    }

    /**
     * A light: a face it can see is tinted by its falloff.
     *
     * @param cellBits blocks in a cell that share one answer to "can it see this?", as a power of 2 ({@link #SEEN_BY_BEAM});
     *                 {@link #NOT_SHARED} for a source that is not a beam's lens
     */
    private record Source(Vec3 position, Falloff falloff, int cellBits) {
    }

    private void show(Level level, Vec3 at, int rgb, float brightness) {
        // Brightest channel to 1, so the tint changes the colour without darkening the light
        float r = (rgb >> 16 & 0xFF) / 255f;
        float g = (rgb >> 8 & 0xFF) / 255f;
        float b = (rgb & 0xFF) / 255f;
        float max = Math.max(0.01f, Math.max(r, Math.max(g, b)));
        dyeLevel = max;
        red = r / max;
        green = g / max;
        blue = b / max;
        stillStale = true;
        version++;
        strength = brightness;
        skyExposure = level.getBrightness(LightLayer.SKY, BlockPos.containing(at)) / 15f;
        if (faces > 0) {
            ACTIVE.add(this);
        } else {
            ACTIVE.remove(this);
        }
    }

    /**
     * Finds the exposed faces of paintable blocks among {@code blocks} and in the regions; each face is tinted by the
     * strongest of the sources that face it and see it. False if it stopped at {@code maxFaces}.
     */
    private boolean project(Level level, LongOpenHashSet blocks, List<Region> regions, List<Source> sources, int maxFaces) {
        faces = 0;
        stillStale = true;
        version++;
        BlockPos anchor = BlockPos.containing(sources.get(0).position());
        originX = anchor.getX();
        originY = anchor.getY();
        originZ = anchor.getZ();
        LongOpenHashSet seen = new LongOpenHashSet();
        BlockPos.MutableBlockPos neighbour = new BlockPos.MutableBlockPos();
        List<Falloff> lighting = new ArrayList<>(sources.size());
        BlockPos.MutableBlockPos block = new BlockPos.MutableBlockPos();
        for (long at : blocks) {
            if (faces >= maxFaces) {
                return false;
            }
            seen.add(at);
            projectBlock(level, block.set(at), sources, neighbour, lighting);
        }
        for (Region region : regions) {
            int reach = (int) Math.ceil(region.radius());
            BlockPos middle = BlockPos.containing(region.centre());
            double limit = (region.radius() + 1) * (region.radius() + 1);
            if (lights || unit != 1) {
                // A vehicle leaves most of this space empty: only sections with blocks in them are looked through
                if (!projectSections(level, middle, reach, region.centre(), limit, seen, sources, neighbour, lighting, maxFaces)) {
                    return false;
                }
                continue;
            }
            for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach),
                    middle.offset(reach, reach, reach))) {
                if (faces >= maxFaces) {
                    return false;
                }
                if (Vec3.atCenterOf(pos).distanceToSqr(region.centre()) > limit || !seen.add(pos.asLong())
                        || faces(level, pos, lights).isEmpty()) {
                    continue;
                }
                projectBlock(level, pos, sources, neighbour, lighting);
            }
        }
        return true;
    }

    private boolean projectSections(Level level, BlockPos middle, int reach, Vec3 centre, double limit, LongOpenHashSet seen,
            List<Source> sources, BlockPos.MutableBlockPos neighbour, List<Falloff> lighting, int maxFaces) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int sx = middle.getX() - reach >> 4; sx <= middle.getX() + reach >> 4; sx++) {
            for (int sz = middle.getZ() - reach >> 4; sz <= middle.getZ() + reach >> 4; sz++) {
                if (!level.hasChunk(sx, sz)) {
                    continue;
                }
                net.minecraft.world.level.chunk.LevelChunk chunk = level.getChunk(sx, sz);
                int lowest = Math.max(chunk.getMinSection(), middle.getY() - reach >> 4);
                int highest = Math.min(chunk.getMaxSection() - 1, middle.getY() + reach >> 4);
                for (int sy = lowest; sy <= highest; sy++) {
                    net.minecraft.world.level.chunk.LevelChunkSection section = chunk.getSection(chunk.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir()) {
                        continue;
                    }
                    for (int i = 0; i < 4096; i++) {
                        int x = i & 15;
                        int y = i >> 8;
                        int z = i >> 4 & 15;
                        pos.set((sx << 4) + x, (sy << 4) + y, (sz << 4) + z);
                        double dx = pos.getX() + 0.5 - centre.x;
                        double dy = pos.getY() + 0.5 - centre.y;
                        double dz = pos.getZ() + 0.5 - centre.z;
                        if (dx * dx + dy * dy + dz * dz > limit || section.getBlockState(x, y, z).isAir()
                                || !seen.add(pos.asLong())) {
                            continue;
                        }
                        if (faces >= maxFaces) {
                            return false;
                        }
                        projectBlock(level, pos, sources, neighbour, lighting);
                    }
                }
            }
        }
        return true;
    }

    private void projectBlock(Level level, BlockPos pos, List<Source> sources, BlockPos.MutableBlockPos neighbour,
            List<Falloff> lighting) {
        List<PaintFace> blockFaces = faces(level, pos, lights);
        // Which part of the block each face is, per side, so a block's faces each have their own place in the mix
        int[] partsPerSide = new int[Direction.values().length];
        for (PaintFace face : blockFaces) {
            Direction side = face.side();
            int part = partsPerSide[side.ordinal()]++;
            if (part >= MAX_PARTS) {
                continue;
            }
            {
                if (coveredByNeighbour(level, pos, face, neighbour)) {
                    continue;
                }
                Vec3 faceCentre = face.centre(pos);
                Vec3 normal = face.normal();
                // A face lit both ways takes the light as its other side would: same slant, same ray
                if (face.litBothWays() && sources.get(0).position().subtract(faceCentre).dot(normal) < 0) {
                    normal = normal.reverse();
                }
                lighting.clear();
                boolean beamSees = false;
                for (int s = 0; s < sources.size(); s++) {
                    Source source = sources.get(s);
                    if (face.facesLight(source.position(), faceCentre) && (face.litBothWays()
                            ? seesThin(level, source, pos) : sees(level, source, side, faceCentre, normal, pos))) {
                        lighting.add(source.falloff());
                        beamSees |= s == 0;
                    }
                }
                // What a moving beam lights again each frame: the beam's share at this slant, and the rest as it is
                float share = beamSees ? slantShare(sources, faceCentre, normal) : 0;
                Falloff others = null;
                if (liveShape != null && lighting.size() > (beamSees ? 1 : 0)) {
                    List<Falloff> rest = List.copyOf(lighting.subList(beamSees ? 1 : 0, lighting.size()));
                    others = (x, y, z) -> {
                        float most = 0;
                        for (Falloff falloff : rest) {
                            most = Math.max(most, falloff.at(x, y, z));
                        }
                        return most;
                    };
                }
                if (lighting.size() == 1) {
                    addFace(pos, face, part, facing(sources, lighting.get(0), faceCentre, normal), share, others);
                } else if (lighting.size() > 1) {
                    List<Falloff> both = List.copyOf(lighting);
                    for (int i = 0; i < both.size(); i++) {
                        lighting.set(i, facing(sources, both.get(i), faceCentre, normal));
                    }
                    List<Falloff> turned = List.copyOf(lighting);
                    addFace(pos, face, part, (x, y, z) -> {
                        float most = 0;
                        for (Falloff falloff : turned) {
                            most = Math.max(most, falloff.at(x, y, z));
                        }
                        return most;
                    }, share, others);
                }
            }
        }
    }

    /**
     * A beam's light on a face it meets at a slant: the same light over more surface looks dimmer. Not all the way down
     * to nothing as the cosine would, so a level beam's ground stays lit, which is what block light does there too.
     */
    private static Falloff facing(List<Source> sources, Falloff falloff, Vec3 faceCentre, Vec3 normal) {
        Source beam = sources.get(0);
        if (beam.cellBits() == NOT_SHARED || beam.falloff() != falloff) {
            return falloff;
        }
        float share = slantShare(sources, faceCentre, normal);
        return (x, y, z) -> falloff.at(x, y, z) * share;
    }

    /** The share of a beam's light a face takes at its slant to the lens; all of it for a glow. */
    private static float slantShare(List<Source> sources, Vec3 faceCentre, Vec3 normal) {
        Source beam = sources.get(0);
        if (beam.cellBits() == NOT_SHARED) {
            return 1;
        }
        double cos = Math.max(0, beam.position().subtract(faceCentre).normalize().dot(normal));
        return (float) (SLANT_FLOOR + (1 - SLANT_FLOOR) * cos);
    }

    private static boolean sees(Level level, Source source, Direction side, Vec3 faceCentre, Vec3 normal, BlockPos pos) {
        int bits = source.cellBits();
        if (bits == NOT_SHARED) {
            return sees(level, source.position(), faceCentre, normal, pos);
        }
        boolean answer = cellSees(level, source, side, faceCentre, normal, pos, bits);
        // A cell the shadow's edge runs through: its neighbours along the face answer otherwise. Asked per face there,
        // so the edge follows the blocks, not the cells (a block's shadow on the grass behind it was drawn in two-block
        // steps, owner, Nov 18); the rest keeps one ray per cell
        int size = 1 << bits;
        for (Direction along : Direction.values()) {
            if (along.getAxis() == side.getAxis()) {
                continue;
            }
            Vec3 step = Vec3.atLowerCornerOf(along.getNormal()).scale(size);
            if (cellSees(level, source, side, faceCentre.add(step), normal, pos.relative(along, size), bits) != answer) {
                Long2BooleanOpenHashMap faces = SEEN_FACE[side.ordinal()];
                long face = pos.asLong();
                if (!faces.containsKey(face)) {
                    faces.put(face, sees(level, source.position(), faceCentre, normal, pos));
                }
                return faces.get(face);
            }
        }
        return answer;
    }

    /**
     * Whether the beam sees a block of thin faces lit both ways (a plant, a crop, a cobweb): one ray to the block's middle
     * answers for all its faces. Asked per face and side, as for solid faces, a field of grass and flowers took several
     * rays a plant, most of a moving light's time.
     */
    private static boolean seesThin(Level level, Source source, BlockPos pos) {
        if (source.cellBits() == NOT_SHARED) {
            return sees(level, source.position(), Vec3.atCenterOf(pos), Vec3.ZERO, pos);
        }
        long at = pos.asLong();
        if (SEEN_THIN.containsKey(at)) {
            return SEEN_THIN.get(at);
        }
        boolean answer = sees(level, source.position(), Vec3.atCenterOf(pos), Vec3.ZERO, pos);
        SEEN_THIN.put(at, answer);
        return answer;
    }

    /** The answer the cell holding {@code pos} shares, asked of this face the first time. */
    private static boolean cellSees(Level level, Source source, Direction side, Vec3 faceCentre, Vec3 normal, BlockPos pos,
            int bits) {
        long cell = BlockPos.asLong(pos.getX() >> bits, pos.getY() >> bits, pos.getZ() >> bits);
        Long2BooleanOpenHashMap seen = SEEN_BY_BEAM[side.ordinal()];
        if (seen.containsKey(cell)) {
            return seen.get(cell);
        }
        boolean answer = sees(level, source.position(), faceCentre, normal, pos);
        seen.put(cell, answer);
        return answer;
    }

    /** True when nothing stands between the light and the face. */
    private static boolean sees(Level level, Vec3 source, Vec3 faceCentre, Vec3 normal, BlockPos pos) {
        Vec3 target = faceCentre.add(normal.scale(0.05));
        if (source.distanceToSqr(target) > MAX_SIGHT * MAX_SIGHT) {
            source = target.add(source.subtract(target).normalize().scale(MAX_SIGHT));
        }
        BlockHitResult hit = level.clip(new ClipContext(source, target, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    private void addFace(BlockPos pos, PaintFace face, int part, Falloff falloff, float share,
            @Nullable Falloff others) {
        Direction side = face.side();
        int base = faces * FLOATS_PER_FACE;
        if (corners.length < base + FLOATS_PER_FACE) {
            corners = Arrays.copyOf(corners, Math.max(FLOATS_PER_FACE * 8, corners.length * 2));
        }
        boolean live = liveShape != null;
        int other = faces * CORNERS_PER_FACE;
        if (live && otherLight.length < other + CORNERS_PER_FACE) {
            otherLight = Arrays.copyOf(otherLight, Math.max(CORNERS_PER_FACE * 8, otherLight.length * 2));
        }
        if (uvs.length < corners.length / 2) {
            uvs = Arrays.copyOf(uvs, corners.length / 2);
        }
        float lit = 0;
        float least = Float.MAX_VALUE;
        int i = base;
        for (int a = 0; a <= GRID; a++) {
            for (int b = 0; b <= GRID; b++) {
                face.uv(a, b, GRID, uvs, i / 2);
                double[] p = face.point(pos, a, b, GRID);
                float light = falloff.at(p[0], p[1], p[2]);
                corners[i++] = (float) (p[0] - originX);
                corners[i++] = (float) (p[1] - originY);
                corners[i++] = (float) (p[2] - originZ);
                corners[i++] = light;
                if (live) {
                    otherLight[other++] = others == null ? 0 : others.at(p[0], p[1], p[2]);
                }
                lit = Math.max(lit, light);
                least = Math.min(least, light);
            }
        }
        if (lit > 0.01f) {
            if (facePositions.length <= faces) {
                facePositions = Arrays.copyOf(facePositions, Math.max(8, faces * 2));
                faceSides = Arrays.copyOf(faceSides, facePositions.length);
                faceEven = Arrays.copyOf(faceEven, facePositions.length);
                faceNormals = Arrays.copyOf(faceNormals, facePositions.length * 3);
            }
            if (faceShare.length <= faces) {
                faceShare = Arrays.copyOf(faceShare, Math.max(8, faces * 2));
            }
            facePositions[faces] = pos.asLong();
            faceSides[faces] = (byte) (part * Direction.values().length + side.ordinal());
            faceEven[faces] = least == lit;
            faceNormals[faces * 3] = (float) face.nx();
            faceNormals[faces * 3 + 1] = (float) face.ny();
            faceNormals[faces * 3 + 2] = (float) face.nz();
            faceShare[faces] = share;
            if (lights) {
                if (faceShades.length <= faces * 3) {
                    faceShades = Arrays.copyOf(faceShades, faceNormals.length);
                }
                float shade = Minecraft.getInstance().level == null ? 1
                        : Minecraft.getInstance().level.getShade(side, !face.litBothWays());
                faceShades[faces * 3] = shade * (face.tint() >> 16 & 0xFF) / 255f;
                faceShades[faces * 3 + 1] = shade * (face.tint() >> 8 & 0xFF) / 255f;
                faceShades[faces * 3 + 2] = shade * (face.tint() & 0xFF) / 255f;
            }
            faces++;
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        if (ACTIVE.isEmpty()) {
            releaseKept();
            return;
        }
        // Moving lamps' tints run out here, drawn or not: they piled up while nothing drew them
        Level level = Minecraft.getInstance().level;
        long now = level == null ? 0 : level.getGameTime();
        ACTIVE.removeIf(tint -> now > tint.expires);
        if (!LightworksClientConfig.colouredLight() || !ClientSafety.works(ClientSafety.LAYERS)) {
            releaseKept();
            return;
        }
        // Shader packs replace the blending, which would turn the tint into glaring patches; under one the late pass may
        // draw it on the finished picture instead (LateBeams)
        if (LateBeams.capturing()) {
            return;
        }
        // With that pass off the layers are left out under a pack: Iris draws nothing from our paint shader
        if (com.goldskinmc.lightworks.compat.Shaders.inUse()) {
            return;
        }
        drawSafely(event.getCamera().getPosition(), event.getPoseStack(),
                event.getPartialTick().getGameTimeDeltaPartialTick(false));
    }

    /** Draws the layers now, from this camera; the late pass calls it after a shader pack's final picture. */
    static void drawSafely(Vec3 camera, PoseStack poseStack, float partialTick) {
        if (ACTIVE.isEmpty() || !LightworksClientConfig.colouredLight() || !ClientSafety.works(ClientSafety.LAYERS)) {
            return;
        }
        try {
            draw(camera, poseStack, partialTick);
        } catch (RuntimeException e) {
            ClientSafety.failed(ClientSafety.LAYERS, e);
        }
    }

    private static void draw(Vec3 camera, PoseStack poseStack, float partialTick) {
        long start = Timer.start();
        float day = BeamVisual.daylight();
        poseStack.pushPose();
        try {
            // Everything is placed from the camera: the mix in the places it keeps, each spot by its own origin
            Matrix4f pose = poseStack.last().pose();
            long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
            ACTIVE.removeIf(tint -> now > tint.expires);
            for (ProjectedTint tint : ACTIVE) {
                tint.frameShown = tint.prepare(camera, partialTick);
            }
            ClientBeam.relightMoving(partialTick);
            // First, as block light is there before colours and spots; vanilla's shader cannot stand in for ours here
            if (paintShader != null && vehicleLight) {
                drawNow(LIGHT, out -> {
                    for (ProjectedTint tint : ACTIVE) {
                        float amount = tint.lightAmount(day);
                        if (tint.frameShown && !tint.still() && amount > 0.01f) {
                            tint.drawLight(out, pose, amount);
                        }
                    }
                });
                blockLightColours();
                for (ProjectedTint tint : ACTIVE) {
                    if (tint.lights && tint.frameShown && tint.still()
                            && (tint.stillStale || tint.stillLightColours != lightColoursVersion)) {
                        tint.buildStill();
                    }
                }
                drawStill(LIGHT_STILL, pose, tint -> tint.lights ? tint.stillSpot : null, tint -> tint.lightAmount(day), 0.01f);
            }
            long mixStart = Timer.start();
            List<ProjectedTint> mixing = new ArrayList<>();
            it.unimi.dsi.fastutil.floats.FloatArrayList amounts = new it.unimi.dsi.fastutil.floats.FloatArrayList();
            boolean keep = true;
            for (ProjectedTint tint : ACTIVE) {
                float amount = STRENGTH * tint.strength * (1 - DAY_FADE * day * tint.skyExposure);
                if (amount > 0.01f && !tint.brightens && tint.frameShown) {
                    mixing.add(tint);
                    amounts.add(amount);
                    keep &= tint.still() && tint.vehicle == null;
                }
            }
            if (keep) {
                if (!mixKept(mixing, amounts)) {
                    keepMix(mixing, amounts);
                }
                drawKeptMix(pose, camera);
            } else {
                clearMixFaces();
                int mixed = 0;
                for (int t = 0; t < mixing.size(); t++) {
                    ProjectedTint tint = mixing.get(t);
                    mixed = tint.addToMix(amounts.getFloat(t), mixed, tint.framePose, true);
                }
                int mixedFaces = mixed;
                drawNow(TINT, out -> drawMix(out, pose, mixedFaces));
            }
            Timer.TINT_MIX.stop(mixStart);
            releaseStill();
            for (ProjectedTint tint : ACTIVE) {
                if (tint.brightens && !tint.lights && tint.frameShown && tint.still() && tint.stillStale) {
                    tint.buildStill();
                }
            }
            drawNow(SPOT, spots -> {
                for (ProjectedTint tint : ACTIVE) {
                    float amount = tint.spotAmount(day);
                    if (!tint.still() && amount > 0.01f && tint.brightens && tint.frameShown) {
                        tint.drawSpot(spots, pose, amount, true);
                        float standIn = tint.standInAmount(day);
                        if (tint.standsIn && standIn > 0.01f) {
                            tint.drawSpot(spots, pose, standIn, true);
                        }
                    }
                }
            });
            drawStill(SPOT_STILL, pose, tint -> tint.stillSpot, tint -> tint.spotAmount(day), 0.01f);
            drawStill(SPOT_STILL, pose, tint -> tint.standsIn ? tint.stillSpot : null, tint -> tint.standInAmount(day), 0.01f);
            drawNow(DIRECT, direct -> {
                for (ProjectedTint tint : ACTIVE) {
                    float amount = tint.directAmount(day);
                    if (!tint.still() && amount > 0.002f && tint.brightens && tint.frameShown) {
                        tint.drawSpot(direct, pose, amount, false);
                    }
                }
            });
            drawStill(DIRECT_STILL, pose, tint -> tint.stillDirect, tint -> tint.directAmount(day), 0.002f);
        } finally {
            poseStack.popPose();
        }
        Timer.TINT.stop(start);
    }

    private float lightAmount(float day) {
        return lights ? strength * (1 - day * skyExposure) : 0;
    }

    private float spotAmount(float day) {
        return lights ? 0 : SPOT_STRENGTH * dyeLevel * strength * (1 - DAY_FADE * day * skyExposure);
    }

    /**
     * How many times stronger a spot must be to make up for the block light a lens keeps from spilling round it
     * ({@code ConeFalloff.spill}). A spot brightens in proportion to what it falls on, and that is lit by the capped
     * light, so a narrowed beam's spot came out darker than a plain one's (owner, Dec 12: 159 against 209 on a grey
     * wall). The two light levels are read through the lightmap's curve at the player's brightness setting.
     *
     * @param full     the block light the beam would leave without the cap
     * @param capped   what it leaves
     * @param strength the spot's own strength, 0 to 1
     */
    public static float spillMakeUp(Level level, double full, double capped, float strength) {
        if (capped >= full - 1e-3 || strength <= 0) {
            return 1;
        }
        float ambient = level.dimensionType().ambientLight();
        double gamma = Minecraft.getInstance().options.gamma().get();
        double ratio = lightmap(full, ambient, gamma) / Math.max(0.02, lightmap(capped, ambient, gamma));
        double spot = SPOT_STRENGTH * strength;
        return (float) Math.max(1, ((1 + spot) * ratio - 1) / spot);
    }

    /** About what Minecraft's lightmap gives a block light level, by night: its curve, the brightness setting, its last mix. */
    private static double lightmap(double light, float ambient, double gamma) {
        double f = Math.max(0, Math.min(15, light)) / 15.0;
        double curve = f / (4 - 3 * f);
        curve += (1 - curve) * ambient;
        double lifted = 1 - Math.pow(1 - curve, 4);
        return (curve + (lifted - curve) * gamma) * 0.96 + 0.03;
    }

    /** Not by day: there is no darkness for a stand-in spot to light. */
    private float standInAmount(float day) {
        return lights ? 0 : SPOT_STRENGTH * dyeLevel * strength * (1 - day * skyExposure);
    }

    private float directAmount(float day) {
        return lights ? 0 : DIRECT_STRENGTH * dyeLevel * strength * (1 - DAY_FADE * day * skyExposure);
    }

    /**
     * For debugging: writes every layer every frame, as before still lights' layers were kept on the graphics card, to
     * compare cost and looks (JVM property {@code lightworks.paintEveryFrame}).
     */
    public static volatile boolean writeEveryFrame = Boolean.getBoolean("lightworks.paintEveryFrame");

    /** A spot whose faces keep their light from frame to frame: a fixed light's, also on a vehicle. */
    private boolean still() {
        return liveShape == null && !(lights && lightMoves) && !writeEveryFrame;
    }

    /** Writes this still spot's faces into its two buffers at full strength, the wall shares in for the brightening one. */
    private void buildStill() {
        stillSpot = upload(stillSpot, true);
        if (!lights) {
            stillDirect = upload(stillDirect, false);
        }
        stillLightColours = lightColoursVersion;
        stillStale = false;
        if (stillSpot != null || stillDirect != null) {
            STILL.add(this);
        }
    }

    @Nullable
    private VertexBuffer upload(@Nullable VertexBuffer buffer, boolean evenWalls) {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        int row = GRID + 1;
        for (int f = 0; f < faces; f++) {
            int base = f * FLOATS_PER_FACE;
            int side = faceSides[f] % Direction.values().length;
            float light = evenWalls ? wallShare(side) / MOST_WALL_SHARE : 1;
            // Counter-clockwise seen from outside, so the card leaves a face out from behind
            boolean flip = flipped(side);
            if (faceEven[f]) {
                stillQuad(builder, base, base + GRID * row * 4, base + (GRID * row + GRID) * 4, base + GRID * 4, light, flip);
                continue;
            }
            for (int a = 0; a < GRID; a++) {
                for (int b = 0; b < GRID; b++) {
                    stillQuad(builder, base + (a * row + b) * 4, base + ((a + 1) * row + b) * 4,
                            base + ((a + 1) * row + b + 1) * 4, base + (a * row + b + 1) * 4, light, flip);
                }
            }
        }
        MeshData mesh = builder.build();
        if (mesh == null) {
            if (buffer != null) {
                buffer.close();
            }
            return null;
        }
        if (buffer == null) {
            buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        }
        buffer.bind();
        buffer.upload(mesh);
        VertexBuffer.unbind();
        return buffer;
    }

    private void stillQuad(VertexConsumer out, int c0, int c1, int c2, int c3, float light, boolean flip) {
        stillCorner(out, c0, light);
        stillCorner(out, flip ? c3 : c1, light);
        stillCorner(out, c2, light);
        stillCorner(out, flip ? c1 : c3, light);
    }

    private void stillCorner(VertexConsumer out, int i, float light) {
        if (lights) {
            float[] lightmap = blockLightColours();
            int at = Math.round(Math.max(0, Math.min(1, corners[i + 3])) * LIGHT_STEPS) * 3;
            int f = i / FLOATS_PER_FACE * 3;
            out.addVertex(corners[i], corners[i + 1], corners[i + 2]).setUv(uvs[i / 2], uvs[i / 2 + 1])
                    .setColor(lightmap[at] * faceShades[f], lightmap[at + 1] * faceShades[f + 1],
                            lightmap[at + 2] * faceShades[f + 2], 0f);
            return;
        }
        float k = light * corners[i + 3];
        out.addVertex(corners[i], corners[i + 1], corners[i + 2]).setUv(uvs[i / 2], uvs[i / 2 + 1])
                .setColor(k * red, k * green, k * blue, 1f);
    }

    /**
     * Draws the still spots' buffers in one layer, each as strong as {@code amount} gives for this frame: the shader's
     * colour multiplies the kept one, which holds the wall shares over {@link #MOST_WALL_SHARE}.
     */
    private static void drawStill(RenderType type, Matrix4f pose,
            java.util.function.Function<ProjectedTint, @Nullable VertexBuffer> layer,
            java.util.function.ToDoubleFunction<ProjectedTint> amount, float least) {
        boolean set = false;
        try {
            for (ProjectedTint tint : ACTIVE) {
                VertexBuffer buffer = tint.still() && tint.brightens && tint.frameShown && !tint.stillStale
                        ? layer.apply(tint) : null;
                float strength = (float) amount.applyAsDouble(tint);
                if (buffer == null || strength <= least) {
                    continue;
                }
                if (!set) {
                    type.setupRenderState();
                    set = true;
                }
                float colour = strength * (type == SPOT_STILL ? MOST_WALL_SHARE : 1);
                RenderSystem.setShaderColor(colour, colour, colour, 1);
                ShaderInstance shader = RenderSystem.getShader();
                buffer.bind();
                buffer.drawWithShader(new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose).mul(tint.framePose),
                        RenderSystem.getProjectionMatrix(), shader);
            }
        } finally {
            if (set) {
                VertexBuffer.unbind();
                RenderSystem.setShaderColor(1, 1, 1, 1);
                type.clearRenderState();
            }
        }
    }

    /** Frees every buffer kept on the graphics card, while nothing is drawn: they are built again when needed. */
    private static void releaseKept() {
        if (!STILL.isEmpty()) {
            STILL.forEach(ProjectedTint::closeStill);
            STILL.clear();
        }
        if (mixBuffer != null || !MIX_TINTS.isEmpty()) {
            closeMix();
        }
    }

    /** Frees the buffers of still tints that no longer draw, or now move. */
    private static void releaseStill() {
        STILL.removeIf(tint -> {
            if (ACTIVE.contains(tint) && tint.still()) {
                return false;
            }
            tint.closeStill();
            return true;
        });
    }

    private void closeStill() {
        if (stillSpot != null) {
            stillSpot.close();
            stillSpot = null;
        }
        if (stillDirect != null) {
            stillDirect.close();
            stillDirect = null;
        }
        stillStale = true;
    }

    /**
     * Draws a layer at once, with this frame's view. The world's shared buffers may hold a layer back: Iris, even with no
     * shader pack, drew ours a frame late, with the next frame's turn of the camera, so the faces left the blocks they
     * lie on and lost the depth test while the camera moved (seen frame by frame).
     */
    private static void drawNow(RenderType type, java.util.function.Consumer<VertexConsumer> fill) {
        BufferBuilder builder = Tesselator.getInstance().begin(type.mode(), type.format());
        fill.accept(builder);
        MeshData mesh = builder.build();
        if (mesh != null) {
            type.draw(mesh);
        }
    }

    /**
     * Adds this light to the faces it reaches, with their corners placed by {@code placing}; {@code onlySeen}, only those
     * that face the camera. Gives how many faces are in the mix now.
     */
    private int addToMix(float amount, int mixed, Matrix4f placing, boolean onlySeen) {
        org.joml.Vector3f place3 = new org.joml.Vector3f();
        for (int f = 0; f < faces; f++) {
            if (onlySeen && !facesCamera(f)) {
                continue;
            }
            Long2IntOpenHashMap sideFaces = MIXED_FACES[faceSides[f]];
            int place = sideFaces.get(facePositions[f]);
            int from = f * FLOATS_PER_FACE;
            if (place < 0) {
                place = mixed++;
                sideFaces.put(facePositions[f], place);
                if (mixedLight.length < mixed * FLOATS_PER_FACE) {
                    int size = Math.max(FLOATS_PER_FACE * 64, mixedLight.length * 2);
                    mixedLight = Arrays.copyOf(mixedLight, size);
                    mixedPlaces = Arrays.copyOf(mixedPlaces, size);
                    mixedUvs = Arrays.copyOf(mixedUvs, size / 2);
                    mixedSides = Arrays.copyOf(mixedSides, size / FLOATS_PER_FACE);
                }
                mixedSides[place] = faceSides[f];
                int to = place * FLOATS_PER_FACE;
                Arrays.fill(mixedLight, to, to + FLOATS_PER_FACE, 0);
                // From the camera or the kept mix's origin: faces of several lights share this array
                for (int c = 0; c < CORNERS_PER_FACE; c++) {
                    int at = from + c * 4;
                    placing.transformPosition(corners[at], corners[at + 1], corners[at + 2], place3);
                    mixedPlaces[to + c * 4] = place3.x;
                    mixedPlaces[to + c * 4 + 1] = place3.y;
                    mixedPlaces[to + c * 4 + 2] = place3.z;
                    mixedUvs[(to + c * 4) / 2] = uvs[at / 2];
                    mixedUvs[(to + c * 4) / 2 + 1] = uvs[at / 2 + 1];
                }
            }
            int to = place * FLOATS_PER_FACE;
            for (int c = 0; c < CORNERS_PER_FACE; c++) {
                float k = amount * corners[from + c * 4 + 3];
                mixedLight[to + c * 4] += k * red;
                mixedLight[to + c * 4 + 1] += k * green;
                mixedLight[to + c * 4 + 2] += k * blue;
                mixedLight[to + c * 4 + 3] += k;
            }
        }
        return mixed;
    }

    /** @param evenWalls makes up for the shading of walls ({@link #NORTH_SOUTH_SPOT}), for what brightens in proportion */
    private void drawSpot(VertexConsumer out, Matrix4f fromCamera, float amount, boolean evenWalls) {
        Matrix4f pose = new Matrix4f(fromCamera).mul(framePose);
        int row = GRID + 1;
        for (int f = 0; f < faces; f++) {
            if (!facesCamera(f)) {
                continue;
            }
            int base = f * FLOATS_PER_FACE;
            float light = evenWalls ? amount * wallShare(faceSides[f] % Direction.values().length) : amount;
            if (faceEven[f]) {
                spotCorner(out, pose, base, light);
                spotCorner(out, pose, base + GRID * row * 4, light);
                spotCorner(out, pose, base + (GRID * row + GRID) * 4, light);
                spotCorner(out, pose, base + GRID * 4, light);
                continue;
            }
            for (int a = 0; a < GRID; a++) {
                for (int b = 0; b < GRID; b++) {
                    spotCorner(out, pose, base + (a * row + b) * 4, light);
                    spotCorner(out, pose, base + ((a + 1) * row + b) * 4, light);
                    spotCorner(out, pose, base + ((a + 1) * row + b + 1) * 4, light);
                    spotCorner(out, pose, base + (a * row + b + 1) * 4, light);
                }
            }
        }
    }

    /** The light on a vehicle's faces: each corner's light through the lightmap, times the face's tint and shading. */
    private void drawLight(VertexConsumer out, Matrix4f fromCamera, float amount) {
        Matrix4f pose = new Matrix4f(fromCamera).mul(framePose);
        float[] lightmap = blockLightColours();
        int row = GRID + 1;
        for (int f = 0; f < faces; f++) {
            if (!facesCamera(f)) {
                continue;
            }
            int base = f * FLOATS_PER_FACE;
            int step = faceEven[f] ? GRID : 1;
            for (int a = 0; a < GRID; a += step) {
                for (int b = 0; b < GRID; b += step) {
                    lightCorner(out, pose, f, base + (a * row + b) * 4, amount, lightmap);
                    lightCorner(out, pose, f, base + ((a + step) * row + b) * 4, amount, lightmap);
                    lightCorner(out, pose, f, base + ((a + step) * row + b + step) * 4, amount, lightmap);
                    lightCorner(out, pose, f, base + (a * row + b + step) * 4, amount, lightmap);
                }
            }
        }
    }

    /** Alpha 0 tells the paint shader to multiply the colour by the block's texture. */
    private void lightCorner(VertexConsumer out, Matrix4f pose, int f, int i, float amount, float[] lightmap) {
        int at = Math.round(Math.max(0, Math.min(1, corners[i + 3])) * LIGHT_STEPS) * 3;
        out.addVertex(pose, corners[i], corners[i + 1], corners[i + 2]).setUv(uvs[i / 2], uvs[i / 2 + 1])
                .setColor(amount * lightmap[at] * faceShades[f * 3], amount * lightmap[at + 1] * faceShades[f * 3 + 1],
                        amount * lightmap[at + 2] * faceShades[f * 3 + 2], 0f);
    }

    /** Steps from no block light to 15 in {@link #blockLightColours}. */
    private static final int LIGHT_STEPS = 120;
    private static final float[] LIGHT_COLOURS = new float[(LIGHT_STEPS + 1) * 3];
    /** Counts the times {@link #blockLightColours} changed, with the brightness setting or the dimension. */
    private static int lightColoursVersion;
    private static float lightColoursAmbient = Float.NaN;
    private static double lightColoursGamma = Double.NaN;

    /** What Minecraft's lightmap adds for block light alone, red, green and blue per step, at the player's brightness setting. */
    private static float[] blockLightColours() {
        Level level = Minecraft.getInstance().level;
        float ambient = level == null ? 0 : level.dimensionType().ambientLight();
        double gamma = Minecraft.getInstance().options.gamma().get();
        if (ambient != lightColoursAmbient || gamma != lightColoursGamma) {
            lightColoursAmbient = ambient;
            lightColoursGamma = gamma;
            lightColoursVersion++;
            for (int i = 0; i <= LIGHT_STEPS; i++) {
                LightColour.of(15.0 * i / LIGHT_STEPS, ambient, gamma, LIGHT_COLOURS, i * 3);
            }
        }
        return LIGHT_COLOURS;
    }

    /** True when the camera is in front of face {@code f}, on the side it looks out of: no one sees the other side. */
    private boolean facesCamera(int f) {
        int base = f * FLOATS_PER_FACE;
        return (frameCamera.x - originX - corners[base]) * faceNormals[f * 3]
                + (frameCamera.y - originY - corners[base + 1]) * faceNormals[f * 3 + 1]
                + (frameCamera.z - originZ - corners[base + 2]) * faceNormals[f * 3 + 2] > 0;
    }

    private static float wallShare(int side) {
        return switch (Direction.values()[side].getAxis()) {
            case Z -> NORTH_SOUTH_SPOT;
            case X -> EAST_WEST_SPOT;
            case Y -> 1;
        };
    }

    private void spotCorner(VertexConsumer out, Matrix4f pose, int i, float amount) {
        float k = amount * corners[i + 3];
        out.addVertex(pose, corners[i], corners[i + 1], corners[i + 2]).setUv(uvs[i / 2], uvs[i / 2 + 1])
                .setColor(k * red, k * green, k * blue, 1f);
    }

    private static void drawMix(VertexConsumer out, Matrix4f pose, int mixed) {
        int row = GRID + 1;
        for (int f = 0; f < mixed; f++) {
            int base = f * FLOATS_PER_FACE;
            boolean flip = flipped(mixedSides[f] % Direction.values().length);
            if (mixIsEven(base)) {
                mixQuad(out, pose, base, base + GRID * row * 4, base + (GRID * row + GRID) * 4, base + GRID * 4, flip);
                continue;
            }
            for (int a = 0; a < GRID; a++) {
                for (int b = 0; b < GRID; b++) {
                    mixQuad(out, pose, base + (a * row + b) * 4, base + ((a + 1) * row + b) * 4,
                            base + ((a + 1) * row + b + 1) * 4, base + (a * row + b + 1) * 4, flip);
                }
            }
        }
    }

    private static void mixQuad(VertexConsumer out, Matrix4f pose, int c0, int c1, int c2, int c3, boolean flip) {
        corner(out, pose, c0);
        corner(out, pose, flip ? c3 : c1);
        corner(out, pose, c2);
        corner(out, pose, flip ? c1 : c3);
    }

    private static void clearMixFaces() {
        for (Long2IntOpenHashMap sideFaces : MIXED_FACES) {
            sideFaces.clear();
        }
    }

    /** Whether the kept mix was built from these lights, unchanged, at about these strengths. */
    private static boolean mixKept(List<ProjectedTint> mixing, it.unimi.dsi.fastutil.floats.FloatArrayList amounts) {
        if (MIX_TINTS.size() != mixing.size()) {
            return false;
        }
        for (int t = 0; t < mixing.size(); t++) {
            ProjectedTint tint = mixing.get(t);
            if (MIX_TINTS.get(t) != tint || MIX_VERSIONS.getLong(t) != tint.version
                    || Math.abs(MIX_AMOUNTS.getFloat(t) - amounts.getFloat(t)) > MIX_AMOUNT_STEP) {
                return false;
            }
        }
        return true;
    }

    /** Mixes these still lights' faces, every one of them, and keeps the result on the graphics card. */
    private static void keepMix(List<ProjectedTint> mixing, it.unimi.dsi.fastutil.floats.FloatArrayList amounts) {
        MIX_TINTS.clear();
        MIX_AMOUNTS.clear();
        MIX_VERSIONS.clear();
        clearMixFaces();
        int mixed = 0;
        if (!mixing.isEmpty()) {
            ProjectedTint first = mixing.get(0);
            mixOriginX = first.originX;
            mixOriginY = first.originY;
            mixOriginZ = first.originZ;
        }
        for (int t = 0; t < mixing.size(); t++) {
            ProjectedTint tint = mixing.get(t);
            Matrix4f place = new Matrix4f().translation((float) (tint.originX - mixOriginX),
                    (float) (tint.originY - mixOriginY), (float) (tint.originZ - mixOriginZ));
            mixed = tint.addToMix(amounts.getFloat(t), mixed, place, false);
            MIX_TINTS.add(tint);
            MIX_AMOUNTS.add(amounts.getFloat(t));
            MIX_VERSIONS.add(tint.version);
        }
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        drawMix(builder, new Matrix4f(), mixed);
        MeshData mesh = builder.build();
        if (mesh == null) {
            closeMix();
            return;
        }
        if (mixBuffer == null) {
            mixBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        }
        mixBuffer.bind();
        mixBuffer.upload(mesh);
        VertexBuffer.unbind();
    }

    private static void drawKeptMix(Matrix4f pose, Vec3 camera) {
        if (mixBuffer == null) {
            return;
        }
        TINT_STILL.setupRenderState();
        try {
            Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose).translate(
                    (float) (mixOriginX - camera.x), (float) (mixOriginY - camera.y), (float) (mixOriginZ - camera.z));
            mixBuffer.bind();
            mixBuffer.drawWithShader(modelView, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        } finally {
            VertexBuffer.unbind();
            TINT_STILL.clearRenderState();
        }
    }

    private static void closeMix() {
        if (mixBuffer != null) {
            mixBuffer.close();
            mixBuffer = null;
        }
        MIX_TINTS.clear();
        MIX_AMOUNTS.clear();
        MIX_VERSIONS.clear();
    }

    /**
     * Whether a face's corners, run along its first axis and then its second ({@link PaintFace}), go clockwise seen
     * from outside: the card leaves out what it sees clockwise, so those go the other way round.
     */
    private static boolean flipped(int side) {
        Direction direction = Direction.values()[side];
        return direction.getAxisDirection() == Direction.AxisDirection.POSITIVE == (direction.getAxis() == Direction.Axis.Y);
    }

    /** True when every corner of a mixed face has the same light: most of a big beam, drawn as one quad. */
    private static boolean mixIsEven(int base) {
        for (int i = 4; i < FLOATS_PER_FACE; i++) {
            if (mixedLight[base + i] != mixedLight[base + i % 4]) {
                return false;
            }
        }
        return true;
    }

    /** One corner: white (no change) where unlit, the mix of the lights reaching it where lit. */
    private static void corner(VertexConsumer out, Matrix4f pose, int i) {
        float r = mixedLight[i];
        float g = mixedLight[i + 1];
        float b = mixedLight[i + 2];
        float k = mixedLight[i + 3];
        out.addVertex(pose, mixedPlaces[i], mixedPlaces[i + 1], mixedPlaces[i + 2]).setUv(mixedUvs[i / 2], mixedUvs[i / 2 + 1])
                .setColor(LightMix.channel(r, r, g, b, k), LightMix.channel(g, r, g, b, k),
                        LightMix.channel(b, r, g, b, k), 1f);
    }

    @SubscribeEvent
    public static void onLeaveWorld(ClientPlayerNetworkEvent.LoggingOut event) {
        ACTIVE.clear();
        releaseKept();
    }
}
