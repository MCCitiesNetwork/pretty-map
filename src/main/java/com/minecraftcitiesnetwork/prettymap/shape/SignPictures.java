package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Paints what stands on signs, dot by dot as the game does. So pages get pictures, and nothing that a player wrote is ever text there. */
public final class SignPictures {

    /** One side, in dots. There is room for outlines and for letters with accents. */
    static final int WIDE = 96;
    static final int HIGH = 48;
    /** One picture holds the front and below it the back, with red, green, blue and how dense it is for each dot. */
    public static final int BYTES = WIDE * HIGH * 2 * 4;
    private static final int LINES = 4;
    private static final int FULL = 255;
    /** How far below the upper edge of a line letters stand. */
    private static final int BASE = 7;
    private static final int UNDERLINE = 8;
    private static final int STRIKE = 4;
    private static final int BLACK_GLOW = 0xf0ebcc;
    private static final float DARK = .4f;
    private static final Map<String, Integer> DYES = Map.ofEntries(Map.entry("white", 0xffffff), Map.entry("orange", 0xff681f),
            Map.entry("magenta", 0xff00ff), Map.entry("light_blue", 0x9ac0cd), Map.entry("yellow", 0xffff00), Map.entry("lime", 0xbfff00),
            Map.entry("pink", 0xff69b4), Map.entry("gray", 0x808080), Map.entry("light_gray", 0xd3d3d3), Map.entry("cyan", 0x00ffff),
            Map.entry("purple", 0xa020f0), Map.entry("blue", 0x0000ff), Map.entry("brown", 0x8b4513), Map.entry("green", 0x00ff00),
            Map.entry("red", 0xff0000), Map.entry("black", 0x000000));

    /** A letter in its place, from the left end of its line. */
    private record Placed(Letters.@NotNull Letter letter, SignText.@NotNull Run run, int x, int advance, boolean isSpace) {
    }

    private final Letters letters;

    public SignPictures(@NotNull Assets assets, @NotNull Logger logger) {
        this.letters = new Letters(assets, logger);
    }

    /** Another number when any letter looks different. */
    public long sum() {
        return this.letters.sum();
    }

    /**
     * Paints one.
     *
     * @param sides     the front and the back, or null for one that is empty
     * @param isHanging whether it is one of those signs that hang, which have less room
     * @param into      gets {@link #BYTES}, from {@code at} on
     */
    public void paint(@Nullable SignText @NotNull [] sides, boolean isHanging, byte @NotNull [] into, int at) {
        for (int i = 0; i < 2; i++) {
            if (sides[i] != null) {
                paint(sides[i], isHanging ? 60 : 90, isHanging ? 9 : 10, into, at + i * BYTES / 2);
            }
        }
    }

    private void paint(@NotNull SignText side, int most, int lineHigh, byte @NotNull [] into, int at) {
        int dye = DYES.getOrDefault(side.colour(), 0);
        int dark = side.isGlowing() && dye == 0 ? BLACK_GLOW : scaled(dye, DARK);
        int usual = side.isGlowing() ? dye : dark;
        for (int i = 0; i < BYTES / 2; i += 4) {
            // Clear, but in the right colour, or small letters would have dark edges
            set(into, at + i, side.isGlowing() ? dark : usual, 0);
        }
        // All outlines lie below all letters
        for (int pass = side.isGlowing() ? 0 : 1; pass < 2; pass++) {
            for (int i = 0; i < Math.min(LINES, side.lines().size()); i++) {
                List<Placed> line = place(side.lines().get(i), most);
                int wide = line.isEmpty() ? 0 : line.getLast().x + line.getLast().advance;
                int left = WIDE / 2 - wide / 2;
                int top = HIGH / 2 + (i - LINES / 2) * lineHigh;
                for (Placed one : line) {
                    if (pass == 1) {
                        draw(one, left, top, one.run.colour() < 0 ? usual : one.run.colour(), into, at);
                    } else {
                        for (int k = 0; k < 9; k++) {
                            draw(one, left + k % 3 - 1, top + k / 3 - 1, dark, into, at);
                        }
                    }
                }
            }
        }
    }

    /** As much of a line as fits. Like the game it leaves out whole words. */
    private @NotNull List<Placed> place(@NotNull List<SignText.Run> runs, int most) {
        List<Placed> all = new ArrayList<>();
        int x = 0;
        for (SignText.Run run : runs) {
            for (int letter : run.text().codePoints().toArray()) {
                Letters.Letter look = this.letters.of(letter);
                if (look == null) {
                    continue;
                }
                int advance = look.advance() + (run.isBold() ? 1 : 0);
                if (x + advance > most) {
                    int end = all.size();
                    while (letter != ' ' && end > 0 && !all.get(end - 1).isSpace) {
                        end--;
                    }
                    // The space goes as well. A word that is too long for a line is cut anywhere
                    return end == 0 ? all : all.subList(0, letter == ' ' ? end : end - 1);
                }
                all.add(new Placed(look, run, x, advance, letter == ' '));
                x += advance;
            }
        }
        return all;
    }

    private static void draw(@NotNull Placed one, int left, int top, int colour, byte @NotNull [] into, int at) {
        Letters.Letter letter = one.letter;
        SignText.Run run = one.run;
        for (int i = 0; i < letter.dots().length; i++) {
            int row = i / letter.wide() + BASE - letter.above();
            // Its upper end leans one dot to the right, and its lower end one to the left
            int lean = run.isItalic() ? Math.round(1 - row / 4f) : 0;
            for (int twice = 0; twice <= (run.isBold() ? 1 : 0); twice++) {
                lay(left + one.x + i % letter.wide() + lean + twice, top + row, letter.dots()[i], colour, into, at);
            }
        }
        for (int x = -1; x < one.advance && (run.isUnderlined() || run.isStruck()); x++) {
            if (run.isUnderlined()) {
                lay(left + one.x + x, top + UNDERLINE, -1, colour, into, at);
            }
            if (run.isStruck()) {
                lay(left + one.x + x, top + STRIKE, -1, colour, into, at);
            }
        }
    }

    /** @param dot as {@link Letters.Letter} has it. Letters are white, and take on the colour */
    private static void lay(int x, int y, int dot, int colour, byte @NotNull [] into, int at) {
        int dense = dot >>> 3 * Byte.SIZE;
        if (dense == 0 || x < 0 || y < 0 || x >= WIDE || y >= HIGH) {
            return;
        }
        int to = at + (y * WIDE + x) * 4;
        int below = into[to + 3] & FULL;
        int both = dense * FULL + below * (FULL - dense);
        for (int c = 0; c < 3; c++) {
            int shift = 16 - 8 * c;
            int own = (dot >> shift & FULL) * (colour >> shift & FULL) / FULL;
            into[to + c] = (byte) ((own * dense * FULL + (into[to + c] & FULL) * below * (FULL - dense) + both / 2) / both);
        }
        into[to + 3] = (byte) ((both + FULL / 2) / FULL);
    }

    private static void set(byte @NotNull [] into, int at, int colour, int dense) {
        into[at] = (byte) (colour >> 16);
        into[at + 1] = (byte) (colour >> 8);
        into[at + 2] = (byte) colour;
        into[at + 3] = (byte) dense;
    }

    private static int scaled(int colour, float by) {
        return (int) ((colour >> 16 & FULL) * by) << 16 | (int) ((colour >> 8 & FULL) * by) << 8 | (int) ((colour & FULL) * by);
    }
}
