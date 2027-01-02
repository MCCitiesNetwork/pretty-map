package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PacksTest {

    private static final String WINGS = "entity/wings";

    @TempDir
    private Path folder;

    private @NotNull Path pack(@NotNull String name, @NotNull String content) throws IOException {
        Path file = this.folder.resolve(name).resolve("assets/minecraft/textures/" + WINGS + ".png");
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return this.folder.resolve(name);
    }

    private static @NotNull Packs packs(@NotNull Path own) {
        return new Packs(List.of(own), block -> Map.of(), Map.of(), Logger.getAnonymousLogger());
    }

    private static @NotNull String text(byte[] file) {
        return new String(file, StandardCharsets.UTF_8);
    }

    @Test
    void aTextureComesFromThePackThatWins() throws IOException {
        Packs packs = packs(pack("game", "plain"));
        Assertions.assertEquals("plain", text(packs.texture(WINGS)));
        packs.add(List.of(pack("module", "golden")));
        Assertions.assertEquals("golden", text(packs.texture(WINGS)));
        packs.add(List.of());
        Assertions.assertEquals("plain", text(packs.texture(WINGS)));
    }

    @Test
    void whatNoPackHasIsNull() throws IOException {
        Assertions.assertNull(packs(pack("game", "plain")).texture("entity/other"));
    }

    @Test
    void askingForATextureDoesNotCountAsReadingThePacks() throws IOException {
        Packs packs = packs(pack("game", "plain"));
        packs.texture(WINGS);
        Assertions.assertTrue(packs.isOther());
    }
}
