package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * What the displays of a world say. As with signs, the map keeps no text: only a number for each, which is another one when it says or
 * looks otherwise. The text itself is read out of the world each time somebody comes near. Any thread may ask.
 */
final class DisplayTexts {

    /** Begins the number of a text where others have the name of a model. */
    private static final String NUMBER = "#";
    /** Behind the text and before each of the numbers of how it stands, which {@link Standing} writes. */
    private static final char GAP = ' ';
    private static final int NUMBERS = 12;
    /** So many bits has a number. */
    private static final int BITS = 29;
    private static final int CHUNK = 16;

    /**
     * How a text goes on from the place of its display.
     *
     * @param yaw   which way it looks as far as it does not turn on its own, in degrees, as {@code pitch}
     * @param moveX how far it is moved, in blocks, as the next two
     */
    record Stand(float yaw, float pitch, float moveX, float moveY, float moveZ) {

        private static final String END = ";";
        private static final String BETWEEN = ",";
        private static final float PARTS = 10_000;

        @NotNull String written() {
            StringBuilder out = new StringBuilder();
            for (float number : new float[] {this.yaw, this.pitch, this.moveX, this.moveY, this.moveZ}) {
                out.append(out.isEmpty() ? "" : BETWEEN).append(Math.round(number * PARTS));
            }
            return out + END;
        }

        private static @NotNull Stand read(@NotNull String written) {
            String[] parts = written.split(BETWEEN);
            float[] all = new float[parts.length];
            for (int i = 0; i < all.length; i++) {
                all[i] = Integer.parseInt(parts[i]) / PARTS;
            }
            return new Stand(all[0], all[1], all[2], all[3], all[4]);
        }
    }

    /** All that a picture needs. */
    record Said(@NotNull Stand stand, @NotNull DisplayText text) {
    }

    private final Path regions;
    /** Nobody without this can find out by trying what a text says that only its number leaves the server of. */
    private final byte[] salt;
    /** All texts of chunks that the server told of and has not saved since. */
    private final Map<ChunkPlace, List<BlockDetail>> told = new ConcurrentHashMap<>();
    /** Chunks that say something else than the map has noted, such as after the server was killed before it saved them. */
    private final Set<ChunkPlace> doubtful = ConcurrentHashMap.newKeySet();

    DisplayTexts(@NotNull Path regions, byte @NotNull [] salt) {
        this.regions = regions;
        this.salt = salt.clone();
    }

    /** The server says what all displays of a chunk say right now. */
    void hear(@NotNull ChunkPlace chunk, @NotNull List<BlockDetail> texts) {
        this.told.put(chunk, texts);
    }

    /** From now on the file of the world knows all of a chunk. */
    void forget(@NotNull ChunkPlace chunk) {
        this.told.remove(chunk);
    }

    void clear() {
        this.told.clear();
        this.doubtful.clear();
    }

    /** Those that have to be read again. They are asked for once. */
    @NotNull Set<ChunkPlace> takeDoubtful() {
        Set<ChunkPlace> all = new HashSet<>(this.doubtful);
        this.doubtful.removeAll(all);
        return all;
    }

    /** What the map may note of it: how it stands, and a number for what it says. Anything else stays as it is. */
    @NotNull BlockDetail withoutText(@NotNull BlockDetail detail) {
        if (detail.kind() != BlockDetail.Kind.TEXT) {
            return detail;
        }
        int end = endOfText(detail.look());
        return new BlockDetail(detail.x(), detail.y(), detail.z(), BlockDetail.TEXT + NUMBER + numberOf(detail.look().substring(0, end)) + detail.look().substring(end));
    }

    private static int endOfText(@NotNull String look) {
        int end = look.length();
        for (int i = 0; i < NUMBERS; i++) {
            end = look.lastIndexOf(GAP, end - 1);
        }
        return end;
    }

    private int numberOf(@NotNull String text) {
        try {
            MessageDigest sum = MessageDigest.getInstance("SHA-256");
            sum.update(this.salt);
            return ByteBuffer.wrap(sum.digest(text.getBytes(StandardCharsets.UTF_8))).getInt() >>> Integer.SIZE - BITS;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java has this", ex);
        }
    }

    /** The number of one that {@link #withoutText} left. */
    static int numberIn(@NotNull Standing noted) {
        return Integer.parseInt(noted.model().substring(NUMBER.length()));
    }

    /**
     * What some displays of a piece say, by their numbers. One that says something else by now is missing.
     *
     * @param wanted numbers that the piece on the map has
     */
    @NotNull Map<Integer, Said> in(int pieceX, int pieceZ, @NotNull Collection<Integer> wanted) throws IOException {
        Map<Integer, Said> all = new HashMap<>();
        int across = Piece.CELLS / CHUNK;
        EntityDetails files = new EntityDetails(this.regions, Map::of);
        try {
            for (int i = 0; i < across * across && all.size() < wanted.size(); i++) {
                ChunkPlace chunk = new ChunkPlace(pieceX * across + i % across, pieceZ * across + i / across);
                List<BlockDetail> texts = this.told.get(chunk);
                if (texts == null) {
                    texts = files.details(chunk.x(), chunk.z(), Set.of(BlockDetail.Kind.TEXT));
                }
                for (BlockDetail detail : texts == null ? List.<BlockDetail>of() : texts) {
                    String text = detail.look().substring(0, endOfText(detail.look()));
                    int number = numberOf(text);
                    if (wanted.contains(number)) {
                        String[] parts = text.substring(BlockDetail.TEXT.length()).split(Stand.END, 2);
                        all.put(number, new Said(Stand.read(parts[0]), DisplayText.read(parts[1])));
                    }
                }
            }
        } finally {
            files.close();
        }
        if (all.size() < Set.copyOf(wanted).size()) {
            for (int i = 0; i < across * across; i++) {
                this.doubtful.add(new ChunkPlace(pieceX * across + i % across, pieceZ * across + i / across));
            }
        }
        return all;
    }
}
