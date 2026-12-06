package com.goldskinmc.lightworks.compat.radars;

import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlockEntity;
import com.happysg.radar.api.datalink.RadarDataLinkContext;
import com.happysg.radar.api.datalink.RadarDataLinkInteraction;
import com.happysg.radar.api.datalink.RadarDataLinkInteractionRegistry;
import net.minecraft.network.chat.Component;

/**
 * Create: Radars' Data Link on a Pan-Tilt Head: with a radar network's Network Filterer selected on the Data Link (as
 * the player links any block to it), clicking a head links the head to that network. Nothing is placed and the Data
 * Link is not used up; the head keeps the filterer's position. Only loaded with Radars ({@code compat/Radars}).
 */
public final class RadarLinks {
    private RadarLinks() {
    }

    public static void register() {
        RadarDataLinkInteractionRegistry.register(RadarLinks::interact);
    }

    private static RadarDataLinkInteraction.Result interact(RadarDataLinkContext context) {
        if (!(context.level().getBlockEntity(context.clickedPos()) instanceof PanTiltHeadBlockEntity head)) {
            return RadarDataLinkInteraction.Result.PASS;
        }
        head.linkRadarNetwork(context.selectedNetworkControllerPos());
        context.player().displayClientMessage(Component.translatable("lightworks.radar.linked"), true);
        return RadarDataLinkInteraction.Result.SUCCESS;
    }
}
