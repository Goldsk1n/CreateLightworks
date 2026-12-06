package com.goldskinmc.lightworks;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * One-off changes to a world's server config when a version changes a default the old one wrote into its file. Each
 * world keeps which it has had (saved data {@value #NAME}), so a value a player sets afterwards stays as they set it.
 * <ol>
 * <li>{@code maxBeamRange} still at the old default, 48, becomes the new default, 64 (next release after 1.2.0).</li>
 * </ol>
 */
public final class ConfigMigration extends SavedData {
    static final String NAME = "lightworks_config";
    /** How many of the changes above exist. */
    static final int CURRENT = 1;
    static final int OLD_MAX_BEAM_RANGE = 48;
    static final int NEW_MAX_BEAM_RANGE = 64;
    private static final String APPLIED = "applied";
    private static final Factory<ConfigMigration> FACTORY = new Factory<>(ConfigMigration::new, ConfigMigration::load, null);

    private int applied;

    public ConfigMigration() {
    }

    private static ConfigMigration load(CompoundTag tag, HolderLookup.Provider registries) {
        ConfigMigration data = new ConfigMigration();
        data.applied = tag.getInt(APPLIED);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(APPLIED, applied);
        return tag;
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> run(event.getServer()));
    }

    private static void run(MinecraftServer server) {
        apply(server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME), true);
    }

    /**
     * Makes the changes {@code data} has not had yet to the loaded config, saving the file if {@code save}, and records
     * them in {@code data}. True if a value changed.
     */
    public static boolean apply(ConfigMigration data, boolean save) {
        boolean changed = false;
        if (data.applied < 1 && LightworksConfig.maxBeamRange() == OLD_MAX_BEAM_RANGE) {
            LightworksConfig.setMaxBeamRange(NEW_MAX_BEAM_RANGE);
            Lightworks.LOGGER.info("Server config maxBeamRange was the old default, {}: now the new default, {}",
                    OLD_MAX_BEAM_RANGE, NEW_MAX_BEAM_RANGE);
            changed = true;
        }
        if (changed && save && LightworksConfig.SPEC.isLoaded()) {
            LightworksConfig.SPEC.save();
        }
        if (data.applied < CURRENT) {
            data.applied = CURRENT;
            data.setDirty();
        }
        return changed;
    }
}
