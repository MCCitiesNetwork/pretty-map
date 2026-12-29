package com.minecraftcitiesnetwork.prettymap.settings;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.spongepowered.configurate.ConfigurationNode;

/** Servers that already have a map must notice nothing of the new folders. */
class OldFolderTest {

    private static final Logger LOGGER = Logger.getAnonymousLogger();

    @TempDir
    private Path root;
    private PluginFolder folder;

    @BeforeEach
    void start() {
        this.folder = new PluginFolder(this.root);
    }

    private void put(@NotNull String file, @NotNull String text) {
        try {
            Files.createDirectories(this.root.resolve(file).getParent());
            Files.writeString(this.root.resolve(file), text);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static @NotNull String resource(@NotNull String name) throws IOException {
        try (InputStream in = OldFolderTest.class.getResourceAsStream(name)) {
            return new String(Objects.requireNonNull(in).readAllBytes());
        }
    }

    /** All files with what is in them, by their places. */
    private @NotNull Map<String, String> all() throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> walk = Files.walk(this.root)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                files.put(this.root.relativize(file).toString(), Files.readString(file));
            }
        }
        return files;
    }

    private void putAll() throws IOException {
        put("settings.yml", resource("/settings-0.1.5.yml").replace("title: Map\n", "title: \"it's $1\"\n"));
        put("markers.yml", "layers: {} # mine");
        put("by-command.properties", "accept-mojang-download=true\nlink=map.example.com\n");
        put("icons/house.png", "a house");
        put("app-icon.png", "the app");
        put("preview.png", "a preview");
        put("map/world.txt", "overworld");
        put("map/worlds/the_nether/0/1_1.gz", "a piece");
        put("cache/minecraft-1.jar", "the game");
        put("defaults/settings.yml", "old");
        put("modules/prettymap-realty.jar", "a jar");
        put("modules/realty/config.yml", "other-plots: true # mine");
        put("modules/realty/defaults/config.yml", "old");
        put("modules/players/config.yml", "faces: false");
        put("modules/players/faces/ab.png", "a face");
        put("modules/nexo/pack-1.zip", "a pack");
    }

    @Test
    void everythingFindsItsPlace() throws IOException {
        putAll();
        OldFolder.move(this.folder, LOGGER);
        Map<String, String> now = all();
        Assertions.assertEquals(List.of("generated/cache/minecraft-1.jar", "generated/map/world.txt", "generated/map/worlds/the_nether/0/1_1.gz",
                "generated/nexo/pack-1.zip", "generated/players/faces/ab.png", "modules/prettymap-realty.jar", "settings/app-icon.png",
                "settings/by-command.properties", "settings/icons/house.png", "settings/markers.yml", "settings/messages.yml", "settings/modules/players.yml",
                "settings/modules/realty.yml", "settings/old/app-icon.png", "settings/old/by-command.properties", "settings/old/icons/house.png",
                "settings/old/markers.yml", "settings/old/modules/players.yml", "settings/old/modules/realty.yml", "settings/old/preview.png",
                "settings/old/settings.yml", "settings/page.yml", "settings/preview.png", "settings/server.yml", "settings/web.yml",
                "settings/worlds.yml"), List.copyOf(now.keySet()));
        Assertions.assertEquals("other-plots: true # mine", now.get("settings/modules/realty.yml"), "as its owner wrote it");
        Assertions.assertEquals("layers: {} # mine", now.get("settings/markers.yml"));
        Assertions.assertTrue(now.get("settings/web.yml").contains("# Where the map can be opened"), "with what it says about each setting");
        PrettyMapSettings settings = new SettingsLoader(this.folder, LOGGER).load().with(new Choices(this.folder));
        Assertions.assertEquals("it's $1", settings.page().title());
        Assertions.assertTrue(settings.server().acceptMojangDownload());
        Assertions.assertEquals("https://map.example.com", settings.web().link());
        OldFolder.move(this.folder, LOGGER);
        Map<String, String> again = all();
        again.keySet().removeIf(file -> file.startsWith("generated/defaults/"));
        Assertions.assertEquals(now, again, "nothing is left to do");
    }

    /** The same names stand in the old file and the new ones, so both can be read in the same way. */
    @ParameterizedTest
    @ValueSource(strings = {"", """
            accept-mojang-download: true
            worlds:
              - {world: city, title: 'My "City": #1', middle-x: -5, middle-z: 7, radius: 900, radius-z: 500, globe: whole, start: {x: 1, blocks: 400, view: 3d}}
              - world: minecraft:the_nether
                radius: 100
            title: "Stadt: Köln # 1 {x}"
            only-flat: true
            time-of-day: World
            icon-names: always
            icon-names-side: left
            copy-coordinates-as: '{x}, {z}'
            address: 127.0.0.1
            port: 9000
            link: map.example.com
            link-previews: false
            certificate: a/b.pem
            certificate-key: a/c.pem
            web-api: true
            core-percent: 300
            resource-packs:
              - packs/a b.zip
              - packs/c.zip
            aliases: []
            """, """
            worlds:
              - world: world
            title: 007
            link:
            resource-packs: []
            address: 0.0.0.0
            """})
    void allSettingsSayTheSameAsBefore(@NotNull String written) throws IOException {
        put("settings.yml", written.isEmpty() ? resource("/settings-0.1.5.yml") : written);
        ConfigurationNode before = SettingsFile.load(this.root.resolve("settings.yml"));
        // As it was before: without that line there is the usual other name
        if (before.node("aliases").virtual()) {
            before.node("aliases").setList(String.class, List.of("map"));
        }
        PrettyMapSettings wanted = new PrettyMapSettings(Objects.requireNonNull(before.node("worlds").getList(WorldSettings.class)),
                Objects.requireNonNull(before.get(PageSettings.class)), Objects.requireNonNull(before.get(WebSettings.class)),
                Objects.requireNonNull(before.get(ServerSettings.class)), Messages.english(), "");
        OldFolder.move(this.folder, LOGGER);
        Assertions.assertEquals(wanted, new SettingsLoader(this.folder, LOGGER).load());
    }

    @Test
    void aFileFromWhenThereWasOnlyOneWorldStillWorks() throws IOException {
        put("settings.yml", resource("/settings-one-world.yml"));
        OldFolder.move(this.folder, LOGGER);
        PrettyMapSettings settings = new SettingsLoader(this.folder, LOGGER).load();
        Assertions.assertEquals(List.of(new WorldSettings("world", null, 0, 0, 3000, 0, null, null)), settings.worlds());
        Assertions.assertEquals(List.of("map"), settings.server().aliases());
    }

    /** Whatever was done when it stopped, the next start gets to the same end. */
    @Test
    void aCrashInBetweenDoesNoHarm() throws IOException {
        putAll();
        Map<String, String> before = all();
        OldFolder.move(this.folder, LOGGER);
        Map<String, String> end = all();
        List<Consumer<Path>> crashes = List.of(
                root -> put("settings.new/page.yml", "tit"),
                root -> restore(end, "settings/", "settings/old/"),
                root -> {
                    restore(end, "settings/", "settings/old/");
                    rename("map", "generated/map");
                },
                root -> {
                    restore(end, "settings/", "settings/old/");
                    rename("map", "generated/map");
                    rename("cache", "generated/cache");
                    rename("settings.yml", "settings/old/settings.yml");
                });
        for (Consumer<Path> crash : crashes) {
            clear();
            before.forEach(this::put);
            crash.accept(this.root);
            OldFolder.move(this.folder, LOGGER);
            Assertions.assertEquals(end, all());
        }
    }

    private void restore(@NotNull Map<String, String> files, @NotNull String in, @NotNull String butNot) {
        files.forEach((name, text) -> {
            if (name.startsWith(in) && !name.startsWith(butNot)) {
                put(name, text);
            }
        });
    }

    private void rename(@NotNull String from, @NotNull String to) {
        try {
            Files.createDirectories(this.root.resolve(to).getParent());
            Files.move(this.root.resolve(from), this.root.resolve(to));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private void clear() throws IOException {
        try (Stream<Path> walk = Files.walk(this.root)) {
            for (Path file : walk.filter(file -> !file.equals(this.root)).sorted((a, b) -> b.compareTo(a)).toList()) {
                Files.delete(file);
            }
        }
    }

    @Test
    void settingsThatCannotBeReadStayWhereTheyAre() throws IOException {
        putAll();
        put("settings.yml", "worlds: [\ntitle: {");
        Map<String, String> before = all();
        Assertions.assertThrows(IOException.class, () -> OldFolder.move(this.folder, LOGGER));
        Assertions.assertTrue(Files.notExists(this.folder.settings()));
        Map<String, String> now = all();
        now.keySet().removeIf(name -> name.startsWith("settings.new/"));
        Assertions.assertEquals(before, now);
    }

    @Test
    void aMapThatCannotBeMovedIsStillFound() throws IOException {
        putAll();
        // Nothing can be renamed into a folder that is closed
        Files.createDirectories(this.folder.generated());
        Assumptions.assumeTrue(this.folder.generated().toFile().setWritable(false) && !Files.isWritable(this.folder.generated()));
        try {
            OldFolder.move(this.folder, LOGGER);
            Assertions.assertEquals(this.root.resolve("map"), this.folder.map());
            Assertions.assertTrue(Files.exists(this.folder.map().resolve("world.txt")));
        } finally {
            Assertions.assertTrue(this.folder.generated().toFile().setWritable(true));
        }
    }

    @Test
    void aNewFolderStaysNew() throws IOException {
        put("modules/prettymap-realty.jar", "a jar");
        OldFolder.move(this.folder, LOGGER);
        Assertions.assertEquals(List.of("modules/prettymap-realty.jar"), List.copyOf(all().keySet()));
        Assertions.assertEquals(this.folder.generated().resolve("map"), this.folder.map());
    }
}
