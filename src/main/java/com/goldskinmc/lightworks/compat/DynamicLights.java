package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.LightworksClientConfig;
import com.goldskinmc.lightworks.compat.ldl.LdlSpots;
import com.goldskinmc.lightworks.compat.sdl.SdlSpots;
import com.goldskinmc.lightworks.light.ClientLightSpot;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Nullable;

/**
 * Guard for the client dynamic-light path. Only touches {@code compat.ldl} when LambDynamicLights is
 * loaded and {@code compat.sdl} when Sodium Dynamic Lights is, so their classes never load without them.
 * The two refuse each other, so one at most is here.
 */
public final class DynamicLights {
    /** Present in both the release jar (nested in "lambdynlights") and the dev runtime. */
    private static final String LDL_RUNTIME_MOD_ID = "lambdynlights_runtime";
    private static final String SDL_MOD_ID = "sodiumdynamiclights";

    private DynamicLights() {
    }

    /**
     * True when a dynamic-light mod can take spots, or our own client light blocks ({@link ClientLightSpot}) do: with
     * neither mod, or under a shader pack lit by light blocks ({@link #usesClientBlocks}).
     */
    public static boolean present() {
        return ldl() || (sdl() && SdlSpots.enabled()) || usesClientBlocks();
    }

    /**
     * Whether our own client light blocks stand in for a dynamic-light mod: only on a client ({@link ClientLightSpot} uses
     * client classes, so a dedicated server must never load it), when the client config allows it.
     */
    private static boolean clientLightBlocks() {
        return FMLEnvironment.dist.isClient() && LightworksClientConfig.clientLightBlocks();
    }

    private static long checkedAt = Long.MIN_VALUE;
    private static boolean usesClientBlocks;

    /**
     * Whether new spots are our client light blocks: with no dynamic-light mod, or, with one, while a shader pack builds
     * its own light from light blocks and leaves out what those mods light (Bliss with floodfill, GitHub #5; client config
     * {@code shaderPacksWithLightBlockLight}). Beams and lamps holding the other kind switch over. Looked at again a
     * quarter of a second after the last look at most, since every beam asks every tick.
     */
    public static boolean usesClientBlocks() {
        if (!clientLightBlocks()) {
            return false;
        }
        if (!ldl() && !sdl()) {
            return true;
        }
        long now = System.nanoTime();
        if (checkedAt == Long.MIN_VALUE || now - checkedAt >= 250_000_000L) {
            checkedAt = now;
            usesClientBlocks = LightworksClientConfig.packLightsFromLightBlocks();
        }
        return usesClientBlocks;
    }

    private static Boolean ldlLoaded;
    private static Boolean sdlLoaded;

    /**
     * Whether LambDynamicLights or Sodium Dynamic Lights is adding its light to {@code LevelRenderer.getLightColor}
     * now. That light never goes through the light engine, so Flywheel, which relights a visual only on light engine
     * updates, never hears of it: our Flywheel bodies read it again once a tick while this is true. Cheap enough to ask
     * every tick for every visual (the mod list is looked at once).
     */
    public static boolean addsToLightColor() {
        if (ldlLoaded == null) {
            ldlLoaded = ldl();
            sdlLoaded = sdl();
        }
        return ldlLoaded || sdlLoaded && SdlSpots.enabled();
    }

    private static boolean ldl() {
        return ModList.get().isLoaded(LDL_RUNTIME_MOD_ID);
    }

    private static boolean sdl() {
        return ModList.get().isLoaded(SDL_MOD_ID);
    }

    /** A new dynamic spot, or {@link DynamicSpot#NONE} when no dynamic-light mod can take it. */
    public static DynamicSpot createSpot() {
        if (usesClientBlocks()) {
            return new ClientLightSpot();
        }
        if (ldl()) {
            return LdlSpots.create();
        }
        if (sdl()) {
            return SdlSpots.create();
        }
        return DynamicSpot.NONE;
    }

    /** Switches every dynamic spot dark (or back on) without removing it: for comparisons in testing. */
    public static void setSuppressed(boolean suppressed) {
        if (ldl()) {
            LdlSpots.setSuppressed(suppressed);
        } else if (sdl()) {
            SdlSpots.setSuppressed(suppressed);
        }
    }

    /** Where our client light blocks stand now, for testing; none on a server. */
    public static List<BlockPos> clientLightBlockPositions() {
        return FMLEnvironment.dist.isClient() ? ClientLightSpot.placedPositions() : List.of();
    }

    /** The client world's block at {@code pos}, for testing; null on a server. */
    public static @Nullable BlockState clientBlockAt(BlockPos pos) {
        return FMLEnvironment.dist.isClient() ? ClientLightSpot.clientStateAt(pos) : null;
    }

    /** One-line status for the debug overlay and log. */
    public static String status() {
        if (usesClientBlocks() && (ldl() || sdl())) {
            return ClientLightSpot.status() + " (the shader pack takes light blocks only)";
        }
        if (ldl()) {
            return LdlSpots.status();
        }
        if (sdl()) {
            return SdlSpots.status();
        }
        return usesClientBlocks() ? ClientLightSpot.status() : "No dynamic light mod installed";
    }
}
