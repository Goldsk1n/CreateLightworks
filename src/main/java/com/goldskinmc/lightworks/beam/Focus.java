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
    /** How far a lens slides out along the beam from its widest focus to its narrowest, in blocks (2.5 pixels). */
    public static final double SLIDE = 2.5 / 16;
    /** How far in front of a light's own lens a fitted lens's glass sits at its widest focus, in blocks. */
    public static final double GLASS_AHEAD = 0.4 / 16;

    private Focus() {
    }

    /** How far the lens has slid out at step {@code step}, in blocks: none at the widest, {@link #SLIDE} at the narrowest. */
    public static double slide(int step) {
        return SLIDE * Math.max(0, Math.min(STEPS - 1, step)) / (STEPS - 1);
    }

    /**
     * How far, in blocks, a beam of {@code own} cone at focus {@code step} still gives at least {@code level} block light
     * where its centre lands: the light block before the spot takes the light on the axis, rounded
     * ({@link ConeFalloff#onAxis}), with the cone cut to {@code maxRange} (the server's longest beam,
     * {@link ConeFalloff#capped}). 0 if it never gives that much.
     */
    public static double reach(ConeFalloff own, int step, int level, double maxRange) {
        ConeFalloff cone = own.focused(scale(step)).capped(maxRange);
        double needed = level - 0.5;
        if (cone.intensity() < needed) {
            return 0;
        }
        // Full to fullRange, then falling linearly to nothing at range
        double far = cone.fullRange() + (cone.range() - cone.fullRange()) * (cone.intensity() - needed) / cone.intensity();
        return far;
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
