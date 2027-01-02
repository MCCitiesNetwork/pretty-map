package com.minecraftcitiesnetwork.prettymap.lands;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ApiTest {

    /** Lands moved these classes with a new version. Whoever names one of them runs with only some versions. */
    private static final List<String> MOVED = List.of("pluginframework", "applicationframework", "lands/api/framework");

    @Test
    void theModuleNamesNoClassThatLiesElsewhereInOtherVersions() throws IOException, URISyntaxException {
        Path classes = Path.of(LandReader.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(classes)) {
            List<Path> all = files.filter(file -> file.toString().endsWith(".class")).toList();
            Assertions.assertFalse(all.isEmpty());
            for (Path file : all) {
                String text = Files.readString(file, StandardCharsets.ISO_8859_1);
                MOVED.forEach(name -> Assertions.assertFalse(text.contains(name), file.getFileName() + " names " + name));
            }
        }
    }
}
