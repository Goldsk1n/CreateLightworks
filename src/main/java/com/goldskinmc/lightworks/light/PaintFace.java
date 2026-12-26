package com.goldskinmc.lightworks.light;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * One flat face of a block that {@link ProjectedTint} paints, relative to the block: four corners (a triangle repeats its
 * last), counter-clockwise along the axes of {@code side}, the axis-aligned way it most nearly looks out. A face's points
 * run along its first corner pair, then its second, as a box face's do: across the first axis of the side's plane, then
 * the second (X then Z for up and down; Y then Z for east and west; X then Y for north and south), so slanted faces wind
 * and cull as box faces do.
 *
 * @param corners c00, c10, c11, c01 as x, y, z each
 * @param uvs     the same corners' places on the block atlas, u and v each, for the paint to leave out what the texture
 *                leaves out (a flower's gaps, leaves, a fence gate's bars); null for a face painted whole
 * @param cull    the side of the block this face lies on, which the block against it may hide as the game's renderer
 *                hides it; null for a face inside the block
 * @param litBothWays drawn alike from both sides, unshaded (a plant's, a crop's, a cobweb's): lit by a lamp on either
 *                side, as block light lights a plant whichever way it looks
 * @param tint    the colour the game multiplies the face's texture by (grass, leaves), 0xRRGGBB
 */
record PaintFace(Direction side, double nx, double ny, double nz, double[] corners, float @Nullable [] uvs,
        @Nullable Direction cull, boolean litBothWays, int tint) {
    /** Added to u for faces lit both ways ({@code shaders/core/paint.fsh} reads it). */
    static final float THIN_U = 2;

    /** A box's face, its corners at the box's extremes, painted whole. */
    static PaintFace ofBox(AABB box, Direction side) {
        Direction.Axis axis = side.getAxis();
        Direction.Axis u = firstAxis(axis);
        Direction.Axis v = secondAxis(axis);
        double face = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? box.max(axis) : box.min(axis);
        double[] c = new double[12];
        double[][] uv = {{box.min(u), box.min(v)}, {box.max(u), box.min(v)}, {box.max(u), box.max(v)},
                {box.min(u), box.max(v)}};
        for (int i = 0; i < 4; i++) {
            c[i * 3 + axis.ordinal()] = face;
            c[i * 3 + u.ordinal()] = uv[i][0];
            c[i * 3 + v.ordinal()] = uv[i][1];
        }
        boolean onEdge = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? face >= 1 : face <= 0;
        return new PaintFace(side, side.getStepX(), side.getStepY(), side.getStepZ(), c, null, onEdge ? side : null, false, 0xFFFFFF);
    }

    static Direction.Axis firstAxis(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
    }

    static Direction.Axis secondAxis(Direction.Axis axis) {
        return axis == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
    }

    /** Whether a light at {@code light} falls on this face's lit side, or either side for a face lit both ways. */
    boolean facesLight(Vec3 light, Vec3 centre) {
        return litBothWays || light.subtract(centre).dot(normal()) > 0;
    }

    Vec3 normal() {
        return new Vec3(nx, ny, nz);
    }

    private static double[] weights(int a, int b, int grid) {
        double s = (double) a / grid;
        double t = (double) b / grid;
        return new double[] {(1 - s) * (1 - t), s * (1 - t), s * t, (1 - s) * t};
    }

    /** The point {@code a, b} of {@code grid} squares along the face, in the world. */
    double[] point(BlockPos pos, int a, int b, int grid) {
        double[] w = weights(a, b, grid);
        return new double[] {
                pos.getX() + w[0] * corners[0] + w[1] * corners[3] + w[2] * corners[6] + w[3] * corners[9],
                pos.getY() + w[0] * corners[1] + w[1] * corners[4] + w[2] * corners[7] + w[3] * corners[10],
                pos.getZ() + w[0] * corners[2] + w[1] * corners[5] + w[2] * corners[8] + w[3] * corners[11]};
    }

    /**
     * The atlas place of point {@code a, b}, u then v into {@code out} at {@code at}; -1 for a face painted whole. A face
     * lit both ways has {@link #THIN_U} added to u, which tells the paint shader to keep its depth bias small.
     */
    void uv(int a, int b, int grid, float[] out, int at) {
        if (uvs == null) {
            out[at] = -1;
            out[at + 1] = -1;
            return;
        }
        double[] w = weights(a, b, grid);
        out[at] = (float) (w[0] * uvs[0] + w[1] * uvs[2] + w[2] * uvs[4] + w[3] * uvs[6]) + (litBothWays ? THIN_U : 0);
        out[at + 1] = (float) (w[0] * uvs[1] + w[1] * uvs[3] + w[2] * uvs[5] + w[3] * uvs[7]);
    }

    Vec3 centre(BlockPos pos) {
        double[] p = point(pos, 1, 1, 2);
        return new Vec3(p[0], p[1], p[2]);
    }
}
