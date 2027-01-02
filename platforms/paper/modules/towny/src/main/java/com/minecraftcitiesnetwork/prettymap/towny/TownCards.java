package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.PlainText;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds the words for the texts of towns, nations and plots. Whatever is not known or must not be shown is not there. */
final class TownCards {

    /** A marker has room for only so much text. */
    private static final int MOST_NAMES = 20;
    /** Of the ranks of a town together. */
    private static final int MOST_RANKS = 10;

    /**
     * All that the texts of a town and its plots depend on, besides the settings.
     *
     * @param blocks  how many of its town blocks show
     * @param nation  the title of the one that shows, or null
     * @param allies  the titles of those that show, as are the enemies
     */
    record OfTown(@NotNull TownFacts town, @NotNull Where world, int blocks, @Nullable String nation, @NotNull List<String> allies,
                  @NotNull List<String> enemies, int blockSize) {
    }

    /**
     * The same for a nation.
     *
     * @param capital the title of it, or null when it does not show
     */
    record OfNation(@NotNull NationFacts nation, @NotNull Where world, @NotNull Realm.Sums sums, @Nullable String capital,
                    @NotNull List<String> allies, @NotNull List<String> enemies, int blockSize) {
    }

    private final TownSettings settings;
    private final Messages messages;
    private final ZoneId zone;

    TownCards(@NotNull TownSettings settings, @NotNull Messages messages, @NotNull ZoneId zone) {
        this.settings = settings;
        this.messages = messages;
        this.zone = zone;
    }

    static @NotNull OfTown ofTown(@NotNull Realm realm, @NotNull Where world, @NotNull TownFacts town, int blockSize) {
        NationFacts nation = realm.nation(world.names(), town.nation());
        Function<UUID, Facts> toTown = id -> {
            TownFacts other = realm.town(id);
            return other == null ? null : other.facts();
        };
        return new OfTown(town, world, realm.blocks(town), nation == null ? null : nation.facts().title(), titles(town.facts().allies(), toTown),
                titles(town.facts().enemies(), toTown), blockSize);
    }

    static @NotNull OfNation ofNation(@NotNull Realm realm, @NotNull Where world, @NotNull NationFacts nation, int blockSize) {
        TownFacts capital = realm.town(nation.capital());
        Function<UUID, Facts> toNation = id -> {
            NationFacts other = realm.nation(world.names(), id);
            return other == null ? null : other.facts();
        };
        return new OfNation(nation, world, realm.sums(nation), capital == null ? null : capital.facts().title(),
                titles(nation.facts().allies(), toNation), titles(nation.facts().enemies(), toNation), blockSize);
    }

    private static @NotNull List<String> titles(@NotNull List<UUID> of, @NotNull Function<UUID, @Nullable Facts> shown) {
        return of.isEmpty() ? List.of() : of.stream().map(shown).filter(Objects::nonNull).map(Facts::title).toList();
    }

    @NotNull Map<String, String> words(@NotNull OfTown of) {
        TownFacts town = of.town;
        Map<String, String> words = common(of.world, town.facts(), of.blocks, of.blockSize);
        words.put("town", town.facts().title());
        words.put("mayor", leader(town.facts().leader()));
        words.put("founder", leader(town.founder()));
        words.put("residents", number(town.facts().residents()));
        if (of.nation != null) {
            words.put("nation", of.nation);
            words.put("capital", town.isCapital() ? of.nation : "");
        }
        words.put("ruined", town.ruined() == null ? "" : day(town.ruined()));
        words.put("price", town.price() == null ? "" : price(town.price()));
        words.put("pvp", onOrOff(town.rules().hasPvp()));
        words.put("fire", onOrOff(town.rules().hasFire()));
        words.put("mobs", onOrOff(town.rules().hasMobs()));
        words.put("explosions", onOrOff(town.rules().hasExplosions()));
        int outposts = town.land().values().stream().mapToInt(land -> land.outposts().size()).sum();
        words.put("outposts", outposts == 0 ? "" : number(outposts));
        words.put("allies", list(of.allies, MOST_NAMES));
        words.put("enemies", list(of.enemies, MOST_NAMES));
        return words;
    }

    @NotNull Map<String, String> words(@NotNull OfNation of) {
        Map<String, String> words = common(of.world, of.nation.facts(), of.sums.blocks(), of.blockSize);
        words.put("nation", of.nation.facts().title());
        words.put("leader", leader(of.nation.facts().leader()));
        words.put("towns", number(of.sums.towns()));
        words.put("residents", number(of.sums.residents()));
        words.put("capital", of.capital == null ? "" : of.capital);
        words.put("allies", list(of.allies, MOST_NAMES));
        words.put("enemies", list(of.enemies, MOST_NAMES));
        return words;
    }

    private @NotNull Map<String, String> common(@NotNull Where world, @NotNull Facts facts, int blocks, int blockSize) {
        Map<String, String> words = new HashMap<>();
        words.put("world", world.name());
        words.put("size", this.messages.count("cards.plot", blocks));
        words.put("area", number((long) blocks * blockSize * blockSize));
        words.put("founded", facts.founded() > 0 ? day(facts.founded()) : "");
        words.put("open", yesOrNo(facts.isOpen()));
        words.put("public", yesOrNo(facts.isPublic()));
        words.put("peaceful", yesOrNo(facts.isPeaceful()));
        words.put("spawn", facts.isPublic() && facts.canVisit() ? facts.name() : "");
        words.put("board", PlainText.of(facts.board()));
        if (this.settings.showsResidents()) {
            words.put("names", list(facts.names(), MOST_NAMES));
            words.put("ranks", new TreeMap<>(facts.ranks()).entrySet().stream().filter(rank -> !rank.getValue().isEmpty())
                    .map(rank -> rank.getKey() + ": " + list(rank.getValue(), MOST_RANKS)).collect(Collectors.joining("; ")));
        }
        if (this.settings.showsMoney() && facts.money() != null) {
            Facts.Money money = facts.money();
            words.put("bank", money.bank() == null ? "" : price(money.bank()));
            words.put("tax", money.isShare() ? this.messages.number(money.tax(), money.tax() == Math.rint(money.tax()) ? 0 : 1) + "%"
                    : price(money.tax()));
            words.put("upkeep", money.upkeep() == null ? "" : price(money.upkeep()));
        }
        return words;
    }

    /** @param blocks how many town blocks are sold or shown together */
    @NotNull Map<String, String> plot(@NotNull OfTown of, @NotNull TownFacts.Plot plot, int blocks) {
        Map<String, String> words = new HashMap<>();
        words.put("world", of.world.name());
        words.put("town", of.town.facts().title());
        words.put("kind", this.settings.plots().name(plot.kind()));
        words.put("plot", plot.name());
        words.put("size", this.messages.count("cards.plot", blocks));
        words.put("area", number((long) blocks * of.blockSize * of.blockSize));
        words.put("price", plot.price() == null ? "" : price(plot.price()));
        words.put("owner", this.settings.showsResidents() && plot.owner() != null ? plot.owner() : "");
        return words;
    }

    private @NotNull String list(@NotNull List<String> names, int most) {
        String first = names.stream().sorted(String.CASE_INSENSITIVE_ORDER).limit(most).collect(Collectors.joining(", "));
        return names.size() > most ? this.messages.of("cards.more", "count", number(names.size() - most)).replace("{names}", first) : first;
    }

    private @NotNull String leader(@Nullable String name) {
        return this.settings.showsLeaders() && name != null ? name : "";
    }

    private @NotNull String day(long time) {
        return Instant.ofEpochMilli(time).atZone(this.zone).toLocalDate().toString();
    }

    private @NotNull String price(double amount) {
        return this.settings.currency().of(amount, this.messages.language());
    }

    private @NotNull String number(long number) {
        return this.messages.number(number);
    }

    private @NotNull String yesOrNo(boolean is) {
        return this.messages.of(is ? "cards.yes" : "cards.no");
    }

    private @NotNull String onOrOff(boolean is) {
        return this.messages.of(is ? "cards.on" : "cards.off");
    }
}
