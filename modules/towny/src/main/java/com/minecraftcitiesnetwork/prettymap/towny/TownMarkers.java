package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.claims.Piece;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Turns towns, nations and plots into markers. For one thread only. */
final class TownMarkers {

    /** Tells how high something has to be to stand on whatever is there. */
    @FunctionalInterface
    interface Ground {

        double at(@NotNull String world, int x, int z);
    }

    private static final double ANY_DISTANCE = 1e9;
    /** Icons would be half in the ground where somebody stands. */
    private static final double ABOVE_GROUND = 1;
    /** Where there is no room for all names, those of nations come first, then the largest towns. */
    private static final int NATION = 1_000_000_000;
    private static final double NATION_NAME = 1.6;

    /** Land that was cut into pieces before. Most towns have the same as the last time. */
    private record Known(@NotNull Blocks blocks, int size, @NotNull List<Piece> pieces) {
    }

    private record Place(@NotNull String world, double x, double y, double z) {
    }

    /** What makes plots side by side one on the map. */
    private record Together(@NotNull String kind, @NotNull String name, @Nullable UUID group, @Nullable String owner) {
    }

    private final TownSettings settings;
    private final TownCards cards;
    private final Map<String, String> ownIcons;
    private final Ground ground;
    private Map<String, Known> known = new HashMap<>();
    private Map<String, Known> knownNext = new HashMap<>();

    /** @param ownIcons what the icons that come with the module are called on the map */
    TownMarkers(@NotNull TownSettings settings, @NotNull Map<String, String> ownIcons, @NotNull ZoneId zone,
                @NotNull Messages messages, @NotNull Ground ground) {
        this.settings = settings;
        this.cards = new TownCards(settings, messages, zone);
        this.ownIcons = ownIcons;
        this.ground = ground;
    }

    /**
     * All markers of each layer, by the name of the world.
     *
     * @param worlds    all names of each world, the usual one first
     * @param blockSize how many blocks wide a town block is on this server
     */
    @NotNull Map<String, Map<TownLayer, Map<String, Marker>>> of(@NotNull List<List<String>> worlds, @NotNull List<TownFacts> towns,
                                                                @NotNull List<NationFacts> nations, int blockSize) {
        Realm realm = new Realm(this.settings.filter(), worlds, towns, nations);
        Map<String, Map<TownLayer, Map<String, Marker>>> all = new LinkedHashMap<>();
        for (List<String> world : worlds) {
            Map<TownLayer, Map<String, Marker>> layers = new EnumMap<>(TownLayer.class);
            for (TownLayer layer : TownLayer.values()) {
                layers.put(layer, new LinkedHashMap<>());
            }
            new WorldMarkers(realm, world, blockSize, layers).add();
            all.put(world.getFirst(), layers);
        }
        this.known = this.knownNext;
        this.knownNext = new HashMap<>();
        return all;
    }

    /** @param key the same each time for the same land */
    private @NotNull List<Piece> pieces(@NotNull String key, @NotNull Blocks blocks, int size) {
        Known before = this.known.get(key);
        Known now = before != null && before.size == size && before.blocks.equals(blocks) ? before
                : new Known(blocks, size, Piece.of(blocks, size));
        this.knownNext.put(key, now);
        return now.pieces;
    }

    private @NotNull Marker area(@NotNull Piece piece, int colour, @NotNull CardText text, @NotNull Map<String, String> words) {
        return piece.marker().label(text.title(words)).detail(text.details(words, Marker::plain)).colour(colour)
                .fill(colour, this.settings.opacity()).width(this.settings.width()).build();
    }

    private static @NotNull Marker.Builder sign(@NotNull Place place, @NotNull CardText text, @NotNull Map<String, String> words) {
        return Marker.point(place.x, place.y, place.z).label(text.title(words)).detail(text.details(words, Marker::plain));
    }

    /** Fills the layers of one world. */
    private final class WorldMarkers {

        private final Realm realm;
        private final List<String> names;
        private final String world;
        private final int blockSize;
        private final Map<TownLayer, Map<String, Marker>> layers;
        private final Map<UUID, Place> signs = new HashMap<>();
        private final Map<UUID, List<TownFacts>> ofNations = new LinkedHashMap<>();

        WorldMarkers(@NotNull Realm realm, @NotNull List<String> names, int blockSize,
                     @NotNull Map<TownLayer, Map<String, Marker>> layers) {
            this.realm = realm;
            this.names = names;
            this.world = names.getFirst();
            this.blockSize = blockSize;
            this.layers = layers;
        }

        void add() {
            for (TownFacts town : this.realm.townsIn(this.world)) {
                addTown(town);
                TownFacts.Land land = land(town);
                addPlotsForSale(town, land.plots());
                addPlots(town, land.plots());
            }
            this.ofNations.forEach((id, towns) -> addNation(Objects.requireNonNull(this.realm.nation(this.names, id)), towns));
        }

        private @NotNull TownFacts.Land land(@NotNull TownFacts town) {
            return Objects.requireNonNull(town.land().get(this.world));
        }

        /** Its land and its icons. The icons are there however somebody looks at the map. */
        private void addTown(@NotNull TownFacts town) {
            UUID id = town.facts().id();
            Map<String, String> words = TownMarkers.this.cards.town(this.realm, this.names, town, this.blockSize);
            TownTexts texts = TownMarkers.this.settings.texts();
            TownFacts.Land land = land(town);
            List<Piece> pieces = pieces(id + "@" + this.world, land.blocks(), this.blockSize);
            boolean hasNation = this.realm.nation(this.names, town.nation()) != null;
            if (hasNation) {
                this.ofNations.computeIfAbsent(town.nation(), nation -> new ArrayList<>()).add(town);
            }
            for (Piece piece : pieces) {
                String key = id + "/" + piece.name();
                this.layers.get(TownLayer.TOWNS).put(key, area(piece, colour(town.facts()), texts.town(), words));
                if (!hasNation) {
                    this.layers.get(TownLayer.NATIONS).put(key,
                            area(piece, TownMarkers.this.settings.colourWithoutNation(), texts.town(), words));
                }
            }
            Place place = placeOf(town.facts(), pieces.getFirst());
            this.signs.put(id, place);
            String icon = town.ruined() != null ? TownSettings.RUINED : town.isCapital() ? TownSettings.CAPITAL : TownSettings.TOWN;
            addIcon(id.toString(), sign(place, texts.town(), words).importance(this.realm.blocks(town))
                    .distance(0, TownMarkers.this.settings.farthestTowns()), icon);
            // The largest piece has the icon of the town
            for (Piece piece : pieces.subList(1, pieces.size())) {
                if (land.outposts().stream().anyMatch(piece.blocks()::has)) {
                    addIcon(id + "/" + piece.name() + "/outpost", sign(middleOf(piece), texts.outpost(), words)
                            .distance(0, TownMarkers.this.settings.farthestOutposts()), TownSettings.OUTPOST);
                }
            }
        }

        private void addIcon(@NotNull String key, @NotNull Marker.Builder sign, @NotNull String icon) {
            Marker marker = SettingReader.wear(sign.size(TownMarkers.this.settings.size()),
                    TownMarkers.this.settings.icons().get(icon), TownMarkers.this.ownIcons).build();
            this.layers.get(TownLayer.TOWNS).put(key, marker);
            this.layers.get(TownLayer.NATIONS).put(key, marker);
        }

        private void addNation(@NotNull NationFacts nation, @NotNull List<TownFacts> towns) {
            UUID id = nation.facts().id();
            Map<String, String> words = TownMarkers.this.cards.nation(this.realm, this.names, nation, this.blockSize);
            CardText text = TownMarkers.this.settings.texts().nation();
            List<Piece> pieces = pieces(id + "@" + this.world, Blocks.together(towns.stream().map(town -> land(town).blocks()).toList()),
                    this.blockSize);
            for (Piece piece : pieces) {
                this.layers.get(TownLayer.NATIONS).put(id + "/" + piece.name(), area(piece, colour(nation.facts()), text, words));
            }
            Place place = this.signs.getOrDefault(nation.capital(), null);
            Marker name = sign(place == null ? middleOf(pieces.getFirst()) : place, text, words).icon("none").size(NATION_NAME)
                    .importance(NATION + this.realm.sums(nation).blocks())
                    .distance(TownMarkers.this.settings.nearestNations(), ANY_DISTANCE).build();
            this.layers.get(TownLayer.TOWNS).put(id.toString(), name);
            this.layers.get(TownLayer.NATIONS).put(id.toString(), name);
        }

        private int colour(@NotNull Facts of) {
            return of.colour() == null ? OwnColour.of(of.id()) : of.colour();
        }

        /** Where somebody arrives, when everybody may know that. Otherwise the middle of the land, which everybody sees anyway. */
        private @NotNull Place placeOf(@NotNull Facts town, @NotNull Piece largest) {
            Facts.Spot spawn = town.isPublic() ? town.spawn() : null;
            return spawn != null && spawn.world().equals(this.world)
                    ? new Place(this.world, spawn.x(), spawn.y() + ABOVE_GROUND, spawn.z()) : middleOf(largest);
        }

        private @NotNull Place middleOf(@NotNull Piece piece) {
            Shape.Corner middle = piece.middle();
            return new Place(this.world, middle.x(),
                    TownMarkers.this.ground.at(this.world, (int) Math.floor(middle.x()), (int) Math.floor(middle.z())) + ABOVE_GROUND, middle.z());
        }

        /** What is sold together is one on the map, also when it does not lie side by side. */
        private void addPlotsForSale(@NotNull TownFacts town, @NotNull List<TownFacts.Plot> plots) {
            if (!TownMarkers.this.settings.plots().showsForSale()) {
                return;
            }
            Map<Object, List<TownFacts.Plot>> together = new LinkedHashMap<>();
            for (TownFacts.Plot plot : plots) {
                if (plot.price() != null) {
                    together.computeIfAbsent(plot.group() == null ? plot.block() : plot.group(), key -> new ArrayList<>()).add(plot);
                }
            }
            together.values().forEach(ofOne -> addPlot(TownLayer.FOR_SALE, town, ofOne,
                    TownMarkers.this.settings.texts().forSale(), TownMarkers.this.settings.plots().colourForSale()));
        }

        private void addPlots(@NotNull TownFacts town, @NotNull List<TownFacts.Plot> plots) {
            PlotKinds kinds = TownMarkers.this.settings.plots();
            Map<Together, List<TownFacts.Plot>> together = new LinkedHashMap<>();
            for (TownFacts.Plot plot : plots) {
                if (kinds.shows(plot.kind())) {
                    together.computeIfAbsent(new Together(plot.kind(), plot.name(), plot.group(), plot.owner()),
                            key -> new ArrayList<>()).add(plot.price() == null ? plot
                            : new TownFacts.Plot(plot.block(), plot.kind(), plot.name(), null, plot.group(), plot.owner()));
                }
            }
            together.forEach((what, ofOne) -> addPlot(TownLayer.PLOTS, town, ofOne, TownMarkers.this.settings.texts().plot(),
                    kinds.colour(what.kind)));
        }

        /** @param plots what is said about them comes from the first */
        private void addPlot(@NotNull TownLayer layer, @NotNull TownFacts town, @NotNull List<TownFacts.Plot> plots,
                             @NotNull CardText text, int colour) {
            List<Piece> pieces = Piece.of(Blocks.of(plots.stream().mapToLong(TownFacts.Plot::block).toArray()), this.blockSize);
            for (Piece piece : pieces) {
                Map<String, String> words = TownMarkers.this.cards.plot(this.names, town, plots.getFirst(),
                        layer == TownLayer.FOR_SALE ? plots.size() : piece.blocks().count(), this.blockSize);
                this.layers.get(layer).put(piece.name(), piece.marker().label(text.title(words))
                        .detail(text.details(words, Marker::plain)).colour(colour).fill(colour, TownMarkers.this.settings.opacity())
                        .width(TownMarkers.this.settings.width()).distance(0, TownMarkers.this.settings.farthestPlots()).build());
            }
        }
    }
}
