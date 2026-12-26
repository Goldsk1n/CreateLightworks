package com.goldskinmc.lightworks.beam;

/**
 * What Minecraft's lightmap gives a block light level, without the sky's share: warm when dim, white when bright, lifted
 * by the player's brightness setting ({@code LightTexture.updateLightTexture}). No Minecraft classes, so it is
 * unit-tested without booting the game.
 */
public final class LightColour {
    private LightColour() {
    }

    /**
     * Writes red, green and blue, each 0 to 1, into {@code out} at {@code at}: what the light adds to a place with none.
     *
     * @param light   block light, 0 to 15
     * @param ambient the dimension's ambient light
     * @param gamma   the brightness setting, 0 (Moody) to 1 (Bright)
     */
    public static void of(double light, double ambient, double gamma, float[] out, int at) {
        for (int channel = 0; channel < 3; channel++) {
            out[at + channel] = (float) Math.max(0, lightmap(light, ambient, gamma, channel) - lightmap(0, ambient, gamma, channel));
        }
    }

    private static double lightmap(double light, double ambient, double gamma, int channel) {
        double f = Math.max(0, Math.min(15, light)) / 15;
        double curve = f / (4 - 3 * f);
        // 1.5 is the block light's strength between flickers
        double red = (curve + (1 - curve) * ambient) * 1.5;
        double value = switch (channel) {
            case 0 -> red;
            case 1 -> red * ((red * 0.6 + 0.4) * 0.6 + 0.4);
            default -> red * (red * red * 0.6 + 0.4);
        };
        value = Math.min(1, value + (0.75 - value) * 0.04);
        double lifted = 1 - Math.pow(1 - value, 4);
        value += (lifted - value) * gamma;
        return Math.min(1, value + (0.75 - value) * 0.04);
    }
}
