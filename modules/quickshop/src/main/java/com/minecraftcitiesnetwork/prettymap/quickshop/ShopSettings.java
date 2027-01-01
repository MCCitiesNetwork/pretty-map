package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners   whether everybody may see whose a shop is
 * @param showsUseless  whether shops are there where nobody can trade right now
 * @param icon          {@link #ITEM}, the name of a picture, or a colour for a dot
 * @param uselessIcon   the same for shops where nobody can trade right now
 * @param colourOfSales the colour of shops that sell
 */
record ShopSettings(boolean showsOwners, boolean showsAdminShops, boolean showsUseless, @NotNull ShownFilter filter, @NotNull String icon,
                    @NotNull String uselessIcon, int colourOfSales, int colourOfPurchases, int colourOfUseless, double size, double farthest,
                    @NotNull CardText text, @NotNull Currency currency) {

    static final String ITEM = "item";

    private static final String FIRST = "{item}";
    private static final String TITLE = FIRST + " {price}";
    private static final List<String> DETAILS = List.of("{frozen}", "**Buy** {buy}", "**Sell** {sell}", "**A full stack** {stack}", "**Room for** {room}",
            "**About:** {about}", "**Shop:** {name}", "**Owner:** {owner}");

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull ShopSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        String title = file.node("texts", "title").getString(TITLE);
        if (!title.startsWith(FIRST)) {
            problems.accept("the title has to begin with " + FIRST + ", or the search could not sort shops");
            title = TITLE;
        }
        ConfigurationNode colours = file.node("colours");
        return new ShopSettings(file.node("owners").getBoolean(true), file.node("admin-shops").getBoolean(true),
                file.node("sold-out").getBoolean(true), ShownFilter.read(file, reader),
                file.node("icons", "shops").getString(ITEM), file.node("icons", "sold-out").getString(ITEM),
                Objects.requireNonNull(reader.colour(colours.node("sells"), 0x2F9E44)),
                Objects.requireNonNull(reader.colour(colours.node("buys"), 0x1971C2)),
                Objects.requireNonNull(reader.colour(colours.node("sold-out"), 0x868E96)),
                file.node("size").getDouble(1), file.node("farthest").getDouble(250),
                new CardText(title, reader.list(file.node("texts", "details"), DETAILS)), Currency.read(file, reader, "${amount}"));
    }
}
