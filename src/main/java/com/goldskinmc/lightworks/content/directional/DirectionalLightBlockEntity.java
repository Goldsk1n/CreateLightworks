package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.beam.Aim;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.beam.PanTilt;
import com.goldskinmc.lightworks.content.LightState;
import com.goldskinmc.lightworks.compat.DynamicLights;
import com.goldskinmc.lightworks.content.LightClipboard;
import com.goldskinmc.lightworks.content.LightGoggles;
import com.goldskinmc.lightworks.content.LightPower;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.content.MovingBeam;
import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlockEntity;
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
import com.simibubi.create.api.contraption.transformable.TransformableBlockEntity;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.equipment.clipboard.ClipboardCloneable;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A placed Searchlight, Floodlight or Headlight, also when it rides a Sable vehicle (where its position
 * is in plot coordinates and {@link SableHost} maps the beam to the world). A fixed light re-traces its
 * beam when re-aimed, dimmed, or every few ticks to notice blocks placed in its path, and lights the hit
 * through a server light block and the client dynamic light. On a vehicle it re-traces every tick on the
 * client only. On a turning Pan-Tilt Head it is a moving light too, aimed by the head instead of by its
 * own aim.
 */
public class DirectionalLightBlockEntity extends SmartBlockEntity
        implements BeamLightOwner, BeamSource, TransformableBlockEntity, IHaveGoggleInformation, ClipboardCloneable,
        LightPower.Powered {
    /** Head angles written for contraption copies, which cannot see the head. */
    static final String HEAD_YAW = "HeadYaw";
    static final String HEAD_ELEVATION = "HeadElevation";
    /** The values last set on the Pan and Tilt boards, kept because a wall light's aim rounds them. */
    private static final String BOARD_PAN = "BoardPan";
    private static final String BOARD_TILT = "BoardTilt";
    private static final String CLIPBOARD_PAN = "Pan";
    private static final String CLIPBOARD_TILT = "Tilt";
    private static final String CLIPBOARD_FOCUS = "Focus";
    private static final String CLIPBOARD_FOCUS_BY_REDSTONE = "FocusByRedstone";
    /** How often the beam is re-traced to notice blocks placed or removed in its path. */
    private static final int RETRACE_INTERVAL_TICKS = 5;


    private final LightType type;
    private ConeFalloff shape;
    private final LightState state = new LightState();
    private final LightPower power;
    private final ServerBeamLight serverLight = new ServerBeamLight();
    /** Client only: the dynamic light that follows this beam's spot. */
    private final ClientBeam clientBeam;
    @Nullable
    private Vec3 tracedDirection;
    private int tracedBrightness = -1;
    private int tracedTint = -1;
    private boolean tracedMoving;
    private boolean retraceDue = true;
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

    /** Times the beam was traced ({@link #traceCount}), and whether a lens was fitted when it was last traced. */
    private int traces;
    @Nullable
    private Boolean tracedLens;
    /**
     * The head's angles as of the last tick, or null when not on a head. Saving reads this rather than the
     * head: a chunk can be saved while its neighbours unload, and looking at them then waits forever.
     */
    @Nullable
    private float[] headAngles;
    /** Client: how far the fitted lens is drawn slid out, last tick and this tick (it glides to its focus); NaN at first. */
    private float shownSlide = Float.NaN, lastShownSlide = Float.NaN;
    /** Headlight on a Sable vehicle, client only: last seen moving the way it points. */
    private boolean leading = true;
    /** The Pan and Tilt boards' last values, or null; used while they still give the stored aim. */
    @Nullable
    private PanTilt board;

    public DirectionalLightBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState blockState) {
        super(type, pos, blockState);
        this.type = blockState.getBlock() instanceof DirectionalLightBlock block ? block.lightType() : LightType.SEARCHLIGHT;
        this.shape = BeamTrace.capped(Objects.requireNonNull(this.type.beam()));
        this.clientBeam = new ClientBeam(shape, (float) this.type.lensHalf());
        this.power = new LightPower(this.type, this);
        setLazyTickRate(RETRACE_INTERVAL_TICKS);
        // Re-traced on a tick of its own, not with every light placed or loaded beside it
        lazyTickCounter = ServerBeamLight.phase(pos, RETRACE_INTERVAL_TICKS);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        // First, so a click on the lens finds its box before a side box
        behaviours.add(new FocusBoard(this));
        behaviours.add(new AimBoard(this, true));
        behaviours.add(new AimBoard(this, false));
    }

    public LightType lightType() {
        return type;
    }

    /** Broken (not moved onto a contraption, whose assembly takes the block entity away first): a fitted lens drops. */
    @Override
    public void destroy() {
        super.destroy();
        if (level != null) {
            LensFitting.drop(level, worldPosition, this);
        }
    }

    /** The cone the beam has now: the type's own, or as a fitted lens focuses it. */
    public ConeFalloff beamShape() {
        return shape;
    }

    /** How far in front of the block's centre the beam starts: the light's lens, or a fitted lens's glass. */
    public double lensDistance() {
        return state.lensDistance(type);
    }

    /** How wide the beam's core is at focus {@code step}, in whole degrees, as the Focus box shows it. */
    public long focusWidth(int step) {
        return Math.round(2 * type.beam().coreDegrees() * Focus.scale(step));
    }

    /** How far the beam's centre keeps full light (15) at its focus now, in whole blocks ({@link Focus#reach}). */
    public int fullLightReach() {
        return (int) Math.floor(Focus.reach(type.beam(), state.focusStep(), 15, LightworksConfig.maxBeamRange()));
    }

    /**
     * Client: how far a fitted lens is drawn slid out at this frame, in blocks, gliding over a few ticks when the focus
     * changes; -1 without a lens. Copies drawn inside a contraption, which do not tick, show the focus as it is.
     */
    public float lensSlide(float partialTick) {
        if (!state.lens()) {
            return -1;
        }
        float target = (float) Focus.slide(state.focusStep());
        if (Float.isNaN(shownSlide)) {
            return target;
        }
        return lastShownSlide + (shownSlide - lastShownSlide) * partialTick;
    }

    /** Client: true while a fitted lens glides to a new focus, so its drawing moves between ticks. */
    public boolean lensGliding() {
        return !Float.isNaN(shownSlide) && shownSlide != lastShownSlide;
    }

    /** The beam's start for drawing: the light's own lens, as {@link #lensDistance()}. */
    public double renderLensDistance(float partialTick) {
        return lensDistance();
    }

    /** Client: how far a fitted lens's glass is in front of the block centre this frame; the own lens without one. */
    public double glassDistance(float partialTick) {
        float slide = lensSlide(partialTick);
        return type.lensDistance() + (slide < 0 ? 0 : Focus.GLASS_AHEAD + slide);
    }

    private void glideLens() {
        float target = state.lens() ? (float) Focus.slide(state.focusStep()) : 0;
        if (Float.isNaN(shownSlide)) {
            shownSlide = target;
        }
        lastShownSlide = shownSlide;
        // The whole travel in about 8 ticks
        float step = (float) Focus.SLIDE / 8;
        shownSlide += Math.max(-step, Math.min(step, target - shownSlide));
    }

    /**
     * Fits or takes off a lens and sets its focus box: {@code focus} 0 (widest) to 15 (narrowest), {@code byRedstone}
     * to let the signal focus the light instead. Server; clients follow through the block entity's data.
     */
    public void setLens(boolean fitted, int focus, boolean byRedstone) {
        state.setLens(fitted);
        state.setFocus(focus);
        state.setFocusByRedstone(byRedstone);
        refreshShape();
        setChanged();
        if (level != null && !level.isClientSide) {
            refreshBrightness();
            sendData();
        }
    }

    public LightState lightState() {
        return state;
    }

    @Override
    public LightPower power() {
        return power;
    }

    /** The side the light is mounted on: its aim is relative to this. */
    public Direction mountFacing() {
        return getBlockState().getValue(DirectionalLightBlock.FACING);
    }

    public Aim aim() {
        return state.aim();
    }

    /** Sets the aim; true if it changed. The server syncs it to clients. */
    public boolean setAim(Aim aim) {
        if (aim.equals(state.aim())) {
            return false;
        }
        state.setAim(aim);
        setChanged();
        if (level != null && !level.isClientSide) {
            sendData();
        }
        return true;
    }

    /** Aims the beam along {@code look} (a world direction), mirrored out of the mount if it points into it. */
    public boolean aimAlong(Vec3 look) {
        Direction facing = mountFacing();
        return setAim(Aim.fromDirection(facing.getStepX(), facing.getStepY(), facing.getStepZ(), look.x, look.y, look.z));
    }

    /** The aim as the Pan and Tilt boards show it. */
    public PanTilt panTilt() {
        Direction f = mountFacing();
        if (board != null && board.matches(f.getStepX(), f.getStepY(), f.getStepZ(), state.aim())) {
            return board;
        }
        return PanTilt.of(f.getStepX(), f.getStepY(), f.getStepZ(), state.aim());
    }

    /** Aims the light from board values, limited to what its mount allows. The server syncs it to clients. */
    public void setPanTilt(PanTilt value) {
        Direction f = mountFacing();
        PanTilt limited = value.clamp(f.getStepY());
        boolean boardChanged = !limited.equals(board);
        board = limited;
        if (!setAim(limited.toAim(f.getStepX(), f.getStepY(), f.getStepZ())) && boardChanged) {
            // Pan moved while the light points straight up or down: same beam, new board value
            setChanged();
            if (level != null && !level.isClientSide) {
                sendData();
            }
        }
    }

    /**
     * The aim a newly placed light starts with: level, and on a floor or ceiling turned the way the
     * player faces ({@code heading}, a horizontal direction); on a wall straight out.
     */
    public void aimLevel(Direction heading) {
        setPanTilt(mountFacing().getAxis().isVertical() ? new PanTilt((int) heading.toYRot() - 180, 0) : PanTilt.LEVEL);
    }

    /** The Pan-Tilt Head this light is mounted on, or null. */
    public @Nullable PanTiltHeadBlockEntity head() {
        if (level == null) {
            return null;
        }
        Direction facing = mountFacing();
        BlockPos below = worldPosition.relative(facing.getOpposite());
        if (!level.isLoaded(below)) {
            return null;
        }
        return level.getBlockEntity(below) instanceof PanTiltHeadBlockEntity head && head.facing() == facing ? head : null;
    }

    /** True while a Pan-Tilt Head turns this light: then it is a moving light. */
    public boolean turnedByHead() {
        PanTiltHeadBlockEntity head = head();
        return head != null && head.turning();
    }

    /**
     * {yaw, elevation} in degrees that the beam points at, {@code partialTick} into the current tick:
     * from the Pan-Tilt Head under the light, or the light's own aim.
     */
    public float[] aimAngles(float partialTick) {
        PanTiltHeadBlockEntity head = head();
        if (head != null) {
            return new float[] {head.yaw(partialTick), head.elevation(partialTick)};
        }
        return new float[] {state.aim().yaw(), state.aim().elevation()};
    }

    /** Unit vector the beam points along, in the same coordinates as {@link #beamOrigin()}. */
    public Vec3 beamDirection() {
        return beamDirection(0);
    }

    public Vec3 beamDirection(float partialTick) {
        float[] angles = aimAngles(partialTick);
        return direction(mountFacing(), angles[0], angles[1]);
    }

    /**
     * Centre of the lens, in this block entity's level coordinates. On a Sable vehicle these are plot
     * coordinates, not world coordinates.
     */
    public Vec3 beamOrigin() {
        return beamOrigin(0);
    }

    public Vec3 beamOrigin(float partialTick) {
        return Vec3.atCenterOf(worldPosition).add(beamDirection(partialTick).scale(lensDistance()));
    }

    static Vec3 direction(Direction facing, Aim aim) {
        return direction(facing, aim.yaw(), aim.elevation());
    }

    static Vec3 direction(Direction facing, double yaw, double elevation) {
        double[] d = Aim.direction(facing.getStepX(), facing.getStepY(), facing.getStepZ(), yaw, elevation);
        return new Vec3(d[0], d[1], d[2]);
    }

    /**
     * Brightness the light shows now, 0 (off) to 15. A Headlight without a redstone signal on a Sable
     * vehicle is dark while it trails (any signal overrides that, like on contraptions).
     */
    public int brightness() {
        return leading ? state.brightness() : 0;
    }

    /** Client: watches the vehicle's motion along the beam, like a Headlight on a contraption. */
    private void followMotion() {
        if (!type.followsMotion() || state.signal() != 0) {
            leading = true;
            return;
        }
        Vec3 velocity = SableHost.velocity(level, worldPosition);
        if (velocity == null) {
            leading = true;
            return;
        }
        double along = velocity.dot(tickBeam().direction());
        if (Math.abs(along) > MovingBeam.MIN_MOTION) {
            leading = along > 0;
        }
    }

    /** Light level the beam leaves where it lands, from the beam shape, the distance and the brightness. */
    public int lightLevelAt(BeamTrace.Hit hit) {
        if (!hit.hitBlock()) {
            return 0;
        }
        return lightLevel(shape.onAxis(hit.distance()));
    }

    private int lightLevel(double lightAtFullBrightness) {
        return Mth.clamp((int) Math.round(lightAtFullBrightness * brightness() / 15.0), 0, 15);
    }

    /** The beam in world coordinates, following the vehicle when this light is on one. */
    @Override
    public BeamPose tickBeam() {
        return movingWithHead(SableHost.toWorld(level, worldPosition, beamOrigin(), beamDirection()));
    }

    @Override
    public BeamPose renderBeam(float partialTick) {
        return movingWithHead(SableHost.toWorldForRender(worldPosition, beamOrigin(partialTick),
                beamDirection(partialTick), partialTick));
    }

    private BeamPose movingWithHead(BeamPose pose) {
        return pose.moving() || !turnedByHead() ? pose : new BeamPose(pose.origin(), pose.direction(), true);
    }

    @Override
    public ClientBeam beam() {
        return clientBeam;
    }

    @Override
    public boolean isGone() {
        return isRemoved() || level == null;
    }

    @Override
    public void initialize() {
        super.initialize();
        if (level != null && !level.isClientSide) {
            updateSignal();
            updateMount();
        }
    }

    /** Placed by a contraption, a schematic or a command, nothing told the block what it stands on. */
    private void updateMount() {
        BlockState block = getBlockState();
        Direction facing = mountFacing();
        BlockPos below = worldPosition.relative(facing.getOpposite());
        if (level.isLoaded(below)) {
            boolean onHead = DirectionalLightBlock.isHeadFor(facing, level.getBlockState(below));
            if (block.getValue(DirectionalLightBlock.ON_HEAD) != onHead) {
                level.setBlock(worldPosition, block.setValue(DirectionalLightBlock.ON_HEAD, onHead), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) {
            return;
        }
        long start = Timer.start();
        headAngles = head() == null ? null : aimAngles(0);
        refreshShape();
        if (level.isClientSide) {
            followMotion();
            glideLens();
        } else if (power.tick(level, worldPosition, state, true)) {
            setChanged();
            sendData();
        }
        updateBeam();
        (level.isClientSide ? Timer.CLIENT_BLOCK : Timer.SERVER_BLOCK).stop(start);
    }

    private void updateBeam() {
        BeamPose beam = tickBeam();
        int brightness = brightness();
        int tint = lightState().colour() == null ? -1 : lightState().rgb(lightType());
        boolean changed = !beam.direction().equals(tracedDirection) || brightness != tracedBrightness
                || beam.moving() != tracedMoving || tint != tracedTint;
        // Beam Sensors in reach are told every tick, still or moving (one check each, and none without a sensor)
        if (!level.isClientSide && brightness > 0 && BeamSensors.anyWithin(level, beam.origin(), BeamTrace.range(shape))) {
            BeamSensors.shine(level, this, beam, shape, type.lensHalf(), brightness, lightState().colour());
        }
        // On a vehicle the beam moves every tick; a fixed one is re-traced when it changes or periodically
        if (!beam.moving() && !retraceDue && !changed) {
            return;
        }
        if (level.isClientSide) {
            clientBeam.update(level, beam, beam.moving() ? renderBeam(0.5f) : beam, brightness, tint);
        } else if (LightworksConfig.serverLightBlocks() && !beam.moving()) {
            serverLight.update(level, worldPosition, beam.origin(), beam.direction(), shape, type.lensHalf(),
                    BeamTrace.range(shape), type.rays(), brightness);
        } else {
            // Light blocks cannot keep up with a moving vehicle: vehicles rely on the client dynamic light
            serverLight.clear(level);
        }
        tracedDirection = beam.direction();
        tracedBrightness = brightness;
        tracedTint = tint;
        tracedMoving = beam.moving();
        retraceDue = false;
        traces++;
    }

    /** How many times this light has traced its beam on this side since it loaded: for the game tests. */
    public int traceCount() {
        return traces;
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        retraceDue = true;
        if (level != null && !level.isClientSide) {
            // Picks up a changed invertRedstone setting
            refreshBrightness();
            power.checkOffered(level, worldPosition);
        }
    }

    /** Reads the redstone around the light (server). */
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

    /** Follows the lens's focus: the server's light, sensors and the client beam all use this cone. */
    private void refreshShape() {
        ConeFalloff next = state.shape(type);
        Boolean lens = state.lens();
        if (!lens.equals(tracedLens)) {
            // A lens fitted or taken off: the player expects the light to answer at once, even at the plain focus
            tracedLens = lens;
            retraceDue = true;
        }
        if (next != shape) {
            shape = next;
            clientBeam.setShape(next);
            // A new focus changes every ray but the centre's and moves the lens: trace again now, or until the next
            // periodic trace the beam was drawn with the old cone's ray lengths (lower rays that had met the ground
            // stopping in the air, a milky patch over it: owner, Dec 6) and the server kept the old cone's light blocks
            retraceDue = true;
        }
    }

    private void refreshBrightness() {
        // A signal that focuses the light does not dim it as well: it shines at full brightness
        int brightness = state.signalFocuses() ? 15 : LightworksConfig.brightnessFor(state.signal());
        if (brightness != state.redstoneBrightness()) {
            state.setBrightness(brightness);
            setChanged();
            sendData();
        }
    }

    @Override
    public boolean ownsBeamLight(BlockPos pos) {
        return serverLight.owns(pos);
    }

    /** Block destroyed, replaced or picked up by a contraption: take the light with it. */
    @Override
    public void remove() {
        super.remove();
        if (level != null && !level.isClientSide) {
            serverLight.clear(level);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide && ClientBeams.isRealWorld(level)) {
            ClientBeams.add(this);
            retraceDue = true;
        }
    }

    /** SmartBlockEntity calls this when the block is removed and when its chunk unloads. */
    @Override
    public void invalidate() {
        super.invalidate();
        // ClientBeams is client-only: never load it on a dedicated server
        if (level != null && level.isClientSide) {
            ClientBeams.remove(this);
        }
    }

    /**
     * Placed back by a contraption that turned or was mirrored: the block state has already turned, and
     * the aim (relative to the mount) is turned with it so the beam keeps pointing the same way on the block.
     */
    @Override
    public void transform(BlockEntity blockEntity, StructureTransform transform) {
        Direction now = mountFacing();
        Vec3 normal = Vec3.atLowerCornerOf(now.getNormal());
        // unapplyWithoutOffset turns about the block centre; shift so it turns the bare vector
        Vec3 centre = new Vec3(0.5, 0.5, 0.5);
        Vec3 normalBefore = transform.unapplyWithoutOffset(normal.add(centre)).subtract(centre);
        Direction before = Direction.getNearest(normalBefore.x, normalBefore.y, normalBefore.z);
        Vec3 moved = transform.applyWithoutOffsetUncentered(direction(before, state.aim()));
        state.setAim(Aim.fromDirection(now.getStepX(), now.getStepY(), now.getStepZ(), moved.x, moved.y, moved.z));
        notifyUpdate();
    }

    /** Engineer's Goggles: state, aim and colour, and a warning when the beam can light nothing. Client side. */
    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        LightGoggles.title(tooltip, getBlockState().getBlock().getName());
        LightGoggles.brightness(tooltip, state);
        LightGoggles.power(tooltip, state, power, level, worldPosition);
        LightGoggles.housing(tooltip, getBlockState());
        if (state.lens()) {
            LightGoggles.line(tooltip, state.focusByRedstone() ? "focus_redstone" : "focus", ChatFormatting.AQUA,
                    focusWidth(state.focusStep()));
            LightGoggles.line(tooltip, "reach", ChatFormatting.AQUA, fullLightReach());
        }
        if (type.followsMotion()) {
            LightGoggles.line(tooltip, state.signal() == 0 ? "headlight_auto" : "headlight_manual", ChatFormatting.AQUA);
        }
        if (state.on() && brightness() > 0 && level != null) {
            if (!DynamicLights.present() && (tickBeam().moving() || !LightworksConfig.serverLightBlocks())) {
                LightGoggles.line(tooltip, tickBeam().moving() ? "moving_beam_only" : "no_light_path",
                        ChatFormatting.YELLOW);
            }
        }
        if (isPlayerSneaking) {
            LightGoggles.hint(tooltip, head() != null ? "on_head" : "aim");
            LightGoggles.hint(tooltip, "dye");
            LightGoggles.hint(tooltip, "clipboard");
            LightGoggles.hint(tooltip, LightworksConfig.invertRedstone() ? "redstone_inverted" : "redstone");
        }
        return true;
    }

    @Override
    public String getClipboardKey() {
        return LightClipboard.KEY;
    }

    /**
     * Colour and aim, as the Pan and Tilt boards show it: relative to the mount, so a row of lights ends up parallel.
     * With a lens fitted, its focus and whether redstone sets it too; the lens itself is never copied.
     */
    @Override
    public boolean writeToClipboard(HolderLookup.Provider registries, CompoundTag tag, Direction side) {
        LightClipboard.writeColour(tag, state);
        PanTilt aim = panTilt();
        tag.putInt(CLIPBOARD_PAN, aim.pan());
        tag.putInt(CLIPBOARD_TILT, aim.tilt());
        if (state.lens()) {
            tag.putInt(CLIPBOARD_FOCUS, state.focus());
            tag.putBoolean(CLIPBOARD_FOCUS_BY_REDSTONE, state.focusByRedstone());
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
        // Without the dye the rest still pastes: a row of lights should not stay crooked for want of it
        LightClipboard.readColour(tag, state, player);
        if (tag.contains(CLIPBOARD_TILT)) {
            setPanTilt(new PanTilt(tag.getInt(CLIPBOARD_PAN), tag.getInt(CLIPBOARD_TILT)));
        }
        // Only onto a lens already fitted: the Clipboard sets a focus, it does not hand out lenses
        if (tag.contains(CLIPBOARD_FOCUS) && state.lens()) {
            setLens(true, Mth.clamp(tag.getInt(CLIPBOARD_FOCUS), 0, Focus.STEPS - 1), tag.getBoolean(CLIPBOARD_FOCUS_BY_REDSTONE));
        }
        notifyUpdate();
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        state.write(tag);
        power.write(tag);
        if (board != null) {
            tag.putInt(BOARD_PAN, board.pan());
            tag.putInt(BOARD_TILT, board.tilt());
        }
        // In client packets too: Create syncs a contraption to clients with this block entity's update tag
        if (headAngles != null) {
            tag.putFloat(HEAD_YAW, headAngles[0]);
            tag.putFloat(HEAD_ELEVATION, headAngles[1]);
        }
        if (!clientPacket) {
            serverLight.save(tag);
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        state.read(tag);
        refreshShape();
        power.read(tag);
        board = tag.contains(BOARD_TILT) ? new PanTilt(tag.getInt(BOARD_PAN), tag.getInt(BOARD_TILT)) : null;
        if (!clientPacket) {
            serverLight.load(tag);
        }
    }
}
