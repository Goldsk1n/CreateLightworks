package com.goldskinmc.lightworks.content;

import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Client: with {@code lightsNeedPower} on in the world being played (a server config, which the server sends on joining),
 * the items of lights that need power say so under their name; otherwise only the goggles would tell.
 */
public final class LightPowerTooltip {
    private LightPowerTooltip() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, LightPowerTooltip::onTooltip);
    }

    private static void onTooltip(ItemTooltipEvent event) {
        if (!LightworksConfig.lightsNeedPower() || !needsPower(event.getItemStack())) {
            return;
        }
        event.getToolTip().add(Math.min(1, event.getToolTip().size()),
                Component.translatable("lightworks.tooltip.needs_power").withStyle(ChatFormatting.GOLD));
    }

    private static boolean needsPower(ItemStack stack) {
        return stack.is(LightworksBlocks.SEARCHLIGHT.asItem()) || stack.is(LightworksBlocks.FLOODLIGHT.asItem())
                || stack.is(LightworksBlocks.HEADLIGHT.asItem()) || stack.is(LightworksBlocks.ROTATING_BEACON.asItem())
                || stack.is(LightworksBlocks.WARNING_LIGHT.asItem()) || stack.is(LightworksBlocks.TAIL_LIGHT.asItem());
    }
}
