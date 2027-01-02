package com.minecraftcitiesnetwork.prettymap.playerwarps;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Which picture a warp has: the name of an icon, or a colour for a dot.
 *
 * @param ofCategories by the name of the category in small letters
 * @param ofWarps by the name in commands in small letters
 */
record WarpIcons(@NotNull String warps, @NotNull String serverWarps, @NotNull String sponsored,
                 @NotNull Map<String, String> ofCategories, @NotNull Map<String, String> ofWarps) {

    @NotNull String of(@NotNull Place warp) {
        String usual = warp.sponsored() != null ? this.sponsored : warp.owner() == null ? this.serverWarps : this.warps;
        return Stream.concat(Stream.of(warp.command()).map(name -> this.ofWarps.get(name.toLowerCase(Locale.ROOT))),
                        warp.categories().stream().map(category -> this.ofCategories.get(category.id().toLowerCase(Locale.ROOT))))
                .filter(Objects::nonNull).findFirst().orElse(usual);
    }
}
