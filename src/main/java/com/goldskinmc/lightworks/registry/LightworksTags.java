package com.goldskinmc.lightworks.registry;

import static com.goldskinmc.lightworks.Lightworks.REGISTRATE;

import com.goldskinmc.lightworks.Lightworks;
import com.tterrag.registrate.providers.ProviderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * Block and item tags. Sable reads block weights from {@code physics_block_properties} data: lamps the size of a lantern
 * join Sable's own {@code #sable:super_light} (mass 0.25, as a lantern), the Headlight {@code #sable:light} (0.5),
 * the bigger fixtures get 0.75 from {@code data/lightworks/physics_block_properties/light_fixtures.json}, and the
 * Pan-Tilt Head keeps Sable's default of 1. Without Sable these are unused tags.
 */
public final class LightworksTags {
    public static final TagKey<Block> SABLE_LIGHT = BlockTags.create(ResourceLocation.fromNamespaceAndPath("sable", "light"));
    public static final TagKey<Block> SABLE_SUPER_LIGHT = BlockTags.create(ResourceLocation.fromNamespaceAndPath("sable", "super_light"));
    public static final TagKey<Block> LIGHT_FIXTURES = BlockTags.create(Lightworks.id("light_fixtures"));

    /** Headgear a Flashlight can be fitted to as a headlamp: Create's goggles, both diving helmets and the
     * Cardboard Helmet, by datagen. */
    public static final TagKey<Item> HEADLAMP_MOUNTS = ItemTags.create(Lightworks.id("headlamp_mounts"));

    private LightworksTags() {
    }

    /** The headgear a headlamp fits, by name, so the tag stands without Create's classes at datagen. */
    public static void register() {
        REGISTRATE.addDataGenerator(ProviderType.ITEM_TAGS, tags -> tags.addTag(HEADLAMP_MOUNTS)
                .addOptional(ResourceLocation.fromNamespaceAndPath("create", "goggles"))
                .addOptional(ResourceLocation.fromNamespaceAndPath("create", "copper_diving_helmet"))
                .addOptional(ResourceLocation.fromNamespaceAndPath("create", "netherite_diving_helmet"))
                .addOptional(ResourceLocation.fromNamespaceAndPath("create", "cardboard_helmet")));
    }
}
