package com.goldskinmc.lightworks.beam;

/**
 * Light level inside a cone-shaped beam, on the 0 to 15 scale LambDynamicLights' {@code lightAtPos} uses.
 * A fully lit core cone is surrounded by a soft edge where light fades to zero. Along the axis the beam
 * keeps full brightness out to {@code fullRange}, then fades linearly to zero at {@code range}.
 * <p>
 * Pure maths with no Minecraft classes, so it is unit-tested without booting the game.
 */
public final class ConeFalloff {
    /** Share of the square beam's half-width its light fades over, at the edge. */
    private static final double BEAM_FADE_SHARE = 0.25;
    /** The fade is at least this wide, in blocks, so it stays smooth on a near wall. */
    private static final double BEAM_FADE_MIN = 0.4;
    /** A cone cut short ({@link #capped}) fades out over at most this share of its new reach. */
    private static final double CAP_FADE_SHARE = 0.25;
    /**
     * How many light levels a lens at its narrowest takes off the light the beam leaves round where it lands (owner,
     * Dec 12: a focused beam spilled as much light round its spot as a wide one): 15 becomes 10.
     */
    static final double NARROWEST_SPILL_DROP = 5;

    private final double coreDegrees;
    private final double edgeDegrees;
    private final double cosCore;
    private final double cosEdge;
    private final double fullRange;
    private final double range;
    private final double intensity;
    /** Most block light the beam leaves where it lands; below {@link #intensity} once a lens narrows it. */
    private final double spill;
    /** Tangent of the visible half-angle, the core plus half the soft edge: how fast the square beam widens. */
    private final double visibleSpread;
    /** {@link #BEAM_FADE_MIN} in this cone's unit of length, which is not a block on a resized vehicle ({@link #stretched}). */
    private final double fadeMin;

    /**
     * @param coreDegrees angle between the beam axis and the edge of the fully lit core
     * @param edgeDegrees width of the soft edge outside the core, where light fades to zero
     * @param fullRange   distance along the axis that stays at full brightness, in blocks
     * @param range       distance along the axis where light reaches zero, in blocks
     * @param intensity   light level on the axis within {@code fullRange}, 0 to 15
     */
    public ConeFalloff(double coreDegrees, double edgeDegrees, double fullRange, double range, double intensity) {
        this(coreDegrees, edgeDegrees, fullRange, range, intensity, intensity, BEAM_FADE_MIN);
    }

    private ConeFalloff(double coreDegrees, double edgeDegrees, double fullRange, double range, double intensity,
            double spill, double fadeMin) {
        if (coreDegrees < 0 || edgeDegrees < 0 || coreDegrees + edgeDegrees >= 90) {
            throw new IllegalArgumentException("Cone angles must be non-negative and total under 90 degrees");
        }
        if (range <= 0 || fullRange < 0 || fullRange >= range) {
            throw new IllegalArgumentException("Ranges must satisfy 0 <= fullRange < range");
        }
        if (intensity < 0 || intensity > 15) {
            throw new IllegalArgumentException("Intensity must be between 0 and 15");
        }
        this.coreDegrees = coreDegrees;
        this.edgeDegrees = edgeDegrees;
        this.cosCore = Math.cos(Math.toRadians(coreDegrees));
        this.cosEdge = Math.cos(Math.toRadians(coreDegrees + edgeDegrees));
        this.fullRange = fullRange;
        this.range = range;
        this.intensity = intensity;
        this.spill = Math.min(spill, intensity);
        this.fadeMin = fadeMin;
        this.visibleSpread = Math.tan(Math.toRadians(coreDegrees + edgeDegrees / 2));
    }

    /**
     * The most light, 0 to 15, the beam leaves as block light round where it lands (light blocks, dynamic light, and the
     * colour a dyed beam gives that light). A beam narrowed by a lens keeps its light in its spot and spills less round
     * it; the spot itself, the visible beam and Beam Sensors keep {@link #intensity}.
     */
    public double spill() {
        return spill;
    }

    /** {@code light} as block light round the spot: no more than {@link #spill}. */
    public double spillOf(double light) {
        return Math.min(light, spill);
    }

    public double range() {
        return range;
    }

    public double fullRange() {
        return fullRange;
    }

    public double intensity() {
        return intensity;
    }

    public double coreDegrees() {
        return coreDegrees;
    }

    public double edgeDegrees() {
        return edgeDegrees;
    }

    /**
     * This cone through a lens focused to {@code scale} times its angles ({@link Focus}): narrower reaches farther, by
     * the square root of how much narrower, wider less far, never past {@value Focus#MAX_RANGE} blocks (or past this
     * cone's own range, if that is longer). Brightness is unchanged.
     */
    public ConeFalloff focused(double scale) {
        if (scale == 1) {
            return this;
        }
        double reach = Math.sqrt(1 / scale);
        double cap = Math.max(range, Focus.MAX_RANGE);
        reach = Math.min(reach, cap / range);
        // Only narrower than the light's own cone spills less, down by NARROWEST_SPILL_DROP at the narrowest
        double narrowing = scale >= 1 ? 0 : Math.min(1, (1 - scale) / (1 - Focus.NARROWEST));
        return new ConeFalloff(coreDegrees * scale, edgeDegrees * scale, fullRange * reach, range * reach, intensity,
                spill - NARROWEST_SPILL_DROP * narrowing, fadeMin);
    }

    /**
     * This cone with every length {@code factor} times as long, its angles and light unchanged: the same beam measured in
     * the blocks of a vehicle {@code 1 / factor} times the normal size.
     */
    public ConeFalloff stretched(double factor) {
        return factor == 1 ? this : new ConeFalloff(coreDegrees, edgeDegrees, fullRange * factor, range * factor,
                intensity, spill, fadeMin * factor);
    }

    /**
     * This cone reaching no farther than {@code max} blocks. Its light still fades to nothing at the new end rather than
     * stopping there: over its own fade or a quarter of {@code max}, whichever is shorter, with full light kept up to
     * where that fade starts. Unchanged if it never reached that far.
     */
    public ConeFalloff capped(double max) {
        if (range <= max) {
            return this;
        }
        double fade = Math.min(range - fullRange, max * CAP_FADE_SHARE);
        return new ConeFalloff(coreDegrees, edgeDegrees, Math.min(fullRange, max - fade), max, intensity, spill,
                fadeMin);
    }

    /**
     * True when no point within {@code radius} of offset (dx, dy, dz) gets light from the square beam of
     * {@link #lightInBeam}: a quick test before working out many points round it.
     */
    public boolean outsideBeam(double dx, double dy, double dz, double ax, double ay, double az, double ux, double uy,
            double uz, double vx, double vy, double vz, double lensHalf, double radius) {
        double along = dx * ax + dy * ay + dz * az;
        if (along + radius <= 0 || along - radius >= range) {
            return true;
        }
        double across = Math.max(Math.abs(dx * ux + dy * uy + dz * uz), Math.abs(dx * vx + dy * vy + dz * vz));
        // The square is widest at the far end of the reach, and the point may lie radius nearer the axis
        return across - radius >= lensHalf + Math.max(0, along + radius) * visibleSpread;
    }

    /** Light on the beam axis at {@code distance} blocks from the origin. */
    public double onAxis(double distance) {
        if (distance <= 0 || distance >= range) {
            return 0;
        }
        if (distance <= fullRange) {
            return intensity;
        }
        return intensity * (range - distance) / (range - fullRange);
    }

    /**
     * Light at offset (dx, dy, dz) from the beam origin, for a beam pointing along the unit vector
     * (ax, ay, az).
     */
    public double lightAt(double dx, double dy, double dz, double ax, double ay, double az) {
        double along = dx * ax + dy * ay + dz * az;
        if (along <= 0 || along >= range) {
            return 0;
        }
        double cos = along / Math.sqrt(dx * dx + dy * dy + dz * dz);
        double angular;
        if (cos >= cosCore) {
            angular = 1;
        } else if (cos <= cosEdge) {
            return 0;
        } else {
            angular = (cos - cosEdge) / (cosCore - cosEdge);
        }
        return onAxis(along) * angular;
    }

    /**
     * Light at offset (dx, dy, dz) from the beam origin inside the square beam the player sees, across the axes
     * (ux, uy, uz) and (vx, vy, vz) (see {@link BeamFrame}). The square starts as the lens, {@code lensHalf}
     * from the axis, and widens at the visible half-angle, the core plus half the soft edge. Light is even
     * across most of it and fades smoothly to nothing just at its edge.
     */
    public double lightInBeam(double dx, double dy, double dz, double ax, double ay, double az,
            double ux, double uy, double uz, double vx, double vy, double vz, double lensHalf) {
        double along = dx * ax + dy * ay + dz * az;
        if (along <= 0 || along >= range) {
            return 0;
        }
        double across = Math.max(Math.abs(dx * ux + dy * uy + dz * uz), Math.abs(dx * vx + dy * vy + dz * vz));
        double half = lensHalf + along * visibleSpread;
        double fade = Math.min(half, Math.max(half * BEAM_FADE_SHARE, fadeMin));
        double t = (half - across) / fade;
        if (t <= 0) {
            return 0;
        }
        return t >= 1 ? onAxis(along) : onAxis(along) * t * t * (3 - 2 * t);
    }
}
