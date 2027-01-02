package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import com.minecraftcitiesnetwork.prettymap.city.SeenSigns;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What stands on the signs of a world. The map keeps no text: it notes where signs are and one number for each chunk that is another one
 * when any of them says something else. The text itself is read out of the world each time somebody comes near. Any thread may ask.
 */
final class SignTexts {

    /** Begins the number of a chunk, behind the first of its signs. */
    private static final char SUM = '#';
    private static final Comparator<BlockDetail> ORDER = Comparator.comparingInt(BlockDetail::y).thenComparingInt(BlockDetail::z).thenComparingInt(BlockDetail::x);
    private static final int CHUNK = 16;

    private final Path regions;
    /** Nobody without this can find out by trying what a sign says that only its number leaves the server of. */
    private final byte[] salt;
    /** All signs of chunks that the server told of and has not saved since. */
    private final Map<ChunkPlace, List<BlockDetail>> told = new ConcurrentHashMap<>();
    /** Chunks that say something else than the map has noted, such as after the server was killed before it saved them. */
    private final Set<ChunkPlace> doubtful = ConcurrentHashMap.newKeySet();

    SignTexts(@NotNull Path regions, byte @NotNull [] salt) {
        this.regions = regions;
        this.salt = salt.clone();
    }

    /** The server says what stands on all signs of a chunk right now. */
    void hear(@NotNull ChunkPlace chunk, @NotNull List<BlockDetail> signs) {
        this.told.put(chunk, signs);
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

    /** What the map may note of the signs in a chunk: which sides of each glow, and behind the first the number for all their texts. */
    @NotNull List<BlockDetail> withoutText(@NotNull List<BlockDetail> signs) {
        List<BlockDetail> all = new ArrayList<>();
        for (BlockDetail sign : signs.stream().sorted(ORDER).toList()) {
            SignText[] sides = SignText.sides(sign.look());
            String look = BlockDetail.SIGN + ((glows(sides[0]) ? SeenSigns.FRONT_GLOWS : 0) + (glows(sides[1]) ? SeenSigns.BACK_GLOWS : 0));
            all.add(new BlockDetail(sign.x(), sign.y(), sign.z(), all.isEmpty() ? look + SUM + sumOf(signs) : look));
        }
        return all;
    }

    /** Which sides glow, as {@link SeenSigns.Sign#light} has it. @param look as {@link #withoutText} left it */
    static int glowOf(@NotNull String look) {
        int end = look.indexOf(SUM);
        return Integer.parseInt(look.substring(BlockDetail.SIGN.length(), end < 0 ? look.length() : end));
    }

    private static boolean glows(@Nullable SignText side) {
        return side != null && side.isGlowing();
    }

    private @NotNull String sumOf(@NotNull List<BlockDetail> signs) {
        try {
            MessageDigest sum = MessageDigest.getInstance("SHA-256");
            sum.update(this.salt);
            signs.stream().sorted(ORDER).forEach(sign -> {
                byte[] look = sign.look().getBytes(StandardCharsets.UTF_8);
                sum.update(ByteBuffer.allocate(4 * Integer.BYTES).putInt(sign.x()).putInt(sign.y()).putInt(sign.z()).putInt(look.length).array());
                sum.update(look);
            });
            // One change in four billion goes unnoticed
            return String.format("%08x", ByteBuffer.wrap(sum.digest()).getInt());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Every Java has this", ex);
        }
    }

    /** The numbers of chunks as {@link SeenSigns#texts} has them. @param noted all signs of a piece as {@link #withoutText} left them */
    static long sum(@NotNull List<BlockDetail> noted) {
        return SeenSigns.sum(noted.stream().map(BlockDetail::look).filter(look -> look.indexOf(SUM) >= 0).toList());
    }

    /**
     * All signs of a piece with their texts, whether they can be seen or not. Null when they are not what the map has noted.
     *
     * @param texts what the piece says of them
     */
    @Nullable List<BlockDetail> in(int pieceX, int pieceZ, long texts) throws IOException {
        List<BlockDetail> all = new ArrayList<>();
        List<BlockDetail> noted = new ArrayList<>();
        int across = Piece.CELLS / CHUNK;
        try (RegionFolder folder = new RegionFolder(this.regions)) {
            for (int i = 0; i < across * across; i++) {
                ChunkPlace chunk = new ChunkPlace(pieceX * across + i % across, pieceZ * across + i / across);
                List<BlockDetail> signs = this.told.get(chunk);
                if (signs == null) {
                    signs = folder.details(chunk.x(), chunk.z(), Set.of(BlockDetail.Kind.SIGN));
                }
                if (signs != null && !signs.isEmpty()) {
                    all.addAll(signs);
                    noted.addAll(withoutText(signs));
                }
            }
        }
        if (sum(noted) == texts) {
            return all;
        }
        for (int i = 0; i < across * across; i++) {
            this.doubtful.add(new ChunkPlace(pieceX * across + i % across, pieceZ * across + i / across));
        }
        return null;
    }
}
