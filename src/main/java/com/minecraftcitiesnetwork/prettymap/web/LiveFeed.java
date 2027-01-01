package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.JsonElement;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Passes news on to every open page. A page that does not keep up is cut off, and comes back by itself. */
public final class LiveFeed {

    private static final int WAITING = 64;

    private final Set<BlockingQueue<News>> pages = ConcurrentHashMap.newKeySet();
    /** The last messages, oldest first, as long as somebody may build on them. Guarded by this. */
    private final Deque<News> recent = new ArrayDeque<>();
    private int recentBytes;
    private final NewsPacker packer = new NewsPacker();
    /** What pages hear when there is no news for long. */
    private final News beat = News.own(":\n\n");
    /**
     * What a new page hears first of each part that a module added, by the names of those. Guarded by this, so a new page
     * misses nothing after it.
     */
    private final Map<String, Supplier<String>> greetings = new TreeMap<>();
    /** What websites can ask parts, by the names of those. */
    private final Map<String, Supplier<CompletableFuture<JsonElement>>> answers = new ConcurrentHashMap<>();
    /** Which version of the markers there is. Null while nobody has said so. */
    private String markers;
    /** The highest version of any file that pages were told about. */
    private int version;
    private boolean isClosed;

    /**
     * Tells every page something for a part that a module added.
     *
     * @param part     the name of the {@link PagePart}
     * @param news     JSON, which the script of that part understands
     * @param greeting writes what a page has to hear that comes from now on. It is only asked when one does, on that page's
     *                 thread. Pages that lost the connection hear it too
     */
    public synchronized void send(@NotNull String part, @NotNull String news, @NotNull Supplier<String> greeting) {
        greet(part, greeting);
        send("part", about(part, news));
    }

    /** The same, but only pages that come from now on hear something. */
    public synchronized void greet(@NotNull String part, @NotNull Supplier<String> greeting) {
        if (!this.isClosed) {
            this.greetings.put(part, greeting);
        }
    }

    /**
     * Lets websites ask for something that a part knows, at {@code /api/v1/<part>}. {@link #forget} ends that.
     *
     * @param answer is called from any thread, about once a second at most and only while somebody asks. It must not wait,
     *               and promises JSON. That must not say more than pages hear, as anybody can read it
     */
    public synchronized void answer(@NotNull String part, @NotNull Supplier<CompletableFuture<JsonElement>> answer) {
        if (!this.isClosed) {
            this.answers.put(part, answer);
        }
    }

    boolean hasAnswer(@NotNull String part) {
        return this.answers.containsKey(part);
    }

    /** Null when the part has nothing to say to websites. */
    @Nullable CompletableFuture<JsonElement> ask(@NotNull String part) {
        Supplier<CompletableFuture<JsonElement>> answer = this.answers.get(part);
        return answer == null ? null : answer.get();
    }

    public synchronized void forget(@NotNull String part) {
        this.answers.remove(part);
        this.greetings.remove(part);
    }

    private static @NotNull String about(@NotNull String part, @NotNull String news) {
        return "[\"" + part + "\"," + news + "]";
    }

    /** Pages with other scripts than these load anew. */
    public synchronized void sendPage(@NotNull String version) {
        send("page", version);
    }

    static @NotNull String page(@NotNull String version) {
        return message("page", version);
    }

    /** @param change what is different, or the same as {@code greeting} when pages have to load all markers anew */
    public synchronized void sendMarkers(@NotNull String greeting, @NotNull String change) {
        this.markers = greeting;
        send("markers", change);
    }

    /**
     * Only one thread may call this, so that changes stay in order.
     *
     * @param json    writes what is different, if any page is open. That may take long, and nobody else waits for it.
     *                When it throws, it is as if this was never called
     * @param version the highest version that any file of the map has now
     */
    public void sendChange(@NotNull Supplier<String> json, int version) {
        synchronized (this) {
            if (!isWatched()) {
                this.version = version;
                return;
            }
        }
        String change = json.get();
        synchronized (this) {
            // A page that came in the meantime was told the version before, and hears of this change like the others
            this.version = version;
            send("change", change);
        }
    }

    /** Which version the map had before anything new was drawn. */
    public synchronized void startAt(int version) {
        this.version = Math.max(this.version, version);
    }

    private void send(@NotNull String kind, @NotNull String json) {
        if (!isWatched()) {
            return;
        }
        News message = News.toAll(message(kind, json), this.recent.peekLast());
        this.recent.add(message);
        this.recentBytes += message.text().length;
        while (this.recentBytes - this.recent.getFirst().text().length >= NewsPacker.MEMORY) {
            this.recentBytes -= this.recent.removeFirst().text().length;
            this.recent.getFirst().forgetBefore();
        }
        for (BlockingQueue<News> page : this.pages) {
            if (!page.offer(message)) {
                close(page);
            }
        }
    }

    private static @NotNull String message(@NotNull String kind, @NotNull String json) {
        return "event: " + kind + "\ndata: " + json + "\n\n";
    }

    public boolean isWatched() {
        return !this.pages.isEmpty();
    }

    public int pages() {
        return this.pages.size();
    }

    @NotNull NewsPacker packer() {
        return this.packer;
    }

    @NotNull News beat() {
        return this.beat;
    }

    @Nullable BlockingQueue<News> open() {
        return open(WebRules.USUAL.livePages(), () -> "");
    }

    /**
     * Whoever opens a page has to call {@link #leave} once it is gone.
     *
     * @param first writes what the page hears before all else. Asked for last, and while no other news can go out, so that the page misses none
     * @return the news for the page, or null when there are so many pages already, or none may come any more
     */
    synchronized @Nullable BlockingQueue<News> open(int most, @NotNull Supplier<String> first) {
        if (this.isClosed || this.pages.size() >= most) {
            return null;
        }
        if (!isWatched()) {
            // Nobody knows them any more
            this.recent.clear();
            this.recentBytes = 0;
        }
        StringBuilder greeting = new StringBuilder();
        this.greetings.replaceAll((part, writer) -> {
            String now = writer.get();
            greeting.append(message("part", about(part, now)));
            // Written once, however many pages come at the same time
            return () -> now;
        });
        // The page may have loaded the list of files just before the last change
        greeting.append(message("version", String.valueOf(this.version)));
        if (this.markers != null) {
            greeting.append(message("markers", this.markers));
        }
        BlockingQueue<News> page = new ArrayBlockingQueue<>(WAITING);
        page.add(News.own(first.get() + greeting));
        this.pages.add(page);
        return page;
    }

    private void close(@NotNull BlockingQueue<News> page) {
        this.pages.remove(page);
        page.clear();
        page.add(News.END);
    }

    /** Nobody listens to this page any more. */
    void leave(@NotNull BlockingQueue<News> page) {
        close(page);
        if (!isWatched()) {
            this.packer.letGo();
        }
    }

    /**
     * Ends all pages for good, and lets go of whoever had something to say to them. Modules and other plugins may keep this
     * for as long as the server runs, and through a greeting they would keep the whole map.
     */
    public synchronized void closeAll() {
        this.isClosed = true;
        this.pages.forEach(this::close);
        this.recent.clear();
        this.greetings.clear();
        this.answers.clear();
    }
}
