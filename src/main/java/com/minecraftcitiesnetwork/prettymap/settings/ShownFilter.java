package com.minecraftcitiesnetwork.prettymap.settings;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * What the owner of the server wants on the map: the lists {@code only} and {@code hide} of a module. An entry is
 * {@code world:<name>}, an owner, {@code <world>/<owner>}, or whatever else the module says about its things, such as
 * {@code warp:shop}. Everything in the sets is in small letters.
 */
public record ShownFilter(@NotNull Set<String> only, @NotNull Set<String> hide) {

    private static final String WORLD = "world:";

    public static @NotNull ShownFilter of(@NotNull Collection<String> only, @NotNull Collection<String> hide) {
        return new ShownFilter(small(only.stream()), small(hide.stream()));
    }

    /** @param file the settings of the module. It may lack both lists */
    public static @NotNull ShownFilter read(@NotNull ConfigurationNode file, @NotNull SettingReader reader) {
        return of(reader.list(file.node("only"), List.of()), reader.list(file.node("hide"), List.of()));
    }

    private static @NotNull Set<String> small(@NotNull Stream<String> texts) {
        return texts.map(text -> text.strip().toLowerCase(Locale.ROOT)).filter(text -> !text.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Whether all is shown, so that nobody has to find out what there is to say about a thing. */
    public boolean showsAll() {
        return this.only.isEmpty() && this.hide.isEmpty();
    }

    /**
     * Whether anything of a world can be shown. Without that, nobody has to ask another plugin for what is in it.
     *
     * @param world all names of the world
     */
    public boolean mayShow(@NotNull Collection<String> world) {
        Set<String> names = small(world.stream().map(name -> WORLD + name));
        return names.stream().noneMatch(this.hide::contains) && (this.only.isEmpty()
                || this.only.stream().anyMatch(entry -> !entry.startsWith(WORLD) || names.contains(entry)));
    }

    /**
     * @param world  all names of the world it is in
     * @param owners all names of whom it belongs to
     * @param about  all other entries that would mean it
     */
    public boolean shows(@NotNull Collection<String> world, @NotNull Collection<String> owners, @NotNull Collection<String> about) {
        if (showsAll()) {
            return true;
        }
        Set<String> all = small(Stream.of(owners.stream(), about.stream(), world.stream().map(name -> WORLD + name),
                        world.stream().flatMap(name -> owners.stream().filter(owner -> !owner.isBlank()).map(owner -> name + "/" + owner)))
                .flatMap(entries -> entries));
        return (this.only.isEmpty() || all.stream().anyMatch(this.only::contains)) && all.stream().noneMatch(this.hide::contains);
    }
}
