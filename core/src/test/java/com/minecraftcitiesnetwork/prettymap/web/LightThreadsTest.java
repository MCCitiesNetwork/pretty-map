package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class LightThreadsTest {

    private final BlockingQueue<Thread> began = new LinkedBlockingQueue<>();

    @Test
    void whoeverBringsTooManyDoesThemFirst() throws InterruptedException {
        LightThreads threads = new LightThreads(task -> Thread.ofVirtual().start(task), 2);
        for (int round = 0; round < 3; round++) {
            CountDownLatch end = new CountDownLatch(1);
            for (int i = 0; i < 2; i++) {
                threads.execute(() -> {
                    this.began.add(Thread.currentThread());
                    try {
                        end.await();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            List<Thread> both = List.of(this.began.take(), this.began.take());
            Assertions.assertFalse(both.contains(Thread.currentThread()));
            threads.execute(() -> this.began.add(Thread.currentThread()));
            Assertions.assertSame(Thread.currentThread(), this.began.remove());
            end.countDown();
            for (Thread thread : both) {
                thread.join();
            }
        }
    }

    /** Also when memory is short. */
    @Test
    void whatCannotBeginCountsNoMore() {
        LightThreads threads = new LightThreads(task -> {
            throw new OutOfMemoryError("made up");
        }, 1);
        for (int i = 0; i < 2; i++) {
            Assertions.assertThrows(OutOfMemoryError.class, () -> threads.execute(() -> Assertions.fail("nobody starts it")));
        }
    }

    @Test
    void whatBreaksOffCountsNoMore() {
        List<Runnable> begun = new ArrayList<>();
        LightThreads threads = new LightThreads(begun::add, 1);
        for (int i = 0; i < 2; i++) {
            threads.execute(() -> {
                throw new NoClassDefFoundError("made up");
            });
            Assertions.assertThrows(NoClassDefFoundError.class, begun.removeFirst()::run, "not on the thread that brings it");
        }
    }

    @Test
    void whatFailsCountsNoMore() {
        LightThreads threads = new LightThreads(task -> {
            throw new IllegalStateException("closed");
        }, 1);
        for (int i = 0; i < 2; i++) {
            Assertions.assertThrows(IllegalStateException.class, () -> threads.execute(() -> Assertions.fail("nobody starts it")));
        }
    }
}
