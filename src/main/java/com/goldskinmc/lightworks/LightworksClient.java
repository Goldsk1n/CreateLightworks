package com.goldskinmc.lightworks;

import com.goldskinmc.lightworks.compat.EntityCulling;
import com.goldskinmc.lightworks.light.LateBeams;
import com.goldskinmc.lightworks.ponder.LightworksPonder;
import com.goldskinmc.lightworks.render.Partials;
import net.neoforged.api.distmarker.Dist;
import com.goldskinmc.lightworks.render.EdgeLightColours;
import com.goldskinmc.lightworks.content.LightPowerTooltip;
import com.goldskinmc.lightworks.content.carried.HeadlampClient;
import com.goldskinmc.lightworks.render.FlashlightHand;
import com.goldskinmc.lightworks.render.HeadlampBadge;
import com.goldskinmc.lightworks.render.CardboardBoxLamp;
import com.goldskinmc.lightworks.render.HeadlampLayer;
import com.goldskinmc.lightworks.render.LampItemColours;
import com.goldskinmc.lightworks.registry.LightworksItems;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Client-only setup. */
@Mod(value = Lightworks.MOD_ID, dist = Dist.CLIENT)
public final class LightworksClient {
    public LightworksClient(IEventBus modBus, ModContainer container) {
        modBus.addListener(Partials::register);
        modBus.addListener(Partials::onBaked);
        modBus.addListener(EdgeLightColours::register);
        modBus.addListener(LampItemColours::register);
        modBus.addListener(LampItemColours::registerProperties);
        HeadlampClient.register(modBus);
        LightPowerTooltip.register();
        com.goldskinmc.lightworks.content.directional.LensReachTooltip.register();
        modBus.addListener(HeadlampLayer::register);
        CardboardBoxLamp.register();
        modBus.addListener(HeadlampBadge::register);
        modBus.addListener(RegisterClientExtensionsEvent.class,
                event -> event.registerItem(new FlashlightHand(), LightworksItems.FLASHLIGHT.get()));
        modBus.addListener(FMLClientSetupEvent.class, event -> LightworksPonder.registerPlugin());
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(EntityCulling::whitelistBeamLights));
        modBus.addListener(LateBeams::registerShaders);
        container.registerConfig(ModConfig.Type.CLIENT, LightworksClientConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
