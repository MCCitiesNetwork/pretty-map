package com.minecraftcitiesnetwork.prettymap.realty;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Lists the worlds on the main thread, as Bukkit asks for, and hands them to another thread that may take its time. Runs
 * on the main thread, and never throws anything that would end a repeating task.
 *
 * @param <W> a world
 */
record Round<W>(@NotNull Supplier<List<W>> worlds, @NotNull Executor worker, @NotNull Consumer<List<W>> work,
                @NotNull Logger logger) implements Runnable {

    @Override
    public void run() {
        List<W> now = List.copyOf(this.worlds.get());
        this.worker.execute(() -> {
            try {
                this.work.accept(now);
            } catch (RuntimeException ex) {
                this.logger.log(Level.WARNING, "Could not read the plots from Realty. The old ones stay on the map.", ex);
            }
        });
    }
}
