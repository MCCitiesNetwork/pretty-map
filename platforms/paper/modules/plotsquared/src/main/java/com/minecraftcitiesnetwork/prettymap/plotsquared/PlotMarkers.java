package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups.Made;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Turns plots into markers, and shows them. Most plots stay as they are for long, and then nothing is made anew. For one thread only. */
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
    /** Groups that were joined before. */
    private Map<Here, PlotGroup> known = new HashMap<>();
    private Map<Here, PlotGroup> knownNext = new HashMap<>();
    private boolean isNew = true;

    /** The areas of a world. @param map where the map can have land, or null when it has none of this world */
    record InWorld(@NotNull Where where, @NotNull List<AreaFacts> areas, @Nullable Rectangle map) {
    }

    /** What tells one group of markers from another. @param key that of the first plot */
    private record Here(@NotNull Key world, @NotNull String key, boolean isFree) {
    }

    /** All that the markers of plots depend on. */
    private record Basis(@NotNull List<PlotFacts> plots, double height) {
    }

    /** The same for a free plot. */
    private record FreeBasis(@NotNull Rectangle land, double price) {
    }

    PlotMarkers(@NotNull PlotSettings settings, @NotNull Names names, @NotNull Messages messages, @NotNull ZoneId zone, @NotNull Heights heights) {
        this.settings = settings;
        this.names = names;
        this.cards = new PlotCards(settings, names, messages, zone);
        this.heights = heights;
    }

    /**
     * Shows all there is.
     *
     * @param on     the groups of these layers. Other markers than these must not have them at the same time
     * @param worlds those that are loaded
     * @param drawn  knows which land is on the map
     */
    void show(@NotNull MarkerGroups<Object> on, @NotNull Map<PlotLayer, MarkerLayer> layers, @NotNull List<InWorld> worlds, @NotNull FreePlots.Drawn drawn) {
        on.begin(this.names.refresh() || this.isNew);
        for (InWorld world : worlds) {
            for (AreaFacts area : world.areas) {
                for (List<PlotFacts> plots : PlotGroup.join(area.plots())) {
                    showPlots(on, layers, world.where, area, plots);
                }
                if (world.map != null) {
                    showFree(on, layers.get(PlotLayer.FREE), world.where, area, world.map, drawn);
                }
            }
        }
        on.end(worlds.stream().map(world -> world.where.world()).collect(Collectors.toSet()), null);
        this.isNew = false;
        this.known = this.knownNext;
        this.knownNext = new HashMap<>();
    }

    private void showPlots(@NotNull MarkerGroups<Object> on, @NotNull Map<PlotLayer, MarkerLayer> layers, @NotNull Where world, @NotNull AreaFacts area,
                           @NotNull List<PlotFacts> plots) {
        Here here = new Here(world.world(), area.key(plots.getFirst().id()), false);
        PlotGroup group = this.known.get(here);
        if (group == null || !group.plots().equals(plots)) {
            group = PlotGroup.of(plots);
        }
        this.knownNext.put(here, group);
        double height = heightAt(area, group.middle());
        Basis basis = new Basis(plots, height);
        if (on.isSame(here, basis)) {
            return;
        }
        List<Made> made = new ArrayList<>();
        if (isShown(world.names(), area, group)) {
            boolean mayTell = !group.is(PlotFacts::hidesInfo);
            PlotColours colours = this.settings.colours();
            markers(area, group, height, colours.of(world.names(), area, group, this.names, mayTell))
                    .forEach((id, marker) -> made.add(new Made(layers.get(PlotLayer.PLOTS), id, marker)));
            if (mayTell && group.first().price() > 0) {
                markers(area, group, height, colours.forSale()).forEach((id, marker) -> made.add(new Made(layers.get(PlotLayer.FOR_SALE), id, marker)));
            }
        }
        on.show(here, world.world(), basis, made);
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

    private void showFree(@NotNull MarkerGroups<Object> on, @NotNull MarkerLayer layer, @NotNull Where world, @NotNull AreaFacts area, @NotNull Rectangle map,
                          @NotNull FreePlots.Drawn drawn) {
        for (int[] plot : FreePlots.of(area, map, drawn, this.settings.mostFree())) {
            String id = plot[0] + ";" + plot[1];
            Here here = new Here(world.world(), area.key(id), true);
            Rectangle land = area.grid().of(plot[0], plot[1]);
            FreeBasis basis = new FreeBasis(land, area.price());
            if (!on.isSame(here, basis)) {
                Map<String, String> words = this.cards.free(area, id, land);
                CardText text = this.settings.texts().free();
                on.show(here, world.world(), basis, List.of(new Made(layer, here.key, look(Marker.ground(land.corners()), text.title(words),
                        text.details(words, Marker::plain), this.settings.colours().free()))));
            }
        }
    }
}
