package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The page with files of its owner in place of its own, and beside them. */
class OwnPageTest {

    private static final MapServer.Known KNOWN = new MapServer.Known("{\"about\":1}", Map.of(), new MapServer.Card("Map", "", false, false, "", null));

    @TempDir
    private Path settings;
    private PageFiles files;

    @BeforeEach
    void open() throws IOException {
        this.files = new PageFiles();
    }

    private void write(@NotNull String name, @NotNull String text) throws IOException {
        Path file = this.settings.resolve("page").resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    private void delete(@NotNull String name) throws IOException {
        Files.delete(this.settings.resolve("page").resolve(name));
    }

    private void use() throws IOException {
        this.files.use(OwnFiles.read(this.settings, ""));
    }

    private @NotNull String page(boolean isBuiltIn) throws IOException {
        return new String(Pack.unzip(this.files.start(KNOWN, "", isBuiltIn).packed()), StandardCharsets.UTF_8);
    }

    private @NotNull String page() throws IOException {
        return page(false);
    }

    private @NotNull String text(@NotNull String path) throws IOException {
        return new String(Pack.unzip(Objects.requireNonNull(this.files.find(path), path).packed()), StandardCharsets.UTF_8);
    }

    private static @NotNull String original(@NotNull String name) throws IOException {
        return new String(Objects.requireNonNull(PageFiles.read("/" + name)), StandardCharsets.UTF_8);
    }

    /** As the command makes it, with something added at its end. */
    private void copy(@NotNull String name, @NotNull String more) throws IOException {
        Path copy = OwnFiles.copy(this.settings, name, original(name).getBytes(StandardCharsets.UTF_8), "1.0");
        Files.writeString(copy, Files.readString(copy) + more);
    }

    private void makeOld(@NotNull String name) throws IOException {
        Path file = this.settings.resolve("page").resolve(name);
        Files.writeString(file, Files.readString(file).replaceFirst(", [0-9a-f]{12}\\.", ", 000000000000."));
    }

    private @NotNull String onlyProblem() {
        Assertions.assertEquals(1, this.files.problems().size(), this.files.problems().toString());
        return this.files.problems().getFirst();
    }

    @Test
    void withoutOwnFilesNothingIsDifferent() throws IOException {
        String before = page();
        String version = this.files.version();
        Assertions.assertFalse(before.contains("own files"), "what is only for own files is not even sent");
        Assertions.assertFalse(before.contains("ownFiles"));
        Assertions.assertFalse(before.contains("extra."));
        use();
        Assertions.assertEquals(before, page());
        Assertions.assertEquals(before, page(true));
        write("Bad Name.js", "");
        use();
        Assertions.assertEquals(before, page());
        Assertions.assertEquals(version, this.files.version());
        write("map.css", "a {}");
        use();
        Assertions.assertNotEquals(version, this.files.version());
        delete("map.css");
        use();
        Assertions.assertEquals(before, page());
        Assertions.assertEquals(version, this.files.version());
        Assertions.assertEquals(List.of(), this.files.used());
    }

    @Test
    void ownFilesTakeThePlaceOfThoseOfThePage() throws IOException {
        copy("map.css", "/* mine */");
        copy("camera.js", "// mine");
        use();
        Assertions.assertEquals(List.of("camera.js", "map.css"), this.files.used());
        Assertions.assertEquals(List.of(), this.files.problems());
        String folder = "/page/" + this.files.version();
        Assertions.assertTrue(page().contains("\"" + folder.substring(1) + "/map.css\""));
        Assertions.assertTrue(text(folder + "/map.css").endsWith("/* mine */"));
        Assertions.assertTrue(text(folder + "/camera.js").endsWith("// mine"));
        Assertions.assertTrue(text("/camera.js").endsWith("// mine"), "also without the version");
        Assertions.assertEquals(original("city.js"), text(folder + "/city.js"));
        Assertions.assertTrue(Objects.requireNonNull(this.files.find(folder + "/map.css")).isFixed());
        Assertions.assertTrue(page().contains("{\"names\":[\"camera.js\",\"map.css\"]"));
    }

    @Test
    void theBuiltInPageCanBeOpenedBesides() throws IOException {
        String version = this.files.version();
        copy("map.css", "/* mine */");
        write("extra.html", "<p>Mine</p>");
        use();
        String page = page(true);
        Assertions.assertTrue(page.contains("\"page/" + version + "/map.css\""));
        Assertions.assertFalse(page.contains("<p>Mine</p>"));
        // Or it would open again and again to get the other one
        Assertions.assertTrue(page.contains("{\"names\":[],\"version\":\"" + this.files.version() + "\"}"));
        Assertions.assertEquals(original("map.css"), text("/page/" + version + "/map.css"));
        Assertions.assertTrue(Objects.requireNonNull(this.files.find("/page/" + version + "/map.css")).isFixed());
        Assertions.assertFalse(Objects.requireNonNull(this.files.find("/page/0/map.css")).isFixed());
    }

    @Test
    void eachChangeOfAnyFileIsAnotherVersion() throws IOException {
        Set<String> versions = new HashSet<>(Set.of(this.files.version()));
        for (String name : new String[] {"map.css", "extra.html", "extra.js", "own/logo.png", "own/data.json"}) {
            for (String text : new String[] {"a", "b"}) {
                write(name, text);
                use();
                Assertions.assertTrue(versions.add(this.files.version()), name);
                String now = this.files.version();
                use();
                Assertions.assertEquals(now, this.files.version(), "the same files are the same version");
            }
        }
        copy("index.html", "");
        use();
        Assertions.assertTrue(versions.add(this.files.version()));
    }

    @Test
    void whatIsAddedLoadsAfterAllElse() throws IOException {
        write("extra.html", "<div id=\"mine\">$1 \\ <img src=\"own/logo.png\"><img src='./other.png'></div><!-- never ends");
        write("extra.js", "import { onClick } from './land.js';\nimport './own/more.js';");
        write("own/more.js", "import { panel } from '../panel.js';");
        write("own/logo.png", "png");
        use();
        Assertions.assertEquals(List.of(), this.files.problems());
        String folder = "page/" + this.files.version() + "/";
        String page = page();
        Assertions.assertTrue(page.contains("<div id=\"mine\">$1 \\ <img src=\"" + folder + "own/logo.png\"><img src='./other.png'></div>"), page);
        // Whatever is open there closes nothing of ours
        Assertions.assertTrue(page.indexOf("<div id=\"mine\">") > page.lastIndexOf("start.js"));
        int script = page.indexOf("<script type=\"module\" data-cfasync=\"false\" src=\"" + folder + "extra.js\"></script>");
        Assertions.assertTrue(script > page.indexOf("/relief.js\"></script>") && script < page.indexOf("</template>"));
        Assertions.assertEquals("png", text("/" + folder + "own/logo.png"));
        Assertions.assertEquals("png", text("/own/logo.png"));
        Assertions.assertNull(this.files.find("/own/other.png"));
    }

    @Test
    void anOutdatedCopyIsNotUsedAndTheOwnerHearsHowToMakeItAnew() throws IOException {
        copy("map.css", "/* mine */");
        makeOld("map.css");
        String before = page();
        use();
        Assertions.assertEquals(before, page());
        Assertions.assertTrue(onlyProblem().contains("map.css") && onlyProblem().contains("1.0") && onlyProblem().contains("/prettymap page map.css"), onlyProblem());
        // Without the line it is the owner who knows
        Path file = this.settings.resolve("page/map.css");
        Files.writeString(file, Files.readString(file).replaceFirst(".*\n", ""));
        use();
        Assertions.assertEquals(List.of("map.css"), this.files.used());
    }

    @Test
    void scriptsThatMayNeedEachOtherAreUsedTogetherOrNotAtAll() throws IOException {
        copy("panel.js", "// mine");
        copy("index.html", "<!-- mine -->");
        copy("measure.js", "// mine");
        copy("map.css", "/* mine */");
        write("extra.js", "// mine");
        use();
        Assertions.assertEquals(List.of("extra.js", "index.html", "map.css", "measure.js", "panel.js"), this.files.used());
        makeOld("measure.js");
        use();
        Assertions.assertEquals(List.of("extra.js", "map.css"), this.files.used());
        Assertions.assertEquals(3, this.files.problems().size(), this.files.problems().toString());
        Assertions.assertTrue(this.files.problems().stream().anyMatch(problem -> problem.contains("panel.js") && problem.contains("measure.js")));
    }

    @Test
    void anIndexWithoutThePlacesOfTheServerIsNotUsed() throws IOException {
        String before = page();
        write("index.html", original("index.html").replace("const known = null;", ""));
        use();
        Assertions.assertTrue(onlyProblem().contains("const known = null;"), onlyProblem());
        Assertions.assertEquals(before, page());
        // Half of it, as when an upload breaks off
        write("index.html", original("index.html").substring(0, 12_000));
        use();
        Assertions.assertEquals(before, page());
        write("index.html", original("index.html").replace("\"camera.js\"", "\"none.js\""));
        use();
        Assertions.assertTrue(onlyProblem().contains("none.js"), onlyProblem());
        Assertions.assertEquals(before, page());
        write("index.html", original("index.html").replace("\n", "\r\n").replace("<canvas", "<p>Mine</p><canvas"));
        use();
        Assertions.assertEquals(List.of(), this.files.problems(), "editors on Windows end lines in another way");
        Assertions.assertTrue(page().contains("<p>Mine</p>"));
        Assertions.assertFalse(page().contains("<!-- s"));
        Assertions.assertTrue(page().contains("const known = {\"about\":1};"));
        Assertions.assertTrue(page().contains("\"page/" + this.files.version() + "/camera.js\""));
    }

    @Test
    void aScriptThatLoadsWhatIsNotThereIsNotUsed() throws IOException {
        copy("panel.js", "\nimport './own/lost.js';\n");
        use();
        Assertions.assertTrue(onlyProblem().contains("own/lost.js"), onlyProblem());
        Assertions.assertEquals(List.of(), this.files.used());
        write("own/lost.js", "import { gone } from '../land.js';");
        use();
        Assertions.assertTrue(onlyProblem().contains("gone") && onlyProblem().contains("land.js") && onlyProblem().contains("own/lost.js"), onlyProblem());
        Assertions.assertEquals(List.of("own/lost.js"), this.files.used());
        write("own/lost.js", "import { onClick } from '../land.js';");
        use();
        Assertions.assertEquals(List.of("own/lost.js", "panel.js"), this.files.used());
        write("own/data.json", "{}");
        write("extra.js", "import data from './own/data.json' with { type: 'json' };");
        use();
        Assertions.assertEquals(List.of(), this.files.problems());
        write("extra.js", "import { onClick, never } from './land.js';");
        use();
        Assertions.assertTrue(onlyProblem().contains("extra.js") && onlyProblem().contains("never"), onlyProblem());
        Assertions.assertFalse(page().contains("extra.js\">"));
    }

    @Test
    void filesOfModulesCanBeReplacedWhileTheModuleIsThere() throws IOException {
        write("sample/sample.css", "mine");
        use();
        Assertions.assertFalse(page().contains("sample/sample.css\">"));
        this.files.show(List.of(new PagePart("sample", OwnPageTest.class, key -> null)));
        Assertions.assertTrue(this.files.originals().contains("sample/more.js"));
        String folder = "/page/" + this.files.version() + "/sample/";
        Assertions.assertTrue(page().contains(folder.substring(1) + "sample.css"));
        Assertions.assertEquals("mine", text(folder + "sample.css"));
        Assertions.assertNotNull(this.files.find(folder + "sample.js"));
        this.files.show(List.of());
        Assertions.assertFalse(this.files.originals().contains("sample/more.js"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new PagePart("own", OwnPageTest.class, key -> null), "that is the owner's");
    }

    @Test
    void aLargeStyleIsAFileOfItsOwn() throws IOException {
        write("own/a.png", "png");
        this.files.use(OwnFiles.read(this.settings, "a { background: url(own/a.png) } b { background: url('icons/b.png') } c { background: url(\"data:x\") }"));
        String folder = "page/" + this.files.version() + "/";
        String page = page();
        int style = page.indexOf("<link rel=\"stylesheet\" href=\"" + folder + "style.css\">");
        Assertions.assertTrue(style > page.indexOf("map.css\">") && style < page.indexOf("<style id=\"own\">"));
        // It lies two folders further down than the page
        Assertions.assertEquals("a { background: url(own/a.png) } b { background: url('../../icons/b.png') } c { background: url(\"data:x\") }",
                text("/" + folder + "style.css"));
    }

    @Test
    void everyFileOfThePageCanBeCopied() throws IOException {
        Set<String> names = this.files.originals();
        try (Stream<Path> all = Files.list(Path.of("src/main/resources/web"))) {
            Assertions.assertEquals(all.map(file -> file.getFileName().toString()).filter(name -> !name.equals("app.png")).collect(Collectors.toSet()),
                    names);
        }
        for (String name : names) {
            copy(name, "");
        }
        use();
        Assertions.assertEquals(List.of(), this.files.problems());
        Assertions.assertEquals(List.copyOf(names), this.files.used());
        Assertions.assertArrayEquals(this.files.original("map.css"), original("map.css").getBytes(StandardCharsets.UTF_8));
        Assertions.assertNull(this.files.original("app.png"));
    }
}
