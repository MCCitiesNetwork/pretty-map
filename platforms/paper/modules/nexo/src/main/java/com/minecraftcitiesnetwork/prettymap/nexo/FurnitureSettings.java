package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.settings.SettingReader;
import com.minecraftcitiesnetwork.prettymap.settings.ShownFilter;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** What stands in the module's config.yml. */
record FurnitureSettings(boolean isShown, @NotNull ShownFilter filter) {

    /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
    static @NotNull FurnitureSettings read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems) {
        return new FurnitureSettings(file.node("furniture").getBoolean(true),
                ShownFilter.of(List.of(), new SettingReader(problems).list(file.node("hide"), List.of())));
    }

    /** Whether anything of a world can be shown. @param world all its names */
    boolean showsIn(@NotNull List<String> world) {
        return this.isShown && this.filter.mayShow(world);
    }

    /** @param kind its name in Nexo */
    boolean showsKind(@NotNull String kind) {
        return this.filter.showsAll() || this.filter.shows(List.of(), List.of(), List.of(kind));
    }
}
