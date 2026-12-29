package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What visitors and players read, from {@code messages.yml}.
 *
 * @param language how numbers are written
 * @param clock    12 or 24
 * @param texts    by their part and name, such as {@code game.hidden}
 * @param changed  what is not English for the page, by its name alone. The page knows the English itself
 */
public record Messages(@NotNull Locale language, int clock, @NotNull Map<String, String> texts, @NotNull Map<String, String> changed) {

    private static final int HALF_DAY = 12;
    private static final int WHOLE_DAY = 24;
    private static final String PAGE = "page";

    /** @param english the file that came with the plugin. Whatever is missing in the other one is taken from it */
    static @NotNull Messages of(@NotNull ConfigurationNode written, @NotNull ConfigurationNode english) {
        Map<String, String> texts = new TreeMap<>();
        Map<String, String> changed = new TreeMap<>();
        for (ConfigurationNode part : english.childrenMap().values()) {
            for (ConfigurationNode text : part.childrenMap().values()) {
                String usual = Objects.requireNonNull(text.getString());
                String now = written.node(part.key(), text.key()).getString(usual);
                texts.put(part.key() + "." + text.key(), now);
                if (PAGE.equals(part.key()) && !now.equals(usual)) {
                    changed.put(String.valueOf(text.key()), now);
                }
            }
        }
        Locale language = Locale.forLanguageTag(written.node("language").getString("en").strip().replace('_', '-'));
        return new Messages(language.getLanguage().isEmpty() ? Locale.ENGLISH : language,
                written.node("clock").getInt(WHOLE_DAY) == HALF_DAY ? HALF_DAY : WHOLE_DAY, Map.copyOf(texts), changed);
    }

    /** As they come with the plugin. */
    public static @NotNull Messages english() {
        try {
            ConfigurationNode usual = SettingsFile.of(new PluginFolder(Path.of("")), SettingsLoader.MESSAGES, Logger.getAnonymousLogger()).bundledNode();
            return of(usual, usual);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** @param name such as {@code game.hidden}. One that is not in the file is a mistake of ours */
    public @NotNull String of(@NotNull String name) {
        String text = this.texts.get(name);
        if (text == null) {
            throw new IllegalArgumentException("There is no text " + name);
        }
        return text;
    }

    /** With this in place of {@code {word}}. */
    public @NotNull String of(@NotNull String name, @NotNull String word, @NotNull Object value) {
        return of(name).replace("{" + word + "}", value.toString());
    }

    /** One of something has a text of its own, and the text for more has an s at the end of its name. */
    public @NotNull String count(@NotNull String name, long number) {
        return number == 1 ? of(name) : of(name + "s", "count", number(number));
    }

    public @NotNull String number(long number) {
        return String.format(this.language, "%,d", number);
    }

    public @NotNull String number(double number, int digits) {
        return String.format(this.language, "%,." + digits + "f", number);
    }
}
