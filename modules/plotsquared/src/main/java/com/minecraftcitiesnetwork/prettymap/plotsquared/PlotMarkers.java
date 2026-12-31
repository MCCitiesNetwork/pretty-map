package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** Turns plots into markers. For one thread only. */
final class PlotMarkers {

    /** Tells the height of the roofs at a place. */
    @FunctionalInterface
    interface Heights {

        double at(@NotNull String world, int x, int z);
    }

    /** What the owner of the server calls it when a plot belongs to nobody else. */
    private static final String SERVER = "server";

    private final PlotSettings settings;
    private final Names names;
    private final PlotCards cards;
    private final Heights heights;
    /** What the last look at each world showed, by the first plot of each group. Most plots stay as they are for long. */
    private final Map<String, Map<String, Shown>> last = new HashMap<>();

    /**
     * @param markers all that a group of plots looks like, by their ids. Empty when it must not be shown
     * @param forSale the same for the layer of plots for sale. Empty when nobody can buy it
     */
    private record Shown(@NotNull List<PlotFacts> plots, @NotNull Shape.Corner middle, double height, @NotNull Map<String, Marker> markers,
                         @NotNull Map<String, Marker> forSale) {
    }

    PlotMarkers(@NotNull PlotSettings settings, @NotNull Names names, @NotNull Messages messages, @NotNull ZoneId zone, @NotNull Heights heights) {
        this.settings = settings;
        this.names = names;
        this.cards = new PlotCards(settings, names, messages, zone);
        this.heights = heights;
    }

    /**
     * All plots and those for sale.
     *
     * @param worlds all names of the world that the areas are in, the usual one first
     */
    @NotNull Map<PlotLayer, Map<String, Marker>> plots(@NotNull List<String> worlds, @NotNull List<AreaFacts> areas) {
        if (this.names.refresh()) {
            this.last.clear();
        }
        Map<String, Shown> before = this.last.getOrDefault(worlds.getFirst(), Map.of());
        Map<String, Shown> now = new HashMap<>();
        Map<String, Marker> markers = new HashMap<>();
        Map<String, Marker> forSale = new HashMap<>();
        for (AreaFacts area : areas) {
            for (List<PlotFacts> plots : PlotGroup.join(area.plots())) {
                String key = area.key(plots.getFirst().id());
                Shown shown = before.get(key);
                if (shown == null || !shown.plots.equals(plots) || shown.height != heightAt(area, shown.middle)) {
                    shown = show(worlds, area, PlotGroup.of(plots));
                }
                now.put(key, shown);
                markers.putAll(shown.markers);
                forSale.putAll(shown.forSale);
            }
        }
        this.last.put(worlds.getFirst(), now);
        return Map.of(PlotLayer.PLOTS, markers, PlotLayer.FOR_SALE, forSale);
    }

    private boolean isShown(@NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotGroup group) {
        return this.settings.filter().showsAll() || this.settings.filter().shows(worlds,
                group.first().owner() == null ? List.of(SERVER)
                        : group.owners().stream().flatMap(owner -> Stream.of(owner.toString(), this.names.of(owner))).toList(),
                group.plots().stream().flatMap(plot -> Stream.concat(PlotColours.ids(worlds, area, plot),
                        Stream.of(plot.alias()).filter(alias -> !alias.isEmpty()))).map(name -> "plot:" + name).toList());
    }

    /** Where no names are wanted, heights change nothing. */
    private double heightAt(@NotNull AreaFacts area, @NotNull Shape.Corner middle) {
        return this.settings.farthestNames() > 0 ? this.heights.at(area.world(), (int) middle.x(), (int) middle.z()) : 0;
    }

    private @NotNull Shown show(@NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotGroup group) {
        double height = heightAt(area, group.middle());
        if (!isShown(worlds, area, group)) {
            return new Shown(group.plots(), group.middle(), height, Map.of(), Map.of());
        }
        boolean mayTell = !group.is(PlotFacts::hidesInfo);
        PlotColours colours = this.settings.colours();
        return new Shown(group.plots(), group.middle(), height, markers(area, group, height, colours.of(worlds, area, group, this.names, mayTell)),
                mayTell && group.first().price() > 0 ? markers(area, group, height, colours.forSale()) : Map.of());
    }

    private @NotNull Map<String, Marker> markers(@NotNull AreaFacts area, @NotNull PlotGroup group, double height, int colour) {
        Map<String, String> words = this.cards.plot(area, group);
        CardText text = this.settings.texts().withAlias();
        String title = words.getOrDefault("alias", "").isEmpty() ? "" : text.title(words);
        if (title.isEmpty()) {
            text = this.settings.texts().plot();
            title = text.title(words);
        }
        String detail = text.details(words, Marker::plain);
        String key = area.key(group.first().id());
        Map<String, Marker> markers = new HashMap<>();
        for (int i = 0; i < group.pieces().size(); i++) {
            PlotGroup.Outline piece = group.pieces().get(i);
            Marker.Builder land = Marker.ground(piece.corners());
            piece.holes().forEach(land::hole);
            markers.put(i == 0 ? key : key + "#" + i, look(land, title, detail, colour));
        }
        if (this.settings.farthestNames() > 0) {
            // It says the same as the land, so the search lists only one of them
            markers.put("name:" + key, Marker.point(group.middle().x(), height, group.middle().z()).icon("none").label(title).detail(detail)
                    .colour(colour).importance(group.plots().size()).distance(0, this.settings.farthestNames()).build());
        }
        return markers;
    }

    private @NotNull Marker look(@NotNull Marker.Builder land, @NotNull String title, @NotNull String detail, int colour) {
        land.label(title).detail(detail).colour(colour).fill(colour, this.settings.opacity()).width(this.settings.width());
        return this.settings.hidesFromAfar() ? land.distance(0, this.settings.farthest()).build() : land.build();
    }

    /** @param map where the map of this world can have land */
    @NotNull Map<String, Marker> free(@NotNull List<AreaFacts> areas, @NotNull Rectangle map, @NotNull FreePlots.Drawn drawn) {
        Map<String, Marker> markers = new HashMap<>();
        for (AreaFacts area : areas) {
            for (int[] plot : FreePlots.of(area, map, drawn, this.settings.mostFree())) {
                String id = plot[0] + ";" + plot[1];
                Rectangle land = area.grid().of(plot[0], plot[1]);
                Map<String, String> words = this.cards.free(area, id, land);
                CardText text = this.settings.texts().free();
                markers.put(area.key(id), look(Marker.ground(land.corners()), text.title(words), text.details(words, Marker::plain),
                        this.settings.colours().free()));
            }
        }
        return markers;
    }
}
