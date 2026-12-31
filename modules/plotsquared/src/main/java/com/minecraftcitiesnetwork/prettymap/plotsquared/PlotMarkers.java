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

    PlotMarkers(@NotNull PlotSettings settings, @NotNull Names names, @NotNull Messages messages, @NotNull ZoneId zone, @NotNull Heights heights) {
        this.settings = settings;
        this.names = names;
        this.cards = new PlotCards(settings, names, messages, zone);
        this.heights = heights;
    }

    /** @param worlds all names of the world that the areas are in, the usual one first */
    @NotNull Map<String, Marker> plots(@NotNull List<String> worlds, @NotNull List<AreaFacts> areas) {
        Map<String, Marker> markers = new HashMap<>();
        for (AreaFacts area : areas) {
            for (PlotGroup group : PlotGroup.of(area.plots())) {
                if (isShown(worlds, area, group)) {
                    add(markers, worlds, area, group);
                }
            }
        }
        return markers;
    }

    private boolean isShown(@NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotGroup group) {
        return this.settings.filter().showsAll() || this.settings.filter().shows(worlds,
                group.first().owner() == null ? List.of(SERVER)
                        : group.owners().stream().flatMap(owner -> Stream.of(owner.toString(), this.names.of(owner))).toList(),
                group.plots().stream().flatMap(plot -> Stream.concat(PlotColours.ids(worlds, area, plot),
                        Stream.of(plot.alias()).filter(alias -> !alias.isEmpty()))).map(name -> "plot:" + name).toList());
    }

    private void add(@NotNull Map<String, Marker> to, @NotNull List<String> worlds, @NotNull AreaFacts area, @NotNull PlotGroup group) {
        Map<String, String> words = this.cards.plot(area, group);
        CardText text = this.settings.texts().withAlias();
        String title = words.getOrDefault("alias", "").isEmpty() ? "" : text.title(words);
        if (title.isEmpty()) {
            text = this.settings.texts().plot();
            title = text.title(words);
        }
        String detail = text.details(words, Marker::plain);
        int colour = this.settings.colours().of(worlds, area, group, this.names, !group.is(PlotFacts::hidesInfo));
        String key = area.key(group.first().id());
        for (int i = 0; i < group.pieces().size(); i++) {
            PlotGroup.Outline piece = group.pieces().get(i);
            Marker.Builder land = Marker.ground(piece.corners());
            piece.holes().forEach(land::hole);
            to.put(i == 0 ? key : key + "#" + i, look(land, title, detail, colour));
        }
        if (this.settings.farthestNames() > 0) {
            // It says the same as the land, so the search lists only one of them
            Shape.Corner middle = group.middle();
            to.put("name:" + key, Marker.point(middle.x(), this.heights.at(area.world(), (int) middle.x(), (int) middle.z()), middle.z())
                    .icon("none").label(title).detail(detail).colour(colour).importance(group.plots().size())
                    .distance(0, this.settings.farthestNames()).build());
        }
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
