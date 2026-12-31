package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.DoubleSummaryStatistics;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Turns claims into markers. For one thread only. */
final class ClaimMarkers {

    private static final int CORNERS_OF_BOX = 4;
    /** Of those who may do the same thing. A marker has room for only so much text. */
    private static final int MOST_NAMES = 20;
    /** What the owner of the server calls it when a claim is nobody's. */
    private static final String NOBODY = "administrator";

    private final ClaimSettings settings;
    private final Names names;
    private final Messages messages;
    /** What the last look at each world showed. Most claims stay as they are for long, and nobody gets another name. */
    private final Map<String, Map<String, Shown>> last = new HashMap<>();

    /** @param marker null when it must not be shown */
    private record Shown(@NotNull Land claim, @Nullable Marker marker) {
    }

    ClaimMarkers(@NotNull ClaimSettings settings, @NotNull Names names, @NotNull Messages messages) {
        this.settings = settings;
        this.names = names;
        this.messages = messages;
    }

    /** @param worlds all names of the world that the claims are in, the usual one first */
    @NotNull Map<String, Marker> of(@NotNull List<String> worlds, @NotNull List<Land> claims) {
        Map<String, Shown> before = this.last.getOrDefault(worlds.getFirst(), Map.of());
        Map<String, Shown> now = new HashMap<>();
        Map<String, Marker> markers = new HashMap<>();
        for (Land claim : claims) {
            Shown shown = before.get(claim.key());
            if (shown == null || !shown.claim.equals(claim)) {
                shown = new Shown(claim, isShown(worlds, claim.owner()) ? marker(worlds.getFirst(), claim) : null);
            }
            now.put(claim.key(), shown);
            if (shown.marker != null) {
                markers.put(claim.key(), shown.marker);
            }
        }
        this.last.put(worlds.getFirst(), now);
        return markers;
    }

    private boolean isShown(@NotNull List<String> worlds, @Nullable UUID owner) {
        if (owner == null && !this.settings.showsAdminClaims()) {
            return false;
        }
        ShownFilter filter = this.settings.filter();
        return filter.showsAll() || filter.shows(worlds, owner == null ? List.of(NOBODY)
                : List.of(owner.toString(), this.names.of(owner).orElse("")), List.of());
    }

    private @NotNull Marker marker(@NotNull String world, @NotNull Land claim) {
        Map<String, String> values = values(world, claim);
        int colour = this.settings.colours().of(claim, this.names);
        Marker.Builder marker = claim.hasHeights() || this.settings.hasWalls()
                ? Marker.area(claim.corners(), claim.low(), claim.high() + 1.0) : Marker.ground(claim.corners());
        CardText text = this.settings.texts().of(claim);
        marker.label(text.title(values)).detail(text.details(values, Marker::plain))
                .colour(colour).fill(colour, this.settings.opacity()).width(this.settings.width());
        if (this.settings.hidesFromAfar()) {
            marker.distance(0, this.settings.farthest());
        }
        return marker.build();
    }

    /** What is empty or must not be shown is not in it. */
    private @NotNull Map<String, String> values(@NotNull String world, @NotNull Land claim) {
        long width = Math.round(length(claim.corners(), Shape.Corner::x));
        long height = Math.round(length(claim.corners(), Shape.Corner::z));
        String box = this.messages.of("cards.size", "width", width).replace("{height}", String.valueOf(height));
        String size = claim.corners().size() == CORNERS_OF_BOX ? box : this.messages.of("cards.up-to", "size", box);
        Map<String, String> values = new HashMap<>(Map.of("id", claim.id(), "world", world,
                "area", this.messages.number(Outline.area(claim.corners())),
                "width", String.valueOf(width), "height", String.valueOf(height),
                "size", size,
                "subdivisions", claim.parts() == 0 ? "" : String.valueOf(claim.parts())));
        if (this.settings.showsOwners() && claim.owner() != null) {
            this.names.of(claim.owner()).ifPresent(name -> values.put("owner", name));
        }
        if (this.settings.showsTrusted()) {
            values.put("managers", list(claim.trust().managers()));
            values.put("builders", list(claim.trust().builders()));
            values.put("containers", list(claim.trust().containers()));
            values.put("accessors", list(claim.trust().accessors()));
            // Those who are trusted in a whole claim are mostly trusted in its parts as well
            values.put("nobody", claim.trust().isEmpty() && !claim.isPart() ? this.messages.of("cards.nobody") : "");
        }
        return values;
    }

    private static double length(@NotNull List<Shape.Corner> corners, @NotNull ToDoubleFunction<Shape.Corner> along) {
        DoubleSummaryStatistics all = corners.stream().mapToDouble(along).summaryStatistics();
        return all.getMax() - all.getMin();
    }

    private @NotNull String list(@NotNull List<String> trusted) {
        String names = trusted.stream().map(this.names::ofTrusted).sorted(String.CASE_INSENSITIVE_ORDER).limit(MOST_NAMES)
                .collect(Collectors.joining(", "));
        return trusted.size() > MOST_NAMES ? this.messages.of("cards.more", "count", trusted.size() - MOST_NAMES).replace("{names}", names) : names;
    }
}
