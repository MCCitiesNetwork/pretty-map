package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Takes the colours of the game out of a text that players wrote, or finds them. For modules. */
public final class PlainText {

    private static final Pattern COLOURS = Pattern.compile("[&§](?:#[0-9a-fA-F]{6}|[0-9a-fk-orxA-FK-ORX])");
    private static final Pattern MARKS = Pattern.compile("[&§<]");
    /** A code for a colour in each way that plugins write them, the longest first. */
    private static final Pattern CODES = Pattern.compile("[&§]x((?:[&§][0-9a-fA-F]){6})|[&§](#[0-9a-fA-F]{6})|[&§]([0-9a-fk-orA-FK-OR])");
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

    /** The colour of the first letter that has one, such as 0x00AAAA. Null when none has. */
    public static @Nullable Integer colourOf(@Nullable String text) {
        if (text == null || !MARKS.matcher(text).find()) {
            return null;
        }
        String tags = CODES.matcher(text).replaceAll(code -> code.group(1) != null ? "<#" + code.group(1).replaceAll("[&§]", "") + ">"
                : code.group(2) != null ? "<" + code.group(2) + ">" : tagOf(Character.toLowerCase(code.group(3).charAt(0))));
        // One that is left alone means nothing, and MiniMessage refuses it
        TextColor colour = colourOf(MiniMessage.miniMessage().deserialize(tags.replace('§', '&')), null);
        return colour == null ? null : colour.value();
    }

    private static @NotNull String tagOf(char code) {
        LegacyFormat format = LegacyComponentSerializer.parseChar(code);
        if (format == null || format.color() == null) {
            return code == 'r' ? "<reset>" : "";
        }
        return "<" + format.color().asHexString() + ">";
    }

    private static @Nullable TextColor colourOf(@NotNull Component part, @Nullable TextColor around) {
        TextColor own = part.color() == null ? around : part.color();
        if (own != null && part instanceof TextComponent words && !words.content().isBlank()) {
            return own;
        }
        for (Component child : part.children()) {
            TextColor found = colourOf(child, own);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
