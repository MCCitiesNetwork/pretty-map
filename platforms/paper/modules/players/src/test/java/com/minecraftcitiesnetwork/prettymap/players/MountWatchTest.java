package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** A mount gives away who else sits on it, so it leaves the server only when everybody on it may be seen. With stand-ins for all of them. */
@Timeout(20)
class MountWatchTest {

    /** As many as the largest mount carries. For who may be seen the kind of mount makes no difference. */
    private static final int SEATS = 4;
    /** More than all steps of one tick may take, in nanoseconds. */
    private static final long LONG = 1_100_000;

    private final LiveFeed feed = new LiveFeed();
    private final FeedPage page = new FeedPage(this.feed);
    private final List<Player> here = new ArrayList<>();
    /** What each player answers, by the names of the methods. */
    private final List<Map<String, Object>> answers = new ArrayList<>();
    private final Map<String, Object> boat = new HashMap<>();
    private World world;
    private Entity mount;
    private MapChoices choices;
    private PlayerSettings settings;
    private PlayerWatch watch;
    private boolean slow;

    @BeforeEach
    void start() {
        this.world = PlayerWatchTest.standIn(World.class, name -> given -> switch (name) {
            case "getName" -> "world";
            case "getKey" -> NamespacedKey.minecraft("overworld");
            case "getPlayers" -> List.copyOf(this.here);
            case "hasCeiling" -> false;
            case "getHighestBlockYAt" -> 70;
            default -> throw new AssertionError(name);
        });
        this.mount = PlayerWatchTest.standIn(Boat.class, name -> given -> answer(this.boat, name));
        this.choices = new MapChoices(PlayerWatchTest.standIn(Plugin.class, name -> given -> name.equals("namespace") ? "prettymap" : "PrettyMap"));
        for (int i = 0; i < SEATS; i++) {
            this.here.add(player(i));
        }
        this.boat.putAll(Map.of("isInsideVehicle", false, "isInvisible", false, "isVisibleByDefault", true, "getEntityId", 7,
                "getType", EntityType.OAK_BOAT, "getPassengers", List.copyOf(this.here), "getLocation", new Location(this.world, 1, 63, 2, 45, 0)));
        use(true, true);
        this.watch = PlayerWatchTest.watch(this.world, this.feed, this.choices, () -> this.settings, (work, ticks) -> work.run());
        this.page.heard();
    }

    private static Object answer(@NotNull Map<String, Object> answers, @NotNull String name) {
        Assertions.assertTrue(answers.containsKey(name), name);
        return answers.get(name);
    }

    private @NotNull Player player(int seat) {
        Set<Object> marks = new HashSet<>();
        PersistentDataContainer notes = PlayerWatchTest.standIn(PersistentDataContainer.class, name -> given -> switch (name) {
            case "has" -> marks.contains(given[0]);
            case "set" -> marks.add(given[0]) ? null : null;
            case "remove" -> marks.remove(given[0]) ? null : null;
            default -> throw new AssertionError(name);
        });
        Map<String, Object> answers = new HashMap<>(Map.of("getUniqueId", new UUID(0, seat), "getName", "P" + seat, "getWorld", this.world,
                "getGameMode", GameMode.SURVIVAL, "isInvisible", false, "getMetadata", List.of(), "hasPermission", true, "isSneaking", false,
                "getPersistentDataContainer", notes, "getPassengers", List.of()));
        answers.putAll(Map.of("isInsideVehicle", true, "getVehicle", this.mount, "isGliding", false, "isFlying", false, "isInWater", false, "getPose", Pose.STANDING,
                "getLocation", new Location(this.world, seat, 63, 2), "isOnline", true, "isConnected", true));
        this.answers.add(answers);
        return PlayerWatchTest.standIn(Player.class, name -> given -> {
            for (long end = System.nanoTime() + LONG; this.slow && System.nanoTime() < end;) {
                Thread.onSpinWait();
            }
            return answer(answers, name);
        });
    }

    private void use(boolean hasPeople, boolean hasMounts) {
        this.settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), false, hasPeople, false, hasMounts, 1);
    }

    private void useSeldom() {
        this.settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), false, true, false, true, 10);
    }

    /** What open pages hear after a second. */
    private @NotNull String hear() {
        this.watch.run();
        return String.join("", this.page.heard());
    }

    /** What a page hears that opens now. */
    private @NotNull String newPage() {
        return String.join("", new FeedPage(this.feed).heard());
    }

    /** What websites get. */
    private @NotNull String website() throws Exception {
        CompletableFuture<?> asked = this.watch.ask();
        this.watch.run();
        return asked.get(5, TimeUnit.SECONDS).toString();
    }

    private static final String TOLD = "\"mounts\":[[7,\"boat\",\"boat-oak\",10,630,20,45,0,0,1,1,2,2,3,3,4]]";

    private void assertTold() throws Exception {
        hear();
        Assertions.assertTrue(newPage().contains(TOLD), newPage());
        Assertions.assertEquals(SEATS, website().split("\"mount\":\"boat\"", -1).length - 1);
    }

    private void assertUntold(@NotNull String why) throws Exception {
        String heard = hear();
        Assertions.assertFalse(heard.contains("mountsBy") || heard.contains("[7,"), why + heard);
        Assertions.assertTrue(heard.contains("\"mounts\":[]") || heard.contains("\"all\""), why + " and open pages have to forget it: " + heard);
        Assertions.assertFalse(newPage().contains("mounts"), why + newPage());
        Assertions.assertFalse(website().contains("\"mount\""), why + website());
    }

    @Test
    @SuppressWarnings("deprecation")
    void aMountIsToldOnlyWhileAllOnItShowInFull() throws Exception {
        Map<String, Map.Entry<String, Object>> reasons = Map.of("spectator", Map.entry("getGameMode", GameMode.SPECTATOR),
                "invisible", Map.entry("isInvisible", true), "without the permission", Map.entry("hasPermission", false),
                "vanished", Map.entry("getMetadata", List.of(PlayerWatchTest.standIn(MetadataValue.class, name -> given -> true))));
        for (int seat = 0; seat < SEATS; seat++) {
            Map<String, Object> rider = this.answers.get(seat);
            for (Map.Entry<String, Map.Entry<String, Object>> reason : reasons.entrySet()) {
                assertTold();
                Object before = rider.put(reason.getValue().getKey(), reason.getValue().getValue());
                assertUntold(reason.getKey() + " in seat " + seat + " ");
                rider.put(reason.getValue().getKey(), before);
            }
            for (Share share : List.of(Share.PIN, Share.HIDDEN)) {
                assertTold();
                this.choices.choose(this.here.get(seat), share);
                assertUntold(share + " in seat " + seat + " ");
                this.choices.choose(this.here.get(seat), Share.FULL);
            }
        }
        assertTold();
    }

    @Test
    void whoSitsOnSomebodyElseCountsAsWell() throws Exception {
        assertTold();
        Player top = this.here.get(3);
        this.boat.put("getPassengers", List.of(this.here.get(0), this.here.get(1), this.here.get(2)));
        this.answers.get(0).put("getPassengers", List.of(top));
        this.choices.choose(top, Share.HIDDEN);
        assertUntold("hidden on somebody's shoulders ");
        this.choices.choose(top, Share.FULL);
        hear();
        Assertions.assertTrue(newPage().contains("\"boat-oak\",10,630,20,45,0,0,1,1,2,2,3]]"), newPage());
    }

    /** Somebody in another world or who has just left may still be in a seat for a moment. */
    @Test
    void aRiderWhomTheWorldDoesNotKnowHidesItToo() throws Exception {
        assertTold();
        this.here.remove(2);
        assertUntold("unknown ");
    }

    @Test
    void whatCannotBeSeenInTheGameIsNeverTold() throws Exception {
        for (Map.Entry<String, Object> reason : Map.<String, Object>of("isInvisible", true, "isVisibleByDefault", false,
                "isInsideVehicle", true, "getType", EntityType.ARMOR_STAND).entrySet()) {
            assertTold();
            Object before = this.boat.put(reason.getKey(), reason.getValue());
            assertUntold(reason.getKey() + " ");
            this.boat.put(reason.getKey(), before);
        }
        assertTold();
    }

    /** Reading that takes longest, so it may come some seconds later. */
    @Test
    void anotherLookIsToldWithinSeconds() throws Exception {
        assertTold();
        this.boat.put("getType", EntityType.BIRCH_BOAT);
        StringBuilder heard = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            heard.append(hear());
        }
        Assertions.assertTrue(heard.toString().contains("{\"movedBy\":[],\"mounts\":[[7,\"boat\",\"boat-birch\","), heard.toString());
    }

    @Test
    void withoutTheSettingOpenPagesForgetThemAndWithItTheyComeBack() throws Exception {
        assertTold();
        use(true, false);
        assertUntold("mounts: false ");
        use(true, true);
        assertTold();
        use(false, true);
        assertUntold("people: false ");
    }

    /** On a server so slow that each tick has time for one step only. */
    private void startSlowly(@NotNull Deque<Runnable> ticks) {
        this.watch.close();
        this.slow = true;
        this.watch = PlayerWatchTest.watch(this.world, this.feed, this.choices, () -> this.settings, (work, after) -> ticks.add(work));
        this.page.heard();
        this.watch.run();
    }

    @Test
    void manyPlayersAreReadOverSomeTicksAndToldTogether() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        int passed = 0;
        String heard = "";
        while (!ticks.isEmpty()) {
            Assertions.assertEquals("", heard, "told before all were read");
            // Another second passes meanwhile, and nothing begins twice
            this.watch.run();
            Assertions.assertEquals(1, ticks.size());
            ticks.poll().run();
            passed++;
            heard = String.join("", this.page.heard());
        }
        Assertions.assertTrue(passed > SEATS, "ticks: " + passed);
        Assertions.assertTrue(heard.contains("P0") && heard.contains("P3") && heard.contains(TOLD), heard);
    }

    /** The boat is read after the players, and whoever sits there by then may be somebody whom nobody may know of. */
    @Test
    void whoHidesWhileALookGoesOnIsNotGivenAwayByTheMount() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        ticks.poll().run();
        this.choices.choose(this.here.get(2), Share.HIDDEN);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        String heard = String.join("", this.page.heard());
        Assertions.assertTrue(heard.contains("P0") && !heard.contains("P2") && !heard.contains("mounts"), heard);
    }

    /** Early in the look the map may show them, and also at its end. What was read in between tells where they went meanwhile. */
    @Test
    void whoHidesForAMomentWhileALookGoesOnIsNotGivenAwayByTheMount() {
        int ends = 2;
        for (int hides = 1; hides < ends; hides++) {
            for (int shows = hides + 1; shows <= ends; shows++) {
                Deque<Runnable> ticks = new ArrayDeque<>();
                startSlowly(ticks);
                int passed = 1;
                for (; !ticks.isEmpty(); passed++) {
                    if (passed == hides || passed == shows) {
                        boolean isHidden = passed == hides;
                        this.choices.choose(this.here.get(2), isHidden ? Share.HIDDEN : Share.FULL);
                        this.boat.put("getLocation", new Location(this.world, isHidden ? 999 : 1, 63, 2));
                    }
                    ticks.poll().run();
                    Assertions.assertFalse(newPage().contains("9990"), "hidden before tick " + hides + " and back before tick " + shows + ": " + newPage());
                }
                ends = passed - 1;
                this.choices.choose(this.here.get(2), Share.FULL);
                this.boat.put("getLocation", new Location(this.world, 1, 63, 2));
            }
        }
        Assertions.assertTrue(ends > 2 * SEATS, "ticks: " + ends);
    }

    /** The server goes by the id, so it says that the one from before is online, too. That one still knows where they left. */
    @Test
    void whoQuitsAndIsBackHiddenWhileALookGoesOnIsNotTold() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        ticks.poll().run();
        ticks.poll().run();
        ticks.poll().run();
        this.boat.put("getPassengers", List.of(this.here.get(0), this.here.get(1), this.here.get(3)));
        this.answers.get(2).putAll(Map.of("isConnected", false, "isInsideVehicle", false));
        this.here.set(2, player(2));
        this.answers.getLast().put("getGameMode", GameMode.SPECTATOR);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        String heard = String.join("", this.page.heard());
        Assertions.assertTrue(heard.contains("P0") && !heard.contains("P2"), heard);
    }

    /** Nobody is told of it then, and whoever opens the map before the next look ends would hear what the last page knew. */
    @Test
    void whoHidesWhileNoPageIsOpenIsUnknownToTheNextOne() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        Assertions.assertTrue(String.join("", this.page.heard()).contains("P2"));
        this.watch.run();
        ticks.poll().run();
        this.page.close();
        this.choices.choose(this.here.get(2), Share.HIDDEN);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        String heard = newPage();
        Assertions.assertFalse(heard.contains("P2") || heard.contains("mounts"), heard);
    }

    @Test
    void whoHidesIsGoneWithTheMountAlsoWhenAskingSomebodyElseFails() {
        useSeldom();
        hear();
        Assertions.assertTrue(newPage().contains(TOLD), newPage());
        this.choices.choose(this.here.getFirst(), Share.HIDDEN);
        this.answers.get(1).remove("getGameMode");
        this.choices.choose(this.here.getLast(), Share.HIDDEN);
        Assertions.assertThrows(IllegalStateException.class, this.watch::run);
        String heard = String.join("", this.page.heard());
        // Nobody knows whether the second one may still be shown
        Assertions.assertTrue(heard.contains("\"all\"") && heard.contains("P2") && !heard.contains("mounts"), heard);
        Assertions.assertFalse(heard.contains("P0") || heard.contains("P1") || heard.contains("P3"), heard);
    }

    @Test
    void onePlayerWhoCannotBeReadHoldsUpNobodyElse() {
        hear();
        Object mode = this.answers.get(1).remove("getGameMode");
        this.answers.get(2).put("getLocation", new Location(this.world, 50, 63, 2));
        Assertions.assertThrows(IllegalStateException.class, this.watch::run);
        String told = newPage();
        Assertions.assertTrue(told.contains("\"P0\"") && told.contains("\"P2\",500,") && !told.contains("P1") && !told.contains("mounts"), told);
        this.answers.get(1).put("getGameMode", mode);
        hear();
        Assertions.assertTrue(newPage().contains("P1") && newPage().contains("mounts"), newPage());
    }

    /** Nobody would hear of it otherwise, as the next question may be answered. */
    @Test
    void whatFailsWhilePagesWaitComesToTheLog() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        this.watch.run();
        ticks.poll().run();
        this.watch.run();
        Object mode = this.answers.getLast().remove("getGameMode");
        ticks.poll().run();
        this.answers.getLast().put("getGameMode", mode);
        Assertions.assertFalse(newPage().contains("P3"), newPage());
        Assertions.assertThrows(IllegalStateException.class, () -> {
            while (!ticks.isEmpty()) {
                ticks.poll().run();
            }
        });
        Assertions.assertTrue(newPage().contains("P3"), newPage());
    }

    @Test
    void nothingIsToldAfterTheEnd() {
        Deque<Runnable> ticks = new ArrayDeque<>();
        startSlowly(ticks);
        ticks.poll().run();
        this.watch.close();
        this.feed.forget(PlayerNews.PART);
        // Nobody is even asked any more
        this.answers.forEach(Map::clear);
        while (!ticks.isEmpty()) {
            ticks.poll().run();
        }
        Assertions.assertEquals("", String.join("", this.page.heard()));
        Assertions.assertFalse(newPage().contains(PlayerNews.PART), newPage());
    }
}
