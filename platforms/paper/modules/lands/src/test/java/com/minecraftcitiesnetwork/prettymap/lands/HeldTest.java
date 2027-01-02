package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.claims.Blocks;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups;
import com.minecraftcitiesnetwork.prettymap.steps.ShownLayer;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;

/** What pages hear of changes, and when, on a server whose clock runs only here. */
class HeldTest {

    private static final long TICK = 50;
    private static final Where WORLD = new Where(Key.key("overworld"), "world");
    private static final String EVERY_TEN_MINUTES = "show-changes-every: 600";
    private static final Duration A_MOMENT = Duration.ofSeconds(3);

    private final Looks looks = new Looks();
    private final Held held = new Held();
    private long now = Instant.parse("2026-01-01T12:03:20Z").toEpochMilli();
    private LandSettings settings;
    private LandMarkers markers;
    private final MarkerGroups<Object> shown = new MarkerGroups<>();
    private final Map<LandLayer, ShownLayer> layers = new EnumMap<>(Map.of(LandLayer.LANDS, new ShownLayer(), LandLayer.NATIONS, new ShownLayer()));
    /** What there is in Lands. */
    private List<LandFacts> lands = new ArrayList<>(List.of(land("Oakford", 0, true), land("Pine Hill", 10, false)));
    /** All that the layers were told, one after the other. */
    private final List<String> told = new ArrayList<>();
    private boolean doesLookFail;
    private boolean doesShowingFail;

    private static LandFacts land(String name, int x, boolean isPublic) {
        return land(name, x, isPublic, LandFacts.Kind.LAND, true);
    }

    private static LandFacts land(String name, int x, boolean isPublic, LandFacts.Kind kind, boolean isListed) {
        return new LandFacts(new Facts(name, name, "", 1, null, 1, 0, "", null, List.of(), List.of(), List.of()), kind, isListed, null,
                isPublic ? new LandFacts.Spot("world", x * 16 + 3, 70, 3) : null, "", "", null, null, Map.of("world", Blocks.of(Blocks.at(x, 0))));
    }

    private void use(String... lines) throws ConfigurateException {
        this.settings = LandMarkersTest.settings(new ArrayList<>(), lines);
        this.markers = new LandMarkers(this.settings, Map.of("land", "land", "capital", "land", "admin-land", "land", "camp", "land"), (icon, colour, hasCrown) -> null,
                ZoneOffset.UTC, Messages.english(), (world, x, z) -> 80, new Names(id -> null));
        this.looks.showAtOnce();
    }

    private void pass(Duration time) {
        long end = this.now + time.toMillis();
        while (this.now < end) {
            this.now += TICK;
            if (this.looks.isDue(true, this.settings.secondsBetweenAll(), this.settings.secondsHeld(), this.now)) {
                look(this.looks.takeShown(this.settings.secondsHeld()));
            }
        }
    }

    private void look(boolean isShown) {
        if (this.doesLookFail) {
            this.looks.failed(isShown);
            return;
        }
        Found found = this.held.next(new Found(List.copyOf(this.lands), List.of()), isShown);
        if (this.doesShowingFail) {
            this.looks.failed(isShown);
            return;
        }
        this.looks.succeeded();
        if (found != null) {
            this.held.hasShown(found);
            this.markers.show(this.shown, new HashMap<>(this.layers), List.of(WORLD), found.lands(), found.nations());
            String all = this.layers.values().stream().map(layer -> new TreeMap<>(layer.in(WORLD.world())).toString()).collect(Collectors.joining());
            if (this.told.isEmpty() || !this.told.getLast().equals(all)) {
                this.told.add(all);
            }
        }
    }

    /** Lets it be some time of the day. */
    private void passUntil(String time) {
        pass(Duration.between(Instant.ofEpochMilli(this.now), Instant.parse("2026-01-01T" + time + "Z")));
    }

    private void change(LandFacts... all) {
        this.lands = new ArrayList<>(Arrays.asList(all));
        this.looks.change();
    }

    private void assertShows(String... names) {
        for (String name : List.of("Oakford", "Pine Hill", "New One", "Second", "Arena")) {
            Assertions.assertEquals(List.of(names).contains(name), this.told.getLast().contains(name), name);
        }
    }

    @Test
    void usuallyAChangeShowsAtOnce() throws ConfigurateException {
        use();
        pass(A_MOMENT);
        assertShows("Oakford", "Pine Hill");
        change(land("New One", 5, false));
        pass(A_MOMENT);
        assertShows("New One");
    }

    @Test
    void changesWaitAndThenShowAllTogetherAtATimeThatHasNothingToDoWithThem() throws ConfigurateException {
        use(EVERY_TEN_MINUTES);
        pass(Duration.ofMillis(TICK));
        assertShows("Oakford", "Pine Hill");
        passUntil("12:05:00");
        change(land("Oakford", 0, true), land("New One", 5, false));
        passUntil("12:09:00");
        change(land("Oakford", 1, true), land("New One", 5, false), land("Second", 7, false));
        passUntil("12:09:59");
        Assertions.assertEquals(1, this.told.size(), "the layers hear of nothing in between");
        passUntil("12:10:01");
        Assertions.assertEquals(2, this.told.size());
        assertShows("Oakford", "New One", "Second");
        // What happens right after that has to wait as long as all else
        change(land("Second", 7, false));
        passUntil("12:19:59");
        Assertions.assertEquals(2, this.told.size());
        passUntil("12:20:01");
        assertShows("Second");
    }

    @Test
    void aReloadShowsAtOnce() throws ConfigurateException {
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        change(land("Oakford", 0, true), land("Pine Hill", 10, false), land("New One", 5, false));
        pass(A_MOMENT);
        use(EVERY_TEN_MINUTES, "hide: ['land:Pine Hill']");
        pass(Duration.ofSeconds(1));
        assertShows("Oakford", "New One");
        change(land("Second", 7, false));
        passUntil("12:09:59");
        assertShows("Oakford", "New One");
        passUntil("12:10:01");
        assertShows("Second");
    }

    @Test
    void aReloadCanSwitchItOnAndOff() throws ConfigurateException {
        use();
        pass(A_MOMENT);
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        change(land("New One", 5, false));
        pass(A_MOMENT);
        assertShows("Oakford", "Pine Hill");
        use();
        pass(A_MOMENT);
        assertShows("New One");
        change(land("Second", 7, false));
        pass(A_MOMENT);
        assertShows("Second");
    }

    @Test
    void whatBecomesPrivateIsHiddenAtOnceAndNothingElseIsToldWithIt() throws ConfigurateException {
        LandFacts arena = land("Arena", 20, false, LandFacts.Kind.ADMIN, true);
        this.lands = new ArrayList<>(List.of(land("Oakford", 0, true), land("Pine Hill", 10, false), arena));
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        assertShows("Oakford", "Pine Hill", "Arena");
        Assertions.assertTrue(this.told.getLast().contains("/lands spawn Oakford"));
        change(land("Oakford", 3, false), land("New One", 5, true), land("Arena", 20, false, LandFacts.Kind.ADMIN, false));
        pass(A_MOMENT);
        assertShows("Oakford", "Pine Hill");
        Assertions.assertFalse(this.told.getLast().contains("/lands spawn"));
        Assertions.assertTrue(this.told.getLast().contains("Oakford/0,0"), "its land has moved, and that has to wait");
        change(land("Oakford", 3, true));
        passUntil("12:09:59");
        Assertions.assertFalse(this.told.getLast().contains("/lands spawn"), "and so has a spawn that is open again");
        passUntil("12:10:01");
        assertShows("Oakford");
        Assertions.assertTrue(this.told.getLast().contains("Oakford/3,0"));
        Assertions.assertTrue(this.told.getLast().contains("/lands spawn Oakford"));
    }

    @Test
    void aSpawnThatIsStillOpenStaysWhenLandsNoLongerListsTheLand() throws ConfigurateException {
        this.lands = new ArrayList<>(List.of(land("Arena", 20, true, LandFacts.Kind.ADMIN, true)));
        use(EVERY_TEN_MINUTES, "admin-lands: all");
        pass(A_MOMENT);
        change(land("Arena", 20, true, LandFacts.Kind.ADMIN, false));
        pass(A_MOMENT);
        Assertions.assertTrue(this.told.getLast().contains("/lands spawn Arena"));
    }

    @Test
    void whatBecamePrivateIsHiddenWithTheNextLookWhenThatFailed() throws ConfigurateException {
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        change(land("Oakford", 0, false), land("Pine Hill", 10, false));
        this.doesShowingFail = true;
        pass(A_MOMENT);
        this.doesShowingFail = false;
        pass(A_MOMENT);
        Assertions.assertFalse(this.told.getLast().contains("/lands spawn"));
    }

    @Test
    void whatWasDeletedWaitsAsItsTimeWouldTellWhereSomebodyIs() throws ConfigurateException {
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        change(land("Oakford", 0, true));
        passUntil("12:09:59");
        assertShows("Oakford", "Pine Hill");
        passUntil("12:10:01");
        assertShows("Oakford");
    }

    @Test
    void landsThatWereNotReadYetAtTheStartShowOnceTheyAre() throws ConfigurateException {
        List<LandFacts> all = this.lands;
        this.lands = List.of();
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        this.lands = all;
        this.looks.showAtOnce();
        pass(A_MOMENT);
        assertShows("Oakford", "Pine Hill");
    }

    @Test
    void aLookThatFailsIsMadeUpForAndAnotherOneInBetweenShowsNothing() throws ConfigurateException {
        use(EVERY_TEN_MINUTES);
        pass(A_MOMENT);
        change(land("New One", 5, false));
        this.doesLookFail = true;
        passUntil("12:06:00");
        this.doesLookFail = false;
        passUntil("12:09:59");
        assertShows("Oakford", "Pine Hill");
        this.doesLookFail = true;
        passUntil("12:10:05");
        this.doesLookFail = false;
        passUntil("12:10:15");
        assertShows("New One");
    }
}
