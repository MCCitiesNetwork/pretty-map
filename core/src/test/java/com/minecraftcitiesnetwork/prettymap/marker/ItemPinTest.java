package com.minecraftcitiesnetwork.prettymap.marker;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ItemPinTest {

    private static final int COLOUR = 0x2f9e44;

    private static BufferedImage pin(int item, boolean hasCrown) throws IOException {
        int[] dots = new int[ItemPin.ITEM * ItemPin.ITEM];
        Arrays.fill(dots, item);
        return ImageIO.read(new ByteArrayInputStream(ItemPin.png(dots, ItemPin.empty(COLOUR, hasCrown))));
    }

    @Test
    void theItemLiesOnAPlateInARingOfTheColour() throws IOException {
        BufferedImage pin = pin(0xff123456, false);
        Assertions.assertEquals(0xff123456, pin.getRGB(48, 60));
        Assertions.assertEquals(0xff000000 | COLOUR, pin.getRGB(11, 60));
        Assertions.assertEquals(0, pin.getRGB(0, 0));
        Assertions.assertEquals(0, pin.getRGB(48, 4));
        Assertions.assertNotEquals(0, pin.getRGB(48, 112), "its tip shows the place");
        Assertions.assertEquals(0, pin.getRGB(20, 112));
        Assertions.assertEquals(pin(0, false).getRGB(14, 60), pin.getRGB(14, 60));
    }

    @Test
    void aCrownStandsOnItAndNothingIsCutOff() throws IOException {
        BufferedImage pin = pin(0, true);
        Assertions.assertEquals(0xff000000 | COLOUR, pin.getRGB(48, 16));
        for (int x = 0; x < pin.getWidth(); x++) {
            Assertions.assertEquals(0, pin.getRGB(x, 0) >>> 24, "column " + x);
        }
        for (int y = 0; y < pin.getHeight(); y++) {
            Assertions.assertTrue(pin.getRGB(0, y) >>> 24 < 40 && pin.getRGB(pin.getWidth() - 1, y) >>> 24 < 40, "row " + y);
        }
    }
}
