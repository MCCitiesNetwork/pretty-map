package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** With a font of a single letter: "b" is three dots wide and eight high, with one dot behind it. A space is four. */
class DisplayPicturesTest {

    private static final int NO_BACKGROUND = 0;
    private static final int RED = 0xffff0000;

    @TempDir
    private Path pack;

    @BeforeEach
    void write() throws IOException {
        Path font = this.pack.resolve("assets/minecraft/font/default.json");
        Files.createDirectories(font.getParent());
        Files.writeString(font, "{'providers':[{'type':'space','advances':{' ':4}},{'type':'bitmap','file':'minecraft:font/b.png','ascent':7,'chars':['b']}]}".replace('\'', '"'));
        BufferedImage picture = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < 24; i++) {
            picture.setRGB(i % 3, i / 3, 0xffffffff);
        }
        Path file = this.pack.resolve("assets/minecraft/textures/font/b.png");
        Files.createDirectories(file.getParent());
        ImageIO.write(picture, "png", file.toFile());
    }

    private DisplayPictures.@Nullable Painted paint(@NotNull DisplayText text) throws IOException {
        try (Assets assets = new Assets(List.of(this.pack), Logger.getLogger("test"))) {
            return new DisplayPictures(assets, Logger.getLogger("test")).paint(text);
        }
    }

    private DisplayPictures.Painted paint(@NotNull Object text, @NotNull String align, int lineWidth, int background, int opacity, boolean hasShadow) throws IOException {
        return paint(DisplayText.of(text, align, lineWidth, background, opacity, hasShadow, "fixed"));
    }

    /** Red, green, blue and how dense a dot is. */
    private static int dot(DisplayPictures.@NotNull Painted picture, int x, int y) {
        int at = (y * picture.wide() + x) * 4;
        return (picture.dots()[at + 3] & 255) << 24 | (picture.dots()[at] & 255) << 16 | (picture.dots()[at + 1] & 255) << 8 | picture.dots()[at + 2] & 255;
    }

    /** Where letters are in a row, one sign for each dot. */
    private static String row(DisplayPictures.@NotNull Painted picture, int y) {
        return IntStream.range(0, picture.wide()).mapToObj(x -> dot(picture, x, y) == 0 ? "." : "#").collect(Collectors.joining());
    }

    @Test
    void linesStandWhereTheirDisplaySays() throws IOException {
        String text = "bb b\nb";
        DisplayPictures.Painted middle = paint(text, "center", 200, NO_BACKGROUND, -1, false);
        // 3 and 1, 3 and 1, 4, 3 and 1, and a dot at each edge
        Assertions.assertEquals(18, middle.wide());
        Assertions.assertEquals(2 * 10 - 1 + 2, middle.high());
        Assertions.assertEquals("..................", row(middle, 0));
        Assertions.assertEquals(".###.###.....###..", row(middle, 1));
        Assertions.assertEquals(".###.###.....###..", row(middle, 8));
        Assertions.assertEquals("..................", row(middle, 9));
        Assertions.assertEquals(".......###........", row(middle, 11));
        Assertions.assertEquals(".###..............", row(paint(text, "left", 200, NO_BACKGROUND, -1, false), 11));
        Assertions.assertEquals(".............###..", row(paint(text, "right", 200, NO_BACKGROUND, -1, false), 11));
        Assertions.assertEquals(0xffffffff, dot(middle, 1, 1), "letters without a colour are white");
    }

    @Test
    void longLinesGoOnBelow() throws IOException {
        Assertions.assertArrayEquals(paint("bb\nbbb\nb", "left", 200, RED, -1, false).dots(), paint("bb bbb b", "left", 12, RED, -1, false).dots(), "at spaces, which go");
        Assertions.assertArrayEquals(paint("bbb\nbbb\nb", "left", 200, RED, -1, false).dots(), paint("bbbbbbb", "left", 15, RED, -1, false).dots(), "a long word anywhere");
        Assertions.assertArrayEquals(paint("b\nbbb\nb", "left", 200, RED, -1, false).dots(), paint("b bbbb", "left", 12, RED, -1, false).dots());
        Assertions.assertEquals(2 + 6 * 10 - 1, paint("bbbbbb", "left", 0, RED, -1, false).high(), "always at least one letter");
        Assertions.assertEquals(2 + 2 * 10 - 1, paint("b\n", "left", 200, RED, -1, false).high(), "a break at the end makes one more line");
        Assertions.assertEquals(2 + 10 - 1, paint("bbb ", "left", 12, RED, -1, false).high(), "and a space none");
    }

    @Test
    void theBackgroundReachesADotBeyond() throws IOException {
        DisplayPictures.Painted panel = paint(" ", "center", 200, 0x80ff0000, -1, false);
        Assertions.assertEquals(List.of(6, 11), List.of(panel.wide(), panel.high()));
        // Half as bright, as it is half as dense
        Assertions.assertEquals(0x80800000, dot(panel, 0, 0));
        Assertions.assertEquals(0x80800000, dot(panel, 4, 9));
        Assertions.assertEquals(0, dot(panel, 5, 5));
        Assertions.assertEquals(0, dot(panel, 3, 10));
        Assertions.assertEquals(0xffff0000, dot(paint("b", "center", 200, RED, 0, false), 1, 1), "letters may be gone");
    }

    @Test
    void lettersMayBeFaintAndHaveAShadow() throws IOException {
        DisplayPictures.Painted faint = paint(Map.of("text", "b", "color", "#00ff00"), "center", 200, NO_BACKGROUND, 128, true);
        Assertions.assertEquals(0x80008000, dot(faint, 1, 1));
        Assertions.assertEquals(0x80002000, dot(faint, 4, 9), "the shadow has a quarter of the light");
        Assertions.assertEquals(0, dot(faint, 4, 1));
    }

    @Test
    void whatNobodyCanSeeHasNoPicture() throws IOException {
        Assertions.assertNull(paint("", "center", 200, RED, -1, false));
        Assertions.assertNull(paint(" ", "center", 200, NO_BACKGROUND, -1, false));
        Assertions.assertNull(paint("b", "center", 200, NO_BACKGROUND, 25, true));
        Assertions.assertNull(paint(" ", "center", 200, 0x19ff0000, -1, false));
        Assertions.assertNull(paint("b\n".repeat(4000), "center", 200, RED, -1, false), "far too large");
    }
}
