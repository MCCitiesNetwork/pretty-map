package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PackCopiesTest {

    @TempDir
    private Path root;
    private Path zip;
    private Path folder;
    private List<String> names;

    @BeforeEach
    void packs() throws IOException {
        this.zip = this.root.resolve("city.zip");
        this.folder = this.root.resolve("folder");
        Files.createDirectories(this.folder.resolve("assets"));
        this.names = List.of(this.zip.toString(), this.folder.toString());
        write("one");
    }

    private void write(@NotNull String content) throws IOException {
        try (OutputStream file = Files.newOutputStream(this.zip); ZipOutputStream out = new ZipOutputStream(file)) {
            out.putNextEntry(new ZipEntry("assets/a.txt"));
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private @NotNull PackCopies copies() {
        return new PackCopies(this.root.resolve("packs"), Logger.getAnonymousLogger());
    }

    private long kept() throws IOException {
        try (Stream<Path> all = Files.list(this.root.resolve("packs"))) {
            return all.count();
        }
    }

    @Test
    void onlyWhatIsNewIsReadAgain() throws IOException {
        PackCopies copies = copies();
        List<Path> first = copies.open(this.names, Assertions::fail);
        Assertions.assertEquals(this.folder, first.getLast(), "a folder is read as it is");
        Assertions.assertNull(copies.renew(this.names));
        Files.writeString(this.folder.resolve("assets/new.json"), "{}");
        Assertions.assertEquals(first, copies.renew(this.names), "also deep in a folder");
        byte[] before = Files.readAllBytes(first.getFirst());
        write("another one");
        List<Path> second = copies.renew(this.names);
        Assertions.assertNotNull(second);
        Assertions.assertNotEquals(first.getFirst(), second.getFirst());
        Assertions.assertArrayEquals(before, Files.readAllBytes(first.getFirst()), "the map may still have the old one open");
        Assertions.assertNull(copies.renew(this.names));
        Assertions.assertEquals(List.of(this.folder), copies.renew(List.of(this.folder.toString())));
        Assertions.assertEquals(2, kept());
        Assertions.assertEquals(second, copies().open(this.names, Assertions::fail));
        Assertions.assertEquals(1, kept(), "old ones go with the next start");
    }

    @Test
    void aPackThatCannotBeReadIsNamedUntilItCan() throws IOException {
        PackCopies copies = copies();
        copies.open(this.names, Assertions::fail);
        Files.writeString(this.zip, "half of it");
        for (int i = 0; i < 2; i++) {
            Assertions.assertTrue(Assertions.assertThrows(IOException.class, () -> copies.renew(this.names)).getMessage().contains("city.zip"));
        }
        Files.delete(this.zip);
        Assertions.assertTrue(Assertions.assertThrows(IOException.class, () -> copies.renew(this.names)).getMessage().contains("There is no"));
        List<String> problems = new ArrayList<>();
        PackCopies next = copies();
        Assertions.assertEquals(List.of(this.folder), next.open(this.names, problems::add));
        Assertions.assertEquals(1, problems.size());
        write("one");
        Assertions.assertEquals(2, next.renew(this.names).size());
    }
}
