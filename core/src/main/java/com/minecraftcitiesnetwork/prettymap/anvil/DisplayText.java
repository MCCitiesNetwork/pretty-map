package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a display of text shows, and how. Players may have written it, so whoever shows it may only draw its letters.
 *
 * @param align      where shorter lines stand: one of {@link #ALIGNS}
 * @param lineWidth  how wide a line may be before it goes on below, in dots
 * @param background red, green and blue, and above them how dense it is
 * @param opacity    how dense its letters are, from 0 to 255
 * @param turns      how it turns towards whoever looks at it: one of {@link #TURNS}
 * @param runs       its letters, with a break at the end of each line
 */
public record DisplayText(@NotNull String align, int lineWidth, int background, int opacity, boolean hasShadow, @NotNull String turns, @NotNull List<SignText.Run> runs) {

    public static final List<String> ALIGNS = List.of("center", "left", "right");
    /** Not at all, only around the way up, only up and down, or both. The page knows them by their place in here. */
    public static final List<String> TURNS = List.of("fixed", "vertical", "horizontal", "center");
    public static final int USUAL_WIDTH = 200;
    /** What stands behind chat as well. */
    public static final int USUAL_BACKGROUND = 0x40000000;
    /** Enough for pictures made of letters. */
    private static final int MOST_LETTERS = 8192;
    private static final int FULL = 255;
    private static final String END = ";";
    private static final String BETWEEN = ",";
    private static final int PARTS = 6;

    /**
     * One with everything as the game takes it.
     *
     * @param text       as chunks have it since Minecraft 1.21.5, or as {@link SignText#tree} makes it out of JSON
     * @param align      an unknown one counts as the first, as with {@code turns}
     */
    public static @NotNull DisplayText of(@Nullable Object text, @NotNull String align, int lineWidth, int background, int opacity, boolean hasShadow, @NotNull String turns) {
        return new DisplayText(ALIGNS.contains(align) ? align : ALIGNS.getFirst(), lineWidth, background, opacity & FULL, hasShadow,
                TURNS.contains(turns) ? turns : TURNS.getFirst(), SignText.runs(text, MOST_LETTERS));
    }

    /** All of it in one text. The same text for the same look. */
    public @NotNull String written() {
        return String.join(BETWEEN, this.align, String.valueOf(this.lineWidth), String.valueOf(this.background), String.valueOf(this.opacity), String.valueOf(this.hasShadow), this.turns)
                + END + SignText.written(this.runs);
    }

    /** What {@link #written} wrote. */
    public static @NotNull DisplayText read(@NotNull String written) {
        String[] parts = written.split(END, 2);
        String[] facts = parts[0].split(BETWEEN, PARTS);
        return new DisplayText(facts[0], Integer.parseInt(facts[1]), Integer.parseInt(facts[2]), Integer.parseInt(facts[3]), Boolean.parseBoolean(facts[4]), facts[5],
                SignText.readRuns(parts[1]));
    }
}
