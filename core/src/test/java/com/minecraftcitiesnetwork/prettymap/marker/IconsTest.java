package com.minecraftcitiesnetwork.prettymap.marker;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IconsTest {

    @TempDir
    private Path folder;

    /** The beginning of a PNG file, which is all that is looked at. */
    private static byte @NotNull [] png(int width, int height) {
        return ByteBuffer.allocate(24).putLong(0x89504E470D0A1A0AL).putLong(0).putInt(width).putInt(height).array();
    }

    private @NotNull Icons read(int problems) throws IOException {
        Icons icons = new Icons(this.folder);
        Reading reading = icons.read();
        Assertions.assertEquals(problems, reading.problems().size(), () -> reading.problems().toString());
        reading.show().run();
        return icons;
    }

    @Test
    void theOwnersIconsAreRead() throws IOException {
        Files.createDirectories(this.folder.resolve("icons"));
        Files.write(this.folder.resolve("icons/house.png"), png(48, 48));
        Icons icons = read(0);
        Assertions.assertArrayEquals(png(48, 48), icons.get("house"));
        Assertions.assertNull(icons.app());
    }

    @Test
    void theIconOfTheAppIsASquareOfAUsefulSize() throws IOException {
        Path file = this.folder.resolve("app-icon.png");
        for (int side : new int[] {192, 512, 1024}) {
            Files.write(file, png(side, side));
            Assertions.assertArrayEquals(png(side, side), read(0).app());
        }
        for (byte[] wrong : new byte[][] {png(191, 191), png(1025, 1025), png(512, 511), new byte[30], new byte[0]}) {
            Files.write(file, wrong);
            Assertions.assertNull(read(1).app());
        }
    }
}
