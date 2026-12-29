package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;
import org.spongepowered.configurate.yaml.internal.snakeyaml.error.MarkedYAMLException;

/** Reads files that people write by hand, and says where in them a mistake is. */
public final class YamlFile {

    private YamlFile() {
    }

    /** What is in this file. A mistake names the file and the line. */
    public static @NotNull ConfigurationNode read(@NotNull Path file) throws IOException {
        try {
            return read(() -> Files.newBufferedReader(file));
        } catch (IOException ex) {
            throw new IOException("There is a mistake in " + file + ": " + explain(ex), ex);
        }
    }

    static @NotNull ConfigurationNode read(@NotNull Callable<BufferedReader> source) throws IOException {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK).source(source).build().load();
    }

    /** Configurate only says "Unknown error", and what it hides knows the place. */
    private static @NotNull String explain(@NotNull IOException problem) {
        for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
            if (cause instanceof MarkedYAMLException marked && marked.getProblemMark() != null) {
                // The reader often notices only on the next line that something was not closed
                return "line " + (marked.getProblemMark().getLine() + 1) + " or just above it, " + marked.getProblem();
            }
        }
        return String.valueOf(problem.getMessage());
    }
}
