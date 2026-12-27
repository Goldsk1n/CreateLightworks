package com.goldskinmc.lightworks.beam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConeFalloffTest {
    private static final double EPS = 1e-9;
    // 10 degree core, 5 degree soft edge, full brightness to 32 blocks, dark at 48; beam along +Z
    private final ConeFalloff cone = new ConeFalloff(10, 5, 32, 48, 15);

    private double alongZ(double dx, double dy, double dz) {
        return cone.lightAt(dx, dy, dz, 0, 0, 1);
    }

    @Test
    void fullBrightnessUpToFullRange() {
        assertEquals(15, alongZ(0, 0, 1), EPS);
        assertEquals(15, alongZ(0, 0, 20), EPS);
        assertEquals(15, alongZ(0, 0, 32), EPS);
    }

    @Test
    void fadesLinearlyFromFullRangeToRange() {
        assertEquals(7.5, alongZ(0, 0, 40), EPS);
        assertEquals(15 * 4.0 / 16, alongZ(0, 0, 44), EPS);
    }

    @Test
    void onAxisMatchesLightAtOnTheAxis() {
        for (double d : new double[] {0.5, 10, 32, 33, 47.5}) {
            assertEquals(cone.onAxis(d), alongZ(0, 0, d), EPS);
        }
    }

    @Test
    void behindTheLightIsDark() {
        assertEquals(0, alongZ(0, 0, -5), EPS);
        assertEquals(0, alongZ(3, 0, 0), EPS);
    }

    @Test
    void atAndBeyondRangeIsDark() {
        assertEquals(0, alongZ(0, 0, 48), EPS);
        assertEquals(0, alongZ(0, 0, 60), EPS);
    }

    @Test
    void insideTheCoreIsAsBrightAsTheAxis() {
        double offAxis = 40 * Math.tan(Math.toRadians(8));
        assertEquals(alongZ(0, 0, 40), alongZ(offAxis, 0, 40), EPS);
    }

    @Test
    void softEdgeFadesBetweenCoreAndDark() {
        double inEdge = 10 * Math.tan(Math.toRadians(12.5));
        double light = alongZ(inEdge, 0, 10);
        assertTrue(light > 0 && light < alongZ(0, 0, 10), "edge light should be partial, was " + light);
        double outside = 10 * Math.tan(Math.toRadians(16));
        assertEquals(0, alongZ(outside, 0, 10), EPS);
    }

    @Test
    void resultDoesNotDependOnBeamDirection() {
        double alongX = cone.lightAt(40, 1, 0, 1, 0, 0);
        double s = Math.sqrt(0.5);
        double diagonal = cone.lightAt(40 * s, 1, 40 * s, s, 0, s);
        assertEquals(alongZ(1, 0, 40), alongX, EPS);
        assertEquals(alongX, diagonal, EPS);
    }

    @Test
    void rejectsInvalidShapes() {
        assertThrows(IllegalArgumentException.class, () -> new ConeFalloff(80, 10, 32, 48, 15));
        assertThrows(IllegalArgumentException.class, () -> new ConeFalloff(10, 5, 0, 0, 15));
        assertThrows(IllegalArgumentException.class, () -> new ConeFalloff(10, 5, 48, 48, 15));
        assertThrows(IllegalArgumentException.class, () -> new ConeFalloff(10, 5, 32, 48, 16));
    }
    @Test
    void outsideBeamNeverRulesOutALitPoint() {
        java.util.Random random = new java.util.Random(7);
        ConeFalloff[] shapes = {new ConeFalloff(4, 2, 32, 48, 15), new ConeFalloff(25, 10, 12, 20, 15)};
        int ruledOut = 0;
        for (int n = 0; n < 20000; n++) {
            ConeFalloff shape = shapes[n % 2];
            double[] a = unit(random);
            double[] u = BeamFrame.side(a[0], a[1], a[2]);
            double[] v = BeamFrame.up(a[0], a[1], a[2], u);
            double x = random.nextDouble() * 40 - 20;
            double y = random.nextDouble() * 40 - 20;
            double z = random.nextDouble() * 40 - 20;
            double radius = 0.7072;
            if (!shape.outsideBeam(x, y, z, a[0], a[1], a[2], u[0], u[1], u[2], v[0], v[1], v[2], 0.3, radius)) {
                continue;
            }
            ruledOut++;
            for (int k = 0; k < 20; k++) {
                double[] d = unit(random);
                double r = random.nextDouble() * radius;
                assertEquals(0, shape.lightInBeam(x + d[0] * r, y + d[1] * r, z + d[2] * r, a[0], a[1], a[2],
                        u[0], u[1], u[2], v[0], v[1], v[2], 0.3));
            }
        }
        assertTrue(ruledOut > 1000);
    }

    private static double[] unit(java.util.Random random) {
        double x = random.nextGaussian();
        double y = random.nextGaussian();
        double z = random.nextGaussian();
        double length = Math.sqrt(x * x + y * y + z * z);
        return new double[] {x / length, y / length, z / length};
    }

    /** A lens narrowing the beam spills less light round its spot: 15 at the own cone and wider, 10 at the narrowest. */
    @Test
    void narrowedBeamSpillsLess() {
        ConeFalloff own = new ConeFalloff(6, 4, 25, 48, 15);
        assertEquals(15, own.spill(), 1e-9);
        assertEquals(15, own.focused(Focus.WIDEST).spill(), 1e-9);
        assertEquals(15 - ConeFalloff.NARROWEST_SPILL_DROP, own.focused(Focus.NARROWEST).spill(), 1e-9);
        double middle = own.focused(Focus.scale(11)).spill();
        assertTrue(middle > 10 && middle < 15, "a middling narrow focus spills " + middle);
        // The spot keeps full light: only what spills round it is capped
        assertEquals(15, own.focused(Focus.NARROWEST).onAxis(5), 1e-9);
        assertEquals(10, own.focused(Focus.NARROWEST).spillOf(15), 1e-9);
        assertEquals(7, own.focused(Focus.NARROWEST).spillOf(7), 1e-9);
        // Cut short by the world's longest beam, it spills as little
        assertEquals(10, own.focused(Focus.NARROWEST).capped(32).spill(), 1e-9);
    }

    /** On a vehicle a quarter the size, a block of the world is four of its blocks: the same place gets the same light. */
    @Test
    void stretchedConeLightsTheSamePlaces() {
        ConeFalloff own = new ConeFalloff(18, 12, 12, 20, 15);
        for (double factor : new double[] {4, 1 / 3.0}) {
            ConeFalloff there = own.stretched(factor);
            for (double along = 0.5; along < 21; along += 0.7) {
                for (double across = 0; across < 12; across += 0.3) {
                    assertEquals(own.lightInBeam(across, 0, along, 0, 0, 1, 1, 0, 0, 0, 1, 0, 0.2),
                            there.lightInBeam(across * factor, 0, along * factor, 0, 0, 1, 1, 0, 0, 0, 1, 0, 0.2 * factor),
                            1e-6);
                }
            }
        }
    }
}
