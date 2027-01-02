package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.PluginStandIn;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.olziedev.playerwarps.api.PlayerWarpsAPI;
import com.olziedev.playerwarps.api.events.update.PlayerWarpUpdateEvent;
import com.olziedev.playerwarps.api.events.warp.PlayerWarpCreateEvent;
import com.olziedev.playerwarps.api.warp.WLocation;
import com.olziedev.playerwarps.api.warp.WRate;
import com.olziedev.playerwarps.api.warp.WVisit;
import com.olziedev.playerwarps.api.warp.Warp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.spongepowered.configurate.ConfigurateException;

/** The warps on the map follow those of a PlayerWarps that is not there. All is read anew so seldom that nobody finds by chance what was missed. */
@Timeout(60)
class WarpMapTest {

    private static final UUID STEVE = new UUID(1, 2);
    private static final World WORLD = StandIn.of(World.class, Map.of("getKey", NamespacedKey.minecraft("overworld"), "getName", "world"));

    private final PluginStandIn server = new PluginStandIn(List.of(WORLD));
    private final List<Warp> warps = new ArrayList<>();
    private int readings;
    private boolean isBroken;
    private WarpMap map;

    @BeforeEach
    void start() throws ConfigurateException {
        usePlayerWarps(this.warps);
        this.warps.add(warp(1, "Bakery", false));
        this.map = WarpMap.start(this.server.plugin(), WarpMarkersTest.settings(new ArrayList<>(), "read-again-after: 100000000"));
        this.server.tickUntil("the first warp shows", () -> shown().equals(Set.of("Bakery")));
        this.server.tick(100);
        Assertions.assertEquals(1, this.readings, "nothing more to read until something changes");
    }

    @AfterEach
    void stop() {
        this.map.close();
        StandIn.set(PlayerWarpsAPI.class, null, "instance", null);
        Assertions.assertEquals(List.of(), this.server.takeProblems());
    }

    private void usePlayerWarps(List<Warp> warps) {
        StandIn.set(PlayerWarpsAPI.class, null, "instance", StandIn.of(PlayerWarpsAPI.class, Map.of("getConsoleUUID", new UUID(0, 0),
                "getPlayerWarps", (Supplier<?>) () -> {
                    this.readings++;
                    if (this.isBroken) {
                        throw new StackOverflowError("neither an exception nor a class that does not fit");
                    }
                    return warps;
                })));
    }

    private static Warp warp(long id, String name, boolean isLocked) {
        Map<String, Object> answers = new HashMap<>(Map.of("getID", id, "getWarpName", name, "getWarpDisplayName", name, "getUUID", STEVE, "getWarpDescription", "",
                "getWarpDate", 0L, "getFavoriteCount", 0L, "isWhitelistEnabled", false, "isWarpLocked", isLocked));
        answers.put("getWarpLocation", StandIn.of(WLocation.class, Map.of("getBukkitWorld", WORLD, "getX", 1., "getY", 2., "getZ", 3., "isLocationSafe", true)));
        answers.put("getWarpVisit", StandIn.of(WVisit.class, Map.of("getWarpVisits", 0)));
        answers.put("getWarpRate", StandIn.of(WRate.class, Map.of("getRateAverage", 0., "getPlayersRatedAmount", 0, "getRateStars", "")));
        for (String unknown : List.of("getWarpPlayer", "getWarpCost", "getWarpPassword", "getSponsorWarp", "getWarpCategory")) {
            answers.put(unknown, null);
        }
        return StandIn.of(Warp.class, answers);
    }

    private Set<String> shown() {
        return this.server.layer("playerwarps.warps").in(WORLD).values().stream().map(warp -> warp.label()).collect(Collectors.toSet());
    }

    /** PlayerWarps tells of it before it is in its database, which gives the number. */
    @Test
    void aNewWarpIsSoughtAmongAllAsItMayHaveNoNumberYet() {
        this.server.tell(new PlayerWarpCreateEvent(null, null));
        addAfterTheFirstReading(warp(2, "Pub", false));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("Bakery", "Pub")));
    }

    @Test
    void anEventWithoutAWarpCountsForAllOfThem() {
        this.server.tell(new PlayerWarpUpdateEvent(null, null));
        addAfterTheFirstReading(warp(2, "Pub", false));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("Bakery", "Pub")));
    }

    private void addAfterTheFirstReading(Warp one) {
        int before = this.readings;
        this.server.tickUntil("they are read", () -> this.readings > before);
        this.warps.add(one);
    }

    /** PlayerWarps tells of some changes before it makes them. */
    @Test
    void aChangedWarpIsReadTwice() {
        this.server.tell(new PlayerWarpUpdateEvent(this.warps.getFirst(), null));
        int before = this.readings;
        this.server.tickUntil("it is read", () -> this.readings > before);
        this.warps.set(0, warp(1, "Old Bakery", false));
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("Old Bakery")));
    }

    @Test
    void aLockedWarpIsGone() {
        this.warps.set(0, warp(1, "Bakery", true));
        this.server.tell(new PlayerWarpUpdateEvent(this.warps.getFirst(), null));
        this.server.tickUntil("nothing shows", () -> shown().isEmpty());
    }

    @Test
    void whatCouldNotBeReadIsReadAgain() {
        this.isBroken = true;
        this.server.tell(new PlayerWarpUpdateEvent(this.warps.getFirst(), null));
        int before = this.readings;
        // More often than after any change
        this.server.tickUntil("it has failed some times", () -> this.readings > before + 3);
        Assertions.assertEquals(1, this.server.takeProblems().size(), "said once");
        Assertions.assertEquals(Set.of("Bakery"), shown(), "the map keeps what it has");
        this.warps.set(0, warp(1, "Old Bakery", false));
        this.isBroken = false;
        this.server.tickUntil("it shows", () -> shown().equals(Set.of("Old Bakery")));
    }

    /** It can have other warps then, and tells of none of them. */
    @Test
    void afterAReloadOfPlayerWarpsAllWarpsAreRead() {
        List<Warp> others = List.of(warp(2, "Pub", false));
        usePlayerWarps(others);
        this.server.tickUntil("they show", () -> shown().equals(Set.of("Pub")));
        StandIn.set(PlayerWarpsAPI.class, null, "instance", null);
        this.server.tick(100);
        Assertions.assertEquals(Set.of("Pub"), shown(), "nobody knows anything while it starts");
        usePlayerWarps(this.warps);
        this.server.tickUntil("those from before show", () -> shown().equals(Set.of("Bakery")));
    }
}
