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
 * Client: with Shift held, the Focusing Lens's tooltip ends with how far each light keeps full light (15) and light 8
 * where its beam lands, at its widest focus, without a lens and at its narrowest ({@link Focus#reach}). Brightness is
 * capped at 15, so a narrower beam pays in reach; the numbers follow the world's longest beam (server config).
 */
public final class LensReachTooltip {
    private static final int[] STEPS = {0, Focus.PLAIN, Focus.STEPS - 1};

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
        lines.add(Component.translatable("lightworks.tooltip.lens_reach").withStyle(ChatFormatting.GRAY));
        for (int level : new int[] {15, 8}) {
            lines.add(Component.translatable("lightworks.tooltip.lens_reach_" + level).withStyle(ChatFormatting.GRAY));
            lines.add(line(LightworksBlocks.SEARCHLIGHT.get().getName(), LightType.SEARCHLIGHT.beam(), level));
            // The Headlight's beam reaches as far as the Floodlight's
            lines.add(line(Component.translatable("lightworks.tooltip.lens_reach_both",
                    LightworksBlocks.FLOODLIGHT.get().getName(), LightworksBlocks.HEADLIGHT.get().getName()),
                    LightType.FLOODLIGHT.beam(), level));
        }
    }

    private static Component line(Component light, ConeFalloff cone, int level) {
        Object[] reach = new Object[STEPS.length];
        for (int i = 0; i < STEPS.length; i++) {
            reach[i] = (int) Math.floor(Focus.reach(cone, STEPS[i], level, LightworksConfig.maxBeamRange()));
        }
        return Component.translatable("lightworks.tooltip.lens_reach_line", light, reach[0], reach[1], reach[2])
                .withStyle(ChatFormatting.DARK_GRAY);
    }
}
