package com.minecraftcitiesnetwork.prettymap.api;

/**
 * How high a place is, as y in the world: where somebody would stand on it. {@link PrettyMapApi#heights} says how exact
 * that is.
 *
 * @param ground the ground there, without the houses and trees that stand on it
 * @param roof   the highest thing there: a roof, a treetop, the water, or the ground itself
 */
public record Heights(int ground, int roof) {
}
