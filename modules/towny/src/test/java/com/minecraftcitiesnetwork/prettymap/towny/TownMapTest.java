package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.prettymap.PluginStandIn;
import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.palmergames.bukkit.config.CommentedConfiguration;
import com.palmergames.bukkit.towny.TownySettings;
import com.palmergames.bukkit.towny.TownyUniverse;
import com.palmergames.bukkit.towny.event.TownyLoadedDatabaseEvent;
import com.palmergames.bukkit.towny.object.Resident;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownyWorld;
import com.palmergames.bukkit.towny.object.WorldCoord;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.spongepowered.configurate.ConfigurateException;

/** The towns on the map follow those of a Towny that is not there. All is read anew so seldom that nobody finds by chance what was missed. */
@Timeout(60)
class TownMapTest {

    private static final World WORLD = StandIn.of(World.class, Map.of("getKey", NamespacedKey.minecraft("overworld"), "getName", "world"));
    private static final UUID OAKFORD = new UUID(1, 1);

    private final PluginStandIn server = new PluginStandIn(List.of(WORLD));
    private final Map<String, Town> towns = new HashMap<>() {
        @Override
        public Collection<Town> values() {
            TownMapTest.this.readings++;
            if (TownMapTest.this.isBroken) {
                throw new StackOverflowError("neither an exception nor a class that does not fit");
            }
            return super.values();
        }
    };
    private int readings;
    private boolean isBroken;
    private TownMap map;

    @BeforeEach
    void start() throws ConfigurateException {
        TownyUniverse universe = StandIn.bare(TownyUniverse.class);
        StandIn.set(TownyUniverse.class, universe, "townNameMap", this.towns);
        StandIn.set(TownyUniverse.class, universe, "nationNameMap", Map.of());
        StandIn.set(TownyUniverse.class, null, "instance", universe);
        // An empty one, so all is as usual
        StandIn.set(TownySettings.class, null, "config", new CommentedConfiguration(Path.of("nowhere")));
        this.towns.put("oakford", town("Oakford", 3));
        this.map = TownMap.start(this.server.plugin(), TownMarkersTest.settings(new ArrayList<>(), "read-again-after: 100000000", "residents: true",
                "texts: {town-details: ['{names}']}"));
        this.server.tickUntil("the town shows", () -> details().equals("Steve0, Steve1, Steve2"));
    }

    @AfterEach
    void stop() {
        this.map.close();
        StandIn.set(TownyUniverse.class, null, "instance", null);
        StandIn.set(TownySettings.class, null, "config", null);
        Assertions.assertEquals(List.of(), this.server.takeProblems());
    }

    private static Town town(String name, int residents) {
        List<Resident> people = IntStream.range(0, residents).mapToObj(number -> StandIn.of(Resident.class, Map.of("isNPC", false, "getName", "Steve" + number, "hashCode", number))).toList();
        WorldCoord place = new WorldCoord("world", 1, 2);
        Map<String, Object> block = new HashMap<>(Map.of("isOutpost", false, "getPlotPrice", -1., "getTypeName", "default"));
        block.put("getPlotObjectGroup", null);
        Map<String, Object> answers = new HashMap<>(Map.of("getUUID", OAKFORD, "getName", name, "getResidents", people, "getNumResidents", residents,
                "getAlliesUUIDs", List.of(), "getEnemiesUUIDs", List.of(), "getBoard", "", "getMapColorHexCode", "112233", "getRegistered", 0L,
                "getTownBlockMap", new ConcurrentHashMap<>(Map.of(place, StandIn.of(TownBlock.class, block)))));
        answers.put("hashCode", 0);
        answers.put("getHomeblockWorld", StandIn.of(TownyWorld.class, Map.of("isForcePVP", false, "isForceFire", false, "isForceTownMobs", false, "isForceExpl", false)));
        for (String no : List.of("isRuined", "isCapital", "isOpen", "isNeutral", "isAdminDisabledPVP", "isPVP", "isFire", "hasMobs", "isAdminEnabledMobs",
                "isExplosion", "isTaxPercentage")) {
            answers.put(no, false);
        }
        for (String unknown : List.of("getNationOrNull", "getMayor", "getFounder")) {
            answers.put(unknown, null);
        }
        return StandIn.of(Town.class, answers);
    }

    private String details() {
        var town = this.server.layer("towny.towns").in(WORLD).get(OAKFORD.toString());
        return town == null ? "" : town.detail();
    }

    @Test
    void whatCouldNotBeReadIsReadAgain() {
        this.isBroken = true;
        this.server.tell(new TownyLoadedDatabaseEvent());
        int before = this.readings;
        // More often than after any change
        this.server.tickUntil("it has failed some times", () -> this.readings > before + 3);
        Assertions.assertEquals(1, this.server.takeProblems().size(), "said once");
        Assertions.assertEquals("Steve0, Steve1, Steve2", details(), "the map keeps what it has");
        this.towns.put("oakford", town("Oakford", 1));
        this.isBroken = false;
        this.server.tickUntil("it shows", () -> details().equals("Steve0"));
    }

    /** Those of a large town are read in more than one step. A card names the first twenty of them by the alphabet. */
    @Test
    void allResidentsOfALargeTownAreThere() {
        this.towns.put("oakford", town("Oakford", 120));
        this.server.tell(new TownyLoadedDatabaseEvent());
        this.server.tickUntil("it shows", () -> details().contains("Steve0,") && details().contains("Steve109"));
    }
}
