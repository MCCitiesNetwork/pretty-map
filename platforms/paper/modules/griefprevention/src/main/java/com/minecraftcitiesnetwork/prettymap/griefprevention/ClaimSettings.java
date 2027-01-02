package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners whether everybody may see whose a claim is
 * @param showsTrusted whether everybody may see who can do what in a claim
 * @param hidesFromAfar whether claims show only from as near as {@code farthest} says
 * @param secondsBetweenAll how often all claims are read even if nothing was heard
 */
record ClaimSettings(@NotNull String name, boolean isShownAtFirst, boolean showsOwners, boolean showsTrusted,
                     boolean showsAdminClaims, boolean showsSubdivisions, boolean hasWalls, @NotNull ShownFilter filter,
                     @NotNull ClaimColours colours, double width, double opacity, boolean hidesFromAfar,
                     double farthest, @NotNull ClaimTexts texts, int secondsBetweenAll) {

    private static final int GOLD = 0xFAB005;
    private static final int PURPLE = 0x9C36B5;
    private static final int WHITE = 0xF1F3F5;
    private static final List<String> DETAILS = List.of("**Size:** {size}", "**Area:** {area} blocks",
            "**Subdivisions:** {subdivisions}", "**May manage:** {managers}", "**May build:** {builders}",
            "**May open containers:** {containers}", "**May enter:** {accessors}", "**Trusted:** {nobody}");

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull ClaimSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        boolean showsOwners = file.node("owners").getBoolean(false);
        ConfigurationNode colours = file.node("colours");
        ConfigurationNode texts = file.node("texts");
        String name = file.node("name").getString("").strip();
        return new ClaimSettings(name.isEmpty() ? "Claims" : name, file.node("shown-at-first").getBoolean(false),
                showsOwners, file.node("trusted").getBoolean(false), file.node("admin-claims").getBoolean(true),
                file.node("subdivisions").getBoolean(false), file.node("walls").getBoolean(false),
                ShownFilter.read(file, reader),
                new ClaimColours(reader.colour(colours.node("claims"), GOLD),
                        reader.colour(colours.node("admin-claims"), PURPLE),
                        reader.colour(colours.node("subdivisions"), WHITE),
                        // The same colour would tell which claims belong to the same player
                        showsOwners && colours.node("one-for-each-owner").getBoolean(false),
                        reader.colours(colours.node("of-owners")), reader.colours(colours.node("of-claims"))),
                file.node("width").getDouble(2), file.node("opacity").getDouble(.25),
                file.node("hide-from-afar").getBoolean(false), file.node("farthest").getDouble(2500),
                new ClaimTexts(texts.node("claim").getString("Claim of {owner}, {size}"),
                        texts.node("admin-claim").getString("Administrative claim, {size}"),
                        texts.node("subdivision").getString("Part of a claim of {owner}, {size}"),
                        reader.list(texts.node("details"), DETAILS)),
                Math.max(1, file.node("read-again-after").getInt(30)));
    }
}
