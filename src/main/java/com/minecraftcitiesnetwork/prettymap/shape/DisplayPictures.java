package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Paints the texts of displays, with what is behind them. So pages get pictures here as well, and never the text. */
public final class DisplayPictures {

    /** Of one line, in dots, with the gap below it. */
    private static final int LINE = 10;
    /** What is behind a text reaches one dot beyond it, and so do shadows and the ends of slanted letters. */
    private static final int EDGE = 1;
    /** Whatever takes more dots than this is no text, and would only fill the memory of pages. */
    private static final int MOST = 1 << 17;
    private static final int WHITE = 0xffffff;
    private static final int FULL = 255;
    private static final int ALPHA = 24;
    /** The game leaves out dots that are fainter than this. */
    private static final int FAINTEST = 26;

    /**
     * One picture.
     *
     * @param dots red, green, blue and how dense it is for each, row by row. The colours are multiplied by that already
     */
    public record Painted(int wide, int high, byte @NotNull [] dots) {
    }

    /** A letter in its place, from the left end of its line. */
    private record Placed(Letters.@NotNull Letter letter, SignText.@NotNull Run run, int x, int advance) {
    }

    /** Where a line may end, and what it has up to there. */
    private static final class Line {

        private final List<Placed> letters = new ArrayList<>();
        private int wide;
        /** Behind the last space, or 0. */
        private int afterSpace;

        private void add(Letters.@NotNull Letter look, SignText.@NotNull Run run, int advance, boolean isSpace) {
            this.letters.add(new Placed(look, run, this.wide, advance));
            this.wide += advance;
            if (isSpace) {
                this.afterSpace = this.letters.size();
            }
        }

        /** Takes everything behind the last space away from it, and the space as well. Returns that as the next line. */
        private @NotNull Line split() {
            Line next = new Line();
            for (Placed one : this.letters.subList(this.afterSpace, this.letters.size())) {
                next.add(one.letter, one.run, one.advance, false);
            }
            Placed space = this.letters.get(this.afterSpace - 1);
            this.letters.subList(this.afterSpace - 1, this.letters.size()).clear();
            this.wide = space.x;
            return next;
        }
    }

    private final Letters letters;

    public DisplayPictures(@NotNull Assets assets, @NotNull Logger logger) {
        this.letters = new Letters(assets, logger);
    }

    /** Another number when any letter looks different. */
    public long sum() {
        return this.letters.sum();
    }

    /** Null when there is nothing to see, or far too much. */
    public @Nullable Painted paint(@NotNull DisplayText text) {
        List<Line> lines = lines(text);
        int most = lines.stream().mapToInt(line -> line.wide).max().orElse(0);
        int wide = most + 2 * EDGE;
        // The gap below the last line is left out
        int high = lines.size() * LINE - 1 + 2 * EDGE;
        if (lines.isEmpty() || (long) wide * high > MOST) {
            return null;
        }
        byte[] dots = new byte[wide * high * 4];
        Canvas canvas = new Canvas(wide, high, dots, 0);
        int behind = text.background() >>> ALPHA;
        for (int i = 0; i < wide * high && behind >= FAINTEST; i++) {
            if (i % wide < wide - EDGE && i / wide < high - EDGE) {
                canvas.lay(i % wide, i / wide, -1, text.background(), behind);
            }
        }
        for (int pass = text.hasShadow() ? 0 : 1; pass < 2 && text.opacity() >= FAINTEST; pass++) {
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                int left = EDGE + switch (text.align()) {
                    case "left" -> 0;
                    case "right" -> most - line.wide;
                    default -> most / 2 - line.wide / 2;
                };
                for (Placed one : line.letters) {
                    int colour = one.run.colour() < 0 ? WHITE : one.run.colour();
                    // Shadows have a quarter of the light, and lie one dot lower and farther right
                    canvas.draw(one.letter, one.run, one.advance, left + one.x + 1 - pass, EDGE + i * LINE + 1 - pass, pass == 0 ? colour >> 2 & 0x3f3f3f : colour, text.opacity());
                }
            }
        }
        return multiply(dots) ? new Painted(wide, high, dots) : null;
    }

    /** So that a page can mix neighbours without a dark edge around letters. Returns whether there is anything to see. */
    private static boolean multiply(byte @NotNull [] dots) {
        int all = 0;
        for (int i = 0; i < dots.length; i += 4) {
            int dense = dots[i + 3] & FULL;
            all |= dense;
            for (int c = 0; c < 3; c++) {
                dots[i + c] = (byte) (((dots[i + c] & FULL) * dense + FULL / 2) / FULL);
            }
        }
        return all != 0;
    }

    /** Goes on below after a break, and at the last space before a line gets too long. A word that is too long for a line is cut anywhere. */
    private @NotNull List<Line> lines(@NotNull DisplayText text) {
        List<Line> all = new ArrayList<>();
        Line line = new Line();
        boolean isOpen = false;
        for (SignText.Run run : text.runs()) {
            for (int letter : run.text().codePoints().toArray()) {
                if (letter == '\n') {
                    all.add(line);
                    line = new Line();
                    isOpen = true;
                    continue;
                }
                Letters.Letter look = this.letters.of(letter);
                if (look == null) {
                    continue;
                }
                int advance = look.advance() + (run.isBold() ? 1 : 0);
                if (letter == ' ' && isTooWide(line, advance, text)) {
                    all.add(line);
                    line = new Line();
                    isOpen = false;
                    continue;
                }
                while (isTooWide(line, advance, text)) {
                    all.add(line);
                    line = line.afterSpace > 0 ? line.split() : new Line();
                }
                line.add(look, run, advance, letter == ' ');
                isOpen = true;
            }
        }
        if (isOpen) {
            all.add(line);
        }
        return all;
    }

    private static boolean isTooWide(@NotNull Line line, int advance, @NotNull DisplayText text) {
        return line.wide > 0 && line.wide + advance > text.lineWidth();
    }
}
