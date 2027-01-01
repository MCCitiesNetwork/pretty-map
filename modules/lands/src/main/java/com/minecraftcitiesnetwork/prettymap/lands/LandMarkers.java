package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.claims.OwnColour;
import com.minecraftcitiesnetwork.prettymap.claims.Piece;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Turns lands and nations into markers. For one thread only. */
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
    private record Known(@NotNull Blocks chunks, @NotNull List<Piece> pieces) {
    }

    private record Place(double x, double y, double z) {
    }

    private final LandSettings settings;
    private final Names names;
    private final LandCards cards;
    private final Map<String, String> ownIcons;
    private final Pictures pictures;
    private final Ground ground;
    private Map<String, Known> known = new HashMap<>();
    private Map<String, Known> knownNext = new HashMap<>();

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
     * All markers of each layer, by the name of the world.
     *
     * @param worlds all names of each world, the usual one first
     */
    @NotNull Map<String, Map<LandLayer, Map<String, Marker>>> of(@NotNull List<List<String>> worlds, @NotNull List<LandFacts> lands,
                                                                 @NotNull List<NationFacts> nations) {
        Realm realm = new Realm(this.settings, this.names, worlds, lands, nations);
        Map<String, Map<LandLayer, Map<String, Marker>>> all = new LinkedHashMap<>();
        for (List<String> world : worlds) {
            Map<LandLayer, Map<String, Marker>> layers = new EnumMap<>(LandLayer.class);
            for (LandLayer layer : LandLayer.values()) {
                layers.put(layer, new LinkedHashMap<>());
            }
            new WorldMarkers(realm, world, layers).add();
            all.put(world.getFirst(), layers);
        }
        this.known = this.knownNext;
        this.knownNext = new HashMap<>();
        return all;
    }

    /** @param key the same each time for the same land */
    private @NotNull List<Piece> pieces(@NotNull String key, @NotNull Blocks chunks) {
        Known before = this.known.get(key);
        Known now = before != null && before.chunks.equals(chunks) ? before : new Known(chunks, Piece.of(chunks, LandCards.CHUNK));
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
        private final Map<LandLayer, Map<String, Marker>> layers;
        private final Map<String, Place> signs = new HashMap<>();
        private final Map<String, List<Blocks>> ofNations = new LinkedHashMap<>();

        WorldMarkers(@NotNull Realm realm, @NotNull List<String> names, @NotNull Map<LandLayer, Map<String, Marker>> layers) {
            this.realm = realm;
            this.names = names;
            this.world = names.getFirst();
            this.layers = layers;
        }

        void add() {
            this.realm.landsIn(this.world).forEach(this::addLand);
            this.ofNations.forEach((id, lands) -> addNation(Objects.requireNonNull(this.realm.nation(this.names, id)), lands));
        }

        /** Its areas and its icon. The icon is there however somebody looks at the map. */
        private void addLand(@NotNull Realm.Here here) {
            LandFacts land = here.land();
            String id = land.facts().id();
            CardText text = LandMarkers.this.settings.texts().land();
            Map<String, String> words = LandMarkers.this.cards.land(this.realm, this.names, land);
            List<Piece> pieces = pieces(id + "@" + this.world, here.chunks());
            NationFacts nation = this.realm.nation(this.names, land.nation());
            if (nation != null) {
                this.ofNations.computeIfAbsent(nation.facts().id(), key -> new ArrayList<>()).add(here.chunks());
            }
            for (Piece piece : pieces) {
                String key = id + "/" + piece.name();
                this.layers.get(LandLayer.LANDS).put(key, area(piece, colour(land), text, words));
                if (nation == null) {
                    this.layers.get(LandLayer.NATIONS).put(key, area(piece, LandMarkers.this.settings.colourWithoutNation(), text, words));
                }
            }
            Place place = placeOf(land, pieces.getFirst());
            this.signs.put(id, place);
            addToBoth(id, SettingReader.wear(sign(place, text, words).importance(this.realm.chunks(land))
                            .distance(0, LandMarkers.this.settings.farthest()).size(LandMarkers.this.settings.size()),
                    icon(land, nation), LandMarkers.this.ownIcons).build());
        }

        private @NotNull String icon(@NotNull LandFacts land, @Nullable NationFacts nation) {
            String kind = kind(land, nation);
            String chosen = LandMarkers.this.settings.icons().get(kind);
            if (!chosen.equals(LandSettings.FROM_LANDS)) {
                return chosen;
            }
            String picture = land.icon() == null ? null : LandMarkers.this.pictures.of(land.icon(), RINGS.get(kind), kind.equals(LandSettings.CAPITAL));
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

        private void addToBoth(@NotNull String key, @NotNull Marker marker) {
            this.layers.get(LandLayer.LANDS).put(key, marker);
            this.layers.get(LandLayer.NATIONS).put(key, marker);
        }

        private void addNation(@NotNull NationFacts nation, @NotNull List<Blocks> lands) {
            String id = nation.facts().id();
            CardText text = LandMarkers.this.settings.texts().nation();
            Map<String, String> words = LandMarkers.this.cards.nation(this.realm, this.names, nation);
            int colour = colour(nation.facts(), OwnColour.of(id));
            List<Piece> pieces = pieces(id + "@" + this.world, Blocks.together(lands));
            for (Piece piece : pieces) {
                this.layers.get(LandLayer.NATIONS).put(id + "/" + piece.name(), area(piece, colour, text, words));
            }
            Place place = this.signs.get(nation.capital());
            addToBoth(id, sign(place == null ? middleOf(pieces.getFirst()) : place, text, words).icon("none").size(NATION_NAME)
                    .importance(NATION + this.realm.sums(nation).chunks())
                    .distance(LandMarkers.this.settings.nearestNations(), ANY_DISTANCE).build());
        }

        private int colour(@NotNull LandFacts land) {
            return colour(land.facts(), land.kind() == LandFacts.Kind.ADMIN ? LandMarkers.this.settings.colourOfAdminLands()
                    : OwnColour.of(land.facts().id()));
        }

        private int colour(@NotNull Facts of, int otherwise) {
            return LandMarkers.this.settings.hasColoursOfLands() && of.colour() != null ? of.colour() : otherwise;
        }

        /** Where somebody arrives, when everybody may know that. Otherwise the middle of the land, which everybody sees anyway. */
        private @NotNull Place placeOf(@NotNull LandFacts land, @NotNull Piece largest) {
            LandFacts.Spot spawn = land.spawn();
            return spawn != null && spawn.world().equals(this.world)
                    ? new Place(spawn.x(), spawn.y() + ABOVE_GROUND, spawn.z()) : middleOf(largest);
        }

        private @NotNull Place middleOf(@NotNull Piece piece) {
            Shape.Corner middle = piece.middle();
            return new Place(middle.x(), LandMarkers.this.ground.at(this.world, (int) Math.floor(middle.x()), (int) Math.floor(middle.z()))
                    + ABOVE_GROUND, middle.z());
        }
    }
}
