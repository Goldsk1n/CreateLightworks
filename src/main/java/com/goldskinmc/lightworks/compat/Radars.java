package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.compat.radars.RadarLinks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Guard for Create: Radars: only touches {@code compat.radars} when Radars is loaded, so its classes never load
 * without it. A Pan-Tilt Head linked to a radar network with Radars' Data Link turns its light toward the contact the
 * network has selected, as a harbour or prison searchlight follows what it is shown.
 */
public final class Radars {
    private static final String MOD_ID = "create_radar";

    private static boolean failed;

    private Radars() {
    }

    public static boolean loaded() {
        return ModList.get().isLoaded(MOD_ID);
    }

    /** Lets Radars' Data Link link Pan-Tilt Heads to a radar network. Common setup, on the main thread. */
    public static void register() {
        if (!loaded()) {
            return;
        }
        try {
            RadarLinks.register();
        } catch (LinkageError | RuntimeException e) {
            Lightworks.LOGGER.warn("Lightworks: could not hook into Create: Radars' Data Link; heads cannot be linked", e);
        }
    }

    /**
     * Where the contact the radar network round the Network Filterer at {@code filterer} has selected is now, or null:
     * none selected, the filterer gone or not loaded, or Radars missing. Server.
     */
    public static @Nullable Vec3 selectedContact(ServerLevel level, BlockPos filterer) {
        if (failed || !loaded() || !level.isLoaded(filterer)) {
            return null;
        }
        try {
            return RadarLinks.selectedContact(level, filterer);
        } catch (LinkageError | RuntimeException e) {
            failed = true;
            Lightworks.LOGGER.warn("Lightworks: could not read Create: Radars' selected contact; heads stop following", e);
            return null;
        }
    }
}
