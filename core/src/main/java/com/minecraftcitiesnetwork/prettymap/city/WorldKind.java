package com.minecraftcitiesnetwork.prettymap.city;

/** What a world is like, which decides what of it can be seen from above, and under what sky the page shows it. */
public enum WorldKind {

    /** Land and sea under an open sky. */
    LAND,
    /** Under a roof, as the Nether. The map is drawn as if the roof were lifted off. */
    ROOFED,
    /** Islands with nothing below them and no sea around them, as the End. */
    FLOATING
}
