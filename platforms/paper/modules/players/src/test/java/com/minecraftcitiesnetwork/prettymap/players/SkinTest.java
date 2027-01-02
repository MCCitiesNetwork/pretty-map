package com.minecraftcitiesnetwork.prettymap.players;

import java.awt.image.BufferedImage;
import java.io.IOException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SkinTest {

    private static final int RED = 0xffcc2211;
    private static final int BLUE = 0xff1122cc;

    private static @NotNull BufferedImage painted(int height) {
        BufferedImage skin = new BufferedImage(64, height, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 64; x++) {
            for (int y = 0; y < height; y++) {
                skin.setRGB(x, y, RED);
            }
        }
        return skin;
    }

    private static @NotNull BufferedImage whole(@NotNull BufferedImage skin, boolean isSlim) throws IOException {
        return Skin.read(Skin.whole(skin, isSlim));
    }

    private static boolean isClear(@NotNull BufferedImage skin, int x, int y) {
        return skin.getRGB(x, y) >>> 24 == 0;
    }

    @Test
    void onlySlimArmsAreClearWhereWideOnesHaveTheirBack() throws IOException {
        Assertions.assertTrue(isClear(whole(painted(64), true), Skin.SLIM_X, Skin.SLIM_Y));
        BufferedImage holes = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Assertions.assertFalse(isClear(whole(holes, false), Skin.SLIM_X, Skin.SLIM_Y));
    }

    @Test
    void theSkinItselfHasNoHolesButWhatIsWornMay() throws IOException {
        BufferedImage whole = whole(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), false);
        for (int[] solid : new int[][] {{8, 8}, {20, 20}, {4, 20}, {44, 20}, {20, 52}, {36, 52}}) {
            Assertions.assertFalse(isClear(whole, solid[0], solid[1]));
        }
        for (int[] worn : new int[][] {{40, 8}, {20, 36}, {4, 36}, {44, 36}, {4, 52}, {52, 52}}) {
            Assertions.assertTrue(isClear(whole, worn[0], worn[1]));
        }
    }

    @Test
    void theOtherLegOfAnOldSkinIsAMirrorImage() throws IOException {
        BufferedImage old = painted(32);
        // The outer side of the right leg, and the left edge of its front
        old.setRGB(0, 20, BLUE);
        old.setRGB(4, 25, BLUE);
        BufferedImage whole = whole(old, false);
        Assertions.assertEquals(BLUE, whole.getRGB(16 + 8 + 3, 48 + 4));
        Assertions.assertEquals(BLUE, whole.getRGB(16 + 4 + 3, 48 + 9));
        Assertions.assertEquals(RED, whole.getRGB(16, 48 + 4));
    }

    @Test
    void anOldHatThatIsAllPaintedIsLeftOut() throws IOException {
        Assertions.assertTrue(isClear(whole(painted(32), false), 40, 8));
        BufferedImage hat = painted(32);
        hat.setRGB(63, 0, 0);
        Assertions.assertFalse(isClear(whole(hat, false), 40, 8));
    }
}
