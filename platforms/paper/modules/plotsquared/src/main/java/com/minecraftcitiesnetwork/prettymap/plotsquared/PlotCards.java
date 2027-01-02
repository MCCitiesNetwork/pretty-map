package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/** Finds the words for the texts of plots. Whatever is not known or must not be shown is not there. */
final class PlotCards {

    /** What PlotSquared calls everybody in its lists of players. */
    static final UUID EVERYBODY = UUID.fromString("1-1-3-3-7");
    /** A marker has room for only so much text. */
    private static final int MOST_NAMES = 20;

    private final PlotSettings settings;
    private final Names names;
    private final Messages messages;
    private final ZoneId zone;

    PlotCards(@NotNull PlotSettings settings, @NotNull Names names, @NotNull Messages messages, @NotNull ZoneId zone) {
        this.settings = settings;
        this.names = names;
        this.messages = messages;
        this.zone = zone;
    }

    @NotNull Map<String, String> plot(@NotNull AreaFacts area, @NotNull PlotGroup group) {
        PlotFacts plot = group.first();
        Map<String, String> words = common(area, plot.id(), group.box(), group.area(), group.isBox());
        if (group.is(PlotFacts::hidesInfo)) {
            return words;
        }
        words.put("alias", plot.alias());
        words.put("plots", group.plots().size() == 1 ? "" : this.messages.count("cards.plot", group.plots().size()));
        words.put("price", plot.price() > 0 ? price(plot.price()) : "");
        words.put("rating", plot.rating() == null ? "" : rating(plot.rating()));
        words.put("done", plot.done() > 0 ? day(Instant.ofEpochSecond(plot.done())) : "");
        words.put("claimed", plot.claimed() > 0 ? day(Instant.ofEpochMilli(plot.claimed())) : "");
        words.put("description", plot.description());
        words.put("cluster", plot.cluster());
        words.put("visit", plot.canVisit() ? area.address(plot) : "");
        if (this.settings.showsOwners()) {
            words.put("owner", plot.owner() == null ? this.messages.of("cards.server") : list(group.owners(), this.names::of));
        }
        if (this.settings.showsTrusted()) {
            words.put("trusted", list(all(group, PlotFacts::trusted), this::name));
            words.put("members", list(all(group, PlotFacts::members), this::name));
        }
        if (this.settings.showsDenied()) {
            words.put("denied", list(all(group, PlotFacts::denied), this::name));
        }
        return words;
    }

    @NotNull Map<String, String> free(@NotNull AreaFacts area, @NotNull String id, @NotNull Rectangle land) {
        Map<String, String> words = common(area, id, land, land.area(), true);
        words.put("price", area.price() > 0 ? price(area.price()) : "");
        return words;
    }

    private @NotNull Map<String, String> common(@NotNull AreaFacts area, @NotNull String id, @NotNull Rectangle box, long blocks, boolean isBox) {
        int width = box.east() - box.west();
        int height = box.south() - box.north();
        String size = this.messages.of("cards.size", "width", width).replace("{height}", String.valueOf(height));
        return new HashMap<>(Map.of("id", id, "world", area.world(), "part", area.part(), "width", String.valueOf(width),
                "height", String.valueOf(height), "area", this.messages.number(blocks),
                "size", isBox ? size : this.messages.of("cards.up-to", "size", size)));
    }

    private static @NotNull Collection<UUID> all(@NotNull PlotGroup group, @NotNull Function<PlotFacts, List<UUID>> which) {
        return group.plots().stream().flatMap(plot -> which.apply(plot).stream()).collect(Collectors.toSet());
    }

    private @NotNull String name(@NotNull UUID player) {
        if (player.equals(EVERYBODY)) {
            return this.messages.of("cards.everybody");
        }
        String name = this.names.of(player);
        return name.isEmpty() ? this.messages.of("cards.somebody") : name;
    }

    private @NotNull String list(@NotNull Collection<UUID> players, @NotNull Function<UUID, String> toName) {
        List<String> all = players.stream().map(toName).filter(name -> !name.isEmpty()).sorted(String.CASE_INSENSITIVE_ORDER).toList();
        String first = all.stream().limit(MOST_NAMES).collect(Collectors.joining(", "));
        return all.size() > MOST_NAMES ? this.messages.of("cards.more", "count", this.messages.number(all.size() - MOST_NAMES)).replace("{names}", first)
                : first;
    }

    private @NotNull String rating(@NotNull PlotFacts.Rating rating) {
        return rating.isShare() ? Math.round(rating.average() * 100) + "%"
                : this.messages.of("cards.rating", "most", rating.most()).replace("{rating}", this.messages.number(rating.average(), 1));
    }

    private @NotNull String day(@NotNull Instant time) {
        return Objects.toString(time.atZone(this.zone).toLocalDate());
    }

    private @NotNull String price(double amount) {
        return this.settings.currency().of(amount, this.messages.language());
    }
}
