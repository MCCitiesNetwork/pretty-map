package com.minecraftcitiesnetwork.prettymap.plotsquared;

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

    /** PlotSquared's jar has these libraries at other places than its API, and WorldEdit is another plugin. Paper has the first one, too. */
    private static final List<String> ELSEWHERE = List.of("net/kyori", "com/google/inject", "com/sk89q");
    /** These may repair plots and write the database, or wait for a website. */
    private static final List<String> DANGEROUS = List.of("getConnectedPlots", "getBasePlot", "getOwners", "getRegions", "getSingle");

    @Test
    void theModuleNamesNothingThatIsMissingOrDangerousOnAServer() throws IOException, URISyntaxException {
        Path classes = Path.of(PlotReader.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (Stream<Path> files = Files.walk(classes)) {
            List<Path> all = files.filter(file -> file.toString().endsWith(".class")).toList();
            Assertions.assertFalse(all.isEmpty());
            for (Path file : all) {
                // The keys of Paper's worlds are of that library
                String text = Files.readString(file, StandardCharsets.ISO_8859_1).replace("net/kyori/adventure/key", "");
                Stream.concat(ELSEWHERE.stream(), DANGEROUS.stream()).forEach(name ->
                        Assertions.assertFalse(text.contains(name), file.getFileName() + " names " + name));
            }
        }
    }

    @Test
    void theEntryClassNamesNothingOfPlotSquared() throws IOException {
        try (var file = PlotSquaredModule.class.getResourceAsStream("PlotSquaredModule.class")) {
            Assertions.assertNotNull(file);
            Assertions.assertFalse(new String(file.readAllBytes(), StandardCharsets.ISO_8859_1).contains("com/plotsquared"));
        }
    }
}
