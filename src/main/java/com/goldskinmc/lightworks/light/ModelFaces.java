package com.goldskinmc.lightworks.light;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/**
 * The flat faces of a block as its model draws them, for blocks whose outline does not follow what is drawn: Copycats+'s
 * slopes, outlined as a staircase of boxes under a smooth slanted face. The model's quads are gathered by the plane
 * they lie in; each plane whose quads span a triangle or a four-sided shape becomes one {@link PaintFace}, so the
 * slanted face, the back and the triangular ends of a slope are painted on their real shape (an outline with more
 * corners is cut down to four). Kept per block state, since the shape does not depend on the copycat's material, and
 * gathered over the places the state is seen at ({@link #of}). Client only.
 */
final class ModelFaces {
    private static final int FLOATS_PER_VERTEX = 8;
    /** Planes closer than this, in normal and in distance from the block's corner, are one plane. */
    private static final double SAME = 1e-3;
    /** A corner adding less area than this, in square blocks, to a four-sided face is dropped: a triangle with a step. */
    private static final double SLIVER = 1 / 64.0;
    /**
     * Places looked at per state before its faces are taken as known: each one can only add faces a neighbour hid at the
     * places before.
     */
    private static final int PLACES_PER_STATE = 1024;
    private static final Map<BlockState, Kept> KEPT = new IdentityHashMap<>();
    private static final RandomSource RANDOM = RandomSource.create();

    private ModelFaces() {
    }

    /** A state's faces, gathered over the places it was seen at, by plane. */
    private static final class Kept {
        private final Map<String, PaintFace> planes = new LinkedHashMap<>();
        private final LongOpenHashSet places = new LongOpenHashSet();
        private List<PaintFace> faces = List.of();
    }

    static List<PaintFace> of(Level level, BlockPos pos, BlockState state) {
        Kept kept = KEPT.computeIfAbsent(state, s -> new Kept());
        // Copycats+ leaves out of a copycat's model the faces its neighbours hide (a slope's bottom on the ground, the
        // ends two slopes in a row share), so one place may not show them all: every new place adds what it shows
        if (kept.places.size() < PLACES_PER_STATE && kept.places.add(pos.asLong())) {
            boolean grew = false;
            for (Map.Entry<String, PaintFace> plane : build(level, pos, state).entrySet()) {
                grew |= kept.planes.putIfAbsent(plane.getKey(), plane.getValue()) == null;
            }
            if (grew) {
                kept.faces = List.copyOf(kept.planes.values());
            }
        }
        return kept.faces;
    }

    /** The faces the model draws at {@code pos}, by plane. */
    private static Map<String, PaintFace> build(Level level, BlockPos pos, BlockState state) {
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        ModelData data = model.getModelData(level, pos, state, level.getModelData(pos));
        // Planes by their rounded normal and distance; each keeps every corner of its quads
        Map<String, Plane> planes = new LinkedHashMap<>();
        List<Direction> sides = new ArrayList<>(List.of(Direction.values()));
        sides.add(null);
        for (Direction cull : sides) {
            for (BakedQuad quad : model.getQuads(state, cull, RANDOM, data, null)) {
                int[] v = quad.getVertices();
                if (v.length < FLOATS_PER_VERTEX * 4) {
                    continue;
                }
                double[][] p = new double[4][];
                for (int i = 0; i < 4; i++) {
                    int at = i * FLOATS_PER_VERTEX;
                    p[i] = new double[] {Float.intBitsToFloat(v[at]), Float.intBitsToFloat(v[at + 1]),
                            Float.intBitsToFloat(v[at + 2])};
                }
                double[] n = normal(p);
                if (n == null) {
                    continue;
                }
                double d = n[0] * p[0][0] + n[1] * p[0][1] + n[2] * p[0][2];
                String key = Math.round(n[0] / SAME) + "," + Math.round(n[1] / SAME) + "," + Math.round(n[2] / SAME)
                        + "," + Math.round(d / SAME);
                Plane plane = planes.computeIfAbsent(key, k -> new Plane(n));
                for (double[] corner : p) {
                    plane.points.add(corner);
                }
            }
        }
        Map<String, PaintFace> faces = new LinkedHashMap<>();
        for (Map.Entry<String, Plane> plane : planes.entrySet()) {
            PaintFace face = plane.getValue().face();
            if (face != null) {
                faces.put(plane.getKey(), face);
            }
        }
        return faces;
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

    private static final class Plane {
        private final double[] normal;
        private final List<double[]> points = new ArrayList<>();

        Plane(double[] normal) {
            this.normal = normal;
        }

        /** The plane's quads as one face: the convex outline of their corners, cut down to a triangle or four sides. */
        @Nullable
        PaintFace face() {
            Direction side = Direction.getNearest(normal[0], normal[1], normal[2]);
            Direction.Axis axis = side.getAxis();
            Direction.Axis u = PaintFace.firstAxis(axis);
            Direction.Axis v = PaintFace.secondAxis(axis);
            // Counter-clockwise in (u, v), as a box face's corners run whichever way it looks: drawing turns them round
            // for the sides that need it
            List<double[]> hull = hull(points, u.ordinal(), v.ordinal());
            simplify(hull, u.ordinal(), v.ordinal());
            if (hull.size() < 3) {
                return null;
            }
            // Start at the corner lowest along both axes, as a box face's first corner
            int start = 0;
            for (int i = 1; i < hull.size(); i++) {
                double[] p = hull.get(i);
                double[] best = hull.get(start);
                if (p[u.ordinal()] + p[v.ordinal()] < best[u.ordinal()] + best[v.ordinal()] - 1e-9) {
                    start = i;
                }
            }
            double[] corners = new double[12];
            for (int i = 0; i < 4; i++) {
                double[] p = hull.get((start + Math.min(i, hull.size() - 1)) % hull.size());
                System.arraycopy(p, 0, corners, i * 3, 3);
            }
            boolean axisAligned = Math.abs(Math.abs(normal[axis.ordinal()]) - 1) < SAME;
            boolean onEdge = false;
            if (axisAligned) {
                double face = corners[axis.ordinal()];
                onEdge = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? face >= 1 - SAME : face <= SAME;
            }
            return new PaintFace(side, normal[0], normal[1], normal[2], corners, onEdge);
        }
    }

    /**
     * Cuts an outline down to four corners at most, and to three where the fourth hardly matters: the triangular ends of a
     * slope are drawn as small steps along the slant, whose outline has a corner at each step. Each time the corner that
     * adds the least area goes, so what is left keeps the shape within the steps.
     */
    private static void simplify(List<double[]> hull, int u, int v) {
        while (hull.size() > 3) {
            int least = -1;
            double leastArea = Double.MAX_VALUE;
            for (int i = 0; i < hull.size(); i++) {
                double area = Math.abs(cross(hull.get((i + hull.size() - 1) % hull.size()), hull.get(i),
                        hull.get((i + 1) % hull.size()), u, v)) / 2;
                if (area < leastArea) {
                    leastArea = area;
                    least = i;
                }
            }
            if (hull.size() <= 4 && leastArea > SLIVER) {
                return;
            }
            hull.remove(least);
        }
    }

    /** The convex outline of points in the (u, v) plane, counter-clockwise, without points along its edges. */
    private static List<double[]> hull(List<double[]> points, int u, int v) {
        List<double[]> sorted = new ArrayList<>(points);
        sorted.sort((a, b) -> a[u] != b[u] ? Double.compare(a[u], b[u]) : Double.compare(a[v], b[v]));
        List<double[]> hull = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            int floor = hull.size();
            for (double[] p : sorted) {
                while (hull.size() >= floor + 2 && cross(hull.get(hull.size() - 2), hull.get(hull.size() - 1), p, u, v) <= 1e-9) {
                    hull.remove(hull.size() - 1);
                }
                hull.add(p);
            }
            hull.remove(hull.size() - 1);
            Collections.reverse(sorted);
        }
        return hull;
    }

    private static double cross(double[] o, double[] a, double[] b, int u, int v) {
        return (a[u] - o[u]) * (b[v] - o[v]) - (a[v] - o[v]) * (b[u] - o[u]);
    }
}
