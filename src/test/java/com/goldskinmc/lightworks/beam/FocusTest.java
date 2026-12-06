package com.goldskinmc.lightworks.beam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FocusTest {
    private static final ConeFalloff SEARCHLIGHT = new ConeFalloff(6, 4, 32, 48, 15);
    private static final ConeFalloff FLOODLIGHT = new ConeFalloff(30, 15, 12, 20, 15);

    @Test
    void stepsRunFromWidestThroughPlainToNarrowest() {
        assertEquals(Focus.WIDEST, Focus.scale(0), 1e-9);
        assertEquals(1, Focus.scale(Focus.PLAIN), 1e-9);
        assertEquals(Focus.NARROWEST, Focus.scale(15), 1e-9);
        for (int s = 1; s < Focus.STEPS; s++) {
            assertTrue(Focus.scale(s) < Focus.scale(s - 1), "step " + s + " is not narrower");
        }
        assertEquals(Focus.WIDEST, Focus.scale(-3), 1e-9);
        assertEquals(Focus.NARROWEST, Focus.scale(99), 1e-9);
    }

    @Test
    void plainFocusIsTheSameCone() {
        assertSame(SEARCHLIGHT, SEARCHLIGHT.focused(Focus.scale(Focus.PLAIN)));
    }

    @Test
    void narrowerReachesFartherUpToTheCap() {
        ConeFalloff narrow = SEARCHLIGHT.focused(Focus.NARROWEST);
        assertEquals(6 * Focus.NARROWEST, narrow.coreDegrees(), 1e-9);
        assertEquals(4 * Focus.NARROWEST, narrow.edgeDegrees(), 1e-9);
        // sqrt(1 / 0.4) = 1.58 would give 76 blocks: capped at 64
        assertEquals(Focus.MAX_RANGE, narrow.range(), 1e-9);
        ConeFalloff flood = FLOODLIGHT.focused(Focus.NARROWEST);
        assertEquals(20 * Math.sqrt(1 / Focus.NARROWEST), flood.range(), 1e-9);
    }

    @Test
    void widerReachesLessFar() {
        ConeFalloff wide = SEARCHLIGHT.focused(Focus.WIDEST);
        assertEquals(6 * Focus.WIDEST, wide.coreDegrees(), 1e-9);
        assertEquals(48 * Math.sqrt(1 / Focus.WIDEST), wide.range(), 1e-9);
        // The widest Floodlight is still a valid cone (core and edge under 90 degrees)
        ConeFalloff flood = FLOODLIGHT.focused(Focus.WIDEST);
        assertEquals(48, flood.coreDegrees(), 1e-9);
    }

    @Test
    void lensSlidesOutAsTheFocusNarrows() {
        assertEquals(0, Focus.slide(0), 1e-12);
        assertEquals(Focus.SLIDE, Focus.slide(Focus.STEPS - 1), 1e-12);
        for (int step = 1; step < Focus.STEPS; step++) {
            assertTrue(Focus.slide(step) > Focus.slide(step - 1), "slide does not grow at step " + step);
        }
        // Out of range steps clamp, as the cone's do
        assertEquals(Focus.SLIDE, Focus.slide(40), 1e-12);
    }
}
