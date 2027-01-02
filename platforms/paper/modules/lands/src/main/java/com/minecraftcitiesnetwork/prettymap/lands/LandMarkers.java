package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.claims.Piece;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups.Made;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Turns lands and nations into markers, and shows them. What is on the map of a land or nation stays as long as nothing changes that its
 * markers depend on. For one thread only.
 */
final class LandMarkers {

    /** Tells how high something has to be to stand on whatever is there. */
    @FunctionalInterface
    interface Ground {

        double at(@NotNull String world, int x, int z);
    }

    /** Knows pictures of the items that lands have as their icons. */
    @FunctionalInterface
    interface Pictures {

        /** As {@link ItemIcons#of}. */
        @Nullable String of(@NotNull ItemIcon icon, int colour, boolean hasCrown);

        /** All have been asked for that will be. */
        default void drawAsked() {
        }
    }

    private static final double ANY_DISTANCE = 1e9;
    /** Icons would be half in the ground where somebody stands. */
    private static final double ABOVE_GROUND = 1;
    /** Where there is no room for all names, those of nations come first, then the largest lands. */
    private static final int NATION = 1_000_000_000;
    private static final double NATION_NAME = 1.6;
    private static final Map<String, Integer> RINGS = Map.of(LandSettings.LAND, 0x2F9E44, LandSettings.CAPITAL, 0xF2B01E,
            LandSettings.ADMIN_LAND, 0x9C36B5, LandSettings.CAMP, 0x8D6E53);

    /** Land that was cut into pieces before. Most lands have the same as the last time. */
    private record Known(@NotNull List<Blocks> chunks, @NotNull List<Piece> pieces, @NotNull Shape.Corner middle) {
    }

    /** A land or a nation in one world. */
    private record Here(@NotNull String id, @NotNull Key world) {
    }

    private record Place(double x, double y, double z) {
    }

    /** All that the markers of a land depend on. */
    private record LandBasis(@NotNull LandCards.OfLand texts, @NotNull String icon, @NotNull Place place) {
    }

    private record NationBasis(@NotNull LandCards.OfNation texts, @NotNull List<Piece> pieces, @NotNull Place place) {
    }

    private final LandSettings settings;
    private final Names names;
    private final LandCards cards;
    private final Map<String, String> ownIcons;
    private final Pictures pictures;
    private final Ground ground;
    private Map<Here, Known> known = new HashMap<>();
    private Map<Here, Known> knownNext = new HashMap<>();
    private boolean isNew = true;

    /** @param ownIcons what the icons that come with the module are called on the map */
    LandMarkers(@NotNull LandSettings settings, @NotNull Map<String, String> ownIcons, @NotNull Pictures pictures, @NotNull ZoneId zone,
                @NotNull Messages messages, @NotNull Ground ground, @NotNull Names names) {
        this.settings = settings;
        this.names = names;
        this.cards = new LandCards(settings, messages, zone, names);
        this.ownIcons = ownIcons;
        this.pictures = pictures;
        this.ground = ground;
    }

    /**
     * Shows all there is.
     *
     * @param on     the groups of these layers. Other markers than these must not have them at the same time
     * @param worlds those that are loaded
     */
    void show(@NotNull MarkerGroups<Object> on, @NotNull Map<LandLayer, MarkerLayer> layers, @NotNull List<Where> worlds,
              @NotNull List<LandFacts> lands, @NotNull List<NationFacts> nations) {
        Realm realm = new Realm(this.settings, this.names, worlds.stream().map(Where::names).toList(), lands, nations);
        for (Where world : worlds) {
            realm.landsIn(world.name()).forEach(land -> icon(land, realm.nation(world.names(), land.nation())));
        }
        this.pictures.drawAsked();
        on.begin(this.isNew);
        for (Where world : worlds) {
            new WorldMarkers(on, layers, realm, world).add();
        }
        on.end(worlds.stream().map(Where::world).collect(Collectors.toSet()), null);
        this.isNew = false;
        this.known = this.knownNext;
        this.knownNext = new HashMap<>();
    }

    /** @param chunks all parts of the land */
    private @NotNull Known known(@NotNull Here of, @NotNull List<Blocks> chunks) {
        Known now = this.known.get(of);
        if (now == null || !now.chunks.equals(chunks)) {
            List<Piece> pieces = Piece.of(chunks.size() == 1 ? chunks.getFirst() : Blocks.together(chunks), LandCards.CHUNK);
            now = new Known(chunks, pieces, pieces.getFirst().middle());
        }
        this.knownNext.put(of, now);
        return now;
    }

    private @NotNull String icon(@NotNull LandFacts land, @Nullable NationFacts nation) {
        String kind = kind(land, nation);
        String chosen = this.settings.icons().get(kind);
        if (!chosen.equals(LandSettings.FROM_LANDS)) {
            return chosen;
        }
        String picture = land.icon() == null ? null : this.pictures.of(land.icon(), RINGS.get(kind), kind.equals(LandSettings.CAPITAL));
        return picture == null ? kind : picture;
    }

    private static @NotNull String kind(@NotNull LandFacts land, @Nullable NationFacts nation) {
        if (land.kind() == LandFacts.Kind.CAMP) {
            return LandSettings.CAMP;
        }
        if (nation != null && nation.capital().equals(land.facts().id())) {
            return LandSettings.CAPITAL;
        }
        return land.kind() == LandFacts.Kind.ADMIN ? LandSettings.ADMIN_LAND : LandSettings.LAND;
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
        private final Map<LandLayer, MarkerLayer> layers;
        private final Realm realm;
        private final Where world;
        private final Map<String, Place> signs = new HashMap<>();
        private final Map<String, List<Blocks>> ofNations = new LinkedHashMap<>();
        /** The markers of the land or nation at hand. */
        private List<Made> made = new ArrayList<>();

        WorldMarkers(@NotNull MarkerGroups<Object> on, @NotNull Map<LandLayer, MarkerLayer> layers, @NotNull Realm realm, @NotNull Where world) {
            this.on = on;
            this.layers = layers;
            this.realm = realm;
            this.world = world;
        }

        void add() {
            this.realm.landsIn(this.world.name()).forEach(this::addLand);
            this.ofNations.forEach((id, lands) -> addNation(Objects.requireNonNull(this.realm.nation(this.world.names(), id)), lands));
        }

        private void put(@NotNull LandLayer layer, @NotNull String id, @NotNull Marker marker) {
            this.made.add(new Made(this.layers.get(layer), id, marker));
        }

        private void showMade(@NotNull Here here, @NotNull Object basis) {
            this.on.show(here, this.world.world(), basis, this.made);
            this.made = new ArrayList<>();
        }

        private void addLand(@NotNull LandFacts land) {
            String id = land.facts().id();
            Here here = new Here(id, this.world.world());
            Blocks chunks = Objects.requireNonNull(land.chunks().get(this.world.name()));
            NationFacts nation = this.realm.nation(this.world.names(), land.nation());
            if (nation != null) {
                this.ofNations.computeIfAbsent(nation.facts().id(), key -> new ArrayList<>()).add(chunks);
            }
            Known known = known(here, List.of(chunks));
            Place place = placeOf(land, known);
            this.signs.put(id, place);
            LandBasis basis = new LandBasis(LandMarkers.this.cards.ofLand(this.realm, this.world, land), icon(land, nation), place);
            if (!this.on.isSame(here, basis)) {
                makeLand(basis, known.pieces);
                showMade(here, basis);
            }
        }

        /** Its areas and its icon. The icon is there however somebody looks at the map. */
        private void makeLand(@NotNull LandBasis of, @NotNull List<Piece> pieces) {
            LandFacts land = of.texts.land();
            String id = land.facts().id();
            CardText text = LandMarkers.this.settings.texts().land();
            Map<String, String> words = LandMarkers.this.cards.words(of.texts);
            for (Piece piece : pieces) {
                String key = id + "/" + piece.name();
                put(LandLayer.LANDS, key, area(piece, colour(land), text, words));
                if (of.texts.nation() == null) {
                    put(LandLayer.NATIONS, key, area(piece, LandMarkers.this.settings.colourWithoutNation(), text, words));
                }
            }
            putOnBoth(id, SettingReader.wear(sign(of.place, text, words).importance(of.texts.chunks())
                            .distance(0, LandMarkers.this.settings.farthest()).size(LandMarkers.this.settings.size()),
                    of.icon, LandMarkers.this.ownIcons).build());
        }

        private void putOnBoth(@NotNull String key, @NotNull Marker marker) {
            put(LandLayer.LANDS, key, marker);
            put(LandLayer.NATIONS, key, marker);
        }

        private void addNation(@NotNull NationFacts nation, @NotNull List<Blocks> lands) {
            String id = nation.facts().id();
            Here here = new Here(id, this.world.world());
            Known known = known(here, lands);
            Place ofCapital = this.signs.get(nation.capital());
            NationBasis basis = new NationBasis(LandMarkers.this.cards.ofNation(this.realm, this.world, nation), known.pieces,
                    ofCapital == null ? above(known.middle) : ofCapital);
            if (this.on.isSame(here, basis)) {
                return;
            }
            CardText text = LandMarkers.this.settings.texts().nation();
            Map<String, String> words = LandMarkers.this.cards.words(basis.texts);
            int colour = colour(nation.facts(), OwnColour.of(id));
            for (Piece piece : known.pieces) {
                put(LandLayer.NATIONS, id + "/" + piece.name(), area(piece, colour, text, words));
            }
            putOnBoth(id, sign(basis.place, text, words).icon("none").size(NATION_NAME)
                    .importance(NATION + basis.texts.sums().chunks())
                    .distance(LandMarkers.this.settings.nearestNations(), ANY_DISTANCE).build());
            showMade(here, basis);
        }

        private int colour(@NotNull LandFacts land) {
            return colour(land.facts(), land.kind() == LandFacts.Kind.ADMIN ? LandMarkers.this.settings.colourOfAdminLands()
                    : OwnColour.of(land.facts().id()));
        }

        private int colour(@NotNull Facts of, int otherwise) {
            return LandMarkers.this.settings.hasColoursOfLands() && of.colour() != null ? of.colour() : otherwise;
        }

        /** Where somebody arrives, when everybody may know that. Otherwise the middle of the land, which everybody sees anyway. */
        private @NotNull Place placeOf(@NotNull LandFacts land, @NotNull Known known) {
            LandFacts.Spot spawn = land.spawn();
            return spawn != null && spawn.world().equals(this.world.name())
                    ? new Place(spawn.x(), spawn.y() + ABOVE_GROUND, spawn.z()) : above(known.middle);
        }

        private @NotNull Place above(@NotNull Shape.Corner middle) {
            return new Place(middle.x(), LandMarkers.this.ground.at(this.world.name(), (int) Math.floor(middle.x()), (int) Math.floor(middle.z()))
                    + ABOVE_GROUND, middle.z());
        }
    }
}
