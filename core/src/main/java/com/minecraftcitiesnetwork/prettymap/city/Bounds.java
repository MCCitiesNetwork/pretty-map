package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/** Finds the box around columns that are named one by one. */
public final class Bounds {

    private int fromX = Integer.MAX_VALUE;
    private int fromZ = Integer.MAX_VALUE;
    private int endX = Integer.MIN_VALUE;
    private int endZ = Integer.MIN_VALUE;

    public void add(int x, int z) {
        this.fromX = Math.min(this.fromX, x);
        this.fromZ = Math.min(this.fromZ, z);
        this.endX = Math.max(this.endX, x + 1);
        this.endZ = Math.max(this.endZ, z + 1);
    }

    public boolean isEmpty() {
        return this.endX < this.fromX;
    }

    /** Only when it is not empty. */
    public @NotNull Box box() {
        return new Box(this.fromX, this.fromZ, this.endX - this.fromX, this.endZ - this.fromZ);
    }
}
