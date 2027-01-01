package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Tells open pages and websites that ask where players are, once a second or as seldom as the settings say. Runs on the main thread, and only
 * while somebody looks. Each player is a step of its own, so a full server spreads a look over some ticks.
 */
final class PlayerWatch implements Runnable, AutoCloseable {

    private final World world;
    private final SpotReader reader;
    private final LiveFeed feed;
    private final Supplier<PlayerSettings> settings;
    private final SmallSteps steps;
    private final Executor beside;
    private final PlayerNews news;
    private final PlayerAnswers answers = new PlayerAnswers();
    /** What was seen at the last look, how long ago that was, and with which settings. */
    private Map<UUID, Share> shown = Map.of();
    private List<Spot> spots = List.of();
    private List<Mount> mounts = List.of();
    private final MountReader mountReader = new MountReader();
    private int seconds;
    private PlayerSettings used;
    /** What goes on right now. Null when nothing does, or something went wrong. */
    private SmallSteps.Work current;
    private boolean isClosed;

    /**
     * @param settings may change at any time
     * @param beside writes what pages hear, one after the other. It may be another thread
     */
    PlayerWatch(@NotNull World world, @NotNull SpotReader reader, @NotNull LiveFeed feed, @NotNull Supplier<PlayerSettings> settings,
                @NotNull SmallSteps steps, @NotNull Executor beside) {
        this.world = world;
        this.reader = reader;
        this.feed = feed;
        this.settings = settings;
        this.steps = steps;
        this.beside = beside;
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
        if (!this.feed.isWatched()) {
            this.news.forget();
            if (!this.answers.isAsked()) {
                return;
            }
        }
        // So many players that the last look still goes on
        if (this.current == null) {
            begin(this.seconds >= now.every() || now != this.used ? new Look(now) : new Check(now));
        }
    }

    private void begin(@NotNull SmallSteps.Work work) {
        this.current = work;
        this.steps.begin(() -> {
            if (this.isClosed) {
                return false;
            }
            // Should this step fail, the next second begins anew
            this.current = null;
            boolean isLeft = work.goOn();
            if (isLeft) {
                this.current = work;
            }
            return isLeft;
        });
    }

    private void tell() {
        List<Spot> spots = this.spots;
        List<Mount> mounts = this.mounts;
        if (this.feed.isWatched()) {
            this.beside.execute(() -> this.news.tell(spots, mounts));
        }
        // Websites hear no more than pages do, so also the same places for a while
        this.answers.tell(spots, mounts);
    }

    /** Pages hear nothing more of this world. */
    @Override
    public void close() {
        this.isClosed = true;
        this.news.close();
    }

    /** Whoever hides or leaves does so at once, however long the next look is away. */
    private final class Check implements SmallSteps.Work {

        private final PlayerSettings now;
        private final List<Player> players = PlayerWatch.this.world.getPlayers();
        private int next;
        /** Of those whom pages know, and who may still show as much. */
        private int found;

        private Check(@NotNull PlayerSettings now) {
            this.now = now;
        }

        @Override
        public boolean goOn() {
            if (this.next < this.players.size()) {
                Player player = this.players.get(this.next++);
                Share told = PlayerWatch.this.shown.get(player.getUniqueId());
                if (told != null && PlayerWatch.this.reader.isHere(player) && PlayerWatch.this.reader.shareOf(player).compareTo(told) >= 0) {
                    this.found++;
                }
                return true;
            }
            if (this.found < PlayerWatch.this.shown.size()) {
                begin(new Look(this.now));
            } else {
                tell();
            }
            return false;
        }
    }

    /** First all players, then what they ride, as a mount shows only when all who sit on it do. */
    private final class Look implements SmallSteps.Work {

        private final PlayerSettings now;
        private final List<Player> players = PlayerWatch.this.world.getPlayers();
        private final Map<UUID, Share> shown = new HashMap<>();
        private final List<Spot> spots = new ArrayList<>();
        private final List<Mount> mounts = new ArrayList<>();
        private final Set<Entity> seen = new HashSet<>();
        private final List<Player> riders = new ArrayList<>();
        private int nextPlayer;
        private int nextRider;

        private Look(@NotNull PlayerSettings now) {
            this.now = now;
            PlayerWatch.this.used = now;
            PlayerWatch.this.seconds = 0;
            PlayerWatch.this.mountReader.begin(now.every());
        }

        @Override
        public boolean goOn() {
            if (this.nextPlayer < this.players.size()) {
                look(this.players.get(this.nextPlayer++));
                return true;
            }
            if (this.nextRider < this.riders.size()) {
                lookBelow(this.riders.get(this.nextRider++));
                return true;
            }
            PlayerWatch.this.shown = this.shown;
            PlayerWatch.this.spots = this.spots;
            PlayerWatch.this.mounts = this.mounts;
            tell();
            return false;
        }

        private void look(@NotNull Player player) {
            Spot spot = PlayerWatch.this.reader.isHere(player) ? PlayerWatch.this.reader.read(player, this.now.hasFaces()) : null;
            if (spot == null) {
                return;
            }
            Share share = spot.doing() == Doing.UNTOLD ? Share.PIN : Share.FULL;
            this.shown.put(spot.id(), share);
            this.spots.add(spot);
            if (share == Share.FULL && this.now.hasMounts() && this.now.hasPeople() && player.isInsideVehicle()) {
                this.riders.add(player);
            }
        }

        /** Each mount only once, however many sit on it. */
        private void lookBelow(@NotNull Player player) {
            Entity on = PlayerWatch.this.reader.isHere(player) ? player.getVehicle() : null;
            Mount mount = on != null && this.seen.add(on) ? PlayerWatch.this.mountReader.read(on, this.shown) : null;
            if (mount != null) {
                this.mounts.add(mount);
            }
        }
    }
}
