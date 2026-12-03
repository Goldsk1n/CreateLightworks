package com.goldskinmc.lightworks.compat;

import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.content.beacon.RotatingBeaconBlockEntity;
import com.goldskinmc.lightworks.content.directional.DirectionalLightBlockEntity;
import java.util.function.Function;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.ModList;

/**
 * Entity Culling skips drawing block entities it thinks are hidden. Our lights draw their visible beams from their block
 * entity renderers, and a beam reaches far past a lamp hidden behind a block: Entity Culling itself still draws a renderer
 * that asks to be drawn off-screen, as ours do, but mods built on it need not (Nowheel cancels every block entity it marks
 * culled; owner, Dec 3, a log in front of a lamp took its beam away in All of Create Aeronautics). So our lights that
 * have beams go on its dynamic whitelist, which it never culls. Always, lit or not: a whitelisted block entity keeps
 * whatever culled mark it had, so one culled while dark would stay hidden once lit.
 * <p>
 * Through reflection, by the public method Entity Culling offers other mods, so no class of it is ever loaded; should it
 * be missing in some version, this logs once and does nothing.
 */
public final class EntityCulling {
    private static final String MOD_ID = "entityculling";
    private static final String BASE = "dev.tr7zw.entityculling.EntityCullingModBase";

    private EntityCulling() {
    }

    /** Puts our beam lights on Entity Culling's dynamic whitelist when it is installed. Client setup only. */
    public static void whitelistBeamLights() {
        if (!ModList.get().isLoaded(MOD_ID)) {
            return;
        }
        try {
            Class<?> base = Class.forName(BASE);
            Object instance = base.getField("instance").get(null);
            if (instance == null) {
                Lightworks.LOGGER.warn("Entity Culling is installed but not set up yet; beams may be culled with their lamps");
                return;
            }
            Function<BlockEntity, Boolean> beamLight = blockEntity -> blockEntity instanceof DirectionalLightBlockEntity
                    || blockEntity instanceof RotatingBeaconBlockEntity;
            base.getMethod("addDynamicBlockEntityWhitelist", Function.class).invoke(instance, beamLight);
            Lightworks.LOGGER.info("Lights with beams are on Entity Culling's whitelist");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Lightworks.LOGGER.warn("Could not put lights on Entity Culling's whitelist; beams may be culled with their lamps", e);
        }
    }
}
