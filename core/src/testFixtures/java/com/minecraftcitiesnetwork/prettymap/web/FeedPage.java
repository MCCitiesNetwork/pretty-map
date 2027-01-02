package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import org.jetbrains.annotations.NotNull;

/** An open page, for tests. */
public final class FeedPage {

    private final LiveFeed feed;
    private final BlockingQueue<News> queue;

    public FeedPage(@NotNull LiveFeed feed) {
        this.feed = feed;
        this.queue = feed.open();
    }

    public void close() {
        this.feed.leave(this.queue);
    }

    /** What came since the last time, each as "kind data", but for the version of the map. */
    public @NotNull List<String> heard() {
        List<News> heard = new ArrayList<>();
        this.queue.drainTo(heard);
        return heard.stream().flatMap(news -> news.messages().stream()).filter(text -> !text.startsWith("event: version")).map(text -> text.replace("event: ", "").replace("\ndata: ", " ").strip()).toList();
    }
}
