package com.goldskinmc.lightworks.beam;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class FollowTest {
    private static final int[][] FACINGS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    @Test
    void anglesPointBackAlongTheDirectionForEveryMount() {
        for (int[] f : FACINGS) {
            for (int yaw = -165; yaw <= 180; yaw += 15) {
                for (int elevation = 0; elevation < 90; elevation += 10) {
                    double[] d = Aim.direction(f[0], f[1], f[2], yaw, elevation);
                    double[] angles = Follow.angles(f[0], f[1], f[2], d[0] * 7, d[1] * 7, d[2] * 7);
                    assertArrayEquals(d, Aim.direction(f[0], f[1], f[2], angles[0], angles[1]), 1e-9);
                    assertEquals(elevation, angles[1], 1e-9);
                }
            }
        }
    }

    @Test
    void aPointBehindTheMountGivesElevationZeroTowardIt() {
        // Floor mount (facing up): a point below and to the east
        double[] angles = Follow.angles(0, 1, 0, 5, -3, 0);
        double[] level = Follow.angles(0, 1, 0, 5, 0, 0);
        assertEquals(0, angles[1], 1e-9);
        assertEquals(level[0], angles[0], 1e-9);
    }

    @Test
    void straightOutAndZeroDirections() {
        assertEquals(90, Follow.angles(0, 1, 0, 0, 4, 0)[1], 1e-9);
        assertNull(Follow.angles(0, 1, 0, 0, 0, 0));
    }

    @Test
    void panTurnsTheShortWayAndNoFurtherThanTheStep() {
        assertEquals(5, Follow.panStep(170, -170, 5), 1e-9);
        assertEquals(-5, Follow.panStep(-170, 170, 5), 1e-9);
        assertEquals(2, Follow.panStep(10, 12, 5), 1e-9);
        assertEquals(0, Follow.panStep(10, 370, 5), 1e-9);
        assertEquals(0, Follow.panStep(10, 10, 0), 1e-9);
    }

    @Test
    void tiltMovesTowardTheTargetByAtMostTheStep() {
        assertEquals(13, Follow.tiltStep(10, 40, 3), 1e-9);
        assertEquals(38, Follow.tiltStep(40, 38, 3), 1e-9);
        assertEquals(20, Follow.tiltStep(20, 60, 0), 1e-9);
    }
}
