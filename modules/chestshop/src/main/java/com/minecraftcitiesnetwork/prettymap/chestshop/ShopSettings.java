package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners whether everybody may see whose a shop is
 * @param showsUseless whether shops are there where nothing can be bought or sold right now
 * @param icon the name of a picture, or a colour for a dot
 * @param uselessIcon the same for shops where nothing can be bought or sold right now
 */
record ShopSettings(boolean showsOwners, boolean showsAdminShops, boolean showsUseless, @NotNull ShownFilter filter,
                    @NotNull String icon, @NotNull String uselessIcon, double size, double farthest, @NotNull CardText text,
                    int secondsBetweenAll) {

    private static final String ITEM = "{item}";
    private static final String TITLE = ITEM + " {price}";
    private static final List<String> DETAILS = List.of("**Buy** {buy}", "**Sell** {sell}", "{owner}");
    /** Each round asks the database for every shop. */
    private static final int LEAST_SECONDS = 30;

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull ShopSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        String title = file.node("texts", "title").getString(TITLE);
        if (!title.startsWith(ITEM)) {
            problems.accept("the title has to begin with " + ITEM + ", or the search could not sort shops");
            title = TITLE;
        }
        return new ShopSettings(file.node("owners").getBoolean(true), file.node("admin-shops").getBoolean(true),
                file.node("sold-out").getBoolean(true), ShownFilter.read(file, reader),
                file.node("icons", "shops").getString("#d9730d"), file.node("icons", "sold-out").getString("#868e96"),
                file.node("size").getDouble(1), file.node("farthest").getDouble(250),
                new CardText(title, reader.list(file.node("texts", "details"), DETAILS)),
                Math.max(LEAST_SECONDS, file.node("read-again-after").getInt(60)));
    }
}
