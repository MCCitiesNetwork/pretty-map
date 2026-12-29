package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param isBeyondShown whether the map goes on behind the border of every world
 * @param worlds where else it does, in small letters
 */
record BorderSettings(boolean isBeyondShown, @NotNull Set<String> worlds) {

    static @NotNull BorderSettings read(@NotNull ConfigurationNode file) {
        ConfigurationNode beyond = file.node("show-beyond");
        // One name alone is as good as a list of one
        List<? extends ConfigurationNode> names = beyond.isList() ? beyond.childrenList()
                : beyond.raw() instanceof String text && !text.matches("(?i)true|false") ? List.of(beyond) : List.of();
        return new BorderSettings(names.isEmpty() && beyond.getBoolean(false),
                names.stream().map(name -> name.getString("").strip().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet()));
    }

    /** @param world all names of the world */
    boolean showsBeyond(@NotNull List<String> world) {
        return this.isBeyondShown || world.stream().anyMatch(name -> this.worlds.contains(name.toLowerCase(Locale.ROOT)));
    }
}
