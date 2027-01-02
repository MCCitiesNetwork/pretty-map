package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/**
 * What websites hear when they ask for players: the same as pages. They ask from any thread, and the main thread answers
 * when it has looked the next time.
 */
final class PlayerAnswers {

    private static final double TENTHS = 10;

    private record Seen(@NotNull List<Spot> spots, @NotNull List<Mount> mounts) {
    }

    /** Null while nobody waits. */
    private final AtomicReference<CompletableFuture<Seen>> asked = new AtomicReference<>();

    @NotNull CompletableFuture<JsonElement> ask() {
        CompletableFuture<Seen> next = this.asked.updateAndGet(
                waiting -> waiting == null ? new CompletableFuture<>() : waiting);
        // Not on the main thread, which only hands over what it saw
        return next.thenApplyAsync(PlayerAnswers::json);
    }

    boolean isAsked() {
        return this.asked.get() != null;
    }

    void tell(@NotNull List<Spot> now, @NotNull List<Mount> mounts) {
        CompletableFuture<Seen> waiting = this.asked.getAndSet(null);
        if (waiting != null) {
            waiting.complete(new Seen(List.copyOf(now), List.copyOf(mounts)));
        }
    }

    private static @NotNull JsonElement json(@NotNull Seen seen) {
        Map<UUID, String> ridden = new HashMap<>();
        seen.mounts.forEach(mount -> mount.riders().forEach(rider -> ridden.put(rider.player(), mount.animal())));
        JsonArray all = new JsonArray(seen.spots.size());
        for (Spot spot : seen.spots) {
            JsonObject one = new JsonObject();
            one.addProperty("id", spot.id().toString());
            one.addProperty("name", spot.name());
            one.addProperty("x", spot.x() / TENTHS);
            one.addProperty("y", spot.y() / TENTHS);
            one.addProperty("z", spot.z() / TENTHS);
            if (spot.doing() != Doing.UNTOLD) {
                one.addProperty("turn", spot.turn());
                one.addProperty("doing", word(spot.doing().isPose() ? Doing.ON_FOOT : spot.doing()));
                if (spot.doing().isPose()) {
                    one.addProperty("pose", word(spot.doing()));
                }
                if (spot.feet() != null) {
                    one.addProperty("feet", spot.feet());
                }
            }
            if (ridden.containsKey(spot.id())) {
                one.addProperty("mount", ridden.get(spot.id()));
            }
            if (spot.face() != null && !spot.face().isEmpty()) {
                one.addProperty("face", "data/parts/" + PlayerNews.PART + "/" + spot.face() + ".png");
            }
            all.add(one);
        }
        return all;
    }

    private static @NotNull String word(@NotNull Doing doing) {
        return doing.name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
