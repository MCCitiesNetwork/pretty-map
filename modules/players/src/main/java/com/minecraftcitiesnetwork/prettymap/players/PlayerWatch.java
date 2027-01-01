package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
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

    /** Runs something on the thread that owns a player. */
    @FunctionalInterface
    interface Owner {
        void run(@NotNull Player player, @NotNull Runnable work);
    }

    private final Owner owner;
    /** What the threads of players have seen. Those of Folia write here at once. */
    private final Map<UUID, Share> shares = new ConcurrentHashMap<>();
    private final Map<UUID, Spot> spotOf = new ConcurrentHashMap<>();
    private final Map<UUID, Mount> mountOf = new ConcurrentHashMap<>();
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
        this(world, ground, feed, rules, faces, settings, (player, work) -> work.run());
    }

    PlayerWatch(@NotNull World world, @NotNull Ground ground, @NotNull LiveFeed feed, @NotNull PlayerRules rules,
                @NotNull PlayerFaces faces, @NotNull Supplier<PlayerSettings> settings, @NotNull Owner owner) {
        this.owner = owner;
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
        askOwners(now);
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

    /** Each player is looked at by the thread that owns them. What those of Folia find counts from the next second on. */
    private void askOwners(@NotNull PlayerSettings now) {
        List<Player> here = List.copyOf(this.world.getPlayers());
        Set<UUID> ids = here.stream().map(Player::getUniqueId).collect(Collectors.toSet());
        this.shares.keySet().retainAll(ids);
        this.spotOf.keySet().retainAll(ids);
        this.mountOf.keySet().retainAll(ids);
        here.forEach(player -> this.owner.run(player, () -> see(player, now)));
        if (now.hasMounts() && now.hasPeople()) {
            synchronized (this.reader) {
                this.reader.begin(1);
            }
            // After all players, as a mount shows only when all on it do
            here.forEach(player -> this.owner.run(player, () -> seeMount(player)));
        } else {
            this.mountOf.clear();
        }
    }

    private void see(@NotNull Player player, @NotNull PlayerSettings now) {
        UUID id = player.getUniqueId();
        Share share = player.getWorld().equals(this.world) ? shareOf(player) : Share.HIDDEN;
        this.shares.put(id, share);
        if (share == Share.HIDDEN) {
            this.spotOf.remove(id);
        } else {
            this.spotOf.put(id, spot(player, share, now));
        }
    }

    private void seeMount(@NotNull Player player) {
        UUID id = player.getUniqueId();
        Entity on = this.shares.get(id) == Share.FULL && player.isInsideVehicle() ? player.getVehicle() : null;
        Mount mount = null;
        if (on != null) {
            synchronized (this.reader) {
                mount = this.reader.read(on, this.shares);
            }
        }
        if (mount == null) {
            this.mountOf.remove(id);
        } else {
            this.mountOf.put(id, mount);
        }
    }

    private void look(@NotNull PlayerSettings now) {
        Map<UUID, Share> shown = new HashMap<>();
        List<Spot> spots = new ArrayList<>();
        this.spotOf.forEach((id, spot) -> {
            Share share = this.shares.getOrDefault(id, Share.HIDDEN);
            if (share != Share.HIDDEN) {
                shown.put(id, share);
                spots.add(spot);
            }
        });
        // Each only once, however many sit on it. Somebody on it may have hidden since it was looked at
        Map<Integer, Mount> mounts = new LinkedHashMap<>();
        this.mountOf.values().stream().filter(mount -> mount.riders().stream().allMatch(rider -> shown.get(rider.player()) == Share.FULL))
                .forEach(mount -> mounts.putIfAbsent(mount.id(), mount));
        this.shown = shown;
        this.spots = spots;
        this.mounts = List.copyOf(mounts.values());
    }

    /** Whoever hides or leaves does so at once, however long the next look is away. */
    private boolean isAnybodyShownTooMuch() {
        return this.shown.entrySet().stream()
                .anyMatch(each -> this.shares.getOrDefault(each.getKey(), Share.HIDDEN).compareTo(each.getValue()) < 0);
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
