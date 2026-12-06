package com.goldskinmc.lightworks.gametest;

import com.goldskinmc.lightworks.ConfigMigration;
import com.goldskinmc.lightworks.Lightworks;
import com.goldskinmc.lightworks.LightworksConfig;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The longest beam left at the old default, 48, moves to 64 once; any other value, and 48 set again after the change,
 * stays. In memory only: the world's file is not written.
 */
@GameTestHolder(Lightworks.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConfigMigrationGameTests {
    private ConfigMigrationGameTests() {
    }

    @GameTest(template = "empty")
    public static void oldDefaultRangeMovesToSixtyFourOnce(GameTestHelper helper) {
        int saved = LightworksConfig.maxBeamRange();
        try {
            ConfigMigration world = new ConfigMigration();
            LightworksConfig.setMaxBeamRange(48);
            helper.assertTrue(ConfigMigration.apply(world, false), "48 was not changed");
            helper.assertTrue(LightworksConfig.maxBeamRange() == 64, "48 became " + LightworksConfig.maxBeamRange());
            // Set to 48 again by a player: kept
            LightworksConfig.setMaxBeamRange(48);
            helper.assertFalse(ConfigMigration.apply(world, false), "48 set again was changed");
            helper.assertTrue(LightworksConfig.maxBeamRange() == 48, "48 set again became " + LightworksConfig.maxBeamRange());
            // Another value in an old world: kept
            LightworksConfig.setMaxBeamRange(32);
            helper.assertFalse(ConfigMigration.apply(new ConfigMigration(), false), "32 was changed");
            helper.assertTrue(LightworksConfig.maxBeamRange() == 32, "32 became " + LightworksConfig.maxBeamRange());
        } finally {
            LightworksConfig.setMaxBeamRange(saved);
        }
        helper.succeed();
    }
}
