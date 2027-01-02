package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

/** What players read in the game, with the colours that the owner of the server gave it. */
public final class GameTexts {

    private GameTexts() {
    }

    /** @param name as in {@code messages.yml}, such as {@code not-here} */
    public static @NotNull Component of(@NotNull Messages messages, @NotNull String name, @NotNull TagResolver... words) {
        return MiniMessage.miniMessage().deserialize(messages.of("game." + name), words);
    }
}
