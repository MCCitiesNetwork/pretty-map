package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import com.minecraftcitiesnetwork.prettymap.city.PatchBuilder;
import com.minecraftcitiesnetwork.prettymap.city.Piece;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.city.SeenSigns;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.SignPictures;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Paints what stands on signs when a page asks for it. It answers only for signs that the drawn map has, which are those that can be
 * seen, so nobody finds out more by asking for others.
 */
public final class SignFiles {

    /** So many signs are in one file, in the order of the piece. */
    static final int AT_ONCE = 32;
    /** Browsers know numbers up to this exactly. */
    private static final long MOST = 1L << 52;

    private final Logger logger;
    private final Map<PieceStore, SignTexts> worlds = new ConcurrentHashMap<>();
    private volatile @Nullable SignPictures pictures;
    private volatile boolean isWanted;

    public SignFiles(@NotNull Logger logger) {
        this.logger = logger;
    }

    void open(@NotNull PieceStore store, @NotNull SignTexts texts) {
        this.worlds.put(store, texts);
    }

    void close(@NotNull PieceStore store) {
        this.worlds.remove(store);
    }

    /** @param assets the packs to get letters from, when there are others than before, or null while they are the same or not open yet */
    void follow(boolean isWanted, @Nullable Assets assets) {
        this.isWanted = isWanted;
        if (!isWanted) {
            this.pictures = null;
        } else if (assets != null) {
            this.pictures = new SignPictures(assets, this.logger);
        }
    }

    boolean hasLetters() {
        return this.pictures != null;
    }

    /** Is another number when letters look different. 0 while pages get no signs. */
    public long version() {
        SignPictures now = this.pictures;
        return this.isWanted && now != null ? now.sum() + 1 : 0;
    }

    /**
     * The pictures of some signs of a piece. Null when there are none, or others than the page knows of.
     *
     * @param batch   0 for the first {@link #AT_ONCE}, and so on
     * @param version what they say and {@link #version}, together
     */
    public @Nullable MapFile read(@NotNull PieceStore store, int x, int z, int batch, long version) throws IOException {
        SignPictures painter = this.pictures;
        SignTexts texts = this.worlds.get(store);
        SeenSigns signs = painter == null || texts == null || !this.isWanted ? null : signs(store, x, z);
        // By a file from before, a page would put them on the wrong signs. It asks again once it has the new one
        if (signs == null || version != (signs.texts() + painter.sum() + 1) % MOST || batch * AT_ONCE >= signs.all().size()) {
            return null;
        }
        // Somebody may have just written something else, and the piece does not know of it yet: browsers would keep that as the old version
        List<BlockDetail> written = texts.in(x, z, signs.texts());
        if (written == null) {
            return null;
        }
        List<SeenSigns.Sign> wanted = signs.all().subList(batch * AT_ONCE, Math.min(signs.all().size(), (batch + 1) * AT_ONCE));
        byte[] all = new byte[wanted.size() * SignPictures.BYTES];
        for (int i = 0; i < wanted.size(); i++) {
            String look = look(written, wanted.get(i), x, z);
            if (look == null) {
                return null;
            }
            painter.paint(SignText.sides(look), wanted.get(i).isHanging(), all, i * SignPictures.BYTES);
        }
        return new MapFile(Pack.zip(all), true);
    }

    private static @Nullable String look(@NotNull List<BlockDetail> written, SeenSigns.@NotNull Sign sign, int x, int z) {
        int blockX = x * Piece.CELLS + sign.x();
        int blockY = sign.y() + PatchBuilder.BOTTOM;
        int blockZ = z * Piece.CELLS + sign.z();
        for (BlockDetail detail : written) {
            if (detail.x() == blockX && detail.y() == blockY && detail.z() == blockZ) {
                return detail.look();
            }
        }
        return null;
    }

    private static @Nullable SeenSigns signs(@NotNull PieceStore store, int x, int z) throws IOException {
        MapFile file = store.read(new PieceStore.Key(PropWriter.LEVEL, x >> 1, z >> 1), -1, -1);
        if (file == null) {
            return null;
        }
        // Four pieces lie in one file, after the length of each
        ByteBuffer all = ByteBuffer.wrap(Pack.unzip(file.packed())).order(ByteOrder.LITTLE_ENDIAN);
        int part = x & 1 | (z & 1) << 1;
        int from = 4 * Integer.BYTES;
        for (int i = 0; i < part; i++) {
            from += all.getInt(i * Integer.BYTES);
        }
        int length = all.getInt(part * Integer.BYTES);
        return length == 0 ? null : SeenSigns.read(all.slice(from, length));
    }
}
