package com.goldskinmc.lightworks.content.beacon;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.beam.Aim;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.FocusedLight;
import com.goldskinmc.lightworks.content.LensGlide;
import com.goldskinmc.lightworks.content.LightClipboard;
import com.goldskinmc.lightworks.content.LightGoggles;
import com.goldskinmc.lightworks.content.LightPower;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.content.SpinAngle;
import com.goldskinmc.lightworks.content.directional.FocusBoard;
import com.goldskinmc.lightworks.content.directional.LensFitting;
import com.goldskinmc.lightworks.debug.Timer;
import com.goldskinmc.lightworks.host.BeamPose;
import com.goldskinmc.lightworks.host.SableHost;
import com.goldskinmc.lightworks.light.BeamLightOwner;
import com.goldskinmc.lightworks.light.BeamSource;
import com.goldskinmc.lightworks.light.BeamSensors;
import com.goldskinmc.lightworks.light.BeamTrace;
import com.goldskinmc.lightworks.light.ClientBeam;
import com.goldskinmc.lightworks.light.ClientBeams;
import com.goldskinmc.lightworks.light.ServerBeamLight;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Two opposite beams on a rotor turned by a shaft, level with the mount. While the rotor turns the beams
 * are moving lights (client dynamic light and cosmetic beam, re-traced every tick); stopped, each lights
 * where it lands through a server light block, like a fixed Searchlight.
 */
public class RotatingBeaconBlockEntity extends KineticBlockEntity
        implements BeamLightOwner, ClipboardCloneable, LightPower.Powered, FocusedLight {
    static final String ANGLE = "Angle";
    /** Beams leave the rotor level with the mount. */
    static final float ELEVATION = 0;
    private static final int RETRACE_INTERVAL_TICKS = 5;

    /**
     * On a contraption's copy: the world's light where the block is now, dynamic light included, handed over by the
     * movement behaviour for the Flywheel body ({@code BodyLight}); -1 until then. Flywheel lights a contraption's
     * instances from the light engine alone.
     */
    private volatile int contraptionLight = -1;

    public int contraptionLight() {
        return contraptionLight;
    }

    public void setContraptionLight(int light) {
        contraptionLight = light;
    }

    private final LightType type = LightType.ROTATING_BEACON;
    /** The cone both beams have now: the type's own, or as a fitted lens focuses it. */
    private ConeFalloff shape = BeamTrace.capped(Objects.requireNonNull(type.beam()));
    private final LightState state = new LightState();
    /** Client: how far the fitted lens is drawn slid out (it glides to its focus). */
    private final LensGlide glide = new LensGlide();
    /** Whether a lens was fitted when the beams were last traced; a change traces them again at once. */
    @Nullable
    private Boolean tracedLens;
    private boolean retraceDue;
    private final LightPower power = new LightPower(type, this);
    private final SpinAngle rotor = new SpinAngle();
    private final Beam[] beams = {new Beam(0), new Beam(180)};
    private int lazyTicks;

    public RotatingBeaconBlockEntity(BlockEntityType<?> blockEntityType, BlockPos pos, BlockState blockState) {
        super(blockEntityType, pos, blockState);
        // Re-traced on a tick of its own, not with every beacon placed or loaded beside it
        lazyTicks = ServerBeamLight.phase(pos, RETRACE_INTERVAL_TICKS);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        behaviours.add(new FocusBoard(this, new BaseFocusBox()));
    }

    public LightType lightType() {
        return type;
    }

    public LightState lightState() {
        return state;
    }

    @Override
    public LightPower power() {
        return power;
    }

    public Direction facing() {
        return getBlockState().getValue(RotatingBeaconBlock.FACING);
    }

    /** Degrees the rotor turns this tick; signed so it turns the same way as the shaft driving it. */
    float step() {
        float step = getSpeed() * SpinAngle.DEGREES_PER_RPM_TICK;
        return facing().getAxisDirection() == Direction.AxisDirection.POSITIVE ? step : -step;
    }

    /** Rotor angle {@code partialTick} into the current tick. */
    public float angle(float partialTick) {
        return rotor.at(partialTick, step(), level);
    }

    public boolean turning() {
        return getSpeed() != 0;
    }

    Beam[] beams() {
        return beams;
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
        if (level == null) {
            return;
        }
        rotor.tick(step(), level.getGameTime());
        long start = Timer.start();
        refreshShape();
        if (level.isClientSide) {
            glide.tick(state);
        }
        boolean retrace = ++lazyTicks >= RETRACE_INTERVAL_TICKS || retraceDue;
        retraceDue = false;
        if (retrace) {
            lazyTicks = 0;
            if (!level.isClientSide) {
                refreshBrightness();
                power.checkOffered(level, worldPosition);
            }
        }
        if (!level.isClientSide && power.tick(level, worldPosition, state, true)) {
            setChanged();
            sendData();
        }
        for (Beam beam : beams) {
            beam.update(retrace);
        }
        (level.isClientSide ? Timer.CLIENT_BLOCK : Timer.SERVER_BLOCK).stop(start);
    }

    /** The cone both beams have now. */
    public ConeFalloff beamShape() {
        return shape;
    }

    /** Follows the lens's focus: the server's light, sensors and the client beams all use this cone. */
    private void refreshShape() {
        Boolean lens = state.lens();
        if (!lens.equals(tracedLens)) {
            tracedLens = lens;
            retraceDue = true;
        }
        ConeFalloff next = Objects.requireNonNull(state.shape(type));
        if (next != shape) {
            shape = next;
            for (Beam beam : beams) {
                beam.clientBeam.setShape(next);
            }
            // Trace again now: until the next periodic trace the beams were drawn and lit with the old cone
            retraceDue = true;
        }
    }

    @Override
    public void setLens(boolean fitted, int focus) {
        state.setLens(fitted);
        state.setFocus(focus);
        refreshShape();
        setChanged();
        sendData();
    }

    @Override
    public long focusWidth(int step) {
        return Math.round(2 * type.beam().coreDegrees() * Focus.scale(step));
    }

    @Override
    public int fullLightReach() {
        return (int) Math.floor(Focus.reach(type.beam(), state.focusStep(), 15, LightworksConfig.maxBeamRange()));
    }

    /** Client: how far the fitted lens is drawn slid out at this frame, in blocks; -1 without one. */
    public float lensSlide(float partialTick) {
        return glide.slide(state, partialTick);
    }

    /** Client: true while the fitted lens glides to a new focus. */
    public boolean lensGliding() {
        return glide.gliding();
    }

    /** Broken (not moved onto a contraption): a fitted lens drops. */
    @Override
    public void destroy() {
        super.destroy();
        if (level != null) {
            LensFitting.drop(level, worldPosition, this);
        }
    }

    /** Reads the redstone around the beacon (server). */
    public void updateSignal() {
        if (level == null || level.isClientSide) {
            return;
        }
        int signal = level.getBestNeighborSignal(worldPosition);
        if (signal != state.signal()) {
            state.setSignal(signal);
            setChanged();
        }
        refreshBrightness();
    }

    private void refreshBrightness() {
        int brightness = LightworksConfig.brightnessFor(state.signal());
        if (brightness != state.redstoneBrightness()) {
            state.setBrightness(brightness);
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
    public boolean ownsBeamLight(BlockPos pos) {
        for (Beam beam : beams) {
            if (beam.serverLight.owns(pos)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void remove() {
        super.remove();
        if (level != null && !level.isClientSide) {
            for (Beam beam : beams) {
                beam.serverLight.clear(level);
            }
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide && ClientBeams.isRealWorld(level)) {
            for (Beam beam : beams) {
                ClientBeams.add(beam);
            }
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        if (level != null && level.isClientSide) {
            for (Beam beam : beams) {
                ClientBeams.remove(beam);
            }
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        LightGoggles.title(tooltip, getBlockState().getBlock().getName());
        LightGoggles.brightness(tooltip, state);
        LightGoggles.power(tooltip, state, power, level, worldPosition);
        LightGoggles.housing(tooltip, getBlockState());
        if (state.lens()) {
            LightGoggles.line(tooltip, "focus", ChatFormatting.AQUA, focusWidth(state.focusStep()));
            LightGoggles.line(tooltip, "reach", ChatFormatting.AQUA, fullLightReach());
        }
        if (isPlayerSneaking) {
            LightGoggles.hint(tooltip, "beacon");
            LightGoggles.hint(tooltip, "dye");
            LightGoggles.hint(tooltip, "clipboard");
        }
        return true;
    }

    @Override
    public String getClipboardKey() {
        return LightClipboard.KEY;
    }

    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        LightClipboard.writeColour(tag, state);
        if (state.lens()) {
            tag.putInt(LightClipboard.FOCUS, state.focus());
        }
        return true;
    }

    @Override
    public boolean readFromClipboard(HolderLookup.Provider registries, CompoundTag tag, Player player, Direction side,
            boolean simulate) {
        if (!LightClipboard.hasColour(tag)) {
            return false;
        }
        if (simulate) {
            return true;
        }
        boolean pasted = LightClipboard.readColour(tag, state, player);
        // Only onto a lens already fitted: the Clipboard sets a focus, it does not hand out lenses
        if (tag.contains(LightClipboard.FOCUS) && state.lens()) {
            setLens(true, Mth.clamp(tag.getInt(LightClipboard.FOCUS), 0, Focus.STEPS - 1));
            pasted = true;
        }
        notifyUpdate();
        return pasted;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        state.write(tag);
        power.write(tag);
        tag.putFloat(ANGLE, rotor.get());
        if (!clientPacket) {
            beams[0].serverLight.save(tag);
            beams[1].serverLight.save(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        state.read(tag);
        refreshShape();
        power.read(tag);
        rotor.set(tag.getFloat(ANGLE));
        if (!clientPacket) {
            beams[0].serverLight.load(tag);
            beams[1].serverLight.load(tag);
        }
    }

    /** One of the two beams: {@code offset} degrees round the rotor from the first. */
    final class Beam implements BeamSource {
        final float offset;
        final ServerBeamLight serverLight;
        final ClientBeam clientBeam = new ClientBeam(shape, (float) type.lensHalf());
        @Nullable
        private Vec3 tracedDirection;
        private int tracedBrightness = -1;
        private int tracedTint = -1;
        private boolean tracedMoving;

        Beam(float offset) {
            this.offset = offset;
            this.serverLight = new ServerBeamLight(offset == 0 ? "BeamLight" : "BeamLight2");
        }

        Vec3 direction(float partialTick) {
            Direction f = facing();
            double[] d = Aim.direction(f.getStepX(), f.getStepY(), f.getStepZ(), angle(partialTick) + offset, ELEVATION);
            return new Vec3(d[0], d[1], d[2]);
        }

        Vec3 origin(float partialTick) {
            return Vec3.atCenterOf(worldPosition).add(direction(partialTick).scale(type.lensDistance()));
        }

        private BeamPose moving(BeamPose pose) {
            return pose.moving() || !turning() ? pose : new BeamPose(pose.origin(), pose.direction(), true);
        }

        @Override
        public BeamPose tickBeam() {
            return moving(SableHost.toWorld(level, worldPosition, origin(0), direction(0)));
        }

        @Override
        public BeamPose renderBeam(float partialTick) {
            return moving(SableHost.toWorldForRender(worldPosition, origin(partialTick), direction(partialTick),
                    partialTick));
        }

        @Override
        public ClientBeam beam() {
            return clientBeam;
        }

        @Override
        public boolean isGone() {
            return isRemoved() || level == null;
        }

        void update(boolean retraceDue) {
            BeamPose beam = tickBeam();
            int brightness = state.brightness();
            int tint = state.colour() == null ? -1 : state.rgb(type);
            boolean changed = !beam.direction().equals(tracedDirection) || brightness != tracedBrightness
                    || beam.moving() != tracedMoving || tint != tracedTint;
            if (!level.isClientSide && brightness > 0
                    && BeamSensors.anyWithin(level, beam.origin(), BeamTrace.range(shape))) {
                BeamSensors.shine(level, this, beam, shape, type.lensHalf(), brightness, state.colour());
            }
            if (!beam.moving() && !retraceDue && !changed) {
                return;
            }
            if (level.isClientSide) {
                clientBeam.update(level, beam, beam.moving() ? renderBeam(0.5f) : beam, brightness, tint);
            } else if (LightworksConfig.serverLightBlocks() && !beam.moving()) {
                serverLight.update(level, worldPosition, beam.origin(), beam.direction(), shape, type.lensHalf(),
                        BeamTrace.range(shape), type.rays(), brightness);
            } else {
                serverLight.clear(level);
            }
            tracedDirection = beam.direction();
            tracedBrightness = brightness;
            tracedTint = tint;
            tracedMoving = beam.moving();
        }
    }
}
