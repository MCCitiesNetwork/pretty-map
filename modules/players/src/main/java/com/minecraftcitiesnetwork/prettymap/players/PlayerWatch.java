package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

/** Tells open pages and websites that ask where players are, once a second or as seldom as the settings say. Runs on the main thread, and only while somebody looks. */
final class PlayerWatch implements Runnable {

    /** Which places of the world are on the map. */
    @FunctionalInterface
    interface Ground {
        boolean holds(@NotNull World world, int x, int z);
    }

    private final World world;
    private final Ground ground;
    private final LiveFeed feed;
    private final PlayerRules rules;
    private final PlayerFaces faces;
    private final Supplier<PlayerSettings> settings;
    private final PlayerNews news;
    private final PlayerAnswers answers = new PlayerAnswers();
    /** What was seen at the last look, how long ago that was, and with which settings. */
    private Map<UUID, Share> shown = Map.of();
    private List<Spot> spots = List.of();
    private List<Mount> mounts = List.of();
    private final MountReader reader = new MountReader();
    private int seconds;
    private PlayerSettings used;

    /** @param settings may change at any time */
    PlayerWatch(@NotNull World world, @NotNull Ground ground, @NotNull LiveFeed feed, @NotNull PlayerRules rules,
                @NotNull PlayerFaces faces, @NotNull Supplier<PlayerSettings> settings) {
        this.world = world;
        this.ground = ground;
        this.feed = feed;
        this.rules = rules;
        this.faces = faces;
        this.settings = settings;
        this.news = new PlayerNews(feed);
        feed.answer(PlayerNews.PART, this::ask);
    }

    /** What websites get, from any thread. */
    @NotNull CompletableFuture<JsonElement> ask() {
        return this.answers.ask();
    }

    @Override
    public void run() {
        this.seconds++;
        PlayerSettings now = this.settings.get();
        this.news.look(now.look());
        boolean isWatched = this.feed.isWatched();
        if (!isWatched) {
            this.news.forget();
            if (!this.answers.isAsked()) {
                return;
            }
        }
        if (this.seconds >= now.every() || now != this.used || isAnybodyShownTooMuch()) {
            this.used = now;
            this.seconds = 0;
            look(now);
        }
        if (isWatched) {
            this.news.tell(this.spots, this.mounts);
        }
        // Websites hear no more than pages do, so also the same places for a while
        this.answers.tell(this.spots, this.mounts);
    }

    private void look(@NotNull PlayerSettings now) {
        Map<UUID, Share> shown = new HashMap<>();
        List<Spot> spots = new ArrayList<>();
        for (Player player : this.world.getPlayers()) {
            Share share = shareOf(player);
            if (share != Share.HIDDEN) {
                shown.put(player.getUniqueId(), share);
                spots.add(spot(player, share, now));
            }
        }
        this.shown = shown;
        this.spots = spots;
        this.mounts = now.hasMounts() && now.hasPeople() ? mounts(shown) : List.of();
    }

    /** Each only once, however many sit on it. */
    private @NotNull List<Mount> mounts(@NotNull Map<UUID, Share> shown) {
        this.reader.begin(this.settings.get().every());
        Set<Entity> seen = new HashSet<>();
        List<Mount> mounts = new ArrayList<>();
        for (Player player : this.world.getPlayers()) {
            Entity on = shown.get(player.getUniqueId()) == Share.FULL && player.isInsideVehicle() ? player.getVehicle() : null;
            Mount mount = on != null && seen.add(on) ? this.reader.read(on, shown) : null;
            if (mount != null) {
                mounts.add(mount);
            }
        }
        return mounts;
    }

    /** Whoever hides or leaves does so at once, however long the next look is away. */
    private boolean isAnybodyShownTooMuch() {
        Map<UUID, Share> now = new HashMap<>();
        this.world.getPlayers().forEach(player -> now.put(player.getUniqueId(), shareOf(player)));
        return this.shown.entrySet().stream()
                .anyMatch(each -> now.getOrDefault(each.getKey(), Share.HIDDEN).compareTo(each.getValue()) < 0);
    }

    private @NotNull Share shareOf(@NotNull Player player) {
        // The page would not draw them, but whoever reads along would know where they are
        return this.ground.holds(this.world, player.getLocation().getBlockX(), player.getLocation().getBlockZ())
                ? this.rules.of(player) : Share.HIDDEN;
    }

    private @NotNull Spot spot(@NotNull Player player, @NotNull Share share, @NotNull PlayerSettings now) {
        Location at = player.getLocation();
        String face = now.hasFaces() ? this.faces.of(player) : null;
        if (share == Share.PIN) {
            return Spot.pin(player.getUniqueId(), player.getName(), face, at.getX(), top(at), at.getZ());
        }
        Doing doing = Doing.of(player.isInsideVehicle(), player.isGliding(), player.isFlying(), player.isInWater(),
                player.getPose());
        Spot spot = Spot.of(player.getUniqueId(), player.getName(), face, at.getX(), at.getY(), at.getZ(), at.getYaw(), doing);
        return doing == Doing.SLEEPING && at.getBlock().getBlockData() instanceof Bed bed ? spot.lying(towardsFeet(bed)) : spot;
    }

    private static float towardsFeet(@NotNull Bed bed) {
        Vector way = bed.getFacing().getOppositeFace().getDirection();
        return new Location(null, 0, 0, 0).setDirection(way).getYaw();
    }

    /** The height of the ground or roof there, and under a ceiling that of the floor below. Not of trees, or whoever follows them goes up and down with each. */
    private int top(@NotNull Location at) {
        int x = at.getBlockX();
        int z = at.getBlockZ();
        if (!this.world.hasCeiling()) {
            return this.world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
        }
        int y = Math.min(at.getBlockY(), this.world.getMaxHeight());
        while (y > this.world.getMinHeight() && this.world.getBlockAt(x, y - 1, z).isPassable()) {
            y--;
        }
        return y;
    }
}
