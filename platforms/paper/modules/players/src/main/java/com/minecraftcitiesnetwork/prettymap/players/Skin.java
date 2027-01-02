package com.minecraftcitiesnetwork.prettymap.players;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.jetbrains.annotations.NotNull;

/**
 * Makes one kind of skin out of all there are, so that the page needs to know only that: 64 x 64 dots, and the skin itself
 * without holes. Skins with slim arms are clear at {@link #SLIM_X}, {@link #SLIM_Y}, where wide arms have their back.
 */
final class Skin {

    /** Skins are 64 dots wide, and 64 high or, the old ones, 32. */
    static final int SIZE = 64;
    static final int OLD_HEIGHT = 32;
    static final int SLIM_X = 54;
    static final int SLIM_Y = 20;

    private static final int HALF = 128;
    private static final int SOLID = 0xFF000000;
    private static final int LIMB = 4;
    private static final int LIMB_HEIGHT = 12;

    private Skin() {
    }

    /** @param isSlim whether its arms are three dots wide instead of four */
    static byte @NotNull [] whole(@NotNull BufferedImage skin, boolean isSlim) throws IOException {
        boolean isOld = skin.getHeight() == OLD_HEIGHT;
        BufferedImage whole = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        copy(skin, whole, 0, 0, SIZE, skin.getHeight());
        if (isOld) {
            // Old skins have one arm and one leg, and the others are their mirror images
            mirrorLimb(whole, 0, 16, 16, 48);
            mirrorLimb(whole, 40, 16, 32, 48);
            if (!isOldHatUsed(skin)) {
                clear(whole, SIZE / 2, 0, SIZE / 2, 16);
            }
        }
        fillHoles(whole, 0, 0, 32, 16);
        fillHoles(whole, 0, 16, SIZE, 16);
        fillHoles(whole, 16, 48, 32, 16);
        if (isSlim && !isOld) {
            clear(whole, SLIM_X, SLIM_Y, 2, LIMB_HEIGHT);
        }
        return png(whole);
    }

    /** Looks at the size first, so that a small file cannot unpack into a huge picture. */
    static @NotNull BufferedImage read(byte @NotNull [] png) throws IOException {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("png");
        if (!readers.hasNext()) {
            throw new IOException("This Java cannot read PNG pictures");
        }
        ImageReader reader = readers.next();
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            reader.setInput(in, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width != SIZE || height != SIZE && height != OLD_HEIGHT) {
                throw new IOException("A skin cannot be " + width + " x " + height + " dots");
            }
            return reader.read(0);
        } catch (RuntimeException ex) {
            // The reader trips over some damaged files in its own ways
            throw new IOException("Not a skin", ex);
        } finally {
            reader.dispose();
        }
    }

    static byte @NotNull [] png(@NotNull BufferedImage picture) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        // Straight to memory: ImageIO would otherwise write each picture to disk first
        try (ImageOutputStream png = new MemoryCacheImageOutputStream(out)) {
            ImageIO.write(picture, "png", png);
        }
        return out.toByteArray();
    }

    /** Old skins without a hat often have that part painted over. The game leaves it out when nothing in it is clear. */
    static boolean isOldHatUsed(@NotNull BufferedImage skin) {
        for (int y = 0; y < OLD_HEIGHT; y++) {
            for (int x = SIZE / 2; x < SIZE; x++) {
                if (skin.getRGB(x, y) >>> 24 < HALF) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void copy(@NotNull BufferedImage from, @NotNull BufferedImage to, int left, int top, int width,
                             int height) {
        for (int y = top; y < top + height; y++) {
            for (int x = left; x < left + width; x++) {
                to.setRGB(x, y, from.getRGB(x, y));
            }
        }
    }

    /** The sides of a limb lie in a row: right, front, left, back. Its top and bottom are above the front and the left. */
    private static void mirrorLimb(@NotNull BufferedImage skin, int left, int top, int toLeft, int toTop) {
        int[] mirrored = {2, 1, 0, 3};
        for (int side = 0; side < mirrored.length; side++) {
            mirror(skin, left + mirrored[side] * LIMB, top + LIMB, toLeft + side * LIMB, toTop + LIMB, LIMB_HEIGHT);
        }
        mirror(skin, left + LIMB, top, toLeft + LIMB, toTop, LIMB);
        mirror(skin, left + 2 * LIMB, top, toLeft + 2 * LIMB, toTop, LIMB);
    }

    private static void mirror(@NotNull BufferedImage skin, int left, int top, int toLeft, int toTop, int height) {
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < LIMB; x++) {
                skin.setRGB(toLeft + LIMB - 1 - x, toTop + y, skin.getRGB(left + x, top + y));
            }
        }
    }

    private static void fillHoles(@NotNull BufferedImage skin, int left, int top, int width, int height) {
        for (int y = top; y < top + height; y++) {
            for (int x = left; x < left + width; x++) {
                skin.setRGB(x, y, skin.getRGB(x, y) | SOLID);
            }
        }
    }

    private static void clear(@NotNull BufferedImage skin, int left, int top, int width, int height) {
        for (int y = top; y < top + height; y++) {
            for (int x = left; x < left + width; x++) {
                skin.setRGB(x, y, 0);
            }
        }
    }
}
