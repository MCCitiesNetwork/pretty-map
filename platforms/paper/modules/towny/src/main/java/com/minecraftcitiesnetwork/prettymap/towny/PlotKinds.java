package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * Which kinds of plots show, and how. Everything is by the names of kinds in small letters.
 *
 * @param names other names for kinds, for people
 */
record PlotKinds(boolean showsForSale, @NotNull Map<String, Boolean> shown, @NotNull Map<String, Integer> colours,
                 @NotNull Map<String, String> names) {

    /** All that Towny does not have itself. */
    private static final String OTHERS = "others";
    private static final String FOR_SALE = "for-sale";
    /** What Towny calls a plot without a kind. */
    private static final String PLAIN = "default";
    private static final Map<String, Integer> COLOURS = Map.ofEntries(Map.entry(FOR_SALE, 0x2B8A3E), Map.entry("shop", 0xE8590C),
            Map.entry("embassy", 0x7048E8), Map.entry("arena", 0xC92A2A), Map.entry("inn", 0xD6336C), Map.entry("farm", 0x74B816),
            Map.entry("bank", 0xF59F00), Map.entry("jail", 0x495057), Map.entry("wilds", 0x087F5B), Map.entry(PLAIN, 0x1C7ED6),
            Map.entry(OTHERS, 0x868E96));
    private static final Set<String> HIDDEN_AT_FIRST = Set.of("jail", "wilds", PLAIN, OTHERS);

    static @NotNull PlotKinds read(@NotNull ConfigurationNode file, @NotNull SettingReader reader) {
        ConfigurationNode plots = file.node("plots");
        Set<String> kinds = new HashSet<>(COLOURS.keySet());
        plots.childrenMap().keySet().forEach(kind -> kinds.add(small(String.valueOf(kind))));
        Map<String, Boolean> shown = new HashMap<>();
        Map<String, Integer> colours = new HashMap<>(COLOURS);
        for (String kind : kinds) {
            shown.put(kind, plots.node(kind).getBoolean(COLOURS.containsKey(kind) && !HIDDEN_AT_FIRST.contains(kind)));
        }
        file.node("colours").childrenMap().forEach((key, node) -> {
            String kind = small(String.valueOf(key));
            if (kinds.contains(kind)) {
                colours.put(kind, Objects.requireNonNull(reader.colour(node, COLOURS.getOrDefault(kind, COLOURS.get(OTHERS)))));
            }
        });
        return new PlotKinds(Boolean.TRUE.equals(shown.remove(FOR_SALE)), Map.copyOf(shown), Map.copyOf(colours),
                SettingReader.names(file.node("texts", "kinds")));
    }

    private static @NotNull String small(@NotNull String kind) {
        return kind.toLowerCase(Locale.ROOT);
    }

    boolean shows(@NotNull String kind) {
        Boolean isShown = this.shown.get(small(kind));
        return isShown == null ? this.shown.get(OTHERS) : isShown;
    }

    int colour(@NotNull String kind) {
        return this.colours.getOrDefault(small(kind), this.colours.get(OTHERS));
    }

    int colourForSale() {
        return this.colours.get(FOR_SALE);
    }

    /** What to call it on a card. Empty for a plot that is nothing special. */
    @NotNull String name(@NotNull String kind) {
        String own = this.names.get(small(kind));
        return own != null ? own : small(kind).equals(PLAIN) ? "" : kind;
    }
}
