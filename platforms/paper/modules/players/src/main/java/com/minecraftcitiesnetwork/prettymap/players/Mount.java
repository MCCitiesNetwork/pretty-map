package com.minecraftcitiesnetwork.prettymap.players;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * What players ride: where its feet are, in tenths of a block, and which way it looks, from 0 to 359 degrees.
 *
 * @param id stays the same while it is there, so that pages let it glide
 * @param kind what it is, as rides.js names it
 * @param look the names of its pictures as {@link MountPictures} knows them, the lowest first, with a space between
 * @param tilt how many degrees it points up on a sloping rail, towards where its x points
 */
record Mount(int id, @NotNull String kind, @NotNull String look, int x, int y, int z, int turn, int tilt,
             @NotNull List<Rider> riders) {

    /** @param seat its number in rides.js */
    record Rider(@NotNull UUID player, int seat) {
    }

    /** What it is for whoever does not care how it holds itself. */
    @NotNull String animal() {
        return this.kind.equals("sitting-camel") ? "camel" : this.kind;
    }

    /** Whether only its place can be another one. */
    boolean isSameMount(@NotNull Mount other) {
        return this.id == other.id && this.kind.equals(other.kind) && this.look.equals(other.look) && this.riders.equals(other.riders);
    }
}
