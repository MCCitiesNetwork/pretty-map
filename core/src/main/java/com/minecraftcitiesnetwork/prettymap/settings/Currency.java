package com.minecraftcitiesnetwork.prettymap.settings;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** How a module writes prices. @param form such as {@code ${amount}}, with the number in place of the word in braces */
public record Currency(@NotNull String form) {

    private static final String AMOUNT = "{amount}";
    /** Copied for each price, as threads cannot share one, and making one anew is slow. */
    private static final Map<Locale, DecimalFormat> WHOLE = new ConcurrentHashMap<>();
    private static final Map<Locale, DecimalFormat> CENTS = new ConcurrentHashMap<>();

    /** @param usual the form for a file without one, or with one that has no place for the number */
    public static @NotNull Currency read(@NotNull ConfigurationNode file, @NotNull SettingReader reader, @NotNull String usual) {
        String form = file.node("currency").getString(usual);
        if (form.contains(AMOUNT)) {
            return new Currency(form);
        }
        reader.problems().accept("currency needs " + AMOUNT + " in the place of the number");
        return new Currency(usual);
    }

    /** To cents, and without them when there are none. */
    public @NotNull String of(double price, @NotNull Locale language) {
        if (!Double.isFinite(price)) {
            return this.form.replace(AMOUNT, String.valueOf(price));
        }
        BigDecimal rounded = BigDecimal.valueOf(price).setScale(2, RoundingMode.HALF_EVEN);
        boolean isWhole = rounded.stripTrailingZeros().scale() <= 0;
        DecimalFormat format = (isWhole ? WHOLE : CENTS).computeIfAbsent(language,
                key -> new DecimalFormat(isWhole ? "#,##0" : "#,##0.00", DecimalFormatSymbols.getInstance(key)));
        return this.form.replace(AMOUNT, ((DecimalFormat) format.clone()).format(rounded));
    }
}
