package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonArray;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class LiveFeedTest {

    private final LiveFeed feed = new LiveFeed();

    /** Every message that a page has got, each as "kind data". */
    private static @NotNull List<String> heard(@NotNull BlockingQueue<News> page) {
        List<News> heard = new ArrayList<>();
        page.drainTo(heard);
        return heard.stream().flatMap(news -> news.messages().stream()).map(text -> text.replace("event: ", "").replace("\ndata: ", " ").strip()).toList();
    }

    @Test
    void modulesDoNotWaitWhileAChangeIsWritten() throws InterruptedException {
        BlockingQueue<News> page = this.feed.open();
        CountDownLatch writing = new CountDownLatch(1);
        CountDownLatch written = new CountDownLatch(1);
        Thread map = Thread.ofPlatform().start(() -> this.feed.sendChange(() -> {
            writing.countDown();
            try {
                written.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return "new";
        }, 7));
        writing.await();
        // Stands for the main thread
        Thread players = Thread.ofPlatform().start(() -> this.feed.send("a", "1", () -> "2"));
        boolean isThrough = players.join(Duration.ofSeconds(3));
        written.countDown();
        map.join();
        players.join(TimeUnit.SECONDS.toMillis(5));
        Assertions.assertTrue(isThrough, "waited for the change");
        Assertions.assertEquals(List.of("version 0", "part [\"a\",1]", "change new"), heard(page));
    }

    /** All pages hear the same in the same order, as what is packed for one builds on what came before. So nobody may send beside others. */
    @Test
    void allWhoSendWaitForEachOther() throws InterruptedException {
        this.feed.open();
        for (Runnable sender : List.<Runnable>of(() -> this.feed.send("a", "1", () -> "2"), () -> this.feed.sendPage("1"),
                () -> this.feed.sendMarkers("1", "2"), () -> this.feed.sendChange(() -> "1", 1))) {
            Thread other;
            synchronized (this.feed) {
                other = Thread.ofPlatform().start(sender);
                while (other.isAlive() && other.getState() != Thread.State.BLOCKED) {
                    Thread.onSpinWait();
                }
                Assertions.assertTrue(other.isAlive());
            }
            other.join();
        }
    }

    @Test
    void aPageThatComesWhileAChangeIsWrittenHearsOfIt() {
        BlockingQueue<News> first = this.feed.open();
        List<BlockingQueue<News>> late = new ArrayList<>();
        this.feed.sendChange(() -> {
            late.add(this.feed.open());
            return "a";
        }, 7);
        this.feed.sendChange(() -> "b", 8);
        Assertions.assertEquals(List.of("version 0", "change a", "change b"), heard(first));
        Assertions.assertEquals(List.of("version 0", "change a", "change b"), heard(late.getFirst()));
        Assertions.assertEquals(List.of("version 8"), heard(this.feed.open()));
    }

    @Test
    void nothingIsWrittenWhenNobodyLooks() {
        this.feed.sendChange(() -> Assertions.fail("nobody asked for it"), 7);
        Assertions.assertEquals(List.of("version 7"), heard(this.feed.open()));
    }

    @Test
    void aNewPageHearsWhatEachModuleSaysAtFirst() {
        List<String> asked = new ArrayList<>();
        this.feed.send("a", "1", () -> {
            asked.add("a");
            return "2";
        });
        this.feed.greet("b", () -> "3");
        Assertions.assertEquals(List.of(), asked);
        for (int i = 0; i < 2; i++) {
            Assertions.assertEquals(List.of("part [\"a\",2]", "part [\"b\",3]", "version 0"), heard(this.feed.open()));
        }
        Assertions.assertEquals(List.of("a"), asked, "written once for all pages");
        this.feed.forget("a");
        Assertions.assertEquals(List.of("part [\"b\",3]", "version 0"), heard(this.feed.open()));
    }

    @Test
    void whatIsClosedKeepsNothingOfAnybody() {
        this.feed.greet("a", () -> "1");
        this.feed.answer("a", () -> CompletableFuture.completedFuture(new JsonArray()));
        this.feed.closeAll();
        // A module may not have noticed yet
        this.feed.greet("b", () -> "2");
        this.feed.send("c", "3", () -> "3");
        this.feed.answer("b", () -> CompletableFuture.completedFuture(new JsonArray()));
        Assertions.assertFalse(this.feed.hasAnswer("a"));
        Assertions.assertFalse(this.feed.hasAnswer("b"));
        Assertions.assertNull(this.feed.open(), "nobody would ever close this page");
    }
}
