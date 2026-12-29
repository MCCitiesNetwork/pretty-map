package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * Moves what version 0.1.4 and older left in plugins/PrettyMap to where {@link PluginFolder} has it. Each step can be the last one
 * before a crash: the next start goes on from there. The settings come first, as a map without them would be drawn and cut to
 * whatever a new one begins with.
 */
public final class OldFolder {

    private static final String SETTINGS = "settings.yml";
    private static final String CONFIG = "config.yml";
    private static final String UNFINISHED = "settings.new";
    private static final String AWAY = "old";
    /** What the owner may have beside the settings. It stays as it is. */
    private static final List<String> KEPT = List.of("markers.yml", "by-command.properties", "app-icon.png", "preview.png", "icons");
    /** Until version 0.1 there was one world, and these stood on their own. */
    private static final List<String> SINGLE_WORLD = List.of("world", "middle-x", "middle-z", "radius");

    private final PluginFolder folder;
    private final Path root;
    private final Logger logger;

    private OldFolder(@NotNull PluginFolder folder, @NotNull Logger logger) {
        this.folder = folder;
        this.root = folder.root();
        this.logger = logger;
    }

    /** Does nothing when nothing old is there. When the old settings cannot be read it fails, and leaves all as it is. */
    public static void move(@NotNull PluginFolder folder, @NotNull Logger logger) throws IOException {
        new OldFolder(folder, logger).move();
    }

    private void move() throws IOException {
        if (Files.notExists(this.folder.settings())) {
            if (Stream.concat(Stream.of(SETTINGS), KEPT.stream()).noneMatch(name -> Files.exists(this.root.resolve(name)))) {
                return;
            }
            Path unfinished = this.root.resolve(UNFINISHED);
            delete(unfinished);
            writeSettings(unfinished);
            Files.move(unfinished, this.folder.settings(), StandardCopyOption.ATOMIC_MOVE);
            this.logger.info("Your settings are now in " + this.folder.settings() + ", in a file for each subject. The files from before are in "
                    + this.folder.settings().resolve(AWAY) + ". Whatever the plugin makes itself is in " + this.folder.generated() + ".");
        }
        moveGenerated();
        putAway();
    }

    private void writeSettings(@NotNull Path to) throws IOException {
        Files.createDirectories(to.resolve(PluginFolder.MODULES));
        Path before = this.root.resolve(SETTINGS);
        if (Files.exists(before)) {
            ConfigurationNode values = SettingsFile.load(before);
            takeSingleWorld(values);
            for (String name : SettingsLoader.FILES) {
                Files.writeString(to.resolve(name + ".yml"), SettingsFile.of(this.folder, name, this.logger).filled(values));
            }
        }
        for (String name : KEPT) {
            if (Files.exists(this.root.resolve(name))) {
                copy(this.root.resolve(name), to.resolve(name));
            }
        }
        for (Path module : modules()) {
            if (Files.exists(module.resolve(CONFIG))) {
                Files.copy(module.resolve(CONFIG), to.resolve(PluginFolder.MODULES).resolve(module.getFileName() + ".yml"));
            }
        }
    }

    /** Turns the settings of a file from before there was a list of worlds into such a list. */
    private static void takeSingleWorld(@NotNull ConfigurationNode values) throws IOException {
        if (values.node(SettingsLoader.WORLDS).virtual() && !values.node("world").virtual()) {
            ConfigurationNode only = values.node(SettingsLoader.WORLDS).appendListNode();
            for (String key : SINGLE_WORLD) {
                only.node(key).from(values.node(key));
            }
        }
    }

    /** What modules had for themselves. */
    private @NotNull List<Path> modules() throws IOException {
        if (Files.notExists(this.folder.modules())) {
            return List.of();
        }
        try (Stream<Path> all = Files.list(this.folder.modules())) {
            return all.filter(Files::isDirectory).toList();
        }
    }

    private void moveGenerated() throws IOException {
        moveTo(this.root.resolve(PluginFolder.MAP), this.folder.generated().resolve(PluginFolder.MAP));
        moveTo(this.root.resolve(PluginFolder.CACHE), this.folder.cache());
        delete(this.root.resolve(PluginFolder.DEFAULTS));
        for (Path module : modules()) {
            Path target = this.folder.generatedBy(module.getFileName().toString());
            try (Stream<Path> files = Files.list(module)) {
                for (Path file : files.filter(file -> !file.endsWith(CONFIG) && !file.getFileName().toString().endsWith(".jar")).toList()) {
                    if (file.endsWith(PluginFolder.DEFAULTS)) {
                        delete(file);
                    } else {
                        moveTo(file, target.resolve(file.getFileName()));
                    }
                }
            }
        }
    }

    /** Never copies: a map can be large. What cannot be moved, as it is a disk of its own, stays. */
    private void moveTo(@NotNull Path from, @NotNull Path to) {
        if (Files.notExists(from) || Files.exists(to)) {
            return;
        }
        try {
            Files.createDirectories(to.getParent());
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            this.logger.warning("Could not move " + from + " to " + to + ", so it stays there. (" + ex + ")");
        }
    }

    /** Nothing reads the old files any more. They stay for whoever wants to look something up, or to go back. */
    private void putAway() throws IOException {
        Path away = this.folder.settings().resolve(AWAY);
        for (String name : Stream.concat(Stream.of(SETTINGS), KEPT.stream()).toList()) {
            putAway(this.root.resolve(name), away.resolve(name));
        }
        for (Path module : modules()) {
            putAway(module.resolve(CONFIG), away.resolve(PluginFolder.MODULES).resolve(module.getFileName() + ".yml"));
            try (Stream<Path> files = Files.list(module)) {
                if (files.findAny().isPresent()) {
                    continue;
                }
            }
            Files.delete(module);
        }
    }

    private void putAway(@NotNull Path from, @NotNull Path to) {
        if (Files.exists(from) && Files.exists(to)) {
            this.logger.warning("Nothing reads " + from + " any more. Your settings are in " + this.folder.settings() + ".");
        } else {
            moveTo(from, to);
        }
    }

    private static void copy(@NotNull Path from, @NotNull Path to) throws IOException {
        try (Stream<Path> all = Files.walk(from)) {
            for (Path one : all.toList()) {
                Files.copy(one, to.resolve(from.relativize(one).toString()));
            }
        }
    }

    private static void delete(@NotNull Path folder) throws IOException {
        if (Files.notExists(folder)) {
            return;
        }
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path one : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(one);
            }
        }
    }
}
