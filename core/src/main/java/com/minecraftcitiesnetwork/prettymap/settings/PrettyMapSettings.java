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

    /** A longer style is a file of its own, as browsers keep that. It would come several times with each page otherwise. */
    private static final int LONGEST_STYLE = 20 * 1024;

    public PrettyMapSettings {
        worlds = List.copyOf(worlds);
    }

    /** The style that comes with the page itself, and changes on open pages without loading them anew. */
    public @NotNull String shortStyle() {
        return this.style.length() > LONGEST_STYLE ? "" : this.style;
    }

    /** The style if it is too long for that, or an empty text. */
    public @NotNull String longStyle() {
        return this.style.length() > LONGEST_STYLE ? this.style : "";
    }

    /** The same with what the owner chose by command. What stands in the files counts more. */
    public @NotNull PrettyMapSettings with(@NotNull Choices choices) {
        return new PrettyMapSettings(this.worlds, this.page, this.web.link().isEmpty() ? this.web.withLink(choices.link()) : this.web,
                choices.isDownloadAccepted() ? this.server.accepted() : this.server, this.messages, this.style);
    }
}
