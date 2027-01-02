package com.minecraftcitiesnetwork.prettymap.playerwarps;

import java.util.regex.Pattern;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jetbrains.annotations.NotNull;

/** Takes the colours of the game out of a text. */
final class PlainText {

    private static final Pattern COLOURS = Pattern.compile("[&§](?:#[0-9a-fA-F]{6}|[0-9a-fk-orxA-FK-ORX])");

    private PlainText() {
    }

    static @NotNull String of(@NotNull String text) {
        // The other way round, a tag right after a colour would stay
        return MiniMessage.miniMessage().stripTags(COLOURS.matcher(text).replaceAll("")).strip();
    }
}
