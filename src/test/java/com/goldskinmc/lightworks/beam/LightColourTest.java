package com.goldskinmc.lightworks.beam;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LightColourTest {
    private static float[] at(double light, double gamma) {
        float[] out = new float[3];
        LightColour.of(light, 0, gamma, out, 0);
        return out;
    }

    @Test
    void noLightAddsNothing() {
        assertArrayEquals(new float[] {0, 0, 0}, at(0, 0), 1e-6f);
        assertArrayEquals(new float[] {0, 0, 0}, at(0, 1), 1e-6f);
    }

    @Test
    void fullLightIsNearlyWhite() {
        for (float channel : at(15, 0.5)) {
            assertTrue(channel > 0.75 && channel <= 1, "full light gives " + channel);
        }
    }

    @Test
    void dimLightIsWarm() {
        float[] dim = at(7, 0.5);
        assertTrue(dim[0] > dim[1] && dim[1] > dim[2], "red over green over blue");
    }

    @Test
    void growsWithLight() {
        for (int light = 1; light <= 15; light++) {
            for (int channel = 0; channel < 3; channel++) {
                assertTrue(at(light, 0.5)[channel] >= at(light - 1, 0.5)[channel], "channel " + channel + " at " + light);
            }
        }
    }
}
