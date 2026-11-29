package com.goldskinmc.lightworks.content;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.host.SableHost;
import com.goldskinmc.lightworks.registry.LightworksBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/**
 * Electric power for a placed light, with the server config {@code lightsNeedPower} on (off by default): a small FE
 * buffer that any energy mod's cables fill through NeoForge's energy capability, on any side, with no code for any one
 * mod. Each tick a lit light takes its type's cost ({@code power*} configs) scaled by its redstone brightness. While
 * its buffer pays for that the light is at full strength; once the buffer is empty and the supply (averaged over two
 * seconds) is short, the light dims to what the supply pays for ({@link LightState#powerShare()}, saved and synced,
 * so every path that reads the brightness follows it) and takes only that, so a weak supply gives a steady, dimmer
 * light rather than a blinking one. With nothing stored and nothing coming it goes dark at once. It is back at full
 * strength once the supply covers the cost, or once the buffer has filled to half. Lights on Sable vehicles, and copies
 * on contraptions and trains, need none: no cable reaches a moving block reliably, and lights that keep working on
 * vehicles are the mod's point. With the config off the capability is not offered at all, so cables do not connect to
 * lights in worlds that do not use this.
 */
public final class LightPower implements IEnergyStorage {
    /** A block entity with a power buffer. */
    public interface Powered {
        LightPower power();
    }

    private static final String ENERGY = "Energy";
    /** Ticks of running at full brightness a full buffer holds. */
    private static final int BUFFER_TICKS = 200;
    private static final int MIN_CAPACITY = 1000;
    /** Ticks over which the supply is counted; the share is decided at the end of each, from the last two. */
    private static final int WINDOW_TICKS = 20;
    /** Ticks of full running a dark light needs stored to light at once, rather than at the end of the window. */
    private static final int START_TICKS = 20;
    /** Ticks of full running above which a dimmed light tries one step brighter. */
    private static final int HIGH_TICKS = BUFFER_TICKS / 2;

    private final LightType type;
    private final BlockEntity owner;
    private int stored;
    /** FE taken in this window and the one before (not saved: a loaded light judges its supply afresh). */
    private int windowReceived;
    private int lastWindowReceived;
    private int windowTicks;
    /** Tenths of the buffer filled as last sent to clients, for the goggles. */
    private int sentFill = -1;
    /** Whether the capability was last offered: cables cache it, so they are told when the config changes. */
    @Nullable
    private Boolean offered;

    public LightPower(LightType type, BlockEntity owner) {
        this.type = type;
        this.owner = owner;
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        register(event, LightworksBlockEntities.SEARCHLIGHT.get());
        register(event, LightworksBlockEntities.FLOODLIGHT.get());
        register(event, LightworksBlockEntities.HEADLIGHT.get());
        register(event, LightworksBlockEntities.ROTATING_BEACON.get());
        register(event, LightworksBlockEntities.WARNING_LIGHT.get());
        register(event, LightworksBlockEntities.TAIL_LIGHT.get());
    }

    private static <T extends BlockEntity & Powered> void register(RegisterCapabilitiesEvent event, BlockEntityType<T> type) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type,
                (blockEntity, side) -> LightworksConfig.lightsNeedPower() ? blockEntity.power() : null);
    }

    /** FE a tick at full brightness. */
    public int cost() {
        return LightworksConfig.powerCost(type);
    }

    /**
     * Server, every tick: takes this tick's power and updates {@code state}. {@code lit} is whether the light would shine
     * now (a night-only Warning Light by day takes none). True when what clients see changed and should be sent.
     */
    public boolean tick(Level level, BlockPos pos, LightState state, boolean lit) {
        int before = state.powerShare();
        if (!LightworksConfig.lightsNeedPower() || SableHost.onVehicle(level, pos)) {
            state.setPowerShare(LightState.FULL_POWER);
            windowReceived = lastWindowReceived = windowTicks = 0;
            return before != LightState.FULL_POWER;
        }
        int want = lit ? (cost() * state.redstoneBrightness() + 14) / 15 : 0;
        if (want <= 0) {
            // Nothing to judge the supply by: the share stays as it was, and the count starts again once it shines
            windowReceived = lastWindowReceived = windowTicks = 0;
        } else {
            if (state.powerShare() == 0 && stored >= (long) want * START_TICKS) {
                state.setPowerShare(LightState.FULL_POWER);
            }
            int need = need(want, state.powerShare());
            int drawn = Math.min(need, stored);
            if (drawn > 0) {
                stored -= drawn;
                level.blockEntityChanged(pos);
            }
            if (drawn < need && stored == 0 && windowReceived == 0 && lastWindowReceived == 0) {
                // Nothing stored and nothing coming: dark now, not at the end of the window
                state.setPowerShare(0);
            }
            if (++windowTicks >= WINDOW_TICKS) {
                double supply = (windowReceived + lastWindowReceived) / (2.0 * WINDOW_TICKS);
                state.setPowerShare(share(state.powerShare(), want, supply));
                lastWindowReceived = windowReceived;
                windowReceived = 0;
                windowTicks = 0;
            }
        }
        int fill = fill();
        boolean changed = state.powerShare() != before || fill != sentFill;
        sentFill = fill;
        return changed;
    }

    /** FE this tick for a light wanting {@code want} at full strength, at {@code share} fifteenths of it. */
    static int need(int want, int share) {
        return share >= LightState.FULL_POWER ? want : (want * share + 14) / LightState.FULL_POWER;
    }

    /** The share of its light a light shows next, from what it had, what it wants and the supply in FE a tick. */
    private int share(int share, int want, double supply) {
        if (supply >= want) {
            return LightState.FULL_POWER;
        }
        if (share >= LightState.FULL_POWER) {
            // Full while the buffer still pays for a tick; then down to what the supply pays for
            return stored >= want ? share : affordable(want, supply);
        }
        if (stored >= (long) want * HIGH_TICKS) {
            // Filling while dimmed: the supply covers more than it shows, so one step up
            return share + 1;
        }
        return affordable(want, supply);
    }

    private static int affordable(int want, double supply) {
        return Math.max(0, Math.min(LightState.FULL_POWER - 1, (int) Math.floor(LightState.FULL_POWER * supply / want + 1e-9)));
    }

    /** Server, now and then: tells cables when the config turned the capability on or off. */
    public void checkOffered(Level level, BlockPos pos) {
        boolean offer = LightworksConfig.lightsNeedPower();
        if (offered != null && offered != offer) {
            level.invalidateCapabilities(pos);
        }
        offered = offer;
    }

    /** Tenths of the buffer filled, 0 to 10, to the nearest; 0 only when empty. */
    public int fill() {
        int capacity = capacity();
        return stored <= 0 ? 0 : (int) Math.max(1, Math.min(10, ((long) stored * 10 + capacity / 2) / capacity));
    }

    public void write(CompoundTag tag) {
        tag.remove(ENERGY);
        if (stored > 0) {
            tag.putInt(ENERGY, stored);
        }
    }

    public void read(CompoundTag tag) {
        stored = Math.max(0, tag.getInt(ENERGY));
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        if (!LightworksConfig.lightsNeedPower() || toReceive <= 0) {
            return 0;
        }
        int accepted = Math.min(toReceive, Math.max(0, capacity() - stored));
        if (!simulate && accepted > 0) {
            stored += accepted;
            windowReceived += accepted;
            if (owner.getLevel() != null) {
                owner.getLevel().blockEntityChanged(owner.getBlockPos());
            }
        }
        return accepted;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return Math.min(stored, capacity());
    }

    @Override
    public int getMaxEnergyStored() {
        return capacity();
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return LightworksConfig.lightsNeedPower();
    }

    private int capacity() {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(MIN_CAPACITY, (long) cost() * BUFFER_TICKS));
    }
}
