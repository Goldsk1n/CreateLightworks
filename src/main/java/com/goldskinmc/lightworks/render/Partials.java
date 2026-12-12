package com.goldskinmc.lightworks.render;

import com.goldskinmc.lightworks.content.Housing;
import com.goldskinmc.lightworks.Lightworks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * Models drawn by our renderers rather than as block models: moving parts (heads, yokes, rotors) and
 * lenses, which glow, each with a {@code lens_core} drawn over it while lit. Each is a JSON model under {@code models/block/<block>/<part>.json}. Registered
 * from {@code LightworksClient}.
 */
public final class Partials {
    private static final String[] PATHS = {
            "searchlight/base", "searchlight/yoke", "searchlight/head", "searchlight/lens", "searchlight/lens_core",
            "floodlight/base", "floodlight/yoke", "floodlight/head", "floodlight/lens", "floodlight/lens_core",
            "headlight/base", "headlight/head", "headlight/lens", "headlight/lens_core",
            "pan_tilt_head/turntable",
            "rotating_beacon/rotor", "rotating_beacon/lens", "rotating_beacon/lens_core",
            "warning_light/lens", "warning_light/lens_core", "tail_light/lens", "tail_light/lens_core",
            "edge_light/lens",
            "headlamp/body", "headlamp/lens", "headlamp/lens_core",
            "beam_sensor/lens", "beam_sensor/lens_core",
            "focusing_lens/searchlight_ring", "focusing_lens/searchlight_rods", "focusing_lens/searchlight_glass", "focusing_lens/searchlight_glass_core",
            "focusing_lens/floodlight_ring", "focusing_lens/floodlight_rods", "focusing_lens/floodlight_glass", "focusing_lens/floodlight_glass_core",
            "focusing_lens/headlight_ring", "focusing_lens/headlight_rods", "focusing_lens/headlight_glass", "focusing_lens/headlight_glass_core",
            "focusing_lens/rotating_beacon_ring", "focusing_lens/rotating_beacon_rods",
            "focusing_lens/rotating_beacon_glass", "focusing_lens/rotating_beacon_glass_core",
    };
    private static final Map<String, ModelResourceLocation> MODELS = new LinkedHashMap<>();
    /**
     * Each part's baked model once looked up, forgotten when models are baked again: the model manager's own map is large
     * and slow to search, and every light looks up three or four parts a frame (Dec 7, a hundred Floodlights).
     */
    private static final Map<String, BakedModel> BAKED = new ConcurrentHashMap<>();

    /** Parts that carry brass, drawn again in each housing's metal ({@link Housing#part}). */
    private static final String[] HOUSED = {
            "searchlight/base", "searchlight/yoke", "searchlight/head",
            "floodlight/base", "floodlight/yoke", "floodlight/head",
            "headlight/base", "headlight/head",
            "rotating_beacon/rotor",
    };

    static {
        for (String path : PATHS) {
            MODELS.put(path, ModelResourceLocation.standalone(Lightworks.id("block/" + path)));
        }
        for (String path : HOUSED) {
            for (Housing housing : Housing.values()) {
                String part = housing.part(path);
                MODELS.put(part, ModelResourceLocation.standalone(Lightworks.id("block/" + part)));
            }
        }
    }

    private Partials() {
    }

    public static void register(ModelEvent.RegisterAdditional event) {
        MODELS.values().forEach(event::register);
    }

    public static void onBaked(ModelEvent.BakingCompleted event) {
        BAKED.clear();
    }

    /** The part {@code <block>/<part>}; it must be listed in {@link #PATHS}. */
    public static BakedModel get(String path) {
        BakedModel model = BAKED.get(path);
        if (model != null) {
            return model;
        }
        ModelResourceLocation location = MODELS.get(path);
        if (location == null) {
            throw new IllegalArgumentException("Unknown partial model " + path);
        }
        model = Minecraft.getInstance().getModelManager().getModel(location);
        BAKED.put(path, model);
        return model;
    }

    public static boolean has(String path) {
        return MODELS.containsKey(path);
    }
}
