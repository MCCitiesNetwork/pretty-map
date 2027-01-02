package com.minecraftcitiesnetwork.prettymap.settings;

import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;

/**
 * What lies where in plugins/PrettyMap. What belongs to the owner is in {@code settings}, and whatever can be made again in
 * {@code generated}, so that nobody loses a setting by deleting that. {@code modules} has only jars.
 */
public record PluginFolder(@NotNull Path root) {

    static final String SETTINGS = "settings";
    static final String MODULES = "modules";
    static final String GENERATED = "generated";
    static final String MAP = "map";
    static final String CACHE = "cache";
    private static final String PACKS = "packs";
    static final String DEFAULTS = "defaults";
    private static final String ENDING = ".yml";

    public @NotNull Path settings() {
        return this.root.resolve(SETTINGS);
    }

    /** Where the jars of modules lie. */
    public @NotNull Path modules() {
        return this.root.resolve(MODULES);
    }

    public @NotNull Path generated() {
        return this.root.resolve(GENERATED);
    }

    /** What a module can make again. As deep as the folder that it had before, as older ones look for other plugins from there. */
    public @NotNull Path generatedBy(@NotNull String module) {
        return generated().resolve(module);
    }

    /** The map itself. Where it could not be moved, such as a disk of its own, it stays. */
    public @NotNull Path map() {
        Path map = generated().resolve(MAP);
        Path before = this.root.resolve(MAP);
        return Files.notExists(map) && Files.isDirectory(before) ? before : map;
    }

    /**
     * Where the owner wants the map instead, or its usual place.
     *
     * @param wanted from the server's folder, or an empty text
     */
    public @NotNull Path map(@NotNull String wanted) {
        return wanted.isEmpty() ? map() : Path.of(wanted);
    }

    /** Copies of the owner's resource packs, which the map reads. */
    public @NotNull Path packs() {
        return generated().resolve(PACKS);
    }

    /** What was downloaded. */
    public @NotNull Path cache() {
        return generated().resolve(CACHE);
    }

    /** @param name without its ending, and for that of a module {@code modules/<module>} */
    @NotNull Path settings(@NotNull String name) {
        return settings().resolve(name + ENDING);
    }

    /** The file as it came with this version. */
    @NotNull Path defaults(@NotNull String name) {
        return generated().resolve(DEFAULTS).resolve(name + ENDING);
    }

    static @NotNull String ofModule(@NotNull String module) {
        return MODULES + "/" + module;
    }
}
