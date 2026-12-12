package com.goldskinmc.lightworks.content.directional;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.beam.ConeFalloff;
import com.goldskinmc.lightworks.beam.Focus;
import com.goldskinmc.lightworks.content.LightType;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Client: with Shift held, the Focusing Lens's tooltip ends with two lines, how far each light keeps full light (15) where
 * its beam lands, from its widest focus to its narrowest ({@link Focus#reach}). Brightness is capped at 15, so a narrower
 * beam pays in reach; the numbers follow the world's longest beam (server config).
 */
public final class LensReachTooltip {
    private LensReachTooltip() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, LensReachTooltip::onTooltip);
    }

    private static void onTooltip(ItemTooltipEvent event) {
        if (!LensFitting.isLens(event.getItemStack()) || !Screen.hasShiftDown()) {
            return;
        }
        List<Component> lines = event.getToolTip();
        // Set apart from the description above, as Create sets apart its own parts
        lines.add(Component.empty());
        lines.add(line(LightworksBlocks.SEARCHLIGHT.get().getName(), LightType.SEARCHLIGHT.beam()));
        // The Headlight's beam reaches as far as the Floodlight's
        lines.add(line(Component.translatable("lightworks.tooltip.lens_reach_both",
                LightworksBlocks.FLOODLIGHT.get().getName(), LightworksBlocks.HEADLIGHT.get().getName()),
                LightType.FLOODLIGHT.beam()));
        lines.add(line(LightworksBlocks.ROTATING_BEACON.get().getName(), LightType.ROTATING_BEACON.beam()));
    }

    private static Component line(Component light, ConeFalloff cone) {
        return Component.translatable("lightworks.tooltip.lens_reach_line", light, fullLight(cone, 0),
                fullLight(cone, Focus.STEPS - 1)).withStyle(ChatFormatting.GRAY);
    }

    /** Blocks a beam of {@code cone} at focus {@code step} keeps full light, rounded down. */
    static int fullLight(ConeFalloff cone, int step) {
        return (int) Math.floor(Focus.reach(cone, step, 15, LightworksConfig.maxBeamRange()));
    }
}
