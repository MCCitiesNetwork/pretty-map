package com.minecraftcitiesnetwork.prettymap.city;

import org.jetbrains.annotations.NotNull;

/** A rectangle of columns: where it starts, and how wide (x) and deep (z) it is. */
public record Box(int x, int z, int wide, int deep) {

    public int columns() {
        return this.wide * this.deep;
    }

    public int endX() {
        return this.x + this.wide;
    }

    public int endZ() {
        return this.z + this.deep;
    }

    public @NotNull Box grow(int by) {
        return new Box(this.x - by, this.z - by, this.wide + 2 * by, this.deep + 2 * by);
    }

    public @NotNull Box movedBy(int by) {
        return new Box(this.x + by, this.z + by, this.wide, this.deep);
    }

    /** The part of it that lies in the other one. */
    public @NotNull Box in(@NotNull Box other) {
        int fromX = Math.max(this.x, other.x);
        int fromZ = Math.max(this.z, other.z);
        return new Box(fromX, fromZ, Math.max(0, Math.min(endX(), other.endX()) - fromX),
                Math.max(0, Math.min(endZ(), other.endZ()) - fromZ));
    }

    public boolean meets(@NotNull Box other) {
        return in(other).columns() > 0;
    }

    /** The smallest one that holds both. */
    public @NotNull Box with(@NotNull Box other) {
        int fromX = Math.min(this.x, other.x);
        int fromZ = Math.min(this.z, other.z);
        return new Box(fromX, fromZ, Math.max(endX(), other.endX()) - fromX, Math.max(endZ(), other.endZ()) - fromZ);
    }

    /** Grows until it starts and ends on multiples of a number. */
    public @NotNull Box onMultiplesOf(int step) {
        int fromX = Math.floorDiv(this.x, step) * step;
        int fromZ = Math.floorDiv(this.z, step) * step;
        return new Box(fromX, fromZ, Math.ceilDiv(endX(), step) * step - fromX,
                Math.ceilDiv(endZ(), step) * step - fromZ);
    }

    /** The same place in cells that are so many times as wide. */
    public @NotNull Box dividedBy(int by) {
        return new Box(this.x / by, this.z / by, this.wide / by, this.deep / by);
    }
}
