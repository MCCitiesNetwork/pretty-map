package com.minecraftcitiesnetwork.prettymap.build;

/**
 * Which columns of blocks of a world are drawn. The thread that draws asks for many of them, so it has to be quick, and
 * always give the same answer. Give the map another one when the land is another one.
 */
@FunctionalInterface
public interface Land {

    boolean holds(int blockX, int blockZ);
}
