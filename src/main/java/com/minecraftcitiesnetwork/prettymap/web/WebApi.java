package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What other websites and programs may ask the map, under fixed addresses. docs/api.md describes them. Tells nothing that
 * pages do not hear as well. Does nothing at all until the owner switches it on.
 */
public final class WebApi {

    static final String PATH = "/api/v1/";
    static final int MOST_POINTS = 512;
    /** In blocks, along each side. */
    static final int LARGEST_AREA = 512;

    private static final long FRESH = TimeUnit.SECONDS.toNanos(1);
    /** The main thread answers once a second, unless the server hangs. */
    private static final int PATIENCE_SECONDS = 5;
    private static final int MOST_KEPT = 200;
    private static final int MOST_LAYERS = 100;
    /** Smaller answers do not get much smaller. */
    private static final int WORTH_PACKING = 1000;
    private static final int OK = 200;
    /** So many letters go to the packer together. */
    private static final int AT_ONCE = 8192;
    private static final TypeAdapter<JsonElement> ANYTHING = new Gson().getAdapter(JsonElement.class);

    private final BooleanSupplier isOn;
    private final Supplier<WebRules> rules;
    private final Supplier<List<Shown>> worlds;
    private final MapServer.Extras extras;
    private final LongSupplier nanos;
    private final VisitorLimit limit;
    /** The last answers, the oldest first. Guarded by itself. */
    private final Map<String, Kept> kept = new LinkedHashMap<>();
    private final Map<String, Markers> markers = new ConcurrentHashMap<>();

    /**
     * A world that can be asked about.
     *
     * @param title its name on the page
     */
    public record Shown(@NotNull MapWorld world, @NotNull String title, @NotNull GroundMap ground, @NotNull LiveFeed feed) {
    }

    /**
     * What goes back.
     *
     * @param isPacked   whether the JSON is packed with gzip
     * @param retryAfter for how many seconds to wait before asking again, or 0
     * @param plain      see {@link #unpacked}
     */
    record Reply(int status, byte @NotNull [] content, boolean isPacked, int retryAfter, @NotNull AtomicReference<WeakReference<byte[]>> plain) {

        Reply(int status, byte @NotNull [] content, boolean isPacked, int retryAfter) {
            this(status, content, isPacked, retryAfter, new AtomicReference<>(new WeakReference<>(null)));
        }

        /** The JSON for those who do not take it packed. All who are being answered share one copy, as it can be many MB. */
        byte @NotNull [] unpacked() throws IOException {
            if (!this.isPacked) {
                return this.content;
            }
            synchronized (this.plain) {
                byte[] unpacked = this.plain.get().get();
                if (unpacked == null) {
                    unpacked = Pack.unzip(this.content);
                    this.plain.set(new WeakReference<>(unpacked));
                }
                return unpacked;
            }
        }
    }

    private record Kept(long since, @NotNull CompletableFuture<Reply> reply) {
    }

    /** @param from what pages load, to notice when it is another one */
    private record Markers(byte @NotNull [] from, @NotNull Reply reply) {
    }

    @FunctionalInterface
    private interface Work {
        @NotNull CompletableFuture<Reply> start() throws IOException;
    }

    /** @param worlds those on the map now, in the order of the settings. Asked from any thread */
    public WebApi(@NotNull BooleanSupplier isOn, @NotNull Supplier<WebRules> rules, @NotNull Supplier<List<Shown>> worlds,
                  @NotNull MapServer.Extras extras) {
        this(isOn, rules, worlds, extras, System::nanoTime);
    }

    WebApi(@NotNull BooleanSupplier isOn, @NotNull Supplier<WebRules> rules, @NotNull Supplier<List<Shown>> worlds,
           @NotNull MapServer.Extras extras, @NotNull LongSupplier nanos) {
        this.isOn = isOn;
        this.rules = rules;
        this.worlds = worlds;
        this.extras = extras;
        this.nanos = nanos;
        this.limit = new VisitorLimit(nanos);
    }

    /**
     * Whether there is an answer to this at all.
     *
     * @param path what stands behind {@link #PATH}
     */
    boolean isOn(@NotNull String path) {
        return this.isOn.getAsBoolean() && !this.rules.get().hidden().contains(kind(path));
    }

    /** What the owner can hide it by. Modules answer under their own names. */
    private static @NotNull String kind(@NotNull String path) {
        String first = path.split("/", 2)[0];
        return first.equals("height") ? "heights" : first;
    }

    /**
     * Answers one question. The answer may come later, on any thread, even that of the game.
     *
     * @param path  what stands behind {@link #PATH}
     * @param from  who is at the other end of the connection, or null when nobody knows
     * @param named what X-Forwarded-For says, if there is any
     */
    @NotNull CompletableFuture<Reply> answer(@NotNull String path, @NotNull String query, @Nullable InetAddress from,
                                             @Nullable String named) throws IOException {
        int wait = this.limit.count(from, named, this.rules.get());
        if (wait > 0) {
            return done(error(429, "Too many questions. Ask again in " + wait + " seconds.", wait));
        }
        try {
            return switch (path) {
                case "worlds" -> worlds(new Question(query));
                case "height" -> height(new Question(query, "world", "x", "z"));
                case "heights/line" -> line(new Question(query, "world", "from", "to", "points"));
                case "heights/area" -> area(new Question(query, "world", "west", "north", "size"));
                case "markers" -> markers(new Question(query, "world", "layer"));
                default -> part(path, query);
            };
        } catch (Question.Refusal ex) {
            return done(error(ex.status(), ex.getMessage(), 0));
        }
    }

    private static @NotNull CompletableFuture<Reply> done(@NotNull Reply reply) {
        return CompletableFuture.completedFuture(reply);
    }

    /** For somebody who has not taken earlier answers yet, or when many have not. */
    static @NotNull Reply busy(int seconds) {
        return error(503, "The server is busy. Ask again in " + seconds + " seconds.", seconds);
    }

    private static @NotNull Reply error(int status, @NotNull String message, int retryAfter) {
        JsonObject json = new JsonObject();
        json.addProperty("error", message);
        return new Reply(status, json.toString().getBytes(StandardCharsets.UTF_8), false, retryAfter);
    }

    private static @NotNull Reply reply(@NotNull JsonElement json) throws IOException {
        byte[] content = json.toString().getBytes(StandardCharsets.UTF_8);
        boolean isPacked = content.length > WORTH_PACKING;
        return new Reply(OK, isPacked ? Pack.zip(content) : content, isPacked, 0);
    }

    /** All who ask the same within a second get one answer, also those who come while it is still being worked out. */
    private @NotNull CompletableFuture<Reply> keep(@NotNull String question, @NotNull Work work) throws IOException {
        CompletableFuture<Reply> mine = new CompletableFuture<>();
        long now = this.nanos.getAsLong();
        synchronized (this.kept) {
            Kept before = this.kept.get(question);
            if (before != null && isFresh(before, now)) {
                return before.reply;
            }
            this.kept.values().removeIf(old -> !isFresh(old, now));
            if (this.kept.size() >= MOST_KEPT) {
                this.kept.remove(this.kept.keySet().iterator().next());
            }
            this.kept.put(question, new Kept(now, mine));
        }
        try {
            work.start().whenComplete((reply, problem) -> {
                if (problem == null) {
                    mine.complete(reply);
                } else {
                    mine.completeExceptionally(problem);
                }
            });
        } catch (IOException | RuntimeException ex) {
            mine.completeExceptionally(ex);
            throw ex;
        }
        return mine;
    }

    private static boolean isFresh(@NotNull Kept kept, long now) {
        return now - kept.since < FRESH || !kept.reply.isDone();
    }

    private @NotNull Shown world(@NotNull Question question) {
        String id = question.text("world");
        return this.worlds.get().stream().filter(shown -> id.isEmpty() || shown.world.id().equals(id)).findFirst()
                .orElseThrow(() -> new Question.Refusal(404, "There is no such world on the map."
                        + (isOn("worlds") ? " " + PATH + "worlds lists them." : "")));
    }

    private static @NotNull JsonObject about(@NotNull Shown shown) {
        JsonObject json = new JsonObject();
        json.addProperty("world", shown.world.id());
        return json;
    }

    private static @NotNull JsonArray list(int... numbers) {
        JsonArray list = new JsonArray(numbers.length);
        for (int number : numbers) {
            list.add(number);
        }
        return list;
    }

    private @NotNull CompletableFuture<Reply> worlds(@NotNull Question ignored) throws IOException {
        return keep("worlds", () -> {
            JsonArray list = new JsonArray();
            for (Shown shown : this.worlds.get()) {
                MapWorld world = shown.world;
                JsonObject one = new JsonObject();
                one.addProperty("id", world.id());
                one.addProperty("name", shown.title());
                one.addProperty("kind", world.kind().name().toLowerCase(Locale.ROOT));
                one.add("middle", list(world.area().middleX(), world.area().middleZ()));
                one.addProperty("radius", world.area().reach());
                if (!world.area().isRound()) {
                    one.add("half", list(world.area().radius(), world.area().radiusZ()));
                }
                one.addProperty("sea", world.area().seaLevel());
                list.add(one);
            }
            JsonObject json = new JsonObject();
            json.add("worlds", list);
            return done(reply(json));
        });
    }

    private @NotNull CompletableFuture<Reply> height(@NotNull Question question) throws IOException {
        Shown shown = world(question);
        int x = question.block("x");
        int z = question.block("z");
        // Two looks into the memory are less work than keeping the answer
        Heights heights = shown.ground.heightsAt(x, z);
        JsonObject json = about(shown);
        json.addProperty("x", x);
        json.addProperty("z", z);
        json.addProperty("ground", heights == null ? null : heights.ground());
        json.addProperty("roof", heights == null ? null : heights.roof());
        return done(reply(json));
    }

    private @NotNull CompletableFuture<Reply> line(@NotNull Question question) throws IOException {
        Shown shown = world(question);
        int[] from = question.place("from");
        int[] to = question.place("to");
        int points = question.count("points", 2, MOST_POINTS);
        return keep("line " + shown.world.id() + Arrays.toString(from) + Arrays.toString(to) + points, () -> {
            JsonObject json = about(shown);
            json.add("from", list(from));
            json.add("to", list(to));
            Rows rows = new Rows(shown.ground, points);
            for (int i = 0; i < points; i++) {
                double part = (double) i / (points - 1);
                rows.add((int) Math.round(from[0] + (to[0] - from[0]) * part), (int) Math.round(from[1] + (to[1] - from[1]) * part));
            }
            return done(reply(rows.in(json)));
        });
    }

    private @NotNull CompletableFuture<Reply> area(@NotNull Question question) throws IOException {
        Shown shown = world(question);
        int spot = Patch.Ground.SPOT;
        int size = question.count("size", 1, LARGEST_AREA);
        int west = question.block("west");
        int north = question.block("north");
        int column = Math.floorDiv(west, spot);
        int row = Math.floorDiv(north, spot);
        int wide = Math.floorDiv(west + size - 1, spot) - column + 1;
        int high = Math.floorDiv(north + size - 1, spot) - row + 1;
        return keep("area " + shown.world.id() + " " + column + " " + row + " " + wide + " " + high, () -> {
            JsonObject json = about(shown);
            json.addProperty("west", column * spot);
            json.addProperty("north", row * spot);
            json.addProperty("step", spot);
            json.addProperty("columns", wide);
            json.addProperty("rows", high);
            Rows rows = new Rows(shown.ground, wide * high);
            for (int i = 0; i < wide * high; i++) {
                rows.add((column + i % wide) * spot, (row + i / wide) * spot);
            }
            return done(reply(rows.in(json)));
        });
    }

    /** Two lists of heights, with null where there is nothing. */
    private static final class Rows {

        private final GroundMap map;
        private final JsonArray ground;
        private final JsonArray roof;

        private Rows(@NotNull GroundMap map, int size) {
            this.map = map;
            this.ground = new JsonArray(size);
            this.roof = new JsonArray(size);
        }

        private void add(int x, int z) {
            Heights heights = this.map.heightsAt(x, z);
            this.ground.add(heights == null ? null : heights.ground());
            this.roof.add(heights == null ? null : heights.roof());
        }

        private @NotNull JsonObject in(@NotNull JsonObject json) {
            json.add("ground", this.ground);
            json.add("roof", this.roof);
            return json;
        }
    }

    private @NotNull CompletableFuture<Reply> markers(@NotNull Question question) throws IOException {
        Shown shown = world(question);
        String world = shown.world.id();
        String layer = question.text("layer");
        String key = world + " " + layer;
        return keep("markers " + key, () -> {
            byte[] now = this.extras.markers(world, layer.isEmpty() ? null : layer);
            Markers before = this.markers.get(key);
            if (before != null && before.from == now) {
                return done(before.reply);
            }
            AtomicInteger layers = new AtomicInteger();
            byte[] packed = Pack.zip(out -> layers.set(translate(world, now, out)));
            if (!layer.isEmpty() && layers.get() == 0) {
                this.markers.remove(key);
                return done(error(404, "There is no such layer in this world.", 0));
            }
            byte[] small = packed.length > WORTH_PACKING ? null : Pack.unzip(packed);
            boolean isPacked = small == null || small.length > WORTH_PACKING;
            Markers fresh = new Markers(now, new Reply(OK, isPacked ? packed : small, isPacked, 0));
            if (this.markers.size() >= MOST_LAYERS) {
                this.markers.clear();
            }
            this.markers.put(key, fresh);
            return done(fresh.reply);
        });
    }

    /**
     * Writes down for others what pages load, marker by marker: as a whole, large layers would take a hundred MB for a moment.
     *
     * @return how many layers there are
     */
    private static int translate(@NotNull String world, byte @NotNull [] page, @NotNull OutputStream out) throws IOException {
        int layers = 0;
        try (JsonReader from = new JsonReader(new InputStreamReader(new GZIPInputStream(new ByteArrayInputStream(page)), StandardCharsets.UTF_8));
             JsonWriter to = new JsonWriter(new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), AT_ONCE))) {
            to.beginObject().name("world").value(world).name("layers").beginArray();
            from.beginObject();
            while (from.hasNext()) {
                if (!from.nextName().equals("layers")) {
                    from.skipValue();
                    continue;
                }
                from.beginArray();
                for (; from.hasNext(); layers++) {
                    layer(from, to);
                }
                from.endArray();
            }
            to.endArray().endObject();
        }
        return layers;
    }

    /** A layer without what only pages need to follow its changes. */
    private static void layer(@NotNull JsonReader from, @NotNull JsonWriter to) throws IOException {
        int count = 0;
        from.beginObject();
        to.beginObject();
        while (from.hasNext()) {
            String name = from.nextName();
            switch (name) {
                case "id", "name", "order", "shown" -> ANYTHING.write(to.name(name), ANYTHING.read(from));
                case "count" -> {
                    count = from.nextInt();
                    to.name(name).value(count);
                }
                case "put" -> {
                    from.beginArray();
                    // Pages load large layers only once somebody wants to see them
                    if (from.hasNext() || count == 0) {
                        to.name("markers").beginArray();
                        while (from.hasNext()) {
                            ANYTHING.write(to, ANYTHING.read(from));
                        }
                        to.endArray();
                    }
                    from.endArray();
                }
                default -> from.skipValue();
            }
        }
        from.endObject();
        to.endObject();
    }

    /** What a module tells, such as the players. */
    private @NotNull CompletableFuture<Reply> part(@NotNull String name, @NotNull String query) throws IOException {
        if (this.worlds.get().stream().noneMatch(shown -> shown.feed.hasAnswer(name))) {
            throw new Question.Refusal(404, "There is nothing at this address.");
        }
        Shown shown = world(new Question(query, "world"));
        return keep(name + " " + shown.world.id(), () -> {
            CompletableFuture<JsonElement> asked = shown.feed.ask(name);
            if (asked == null) {
                return done(error(404, "There is nothing at this address.", 0));
            }
            return asked.thenApply(answer -> {
                JsonObject json = about(shown);
                json.add(name, answer);
                try {
                    return reply(json);
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            }).completeOnTimeout(error(503, "The server is busy. Ask again later.", PATIENCE_SECONDS), PATIENCE_SECONDS,
                    TimeUnit.SECONDS);
        });
    }
}
