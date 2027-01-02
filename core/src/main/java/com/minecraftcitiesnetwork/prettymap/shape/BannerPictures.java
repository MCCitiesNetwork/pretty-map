package com.minecraftcitiesnetwork.prettymap.shape;

import com.minecraftcitiesnetwork.prettymap.anvil.BannerPattern;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Paints the cloths of banners: the patterns of the resource packs above each other, each in the colour of its dye. All pictures that this
 * takes are read when a design is met first, so designs can be painted later without the packs. Safe to use from several threads.
 */
public final class BannerPictures {

    /** A cloth in dots, to each side. The upper left 42 x 41 are what the model shows, and its edges go on beyond that. */
    public static final int SIZE = 48;
    public static final int BYTES = SIZE * SIZE * 4;
    private static final int WIDE = 42;
    private static final int HIGH = 41;
    /** Of the pictures of the game. Those of packs may be larger, and get this size. */
    private static final int WHOLE = 64;
    private static final String FOLDER = "entity/banner/";
    /** What every banner has below its patterns. */
    private static final String CLOTH = "base";
    private static final int FULL = 255;

    private final Assets assets;
    /** Red, green, blue and alpha of each dot. Empty for a pattern without a picture. In order, for {@link #sum}. */
    private final Map<String, Optional<byte[]>> pictures = new TreeMap<>();

    public BannerPictures(@NotNull Assets assets) {
        this.assets = assets;
        learn(CLOTH);
    }

    /** Has to come before any design with these is painted, and while the packs are open. */
    public synchronized void learn(@NotNull List<BannerPattern> patterns) {
        patterns.forEach(pattern -> learn(pattern.name()));
    }

    private void learn(@NotNull String name) {
        this.pictures.computeIfAbsent(name, pattern -> {
            int colon = pattern.indexOf(':') + 1;
            Picture picture = this.assets.picture(pattern.substring(0, colon) + FOLDER + pattern.substring(colon));
            return picture == null ? Optional.empty() : Optional.of(cloth(picture));
        });
    }

    private static byte @NotNull [] cloth(@NotNull Picture picture) {
        float[][] dots = picture.wide() == WHOLE && picture.high() == WHOLE ? picture.dots()
                : Shrink.to(picture.dots(), picture.wide(), picture.high(), WHOLE, WHOLE);
        byte[] all = new byte[BYTES];
        for (int i = 0; i < all.length; i++) {
            int x = Math.min(i / 4 % SIZE, WIDE - 1);
            int y = Math.min(i / 4 / SIZE, HIGH - 1);
            all[i] = (byte) Math.clamp(Math.round(dots[i % 4][y * WHOLE + x]), 0, FULL);
        }
        return all;
    }

    /** Is another number when any of the pictures is another one. */
    public synchronized long sum() {
        CRC32 sum = new CRC32();
        this.pictures.forEach((name, picture) -> {
            sum.update(name.getBytes(StandardCharsets.UTF_8));
            picture.ifPresent(sum::update);
        });
        return sum.getValue();
    }

    /**
     * Paints one.
     *
     * @param colour of the cloth
     * @param into   gets {@link #BYTES}, from {@code at} on
     */
    public void paint(@NotNull String colour, @NotNull List<BannerPattern> patterns, byte @NotNull [] into, int at) {
        for (int i = 3; i < BYTES; i += 4) {
            into[at + i] = (byte) FULL;
        }
        lay(CLOTH, colour, into, at);
        patterns.forEach(pattern -> lay(pattern.name(), pattern.colour(), into, at));
    }

    private void lay(@NotNull String name, @NotNull String colour, byte @NotNull [] into, int at) {
        byte[] picture = picture(name);
        Integer dye = DrawnBlocks.dye(colour);
        if (picture == null || dye == null) {
            return;
        }
        for (int i = 0; i < BYTES; i += 4) {
            int alpha = picture[i + 3] & FULL;
            for (int c = 0; c < 3 && alpha > 0; c++) {
                int own = (picture[i + c] & FULL) * (dye >> 16 - 8 * c & FULL) / FULL;
                int below = into[at + i + c] & FULL;
                into[at + i + c] = (byte) ((own * alpha + below * (FULL - alpha) + FULL / 2) / FULL);
            }
        }
    }

    private synchronized byte @Nullable [] picture(@NotNull String name) {
        return this.pictures.getOrDefault(name, Optional.empty()).orElse(null);
    }
}
