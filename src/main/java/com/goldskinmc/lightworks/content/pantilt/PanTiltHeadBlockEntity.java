package com.goldskinmc.lightworks.content.pantilt;

import com.goldskinmc.lightworks.beam.Follow;
import com.goldskinmc.lightworks.beam.Sweep;
import com.goldskinmc.lightworks.compat.Radars;
import com.goldskinmc.lightworks.content.LightGoggles;
import com.goldskinmc.lightworks.content.SpinAngle;
import com.goldskinmc.lightworks.content.TickPhase;
import com.goldskinmc.lightworks.host.SableHost;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A kinetic mount that turns the directional light on top of it. Shaft rotation pans the light around
 * the head's facing, exactly as fast as the shaft turns; analog redstone sets the tilt, 6 degrees per
 * signal level from along the mount (0) to straight out of it (15), which the head slews to at
 * {@value #TILT_PER_TICK} degrees a tick. The value box makes the pan {@link Sweep} back and forth instead of
 * going round, centred where the head points when the box is set. The light's Pan box sets the pan directly
 * ({@link #setBoardPan}): the head turns there at once, as a standing light does, and a sweep then centres there;
 * nothing ever turns it back. Both sides
 * integrate the angles every tick, so client and server agree without packets except when the speed, the signal,
 * the box or the Pan box changes.
 * <p>
 * Linked to a Create: Radars network ({@link #linkRadarNetwork}), the head follows the contact the network has
 * selected: it pans and tilts toward it, on both axes no faster than the shaft would pan it, so it needs rotation and
 * turns faster the faster the shaft turns; the sweep and the redstone tilt wait meanwhile. The server finds the
 * angles each tick and sends them when they change by {@value #FOLLOW_RESEND} degrees or the contact comes or goes.
 */
public class PanTiltHeadBlockEntity extends KineticBlockEntity {
    public static final float TILT_PER_SIGNAL = 6f;
    public static final float TILT_PER_TICK = 3f;
    /** Degrees the followed angles move before the server sends them again. */
    public static final float FOLLOW_RESEND = 1f;

    private final SpinAngle pan = new SpinAngle();
    private final Sweep sweep = new Sweep();
    private SweepBoard sweepBoard;
    private float tilt;
    private float prevTilt;
    private int signal;
    /** Game time of the last tick, so angles read mid-tick are the same whether this ticked first or not. */
    private long tickedAt = Long.MIN_VALUE;
    /**
     * The Network Filterer of a Create: Radars network this head was linked to with its Data Link, or null. Plain
     * position only, so this class never needs Radars; {@code compat/radars} links it.
     */
    @Nullable
    private BlockPos radarNetwork;
    /** True while the head follows a contact, toward {@link #followYaw} and {@link #followTilt}. */
    private boolean following;
    private float followYaw;
    private float followTilt;
    private float sentYaw;
    /** Game tests only: a point to follow in place of the radar's selected contact. Not saved. */
    @Nullable
    private Vec3 testContact;
    private float sentTilt;

    public PanTiltHeadBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Direction facing() {
        return getBlockState().getValue(PanTiltHeadBlock.FACING);
    }

    /** Degrees the head may turn a tick on each axis while following: what the shaft would pan it. */
    private float followRate() {
        return Math.abs(getSpeed()) * SpinAngle.DEGREES_PER_RPM_TICK;
    }

    /** Degrees the pan moves this tick toward the followed contact, or with the shaft and sweep otherwise. */
    private float nextPanStep() {
        return following ? (float) Follow.panStep(pan.get(), followYaw, followRate()) : sweep.peek(panStep(), arc());
    }

    /** Degrees the pan moves this tick; signed so the head turns the same way as the shaft driving it. */
    private float panStep() {
        float step = getSpeed() * SpinAngle.DEGREES_PER_RPM_TICK;
        return facing().getAxisDirection() == Direction.AxisDirection.POSITIVE ? step : -step;
    }

    /** How far the head sweeps either way; 0 goes full circle. */
    private float arc() {
        return sweepBoard == null ? 0 : sweepBoard.getValue() * SweepBoard.DEGREES_PER_STEP;
    }

    /**
     * Pan as the light's Pan box shows it, from yaw in the mount frame: clockwise seen from above on a floor or
     * ceiling (from north, as on a standing light), clockwise seen from the front on a wall (from up). Yaw turns
     * the other way except on a ceiling.
     */
    private int toBoard(float yaw) {
        float pan = facing() == Direction.DOWN ? yaw : -yaw;
        int rounded = Math.round(Mth.wrapDegrees(pan));
        return rounded == -180 ? 180 : rounded;
    }

    private float fromBoard(int pan) {
        return facing() == Direction.DOWN ? pan : -pan;
    }

    /** The pan the light's Pan box shows: where the head points, or with a sweep its centre. */
    public int boardPan() {
        return toBoard(pan.get() - sweep.offset());
    }

    /** Turns the head to {@code value} on the Pan box at once; a sweep then centres there. */
    public void setBoardPan(int value) {
        float centre = pan.get() - sweep.offset();
        pan.set(pan.get() + Mth.wrapDegrees(fromBoard(value) - centre));
        setChanged();
        if (level != null && !level.isClientSide) {
            sendData();
        }
    }

    /**
     * A head placed by a player on a floor or ceiling points the light away from them ({@code heading}, a
     * horizontal direction), as a light placed by itself does; on a wall it points up.
     */
    public void placedFacing(Direction heading) {
        if (facing().getAxis().isVertical()) {
            pan.set(fromBoard((int) heading.toYRot() - 180));
            setChanged();
        }
    }

    private float targetTilt() {
        return following ? followTilt : signal * TILT_PER_SIGNAL;
    }

    private float tiltRate() {
        return following ? followRate() : TILT_PER_TICK;
    }

    private float slew(float from, float to) {
        return from + Mth.clamp(to - from, -tiltRate(), tiltRate());
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        sweepBoard = new SweepBoard(this);
        behaviours.add(sweepBoard);
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide) {
            updateSignal();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level instanceof ServerLevel server) {
            follow(server);
        }
        if (level != null) {
            float step = following ? (float) Follow.panStep(pan.get(), followYaw, followRate()) : sweep.step(panStep(), arc());
            pan.tick(step, level.getGameTime());
        }
        prevTilt = tilt;
        tilt = slew(tilt, targetTilt());
        if (level != null) {
            tickedAt = level.getGameTime();
        }
    }

    /** Also true for copies that never tick (contraption render worlds, Ponder): they hold still. */
    private boolean tickedThisTick() {
        return TickPhase.ticked(level, tickedAt);
    }

    /** Pan angle (yaw in the mount frame) {@code partialTick} into the current tick. */
    public float yaw(float partialTick) {
        return pan.at(partialTick, nextPanStep(), level);
    }

    /** Tilt (elevation above the mount) {@code partialTick} into the current tick. */
    public float elevation(float partialTick) {
        if (!tickedThisTick()) {
            return Mth.lerp(partialTick, tilt, slew(tilt, targetTilt()));
        }
        return Mth.lerp(partialTick, prevTilt, tilt);
    }

    /** True while the head follows a radar network's selected contact. */
    public boolean following() {
        return following;
    }

    /** True while the light on top moves: the shaft turns or the tilt is still slewing. */
    public boolean turning() {
        return getSpeed() != 0 || (tilt != targetTilt() && tiltRate() > 0);
    }

    /**
     * Server: finds the angles toward the contact the linked radar network has selected, from the light's block, and
     * sends them to clients when they moved or the contact came or went.
     */
    private void follow(ServerLevel server) {
        float[] angles = radarNetwork == null ? null : followAngles(server, radarNetwork);
        boolean was = following;
        following = angles != null;
        if (following) {
            followYaw = angles[0];
            followTilt = angles[1];
        }
        if (following != was || following && (Math.abs(Follow.wrap(followYaw - sentYaw)) > FOLLOW_RESEND
                || Math.abs(followTilt - sentTilt) > FOLLOW_RESEND)) {
            sentYaw = followYaw;
            sentTilt = followTilt;
            sendData();
        }
    }

    /** Game tests only: a linked head follows {@code point} instead of the radar's selected contact; null clears it. */
    public void setTestContact(@Nullable Vec3 point) {
        testContact = point;
    }

    /** {yaw, tilt} toward the selected contact, or null: none, or out of reach of a head on a vehicle. */
    private float @Nullable [] followAngles(ServerLevel server, BlockPos filterer) {
        Vec3 contact = testContact != null ? testContact : Radars.selectedContact(server, filterer);
        if (contact == null) {
            return null;
        }
        if (SableHost.onVehicle(server, worldPosition)) {
            // This head's coordinates are the vehicle's: bring the contact into them
            contact = SableHost.intoVehicle(server, worldPosition, contact);
            if (contact == null) {
                return null;
            }
        }
        Direction facing = facing();
        Vec3 from = Vec3.atCenterOf(worldPosition.relative(facing));
        double[] angles = Follow.angles(facing.getStepX(), facing.getStepY(), facing.getStepZ(),
                contact.x - from.x, contact.y - from.y, contact.z - from.z);
        return angles == null ? null : new float[] {(float) angles[0], (float) angles[1]};
    }

    /** The radar network's Network Filterer this head is linked to, or null. */
    @Nullable
    public BlockPos radarNetwork() {
        return radarNetwork;
    }

    /** Links the head to the radar network whose Network Filterer is at {@code filterer}; null unlinks (server). */
    public void linkRadarNetwork(@Nullable BlockPos filterer) {
        radarNetwork = filterer == null ? null : filterer.immutable();
        setChanged();
        if (level != null && !level.isClientSide) {
            sendData();
        }
    }

    public int signal() {
        return signal;
    }

    /** Reads the redstone around the head (server). */
    public void updateSignal() {
        if (level == null || level.isClientSide) {
            return;
        }
        int next = level.getBestNeighborSignal(worldPosition);
        if (next != signal) {
            signal = next;
            setChanged();
            sendData();
        }
    }

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        // Let clients start from the server's angle
        if (level != null && !level.isClientSide) {
            sendData();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        LightGoggles.title(tooltip, getBlockState().getBlock().getName());
        LightGoggles.line(tooltip, "pan_tilt", ChatFormatting.AQUA, Math.floorMod(toBoard(yaw(0)), 360),
                Math.round(elevation(0)));
        LightGoggles.line(tooltip, "tilt_signal", ChatFormatting.RED, signal, Math.round(targetTilt()));
        LightGoggles.line(tooltip, "sweep", ChatFormatting.AQUA, SweepBoard.named(sweepBoard.getValue()));
        if (radarNetwork != null) {
            if (!following) {
                LightGoggles.line(tooltip, "radar_none", ChatFormatting.GOLD);
            } else if (getSpeed() == 0) {
                LightGoggles.line(tooltip, "radar_still", ChatFormatting.GOLD);
            } else {
                LightGoggles.line(tooltip, "radar", ChatFormatting.AQUA);
            }
        }
        if (isPlayerSneaking) {
            LightGoggles.hint(tooltip, "pan_tilt");
            LightGoggles.hint(tooltip, "sweep");
            if (radarNetwork != null) {
                LightGoggles.hint(tooltip, "radar_unlink");
            } else if (Radars.loaded()) {
                LightGoggles.hint(tooltip, "radar_link");
            }
            LightGoggles.hint(tooltip, "clipboard");
        }
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putFloat("Pan", pan.get());
        tag.putFloat("SweepOffset", sweep.offset());
        tag.putInt("SweepDirection", sweep.direction());
        tag.putFloat("Tilt", tilt);
        tag.putInt("Signal", signal);
        if (radarNetwork != null) {
            tag.putLong("RadarNetwork", radarNetwork.asLong());
        }
        if (following) {
            tag.putFloat("FollowYaw", followYaw);
            tag.putFloat("FollowTilt", followTilt);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        pan.set(tag.getFloat("Pan"));
        sweep.set(tag.getFloat("SweepOffset"), tag.getInt("SweepDirection"));
        tilt = tag.getFloat("Tilt");
        signal = tag.getInt("Signal");
        prevTilt = tilt;
        radarNetwork = tag.contains("RadarNetwork") ? BlockPos.of(tag.getLong("RadarNetwork")) : null;
        following = tag.contains("FollowYaw");
        followYaw = tag.getFloat("FollowYaw");
        followTilt = tag.getFloat("FollowTilt");
    }
}
