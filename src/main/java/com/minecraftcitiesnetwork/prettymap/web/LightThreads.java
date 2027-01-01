package com.minecraftcitiesnetwork.prettymap.web;

import java.util.concurrent.Executor;
import java.util.concurrent.Semaphore;
import org.jetbrains.annotations.NotNull;

/**
 * Gives each task a light thread of its own, but only to so many at once. Beyond that whoever brings a task does it first. That is the thread which reads
 * what visitors ask, so it reads no more meanwhile. Otherwise some thousand connections with a hundred requests each fill the memory with
 * threads that wait for the processor.
 */
final class LightThreads implements Executor {

    private final Executor threads;
    private final Semaphore free;

    LightThreads(@NotNull Executor threads, int most) {
        this.threads = threads;
        this.free = new Semaphore(most);
    }

    @Override
    public void execute(@NotNull Runnable task) {
        if (!this.free.tryAcquire()) {
            task.run();
            return;
        }
        try {
            this.threads.execute(() -> {
                try {
                    task.run();
                } finally {
                    this.free.release();
                }
            });
        } catch (RuntimeException | Error ex) {
            this.free.release();
            throw ex;
        }
    }
}
