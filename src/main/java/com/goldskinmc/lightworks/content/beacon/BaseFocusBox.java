package com.goldskinmc.lightworks.content.beacon;

import com.goldskinmc.lightworks.content.SideValueBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Where a Rotating Beacon's Focus box sits: on every side of its base, which never turns (owner, Dec 12: a box on the
 * spinning lenses could not be clicked). The base is 4 pixels high, so the box is too; it keeps below the rotor, which
 * the fitted lens's ring sweeps round at the narrowest focus.
 */
final class BaseFocusBox extends SideValueBox {
    private static final float SIZE = 4f / 16;
    /** From the block centre to the box: just off the 14 pixel base's sides. */
    private static final double OUT = 7.5 / 16;
    /** The base's middle, from the mount. */
    private static final double ALONG = 2.0 / 16;

    BaseFocusBox() {
        super((state, side) -> side.getAxis() != state.getValue(RotatingBeaconBlock.FACING).getAxis());
        scale = SIZE;
    }

    @Override
    public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
        Direction mount = state.getValue(RotatingBeaconBlock.FACING);
        Vec3 side = Vec3.atLowerCornerOf(getSide().getNormal());
        Vec3 up = Vec3.atLowerCornerOf(mount.getNormal());
        return new Vec3(0.5, 0.5, 0.5).add(side.scale(OUT)).add(up.scale(ALONG - 0.5));
    }

    @Override
    public float getScale() {
        return SIZE;
    }
}
