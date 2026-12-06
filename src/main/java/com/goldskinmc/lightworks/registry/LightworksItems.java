package com.goldskinmc.lightworks.registry;

import static com.goldskinmc.lightworks.Lightworks.REGISTRATE;

import com.goldskinmc.lightworks.content.carried.FlashlightItem;
import com.tterrag.registrate.util.entry.ItemEntry;
import net.minecraft.world.item.Item;

/** Items that are not blocks: carried lamps. Their models come from resources, not Registrate. */
public final class LightworksItems {
    public static final ItemEntry<FlashlightItem> FLASHLIGHT = REGISTRATE.item("flashlight", FlashlightItem::new)
            .properties(p -> p.stacksTo(1))
            .lang("Flashlight")
            .model((c, p) -> {
            })
            .register();

    /** A Glass Pane polished with Create's Sand Paper: half of a Focusing Lens. */
    public static final ItemEntry<Item> POLISHED_LENS = REGISTRATE.item("polished_lens", Item::new)
            .lang("Polished Lens")
            .model((c, p) -> {
            })
            .register();
    /** Fitted to a Searchlight, Floodlight or Headlight, it focuses the beam (its Focus box). */
    public static final ItemEntry<Item> FOCUSING_LENS = REGISTRATE.item("focusing_lens", Item::new)
            .lang("Focusing Lens")
            .model((c, p) -> {
            })
            .register();

    private LightworksItems() {
    }

    public static void register() {
    }
}
