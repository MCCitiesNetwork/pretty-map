package com.minecraftcitiesnetwork.prettymap.realty;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;

/**
 * The page about a plot on another website.
 *
 * @param address with {@code {world}} and {@code {plot}} where their names belong; empty when there is no such website
 */
record Listing(@NotNull String address) {

    /** The address of the page about a plot, or nothing. */
    @NotNull String of(@NotNull String world, @NotNull String plot) {
        return withoutMarks(this.address.strip().replace("{world}", encode(world)).replace("{plot}", encode(plot)));
    }

    /** Whatever else would mean something in the text of a marker. */
    private static @NotNull String withoutMarks(@NotNull String address) {
        return address.replace("*", "%2A").replace("[", "%5B").replace("]", "%5D").replace("\\", "%5C");
    }

    private static @NotNull String encode(@NotNull String name) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
