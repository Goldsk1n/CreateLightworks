package com.goldskinmc.lightworks.content;

import net.minecraft.world.level.block.state.BlockState;
import com.goldskinmc.lightworks.LightworksConfig;
import com.goldskinmc.lightworks.host.SableHost;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lines of the Engineer's Goggles overlay for our lights, in Create's layout: a title, then indented
 * label and value pairs. Text comes from {@code lightworks.goggles.*} lang keys.
 */
public final class LightGoggles {
    private static final String INDENT = "    ";

    private LightGoggles() {
    }

    public static void title(List<Component> tooltip, Component name) {
        tooltip.add(Component.literal(INDENT).append(name.copy().withStyle(ChatFormatting.WHITE)));
    }

    /** "label: value" with the label grey and the value in {@code colour}. */
    public static void line(List<Component> tooltip, String key, ChatFormatting colour, Object... args) {
        tooltip.add(Component.literal(INDENT + " ").append(Component.translatable("lightworks.goggles." + key + ".label")
                        .withStyle(ChatFormatting.GRAY))
                .append(Component.literal(" "))
                .append(Component.translatable("lightworks.goggles." + key, args).withStyle(colour)));
    }

    /** The light's housing ({@link Housing}), when it has one. */
    public static void housing(List<Component> tooltip, BlockState block) {
        if (block.hasProperty(Housing.PROPERTY) && block.getValue(Housing.PROPERTY) != Housing.DEFAULT) {
            line(tooltip, "housing", ChatFormatting.AQUA,
                    Component.translatable("lightworks.housing." + block.getValue(Housing.PROPERTY).getSerializedName()));
        }
    }

    /** A hint shown while sneaking, dark grey like Create's. */
    public static void hint(List<Component> tooltip, String key) {
        tooltip.add(Component.literal(INDENT + " ").append(Component.translatable("lightworks.goggles.hint." + key)
                .withStyle(ChatFormatting.DARK_GRAY)));
    }

    /**
     * How far redstone has dimmed a light, or why it is dark. Nothing at full brightness: that is a setting, not how bright
     * the lens is now (a tail light at rest glows less, a warning light blinks), so it would only mislead.
     */
    public static void brightness(List<Component> tooltip, LightState state) {
        if (state.unpowered()) {
            line(tooltip, "off_no_power", ChatFormatting.DARK_RED);
        } else if (state.on()) {
            if (state.brightness() < 15) {
                line(tooltip, "brightness", ChatFormatting.GOLD, state.brightness());
            }
        } else if (LightworksConfig.invertRedstone()) {
            line(tooltip, "off_unpowered", ChatFormatting.DARK_RED);
        } else {
            line(tooltip, "off_powered", ChatFormatting.DARK_RED);
        }
    }

    /**
     * With {@code lightsNeedPower} on: how full the light's buffer is and what it takes, how dim a short supply leaves it,
     * or that a vehicle's light runs free.
     */
    public static void power(List<Component> tooltip, LightState state, LightPower power, @Nullable Level level,
            BlockPos pos) {
        if (!LightworksConfig.lightsNeedPower() || level == null) {
            return;
        }
        if (SableHost.onVehicle(level, pos)) {
            line(tooltip, "power_vehicle", ChatFormatting.AQUA);
        } else if (state.powerShare() > 0 && state.powerShare() < LightState.FULL_POWER) {
            line(tooltip, "power_short", ChatFormatting.GOLD, Math.round(state.powerShare() * 100f / LightState.FULL_POWER),
                    power.cost());
        } else {
            line(tooltip, "power", power.fill() == 0 ? ChatFormatting.DARK_RED : ChatFormatting.AQUA, power.fill() * 10,
                    power.cost());
        }
    }
}
