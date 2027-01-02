package com.minecraftcitiesnetwork.prettymap.store;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MapFoldersTest {

    @TempDir
    private Path folder;

    @Test
    void onlyTheMainWorldTakesOverTheOldMap() throws IOException {
        MapFolders folders = new MapFolders(this.folder);
        // The main world may load after the others
        Assertions.assertEquals("worlds/the_nether/", folders.of("the_nether", false));
        Assertions.assertEquals("", folders.of("overworld", true));
    }

    @Test
    void aNewOrderInTheSettingsMovesNoMap() throws IOException {
        new MapFolders(this.folder).of("overworld", true);
        MapFolders again = new MapFolders(this.folder);
        Assertions.assertEquals("worlds/the_nether/", again.of("the_nether", true));
        Assertions.assertEquals("", again.of("overworld", false));
    }
}
