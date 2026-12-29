package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * A file that belongs to the owner of the server. Written once when there is none, and never touched again.
 *
 * @param live      where the owner's file lies
 * @param reference where the one that came with this version is written to, for the owner to compare
 * @param bundled   opens the file that came with the plugin or module
 */
public record SettingsFile(@NotNull Path live, @NotNull Path reference,
                           @NotNull Supplier<@Nullable InputStream> bundled, @NotNull Logger logger) {

    /** A setting that stands on its own, not in another one. */
    private static final Pattern KEY = Pattern.compile("([a-z][a-z-]*):");

    /** One of the plugin's own files, by its name without the ending. */
    static @NotNull SettingsFile of(@NotNull PluginFolder folder, @NotNull String name, @NotNull Logger logger) {
        return new SettingsFile(folder.settings(name), folder.defaults(name),
                () -> SettingsFile.class.getResourceAsStream("/settings/" + name + ".yml"), logger);
    }

    /** The file of a module, for its config.yml. */
    public static @NotNull SettingsFile ofModule(@NotNull PluginFolder folder, @NotNull String module, @NotNull Class<?> entry,
                                                 @NotNull Logger logger) {
        String name = PluginFolder.ofModule(module);
        return new SettingsFile(folder.settings(name), folder.defaults(name), () -> entry.getResourceAsStream("/config.yml"), logger);
    }

    /** Only for modules of version 0.1.4 and older, which looked for their file in their own folder. */
    public SettingsFile(@NotNull Path folder, @NotNull String name, @NotNull Supplier<@Nullable InputStream> bundled,
                        @NotNull Logger logger) {
        this(new PluginFolder(folder.toAbsolutePath().getParent().getParent()).settings(PluginFolder.ofModule(folder.getFileName().toString())),
                new PluginFolder(folder.toAbsolutePath().getParent().getParent()).defaults(PluginFolder.ofModule(folder.getFileName().toString())),
                bundled, logger);
    }

    private @NotNull String name() {
        return this.live.getFileName().toString();
    }

    byte @NotNull [] readBundled() throws IOException {
        try (InputStream in = this.bundled.get()) {
            if (in == null) {
                throw new IOException("There is no " + name() + " in the jar");
            }
            return in.readAllBytes();
        }
    }

    /** Fails with the name of the file when it cannot be read. */
    public @NotNull ConfigurationNode read() throws IOException {
        byte[] bytes = readBundled();
        write(this.reference, bytes);
        if (Files.notExists(this.live)) {
            write(this.live, bytes);
        }
        ConfigurationNode bundled = bundledNode();
        // A file that is there but cannot be read is an error: its owner may have forbidden something in it
        ConfigurationNode settings = Files.notExists(this.live) ? bundled.copy() : readLive();
        List<String> missing = ConfigKeyGaps.missingKeys(bundled, settings);
        if (!missing.isEmpty()) {
            this.logger.warning(this.live + " is missing settings added in this version: " + missing + ". See "
                    + this.reference + ".");
        }
        return settings;
    }

    @NotNull ConfigurationNode bundledNode() throws IOException {
        String text = new String(readBundled(), StandardCharsets.UTF_8);
        return load(() -> new BufferedReader(new StringReader(text)));
    }

    private @NotNull ConfigurationNode readLive() throws IOException {
        try {
            return load(() -> Files.newBufferedReader(this.live));
        } catch (IOException ex) {
            throw new IOException("There is a mistake in " + this.live + ": " + ex.getMessage(), ex);
        }
    }

    /** Writes the first file, with these values instead of those that it came with. Does nothing when there is one. */
    void writeFirst(@NotNull ConfigurationNode values) throws IOException {
        if (Files.notExists(this.live)) {
            write(this.live, filled(values).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The text of the file that came with this version, with its comments, but these values wherever they have one of the same name. */
    @NotNull String filled(@NotNull ConfigurationNode values) throws IOException {
        StringBuilder filled = new StringBuilder();
        boolean isReplaced = false;
        for (String line : new String(readBundled(), StandardCharsets.UTF_8).lines().toList()) {
            boolean isInside = line.startsWith(" ") || line.startsWith("-");
            Matcher key = KEY.matcher(line);
            if (key.lookingAt()) {
                ConfigurationNode value = values.node(key.group(1));
                // A name with nothing behind it says nothing
                isReplaced = value.raw() != null;
                if (isReplaced) {
                    ConfigurationNode only = BasicConfigurationNode.root();
                    only.node(key.group(1)).from(value);
                    filled.append(YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).indent(2).buildAndSaveString(only));
                }
            }
            if (!isReplaced || !isInside && !key.lookingAt()) {
                filled.append(line).append('\n');
            }
        }
        return filled.toString();
    }

    static @NotNull ConfigurationNode load(@NotNull Path file) throws IOException {
        return load(() -> Files.newBufferedReader(file));
    }

    /** Goes on without the file when the server may not write it: what came with this version is good enough to start with. */
    private void write(@NotNull Path file, byte @NotNull [] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, bytes);
        } catch (IOException ex) {
            this.logger.warning("The server may not write " + file + ". Make its folder belong to the user that the server "
                    + "runs as. (" + ex + ")");
        }
    }

    private static @NotNull ConfigurationNode load(@NotNull Callable<BufferedReader> source) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).source(source).build().load();
    }
}
