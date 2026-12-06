package com.goldskinmc.lightworks.beam;

/**
 * A lens's focus: 16 steps, as a redstone signal has, from the widest (0, {@value #WIDEST} times the light's own cone)
 * through the light as it comes ({@value #PLAIN}, 1x) to the narrowest (15, {@value #NARROWEST} times). The cone
 * itself follows through {@link ConeFalloff#focused}.
 */
public final class Focus {
    public static final int STEPS = 16;
    /** The step that leaves the light's cone as it is: where a newly fitted lens starts. */
    public static final int PLAIN = 8;
    public static final double WIDEST = 1.6;
    public static final double NARROWEST = 0.4;
    /** A focused beam reaches no farther than this, in blocks. */
    public static final double MAX_RANGE = 64;

    private Focus() {
    }

    /** How many times the light's own cone angles step {@code step} gives (clamped to 0-15). */
    public static double scale(int step) {
        int s = Math.max(0, Math.min(STEPS - 1, step));
        if (s <= PLAIN) {
            return WIDEST + (1 - WIDEST) * s / PLAIN;
        }
        return 1 + (NARROWEST - 1) * (s - PLAIN) / (STEPS - 1 - PLAIN);
    }
}
