package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.Random;

/** The simplex noise by which the game gives the grass of swamps two colours. The numbers are the same as there. */
final class SwampNoise {

    private static final long SEED = 2345;
    private static final int SIZE = 256;
    /** How far a triangle of the grid is skewed to make half a square, and back. */
    private static final double SKEW = (Math.sqrt(3) - 1) / 2;
    private static final double BACK = (3 - Math.sqrt(3)) / 6;
    private static final double REACH = .5;
    private static final double SCALE = 70;
    /** The directions of the game's 3D noise, without their third number. */
    private static final int[][] WAYS = {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}, {1, 0}, {-1, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {0, 1}, {0, -1}};

    private final int[] mixed = new int[SIZE];

    SwampNoise() {
        Random random = new Random(SEED);
        for (int i = 0; i < 3; i++) {
            // The game begins with three numbers that do not matter here
            random.nextDouble();
        }
        for (int i = 0; i < SIZE; i++) {
            this.mixed[i] = i;
        }
        for (int i = 0; i < SIZE; i++) {
            int other = i + random.nextInt(SIZE - i);
            int kept = this.mixed[i];
            this.mixed[i] = this.mixed[other];
            this.mixed[other] = kept;
        }
    }

    /** Between -1 and 1. */
    float at(double x, double z) {
        double skew = (x + z) * SKEW;
        int gridX = (int) Math.floor(x + skew);
        int gridZ = (int) Math.floor(z + skew);
        double back = (gridX + gridZ) * BACK;
        double fromX = x - (gridX - back);
        double fromZ = z - (gridZ - back);
        int stepX = fromX > fromZ ? 1 : 0;
        return (float) (SCALE * (corner(gridX, gridZ, fromX, fromZ)
                + corner(gridX + stepX, gridZ + 1 - stepX, fromX - stepX + BACK, fromZ - (1 - stepX) + BACK)
                + corner(gridX + 1, gridZ + 1, fromX - 1 + 2 * BACK, fromZ - 1 + 2 * BACK)));
    }

    private double corner(int gridX, int gridZ, double x, double z) {
        double near = REACH - x * x - z * z;
        if (near < 0) {
            return 0;
        }
        int[] way = WAYS[this.mixed[gridX + this.mixed[gridZ & SIZE - 1] & SIZE - 1] % WAYS.length];
        return near * near * near * near * (way[0] * x + way[1] * z);
    }
}
