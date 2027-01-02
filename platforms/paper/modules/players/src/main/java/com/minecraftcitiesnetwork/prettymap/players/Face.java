package com.minecraftcitiesnetwork.prettymap.players;

import java.awt.image.BufferedImage;
import java.io.IOException;
import org.jetbrains.annotations.NotNull;

/** Cuts the face out of a skin: 8 x 8 dots, with the hat laid over the head. */
final class Face {

    static final int SIZE = 8;
    private static final int HEAD_X = 8;
    private static final int HAT_X = 40;
    private static final int TOP = 8;

    private Face() {
    }

    static byte @NotNull [] from(@NotNull BufferedImage skin) throws IOException {
        boolean hasHat = skin.getHeight() == Skin.SIZE || Skin.isOldHatUsed(skin);
        BufferedImage face = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int head = skin.getRGB(HEAD_X + x, TOP + y);
                face.setRGB(x, y, hasHat ? over(head, skin.getRGB(HAT_X + x, TOP + y)) : head);
            }
        }
        return Skin.png(face);
    }

    private static int over(int below, int above) {
        int alpha = above >>> 24;
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            int mixed = ((above >> shift & 255) * alpha + (below >> shift & 255) * (255 - alpha)) / 255;
            out |= mixed << shift;
        }
        return out;
    }
}
