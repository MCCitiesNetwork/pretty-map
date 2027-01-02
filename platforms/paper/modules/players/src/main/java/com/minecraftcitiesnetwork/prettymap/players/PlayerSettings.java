package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What stands in the module's config.yml.
 *
 * @param skinsFrom the website that has the pictures of skins, as in {@link SkinWebsites#skins}
 * @param atFirst what the map shows of somebody who never chose
 * @param atMost what it shows of anybody
 * @param hide worlds and states in which nobody shows, in small letters
 * @param showsInvisible whether players show who are invisible in the game, such as by a potion
 * @param hasPeople whether players are little people up close, and not only pins
 * @param areNamesShown whether pins have their names also without the mouse
 * @param hasMounts whether little people sit on what they ride
 * @param every how many seconds lie between two looks at where everybody is
 */
record PlayerSettings(boolean hasFaces, @NotNull String skinsFrom, @NotNull Share atFirst, @NotNull Share atMost,
                      @NotNull Set<String> hide, boolean showsInvisible, boolean hasPeople, boolean areNamesShown, boolean hasMounts, int every) {

    private static final String WORLD = "world:";
    private static final String SNEAKING = "sneaking";
    private static final String UNDERGROUND = "underground";
    private static final Set<String> STATES = Set.of(SNEAKING, UNDERGROUND, "creative", "adventure", "survival");
    private static final int LONGEST = 10;

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull PlayerSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        Set<String> hide = new SettingReader(problems).list(file.node("hide"), List.of()).stream()
                .map(PlayerSettings::word).filter(entry -> !entry.isEmpty()).collect(Collectors.toUnmodifiableSet());
        hide.stream().filter(entry -> !entry.startsWith(WORLD) && !STATES.contains(entry))
                .forEach(entry -> problems.accept("hide has the unknown entry \"" + entry + "\", which hides nobody"));
        return new PlayerSettings(file.node("faces").getBoolean(true),
                SkinWebsites.of(null, file.node("skins-from").getString(), problems).skins(), share(file.node("at-first"), Share.HIDDEN, problems),
                // Hiding everybody is what removing the module is for
                share(file.node("at-most"), Share.PIN, problems), hide,
                file.node("invisible").getBoolean(false), file.node("people").getBoolean(true),
                word(file.node("names").getString("")).equals("always"), file.node("mounts").getBoolean(true),
                Math.clamp(file.node("every").getInt(1), 1, LONGEST));
    }

    private static @NotNull String word(@NotNull String written) {
        return written.strip().toLowerCase(Locale.ROOT);
    }

    private static @NotNull Share share(@NotNull ConfigurationNode from, @NotNull Share least, @NotNull Consumer<String> problems) {
        if (from.raw() == null) {
            return Share.FULL;
        }
        String written = word(from.getString(""));
        for (Share share : Share.values()) {
            if (share.compareTo(least) >= 0 && share.name().equalsIgnoreCase(written)) {
                return share;
            }
        }
        // Whoever wrote something wanted to show less than everything
        problems.accept(from.key() + " has the unknown value \"" + written + "\", so pin is used");
        return Share.PIN;
    }

    /**
     * Why nobody in this state is on the map, as in the names of the texts {@code game.why-}. Null when they may be.
     *
     * @param world all names of the world
     * @param mode the game mode in small letters
     */
    @Nullable String whyHidden(@NotNull List<String> world, @NotNull String mode, boolean isSneaking,
                               @NotNull BooleanSupplier isUnderground) {
        if (this.hide.isEmpty()) {
            return null;
        }
        if (world.stream().anyMatch(name -> this.hide.contains(WORLD + word(name)))) {
            return "world";
        }
        if (this.hide.contains(mode)) {
            return "game-mode";
        }
        if (isSneaking && this.hide.contains(SNEAKING)) {
            return "sneaking";
        }
        return this.hide.contains(UNDERGROUND) && isUnderground.getAsBoolean() ? "underground" : null;
    }

    /** What pages have to know, as JSON. Empty when all is as usual. */
    @NotNull String look() {
        JsonObject look = new JsonObject();
        if (!this.hasPeople) {
            look.addProperty("people", false);
        }
        if (this.areNamesShown) {
            look.addProperty("names", "always");
        }
        if (this.every > 1) {
            look.addProperty("every", this.every);
        }
        return look.isEmpty() ? "" : look.toString();
    }
}
