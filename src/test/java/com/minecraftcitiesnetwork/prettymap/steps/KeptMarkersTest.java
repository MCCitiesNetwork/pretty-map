package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.steps.KeptMarkers.Found;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.kyori.adventure.key.Key;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class KeptMarkersTest {

    private static final Where CITY = new Where(Key.key("city"), "city");
    private static final Where FARMS = new Where(Key.key("farms"), "farms");
    private static final Set<Key> BOTH = Set.of(CITY.world(), FARMS.world());

    private final ShownLayer layer = new ShownLayer();
    private final KeptMarkers<String> kept = new KeptMarkers<>(this.layer);
    private final KeptMarkers.Look<String> look = (worlds, name) -> name.startsWith("hidden") ? null
            : Marker.point(0, 0, 0).label(name + " in " + worlds.getFirst()).build();

    /** The labels of all that shows, by their worlds and ids. */
    private static Map<String, String> labels(ShownLayer layer) {
        Map<String, String> labels = new HashMap<>();
        for (Where where : List.of(CITY, FARMS)) {
            layer.in(where.world()).forEach((id, marker) -> labels.put(where.name() + " " + id, marker.label()));
        }
        return labels;
    }

    private static Found<String> found(String id, Where where, String name) {
        return new Found<>(id, where, id, name);
    }

    @Test
    void onlyWhatIsDifferentIsShownAgain() {
        this.kept.show(BOTH, null, List.of(found("1", CITY, "bakery"), found("2", FARMS, "barn"), found("3", CITY, "hidden")), this.look);
        Assertions.assertEquals(Map.of("city 1", "bakery in city", "farms 2", "barn in farms"), labels(this.layer));
        this.layer.takeChanges();
        this.kept.show(BOTH, null, List.of(found("1", CITY, "bakery"), found("2", FARMS, "mill"), found("3", CITY, "hidden")), this.look);
        Assertions.assertEquals(1, this.layer.takeChanges());
        Assertions.assertEquals("mill in farms", labels(this.layer).get("farms 2"));
        this.kept.show(BOTH, null, List.of(found("1", FARMS, "bakery"), found("2", FARMS, "hidden")), this.look);
        Assertions.assertEquals(Map.of("farms 1", "bakery in farms"), labels(this.layer));
    }

    @Test
    void whatWasAskedForAndNotFoundIsGone() {
        this.kept.show(BOTH, null, List.of(found("1", CITY, "bakery"), found("2", CITY, "barn"), found("3", CITY, "mill")), this.look);
        this.kept.show(BOTH, Set.of("1", "2", "4"), List.of(found("1", CITY, "bakery"), found("4", CITY, "pub")), this.look);
        Assertions.assertEquals(Set.of("city 1", "city 3", "city 4"), labels(this.layer).keySet());
    }

    @Test
    void whatIsInAWorldThatIsNotLoadedStays() {
        this.kept.show(BOTH, null, List.of(found("1", CITY, "bakery"), found("2", FARMS, "barn")), this.look);
        this.kept.show(Set.of(CITY.world()), null, List.of(), this.look);
        Assertions.assertEquals(Set.of("farms 2"), labels(this.layer).keySet());
        this.kept.show(BOTH, null, List.of(), this.look);
        Assertions.assertEquals(Set.of(), labels(this.layer).keySet());
    }

    @Test
    void withAnotherLookOrAfterAFailureAllIsShownAgain() {
        List<Found<String>> all = List.of(found("1", CITY, "bakery"), found("2", FARMS, "barn"));
        this.kept.show(BOTH, null, all, this.look);
        this.kept.show(BOTH, null, all, (worlds, name) -> name.equals("barn") ? null : Marker.point(0, 0, 0).label("new").build());
        Assertions.assertEquals(Map.of("city 1", "new"), labels(this.layer));
        KeptMarkers.Look<String> broken = (worlds, name) -> {
            throw new IllegalStateException("This one fails");
        };
        Assertions.assertThrows(IllegalStateException.class, () -> this.kept.show(BOTH, null, all, broken));
        this.kept.show(BOTH, null, all, this.look);
        Assertions.assertEquals(2, labels(this.layer).size());
    }

    /** Only what was asked for has the new look by then. */
    @Test
    void aRoundForSomeDoesNotMakeANewLookKnown() {
        List<Found<String>> all = List.of(found("1", CITY, "bakery"), found("2", FARMS, "barn"));
        this.kept.show(BOTH, null, all, this.look);
        KeptMarkers.Look<String> other = (worlds, name) -> Marker.point(0, 0, 0).label("new " + name).build();
        this.kept.show(BOTH, Set.of("1"), List.of(found("1", CITY, "pub")), other);
        this.kept.show(BOTH, null, List.of(found("1", CITY, "pub"), found("2", FARMS, "barn")), other);
        Assertions.assertEquals(Map.of("city 1", "new pub", "farms 2", "new barn"), labels(this.layer));
    }

    /** Things have parts, are changed, moved and removed, and only some of them are read each time. */
    @Test
    void readingOnlyWhatChangedShowsTheSameAsReadingAll() {
        Random random = new Random(7);
        Map<String, List<Found<String>>> there = new HashMap<>();
        for (int round = 0; round < 300; round++) {
            Set<String> changed = new HashSet<>();
            for (int i = random.nextInt(5); i >= 0; i--) {
                String of = String.valueOf(random.nextInt(30));
                changed.add(of);
                there.remove(of);
                List<Found<String>> parts = new ArrayList<>();
                Where where = random.nextBoolean() ? CITY : FARMS;
                for (int part = random.nextInt(4); part > 0; part--) {
                    parts.add(new Found<>(of, where, of + "/" + part, random.nextInt(5) == 0 ? "hidden" : "name" + random.nextInt(3)));
                }
                if (!parts.isEmpty()) {
                    there.put(of, parts);
                }
            }
            boolean isAll = round == 0 || random.nextInt(10) == 0;
            this.kept.show(BOTH, isAll ? null : changed, there.entrySet().stream().filter(one -> isAll || changed.contains(one.getKey()))
                    .flatMap(one -> one.getValue().stream()).toList(), this.look);
            ShownLayer whole = new ShownLayer();
            new KeptMarkers<String>(whole).show(BOTH, null, there.values().stream().flatMap(List::stream).toList(), this.look);
            Assertions.assertEquals(labels(whole), labels(this.layer));
        }
    }
}
