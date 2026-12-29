package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** What stands in server.yml: how the map is drawn, and what the game knows of it. */
@ConfigSerializable
public record ServerSettings(
        @Setting("accept-mojang-download") boolean acceptMojangDownload,
        @Setting("core-percent") int corePercent,
        @Setting("resource-packs") @Required @NotNull List<String> resourcePacks,
        @Setting("aliases") @Nullable List<String> aliases
) {

    private static final int DEFAULT_PERCENT = 50;
    /** With more than this the one thread that reads and writes for all builders would hold them up. */
    private static final int MOST_PERCENT = 800;
    private static final List<String> DEFAULT_ALIASES = List.of("map");

    public ServerSettings {
        // A number that is missing arrives as 0
        corePercent = corePercent <= 0 ? DEFAULT_PERCENT : Math.min(MOST_PERCENT, corePercent);
        resourcePacks = List.copyOf(resourcePacks);
        aliases = (aliases == null ? DEFAULT_ALIASES : aliases).stream().map(ServerSettings::commandName)
                .filter(name -> !name.isEmpty()).distinct().toList();
    }

    /** What people type after the slash, which some will write as well. A command cannot have spaces. */
    private static @NotNull String commandName(@NotNull String written) {
        return written.replaceAll("^/+|\\s", "").toLowerCase(Locale.ROOT);
    }

    /** The same after the owner has agreed to the download. */
    @NotNull ServerSettings accepted() {
        return new ServerSettings(true, this.corePercent, this.resourcePacks, this.aliases);
    }
}
