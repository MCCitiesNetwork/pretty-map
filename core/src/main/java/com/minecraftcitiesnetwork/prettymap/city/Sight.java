package com.minecraftcitiesnetwork.prettymap.city;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/**
 * What of a world the map shows.
 *
 * @param roof  above this height nothing under a roof is drawn. Counts only for {@link WorldKind#ROOFED}
 * @param caves how many blocks daylight goes into caves and under roofs. What it never reaches is left out
 */
public record Sight(@NotNull WorldKind kind, int roof, int caves) {

    /** About here the Nether's halls end and its solid roof begins. */
    public static final int ROOF = 100;
    /** More would need a wider {@link PatchBuilder#MARGIN}, which costs a third more time for each patch. */
    public static final int DEEPEST = 30;

    public Sight {
        // One text for all that look the same, or a number that changes nothing would draw the world anew
        roof = kind == WorldKind.ROOFED ? Math.clamp(roof, PatchBuilder.BOTTOM + 1, PatchBuilder.BOTTOM + PatchBuilder.TALLEST) : ROOF;
        caves = Math.clamp(caves, 1, DEEPEST);
    }

    public static @NotNull Sight of(@NotNull WorldKind kind) {
        return new Sight(kind, ROOF, DEEPEST);
    }

    @Override
    public @NotNull String toString() {
        return this.kind.name().toLowerCase(Locale.ROOT) + " " + this.roof + " " + this.caves;
    }
}
