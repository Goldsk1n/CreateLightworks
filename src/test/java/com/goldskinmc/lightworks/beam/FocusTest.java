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

    /**
     * Brightness is capped at 15, so focus pays in reach: how far each light keeps light 15 and light 8 at its widest, with
     * no lens (the plain focus) and narrowest, at the default longest beam of 48 blocks. These are the lens tooltip's
     * numbers.
     */
    @Test
    void reachAtLightFifteenAndEight() {
        // Cut to 48 blocks, the narrowest Searchlight fades out over the last 12
        double[][] searchlight = {{25.7, 31.6}, {32.5, 40.0}, {36.4, 42.0}};
        double[][] flood = {{9.7, 12.6}, {12.3, 16.0}, {19.4, 25.3}};
        int[] steps = {0, Focus.PLAIN, Focus.STEPS - 1};
        for (int i = 0; i < 3; i++) {
            assertEquals(searchlight[i][0], Focus.reach(SEARCHLIGHT, steps[i], 15, 48), 0.05);
            assertEquals(searchlight[i][1], Focus.reach(SEARCHLIGHT, steps[i], 8, 48), 0.05);
            assertEquals(flood[i][0], Focus.reach(FLOODLIGHT, steps[i], 15, 48), 0.05);
            assertEquals(flood[i][1], Focus.reach(FLOODLIGHT, steps[i], 8, 48), 0.05);
        }
        // With the longest beam raised to 64 the narrowest Searchlight keeps its own reach
        assertEquals(43.4, Focus.reach(SEARCHLIGHT, Focus.STEPS - 1, 15, 64), 0.05);
        assertEquals(53.3, Focus.reach(SEARCHLIGHT, Focus.STEPS - 1, 8, 64), 0.05);
    }

    @Test
    void aCutConeFadesToNothingAtTheLimit() {
        ConeFalloff narrow = SEARCHLIGHT.focused(Focus.scale(Focus.STEPS - 1));
        ConeFalloff cut = narrow.capped(48);
        assertEquals(48, cut.range(), 1e-9);
        assertEquals(36, cut.fullRange(), 1e-9);
        assertEquals(15, cut.onAxis(30), 1e-9);
        assertEquals(1.25, cut.onAxis(47), 1e-9);
        assertEquals(0, cut.onAxis(48), 1e-9);
        // A cone ending short of the limit is left as it is; cut by 4, the Floodlight fades over the last quarter
        assertSame(SEARCHLIGHT, SEARCHLIGHT.capped(48));
        ConeFalloff flood = FLOODLIGHT.capped(16);
        assertEquals(12, flood.fullRange(), 1e-9);
        assertEquals(16, flood.range(), 1e-9);
    }
}
