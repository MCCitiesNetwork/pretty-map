package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BlockShapes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Names are only ever added to these files. The server may be killed or lose its power in the middle of that. */
class NamesOnDiskTest {

    @TempDir
    private Path folder;

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:dia", "minecraft:dirt none 0.0 1677", "\0\0\0\0\0\0", "minecraft:dirt no\0\0\0\0"})
    void aPropThatIsHalfWrittenKeepsItsNumber(String end) throws IOException {
        Path file = this.folder.resolve("props.txt");
        PropFiles props = new PropFiles(this.folder);
        props.numberOf("minecraft:apple none 0.0 -1");
        props.noteNames();
        String whole = Files.readString(file);
        Files.writeString(file, end, StandardOpenOption.APPEND);
        for (int start = 0; start < 2; start++) {
            props = new PropFiles(this.folder);
            Assertions.assertEquals(0, props.numberOf("minecraft:apple none 0.0 -1"));
            Assertions.assertEquals(2, props.numberOf("minecraft:stone none 0.0 16777215"), "1 may be in files already");
            props.noteNames();
            List<String> names = Files.readAllLines(file);
            Assertions.assertEquals(3, names.size());
            Assertions.assertEquals("minecraft:stone none 0.0 16777215", names.getLast());
            Assertions.assertTrue(Files.readString(file).startsWith(whole));
        }
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            props.start(assets);
            Assertions.assertNotEquals(0, props.version());
        }
    }

    /** Older versions wrote the next name right behind half a one, and then the map did not start any more. */
    @Test
    void twoPropsInOneLineAreOneThatNobodyKnows() throws IOException {
        Files.writeString(this.folder.resolve("props.txt"), "minecraft:dirt none 0.0 1677minecraft:stone none 0.0 -1\nminecraft:apple none 0.0 -1\n");
        Assertions.assertEquals(1, new PropFiles(this.folder).numberOf("minecraft:apple none 0.0 -1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"minecraft:oak_stairs[", "minecraft:oak_stairs[fac", "minecraft:stone", "\0\0\0\0\0\0", "minecraft:di\0\0\0"})
    void aBlockThatIsHalfWrittenKeepsItsNumber(String end) throws IOException {
        try (Assets assets = new Assets(List.of(this.folder), Logger.getLogger("test"))) {
            ShapeFiles files = new ShapeFiles(this.folder);
            files.start(new BlockShapes(assets, name -> Map.of(), Map.of(), List.of("minecraft:stone")));
            Files.writeString(this.folder.resolve("blocks.txt"), end, StandardOpenOption.APPEND);
            for (int start = 0; start < 2; start++) {
                BlockShapes shapes = new BlockShapes(assets, name -> Map.of(), Map.of(), files.known());
                Assertions.assertEquals(2, shapes.numberOf("minecraft:stone"), "after air and water");
                Assertions.assertEquals(4, shapes.numberOf("minecraft:dirt"), "3 may be in files already");
                files.start(shapes);
            }
        }
    }
}
