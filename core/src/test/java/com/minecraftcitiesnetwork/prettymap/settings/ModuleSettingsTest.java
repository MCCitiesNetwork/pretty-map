package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModuleSettingsTest {

    @TempDir
    private Path folder;
    private Path live;
    private final List<Integer> used = new ArrayList<>();
    private ModuleSettings<Integer> settings;

    @BeforeEach
    void start() {
        this.live = this.folder.resolve("shops.yml");
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setLevel(Level.OFF);
        this.settings = new ModuleSettings<>(new SettingsFile(this.live, this.folder.resolve("defaults/shops.yml"),
                () -> new ByteArrayInputStream("size: 1".getBytes(StandardCharsets.UTF_8)), quiet),
                (file, problems) -> file.node("size").getInt(1));
    }

    private CompletableFuture<Void> readAgain(String text) throws IOException {
        Files.writeString(this.live, text);
        return this.settings.readAgain(Runnable::run, Runnable::run, this.used::add);
    }

    @Test
    void onlyOtherSettingsAreUsed() throws IOException {
        Assertions.assertEquals(1, this.settings.now());
        readAgain("size: 1 # the same").join();
        readAgain("size: 2").join();
        Assertions.assertEquals(List.of(2), this.used);
        Assertions.assertEquals(2, this.settings.now());
    }

    @Test
    void aMistakeKeepsTheOldOnesAndNamesTheFile() throws IOException {
        for (String mistake : List.of("size: [", "size")) {
            Throwable problem = Assertions.assertThrows(CompletionException.class, readAgain(mistake)::join);
            Assertions.assertEquals(1, this.settings.now());
            Assertions.assertEquals(List.of(), this.used);
            Assertions.assertTrue(ModuleSettings.explain("shops", problem).startsWith("There is a mistake in " + this.live + ": "));
        }
        Assertions.assertTrue(ModuleSettings.explain("shops", new IllegalStateException()).contains("settings/modules/shops.yml"));
    }
}
