package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.regex.Pattern;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Takes the colours of the game out of a text that players wrote. For modules. */
public final class PlainText {

    private static final Pattern COLOURS = Pattern.compile("[&§](?:#[0-9a-fA-F]{6}|[0-9a-fk-orxA-FK-ORX])");
    private static final Pattern MARKS = Pattern.compile("[&§<]");
    private static final Pattern BREAKS = Pattern.compile("\\s+");

    private PlainText() {
    }

    /** On one line, and empty for none. */
    public static @NotNull String of(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        // Nearly all texts have none of that, and looking for tags takes time
        String plain = MARKS.matcher(text).find() ? MiniMessage.miniMessage().stripTags(COLOURS.matcher(text).replaceAll("")) : text;
        return BREAKS.matcher(plain).replaceAll(" ").strip();
    }
}
