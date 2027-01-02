package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OwnFilesTest {

    @TempDir
    private Path settings;

    private void write(@NotNull String name, @NotNull String text) throws IOException {
        Path file = this.settings.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private @NotNull OwnFiles read() {
        return OwnFiles.read(this.settings, "");
    }

    /** Reads the folder with one file in it that must not count, and gives back why. */
    private @NotNull String whyNot(@NotNull String name, @NotNull String text) throws IOException {
        write("page/" + name, text);
        OwnFiles own = read();
        Assertions.assertEquals(Set.of(), own.files().keySet());
        Assertions.assertEquals(1, own.problems().size(), own.problems().toString());
        Files.delete(this.settings.resolve("page/" + name));
        return own.problems().getFirst();
    }

    @Test
    void withoutTheFolderThereIsNothingAndNobodyMakesIt() {
        Assertions.assertEquals(Set.of(), read().files().keySet());
        Assertions.assertEquals(List.of(), read().problems());
        Assertions.assertTrue(Files.notExists(this.settings.resolve("page")));
    }

    @Test
    void filesAreFoundByTheirNamesFromTheFolder() throws IOException {
        write("page/map.css", "a");
        write("page/players/players.css", "b");
        write("page/own/fonts/some_font-2.min.woff2", "c");
        write("page/.DS_Store", "d");
        write("page/._map.css", "d");
        write("page/.git/config.js", "d");
        write("secret.js", "d");
        OwnFiles own = read();
        Assertions.assertEquals(Set.of("map.css", "players/players.css", "own/fonts/some_font-2.min.woff2"), own.files().keySet());
        Assertions.assertEquals("b", new String(own.files().get("players/players.css").content(), StandardCharsets.UTF_8));
        Assertions.assertEquals(List.of(), own.problems(), "what computers put there themselves is no mistake");
    }

    @Test
    void oddNamesAreLeftOutAndSaid() throws IOException {
        Assertions.assertTrue(whyNot("Map.css", "a").contains("lowercase letters"));
        Assertions.assertTrue(whyNot("Own/map.css", "a").contains("lowercase letters"));
        Files.delete(this.settings.resolve("page/Own"));
        Assertions.assertTrue(whyNot("a b.css", "a").contains("lowercase letters"));
        Assertions.assertTrue(whyNot("notes.php", "a").contains("php"));
        Assertions.assertTrue(whyNot("LICENSE", "a").contains("LICENSE"));
        // The map answers there itself
        Assertions.assertTrue(whyNot("map.json", "{}").contains("map.json"));
        Assertions.assertTrue(whyNot("data/a.json", "{}").contains("data"));
        Files.delete(this.settings.resolve("page/data"));
        Assertions.assertTrue(whyNot("style.css", "a").contains("settings/style.css"));
        Assertions.assertTrue(whyNot("a/b/c/d/e/f.js", "a").contains("deep"));
    }

    @Test
    void linksLeadNowhere() throws IOException {
        write("secret.json", "private");
        write("other/secret.json", "private");
        Files.createDirectories(this.settings.resolve("page"));
        Files.createSymbolicLink(this.settings.resolve("page/a.json"), this.settings.resolve("secret.json"));
        Files.createSymbolicLink(this.settings.resolve("page/b"), this.settings.resolve("other"));
        OwnFiles own = read();
        Assertions.assertEquals(Set.of(), own.files().keySet());
        Assertions.assertEquals(2, own.problems().size(), own.problems().toString());
        Assertions.assertTrue(own.problems().stream().allMatch(problem -> problem.contains("link")));
    }

    @Test
    void theFolderItselfIsNoLinkEither() throws IOException {
        write("other/a.js", "private");
        Files.createSymbolicLink(this.settings.resolve("page"), this.settings.resolve("other"));
        Assertions.assertEquals(Set.of(), read().files().keySet());
        Assertions.assertEquals(1, read().problems().size());
        Assertions.assertThrows(IOException.class, () -> OwnFiles.copy(this.settings, "map.css", new byte[0], "1.0"));
        Assertions.assertTrue(Files.notExists(this.settings.resolve("other/map.css")));
    }

    @Test
    void whatIsTooLargeIsLeftOut() throws IOException {
        Assertions.assertTrue(whyNot("a.js", " ".repeat(OwnFiles.LARGEST + 1)).contains("MB"));
        Assertions.assertTrue(whyNot("index.html", " ".repeat(OwnFiles.LARGEST_HTML + 1)).contains("KB"));
        Assertions.assertTrue(whyNot("extra.html", " ".repeat(OwnFiles.LARGEST_HTML + 1)).contains("KB"));
        for (int i = 0; i < 5; i++) {
            write("page/own/" + i + ".js", " ".repeat(OwnFiles.LARGEST));
        }
        OwnFiles own = read();
        Assertions.assertEquals(4, own.files().size());
        Assertions.assertEquals(1, own.problems().size(), own.problems().toString());
    }

    @Test
    void aFileThatCannotBeReadDoesNotSpoilTheOthers() throws IOException {
        write("page/a.js", "a");
        write("page/b.js", "b");
        Path file = this.settings.resolve("page/a.js");
        Assumptions.assumeTrue(file.toFile().setReadable(false) && !Files.isReadable(file));
        OwnFiles own = read();
        Assertions.assertEquals(Set.of("b.js"), own.files().keySet());
        Assertions.assertTrue(own.problems().getFirst().contains("a.js"), own.problems().toString());
    }

    @Test
    void aCopySaysWhereItIsFromAndNeverReplacesAnything() throws IOException {
        byte[] original = "body {}\n".getBytes(StandardCharsets.UTF_8);
        Path copy = OwnFiles.copy(this.settings, "players/players.css", original, "1.2.3");
        String text = Files.readString(copy);
        Assertions.assertTrue(text.startsWith("/* ") && text.lines().findFirst().orElse("").endsWith(" */"), text);
        Assertions.assertTrue(text.endsWith("\nbody {}\n"));
        Origin origin = read().files().get("players/players.css").origin();
        Assertions.assertNotNull(origin);
        Assertions.assertEquals("1.2.3", origin.version());
        Assertions.assertEquals(Origin.hashOf(original), origin.hash());
        Files.writeString(copy, "mine");
        Assertions.assertThrows(FileAlreadyExistsException.class, () -> OwnFiles.copy(this.settings, "players/players.css", original, "1.2.4"));
        Assertions.assertEquals("mine", Files.readString(copy));
        Assertions.assertNull(read().files().get("players/players.css").origin());
    }

    @Test
    void everyKindOfFileCanSayWhereItIsFrom() {
        byte[] html = "<!doctype html>\n".getBytes(StandardCharsets.UTF_8);
        for (String name : new String[] {"index.html", "a.js", "a.css", "a.svg"}) {
            Origin origin = Origin.of(Origin.mark(name, html, "0.1.6-SNAPSHOT"));
            Assertions.assertNotNull(origin, name);
            Assertions.assertEquals("0.1.6-SNAPSHOT", origin.version());
        }
        Assertions.assertArrayEquals(html, Origin.mark("a.png", html, "1.0"), "a picture has no lines");
        byte[] declared = "<?xml version=\"1.0\"?><svg/>".getBytes(StandardCharsets.UTF_8);
        Assertions.assertArrayEquals(declared, Origin.mark("a.svg", declared, "1.0"), "it would not be drawn any more");
        // Editors on Windows change the ends of lines, and some begin a file with an invisible sign
        String marked = '\uFEFF' + new String(Origin.mark("index.html", html, "1.0"), StandardCharsets.UTF_8).replace("\n", "\r\n");
        Assertions.assertNotNull(Origin.of(marked.getBytes(StandardCharsets.UTF_8)));
        Assertions.assertEquals(Origin.hashOf("a\nb".getBytes(StandardCharsets.UTF_8)), Origin.hashOf("a\r\nb".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void onlyALargeStyleIsAFileOfItsOwn() {
        Assertions.assertEquals(Set.of("style.css"), OwnFiles.read(this.settings, "a {}").files().keySet());
    }

    @Test
    void aScriptIsAskedWhatItLoads() {
        OwnFile script = OwnFile.of("own/deep/a.js", """
                // import './not-this.js'
                /*
                import './nor-this.js';
                */
                import { a, b as c } from '../b.js';
                import d, {
                	e,
                } from "../../land.js";
                import * as f from './f.js?v=1';
                import './g.js';
                export { h } from './h.js';
                import three from 'https://example.com/three.js';
                export const url = './picture.js';
                const later = () => import('./later.js');
                """.getBytes(StandardCharsets.UTF_8));
        Assertions.assertEquals(List.of(new OwnFile.Load("own/b.js", List.of("a", "b")), new OwnFile.Load("land.js", List.of("default", "e")),
                new OwnFile.Load("own/deep/f.js", List.of()), new OwnFile.Load("own/deep/g.js", List.of()),
                new OwnFile.Load("own/deep/h.js", List.of("h"))), script.loads());
        Assertions.assertEquals(List.of(), OwnFile.of("a.js", "import '../../x.js';".getBytes(StandardCharsets.UTF_8)).loads(), "that is outside");
        Assertions.assertEquals(List.of(), OwnFile.of("a.css", "import './x.js';".getBytes(StandardCharsets.UTF_8)).loads());
    }
}
