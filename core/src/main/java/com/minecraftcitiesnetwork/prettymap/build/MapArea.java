package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;

/**
 * The piece of a world that is on the map: round, or with corners.
 *
 * @param radius   how far it reaches from the middle, and with corners how far west and east
 * @param radiusZ  how far it reaches north and south when it has corners, or 0 when it is round
 * @param seaLevel the height of the first block above the sea
 */
public record MapArea(int middleX, int middleZ, int radius, int radiusZ, int seaLevel) {

    public MapArea(int middleX, int middleZ, int radius, int seaLevel) {
        this(middleX, middleZ, radius, 0, seaLevel);
    }

    public boolean isRound() {
        return this.radiusZ == 0;
    }

    /** How far it reaches north and south. */
    public int reachZ() {
        return isRound() ? this.radius : this.radiusZ;
    }

    /** How far it reaches at most. */
    public int reach() {
        return Math.max(this.radius, this.radiusZ);
    }

    public int west() {
        return Math.floorDiv(this.middleX - this.radius, GroundMap.STEP) * GroundMap.STEP;
    }

    public int north() {
        return Math.floorDiv(this.middleZ - reachZ(), GroundMap.STEP) * GroundMap.STEP;
    }

    /** How many steps of {@link GroundMap#STEP} blocks the map is wide and long. */
    public int steps() {
        int east = Math.floorDiv(this.middleX + this.radius, GroundMap.STEP) * GroundMap.STEP;
        int south = Math.floorDiv(this.middleZ + reachZ(), GroundMap.STEP) * GroundMap.STEP;
        return Math.max(east - west(), south - north()) / GroundMap.STEP + 1;
    }

    /** About how many patches lie in it. */
    public double patches() {
        double wide = 2.0 * this.radius;
        return (isRound() ? Math.PI / 4 * wide * wide : wide * 2 * this.radiusZ) / (Patch.SIZE * Patch.SIZE);
    }

    /** How many spots of 8 x 8 blocks the map is wide and long. */
    public int size() {
        return steps() * GroundMap.STEP / Patch.Ground.SPOT;
    }

    /** Whether any of the patch lies in it. */
    public boolean holds(int patchX, int patchZ) {
        return isRound() ? distance(patchX, patchZ) < this.radius
                : away(patchX * Patch.SIZE, this.middleX) < this.radius && away(patchZ * Patch.SIZE, this.middleZ) < this.radiusZ;
    }

    /** Whether the land around the block is drawn, which goes a little beyond the edge. */
    public boolean holdsBlock(int x, int z) {
        return holds(Math.floorDiv(x, Patch.SIZE), Math.floorDiv(z, Patch.SIZE));
    }

    /** Whether any patch in it looks at the chunk. */
    public boolean mayShow(int chunkX, int chunkZ) {
        double more = 2.0 * Patch.SIZE;
        int x = Math.abs(chunkX * 16 - this.middleX);
        int z = Math.abs(chunkZ * 16 - this.middleZ);
        return isRound() ? Math.hypot(x, z) < this.radius + more : x < this.radius + more && z < this.radiusZ + more;
    }

    double distance(int patchX, int patchZ) {
        return Math.hypot(away(patchX * Patch.SIZE, this.middleX), away(patchZ * Patch.SIZE, this.middleZ));
    }

    private static int away(int from, int middle) {
        return Math.max(0, Math.max(from - middle, middle - from - Patch.SIZE));
    }
}
