package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The letters of the game's usual font, as far as the packs have pictures of them. The game gets all others from elsewhere. */
final class Letters {

    private static final String USUAL = "minecraft:default";
    private static final int USUAL_HIGH = 8;
    /** Some packs hide whole pictures in a font. Nothing larger than this, in dots, is a letter. */
    private static final int LARGEST = 32;
    private static final int FULL = 255;

    /**
     * A letter.
     *
     * @param wide    how many dots its picture is wide, and `high` how many it is high
     * @param above   how many of them lie above the line that letters stand on
     * @param advance where the next letter begins, in dots
     * @param dots    row by row, each with its red, green and blue in the lower bytes and how dense it is above them
     */
    record Letter(int wide, int high, int above, int advance, int @NotNull [] dots) {
    }

    private final Map<Integer, Letter> letters = new HashMap<>();
    private final CRC32 sum = new CRC32();
    private final Assets assets;
    private final Logger logger;

    /** Reads all of them at once, as the packs may be closed later. */
    Letters(@NotNull Assets assets, @NotNull Logger logger) {
        this.assets = assets;
        this.logger = logger;
        read(USUAL, new HashSet<>());
    }

    @Nullable Letter of(int letter) {
        return this.letters.get(letter);
    }

    /** Another number when any of them looks different. */
    long sum() {
        return this.sum.getValue();
    }

    private void read(@NotNull String font, @NotNull Set<String> known) {
        if (!known.add(font)) {
            return;
        }
        for (JsonObject file : this.assets.fonts(font)) {
            JsonElement all = file.get("providers");
            for (JsonElement one : all instanceof JsonArray list ? list : new JsonArray()) {
                try {
                    provide(one.getAsJsonObject(), known);
                } catch (RuntimeException ex) {
                    this.logger.warning("Could not read some letters of the font " + font + ", so they are left out: " + ex.getMessage());
                }
            }
        }
    }

    private void provide(@NotNull JsonObject from, @NotNull Set<String> known) {
        // Some are only for people who chose another font in their settings
        if (from.get("filter") instanceof JsonObject filter && filter.entrySet().stream().anyMatch(one -> one.getValue().getAsBoolean())) {
            return;
        }
        String kind = from.get("type").getAsString();
        switch (kind.substring(kind.indexOf(':') + 1)) {
            case "reference" -> read(from.get("id").getAsString(), known);
            case "space" -> from.getAsJsonObject("advances").entrySet().forEach(one ->
                    add(one.getKey().codePointAt(0), new Letter(0, 0, 0, Math.round(one.getValue().getAsFloat()), new int[0])));
            case "bitmap" -> cut(from);
            default -> {
            }
        }
    }

    /** The first one that a font names counts. */
    private void add(int letter, @NotNull Letter look) {
        if (this.letters.putIfAbsent(letter, look) == null) {
            for (int number : new int[] {letter, look.wide, look.above, look.advance}) {
                sum(number);
            }
            for (int dot : look.dots) {
                sum(dot);
            }
        }
    }

    private void sum(int number) {
        for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
            this.sum.update(number >>> shift);
        }
    }

    /** All letters out of one picture, in which they lie in rows. */
    private void cut(@NotNull JsonObject from) {
        int high = from.has("height") ? from.get("height").getAsInt() : USUAL_HIGH;
        int above = from.get("ascent").getAsInt();
        Picture picture = high > 0 && high <= LARGEST ? this.assets.picture(from.get("file").getAsString().replaceFirst("\\.png$", "")) : null;
        if (picture == null) {
            return;
        }
        JsonArray rows = from.getAsJsonArray("chars");
        int cellHigh = picture.high() / rows.size();
        for (int row = 0; row < rows.size(); row++) {
            int[] letters = rows.get(row).getAsString().codePoints().toArray();
            int cellWide = picture.wide() / Math.max(1, letters.length);
            for (int column = 0; column < letters.length; column++) {
                if (letters[column] != 0 && !this.letters.containsKey(letters[column])) {
                    add(letters[column], cut(picture, column * cellWide, row * cellHigh, cellWide, cellHigh, high, above));
                }
            }
        }
    }

    private static @NotNull Letter cut(@NotNull Picture picture, int left, int top, int cellWide, int cellHigh, int high, int above) {
        float scale = (float) high / cellHigh;
        int used = 0;
        for (int i = 0; i < cellWide * cellHigh; i++) {
            if (picture.dots()[3][(top + i / cellWide) * picture.wide() + left + i % cellWide] > 0) {
                used = Math.max(used, i % cellWide + 1);
            }
        }
        int wide = Math.min((int) Math.ceil(used * scale), 2 * LARGEST);
        int[] dots = new int[wide * high];
        for (int i = 0; i < dots.length; i++) {
            dots[i] = dot(picture, left + i % wide / scale, top + i / wide / scale, 1 / scale, left + cellWide, top + cellHigh);
        }
        return new Letter(wide, high, above, (int) (.5 + used * scale) + 1, dots);
    }

    /** The average of a square of the picture, as packs may have finer letters than the game. */
    private static int dot(@NotNull Picture picture, float x, float y, float size, int endX, int endY) {
        double[] sums = new double[4];
        double all = 0;
        for (int row = (int) y; row < Math.min(Math.ceil(y + size), endY); row++) {
            double part = Math.min(row + 1, y + size) - Math.max(row, y);
            for (int column = (int) x; column < Math.min(Math.ceil(x + size), endX); column++) {
                double share = part * (Math.min(column + 1, x + size) - Math.max(column, x));
                int at = row * picture.wide() + column;
                double dense = share * picture.dots()[3][at];
                all += share;
                sums[3] += dense;
                for (int c = 0; c < 3; c++) {
                    sums[c] += dense * picture.dots()[c][at];
                }
            }
        }
        int dot = all == 0 ? 0 : (int) Math.round(sums[3] / all);
        for (int c = 0; c < 3; c++) {
            dot = dot << Byte.SIZE | (sums[3] == 0 ? FULL : (int) Math.round(sums[c] / sums[3]));
        }
        return dot;
    }
}
