package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import org.jetbrains.annotations.NotNull;

/**
 * A picture on which letters are drawn, dot by dot as the game does.
 *
 * @param into gets red, green, blue and how dense it is for each dot, row by row and from {@code at} on
 */
record Canvas(int wide, int high, byte @NotNull [] into, int at) {

    private static final int FULL = 255;
    /** How far below the upper edge of a line letters stand. */
    private static final int BASE = 7;
    private static final int UNDERLINE = 8;
    private static final int STRIKE = 4;

    /**
     * Draws a letter, with the lines below and through it.
     *
     * @param advance where the next letter begins
     * @param colour  red, green and blue. @param dense from 0 to 255, for all of it
     */
    void draw(Letters.@NotNull Letter letter, SignText.@NotNull Run run, int advance, int left, int top, int colour, int dense) {
        for (int i = 0; i < letter.dots().length; i++) {
            int row = i / letter.wide() + BASE - letter.above();
            // Its upper end leans one dot to the right, and its lower end one to the left
            int lean = run.isItalic() ? Math.round(1 - row / 4f) : 0;
            for (int twice = 0; twice <= (run.isBold() ? 1 : 0); twice++) {
                lay(left + i % letter.wide() + lean + twice, top + row, letter.dots()[i], colour, dense);
            }
        }
        for (int x = -1; x < advance && (run.isUnderlined() || run.isStruck()); x++) {
            if (run.isUnderlined()) {
                lay(left + x, top + UNDERLINE, -1, colour, dense);
            }
            if (run.isStruck()) {
                lay(left + x, top + STRIKE, -1, colour, dense);
            }
        }
    }

    /** @param dot as {@link Letters.Letter} has it. Letters are white, and take on the colour */
    void lay(int x, int y, int dot, int colour, int all) {
        int dense = (dot >>> 3 * Byte.SIZE) * all / FULL;
        if (dense == 0 || x < 0 || y < 0 || x >= this.wide || y >= this.high) {
            return;
        }
        int to = this.at + (y * this.wide + x) * 4;
        int below = this.into[to + 3] & FULL;
        int both = dense * FULL + below * (FULL - dense);
        for (int c = 0; c < 3; c++) {
            int shift = 16 - 8 * c;
            int own = (dot >> shift & FULL) * (colour >> shift & FULL) / FULL;
            this.into[to + c] = (byte) ((own * dense * FULL + (this.into[to + c] & FULL) * below * (FULL - dense) + both / 2) / both);
        }
        this.into[to + 3] = (byte) ((both + FULL / 2) / FULL);
    }
}
