package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * The settings of a module that count now. They stay until its file has been read again without a mistake.
 *
 * @param <S> what the module makes of the file, equal when the same stands in it
 */
public final class ModuleSettings<S> {

    /** Makes settings of a file. */
    @FunctionalInterface
    public interface Reading<S> {

        /** @param problems hears of each setting that makes no sense. The usual value then takes its place */
        @NotNull S read(@NotNull ConfigurationNode file, @NotNull Consumer<String> problems);
    }

    private final SettingsFile file;
    private final Reading<S> reading;
    private volatile S now;

    /** Reads the file at once, and fails when there is a mistake in it. */
    public ModuleSettings(@NotNull SettingsFile file, @NotNull Reading<S> reading) {
        this.file = file;
        this.reading = reading;
        this.now = read();
    }

    /** From any thread. */
    public @NotNull S now() {
        return this.now;
    }

    private @NotNull S read() {
        try {
            ConfigurationNode written = this.file.read();
            if (!written.isMap() && !written.empty()) {
                throw new IOException("There is a mistake in " + this.file.live() + ": it has no settings with names");
            }
            return this.reading.read(written, problem -> this.file.logger()
                    .warning("In settings/modules/" + this.file.live().getFileName() + ", " + problem + "."));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the settings of a module", ex);
        }
    }

    /**
     * Reads the file again. When that fails nothing changes, and what this returns fails as well.
     *
     * @param elsewhere may wait for the file
     * @param main      runs {@code use}, and only when something else stands in the file
     */
    public @NotNull CompletableFuture<Void> readAgain(@NotNull Executor elsewhere, @NotNull Executor main, @NotNull Consumer<S> use) {
        return CompletableFuture.supplyAsync(this::read, elsewhere).thenAcceptAsync(next -> {
            if (!next.equals(this.now)) {
                use.accept(next);
                this.now = next;
            }
        }, main);
    }

    /** What to tell somebody whose settings of a module could not be read. It names the file. */
    public static @NotNull String explain(@NotNull String module, @NotNull Throwable problem) {
        for (Throwable cause = problem; cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException && cause.getMessage() != null) {
                return cause.getMessage() + "\nSo the module " + module + " keeps its old settings.";
            }
        }
        return "Could not use settings/modules/" + module + ".yml, so the module " + module
                + " keeps its old settings. The server's log says why.";
    }
}
