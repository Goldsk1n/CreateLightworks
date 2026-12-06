package com.goldskinmc.lightworks;

import com.goldskinmc.lightworks.compat.Radars;
import com.goldskinmc.lightworks.ponder.PonderSchematics;
import com.goldskinmc.lightworks.registry.LightworksBlockEntities;
import com.goldskinmc.lightworks.registry.LightworksComponents;
import com.goldskinmc.lightworks.registry.LightworksItems;
import com.goldskinmc.lightworks.registry.LightworksBlocks;
import com.goldskinmc.lightworks.registry.LightworksCreativeTab;
import com.goldskinmc.lightworks.registry.LightworksLang;
import com.goldskinmc.lightworks.registry.CreateVersionCondition;
import com.goldskinmc.lightworks.registry.LightworksRecipeSerializers;
import com.goldskinmc.lightworks.registry.LightworksRecipes;
import com.goldskinmc.lightworks.registry.LightworksTags;
import com.goldskinmc.lightworks.content.LightPower;
import com.goldskinmc.lightworks.content.carried.FlashlightItem;
import com.goldskinmc.lightworks.content.carried.ToggleHeadlampPayload;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.mojang.logging.LogUtils;
import com.simibubi.create.foundation.data.CreateRegistrate;
import com.simibubi.create.foundation.item.ItemDescription;
import com.simibubi.create.foundation.item.KineticStats;
import com.simibubi.create.foundation.item.TooltipModifier;
import net.createmod.catnip.lang.FontHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import com.goldskinmc.lightworks.content.signal.EdgeLightBlock;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import org.slf4j.Logger;

@Mod(Lightworks.MOD_ID)
public final class Lightworks {
    public static final String MOD_ID = "lightworks";
    public static final Logger LOGGER = LogUtils.getLogger();
    // No default tab: LightworksCreativeTab lists our items itself (Registrate would add them a second time)
    public static final CreateRegistrate REGISTRATE = CreateRegistrate.create(MOD_ID)
            .defaultCreativeTab((ResourceKey<CreativeModeTab>) null)
            .setTooltipModifierFactory(item -> new ItemDescription.Modifier(item, FontHelper.Palette.STANDARD_CREATE)
                    .andThen(TooltipModifier.mapNull(KineticStats.create(item))));

    public Lightworks(IEventBus modBus, ModContainer container) {
        LOGGER.info("Lightworks loading");
        REGISTRATE.registerEventListeners(modBus);
        EdgeLightBlock.registerMovementChecks();
        LightworksBlocks.register();
        LightworksBlockEntities.register();
        LightworksItems.register();
        LightworksComponents.register(modBus);
        LightworksRecipeSerializers.register(modBus);
        ToggleHeadlampPayload.register(modBus);
        CreateVersionCondition.register(modBus);
        LightworksRecipes.register();
        LightworksTags.register();
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(
                () -> FlashlightItem.registerCauldronWashing(LightworksItems.FLASHLIGHT.get())));
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(Radars::register));
        LightworksCreativeTab.register(modBus);
        modBus.addListener(RegisterCapabilitiesEvent.class, LightPower::registerCapabilities);
        modBus.addListener(GatherDataEvent.class, PonderSchematics::gatherData);
        container.registerConfig(ModConfig.Type.SERVER, LightworksConfig.SPEC);
        ConfigMigration.register();
        LightworksLang.register();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
