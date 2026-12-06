package com.goldskinmc.lightworks.compat.radars;

import com.goldskinmc.lightworks.content.pantilt.PanTiltHeadBlockEntity;
import com.happysg.radar.api.datalink.RadarDataLinkContext;
import com.happysg.radar.api.datalink.RadarDataLinkInteraction;
import com.happysg.radar.api.datalink.RadarDataLinkInteractionRegistry;
import com.happysg.radar.api.network.RadarNetworkApi;
import com.happysg.radar.api.tracking.RadarContact;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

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

    /** The position of the contact the network round {@code filterer} has selected, or null. */
    public static @Nullable Vec3 selectedContact(ServerLevel level, BlockPos filterer) {
        return RadarNetworkApi.getSelectedContact(level, filterer).map(RadarContact::getPosition).orElse(null);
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
