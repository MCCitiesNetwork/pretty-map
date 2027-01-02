package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.claims.Piece;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups.Made;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns towns, nations and plots into markers, and shows them. What is on the map of a town or nation stays as long as nothing changes
 * that its markers depend on. For one thread only.
 */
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
    private record Known(@NotNull List<Blocks> blocks, int size, @NotNull List<Piece> pieces, @NotNull List<Shape.Corner> middles) {
    }

    /** A town or a nation in one world. */
    private record Here(@NotNull UUID id, @NotNull Key world) {
    }

    private record Place(double x, double y, double z) {
    }

    /** All that the markers of a town depend on. Places are those of its icon and its outposts. */
    private record TownBasis(@NotNull TownCards.OfTown texts, @NotNull List<Place> places) {
    }

    private record NationBasis(@NotNull TownCards.OfNation texts, @NotNull List<Piece> pieces, @NotNull Place place) {
    }

    /** What makes plots side by side one on the map. */
    private record Together(@NotNull String kind, @NotNull String name, @Nullable UUID group, @Nullable String owner) {
    }

    private final TownSettings settings;
    private final TownCards cards;
    private final Map<String, String> ownIcons;
    private final Ground ground;
    private Map<Here, Known> known = new HashMap<>();
    private Map<Here, Known> knownNext = new HashMap<>();
    private boolean isNew = true;

    /** @param ownIcons what the icons that come with the module are called on the map */
    TownMarkers(@NotNull TownSettings settings, @NotNull Map<String, String> ownIcons, @NotNull ZoneId zone,
                @NotNull Messages messages, @NotNull Ground ground) {
        this.settings = settings;
        this.cards = new TownCards(settings, messages, zone);
        this.ownIcons = ownIcons;
        this.ground = ground;
    }

    /**
     * Shows all there is.
     *
     * @param on        the groups of these layers. Other markers than these must not have them at the same time
     * @param worlds    those that are loaded
     * @param blockSize how many blocks wide a town block is on this server
     */
    void show(@NotNull MarkerGroups<Object> on, @NotNull Map<TownLayer, MarkerLayer> layers, @NotNull List<Where> worlds,
              @NotNull List<TownFacts> towns, @NotNull List<NationFacts> nations, int blockSize) {
        Realm realm = new Realm(this.settings.filter(), worlds.stream().map(Where::names).toList(), towns, nations);
        on.begin(this.isNew);
        for (Where world : worlds) {
            new WorldMarkers(on, layers, realm, world, blockSize).add();
        }
        on.end(worlds.stream().map(Where::world).collect(Collectors.toSet()), null);
        this.isNew = false;
        this.known = this.knownNext;
        this.knownNext = new HashMap<>();
    }

    /** @param blocks all parts of the land */
    private @NotNull Known known(@NotNull Here of, @NotNull List<Blocks> blocks, int size) {
        Known now = this.known.get(of);
        if (now == null || now.size != size || !now.blocks.equals(blocks)) {
            List<Piece> pieces = Piece.of(blocks.size() == 1 ? blocks.getFirst() : Blocks.together(blocks), size);
            now = new Known(blocks, size, pieces, pieces.stream().map(Piece::middle).toList());
        }
        this.knownNext.put(of, now);
        return now;
    }

    private @NotNull Marker area(@NotNull Piece piece, int colour, @NotNull CardText text, @NotNull Map<String, String> words) {
        return piece.marker().label(text.title(words)).detail(text.details(words, Marker::plain)).colour(colour)
                .fill(colour, this.settings.opacity()).width(this.settings.width()).build();
    }

    private static @NotNull Marker.Builder sign(@NotNull Place place, @NotNull CardText text, @NotNull Map<String, String> words) {
        return Marker.point(place.x, place.y, place.z).label(text.title(words)).detail(text.details(words, Marker::plain));
    }

    /** Shows what there is in one world. */
    private final class WorldMarkers {

        private final MarkerGroups<Object> on;
        private final Map<TownLayer, MarkerLayer> layers;
        private final Realm realm;
        private final Where world;
        private final int blockSize;
        private final Map<UUID, Place> signs = new HashMap<>();
        private final Map<UUID, List<Blocks>> ofNations = new LinkedHashMap<>();
        /** The markers of the town or nation at hand. */
        private List<Made> made = new ArrayList<>();

        WorldMarkers(@NotNull MarkerGroups<Object> on, @NotNull Map<TownLayer, MarkerLayer> layers, @NotNull Realm realm, @NotNull Where world,
                     int blockSize) {
            this.on = on;
            this.layers = layers;
            this.realm = realm;
            this.world = world;
            this.blockSize = blockSize;
        }

        void add() {
            this.realm.townsIn(this.world.name()).forEach(this::addTown);
            this.ofNations.forEach((id, lands) -> addNation(Objects.requireNonNull(this.realm.nation(this.world.names(), id)), lands));
        }

        private void put(@NotNull TownLayer layer, @NotNull String id, @NotNull Marker marker) {
            this.made.add(new Made(this.layers.get(layer), id, marker));
        }

        private void showMade(@NotNull Here here, @NotNull Object basis) {
            this.on.show(here, this.world.world(), basis, this.made);
            this.made = new ArrayList<>();
        }

        private void addTown(@NotNull TownFacts town) {
            UUID id = town.facts().id();
            Here here = new Here(id, this.world.world());
            TownFacts.Land land = Objects.requireNonNull(town.land().get(this.world.name()));
            Known known = known(here, List.of(land.blocks()), this.blockSize);
            TownCards.OfTown texts = TownCards.ofTown(this.realm, this.world, town, this.blockSize);
            if (texts.nation() != null) {
                this.ofNations.computeIfAbsent(town.nation(), nation -> new ArrayList<>()).add(land.blocks());
            }
            List<Place> places = new ArrayList<>();
            places.add(placeOf(town.facts(), known));
            // The largest piece has the icon of the town
            for (int i = 1; i < known.pieces.size(); i++) {
                if (hasOutpost(known.pieces.get(i), land)) {
                    places.add(above(known.middles.get(i)));
                }
            }
            this.signs.put(id, places.getFirst());
            TownBasis basis = new TownBasis(texts, places);
            if (!this.on.isSame(here, basis)) {
                makeTown(texts, known.pieces, places);
                makePlotsForSale(texts, land.plots());
                makePlots(texts, land.plots());
                showMade(here, basis);
            }
        }

        private static boolean hasOutpost(@NotNull Piece piece, @NotNull TownFacts.Land land) {
            return land.outposts().stream().anyMatch(piece.blocks()::has);
        }

        /** Its land and its icons. The icons are there however somebody looks at the map. */
        private void makeTown(@NotNull TownCards.OfTown of, @NotNull List<Piece> pieces, @NotNull List<Place> places) {
            TownFacts town = of.town();
            UUID id = town.facts().id();
            Map<String, String> words = TownMarkers.this.cards.words(of);
            TownTexts texts = TownMarkers.this.settings.texts();
            for (Piece piece : pieces) {
                String key = id + "/" + piece.name();
                put(TownLayer.TOWNS, key, area(piece, colour(town.facts()), texts.town(), words));
                if (of.nation() == null) {
                    put(TownLayer.NATIONS, key, area(piece, TownMarkers.this.settings.colourWithoutNation(), texts.town(), words));
                }
            }
            String icon = town.ruined() != null ? TownSettings.RUINED : town.isCapital() ? TownSettings.CAPITAL : TownSettings.TOWN;
            putIcon(id.toString(), sign(places.getFirst(), texts.town(), words).importance(of.blocks())
                    .distance(0, TownMarkers.this.settings.farthestTowns()), icon);
            Iterator<Place> outposts = places.subList(1, places.size()).iterator();
            for (Piece piece : pieces.subList(1, pieces.size())) {
                if (hasOutpost(piece, Objects.requireNonNull(town.land().get(this.world.name())))) {
                    putIcon(id + "/" + piece.name() + "/outpost", sign(outposts.next(), texts.outpost(), words)
                            .distance(0, TownMarkers.this.settings.farthestOutposts()), TownSettings.OUTPOST);
                }
            }
        }

        private void putIcon(@NotNull String key, @NotNull Marker.Builder sign, @NotNull String icon) {
            Marker marker = SettingReader.wear(sign.size(TownMarkers.this.settings.size()),
                    TownMarkers.this.settings.icons().get(icon), TownMarkers.this.ownIcons).build();
            put(TownLayer.TOWNS, key, marker);
            put(TownLayer.NATIONS, key, marker);
        }

        private void addNation(@NotNull NationFacts nation, @NotNull List<Blocks> lands) {
            UUID id = nation.facts().id();
            Here here = new Here(id, this.world.world());
            Known known = known(here, lands, this.blockSize);
            Place ofCapital = this.signs.get(nation.capital());
            NationBasis basis = new NationBasis(TownCards.ofNation(this.realm, this.world, nation, this.blockSize), known.pieces,
                    ofCapital == null ? above(known.middles.getFirst()) : ofCapital);
            if (this.on.isSame(here, basis)) {
                return;
            }
            Map<String, String> words = TownMarkers.this.cards.words(basis.texts);
            CardText text = TownMarkers.this.settings.texts().nation();
            for (Piece piece : known.pieces) {
                put(TownLayer.NATIONS, id + "/" + piece.name(), area(piece, colour(nation.facts()), text, words));
            }
            Marker name = sign(basis.place, text, words).icon("none").size(NATION_NAME).importance(NATION + basis.texts.sums().blocks())
                    .distance(TownMarkers.this.settings.nearestNations(), ANY_DISTANCE).build();
            put(TownLayer.TOWNS, id.toString(), name);
            put(TownLayer.NATIONS, id.toString(), name);
            showMade(here, basis);
        }

        private int colour(@NotNull Facts of) {
            return of.colour() == null ? OwnColour.of(of.id()) : of.colour();
        }

        /** Where somebody arrives, when everybody may know that. Otherwise the middle of the land, which everybody sees anyway. */
        private @NotNull Place placeOf(@NotNull Facts town, @NotNull Known land) {
            Facts.Spot spawn = town.isPublic() ? town.spawn() : null;
            return spawn != null && spawn.world().equals(this.world.name())
                    ? new Place(spawn.x(), spawn.y() + ABOVE_GROUND, spawn.z()) : above(land.middles.getFirst());
        }

        private @NotNull Place above(@NotNull Shape.Corner middle) {
            return new Place(middle.x(), TownMarkers.this.ground.at(this.world.name(), (int) Math.floor(middle.x()), (int) Math.floor(middle.z()))
                    + ABOVE_GROUND, middle.z());
        }

        /** What is sold together is one on the map, also when it does not lie side by side. */
        private void makePlotsForSale(@NotNull TownCards.OfTown town, @NotNull List<TownFacts.Plot> plots) {
            if (!TownMarkers.this.settings.plots().showsForSale()) {
                return;
            }
            Map<Object, List<TownFacts.Plot>> together = new LinkedHashMap<>();
            for (TownFacts.Plot plot : plots) {
                if (plot.price() != null) {
                    together.computeIfAbsent(plot.group() == null ? plot.block() : plot.group(), key -> new ArrayList<>()).add(plot);
                }
            }
            together.values().forEach(ofOne -> putPlot(TownLayer.FOR_SALE, town, ofOne,
                    TownMarkers.this.settings.texts().forSale(), TownMarkers.this.settings.plots().colourForSale()));
        }

        private void makePlots(@NotNull TownCards.OfTown town, @NotNull List<TownFacts.Plot> plots) {
            PlotKinds kinds = TownMarkers.this.settings.plots();
            Map<Together, List<TownFacts.Plot>> together = new LinkedHashMap<>();
            for (TownFacts.Plot plot : plots) {
                if (kinds.shows(plot.kind())) {
                    together.computeIfAbsent(new Together(plot.kind(), plot.name(), plot.group(), plot.owner()),
                            key -> new ArrayList<>()).add(plot.price() == null ? plot
                            : new TownFacts.Plot(plot.block(), plot.kind(), plot.name(), null, plot.group(), plot.owner()));
                }
            }
            together.forEach((what, ofOne) -> putPlot(TownLayer.PLOTS, town, ofOne, TownMarkers.this.settings.texts().plot(),
                    kinds.colour(what.kind)));
        }

        /** @param plots what is said about them comes from the first */
        private void putPlot(@NotNull TownLayer layer, @NotNull TownCards.OfTown town, @NotNull List<TownFacts.Plot> plots,
                             @NotNull CardText text, int colour) {
            List<Piece> pieces = Piece.of(Blocks.of(plots.stream().mapToLong(TownFacts.Plot::block).toArray()), this.blockSize);
            for (Piece piece : pieces) {
                Map<String, String> words = TownMarkers.this.cards.plot(town, plots.getFirst(),
                        layer == TownLayer.FOR_SALE ? plots.size() : piece.blocks().count());
                put(layer, piece.name(), piece.marker().label(text.title(words))
                        .detail(text.details(words, Marker::plain)).colour(colour).fill(colour, TownMarkers.this.settings.opacity())
                        .width(TownMarkers.this.settings.width()).distance(0, TownMarkers.this.settings.farthestPlots()).build());
            }
        }
    }
}
