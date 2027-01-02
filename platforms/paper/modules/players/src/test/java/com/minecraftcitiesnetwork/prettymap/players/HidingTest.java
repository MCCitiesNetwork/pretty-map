package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.steps.Ticks;
import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Boat;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whoever hides is gone within a second, and nobody hears where they went since, on a server where each look takes some ticks, or more
 * than a second. Ann sits on Ben, who sits in a boat, and all of them move on with each tick.
 */
@Timeout(60)
class HidingTest {

    private static final int SECOND = 20;
    private static final int END = 8 * SECOND;
    /** So that each answer has come by the end. */
    private static final int LAST_ASKED = 6 * SECOND;
    /** So many works of other modules, and a world with very many players. */
    private static final int WITH_ANOTHER_WORLD = 10;
    /** So few that Ann can have each place in the list at each tick. */
    private static final int FEW = 5;
    /** What it takes to read one player. */
    private static final long SLOW = Ticks.WORK * 2 / 5;
    private static final int TENTHS = 10;
    /** Where Ann and the boat are in tick 0. The place of each tells when somebody looked there. */
    private static final int ANN = 1000;
    private static final int BOAT = 2000;
    private static final Pattern ANN_IN_FULL = Pattern.compile("\"Ann\",(\\d+),900,");
    private static final Pattern BOAT_ANYWHERE = Pattern.compile("\"boat-oak\",(\\d+),");
    private static final Pattern ANN_FOR_WEBSITES = Pattern.compile("\"name\":\"Ann\",\"x\":([0-9.]+),[^}]*\"turn\"");

    private enum Way {
        SPECTATOR, CHOICE, PIN, LEAVE
    }

    private final Ticks ticks = new Ticks();
    private final LiveFeed feed = new LiveFeed();
    private final List<Player> here = new ArrayList<>();
    private final Set<Object> marks = new HashSet<>();
    private final World world = PlayerWatchTest.standIn(World.class, name -> given -> switch (name) {
        case "getName" -> "world";
        case "getKey" -> NamespacedKey.minecraft("overworld");
        case "getPlayers" -> List.copyOf(this.here);
        case "hasCeiling" -> false;
        case "getHighestBlockYAt" -> 70;
        default -> throw new AssertionError(name);
    });
    private final Boat boat = PlayerWatchTest.standIn(Boat.class, name -> given -> switch (name) {
        case "isInsideVehicle", "isInvisible" -> false;
        case "isVisibleByDefault" -> true;
        case "getEntityId" -> 7;
        case "getType" -> EntityType.OAK_BOAT;
        case "getPassengers" -> List.of(this.ben);
        case "getLocation" -> new Location(this.world, BOAT + this.tick, 63, 0);
        default -> throw new AssertionError(name);
    });
    private final Player ann = player("Ann", new UUID(0, 1));
    private final Player ben = player("Ben", new UUID(0, 2));
    private final MapChoices choices = new MapChoices(PlayerWatchTest.standIn(Plugin.class,
            name -> given -> name.equals("namespace") ? "prettymap" : "PrettyMap"));
    private int tick;
    private Way hidden;

    private @NotNull Player player(@NotNull String as, @NotNull UUID id) {
        boolean isAnn = as.equals("Ann");
        boolean isBen = as.equals("Ben");
        PersistentDataContainer notes = PlayerWatchTest.standIn(PersistentDataContainer.class, name -> given -> switch (name) {
            case "has" -> isAnn && this.marks.contains(given[0]);
            case "set" -> this.marks.add(given[0]) ? null : null;
            case "remove" -> this.marks.remove(given[0]) ? null : null;
            default -> throw new AssertionError(name);
        });
        return PlayerWatchTest.standIn(Player.class, name -> given -> switch (name) {
            case "getUniqueId" -> id;
            case "getName" -> as;
            case "getWorld" -> this.world;
            case "getGameMode" -> isAnn && this.hidden == Way.SPECTATOR ? GameMode.SPECTATOR : GameMode.SURVIVAL;
            case "isOnline", "isConnected" -> !isAnn || this.hidden != Way.LEAVE;
            case "getMetadata" -> List.of();
            case "hasPermission" -> true;
            case "getPersistentDataContainer" -> notes;
            case "isInvisible", "isSneaking", "isGliding", "isFlying", "isInWater" -> false;
            case "isInsideVehicle" -> isAnn || isBen;
            case "getVehicle" -> isAnn ? this.ben : isBen ? this.boat : null;
            case "getPassengers" -> isBen ? List.of(this.ann) : List.of();
            case "getPose" -> {
                this.ticks.take(SLOW);
                yield Pose.STANDING;
            }
            case "getLocation" -> new Location(this.world, isAnn ? ANN + this.tick : 0, 90, 0);
            // Nobody draws a player that somebody rides
            case "getType" -> EntityType.PLAYER;
            case "isVisibleByDefault" -> true;
            case "getAttribute" -> null;
            case "getEntityId" -> 1;
            default -> throw new AssertionError(name);
        });
    }

    private void hide(@NotNull Way way) {
        this.hidden = way;
        switch (way) {
            case CHOICE -> this.choices.choose(this.ann, Share.HIDDEN);
            case PIN -> this.choices.choose(this.ann, Share.PIN);
            case LEAVE -> this.here.remove(this.ann);
            case SPECTATOR -> { }
        }
    }

    static @NotNull Stream<Arguments> cases() {
        return Arrays.stream(Way.values()).flatMap(way -> Stream.of(1, 10).flatMap(every -> Stream.of(0, 6, WITH_ANOTHER_WORLD).flatMap(
                busy -> Stream.of(FEW, 50).map(players -> Arguments.of(way, every, busy, players)))));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void whoHidesIsGoneWithinASecondAndNobodyHearsWhereTheyWent(@NotNull Way way, int every, int busy, int players) throws Exception {
        for (int at = 2 * SECOND; at < 3 * SECOND; at++) {
            if (players == FEW) {
                // Early or late in a look, or right where a tick ends
                for (int place = 0; place < FEW; place++) {
                    new HidingTest().check(way, every, busy, players, at, place);
                }
            } else {
                if (busy != WITH_ANOTHER_WORLD) {
                    // With one the first look has not even ended then
                    new HidingTest().check(way, every, busy, players, at, at % players);
                }
                // In the middle of a look that goes on in the next second, after she was read
                new HidingTest().check(way, every, busy, players, at + 2 * SECOND, at - 2 * SECOND);
            }
        }
    }

    private void check(@NotNull Way way, int every, int busy, int players, int at, int place) throws Exception {
        this.here.add(this.ben);
        for (int i = 2; i < players; i++) {
            this.here.add(player("P" + i, new UUID(1, i)));
        }
        this.here.add(place, this.ann);
        PlayerSettings settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), false, true, false, true, every);
        SmallSteps steps = this.ticks.steps();
        SpotReader reader = new SpotReader(this.world, (in, x, z) -> true, new PlayerRules(this.choices, () -> settings), new PlayerFaces(null));
        PlayerWatch watch = new PlayerWatch(this.world, reader, this.feed, () -> settings, steps, Runnable::run);
        FeedPage page = new FeedPage(this.feed);
        for (int i = 0; i < busy; i++) {
            steps.begin(() -> {
                this.ticks.take(Ticks.WORK / 100);
                return true;
            });
        }
        if (busy == WITH_ANOTHER_WORLD) {
            // Every other tick it leaves no time at all
            steps.beginFirst(() -> {
                this.ticks.take(Ticks.WORK / 2);
                return true;
            });
        }
        List<CompletableFuture<?>> before = new ArrayList<>();
        List<CompletableFuture<?>> after = new ArrayList<>();
        boolean hasShown = false;
        for (this.tick = 0; this.tick < END; this.tick++) {
            if (this.tick == at) {
                hide(way);
            }
            if (this.tick % SECOND == 0) {
                this.ticks.plan(watch, 0);
                if (this.tick < LAST_ASKED) {
                    (this.tick < at ? before : after).add(watch.ask());
                }
            }
            this.ticks.pass();
            page.heard();
            String now = String.join("", new FeedPage(this.feed).heard());
            for (Matcher told : List.of(ANN_IN_FULL.matcher(now), BOAT_ANYWHERE.matcher(now))) {
                if (told.find()) {
                    Assertions.assertTrue(this.tick < at + SECOND, "still there after a second: " + now);
                    int seen = Integer.parseInt(told.group(1)) / TENTHS % ANN;
                    Assertions.assertTrue(seen < at, "hidden at " + at + " and seen at " + seen);
                    hasShown = true;
                }
            }
        }
        Assertions.assertTrue(hasShown, "Otherwise this says nothing");
        for (CompletableFuture<?> answer : before) {
            Matcher told = ANN_FOR_WEBSITES.matcher(answer.get(5, TimeUnit.SECONDS).toString());
            Assertions.assertTrue(!told.find() || Double.parseDouble(told.group(1)) < ANN + at);
        }
        for (CompletableFuture<?> answer : after) {
            String told = answer.get(5, TimeUnit.SECONDS).toString();
            Assertions.assertFalse(ANN_FOR_WEBSITES.matcher(told).find() || told.contains("\"mount\""), told);
        }
    }
}
