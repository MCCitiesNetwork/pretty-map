package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.serialize.SerializationException;

/** Reads the files in the folder settings. */
public final class SettingsLoader {

    static final String WORLDS = "worlds";
    static final String PAGE = "page";
    static final String WEB = "web";
    static final String SERVER = "server";
    static final String MESSAGES = "messages";
    /** These could all stand in one file, as each has settings of other names. */
    static final List<String> FILES = List.of(WORLDS, PAGE, WEB, SERVER, MESSAGES);

    /** The owner's own CSS lies beside them. */
    private static final String STYLE = "style.css";
    private static final int LARGEST_STYLE = 1024 * 1024;

    private final PluginFolder folder;
    private final Logger logger;
    /** What stood in the files that the map follows, by their names. */
    private volatile Map<String, String> followed = Map.of();

    public SettingsLoader(@NotNull PluginFolder folder, @NotNull Logger logger) {
        this.folder = folder;
        this.logger = logger;
    }

    private @NotNull SettingsFile file(@NotNull String name) {
        return SettingsFile.of(this.folder, name, this.logger);
    }

    /** Begins with this world when there is no file yet, so that a new map shows something without any change to it. Returns whether that was so. */
    public boolean writeFirst(@NotNull String world, int middleX, int middleZ, int radius) throws IOException {
        ConfigurationNode values = BasicConfigurationNode.root();
        ConfigurationNode first = values.node(WORLDS).appendListNode();
        first.node("world").set(world);
        first.node("title").set("Overworld");
        first.node("middle-x").set(middleX);
        first.node("middle-z").set(middleZ);
        first.node("radius").set(radius);
        return file(WORLDS).writeFirst(values);
    }

    /** Reads all files. When there is a mistake in any of them it fails, and says in which one. */
    public @NotNull PrettyMapSettings load() throws IOException {
        ConfigurationNode written = file(WORLDS).read().node(WORLDS);
        // Never the world that the file came with instead: whoever has a map of another one would lose it
        if (written.virtual()) {
            throw new IOException("There is no list of worlds in " + this.folder.settings(WORLDS));
        }
        List<WorldSettings> worlds;
        try {
            for (ConfigurationNode world : written.childrenList()) {
                countInBlocks(world);
            }
            worlds = written.getList(WorldSettings.class, List.of());
        } catch (SerializationException ex) {
            throw mistake(WORLDS, ex);
        }
        return new PrettyMapSettings(worlds, read(PAGE, PageSettings.class), read(WEB, WebSettings.class),
                read(SERVER, ServerSettings.class), Messages.of(file(MESSAGES).read(), file(MESSAGES).bundledNode()), readStyle());
    }

    /** The map knows only whole blocks. A place such as 0.5 is the middle of one, and the border of a world can lie there. */
    private static void countInBlocks(@NotNull ConfigurationNode world) throws SerializationException {
        for (ConfigurationNode place : List.of(world.node("middle-x"), world.node("middle-z"), world.node("start", "x"), world.node("start", "z"))) {
            if (place.raw() instanceof Double number) {
                place.set((int) Math.floor(number));
            }
        }
        for (ConfigurationNode reach : List.of(world.node("radius"), world.node("radius-z"))) {
            if (reach.raw() instanceof Double number) {
                reach.set((int) Math.ceil(number));
            }
        }
    }

    /** The same for a start or a reload, after which the map follows all of it. {@link #changedFiles} compares with these files. */
    public @NotNull PrettyMapSettings loadToFollow() throws IOException {
        // Before they are read: what somebody saves meanwhile is news rather than lost
        Map<String, String> found = contents();
        PrettyMapSettings settings = load();
        // Reading writes those that are missing
        contents().forEach(found::putIfAbsent);
        this.followed = found;
        return settings;
    }

    /** The names of the files that are no longer as they were when the map began to follow them, such as web.yml. */
    public @NotNull List<String> changedFiles() {
        Map<String, String> before = this.followed;
        Map<String, String> now = contents();
        return Stream.concat(before.keySet().stream(), now.keySet().stream()).distinct().sorted()
                .filter(name -> !Objects.equals(before.get(name), now.get(name))).toList();
    }

    /** What stands in each file that is there, by its name. */
    private @NotNull Map<String, String> contents() {
        Map<String, String> contents = new HashMap<>();
        for (Path file : Stream.concat(FILES.stream().map(this.folder::settings), Stream.of(this.folder.settings().resolve(STYLE))).toList()) {
            try {
                // Of any bytes, as some editors save other letters than the map can read
                contents.put(file.getFileName().toString(), Files.readString(file, StandardCharsets.ISO_8859_1));
            } catch (NoSuchFileException ex) {
                // Then it has nothing to say
            } catch (IOException ex) {
                // The map does not read this one either, and a reload says why
                contents.put(file.getFileName().toString(), String.valueOf(ex));
            }
        }
        return contents;
    }

    private @NotNull String readStyle() throws IOException {
        Path file = this.folder.settings().resolve(STYLE);
        if (Files.notExists(file)) {
            return "";
        }
        if (Files.size(file) > LARGEST_STYLE) {
            throw new IOException(file + " is larger than " + LARGEST_STYLE / 1024 + " KB");
        }
        return harmless(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }

    /** Nothing in there may end the style and go on as HTML, or hold up the page with files from elsewhere. */
    static @NotNull String harmless(@NotNull String style) {
        return style.replaceAll("(?i)</(?=style)", "<\\\\/").replaceAll("(?i)@import[^;]*;?", "").strip();
    }

    private <T> @NotNull T read(@NotNull String name, @NotNull Class<T> type) throws IOException {
        ConfigurationNode written = file(name).read();
        // A list that is missing would arrive as an empty one, which says something else
        for (ConfigurationNode setting : file(name).bundledNode().childrenMap().values()) {
            if (written.node(setting.key()).virtual()) {
                written.node(setting.key()).from(setting);
            }
        }
        T settings;
        try {
            settings = written.get(type);
        } catch (SerializationException ex) {
            throw mistake(name, ex);
        }
        if (settings == null) {
            throw new IOException(this.folder.settings(name) + " is empty");
        }
        return settings;
    }

    private @NotNull IOException mistake(@NotNull String name, @NotNull SerializationException why) {
        return new IOException("There is a mistake in " + this.folder.settings(name) + ": " + why.getMessage(), why);
    }
}
