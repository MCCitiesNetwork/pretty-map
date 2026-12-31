package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import org.jetbrains.annotations.NotNull;

/** The part of a skin that a head wears: the head itself on the left and the hat around it on the right. */
public final class HeadSkin {

    private static final int WIDE = 64;
    private static final int HIGH = 16;
    private static final int CHANNELS = 4;
    public static final int BYTES = WIDE * HIGH * CHANNELS;
    /** Below this a dot of the hat does not count as seen. */
    private static final float SEEN = 100;

    private HeadSkin() {
    }

    /** Red, green, blue and alpha of its dots, row by row. @param file a skin as Mojang gives it */
    public static byte @NotNull [] of(byte @NotNull [] file) throws IOException {
        float[][] dots = ItemPictures.skin(file).dots();
        byte[] out = new byte[BYTES];
        for (int part = 0; part < 2; part++) {
            boolean isHat = part == 1;
            float[] mean = new float[CHANNELS - 1];
            int count = 0;
            for (int i = 0; i < WIDE * HIGH; i++) {
                if (i % WIDE / (WIDE / 2) == part && dots[CHANNELS - 1][i] > SEEN) {
                    for (int c = 0; c < mean.length; c++) {
                        mean[c] += dots[c][i];
                    }
                    count++;
                }
            }
            for (int i = 0; i < WIDE * HIGH; i++) {
                if (i % WIDE / (WIDE / 2) != part) {
                    continue;
                }
                // The game lets nobody see through the head itself
                float alpha = isHat ? dots[CHANNELS - 1][i] : 255;
                for (int c = 0; c < mean.length; c++) {
                    // Empty dots take the mean colour, or dark seams would show from afar
                    out[i * CHANNELS + c] = whole(isHat && alpha <= SEEN && count > 0 ? mean[c] / count : dots[c][i]);
                }
                out[i * CHANNELS + CHANNELS - 1] = whole(alpha);
            }
        }
        return out;
    }

    private static byte whole(float value) {
        return (byte) Math.clamp(Math.round(value), 0, 255);
    }
}
