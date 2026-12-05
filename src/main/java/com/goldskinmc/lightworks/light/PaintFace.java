package com.goldskinmc.lightworks.light;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One flat face of a block that {@link ProjectedTint} paints, relative to the block: four corners (a triangle repeats its
 * last), counter-clockwise seen from outside along the axes of {@code side}, the axis-aligned way it most nearly looks out.
 * A face's points run along its first corner pair, then its second, as a box face's do: across the first axis of the
 * side's plane, then the second (X then Z for up and down; Y then Z for east and west; X then Y for north and south), so
 * slanted faces wind and cull as box faces do.
 *
 * @param corners c00, c10, c11, c01 as x, y, z each
 * @param onEdge  lying on the block's own side, where the block against it may hide it
 */
record PaintFace(Direction side, double nx, double ny, double nz, double[] corners, boolean onEdge) {
    /** A box's face, its corners at the box's extremes. */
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
        return new PaintFace(side, side.getStepX(), side.getStepY(), side.getStepZ(), c, onEdge);
    }

    static Direction.Axis firstAxis(Direction.Axis axis) {
        return axis == Direction.Axis.X ? Direction.Axis.Y : Direction.Axis.X;
    }

    static Direction.Axis secondAxis(Direction.Axis axis) {
        return axis == Direction.Axis.Z ? Direction.Axis.Y : Direction.Axis.Z;
    }

    Vec3 normal() {
        return new Vec3(nx, ny, nz);
    }

    /** The point {@code a, b} of {@code grid} squares along the face, in the world. */
    double[] point(BlockPos pos, int a, int b, int grid) {
        double s = (double) a / grid;
        double t = (double) b / grid;
        double w00 = (1 - s) * (1 - t);
        double w10 = s * (1 - t);
        double w11 = s * t;
        double w01 = (1 - s) * t;
        return new double[] {
                pos.getX() + w00 * corners[0] + w10 * corners[3] + w11 * corners[6] + w01 * corners[9],
                pos.getY() + w00 * corners[1] + w10 * corners[4] + w11 * corners[7] + w01 * corners[10],
                pos.getZ() + w00 * corners[2] + w10 * corners[5] + w11 * corners[8] + w01 * corners[11]};
    }

    Vec3 centre(BlockPos pos) {
        double[] p = point(pos, 1, 1, 2);
        return new Vec3(p[0], p[1], p[2]);
    }
}
