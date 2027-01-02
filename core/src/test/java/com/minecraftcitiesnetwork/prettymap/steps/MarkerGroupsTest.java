package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.steps.MarkerGroups.Made;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Of rounds that fail or are about some groups only. {@link KeptMarkersTest} and the tests of modules have all others. */
class MarkerGroupsTest {

    private static final Key CITY = Key.key("city");
    private static final Key FARMS = Key.key("farms");

    private final ShownLayer layer = new ShownLayer();
    private final MarkerGroups<String> groups = new MarkerGroups<>();
    /** How everything looks now. The groups themselves never change, so only {@code isAnew} says that it is another look. */
    private String look = "old";

    @BeforeEach
    void showAll() {
        this.groups.begin(false);
        showAs("town", CITY);
        showAs("farm", FARMS);
        this.groups.end(Set.of(CITY, FARMS), null);
        Assertions.assertEquals(Set.of("old town", "old farm"), labels());
    }

    private void showAs(String id, Key world) {
        if (!this.groups.isSame(id, id)) {
            this.groups.show(id, world, id, List.of(new Made(this.layer, id, Marker.point(0, 0, 0).label(this.look + " " + id).build())));
        }
    }

    private Set<String> labels() {
        return Stream.of(CITY, FARMS).map(this.layer::in).map(Map::values).flatMap(markers -> markers.stream().map(Marker::label)).collect(Collectors.toSet());
    }

    /** The owner may have hidden something, and what was not reached still shows it. */
    @Test
    void afterARoundThatFailedAllIsMadeAnew() {
        this.look = "new";
        this.groups.begin(true);
        showAs("town", CITY);
        // Here it fails
        this.groups.begin(false);
        showAs("town", CITY);
        showAs("farm", FARMS);
        this.groups.end(Set.of(CITY, FARMS), null);
        Assertions.assertEquals(Set.of("new town", "new farm"), labels());
    }

    @Test
    void aRoundForSomeDoesNotMakeUpForOneThatFailed() {
        this.look = "new";
        this.groups.begin(true);
        // Here it fails
        this.groups.begin(false);
        showAs("town", CITY);
        this.groups.end(Set.of(CITY, FARMS), Set.of("town"));
        Assertions.assertEquals(Set.of("new town", "old farm"), labels());
        this.groups.begin(false);
        showAs("town", CITY);
        showAs("farm", FARMS);
        this.groups.end(Set.of(CITY, FARMS), null);
        Assertions.assertEquals(Set.of("new town", "new farm"), labels());
    }

    @Test
    void whatWasAskedForInAWorldThatIsNotLoadedStays() {
        this.groups.begin(false);
        this.groups.end(Set.of(CITY), Set.of("town", "farm"));
        Assertions.assertEquals(Set.of("old farm"), labels());
    }
}
