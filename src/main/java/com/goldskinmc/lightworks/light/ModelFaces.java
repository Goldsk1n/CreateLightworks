package com.goldskinmc.lightworks.light;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * The faces of a block as its model draws them at a place, for paint that follows any shape: each quad of the model,
 * picked as the game's renderer picks them there (the same random variant, the same random offset of plants), becomes a
 * {@link PaintFace} with its corners' places on the block atlas, so the paint leaves out what the texture leaves out.
 * Quads drawn twice in one place (grass's tinted side over its plain one) are painted once; a plant's two sides, which
 * share their corners, are both kept. Kept per place for half a minute, and forgotten when the block or one beside it
 * changes ({@link BlockChanges}), since a model may follow its neighbours (connected textures, Copycats+ leaving out the
 * faces they hide). Client only.
 */
final class ModelFaces {
    private static final int INTS_PER_VERTEX = 8;
    private static final int UV_AT = 4;
    /** How long a place's faces are kept, in game ticks, before the model is asked again. */
    private static final long KEEP_TICKS = 600;
    /** Places kept at most; past this all are let go. */
    private static final int MAX_KEPT = 32768;
    private static final Long2ObjectOpenHashMap<Kept> KEPT = new Long2ObjectOpenHashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private record Kept(BlockState state, List<PaintFace> faces, long built) {
    }

    private ModelFaces() {
    }

    static List<PaintFace> of(Level level, BlockPos pos, BlockState state) {
        long now = level.getGameTime();
        Kept kept = KEPT.get(pos.asLong());
        if (kept != null && kept.state == state && now >= kept.built && now - kept.built < KEEP_TICKS) {
            return kept.faces;
        }
        if (KEPT.size() >= MAX_KEPT) {
            KEPT.clear();
        }
        List<PaintFace> faces = build(level, pos, state);
        KEPT.put(pos.asLong(), new Kept(state, faces, now));
        return faces;
    }

    /** Forgets a place's faces, when its block changed. */
    static void forget(BlockPos pos) {
        KEPT.remove(pos.asLong());
    }

    private static List<PaintFace> build(Level level, BlockPos pos, BlockState state) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        ModelData data = model.getModelData(level, pos, state, level.getModelData(pos));
        Vec3 offset = state.getOffset(level, pos);
        long seed = state.getSeed(pos);
        List<PaintFace> faces = new ArrayList<>();
        it.unimi.dsi.fastutil.longs.LongOpenHashSet placed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        Direction[] sides = Direction.values();
        for (int s = 0; s <= sides.length; s++) {
            Direction cull = s < sides.length ? sides[s] : null;
            // Seeded as the renderer does for each list, so a random variant is the one drawn
            RANDOM.setSeed(seed);
            for (BakedQuad quad : model.getQuads(state, cull, RANDOM, data, null)) {
                int tint = quad.isTinted() ? 0xFFFFFF & Minecraft.getInstance().getBlockColors()
                        .getColor(state, level, pos, quad.getTintIndex()) : 0xFFFFFF;
                PaintFace face = face(quad, cull, offset, tint, placed);
                if (face != null) {
                    faces.add(face);
                }
            }
        }
        return List.copyOf(faces);
    }

    @Nullable
    private static PaintFace face(BakedQuad quad, @Nullable Direction cull, Vec3 offset, int tint,
            it.unimi.dsi.fastutil.longs.LongOpenHashSet placed) {
        int[] v = quad.getVertices();
        if (v.length < INTS_PER_VERTEX * 4) {
            return null;
        }
        double[][] p = new double[4][];
        float[][] uv = new float[4][];
        for (int i = 0; i < 4; i++) {
            int at = i * INTS_PER_VERTEX;
            p[i] = new double[] {Float.intBitsToFloat(v[at]) + offset.x, Float.intBitsToFloat(v[at + 1]) + offset.y,
                    Float.intBitsToFloat(v[at + 2]) + offset.z};
            uv[i] = new float[] {Float.intBitsToFloat(v[at + UV_AT]), Float.intBitsToFloat(v[at + UV_AT + 1])};
        }
        double[] n = normal(p);
        if (n == null) {
            return null;
        }
        // The same quad drawn again over itself, looking the same way (an overlay), is painted once; a plant's two sides
        // share their corners but look opposite ways, and both are kept. Corners in any order: summed by a hash each
        long key = 0;
        for (double[] corner : p) {
            key += mix(Math.round(corner[0] * 256), Math.round(corner[1] * 256), Math.round(corner[2] * 256));
        }
        key = key * 31 + mix(Math.round(n[0] * 16), Math.round(n[1] * 16), Math.round(n[2] * 16));
        if (!placed.add(key)) {
            return null;
        }
        Direction side = Direction.getNearest(n[0], n[1], n[2]);
        Direction.Axis axis = side.getAxis();
        int u = PaintFace.firstAxis(axis).ordinal();
        int w = PaintFace.secondAxis(axis).ordinal();
        // Counter-clockwise in (u, v) as a box face's corners run, starting lowest along both, uvs alongside
        double area = 0;
        for (int i = 0; i < 4; i++) {
            double[] a = p[i];
            double[] b = p[(i + 1) % 4];
            area += a[u] * b[w] - b[u] * a[w];
        }
        int[] order = area >= 0 ? new int[] {0, 1, 2, 3} : new int[] {0, 3, 2, 1};
        int start = 0;
        for (int i = 1; i < 4; i++) {
            double[] c = p[order[i]];
            double[] best = p[order[start]];
            if (c[u] + c[w] < best[u] + best[w] - 1e-6) {
                start = i;
            }
        }
        double[] cornerPlaces = new double[12];
        float[] uvs = new float[8];
        for (int i = 0; i < 4; i++) {
            int from = order[(start + i) % 4];
            System.arraycopy(p[from], 0, cornerPlaces, i * 3, 3);
            uvs[i * 2] = uv[from][0];
            uvs[i * 2 + 1] = uv[from][1];
        }
        return new PaintFace(side, n[0], n[1], n[2], cornerPlaces, uvs, cull, !quad.isShade(), tint);
    }

    private static long mix(long x, long y, long z) {
        return it.unimi.dsi.fastutil.HashCommon.mix(x * 0x9E3779B97F4A7C15L + y * 0xC2B2AE3D27D4EB4FL + z);
    }

    /** The unit normal of a quad's corners as Minecraft winds them (counter-clockwise from outside); null if flat. */
    private static double @Nullable [] normal(double[][] p) {
        // Across the diagonals, which also holds for a quad drawn as a triangle with a repeated corner
        double ax = p[2][0] - p[0][0];
        double ay = p[2][1] - p[0][1];
        double az = p[2][2] - p[0][2];
        double bx = p[3][0] - p[1][0];
        double by = p[3][1] - p[1][1];
        double bz = p[3][2] - p[1][2];
        double x = ay * bz - az * by;
        double y = az * bx - ax * bz;
        double z = ax * by - ay * bx;
        double length = Math.sqrt(x * x + y * y + z * z);
        return length < 1e-9 ? null : new double[] {x / length, y / length, z / length};
    }
}
