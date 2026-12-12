package com.goldskinmc.lightworks.content;

import com.goldskinmc.lightworks.beam.Focus;

/**
 * Client: how far a fitted Focusing Lens is drawn slid out, gliding to a new focus over about 8 ticks rather than
 * jumping. Ticked by the light's block entity; copies inside a contraption, which do not tick, show the focus as it is.
 */
public final class LensGlide {
    private float shown = Float.NaN;
    private float lastShown = Float.NaN;

    /** Once a client tick. */
    public void tick(LightState state) {
        float target = state.lens() ? (float) Focus.slide(state.focusStep()) : 0;
        if (Float.isNaN(shown)) {
            shown = target;
        }
        lastShown = shown;
        float step = (float) Focus.SLIDE / 8;
        shown += Math.max(-step, Math.min(step, target - shown));
    }

    /** How far the lens is slid out at this frame, in blocks; -1 without a lens. */
    public float slide(LightState state, float partialTick) {
        if (!state.lens()) {
            return -1;
        }
        if (Float.isNaN(shown)) {
            return (float) Focus.slide(state.focusStep());
        }
        return lastShown + (shown - lastShown) * partialTick;
    }

    /** True while the lens glides to a new focus, so its drawing moves between ticks. */
    public boolean gliding() {
        return !Float.isNaN(shown) && shown != lastShown;
    }
}
