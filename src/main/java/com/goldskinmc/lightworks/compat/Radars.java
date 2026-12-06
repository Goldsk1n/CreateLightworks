package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.compat.radars.RadarLinks;
import net.neoforged.fml.ModList;

/**
 * Guard for Create: Radars: only touches {@code compat.radars} when Radars is loaded, so its classes never load
 * without it. A Pan-Tilt Head linked to a radar network with Radars' Data Link turns its light toward the contact the
 * network has selected, as a harbour or prison searchlight follows what it is shown.
 */
public final class Radars {
    private static final String MOD_ID = "create_radar";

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
}
