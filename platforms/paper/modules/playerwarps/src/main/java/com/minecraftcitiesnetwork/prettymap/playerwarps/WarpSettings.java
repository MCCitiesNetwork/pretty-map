package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.settings.CardText;
import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners whether everybody may see whose a warp is
 * @param showsRestricted whether warps are there that not everybody can go to
 * @param secondsBetweenAll how often all warps are read even if nothing was heard
 */
record WarpSettings(@NotNull String name, boolean isShownAtFirst, boolean showsOwners, boolean showsServerWarps,
                    boolean showsRestricted, boolean showsUnsafe, @NotNull ShownFilter filter, @NotNull WarpIcons icons,
                    double size, double farthest, @NotNull Currency currency, @NotNull CardText text, int secondsBetweenAll) {

    private static final List<String> DETAILS = List.of("{description}", "**Owner:** {owner}", "**Category:** {category}",
            "**Rating:** {rating} {stars} ({ratings})", "**Visits:** {visits}", "**Favourite of:** {favourites}",
            "**Price:** {price}", "**Created:** {created}", "**Sponsored:** {sponsored}", "**Needs:** {needs}",
            "**Go there:** /pw {warp}");

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull WarpSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        ConfigurationNode icons = file.node("icons");
        String name = file.node("name").getString("").strip();
        return new WarpSettings(name.isEmpty() ? "Warps" : name, file.node("shown-at-first").getBoolean(true),
                file.node("owners").getBoolean(true), file.node("server-warps").getBoolean(true),
                file.node("restricted").getBoolean(false), file.node("unsafe").getBoolean(true),
                ShownFilter.read(file, reader),
                new WarpIcons(icons.node("warps").getString("warp"), icons.node("server-warps").getString("server-warp"),
                        icons.node("sponsored").getString("sponsored-warp"), SettingReader.names(icons.node("of-categories")),
                        SettingReader.names(icons.node("of-warps"))),
                file.node("size").getDouble(1), file.node("farthest").getDouble(10_000),
                Currency.read(file, reader, "{amount}"),
                new CardText(file.node("texts", "title").getString("{name}"),
                        reader.list(file.node("texts", "details"), DETAILS)),
                Math.max(1, file.node("read-again-after").getInt(30)));
    }
}
