package com.goldskinmc.lightworks;

import com.goldskinmc.lightworks.content.LightType;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config (per world, synced to clients). Editable in game from the Mods list in singleplayer.
 * Before the config loads (game tests, early ticks) every value is its default, or what a test set.
 */
public final class LightworksConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue SERVER_LIGHT_BLOCKS;
    private static final ModConfigSpec.BooleanValue INVERT_REDSTONE;
    private static final ModConfigSpec.IntValue MAX_BEAM_RANGE;
    private static final ModConfigSpec.BooleanValue LIGHTS_NEED_POWER;
    private static final ModConfigSpec.IntValue POWER_SEARCHLIGHT;
    private static final ModConfigSpec.IntValue POWER_FLOODLIGHT;
    private static final ModConfigSpec.IntValue POWER_HEADLIGHT;
    private static final ModConfigSpec.IntValue POWER_ROTATING_BEACON;
    private static final ModConfigSpec.IntValue POWER_SIGNAL_LAMP;
    private static final ModConfigSpec.BooleanValue LIGHTS_MELT_SNOW;

    // Used while the config is not loaded, so game tests can change settings too
    private static boolean serverLightBlocksUnloaded = true;
    private static boolean invertRedstoneUnloaded = false;
    private static boolean lightsNeedPowerUnloaded = false;
    private static boolean lightsMeltSnowUnloaded = false;
    private static int maxBeamRangeUnloaded = 64;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SERVER_LIGHT_BLOCKS = builder
                .comment("Place invisible light blocks where fixed beams land. Works without client mods;",
                        "turn off to see only the client dynamic light (LambDynamicLights).")
                .translation("lightworks.configuration.serverLightBlocks")
                .define("serverLightBlocks", true);
        INVERT_REDSTONE = builder
                .comment("Lights are off unless powered, and brighter the stronger the signal.",
                        "Off (default): lights are on unless powered, and a signal dims them; 15 turns them off.")
                .translation("lightworks.configuration.invertRedstone")
                .define("invertRedstone", false);
        MAX_BEAM_RANGE = builder
                .comment("Longest beam in blocks. Beams end at their own range or here, whichever is shorter; one cut short",
                        "fades out by here rather than stopping.")
                .translation("lightworks.configuration.maxBeamRange")
                .defineInRange("maxBeamRange", 64, 8, 64);
        LIGHTS_NEED_POWER = builder
                .comment("Placed lights need power: Forge Energy (FE) from any energy mod's cables, taken on any side.",
                        "Short of it they dim, without it they go dark. Lights on contraptions, trains and Sable vehicles,",
                        "Edge Lights, the Flashlight, headlamps and the Beam Sensor never need power. Off (default): no light",
                        "needs power.")
                .translation("lightworks.configuration.lightsNeedPower")
                .define("lightsNeedPower", false);
        POWER_SEARCHLIGHT = powerCost(builder, "powerSearchlight", "a Searchlight", 10);
        POWER_FLOODLIGHT = powerCost(builder, "powerFloodlight", "a Floodlight", 15);
        POWER_HEADLIGHT = powerCost(builder, "powerHeadlight", "a Headlight", 5);
        POWER_ROTATING_BEACON = powerCost(builder, "powerRotatingBeacon", "a Rotating Beacon", 20);
        POWER_SIGNAL_LAMP = powerCost(builder, "powerSignalLamp", "a Warning, Tail or Brake Light", 2);
        LIGHTS_MELT_SNOW = builder
                .comment("Light from our lights melts snow and ice, and keeps snow from settling and water from freezing",
                        "near it, as a torch's does. Off (default): our light leaves snow and ice alone; a brighter torch or",
                        "lamp of another kind nearby still melts them.")
                .translation("lightworks.configuration.lightsMeltSnow")
                .define("lightsMeltSnow", false);
        SPEC = builder.build();
    }

    private LightworksConfig() {
    }

    private static ModConfigSpec.IntValue powerCost(ModConfigSpec.Builder builder, String key, String what, int cost) {
        return builder
                .comment("FE a tick " + what + " takes at full brightness while lit, with lightsNeedPower on;",
                        "dimmed by redstone it takes less.")
                .translation("lightworks.configuration." + key)
                .defineInRange(key, cost, 0, 100000);
    }

    public static boolean serverLightBlocks() {
        return SPEC.isLoaded() ? SERVER_LIGHT_BLOCKS.get() : serverLightBlocksUnloaded;
    }

    /** Changes the setting in memory only, without saving the file (for testing). */
    public static void setServerLightBlocks(boolean on) {
        if (SPEC.isLoaded()) {
            SERVER_LIGHT_BLOCKS.set(on);
        } else {
            serverLightBlocksUnloaded = on;
        }
    }

    public static boolean invertRedstone() {
        return SPEC.isLoaded() ? INVERT_REDSTONE.get() : invertRedstoneUnloaded;
    }

    /** Changes the setting in memory only (game tests). */
    public static void setInvertRedstone(boolean on) {
        if (SPEC.isLoaded()) {
            INVERT_REDSTONE.set(on);
        } else {
            invertRedstoneUnloaded = on;
        }
    }

    /** True when placed lights need FE to shine. */
    public static boolean lightsNeedPower() {
        return SPEC.isLoaded() ? LIGHTS_NEED_POWER.get() : lightsNeedPowerUnloaded;
    }

    /** Changes the setting in memory only (game tests). */
    public static void setLightsNeedPower(boolean on) {
        if (SPEC.isLoaded()) {
            LIGHTS_NEED_POWER.set(on);
        } else {
            lightsNeedPowerUnloaded = on;
        }
    }

    /** True when our light melts snow and ice as any block light does. */
    public static boolean lightsMeltSnow() {
        return SPEC.isLoaded() ? LIGHTS_MELT_SNOW.get() : lightsMeltSnowUnloaded;
    }

    /** Changes the setting in memory only (game tests). */
    public static void setLightsMeltSnow(boolean on) {
        if (SPEC.isLoaded()) {
            LIGHTS_MELT_SNOW.set(on);
        } else {
            lightsMeltSnowUnloaded = on;
        }
    }

    /** FE a tick a light of this type takes at full brightness while lit. */
    public static int powerCost(LightType type) {
        ModConfigSpec.IntValue value = switch (type.kind()) {
            case BEAM -> type == LightType.FLOODLIGHT ? POWER_FLOODLIGHT : POWER_SEARCHLIGHT;
            case HEADLIGHT -> POWER_HEADLIGHT;
            case BEACON -> POWER_ROTATING_BEACON;
            case WARNING, TAIL -> POWER_SIGNAL_LAMP;
        };
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }

    public static int maxBeamRange() {
        return SPEC.isLoaded() ? MAX_BEAM_RANGE.get() : maxBeamRangeUnloaded;
    }

    /** Changes the setting in memory only (game tests, {@link ConfigMigration}, which saves it itself). */
    public static void setMaxBeamRange(int blocks) {
        if (SPEC.isLoaded()) {
            MAX_BEAM_RANGE.set(blocks);
        } else {
            maxBeamRangeUnloaded = blocks;
        }
    }

    /** Brightness 0-15 a light shows for the strongest redstone signal around it. */
    public static int brightnessFor(int signal) {
        return invertRedstone() ? signal : 15 - signal;
    }
}
