package com.minecraftcitiesnetwork.prettymap.realty;

import java.time.Duration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What somebody can do about a plot. It never says whose the plot is.
 *
 * @param price null when nobody has said one
 * @param time for how long somebody rents it, or null
 */
record Offer(@NotNull Kind kind, boolean isAuction, @Nullable Double price, @Nullable Duration time) {

    /** Each has a layer of its own. */
    enum Kind {
        SALE("for-sale", "Plots for sale", 0x2B8A3E), RENT("for-rent", "Plots for rent", 0x1971C2),
        NONE("other-plots", "others", "Other plots", 0x868E96);

        private final String setting;
        private final String layer;
        private final String title;
        private final int usualColour;

        Kind(@NotNull String name, @NotNull String title, int usualColour) {
            this(name, name, title, usualColour);
        }

        Kind(@NotNull String setting, @NotNull String layer, @NotNull String title, int usualColour) {
            this.setting = setting;
            this.layer = layer;
            this.title = title;
            this.usualColour = usualColour;
        }

        /** What it is called in config.yml. */
        @NotNull String setting() {
            return this.setting;
        }

        /** Browsers remember by this which layers somebody has switched on, so it never changes. */
        @NotNull String layer() {
            return "realty." + this.layer;
        }

        @NotNull String title() {
            return this.title;
        }

        int usualColour() {
            return this.usualColour;
        }
    }

    /** For a plot that nobody can have right now. */
    static final Offer NONE = new Offer(Kind.NONE, false, null, null);

    /** Null when the plot cannot be bought. */
    static @Nullable Offer sale(@Nullable Double price, boolean isAuction) {
        return price == null && !isAuction ? null : new Offer(Kind.SALE, isAuction, price, null);
    }

    static @NotNull Offer rent(double price, long seconds) {
        return new Offer(Kind.RENT, false, price, Duration.ofSeconds(seconds));
    }
}
