package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the words for the texts of lands and nations. Whatever is not known or must not be shown is not there. */
final class LandCards {

    /** How many blocks wide a chunk is. */
    static final int CHUNK = 16;
    /** A marker has room for only so much text. */
    private static final int MOST_NAMES = 20;

    /**
     * All that the texts of a land depend on, besides the settings.
     *
     * @param chunks how many of its chunks show
     * @param nation the name of the one that shows, or null
     * @param people the names of all who are in it, or empty when that is not told
     * @param allies the names of those that show, as are the enemies
     */
    record OfLand(@NotNull LandFacts land, @NotNull Where world, int chunks, @Nullable String nation, boolean isCapital, @NotNull String owner,
                  @NotNull List<String> people, @NotNull List<String> allies, @NotNull List<String> enemies) {
    }

    /**
     * The same for a nation.
     *
     * @param capital the name of it, or null when it does not show
     * @param isWhole whether all of its lands show
     */
    record OfNation(@NotNull NationFacts nation, @NotNull Where world, @NotNull Realm.Sums sums, @Nullable String capital, boolean isWhole,
                    @NotNull String owner, @NotNull List<String> people, @NotNull List<String> allies, @NotNull List<String> enemies) {
    }

    private final LandSettings settings;
    private final Messages messages;
    private final ZoneId zone;
    private final Names names;

    LandCards(@NotNull LandSettings settings, @NotNull Messages messages, @NotNull ZoneId zone, @NotNull Names names) {
        this.settings = settings;
        this.messages = messages;
        this.zone = zone;
        this.names = names;
    }

    @NotNull OfLand ofLand(@NotNull Realm realm, @NotNull Where world, @NotNull LandFacts land) {
        Facts facts = land.facts();
        NationFacts nation = realm.nation(world.names(), land.nation());
        return new OfLand(land, world, realm.chunks(land), nation == null ? null : nation.facts().name(),
                nation != null && nation.capital().equals(facts.id()), owner(facts), people(facts), titles(realm, world, facts.allies()),
                titles(realm, world, facts.enemies()));
    }

    @NotNull OfNation ofNation(@NotNull Realm realm, @NotNull Where world, @NotNull NationFacts nation) {
        Facts facts = nation.facts();
        LandFacts capital = realm.land(nation.capital());
        return new OfNation(nation, world, realm.sums(nation), capital == null ? null : capital.facts().name(), realm.showsAllOf(nation),
                owner(facts), people(facts), titles(realm, world, facts.allies()), titles(realm, world, facts.enemies()));
    }

    private @NotNull String owner(@NotNull Facts facts) {
        return this.settings.showsOwners() && facts.owner() != null ? this.names.of(facts.owner()) : "";
    }

    private @NotNull List<String> people(@NotNull Facts facts) {
        return !this.settings.showsMembers() || facts.people().isEmpty() ? List.of()
                : facts.people().stream().map(this.names::of).filter(name -> !name.isEmpty()).toList();
    }

    /** Lands and nations can both be allies of either. */
    private static @NotNull List<String> titles(@NotNull Realm realm, @NotNull Where world, @NotNull List<String> ids) {
        return ids.isEmpty() ? List.of() : ids.stream().map(id -> title(realm, world.names(), id)).filter(Objects::nonNull).toList();
    }

    private static @Nullable String title(@NotNull Realm realm, @NotNull List<String> world, @NotNull String id) {
        LandFacts land = realm.land(id);
        if (land != null) {
            return land.facts().name();
        }
        NationFacts nation = realm.nation(world, id);
        return nation == null ? null : nation.facts().name();
    }

    @NotNull Map<String, String> words(@NotNull OfLand of) {
        LandFacts land = of.land;
        Map<String, String> words = common(of.world, land.facts(), of.chunks, of.owner, of.allies, of.enemies);
        words.put("land", land.facts().name());
        putPeople(words, land.facts(), of.people);
        if (of.nation != null) {
            words.put("nation", of.nation);
            words.put("capital", of.isCapital ? of.nation : "");
        }
        words.put("category", land.category());
        // Many a server has the name alone for all who chose no title
        words.put("title", land.title().equalsIgnoreCase(land.facts().name()) ? "" : land.title());
        words.put("public", this.messages.of(land.isPublic() ? "cards.yes" : "cards.no"));
        // In commands of Lands a name has no spaces
        words.put("spawn", land.isPublic() ? land.facts().name().replace(' ', '_') : "");
        words.put("upkeep", this.settings.showsMoney() && land.upkeep() != null ? price(land.upkeep()) : "");
        return words;
    }

    @NotNull Map<String, String> words(@NotNull OfNation of) {
        Facts facts = of.nation.facts();
        Map<String, String> words = common(of.world, facts, of.sums.chunks(), of.owner, of.allies, of.enemies);
        words.put("nation", facts.name());
        words.put("lands", number(of.sums.lands()));
        words.put("capital", of.capital == null ? "" : of.capital);
        if (of.isWhole) {
            putPeople(words, facts, of.people);
        }
        return words;
    }

    private @NotNull Map<String, String> common(@NotNull Where world, @NotNull Facts facts, int chunks, @NotNull String owner,
                                                @NotNull List<String> allies, @NotNull List<String> enemies) {
        Map<String, String> words = new HashMap<>();
        words.put("world", world.name());
        words.put("owner", owner);
        words.put("size", this.messages.count("cards.chunk", chunks));
        words.put("area", number((long) chunks * CHUNK * CHUNK));
        words.put("founded", facts.founded() > 0 ? Instant.ofEpochMilli(facts.founded()).atZone(this.zone).toLocalDate().toString() : "");
        words.put("level", facts.level());
        words.put("tag", facts.tag());
        words.put("allies", list(allies));
        words.put("enemies", list(enemies));
        words.put("bank", this.settings.showsMoney() && facts.bank() != null ? price(facts.bank()) : "");
        return words;
    }

    private void putPeople(@NotNull Map<String, String> words, @NotNull Facts facts, @NotNull List<String> people) {
        words.put("members", facts.members() > 0 ? number(facts.members()) : "");
        if (this.settings.showsMembers()) {
            words.put("names", list(people));
        }
    }

    private @NotNull String list(@NotNull List<String> names) {
        String first = names.stream().sorted(String.CASE_INSENSITIVE_ORDER).limit(MOST_NAMES).collect(Collectors.joining(", "));
        return names.size() <= MOST_NAMES ? first
                : this.messages.of("cards.more", "count", number(names.size() - MOST_NAMES)).replace("{names}", first);
    }

    private @NotNull String price(double amount) {
        return this.settings.currency().of(amount, this.messages.language());
    }

    private @NotNull String number(long number) {
        return this.messages.number(number);
    }
}
