package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonArray;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import org.jetbrains.annotations.NotNull;

/** Tells open pages who is there when that changes, and otherwise only who moved or does something else. From any thread, one after the other. */
final class PlayerNews {

    /** The name of the module's part of the page. */
    static final String PART = "players";

    private final LiveFeed feed;
    private List<Spot> last = List.of();
    private List<Mount> lastMounts = List.of();
    /** What pages have to know of the settings, as JSON. Empty when all is as usual. */
    private String look = "";
    private boolean isLookNew;
    private boolean isClosed;

    PlayerNews(@NotNull LiveFeed feed) {
        this.feed = feed;
        forget();
    }

    /** Pages hear of it with the next {@link #tell}. */
    synchronized void look(@NotNull String now) {
        this.isLookNew |= !now.equals(this.look);
        this.look = now;
    }

    /** @param mounts what those sit on who are told in full. All riders have to be in the other list */
    synchronized void tell(@NotNull List<Spot> now, @NotNull List<Mount> mounts) {
        if (this.isClosed) {
            return;
        }
        String look = this.look;
        List<Spot> before = this.last;
        List<Mount> mountsBefore = this.lastMounts;
        List<Spot> copy = List.copyOf(now);
        List<Mount> mountsCopy = List.copyOf(mounts);
        this.last = copy;
        this.lastMounts = mountsCopy;
        if (this.isLookNew || !isSameGroup(before, now, Spot::isSamePlayer)) {
            this.isLookNew = false;
            String everybody = everybody(copy, mountsCopy, look);
            this.feed.send(PART, everybody, () -> everybody);
            return;
        }
        // Only how much is different, as small numbers that come again and again pack far better than places
        JsonArray moved = new JsonArray();
        int last = 0;
        for (int i = 0; i < now.size(); i++) {
            Spot spot = now.get(i);
            Spot was = before.get(i);
            if (!spot.isSamePlace(was)) {
                moved.add(i - last);
                last = i;
                moved.add(spot.x() - was.x());
                moved.add(spot.y() - was.y());
                moved.add(spot.z() - was.z());
                moved.add(spot.shownTurn() - was.shownTurn());
                moved.add(spot.doing().ordinal() - was.doing().ordinal());
            }
        }
        String ridden = ridden(mountsBefore, mountsCopy, copy);
        if (!moved.isEmpty() || !ridden.isEmpty()) {
            // Pages of older versions need movedBy in each message, also when it is empty
            this.feed.send(PART, "{\"movedBy\":" + moved + ridden + "}", () -> everybody(copy, mountsCopy, look));
        }
    }

    /** All mounts when there are others than before, and otherwise how much the numbers of those that moved are different. */
    private static @NotNull String ridden(@NotNull List<Mount> before, @NotNull List<Mount> now, @NotNull List<Spot> spots) {
        if (!isSameGroup(before, now, Mount::isSameMount)) {
            return ",\"mounts\":" + all(now, spots);
        }
        JsonArray moved = new JsonArray();
        int last = 0;
        for (int i = 0; i < now.size(); i++) {
            Mount mount = now.get(i);
            Mount was = before.get(i);
            if (!mount.equals(was)) {
                moved.add(i - last);
                last = i;
                moved.add(mount.x() - was.x());
                moved.add(mount.y() - was.y());
                moved.add(mount.z() - was.z());
                moved.add(mount.turn() - was.turn());
                moved.add(mount.tilt() - was.tilt());
            }
        }
        return moved.isEmpty() ? "" : ",\"mountsBy\":" + moved;
    }

    /** Riders are told by their place in the list of players. */
    private static @NotNull JsonArray all(@NotNull List<Mount> mounts, @NotNull List<Spot> spots) {
        Map<UUID, Integer> places = new HashMap<>();
        for (int i = 0; i < spots.size() && !mounts.isEmpty(); i++) {
            places.put(spots.get(i).id(), i);
        }
        JsonArray all = new JsonArray();
        for (Mount mount : mounts) {
            JsonArray one = new JsonArray();
            one.add(mount.id());
            one.add(mount.kind());
            one.add(mount.look());
            one.add(mount.x());
            one.add(mount.y());
            one.add(mount.z());
            one.add(mount.turn());
            one.add(mount.tilt());
            for (Mount.Rider rider : mount.riders()) {
                one.add(places.get(rider.player()));
                one.add(rider.seat());
            }
            all.add(one);
        }
        return all;
    }

    /** Nobody looks: the next page has to hear about everybody. */
    final synchronized void forget() {
        if (this.isClosed) {
            return;
        }
        this.last = List.of();
        this.lastMounts = List.of();
        // Told all the same: a page that comes back may still show players from before
        String look = this.look;
        this.feed.greet(PART, () -> everybody(List.of(), List.of(), look));
    }

    /** From now on this says nothing any more, so that whoever takes the part off the page can be sure of it. */
    synchronized void close() {
        this.isClosed = true;
    }

    private static <T> boolean isSameGroup(@NotNull List<T> before, @NotNull List<T> now, @NotNull BiPredicate<T, T> isSame) {
        if (before.size() != now.size()) {
            return false;
        }
        for (int i = 0; i < now.size(); i++) {
            if (!isSame.test(before.get(i), now.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static @NotNull String everybody(@NotNull List<Spot> spots, @NotNull List<Mount> mounts, @NotNull String look) {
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
        return "{\"all\":" + all + (mounts.isEmpty() ? "" : ",\"mounts\":" + all(mounts, spots)) + (look.isEmpty() ? "" : ",\"look\":" + look) + "}";
    }

    private static void addPlace(@NotNull JsonArray to, @NotNull Spot spot) {
        to.add(spot.x());
        to.add(spot.y());
        to.add(spot.z());
        to.add(spot.shownTurn());
        to.add(spot.doing().ordinal());
    }
}
