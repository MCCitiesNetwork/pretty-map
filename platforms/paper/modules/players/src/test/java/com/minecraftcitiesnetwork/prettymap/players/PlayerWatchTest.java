package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.Supplier;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What leaves the server, with stand-ins for the world and a player. */
class PlayerWatchTest {

    private static final UUID ANN = new UUID(0, 1);
    /** What the player and the world answer, by the names of the methods. */
    private final Map<String, Object> ann = new HashMap<>();
    /** How often the player was asked each of these. */
    private final Map<String, Integer> questions = new HashMap<>();
    private final Set<Object> marks = new HashSet<>();
    private final List<Player> here = new ArrayList<>();
    private final LiveFeed feed = new LiveFeed();
    private final FeedPage page = new FeedPage(this.feed);
    /** The head of somebody who sleeps in it lies to the east. */
    private final Block bed = standIn(Block.class, name -> given -> standIn(Bed.class, inBed -> also -> BlockFace.EAST));
    private MapChoices choices;
    private Player player;
    private PlayerSettings settings;
    private PlayerWatch watch;

    static <T> @NotNull T standIn(@NotNull Class<T> type, @NotNull Function<String, Function<Object[], Object>> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, given) ->
                switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == given[0];
                    case "toString" -> type.getSimpleName();
                    default -> answers.apply(method.getName()).apply(given);
                }));
    }

    @BeforeEach
    void start() {
        World world = standIn(World.class, name -> given -> switch (name) {
            case "getName" -> "world";
            case "getKey" -> NamespacedKey.minecraft("overworld");
            case "getPlayers" -> List.copyOf(this.here);
            case "hasCeiling" -> false;
            // A tree of ten blocks
            case "getHighestBlockYAt" -> given.length > 2 && given[2] == HeightMap.MOTION_BLOCKING_NO_LEAVES ? 70 : 80;
            case "getBlockAt" -> this.bed;
            default -> throw new AssertionError(name);
        });
        PersistentDataContainer notes = standIn(PersistentDataContainer.class, name -> given -> switch (name) {
            case "has" -> this.marks.contains(given[0]);
            case "set" -> this.marks.add(given[0]) ? null : null;
            case "remove" -> this.marks.remove(given[0]) ? null : null;
            default -> throw new AssertionError(name);
        });
        this.ann.putAll(Map.of("getUniqueId", ANN, "getName", "Ann", "getWorld", world, "getGameMode", GameMode.SURVIVAL,
                "isInvisible", false, "getMetadata", List.of(), "hasPermission", true, "isSneaking", false,
                "getPersistentDataContainer", notes));
        this.ann.putAll(Map.of("isInsideVehicle", false, "isGliding", false, "isFlying", true, "isInWater", true, "getPose", Pose.STANDING,
                "isOnline", true, "isConnected", true));
        stand(world, 1);
        this.player = standIn(Player.class, name -> given -> {
            Assertions.assertTrue(this.ann.containsKey(name), name);
            this.questions.merge(name, 1, Integer::sum);
            return this.ann.get(name);
        });
        this.here.add(this.player);
        this.choices = new MapChoices(standIn(Plugin.class, name -> given -> name.equals("namespace") ? "prettymap" : "PrettyMap"));
        use(Share.FULL, Share.FULL, Set.of(), 1);
        this.watch = watch(world, this.feed, this.choices, () -> this.settings, (work, ticks) -> work.run());
        this.page.heard();
    }

    /** With a map of the whole world. @param later as {@link SmallSteps} wants it */
    static @NotNull PlayerWatch watch(@NotNull World world, @NotNull LiveFeed feed, @NotNull MapChoices choices,
                                      @NotNull Supplier<PlayerSettings> settings, @NotNull ObjIntConsumer<Runnable> later) {
        SpotReader reader = new SpotReader(world, (in, x, z) -> true, new PlayerRules(choices, settings), new PlayerFaces(null));
        return new PlayerWatch(world, reader, feed, settings, new SmallSteps(later), Runnable::run);
    }

    private void stand(World world, double x) {
        this.ann.put("getLocation", new Location(world, x, 90, 0));
    }

    private void use(Share atFirst, Share atMost, Set<String> hide, int every) {
        this.settings = new PlayerSettings(false, "", atFirst, atMost, hide, false, true, false, true, every);
    }

    /** What pages hear after a second. */
    private @NotNull String hear() {
        this.watch.run();
        return String.join("", this.page.heard());
    }

    private static final String FULL = "\"Ann\",10,900,0,0,1]";
    private static final String PIN = "\"Ann\",10,710,0,0,4]";

    @Test
    void whoNeverChoseIsShownAsTheOwnerWants() {
        Assertions.assertTrue(hear().contains(FULL));
        use(Share.PIN, Share.FULL, Set.of(), 1);
        Assertions.assertTrue(hear().contains("{\"movedBy\":[0,0,-190,0,0,3]}"));
        use(Share.HIDDEN, Share.FULL, Set.of(), 1);
        Assertions.assertTrue(hear().contains("{\"all\":[]}"));
        this.choices.choose(this.player, Share.FULL);
        Assertions.assertTrue(hear().contains(FULL));
    }

    @Test
    void whoSneaksSwimsOrSleepsIsToldUnlessTheyWantOnlyAPin() {
        this.ann.put("isFlying", false);
        for (Map.Entry<Pose, String> pose : Map.of(Pose.SNEAKING, "0,5]", Pose.SWIMMING, "0,6]", Pose.SLEEPING, "90,7]").entrySet()) {
            use(Share.FULL, Share.FULL, Set.of(), 1);
            this.ann.put("getPose", pose.getKey());
            hear();
            Assertions.assertTrue(String.join("", new FeedPage(this.feed).heard()).contains("\"Ann\",10,900,0," + pose.getValue()), pose.toString());
            use(Share.FULL, Share.PIN, Set.of(), 1);
            hear();
            Assertions.assertTrue(String.join("", new FeedPage(this.feed).heard()).contains(PIN), pose.toString());
        }
    }

    /** Pages draw them as the bed lies. What `turn` is for websites has to stay, as they count on it. */
    @Test
    void whoSleepsLooksElsewhereThanTheBedLies() throws Exception {
        this.ann.putAll(Map.of("isFlying", false, "getPose", Pose.SLEEPING));
        look(200);
        CompletableFuture<JsonElement> asked = this.watch.ask();
        Assertions.assertTrue(hear().contains("\"Ann\",10,900,0,90,7]"));
        Assertions.assertTrue(asked.get(5, TimeUnit.SECONDS).toString()
                .endsWith("\"turn\":200,\"doing\":\"on-foot\",\"pose\":\"sleeping\",\"feet\":90}]"));

        look(150);
        asked = this.watch.ask();
        Assertions.assertEquals("", hear(), "pages show no difference");
        Assertions.assertTrue(asked.get(5, TimeUnit.SECONDS).toString().contains("\"turn\":150,"));

        use(Share.FULL, Share.PIN, Set.of(), 1);
        asked = this.watch.ask();
        hear();
        Assertions.assertTrue(asked.get(5, TimeUnit.SECONDS).toString().endsWith("\"z\":0.0}]"), "a pin tells nothing of it");
    }

    private void look(float turn) {
        Location at = (Location) this.ann.get("getLocation");
        this.ann.put("getLocation", new Location(at.getWorld(), at.getX(), at.getY(), at.getZ(), turn, 0));
    }

    @Test
    void nobodyGetsBeyondTheMost() {
        use(Share.FULL, Share.PIN, Set.of(), 1);
        this.choices.choose(this.player, Share.FULL);
        Assertions.assertTrue(hear().contains(PIN));
    }

    @Test
    void whoIsHiddenNeverLeavesTheServer() {
        this.choices.choose(this.player, Share.FULL);
        for (Map.Entry<String, Object> reason : Map.<String, Object>of("getGameMode", GameMode.SPECTATOR, "isInvisible", true,
                "hasPermission", false).entrySet()) {
            Object before = this.ann.put(reason.getKey(), reason.getValue());
            Assertions.assertEquals("", hear(), reason.getKey());
            this.ann.put(reason.getKey(), before);
        }
        use(Share.FULL, Share.FULL, Set.of("world:world"), 1);
        Assertions.assertEquals("", hear());
        use(Share.FULL, Share.FULL, Set.of("creative"), 1);
        Assertions.assertTrue(hear().contains("Ann"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void invisiblePlayersShowWhenTheOwnerWantsThatButNeverThoseWhoVanished() {
        this.ann.put("isInvisible", true);
        Assertions.assertEquals("", hear());
        this.settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), true, true, false, true, 1);
        Assertions.assertTrue(hear().contains(FULL));
        this.ann.put("getMetadata", List.of(standIn(MetadataValue.class, name -> given -> true)));
        Assertions.assertTrue(hear().contains("{\"all\":[]}"), "a vanish plugin hides them");
        this.ann.put("getMetadata", List.of());
        this.ann.put("getGameMode", GameMode.SPECTATOR);
        Assertions.assertEquals("", hear());
    }

    @Test
    void placesAreToldAsSeldomAsAskedFor() {
        use(Share.FULL, Share.FULL, Set.of(), 3);
        Assertions.assertTrue(hear().contains(FULL + "],\"look\":{\"every\":3}"));
        stand((World) this.ann.get("getWorld"), 2);
        Assertions.assertEquals("", hear());
        Assertions.assertEquals("", hear());
        Assertions.assertTrue(hear().contains("{\"movedBy\":[0,10,"));
    }

    @Test
    void hidingNeverWaits() {
        use(Share.FULL, Share.FULL, Set.of(), 10);
        hear();
        this.choices.choose(this.player, Share.PIN);
        Assertions.assertTrue(hear().contains("{\"movedBy\":[0,0,-190,0,0,3]}"));
        this.choices.choose(this.player, Share.HIDDEN);
        Assertions.assertTrue(hear().contains("{\"all\":[]"));
        this.choices.choose(this.player, Share.FULL);
        use(Share.FULL, Share.FULL, Set.of(), 9);
        Assertions.assertTrue(hear().contains(FULL));
        this.here.clear();
        Assertions.assertTrue(hear().contains("{\"all\":[]"));
    }

    /** Whoever leaves while places are told seldom is still in the list of the last look, and may be anywhere. */
    @Test
    void whoIsInAnotherWorldIsForgottenWithinASecond() {
        use(Share.FULL, Share.FULL, Set.of(), 10);
        hear();
        Assertions.assertEquals("", hear());
        this.ann.put("getWorld", standIn(World.class, name -> given -> name));
        Assertions.assertTrue(hear().contains("{\"all\":[]"));
    }

    @Test
    void afterAMistakeTheNextSecondBeginsAnew() {
        use(Share.FULL, Share.FULL, Set.of(), 10);
        Object name = this.ann.remove("getName");
        Assertions.assertThrows(IllegalStateException.class, this::hear);
        this.ann.put("getName", name);
        Assertions.assertTrue(hear().contains(FULL));
    }

    /** The page would not draw them there, but whoever reads along would know where they are. */
    @Test
    void whoIsWhereNothingIsDrawnIsNotTold() {
        World world = (World) this.ann.get("getWorld");
        SpotReader reader = new SpotReader(world, (in, x, z) -> x < 100, new PlayerRules(this.choices, () -> this.settings), new PlayerFaces(null));
        this.watch = new PlayerWatch(world, reader, this.feed, () -> this.settings, new SmallSteps((work, ticks) -> work.run()), Runnable::run);
        Assertions.assertTrue(hear().contains(FULL));
        stand(world, 100);
        Assertions.assertTrue(hear().contains("{\"all\":[]}"));
    }

    @Test
    void whoHidesIsGoneAlsoWhenTheLookFails() {
        Assertions.assertTrue(hear().contains(FULL));
        this.here.addFirst(standIn(Player.class, name -> given -> switch (name) {
            case "getUniqueId" -> new UUID(0, 2);
            default -> throw new IllegalStateException("Nobody can read this one");
        }));
        this.choices.choose(this.player, Share.HIDDEN);
        Assertions.assertThrows(IllegalStateException.class, this::hear);
        Assertions.assertTrue(String.join("", this.page.heard()).contains("{\"all\":[]"));
    }

    @Test
    void nobodyIsAskedTwiceWhenALookEndsInItsTick() {
        hear();
        this.questions.clear();
        hear();
        Assertions.assertEquals(1, this.questions.get("hasPermission"));
    }

    @Test
    void aChangedLookIsToldToOpenPagesAndToThoseThatCome() {
        hear();
        this.settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), false, false, true, true, 1);
        String look = "\"look\":{\"people\":false,\"names\":\"always\"}";
        Assertions.assertTrue(hear().contains(FULL + "]," + look));
        Assertions.assertEquals("", hear());
        Assertions.assertTrue(String.join("", new FeedPage(this.feed).heard()).contains(look));
        this.settings = new PlayerSettings(false, "", Share.FULL, Share.FULL, Set.of(), false, true, false, true, 1);
        Assertions.assertTrue(hear().contains(FULL + "]}"));
    }
}
