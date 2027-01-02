package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Tells open pages and websites that ask where players are, once a second or as seldom as the settings say. Runs on the main thread, and only
 * while somebody looks. Each player is a step of its own, so a full server spreads a look over some ticks.
 *
 * <p>Whoever hides must be gone within a second, and nobody may hear where they went since. So nothing leaves before everybody in it was
 * asked once more in the same tick, and each second those are asked whom pages know, whatever else the server has to do.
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
    private Scene scene = new Scene();
    private final MountReader mountReader = new MountReader();
    private int seconds;
    private PlayerSettings used;
    /** Whether open pages know what was seen then. */
    private boolean isTold;
    /** Whether it is a second since everybody whom pages know was asked. */
    private boolean isQuestionDue;
    /** The one that goes on right now. Null when none does, or something went wrong. */
    private Look current;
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
            letPagesForget();
            if (!this.answers.isAsked()) {
                return;
            }
        }
        // There may be so many players that the last look still goes on
        if (this.current != null || this.seconds >= now.every() || now != this.used) {
            this.isQuestionDue = true;
            if (this.current == null) {
                begin(new Look(now));
            }
        } else {
            List<Player> players = this.world.getPlayers();
            this.scene.keepOnly(players);
            this.scene.askAgain(players, this.reader, now.hasFaces());
            tell();
            this.scene.throwProblem();
        }
    }

    private void begin(@NotNull Look look) {
        this.current = look;
        this.steps.beginFirst(look);
    }

    /** Only what was asked for again in this tick. */
    private void tell() {
        if (this.feed.isWatched()) {
            tellPages();
        } else {
            // Or a page that opens before the next second would hear of those who have hidden since the last one went
            letPagesForget();
        }
        // Websites hear no more than pages do, so also the same places for a while
        this.answers.tell(this.scene.spots(), this.scene.mounts());
    }

    private void letPagesForget() {
        this.news.forget();
        this.isTold = false;
    }

    private void tellPages() {
        List<Spot> spots = this.scene.spots();
        List<Mount> mounts = this.scene.mounts();
        this.isTold = true;
        this.beside.execute(() -> this.news.tell(spots, mounts));
    }

    /** Pages hear nothing more of this world. */
    @Override
    public void close() {
        this.isClosed = true;
        this.news.close();
    }

    /** First all players, then what they ride, as a mount shows only when all who sit on it do. */
    private final class Look implements SmallSteps.Work {

        private final PlayerSettings now;
        private final List<Player> players = PlayerWatch.this.world.getPlayers();
        private final Scene scene = new Scene();
        private final Set<Entity> seen = new HashSet<>();
        private final List<Player> riders = new ArrayList<>();
        private int nextPlayer;
        private int nextRider;
        private int go = PlayerWatch.this.steps.goes();
        /** So many players were looked at in earlier ticks, and may have hidden since. */
        private int early;

        private Look(@NotNull PlayerSettings now) {
            this.now = now;
            PlayerWatch.this.seconds = 0;
            PlayerWatch.this.mountReader.begin(now.every());
        }

        @Override
        public boolean goOn() {
            if (PlayerWatch.this.isClosed) {
                return false;
            }
            boolean isLeft = false;
            boolean hasFailed = true;
            try {
                isLeft = doStep();
                hasFailed = false;
            } finally {
                if (!isLeft) {
                    PlayerWatch.this.current = null;
                    // The next second begins anew after a failure
                    PlayerWatch.this.used = hasFailed ? null : this.now;
                    askWhilePagesWait();
                }
            }
            return isLeft;
        }

        @Override
        public void waitForNextTick() {
            noteTick();
            askWhilePagesWait();
        }

        private void noteTick() {
            if (this.go != PlayerWatch.this.steps.goes()) {
                this.go = PlayerWatch.this.steps.goes();
                this.early = this.nextPlayer;
            }
        }

        /**
         * Whoever hides or leaves does so within a second, also when this takes longer. Most looks end in the tick in which they begin, and
         * have asked everybody then. So this is only for those that do not.
         */
        private void askWhilePagesWait() {
            if (!PlayerWatch.this.isQuestionDue || PlayerWatch.this.isClosed) {
                return;
            }
            PlayerWatch.this.isQuestionDue = false;
            Scene known = PlayerWatch.this.scene;
            boolean isLess = known.keepOnly(this.players);
            isLess |= known.askAgain(this.players.subList(0, this.early), PlayerWatch.this.reader, this.now.hasFaces());
            isLess |= known.follow(this.players.subList(this.early, this.nextPlayer), this.scene);
            isLess |= known.askAgain(this.players.subList(this.nextPlayer, this.players.size()), PlayerWatch.this.reader, this.now.hasFaces());
            if (isLess && PlayerWatch.this.isTold) {
                tellPages();
            }
        }

        private boolean doStep() {
            noteTick();
            if (this.nextPlayer < this.players.size()) {
                look(this.players.get(this.nextPlayer++), this::look);
                return true;
            }
            if (this.nextRider < this.riders.size()) {
                look(this.riders.get(this.nextRider++), this::lookBelow);
                return true;
            }
            this.scene.askAgain(this.players.subList(0, this.early), PlayerWatch.this.reader, this.now.hasFaces());
            Scene before = PlayerWatch.this.scene;
            PlayerWatch.this.scene = this.scene;
            PlayerWatch.this.isQuestionDue = false;
            tell();
            this.scene.throwProblem();
            // Of those asked while pages waited
            before.throwProblem();
            return false;
        }

        /** The map shows all others also when one cannot be read. */
        private void look(@NotNull Player player, @NotNull Consumer<Player> how) {
            try {
                how.accept(player);
            } catch (RuntimeException | Error ex) {
                this.scene.cannotAsk(player, ex);
            }
        }

        private void look(@NotNull Player player) {
            Spot spot = PlayerWatch.this.reader.isHere(player) ? PlayerWatch.this.reader.read(player, this.now.hasFaces()) : null;
            if (spot == null) {
                return;
            }
            this.scene.add(spot);
            if (this.now.hasMounts() && this.now.hasPeople() && this.scene.hasInFull(spot.id()) && player.isInsideVehicle()) {
                this.riders.add(player);
            }
        }

        /** Each mount only once, however many sit on it. */
        private void lookBelow(@NotNull Player player) {
            Entity on = PlayerWatch.this.reader.isHere(player) ? player.getVehicle() : null;
            Mount mount = on != null && this.seen.add(on) ? PlayerWatch.this.mountReader.read(on, this::isInFull) : null;
            if (mount != null) {
                this.scene.add(mount, MountReader.playersOn(on));
            }
        }

        /**
         * Right now, and not only when they were read. Somebody can hide and show again before the look ends, so the last question would not
         * find that this mount was read meanwhile.
         */
        private boolean isInFull(@NotNull Player rider) {
            return this.scene.hasInFull(rider.getUniqueId()) && (this.early == 0 || PlayerWatch.this.reader.shareOf(rider) == Share.FULL);
        }
    }
}
