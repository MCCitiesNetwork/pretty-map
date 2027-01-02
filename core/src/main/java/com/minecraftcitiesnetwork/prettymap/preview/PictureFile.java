package com.minecraftcitiesnetwork.prettymap.preview;

import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferInt;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.stream.IntStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.jetbrains.annotations.NotNull;

/**
 * Packs a picture as small as it goes. What is made of plain squares becomes a PNG with 256 colours: a third of a JPEG, and
 * sharper. What has a colour of its own for each dot is smaller as a JPEG.
 */
final class PictureFile {

    private static final int COLOURS = 1 << 15;
    private static final int MOST = 256;
    private static final float QUALITY = .75f;

    private PictureFile() {
    }

    static byte @NotNull [] png(char @NotNull [] dots, int width) throws IOException {
        int[] often = new int[COLOURS];
        for (char dot : dots) {
            often[dot]++;
        }
        int[] found = IntStream.range(0, COLOURS).filter(colour -> often[colour] > 0).boxed()
                .sorted((one, other) -> often[other] - often[one]).mapToInt(Integer::intValue).toArray();
        int[] kept = Arrays.copyOf(found, Math.min(MOST, found.length));
        byte[] placeOf = new byte[COLOURS];
        for (int colour : found) {
            placeOf[colour] = (byte) nearest(kept, colour);
        }
        byte[] places = new byte[dots.length];
        for (int i = 0; i < dots.length; i++) {
            places[i] = placeOf[dots[i]];
        }
        int[] full = Arrays.stream(kept).map(PlacePicture::full).toArray();
        BufferedImage picture = new BufferedImage(width, dots.length / width, BufferedImage.TYPE_BYTE_INDEXED,
                new IndexColorModel(8, full.length, full, 0, false, -1, DataBuffer.TYPE_BYTE));
        picture.getRaster().setDataElements(0, 0, width, dots.length / width, places);
        return write(picture, "png", 0);
    }

    static byte @NotNull [] jpeg(char @NotNull [] dots, int width) throws IOException {
        BufferedImage picture = new BufferedImage(width, dots.length / width, BufferedImage.TYPE_INT_RGB);
        int[] full = ((DataBufferInt) picture.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < dots.length; i++) {
            full[i] = PlacePicture.full(dots[i]);
        }
        return write(picture, "jpeg", QUALITY);
    }

    private static int nearest(int @NotNull [] kept, int colour) {
        int best = 0;
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < kept.length && least > 0; i++) {
            int red = (kept[i] >> 10) - (colour >> 10);
            int green = (kept[i] >> 5 & 31) - (colour >> 5 & 31);
            int blue = (kept[i] & 31) - (colour & 31);
            int far = red * red + green * green + blue * blue;
            if (far < least) {
                least = far;
                best = i;
            }
        }
        return best;
    }

    /** All in memory. Without a stream of our own, ImageIO would write to a file in between. */
    private static byte @NotNull [] write(@NotNull BufferedImage picture, @NotNull String type, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName(type).next();
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 16);
        try (MemoryCacheImageOutputStream stream = new MemoryCacheImageOutputStream(out)) {
            ImageWriteParam how = writer.getDefaultWriteParam();
            // A PNG stays as it is by default: packed as hard as it goes, it is only a twentieth smaller and takes five times as long
            if (quality > 0) {
                how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                how.setCompressionQuality(quality);
                how.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);
            }
            writer.setOutput(stream);
            writer.write(null, new IIOImage(picture, null, null), how);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
