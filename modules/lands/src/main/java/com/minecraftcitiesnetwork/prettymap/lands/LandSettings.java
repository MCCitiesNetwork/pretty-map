package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.settings.Currency;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.net.URI;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param showsOwners    whether everybody may see whose lands and nations are
 * @param showsMembers   whether everybody may see the names of those who are in them
 * @param showsMoney     whether everybody may see what is in banks, and upkeep
 * @param headsFrom      the address of a website that says which skin a player has, or empty for none
 * @param areNamesShown  whether names always stand at icons, and not only under the mouse
 * @param farthest       from how near icons show
 * @param nearestNations from how far away on the names of nations show
 * @param secondsHeld    how long changes are held back, to show all together then. 0 shows each at once
 * @param secondsBetweenAll how often everything is read even if nothing was heard
 */
record LandSettings(@NotNull Map<LandLayer, Head> layers, boolean showsOwners, boolean showsMembers, boolean showsMoney,
                    boolean showsCamps, @NotNull AdminLands adminLands, @NotNull ShownFilter filter, boolean hasColoursOfLands,
                    int colourOfAdminLands, int colourWithoutNation, @NotNull Map<String, String> icons, @NotNull String headsFrom,
                    boolean areNamesShown,
                    double width, double opacity, double size, double farthest, double nearestNations, @NotNull LandTexts texts,
                    @NotNull Currency currency, int secondsHeld, int secondsBetweenAll) {

    static final String LAND = "land";
    static final String CAPITAL = "capital";
    static final String ADMIN_LAND = "admin-land";
    static final String CAMP = "camp";
    /** Instead of the name of a picture: the item that the land has as its icon in Lands. */
    static final String FROM_LANDS = "from-lands";
    /** The place for the player in the address of a website that knows skins. */
    static final String PLAYER = "{player}";
    private static final String PLAYER_DB = "https://playerdb.co/api/player/minecraft/" + PLAYER;
    /** The icons that come with the module. */
    static final List<String> OWN_ICONS = List.of(LAND, CAPITAL, ADMIN_LAND, CAMP);
    private static final int PURPLE = 0x9C36B5;
    private static final int GREY = 0x868E96;

    /** What stands in the page's list of layers. */
    record Head(@NotNull String name, boolean isShownAtFirst) {
    }

    /** Which lands of the server show. */
    enum AdminLands {
        ALL, LISTED, NONE;

        private static @NotNull AdminLands read(@NotNull ConfigurationNode from, @NotNull SettingReader reader) {
            String text = from.getString("listed").strip().toUpperCase(Locale.ROOT);
            for (AdminLands which : values()) {
                if (which.name().equals(text)) {
                    return which;
                }
            }
            reader.problems().accept("admin-lands has to be all, listed or none");
            return LISTED;
        }
    }

    private static @NotNull String heads(@NotNull ConfigurationNode from, @NotNull SettingReader reader) {
        String address = from.getString(PLAYER_DB).strip();
        if (address.equals("none")) {
            return "";
        }
        try {
            URI example = URI.create(address.replace(PLAYER, "Steve"));
            if (address.contains(PLAYER) && example.getHost() != null && List.of("https", "http").contains(example.getScheme())) {
                return address;
            }
        } catch (IllegalArgumentException ex) {
            // Told below
        }
        reader.problems().accept("heads-from has to be an address with " + PLAYER + " in it, or none");
        return PLAYER_DB;
    }

    /** Whoever wants changes to wait has to hear that they do not. */
    private static int secondsHeld(@NotNull ConfigurationNode from, @NotNull SettingReader reader) {
        int seconds = from.empty() ? 0 : from.getInt(-1);
        if (seconds < 0) {
            reader.problems().accept("show-changes-every has to be a number of seconds, or 0, so changes show at once");
        }
        return Math.max(0, seconds);
    }

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull LandSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        SettingReader reader = new SettingReader(problems);
        Map<LandLayer, Head> layers = new EnumMap<>(LandLayer.class);
        for (LandLayer layer : LandLayer.values()) {
            ConfigurationNode of = file.node("layers", layer.setting());
            String name = of.node("name").getString("").strip();
            layers.put(layer, new Head(name.isEmpty() ? layer.usualName() : name,
                    of.node("shown-at-first").getBoolean(layer.isUsuallyShown())));
        }
        ConfigurationNode colours = file.node("colours");
        return new LandSettings(Map.copyOf(layers), file.node("owners").getBoolean(true), file.node("members").getBoolean(false),
                file.node("money").getBoolean(false), file.node("camps").getBoolean(false),
                AdminLands.read(file.node("admin-lands"), reader), ShownFilter.read(file, reader),
                colours.node("of-lands").getBoolean(true), reader.colour(colours.node("admin-lands"), PURPLE),
                reader.colour(colours.node("without-nation"), GREY),
                OWN_ICONS.stream().collect(Collectors.toUnmodifiableMap(icon -> icon, icon -> file.node("icons", icon)
                        .getString(icon.equals(CAMP) ? CAMP : FROM_LANDS))), heads(file.node("heads-from"), reader),
                !file.node("icon-names").getString("always").equals("hover"),
                file.node("width").getDouble(2), file.node("opacity").getDouble(.25), file.node("size").getDouble(1),
                file.node("farthest").getDouble(5000), file.node("nearest-nations").getDouble(3000),
                LandTexts.read(file.node("texts"), reader), Currency.read(file, reader, "${amount}"),
                secondsHeld(file.node("show-changes-every"), reader),
                Math.max(1, file.node("read-again-after").getInt(10)));
    }
}
