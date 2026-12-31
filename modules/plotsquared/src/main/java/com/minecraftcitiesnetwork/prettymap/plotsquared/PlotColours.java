package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which colour a plot has. What stands first here counts first, but for the colour of all other plots.
 *
 * @param serverPlots        null when they look like all others, as with the next two
 * @param isOneForEachOwner  whether owners without a choice of their own get a colour made from their UUID
 * @param ofOwners           by the name in small letters or the UUID
 * @param ofPlots            by the id, with or without the name of the world
 * @param ofWorlds           by the name of the world, or of the world and the plot area
 */
record PlotColours(int plots, int free, @Nullable Integer serverPlots, @Nullable Integer forSale, @Nullable Integer done,
                   boolean isOneForEachOwner, @NotNull Map<String, Integer> ofOwners, @NotNull Map<String, Integer> ofPlots,
                   @NotNull Map<String, Integer> ofWorlds) {

    /**
     * @param worlds all names of the world
     * @param mayTell whether strangers may know more than that somebody has this plot
     */
    int of(@NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotGroup group, @NotNull Names names, boolean mayTell) {
        Integer own = first(this.ofPlots, group.plots().stream().flatMap(plot -> ids(worlds, area, plot)));
        if (own != null) {
            return own;
        }
        PlotFacts plot = group.first();
        UUID owner = plot.owner();
        if (mayTell) {
            Integer chosen = owner == null ? null : first(this.ofOwners, Stream.of(owner.toString(), names.of(owner)));
            if (chosen != null) {
                return chosen;
            }
            if (this.forSale != null && plot.price() > 0) {
                return this.forSale;
            }
            if (this.done != null && plot.done() > 0) {
                return this.done;
            }
            if (this.serverPlots != null && owner == null) {
                return this.serverPlots;
            }
        }
        Integer ofWorld = first(this.ofWorlds, Stream.concat(worlds.stream().map(world -> world + ";" + area.part()), worlds.stream()));
        if (ofWorld != null) {
            return ofWorld;
        }
        return mayTell && this.isOneForEachOwner && owner != null ? OwnColour.of(owner) : this.plots;
    }

    /** All that somebody can write to mean this plot. */
    static @NotNull Stream<String> ids(@NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotFacts plot) {
        String id = area.key(plot.id());
        return Stream.concat(Stream.of(plot.id(), id), worlds.stream().map(world -> world + ";" + id));
    }

    private static @Nullable Integer first(@NotNull Map<String, Integer> of, @NotNull Stream<String> names) {
        return of.isEmpty() ? null : names.map(name -> of.get(name.toLowerCase(Locale.ROOT))).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
