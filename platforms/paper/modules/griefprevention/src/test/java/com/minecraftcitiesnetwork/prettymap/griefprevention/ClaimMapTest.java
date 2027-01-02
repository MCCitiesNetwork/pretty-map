package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.PluginStandIn;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.DataStore;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.events.ClaimChangeEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimCreatedEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimDeletedEvent;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.spongepowered.configurate.ConfigurateException;

/** The claims on the map follow those of a GriefPrevention that is not there. All is read anew so seldom that nobody finds by chance what was missed. */
@Timeout(60)
class ClaimMapTest {

    private static final String SELDOM = "read-again-after: 100000000";
    /** Whatever the file of the module says, as parts are left out there. */
    private static final String WITH_PARTS = "subdivisions: true";
    private static final UUID STEVE = new UUID(1, 2);
    private static final World WORLD = StandIn.of(World.class, Map.of("getKey", NamespacedKey.minecraft("overworld"), "getName", "world", "getMaxHeight", 320));

    private final PluginStandIn server = new PluginStandIn(List.of(WORLD));
    private final List<Claim> claims = new ArrayList<>();
    /** What happens whenever somebody asks for all claims. */
    private Runnable meanwhile = () -> { };
    private ClaimMap map;

    @BeforeEach
    void start() throws ConfigurateException {
        GriefPrevention.instance = StandIn.bare(GriefPrevention.class);
        GriefPrevention.instance.dataStore = StandIn.of(DataStore.class, Map.of("getClaims", (Supplier<?>) () -> {
            this.meanwhile.run();
            return this.claims;
        }));
        this.claims.add(claim(1L, 0));
        this.map = ClaimMap.start(this.server.plugin(), settings(SELDOM, WITH_PARTS));
        this.server.tickUntil("the first claim shows", () -> shown().equals(Set.of("1")));
    }

    @AfterEach
    void stop() {
        this.map.close();
        GriefPrevention.instance = null;
        Assertions.assertEquals(List.of(), this.server.takeProblems());
    }

    private static ClaimSettings settings(String... lines) throws ConfigurateException {
        return ClaimMarkersTest.settings(new ArrayList<>(), lines);
    }

    /** Its number may be null, as GriefPrevention gives one only after it has told of a new claim. */
    private static Claim claim(Long id, int x) {
        Map<String, Object> answers = new HashMap<>(Map.of("getOwnerID", STEVE, "getLesserBoundaryCorner", new Location(WORLD, x, 60, 0),
                "getGreaterBoundaryCorner", new Location(WORLD, x + 9, 60, 9)));
        answers.put("getID", id);
        return StandIn.of(Claim.class, answers);
    }

    private Set<String> shown() {
        return this.server.layer("griefprevention.claims").in(WORLD).keySet();
    }

    /** Waits until everything was read that is asked for by now. */
    private void settle() {
        this.server.tick(100);
        int[] changes = {0};
        this.meanwhile = () -> changes[0]++;
        this.server.tick(100);
        Assertions.assertEquals(0, changes[0], "nothing is left to read");
        this.meanwhile = () -> { };
    }

    @Test
    void whatCouldNotBeReadIsReadAgain() {
        this.claims.set(0, claim(2L, 30));
        this.meanwhile = () -> {
            throw new StackOverflowError("neither an exception nor a class that does not fit");
        };
        this.server.tell(new ClaimDeletedEvent(this.claims.getFirst()));
        this.server.tick(30);
        Assertions.assertEquals(1, this.server.takeProblems().size());
        Assertions.assertEquals(Set.of("1"), shown(), "the map keeps what it has");
        this.meanwhile = () -> { };
        // GriefPrevention told of the other one, but nobody knows any more what was asked for
        this.server.tickUntil("all is read", () -> shown().equals(Set.of("2")));
    }

    @Test
    void whatCouldNotBeShownIsShownLater() {
        Claim other = claim(2L, 30);
        this.claims.add(other);
        this.server.layer("griefprevention.claims").setBroken(true);
        this.server.tell(new ClaimChangeEvent(other, other));
        this.server.tickUntil("it fails", () -> !this.server.takeProblems().isEmpty());
        this.server.layer("griefprevention.claims").setBroken(false);
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("1", "2")));
        this.server.takeProblems();
    }

    @Test
    void withOtherSettingsAllShowsAnew() throws ConfigurateException {
        this.map.use(settings(SELDOM, "width: 7"));
        this.server.tickUntil("another width", () -> this.server.layer("griefprevention.claims").in(WORLD).values().stream().allMatch(claim -> claim.width() == 7));
    }

    /** What was read for the settings from before must not show any more, as it may be what the owner hides now. */
    @Test
    void whatIsBeingReadForOtherSettingsNeverShows() throws ConfigurateException {
        ClaimSettings hidden = settings(SELDOM, "hide: ['world:world']");
        int[] read = {0};
        for (int i = 2; i < 12; i++) {
            Claim slow = claim((long) i, 10 * i);
            this.claims.add(StandIn.of(Claim.class, Map.of("getID", (long) i, "getOwnerID", STEVE, "getGreaterBoundaryCorner", slow.getGreaterBoundaryCorner(),
                    "getLesserBoundaryCorner", (Supplier<?>) () -> {
                        read[0]++;
                        // Longer than all steps of a tick may take together
                        LockSupport.parkNanos(1_100_000);
                        return slow.getLesserBoundaryCorner();
                    })));
        }
        this.server.tell(new ClaimChangeEvent(null, null));
        this.server.tickUntil("some claims are read", () -> read[0] > 0);
        Assertions.assertTrue(read[0] < 10, "all read in one tick");
        this.map.use(hidden);
        this.server.tickUntil("nothing shows", () -> {
            Assertions.assertTrue(Set.of("1").containsAll(shown()), () -> "shown after the change: " + shown());
            return shown().isEmpty();
        });
        for (int i = 0; i < 100; i++) {
            this.server.tick();
            Assertions.assertEquals(Set.of(), shown());
        }
    }

    @Test
    void aNewClaimWithoutANumberIsSoughtAmongAll() {
        this.claims.add(claim(2L, 30));
        this.server.tell(new ClaimCreatedEvent(claim(null, 30), null));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("1", "2")));
    }

    @Test
    void anEventThatNamesNoClaimCountsForAll() {
        this.claims.add(claim(2L, 30));
        this.server.tell(new ClaimChangeEvent(null, null));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("1", "2")));
    }

    /** Claims are read as a whole, so the number of a part says nothing. */
    @Test
    void aChangedPartMeansTheClaimThatItIsIn() throws ConfigurateException {
        Claim whole = this.claims.getFirst();
        Claim part = claim(77L, 3);
        part.parent = whole;
        whole.children.add(part);
        this.server.tell(new ClaimCreatedEvent(part, null));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("1", "1/77")));
        Marker shown = this.server.layer("griefprevention.claims").in(WORLD).get("1/77");
        Assertions.assertNotNull(shown);
        settle();
    }
}
