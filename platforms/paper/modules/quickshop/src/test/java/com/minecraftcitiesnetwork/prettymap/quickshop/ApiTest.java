package com.minecraftcitiesnetwork.prettymap.quickshop;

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

    /** These look at the chest itself, which loads its chunk. */
    private static final List<String> LOADING = List.of("getRemainingStock", "getRemainingSpace", "remainingStock", "getInventory", "inventoryAvailable",
            "getShopBlock", "getSigns", "isAttached", "getShopIncludeAttached");

    private static List<Path> classes() throws IOException, URISyntaxException {
        try (Stream<Path> files = Files.walk(Path.of(ShopReader.class.getProtectionDomain().getCodeSource().getLocation().toURI()))) {
            return files.filter(file -> file.toString().endsWith(".class")).toList();
        }
    }

    @Test
    void theModuleNamesOnlyTheApiAndNothingThatLoadsChunks() throws IOException, URISyntaxException {
        Assertions.assertFalse(classes().isEmpty());
        for (Path file : classes()) {
            String text = Files.readString(file, StandardCharsets.ISO_8859_1);
            Assertions.assertFalse(text.replace("com/ghostchu/quickshop/api/", "").contains("com/ghostchu"), file.getFileName() + " names more than the API");
            LOADING.forEach(name -> Assertions.assertFalse(text.contains(name), file.getFileName() + " names " + name));
        }
    }

    @Test
    void theEntryClassNamesNothingOfQuickShop() throws IOException {
        try (var file = QuickShopModule.class.getResourceAsStream("QuickShopModule.class")) {
            Assertions.assertNotNull(file);
            Assertions.assertFalse(new String(file.readAllBytes(), StandardCharsets.ISO_8859_1).contains("com/ghostchu"));
        }
    }
}
