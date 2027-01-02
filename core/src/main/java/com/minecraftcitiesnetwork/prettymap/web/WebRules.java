package com.minecraftcitiesnetwork.prettymap.web;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * What the owner lets visitors do.
 *
 * @param isFindable whether search engines may list the map
 * @param framing    the Content-Security-Policy that says which websites may show the map, or an empty text for all
 * @param livePages  so many open pages of one world hear of news
 * @param questions  so often one visitor may ask the web API
 * @param hidden     what the web API does not tell
 * @param proxies    who may say who a visitor is
 */
public record WebRules(boolean isFindable, @NotNull String framing, int livePages, int questions, @NotNull Set<String> hidden,
                       @NotNull Proxies proxies) {

    /** As it is when nothing is set. */
    public static final WebRules USUAL = new WebRules(true, "", 2000, 100, Set.of(), Proxies.NONE);

    /** What browsers take as a website, such as https://example.com or *.example.com:8443. */
    private static final Pattern WEBSITE = Pattern.compile("\\*|(https?://)?(\\*\\.)?[a-z0-9-]+(\\.[a-z0-9-]+)*(:\\d{1,5})?");

    /**
     * Lets these websites show the map in their pages, and its own.
     *
     * @param websites none for all. What cannot be the name of one is left out, but does not open the map for all others
     */
    public static @NotNull String framing(@NotNull List<String> websites) {
        return websites.isEmpty() ? "" : Stream.concat(Stream.of("frame-ancestors 'self'"), websites.stream()
                .map(website -> website.toLowerCase(Locale.ROOT).replaceFirst("(?<![:/])/.*", ""))
                .filter(website -> WEBSITE.matcher(website).matches())).collect(Collectors.joining(" "));
    }
}
