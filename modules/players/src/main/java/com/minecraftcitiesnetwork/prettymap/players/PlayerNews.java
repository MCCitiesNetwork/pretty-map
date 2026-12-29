package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonArray;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** Tells open pages who is there when that changes, and otherwise only who moved or does something else. */
final class PlayerNews {

    /** The name of the module's part of the page. */
    static final String PART = "players";

    private final LiveFeed feed;
    private List<Spot> last = List.of();
    /** What pages have to know of the settings, as JSON. Empty when all is as usual. */
    private String look = "";
    private boolean isLookNew;

    PlayerNews(@NotNull LiveFeed feed) {
        this.feed = feed;
        forget();
    }

    /** Pages hear of it with the next {@link #tell}. */
    void look(@NotNull String now) {
        this.isLookNew |= !now.equals(this.look);
        this.look = now;
    }

    void tell(@NotNull List<Spot> now) {
        String look = this.look;
        List<Spot> before = this.last;
        List<Spot> copy = List.copyOf(now);
        this.last = copy;
        if (this.isLookNew || !isSameGroup(before, now)) {
            this.isLookNew = false;
            String everybody = everybody(copy, look);
            this.feed.send(PART, everybody, () -> everybody);
            return;
        }
        // Only how much is different, as small numbers that come again and again pack far better than places
        JsonArray moved = new JsonArray();
        int last = 0;
        for (int i = 0; i < now.size(); i++) {
            Spot spot = now.get(i);
            Spot was = before.get(i);
            if (!spot.equals(was)) {
                moved.add(i - last);
                last = i;
                moved.add(spot.x() - was.x());
                moved.add(spot.y() - was.y());
                moved.add(spot.z() - was.z());
                moved.add(spot.turn() - was.turn());
                moved.add(spot.doing().ordinal() - was.doing().ordinal());
            }
        }
        if (!moved.isEmpty()) {
            this.feed.send(PART, "{\"movedBy\":" + moved + "}", () -> everybody(copy, look));
        }
    }

    /** Nobody looks: the next page has to hear about everybody. */
    final void forget() {
        this.last = List.of();
        // Told all the same: a page that comes back may still show players from before
        String look = this.look;
        this.feed.greet(PART, () -> everybody(List.of(), look));
    }

    private static boolean isSameGroup(@NotNull List<Spot> before, @NotNull List<Spot> now) {
        if (before.size() != now.size()) {
            return false;
        }
        for (int i = 0; i < now.size(); i++) {
            if (!before.get(i).isSamePlayer(now.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static @NotNull String everybody(@NotNull List<Spot> spots, @NotNull String look) {
        JsonArray all = new JsonArray();
        for (Spot spot : spots) {
            JsonArray one = new JsonArray();
            one.add(spot.id().toString());
            one.add(spot.name());
            addPlace(one, spot);
            if (spot.face() != null) {
                one.add(spot.face());
            }
            all.add(one);
        }
        return "{\"all\":" + all + (look.isEmpty() ? "" : ",\"look\":" + look) + "}";
    }

    private static void addPlace(@NotNull JsonArray to, @NotNull Spot spot) {
        to.add(spot.x());
        to.add(spot.y());
        to.add(spot.z());
        to.add(spot.turn());
        to.add(spot.doing().ordinal());
    }
}
