package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * The part of page.yml about colours, and about what stands on the page.
 *
 * @param theme            light, dark, or device for as each visitor's device wants it
 * @param accentColour     as {@code #rrggbb}, or null for the usual blue
 * @param accentColourDark the same for the dark theme. Without one it is worked out
 * @param website          a whole address, or null
 * @param logo             the name of a file in icons/ without its ending, or null
 * @param hide             parts of the page that are not there
 */
@ConfigSerializable
public record LookSettings(
        @Setting("theme") @Nullable String theme,
        @Setting("accent-colour") @Nullable String accentColour,
        @Setting("accent-colour-dark") @Nullable String accentColourDark,
        @Setting("website") @Nullable String website,
        @Setting("logo") @Nullable String logo,
        @Setting("hide") @Nullable List<String> hide
) {

    static final String DEVICE = "device";
    private static final String USUAL_ACCENT = "#0063c0";
    private static final List<String> THEMES = List.of(DEVICE, "light", "dark");
    /** map.css knows these words. */
    private static final List<String> PARTS = List.of("search", "worlds", "layers", "coordinates", "clock", "ruler", "globe", "zoom",
            "time-of-day", "free-flight");
    private static final Pattern ICON = Pattern.compile("[a-z0-9_-]{1,64}");

    public LookSettings {
        theme = Written.oneOf(THEMES, theme);
        accentColour = Written.colour(accentColour);
        // The blue has a dark shade of its own in map.css
        accentColour = USUAL_ACCENT.equals(accentColour) ? null : accentColour;
        accentColourDark = Written.colour(accentColourDark);
        if (accentColourDark == null && accentColour != null) {
            accentColourDark = Written.readableInTheDark(accentColour);
        }
        website = address(website);
        logo = logo == null ? "" : logo.strip().replaceFirst("\\.png$", "");
        logo = ICON.matcher(logo).matches() ? logo : null;
        hide = hide == null ? List.of() : hide.stream().map(Written::word).filter(PARTS::contains).distinct().toList();
    }

    /** People write example.com, but a link has to say how to get there. */
    private static @Nullable String address(@Nullable String written) {
        String address = written == null ? "" : written.strip();
        if (address.isEmpty() || address.matches("(?s).*\\s.*")) {
            return null;
        }
        return address.matches("(?i)https?://.+") ? address : "https://" + address;
    }
}
