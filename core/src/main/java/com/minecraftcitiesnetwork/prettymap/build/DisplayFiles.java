package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.city.Prop;
import com.minecraftcitiesnetwork.prettymap.city.PropWriter;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.DisplayPictures;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Paints the texts of displays when a page asks for them. As with signs it answers only for those that the drawn map has, so nobody finds
 * out more by asking for others.
 */
public final class DisplayFiles {

    /** Before each picture: how wide and high it is, how it turns, and the five numbers of {@link DisplayTexts.Stand}. */
    private static final int HEAD = 8 * Integer.BYTES;

    private final Logger logger;
    private final Map<PieceStore, DisplayTexts> worlds = new ConcurrentHashMap<>();
    private volatile @Nullable DisplayPictures pictures;
    private volatile boolean isWanted;

    public DisplayFiles(@NotNull Logger logger) {
        this.logger = logger;
    }

    void open(@NotNull PieceStore store, @NotNull DisplayTexts texts) {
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
            this.pictures = new DisplayPictures(assets, this.logger);
        }
    }

    boolean hasLetters() {
        return this.pictures != null;
    }

    /** Is another number when letters look different. 0 while pages get no texts. */
    public long version() {
        DisplayPictures now = this.pictures;
        return this.isWanted && now != null ? now.sum() + 1 : 0;
    }

    /**
     * The pictures of some texts of a piece, in the order of their numbers there. Null when the map does not show one of them, or not any more.
     *
     * @param version as {@link #version}
     */
    public @Nullable MapFile read(@NotNull PieceStore store, int x, int z, @NotNull List<Integer> numbers, long version) throws IOException {
        DisplayPictures painter = this.pictures;
        DisplayTexts texts = this.worlds.get(store);
        if (painter == null || texts == null || !this.isWanted || version != painter.sum() + 1 || !shown(store, x, z).containsAll(numbers)) {
            return null;
        }
        Map<Integer, DisplayTexts.Said> said = texts.in(x, z, Set.copyOf(numbers));
        if (!said.keySet().containsAll(numbers)) {
            return null;
        }
        List<ByteBuffer> all = new ArrayList<>();
        for (int number : numbers) {
            all.add(file(said.get(number), painter));
        }
        ByteBuffer out = ByteBuffer.allocate(all.stream().mapToInt(ByteBuffer::remaining).sum());
        all.forEach(out::put);
        return new MapFile(Pack.zip(out.array()), true);
    }

    /** One without a picture has no width and no height. */
    private static @NotNull ByteBuffer file(@NotNull DisplayTexts.Said said, @NotNull DisplayPictures painter) {
        DisplayPictures.Painted picture = painter.paint(said.text());
        DisplayTexts.Stand stand = said.stand();
        ByteBuffer out = ByteBuffer.allocate(HEAD + (picture == null ? 0 : picture.dots().length)).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(picture == null ? 0 : picture.wide()).putInt(picture == null ? 0 : picture.high()).putInt(DisplayText.TURNS.indexOf(said.text().turns()));
        out.putFloat(stand.yaw()).putFloat(stand.pitch()).putFloat(stand.moveX()).putFloat(stand.moveY()).putFloat(stand.moveZ());
        if (picture != null) {
            out.put(picture.dots());
        }
        return out.rewind();
    }

    /** The numbers of all texts that a piece has. */
    private static @NotNull Set<Integer> shown(@NotNull PieceStore store, int x, int z) throws IOException {
        MapFile file = store.read(new PieceStore.Key(PropWriter.LEVEL, x >> 1, z >> 1), -1, -1);
        if (file == null) {
            return Set.of();
        }
        // Four pieces lie in one file, after the length of each
        ByteBuffer all = ByteBuffer.wrap(Pack.unzip(file.packed())).order(ByteOrder.LITTLE_ENDIAN);
        int part = x & 1 | (z & 1) << 1;
        int from = 4 * Integer.BYTES;
        for (int i = 0; i < part; i++) {
            from += all.getInt(i * Integer.BYTES);
        }
        int length = all.getInt(part * Integer.BYTES);
        return length == 0 ? Set.of() : PropWriter.modelsIn(all.slice(from, length).order(ByteOrder.LITTLE_ENDIAN)).stream().map(Prop::textOf).filter(number -> number >= 0)
                .collect(Collectors.toSet());
    }
}
