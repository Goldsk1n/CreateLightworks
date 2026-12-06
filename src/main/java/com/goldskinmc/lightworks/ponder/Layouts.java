package com.goldskinmc.lightworks.ponder;

import net.minecraft.core.BlockPos;

/**
 * Where things stand in each Ponder scene, shared by the schematic generator ({@link PonderSchematics})
 * and the scenes ({@code LightworksScenes}) so the two never drift apart. Layer 0 is the base plate; the
 * default Ponder camera looks from the north-west (east is up-left on screen, south up-right), so
 * controls point at north and west faces.
 */
final class Layouts {
    /** 7x7 plate: a Searchlight with a wall to light and a lever beside it. */
    static final class Searchlight {
        static final int SIZE = 7;
        static final BlockPos LIGHT = new BlockPos(1, 1, 3);
        static final BlockPos LEVER = new BlockPos(1, 1, 4);
        static final BlockPos WALL_FROM = new BlockPos(6, 1, 2);
        static final BlockPos WALL_TO = new BlockPos(6, 3, 4);
        static final BlockPos TARGET = new BlockPos(6, 2, 3);
        static final BlockPos TARGET_AFTER_AIM = new BlockPos(6, 3, 2);
    }

    /** 7x7 plate: a Floodlight high on the side of a pillar, aimed at the ground. */
    static final class Floodlight {
        static final int SIZE = 9;
        static final int HEIGHT = 8;
        static final BlockPos PILLAR_FROM = new BlockPos(0, 1, 4);
        static final BlockPos PILLAR_TO = new BlockPos(0, 6, 4);
        static final BlockPos ARM_FROM = new BlockPos(1, 6, 4);
        static final BlockPos ARM_TO = new BlockPos(3, 6, 4);
        /** Hung from the arm, high enough for its whole wide beam to land on the plate, aimed or not. */
        static final BlockPos LIGHT = new BlockPos(3, 5, 4);
        static final BlockPos TARGET = new BlockPos(3, 0, 4);
        static final BlockPos TARGET_AFTER_AIM = new BlockPos(4, 0, 4);
    }

    /** 7x7 plate: a cart of brass casing with a lamp at each end; it travels east and back. */
    static final class Cart {
        static final int SIZE = 7;
        static final BlockPos BODY_FROM = new BlockPos(2, 1, 3);
        static final BlockPos BODY_TO = new BlockPos(4, 1, 3);
        static final BlockPos FRONT = new BlockPos(5, 1, 3);
        static final BlockPos REAR = new BlockPos(1, 1, 3);
    }

    /** 5x5 plate: creative motor, Pan-Tilt Head, Searchlight, with an analog lever beside the head. */
    static final class PanTilt {
        static final int SIZE = 5;
        static final BlockPos MOTOR = new BlockPos(2, 1, 2);
        static final BlockPos HEAD = new BlockPos(2, 2, 2);
        static final BlockPos LIGHT = new BlockPos(2, 3, 2);
        static final BlockPos LEVER_BASE = new BlockPos(2, 1, 3);
        static final BlockPos LEVER = new BlockPos(2, 2, 3);
    }

    /** 5x5 plate: creative motor under a Rotating Beacon. */
    static final class Beacon {
        static final int SIZE = 5;
        static final BlockPos MOTOR = new BlockPos(2, 1, 2);
        static final BlockPos BEACON = new BlockPos(2, 2, 2);
    }

    /** 5x5 plate: one Warning Light. */
    static final class Warning {
        static final int SIZE = 5;
        static final BlockPos LAMP = new BlockPos(2, 1, 2);
    }

    /** 7x7 plate: a strip of road between two rows of markers, with a lever beside one. */
    static final class Edge {
        static final int SIZE = 7;
        static final BlockPos STRIP_FROM = new BlockPos(2, 1, 0);
        static final BlockPos STRIP_TO = new BlockPos(4, 1, 6);
        static final BlockPos[] LEFT = {new BlockPos(1, 1, 1), new BlockPos(1, 1, 3), new BlockPos(1, 1, 5)};
        static final BlockPos[] RIGHT = {new BlockPos(5, 1, 1), new BlockPos(5, 1, 3), new BlockPos(5, 1, 5)};
    }

    /** 7x7 plate: a Searchlight aimed at a Beam Sensor on a wall, a Redstone Lamp under the sensor. */
    static final class Sensor {
        static final int SIZE = 7;
        static final BlockPos LIGHT = new BlockPos(1, 1, 3);
        static final BlockPos SENSOR = new BlockPos(5, 2, 3);
        /** Under the sensor, which powers it as a neighbour: it shows the signal's strength as a number. */
        static final BlockPos NIXIE = new BlockPos(5, 1, 3);
        static final BlockPos WALL_FROM = new BlockPos(6, 1, 2);
        static final BlockPos WALL_TO = new BlockPos(6, 3, 4);
    }

    /**
     * The Focusing Lens: first a Deployer with Sand Paper over a Depot, driven by a motor on its west; then a Searchlight
     * on the north face of a pillar in the south, pointing north and down at the plate (a light on the floor cannot aim
     * below level), so its lens faces the camera and its spot lands on the floor, with a lever beside the pillar.
     */
    static final class Lens {
        static final int SIZE = 7;
        static final int HEIGHT = 5;
        static final BlockPos DEPOT = new BlockPos(3, 1, 2);
        static final BlockPos DEPLOYER = new BlockPos(3, 3, 2);
        static final BlockPos MOTOR = new BlockPos(2, 3, 2);
        static final BlockPos PILLAR_FROM = new BlockPos(3, 1, 6);
        static final BlockPos PILLAR_TO = new BlockPos(3, 3, 6);
        static final BlockPos LIGHT = new BlockPos(3, 3, 5);
        static final BlockPos LEVER = new BlockPos(2, 1, 5);
        /** Where the beam lands: its top face. */
        static final BlockPos TARGET = new BlockPos(3, 0, 2);
    }

    /** Housings: three lights in a row before a wall. */
    static final class Housing {
        static final int SIZE = 7;
        static final BlockPos SEARCHLIGHT = new BlockPos(1, 1, 1);
        static final BlockPos WARNING = new BlockPos(1, 1, 3);
        static final BlockPos BEACON = new BlockPos(1, 1, 5);
        static final BlockPos WALL_FROM = new BlockPos(6, 1, 0);
        static final BlockPos WALL_TO = new BlockPos(6, 2, 2);
        static final BlockPos TARGET = new BlockPos(6, 2, 1);
    }

    /** The Flashlight's scene: items on a bare plate, and a water cauldron that comes up to wash one. */
    static final class Flashlight {
        static final int SIZE = 3;
        static final BlockPos ITEM = new BlockPos(1, 1, 1);
        static final BlockPos CAULDRON = new BlockPos(0, 1, 2);
        /** The plate's far corner from the cauldron, where the washed Flashlight lands: thrown to the middle it grazed the rim. */
        static final BlockPos WASHED = new BlockPos(2, 1, 0);
    }

    private Layouts() {
    }
}
