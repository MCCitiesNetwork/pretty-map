package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** With a font of four letters: "a" is one dot wide, "b" three, "c" has a picture twice as fine, and a space is four. */
class SignPicturesTest {

    private static final int CENTRE = SignPictures.WIDE / 2;
    private static final int MIDDLE = SignPictures.HIGH / 2;

    @TempDir
    private Path pack;

    @BeforeEach
    void write() throws IOException {
        font("default", "{'type':'reference','id':'minecraft:include/more'},{'type':'bitmap','file':'minecraft:font/fine.png','ascent':7,'chars':['cb']},"
                + "{'type':'space','advances':{' ':9}},{'type':'unihex','hex_file':'none'},{'type':'bitmap','file':'minecraft:font/not_there.png','ascent':7,'chars':['z']},{'broken':1}");
        font("include/more", "{'type':'space','advances':{' ':4}},{'type':'bitmap','file':'minecraft:font/plain.png','ascent':7,'chars':['ab']},"
                + "{'type':'reference','id':'minecraft:default'},{'type':'space','filter':{'uniform':true},'advances':{'u':9}}");
        picture("plain", 16, 8, 0, 1, 8, 11);
        picture("fine", 32, 16, 0, 4, 16, 20);
    }

    private void font(@NotNull String name, @NotNull String providers) throws IOException {
        Path file = this.pack.resolve("assets/minecraft/font/" + name + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{'providers':[".replace('\'', '"') + providers.replace('\'', '"') + "]}");
    }

    /** Two letters beside each other, each a block over the full height. */
    private void picture(@NotNull String name, int wide, int high, int from, int to, int secondFrom, int secondTo) throws IOException {
        BufferedImage picture = new BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < wide * high; i++) {
            int x = i % wide;
            picture.setRGB(x, i / wide, x >= from && x < to || x >= secondFrom && x < secondTo ? 0xffffffff : 0);
        }
        Path file = this.pack.resolve("assets/minecraft/textures/font/" + name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(picture, "png", file.toFile());
    }

    private SignPictures pictures() throws IOException {
        try (Assets assets = new Assets(List.of(this.pack), Logger.getLogger("test"))) {
            return new SignPictures(assets, Logger.getLogger("test"));
        }
    }

    private byte[] paint(@NotNull String look, boolean isHanging) throws IOException {
        byte[] all = new byte[SignPictures.BYTES + 4];
        pictures().paint(SignText.sides(look), isHanging, all, 4);
        Assertions.assertArrayEquals(new byte[4], Arrays.copyOf(all, 4), "the picture before this one stays");
        return Arrays.copyOfRange(all, 4, all.length);
    }

    /** From which column to which one letters are in a row, such as "44-46 48-50". */
    private static String row(byte @NotNull [] all, int y) {
        List<String> parts = new ArrayList<>();
        for (int x = 0; x < SignPictures.WIDE; x++) {
            int from = x;
            while (x < SignPictures.WIDE && dense(all, x, y) > 0) {
                x++;
            }
            if (x > from) {
                parts.add(from + "-" + (x - 1));
            }
        }
        return String.join(" ", parts);
    }

    private static int dense(byte @NotNull [] all, int x, int y) {
        return all[(y * SignPictures.WIDE + x) * 4 + 3] & 255;
    }

    private static int colour(byte @NotNull [] all, int x, int y) {
        int at = (y * SignPictures.WIDE + x) * 4;
        return (all[at] & 255) << 16 | (all[at + 1] & 255) << 8 | all[at + 2] & 255;
    }

    @Test
    void lettersStandInTheMiddleOfTheirLine() throws IOException {
        // 1 and 1 dot between them, 3 and 1, 4 for the space, 2 and 1 for the fine one: 13 in all
        byte[] all = paint("sign:red\nab c\n\n\nb", false);
        for (int y = 0; y < 8; y++) {
            Assertions.assertEquals("42-42 44-46 52-53", row(all, MIDDLE - 20 + y), "row " + y);
        }
        Assertions.assertEquals("", row(all, MIDDLE - 21));
        Assertions.assertEquals("", row(all, MIDDLE - 12));
        Assertions.assertEquals("46-48", row(all, MIDDLE + 10));
        Assertions.assertEquals(0x660000, colour(all, 42, MIDDLE - 20), "a dye is dark unless it glows");
        Assertions.assertEquals(255, dense(all, 52, MIDDLE - 20), "finer pictures get the size of the others");
        Assertions.assertEquals("", row(all, SignPictures.HIGH + MIDDLE - 20), "nothing on the back");
        Assertions.assertEquals("46-48", row(paint("sign:red\n\n\n\nb", true), MIDDLE + 9), "lines of hanging signs are closer");
        Assertions.assertEquals("46-48", row(paint("sign:black\fred\nb", false), SignPictures.HIGH + MIDDLE - 20));
    }

    @Test
    void whatNoFontKnowsIsLeftOut() throws IOException {
        Assertions.assertArrayEquals(paint("sign:red\nab", false), paint("sign:red\n<a>\u4e2dzu\ud83d\ude00b", false));
    }

    @Test
    void linesEndWhereTheBoardDoes() throws IOException {
        Assertions.assertArrayEquals(paint("sign:red\n" + "b".repeat(22), false), paint("sign:red\n" + "b".repeat(60), false), "88 of 90 dots");
        Assertions.assertArrayEquals(paint("sign:red\n" + "b".repeat(15), true), paint("sign:red\n" + "b".repeat(60), true), "60 dots");
        Assertions.assertArrayEquals(paint("sign:red\nbb", false), paint("sign:red\nbb " + "b".repeat(22), false), "a word that does not fit goes as a whole");
    }

    @Test
    void stylesChangeTheLetters() throws IOException {
        Assertions.assertEquals("46-49", row(paint("sign:red\n§l;b", false), MIDDLE - 20), "fat letters are a dot wider");
        byte[] leaning = paint("sign:red\n§o;b", false);
        Assertions.assertEquals("47-49", row(leaning, MIDDLE - 20));
        Assertions.assertEquals("46-48", row(leaning, MIDDLE - 16));
        byte[] line = paint("sign:red\n§n#00ff00;b", false);
        Assertions.assertEquals("45-49", row(line, MIDDLE - 12));
        Assertions.assertEquals(0x00ff00, colour(line, CENTRE, MIDDLE - 12), "a colour of its own is as bright as the game has it");
        Assertions.assertEquals("45-49", row(paint("sign:red\n§m;b", false), MIDDLE - 16));
    }

    @Test
    void glowingTextHasAnOutlineBelowAllLetters() throws IOException {
        byte[] all = paint("sign:lime*\nbb\nb", false);
        Assertions.assertEquals("43-51", row(all, MIDDLE - 21));
        Assertions.assertEquals(0x4c6600, colour(all, 43, MIDDLE - 20));
        Assertions.assertEquals(0xbfff00, colour(all, 44, MIDDLE - 20));
        Assertions.assertEquals(0x4c6600, colour(all, 47, MIDDLE - 20));
        Assertions.assertEquals(0xbfff00, colour(all, 48, MIDDLE - 20));
        Assertions.assertEquals(0xf0ebcc, colour(paint("sign:black*\nb", false), 45, MIDDLE - 20), "black alone gets a light one");
    }

    @Test
    void otherLettersMakeAnotherNumber() throws IOException {
        long before = pictures().sum();
        Assertions.assertEquals(before, pictures().sum());
        picture("plain", 16, 8, 0, 2, 8, 11);
        Assertions.assertNotEquals(before, pictures().sum());
    }
}
