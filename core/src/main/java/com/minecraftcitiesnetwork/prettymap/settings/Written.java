package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads words, numbers and colours as people write them. What makes no sense counts as if it was not there. */
final class Written {

    private static final int WHITE = 255;
    /** The box of the page in the dark, and how well a colour has to stand out from it. 1 is not at all, 21 is white on black. */
    private static final int DARK_BOX = 0x1C1D21;
    private static final double READABLE = 7;
    private static final int STEPS = 20;

    private Written() {
    }

    static @NotNull String word(@Nullable String written) {
        return written == null ? "" : written.strip().toLowerCase(Locale.ROOT);
    }

    /** The first one for whatever is none of them. */
    static @NotNull String oneOf(@NotNull List<String> words, @Nullable String written) {
        return words.contains(word(written)) ? word(written) : words.getFirst();
    }

    /** A number that is missing arrives as 0. */
    static int number(int written, int least, int most, int usual) {
        return written <= 0 ? usual : Math.clamp(written, least, most);
    }

    /** A colour as {@code #rrggbb} in small letters, or null. */
    static @Nullable String colour(@Nullable String written) {
        Integer colour = SettingReader.colour(word(written));
        return colour == null ? null : text(colour);
    }

    private static @NotNull String text(int colour) {
        return String.format(Locale.ROOT, "#%06x", colour);
    }

    /** The same colour, but as much lighter as it takes to read it in the dark. */
    static @NotNull String readableInTheDark(@NotNull String colour) {
        int from = Integer.parseInt(colour.substring(1), 16);
        int now = from;
        for (int step = 1; step <= STEPS && contrast(now, DARK_BOX) < READABLE; step++) {
            now = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                int part = from >> shift & WHITE;
                now |= part + (WHITE - part) * step / STEPS << shift;
            }
        }
        return text(now);
    }

    /** As the rules for websites that everybody can read (WCAG) work it out. */
    static double contrast(int one, int other) {
        double a = brightness(one);
        double b = brightness(other);
        return (Math.max(a, b) + .05) / (Math.min(a, b) + .05);
    }

    private static double brightness(int colour) {
        return .2126 * light(colour >> 16) + .7152 * light(colour >> 8) + .0722 * light(colour);
    }

    private static double light(int part) {
        double share = (part & WHITE) / (double) WHITE;
        return share <= .04045 ? share / 12.92 : Math.pow((share + .055) / 1.055, 2.4);
    }
}
