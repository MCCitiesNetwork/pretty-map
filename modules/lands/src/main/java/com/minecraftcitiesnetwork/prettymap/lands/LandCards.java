package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the words for the texts of lands and nations. Whatever is not known or must not be shown is not there. */
final class LandCards {

    /** How many blocks wide a chunk is. */
    static final int CHUNK = 16;
    /** A marker has room for only so much text. */
    private static final int MOST_NAMES = 20;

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

    @NotNull Map<String, String> land(@NotNull Realm realm, @NotNull List<String> world, @NotNull LandFacts land) {
        Map<String, String> words = common(realm, world, land.facts(), realm.chunks(land));
        words.put("land", land.facts().name());
        putPeople(words, land.facts());
        NationFacts nation = realm.nation(world, land.nation());
        if (nation != null) {
            words.put("nation", nation.facts().name());
            words.put("capital", nation.capital().equals(land.facts().id()) ? nation.facts().name() : "");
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

    @NotNull Map<String, String> nation(@NotNull Realm realm, @NotNull List<String> world, @NotNull NationFacts nation) {
        Realm.Sums sums = realm.sums(nation);
        Map<String, String> words = common(realm, world, nation.facts(), sums.chunks());
        words.put("nation", nation.facts().name());
        words.put("lands", number(sums.lands()));
        LandFacts capital = realm.land(nation.capital());
        words.put("capital", capital == null ? "" : capital.facts().name());
        if (realm.showsAllOf(nation)) {
            putPeople(words, nation.facts());
        }
        return words;
    }

    private @NotNull Map<String, String> common(@NotNull Realm realm, @NotNull List<String> world, @NotNull Facts facts, int chunks) {
        Map<String, String> words = new HashMap<>();
        words.put("world", world.getFirst());
        words.put("owner", this.settings.showsOwners() && facts.owner() != null ? this.names.of(facts.owner()) : "");
        words.put("size", this.messages.count("cards.chunk", chunks));
        words.put("area", number((long) chunks * CHUNK * CHUNK));
        words.put("founded", facts.founded() > 0 ? Instant.ofEpochMilli(facts.founded()).atZone(this.zone).toLocalDate().toString() : "");
        words.put("level", facts.level());
        words.put("tag", facts.tag());
        words.put("allies", titles(realm, world, facts.allies()));
        words.put("enemies", titles(realm, world, facts.enemies()));
        words.put("bank", this.settings.showsMoney() && facts.bank() != null ? price(facts.bank()) : "");
        return words;
    }

    private void putPeople(@NotNull Map<String, String> words, @NotNull Facts facts) {
        words.put("members", facts.members() > 0 ? number(facts.members()) : "");
        if (this.settings.showsMembers()) {
            words.put("names", list(facts.people().stream().map(this::nameOf).filter(name -> !name.isEmpty()).toList()));
        }
    }

    private @NotNull String nameOf(@NotNull UUID player) {
        return this.names.of(player);
    }

    /** Lands and nations can both be allies of either. */
    private @NotNull String titles(@NotNull Realm realm, @NotNull List<String> world, @NotNull List<String> ids) {
        return list(ids.stream().map(id -> title(realm, world, id)).filter(Objects::nonNull).toList());
    }

    private static @Nullable String title(@NotNull Realm realm, @NotNull List<String> world, @NotNull String id) {
        LandFacts land = realm.land(id);
        if (land != null) {
            return land.facts().name();
        }
        NationFacts nation = realm.nation(world, id);
        return nation == null ? null : nation.facts().name();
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
