package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/** Turns warps into markers. */
final class WarpMarkers {

    /** Warps are at the feet of whoever comes, and icons would be half in the ground there. */
    private static final double ABOVE_GROUND = 1;
    /** Where there is no room for all, sponsored warps show first, and then those with the most visits. */
    private static final int SPONSORED = 1_000_000_000;
    /** What the owner of the server calls it when a warp is nobody's. */
    private static final String OF_SERVER = "server";

    private final WarpSettings settings;
    private final Messages messages;
    private final Map<String, String> ownIcons;
    private final ZoneId zone;

    /** @param ownIcons what the icons that come with the module are called on the map */
    WarpMarkers(@NotNull WarpSettings settings, @NotNull Map<String, String> ownIcons, @NotNull ZoneId zone,
                @NotNull Messages messages) {
        this.settings = settings;
        this.messages = messages;
        this.ownIcons = ownIcons;
        this.zone = zone;
    }

    /** @param worlds all names of the world that the warps are in, the usual one first */
    @NotNull Map<String, Marker> of(@NotNull List<String> worlds, @NotNull List<Place> warps) {
        Map<String, Marker> markers = new HashMap<>();
        for (Place warp : warps) {
            if (isAllowed(warp) && isShown(worlds, warp)) {
                markers.put(String.valueOf(warp.id()), marker(worlds.getFirst(), warp));
            }
        }
        return markers;
    }

    private boolean isShown(@NotNull List<String> worlds, @NotNull Place warp) {
        ShownFilter filter = this.settings.filter();
        return filter.showsAll() || filter.shows(worlds,
                warp.owner() == null ? List.of(OF_SERVER) : List.of(warp.owner().toString(), warp.ownerName()),
                Stream.concat(Stream.of("warp:" + warp.command()),
                        warp.categories().stream().map(category -> "category:" + category.id())).toList());
    }

    private boolean isAllowed(@NotNull Place warp) {
        return (warp.owner() != null || this.settings.showsServerWarps())
                && (this.settings.showsRestricted() || !warp.needsPassword() && !warp.needsInvitation())
                && (this.settings.showsUnsafe() || warp.isSafe());
    }

    private @NotNull Marker marker(@NotNull String world, @NotNull Place warp) {
        Map<String, String> values = values(world, warp);
        Marker.Builder marker = Marker.point(warp.x(), warp.y() + ABOVE_GROUND, warp.z())
                .label(this.settings.text().title(values)).detail(this.settings.text().details(values, Marker::plain))
                .size(this.settings.size()).distance(0, this.settings.farthest())
                .importance(warp.sponsored() != null ? SPONSORED : Math.clamp(warp.visits(), 0, SPONSORED - 1));
        return SettingReader.wear(marker, this.settings.icons().of(warp), this.ownIcons).build();
    }

    /** What is empty or must not be shown is not in it. */
    private @NotNull Map<String, String> values(@NotNull String world, @NotNull Place warp) {
        Map<String, String> values = new HashMap<>();
        values.put("id", String.valueOf(warp.id()));
        values.put("world", world);
        String name = PlainText.of(warp.name());
        values.put("name", name.isEmpty() ? warp.command() : name);
        values.put("warp", warp.command());
        values.put("description", PlainText.of(warp.description()));
        values.put("category", warp.categories().stream().map(category -> PlainText.of(category.name()))
                .filter(category -> !category.isEmpty()).collect(Collectors.joining(", ")));
        values.put("visits", number(warp.visits()));
        values.put("needs", needs(warp));
        if (this.settings.showsOwners()) {
            values.put("owner", PlainText.of(warp.ownerName()));
        }
        if (warp.ratings() > 0) {
            String stars = PlainText.of(warp.stars());
            values.put("rating", this.messages.number(warp.rating(), 1));
            values.put("stars", stars.isEmpty() ? "★" : stars);
            values.put("ratings", number(warp.ratings()));
        }
        if (warp.favourites() > 0) {
            values.put("favourites", number(warp.favourites()));
        }
        if (warp.price() > 0) {
            values.put("price", this.settings.currency().of(warp.price(), this.messages.language()));
        }
        if (warp.created() > 0) {
            values.put("created", Instant.ofEpochMilli(warp.created()).atZone(this.zone).toLocalDate().toString());
        }
        if (warp.sponsored() != null) {
            String message = PlainText.of(warp.sponsored());
            values.put("sponsored", message.isEmpty() ? this.messages.of("cards.sponsored") : message);
        }
        return values;
    }

    private @NotNull String number(long number) {
        return this.messages.number(number);
    }

    private @NotNull String needs(@NotNull Place warp) {
        if (warp.needsPassword()) {
            return this.messages.of(warp.needsInvitation() ? "cards.password-and-invitation" : "cards.password");
        }
        return warp.needsInvitation() ? this.messages.of("cards.invitation") : "";
    }
}
