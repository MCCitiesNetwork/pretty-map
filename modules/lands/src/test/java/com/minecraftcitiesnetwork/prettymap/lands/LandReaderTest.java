package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.StandIn;
import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import me.angeschossen.lands.api.flags.type.Flags;
import me.angeschossen.lands.api.flags.type.NaturalFlag;
import me.angeschossen.lands.api.flags.type.RoleFlag;
import me.angeschossen.lands.api.land.Area;
import me.angeschossen.lands.api.land.ChunkCoordinate;
import me.angeschossen.lands.api.land.Container;
import me.angeschossen.lands.api.land.Land;
import me.angeschossen.lands.api.land.LandCategory;
import me.angeschossen.lands.api.land.LandWorld;
import me.angeschossen.lands.api.land.enums.LandType;
import me.angeschossen.lands.api.levels.Level;
import me.angeschossen.lands.api.nation.Nation;
import me.angeschossen.lands.api.role.Role;
import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;

/** What is read of Lands, with stand-ins that fail when they are asked for anything that nobody is to be told. */
class LandReaderTest {

    private static final UUID STEVE = new UUID(1, 1);
    private static final UUID ZOE = new UUID(3, 3);
    private static final Set<String> WORLDS = Set.of("world");
    private static final RoleFlag TELEPORT = StandIn.of(RoleFlag.class, Map.of());
    private static final RoleFlag ENTER = StandIn.of(RoleFlag.class, Map.of());
    /** A place alone does not keep its world. */
    private static final World OVERWORLD = StandIn.of(World.class, Map.of("getName", "world"));
    private static final Location SPAWN = new Location(OVERWORLD, 5.5, 70, 6.5);

    private final Map<String, Object> land = new HashMap<>();
    private Area whereTheSpawnIs = area(true);

    @BeforeEach
    void makeALand() {
        Flags.SPAWN_TELEPORT = TELEPORT;
        Flags.LAND_ENTER = ENTER;
        this.land.putAll(Map.of("getULID", id("01HZY3V5R8QK2M4N6P7S9T0VWX"), "getName", "§aOak &lford", "getColorName", "Oak ford", "getWebMapFillColor", 0xFF112233,
                "getOwnerUID", STEVE, "getPlayersAmount", 3, "getCreationTime", 5L, "getLevel", StandIn.of(Level.class, Map.of("getName", "&6Village")),
                "getLandType", LandType.LAND, "getDefaultArea", area(true)));
        this.land.put("getNation", null);
        this.land.put("getTag", "OAK");
        this.land.put("getTitleMessage", "<gray>Home of &lold trees");
        this.land.put("getIcon", null);
        this.land.put("getCategory", null);
        this.land.put("getSpawn", SPAWN);
        this.land.put("getContainers", List.of(container("world", List.of(chunk(1, -2), chunk(0, 0))), container("hidden", null)));
        this.land.put("hasUnlock", true);
    }

    @AfterEach
    void forgetTheFlags() {
        Flags.SPAWN_TELEPORT = null;
        Flags.LAND_ENTER = null;
    }

    /** The class of an id lies elsewhere in each version of Lands. */
    private static Object id(String text) {
        try {
            return StandIn.of(Land.class.getMethod("getULID").getReturnType(), Map.of("toString", text));
        } catch (NoSuchMethodException ex) {
            throw new AssertionError(ex);
        }
    }

    private static Container container(String world, Collection<ChunkCoordinate> chunks) {
        Map<String, Object> answers = new HashMap<>(Map.of("getWorld", StandIn.of(LandWorld.class, Map.of("getName", world))));
        if (chunks != null) {
            answers.put("getChunks", chunks);
        }
        return StandIn.of(Container.class, answers);
    }

    private static ChunkCoordinate chunk(int x, int z) {
        return StandIn.of(ChunkCoordinate.class, Map.of("getX", x, "getZ", z));
    }

    private static Area area(boolean canVisitorsCome) {
        return StandIn.of(Area.class, Map.of("getVisitorRole", StandIn.of(Role.class, Map.of("hasFlag", canVisitorsCome)), "hasNaturalFlag", false));
    }

    private LandFacts read(String... settings) throws ConfigurateException {
        LandSettings all = LandMarkersTest.settings(new ArrayList<>(), settings);
        LandReader reader = new LandReader(all, NewerLands.find(StandIn.of(NaturalFlag.class, Map.of())), at -> at == SPAWN ? this.whereTheSpawnIs : null);
        Supplier<LandFacts> read = reader.land(StandIn.of(Land.class, this.land), WORLDS);
        while (reader.readChunks()) {
            Assertions.assertNotNull(read);
        }
        return read.get();
    }

    @Test
    void onlyWhatIsShownIsAskedFor() throws ConfigurateException {
        LandFacts read = read();
        Assertions.assertEquals(new Facts("01HZY3V5R8QK2M4N6P7S9T0VWX", "Oak ford", "OAK", 0x112233, STEVE, 3, 5, "Village", null, List.of(), List.of(),
                List.of()), read.facts());
        Assertions.assertEquals(LandFacts.Kind.LAND, read.kind());
        Assertions.assertTrue(read.isListed());
        Assertions.assertNull(read.nation());
        Assertions.assertEquals("", read.category());
        Assertions.assertEquals("Home of old trees", read.title());
        Assertions.assertNull(read.upkeep());
        Assertions.assertEquals(Set.of("world"), read.chunks().keySet(), "the other world does not show");
        Assertions.assertEquals(Blocks.of(Blocks.at(1, -2), Blocks.at(0, 0)), read.chunks().get("world"));
    }

    @Test
    void manyChunksAreReadInMoreThanOneStep() throws ConfigurateException {
        List<ChunkCoordinate> chunks = IntStream.range(0, 1200).mapToObj(i -> chunk(i, -i)).toList();
        this.land.put("getContainers", List.of(container("world", chunks)));
        Assertions.assertEquals(Blocks.of(IntStream.range(0, 1200).mapToLong(i -> Blocks.at(i, -i)).toArray()), read().chunks().get("world"));
    }

    /** Otherwise whoever reads next begins with those that made it fail, and never gets any further. */
    @Test
    void chunksOfAReadingThatFailedAreForgotten() throws ConfigurateException {
        this.land.put("getContainers", List.of(container("world", List.of(StandIn.of(ChunkCoordinate.class, Map.of())))));
        LandReader reader = new LandReader(LandMarkersTest.settings(new ArrayList<>()), NewerLands.find(null), at -> null);
        reader.land(StandIn.of(Land.class, this.land), WORLDS);
        Assertions.assertThrows(AssertionError.class, reader::readChunks);
        reader.forgetChunks();
        Assertions.assertFalse(reader.readChunks());
    }

    @Test
    void moneyPeopleAndAlliesAreAskedForWhenATextWantsThemAndTheOwnerAllowsIt() throws ConfigurateException {
        this.land.putAll(Map.of("getBalance", 12.5, "getUpkeepCosts", 3.0, "getTrustedPlayers", List.of(STEVE, ZOE),
                "getAllies", List.of(StandIn.of(Nation.class, Map.of("getULID", id("01HZY3V5R8QK2M4N6P7S9T0AAA")))), "getEnemies", List.of()));
        String texts = "texts: {land-details: ['{bank} {upkeep} {names} {allies} {enemies}']}";
        LandFacts told = read(texts, "money: true", "members: true");
        Assertions.assertEquals(12.5, told.facts().bank());
        Assertions.assertEquals(3.0, told.upkeep());
        Assertions.assertEquals(List.of(STEVE, ZOE), told.facts().people());
        Assertions.assertEquals(List.of("01HZY3V5R8QK2M4N6P7S9T0AAA"), told.facts().allies());
        LandFacts untold = read(texts);
        Assertions.assertNull(untold.facts().bank());
        Assertions.assertNull(untold.upkeep());
        Assertions.assertEquals(List.of(), untold.facts().people());
    }

    @Test
    void aSpawnIsPublicOnlyWhenVisitorsMayDoAllThatItTakes() throws ConfigurateException {
        LandFacts open = read();
        Assertions.assertTrue(open.isPublic());
        Assertions.assertEquals(new LandFacts.Spot("world", 5.5, 70, 6.5), open.spawn());

        this.land.put("hasUnlock", false);
        assertHidden("its level does not let visitors come");
        this.land.put("hasUnlock", true);
        this.land.put("getDefaultArea", area(false));
        assertHidden("visitors may not go there");
        this.land.put("getDefaultArea", area(true));
        this.whereTheSpawnIs = area(false);
        assertHidden("the part of the land where it is has its own rules");
        this.whereTheSpawnIs = null;
        assertHidden("nobody knows what is there");
        this.whereTheSpawnIs = area(true);
        Flags.LAND_ENTER = null;
        assertHidden("a version without that flag, so nobody knows");
        Flags.LAND_ENTER = ENTER;
        this.land.put("getSpawn", null);
        assertHidden("there is none");
        this.land.put("getSpawn", new Location(null, 5, 70, 6) {
            @Override
            public World getWorld() {
                throw new IllegalArgumentException("World unloaded");
            }
        });
        assertHidden("its world was unloaded");
    }

    @Test
    void theIconIsAskedForOnlyWhenItShows() throws ConfigurateException {
        Assertions.assertNull(read().icon());
        this.land.remove("getIcon");
        Assertions.assertNull(read("icons: {land: land, capital: dot, admin-land: none}").icon());
        Assertions.assertThrows(IllegalStateException.class, this::read, "the stand-in has no answer");
    }

    @Test
    void titlesAndTagsAreNotAskedForWhenNoTextWantsThem() throws ConfigurateException {
        this.land.remove("getTag");
        this.land.remove("getTitleMessage");
        LandFacts read = read("texts: {land-details: ['{size}'], nation-details: ['{size}']}");
        Assertions.assertEquals("", read.title());
        Assertions.assertEquals("", read.facts().tag());
    }

    @Test
    void theColourIsThatOfTheNameAndOtherwiseTheOneForWebMaps() throws ConfigurateException {
        this.land.put("getColorName", "<dark_aqua>Old_Mill");
        Assertions.assertEquals(0x00AAAA, read().facts().colour(), "whatever Lands has for all of them");
        this.land.put("getColorName", "Old_Mill");
        Assertions.assertEquals(0x112233, read().facts().colour());
        this.land.put("getWebMapFillColor", null);
        this.land.put("getWebMapBorderColor", 0xFF445566);
        Assertions.assertEquals(0x445566, read().facts().colour());
        this.land.put("getWebMapBorderColor", null);
        Assertions.assertNull(read().facts().colour());
    }

    private void assertHidden(String why) throws ConfigurateException {
        LandFacts read = read();
        Assertions.assertFalse(read.isPublic(), why);
        Assertions.assertNull(read.spawn(), why);
    }

    @Test
    void anAdminLandBelongsToNobodyAndSaysWhetherLandsListsIt() throws ConfigurateException {
        this.land.put("getLandType", LandType.ADMIN);
        this.land.put("getMembersAmount", 0);
        LandFacts read = read();
        Assertions.assertEquals(LandFacts.Kind.ADMIN, read.kind());
        Assertions.assertNull(read.facts().owner());
        Assertions.assertEquals(0, read.facts().members());
        Assertions.assertFalse(read.isListed());
        this.land.put("getDefaultArea", StandIn.of(Area.class, Map.of("getVisitorRole", StandIn.of(Role.class, Map.of("hasFlag", true)),
                "hasNaturalFlag", true)));
        Assertions.assertTrue(read().isListed());
        this.land.put("getLandType", LandType.CAMP);
        Assertions.assertEquals(LandFacts.Kind.CAMP, read().kind());
    }

    @Test
    void anOlderVersionOfLandsHasNoIdsOfTheKindThatIsKnownSoTheNameCounts() throws ConfigurateException {
        this.land.put("getULID", id("made otherwise"));
        Assertions.assertEquals("oak ford", read().facts().id());
    }

    @Test
    void aNationKnowsItsCapital() throws ConfigurateException {
        this.land.put("getCategory", StandIn.of(LandCategory.class, Map.of("getName", "&cShops")));
        Land capital = StandIn.of(Land.class, this.land);
        Map<String, Object> answers = new HashMap<>(Map.of("getULID", id("01HZY3V5R8QK2M4N6P7S9T0AAA"), "getName", "Isles", "getColorName", "Isles",
                "getOwnerUID", STEVE, "getPlayersAmount", 7, "getCreationTime", 5L, "getLevel", StandIn.of(Level.class, Map.of("getName", "One")),
                "getWebMapFillColor", 1, "getCapital", capital));
        answers.put("getTag", null);
        Nation nation = StandIn.of(Nation.class, answers);
        this.land.put("getNation", nation);
        LandFacts read = read();
        Assertions.assertEquals("01HZY3V5R8QK2M4N6P7S9T0AAA", read.nation());
        Assertions.assertEquals("Shops", read.category());
        NationFacts facts = new LandReader(LandMarkersTest.settings(new ArrayList<>()), NewerLands.find(null), at -> null).nation(nation).get();
        Assertions.assertEquals(read.facts().id(), facts.capital());
        Assertions.assertEquals(STEVE, facts.facts().owner());
        this.land.put("getLandType", LandType.ADMIN);
        Assertions.assertNull(new LandReader(LandMarkersTest.settings(new ArrayList<>()), NewerLands.find(null), at -> null).nation(nation).get()
                .facts().owner(), "a nation of the server");
    }
}
