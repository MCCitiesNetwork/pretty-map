package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MarkerFileTest {

    @TempDir
    private Path folder;
    private final MarkerBook book = new MarkerBook();

    private @NotNull List<String> read() throws IOException {
        Reading reading = new MarkerFile(this.folder, this.book).read(Map.of("world", Key.key("overworld"))::get);
        Assertions.assertNull(this.book.takeNotes(), "nothing shows before all is read");
        reading.show().run();
        return reading.problems();
    }

    private @NotNull Map<String, Marker> markers() {
        Map<String, Marker> all = new HashMap<>();
        for (NotedLayer.Notes notes : Objects.requireNonNull(this.book.takeNotes())) {
            notes.touched().forEach((place, marker) -> all.put(place.id(), marker));
        }
        return all;
    }

    @Test
    void theExampleInTheFileWorks() throws IOException {
        Assertions.assertEquals(List.of(), read());
        Path file = this.folder.resolve("markers.yml");
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        Files.write(file, lines.stream().skip(lines.indexOf("# layers:")).filter(line -> line.startsWith("# "))
                .map(line -> line.substring(2)).toList());
        Assertions.assertEquals(List.of(), read());
        Map<String, Marker> markers = markers();
        Assertions.assertEquals(5, markers.size());
        Assertions.assertEquals(new Shape.Point(.5, 70, .5), markers.get("spawn").shape());
        Assertions.assertEquals(0xD6336C, markers.get("railway").colour());
        Assertions.assertEquals(new Shape.Circle(0, 0, 150, 60, 120), markers.get("town").shape());
        Marker park = markers.get("park");
        Assertions.assertEquals(.3, park.fillOpacity());
        Assertions.assertEquals(park.colour(), park.fill());
        Assertions.assertEquals(71, ((Shape.Area) park.shape()).to());
    }

    @Test
    void aMistakeLeavesOutOneMarkerOnly() throws IOException {
        Files.writeString(this.folder.resolve("markers.yml"), """
                layers:
                  a:
                    markers:
                      good: {world: world, point: [1, 2, 3]}
                      nowhere: {world: moon, point: [1, 2, 3]}
                      land: {world: world, area: [[0, 0], [9, 0], [9, 9]], hole: [[6, 2], [8, 2], [8, 4]]}
                      short: {world: world, point: [1, 2]}
                      nothing: {world: world}
                      grey: {world: world, point: [1, 2, 3], colour: grey}
                      %s: {world: world, point: [1, 2, 3]}
                """.formatted("x".repeat(200)));
        Assertions.assertEquals(5, read().size());
        Map<String, Marker> markers = markers();
        Assertions.assertEquals(Set.of("good", "land"), markers.keySet());
        Assertions.assertEquals(1, Assertions.assertInstanceOf(Shape.Ground.class, markers.get("land").shape()).holes().size());
    }
}
