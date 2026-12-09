package com.goldskinmc.lightworks.render;

import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.material.CardinalLightingMode;
import dev.engine_room.flywheel.api.material.Material;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.instance.InstanceTypes;
import dev.engine_room.flywheel.lib.instance.TransformedInstance;
import dev.engine_room.flywheel.lib.material.LightShaders;
import dev.engine_room.flywheel.lib.material.Materials;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.baked.BakedModelBuilder;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;

/**
 * {@link Partials} as Flywheel models, for the lights' visuals: each part built once and shared by every light, so
 * Flywheel draws all of them in one go. The materials match {@link PartRenderer}: bodies cut out and shaded like blocks
 * where their faces ask to be, lenses cut out and unshaded (tinted and lit per light), a lens glass that lets the lens
 * behind it show through translucent. Built again after a resource reload.
 */
public final class PartVisuals {
    /**
     * Faces shaded as block faces are (top full, sides 0.8 and 0.6, bottom 0.5), as {@link PartRenderer} shades them.
     * Flywheel's block material shades as entities are, which left the sides of every head a step darker (Dec 8).
     */
    private static final Material SHADED_BODY = new SimpleMaterial.Builder(Materials.CUTOUT_BLOCK)
            .cardinalLightingMode(CardinalLightingMode.CHUNK)
            .light(LightShaders.FLAT)
            .build();
    /**
     * Faces left unshaded. Both take the light of a contraption's surroundings flat, as the renderer did, not smooth
     * with ambient occlusion, Flywheel's default there, which drew a Searchlight on a piston's bezel about an eighth
     * darker than the renderer (Dec 9, {@code piston-1-back}). Off a contraption the two are alike.
     */
    private static final Material UNSHADED_BODY = new SimpleMaterial.Builder(Materials.CUTOUT_UNSHADED_BLOCK)
            .light(LightShaders.FLAT)
            .build();
    private static final RendererReloadCache<String, Model> BODIES = new RendererReloadCache<>(path ->
            new BakedModelBuilder(Partials.get(path))
                    .materialFunc((renderType, shaded) -> shaded ? SHADED_BODY : UNSHADED_BODY)
                    .build());
    private static final RendererReloadCache<String, Model> LENSES = new RendererReloadCache<>(path ->
            lensModel(path, Materials.CUTOUT_UNSHADED_BLOCK));
    private static final RendererReloadCache<String, Model> GLASSES = new RendererReloadCache<>(path ->
            lensModel(path, Materials.TRANSLUCENT_UNSHADED_BLOCK));

    private PartVisuals() {
    }

    /** A solid part: base, yoke, head, rotor, a lens ring. */
    public static Model body(String path) {
        return BODIES.get(path);
    }

    /** A lens part or its core. */
    public static Model lens(String path) {
        return LENSES.get(path);
    }

    /** As {@link #lens}, translucent where the glass lets what is behind it show. */
    public static Model lens(String path, boolean translucent) {
        return translucent ? GLASSES.get(path) : LENSES.get(path);
    }

    public static TransformedInstance instance(InstancerProvider provider, Model model) {
        return provider.instancer(InstanceTypes.TRANSFORMED, model).createInstance();
    }

    private static Model lensModel(String path, Material material) {
        return new BakedModelBuilder(Partials.get(path)).materialFunc((renderType, shaded) -> material).build();
    }
}
