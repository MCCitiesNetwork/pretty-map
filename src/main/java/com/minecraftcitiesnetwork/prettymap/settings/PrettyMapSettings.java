package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * All that the owner of the server has set, one part for each file. {@link SettingsLoader} reads them.
 *
 * @param messages what visitors and players read
 * @param style the owner's own CSS for the page, or an empty text
 */
public record PrettyMapSettings(@NotNull List<WorldSettings> worlds, @NotNull PageSettings page, @NotNull WebSettings web,
                                @NotNull ServerSettings server, @NotNull Messages messages, @NotNull String style) {

    public PrettyMapSettings {
        worlds = List.copyOf(worlds);
    }

    /** The same with what the owner chose by command. What stands in the files counts more. */
    public @NotNull PrettyMapSettings with(@NotNull Choices choices) {
        return new PrettyMapSettings(this.worlds, this.page, this.web.link().isEmpty() ? this.web.withLink(choices.link()) : this.web,
                choices.isDownloadAccepted() ? this.server.accepted() : this.server, this.messages, this.style);
    }
}
