package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BannerPattern;
import com.minecraftcitiesnetwork.prettymap.shape.Assets;
import com.minecraftcitiesnetwork.prettymap.shape.BannerPictures;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Numbers the designs of banners in all worlds, and paints them when a page asks. Only their names are on disk, as painting one takes less
 * time than reading it would.
 */
public final class BannerFiles {

    /** Each takes about 100 bytes, on the disk and in memory. Further ones show no patterns. */
    private static final int MOST = 100_000;
    private static final String BETWEEN = " ";
    /** Browsers know whole numbers only up to 53 bits, and the sum of the pictures takes 32. */
    private static final int MOST_SALT = 1 << 20;

    private final Path names;
    /** Another one for each file of names, so that no browser takes the designs of an older map for those of this one. */
    private final long salt;
    private final Map<String, Integer> numbers = new HashMap<>();
    // Guarded by this
    private final List<String> designs = new ArrayList<>();
    private @Nullable BannerPictures pictures;
    private long version;
    /** How many the file knows. Only the thread that draws uses it. */
    private int noted;

    public BannerFiles(@NotNull Path folder) throws IOException {
        this.names = folder.resolve("banners.txt");
        String all = Files.exists(this.names) ? Files.readString(this.names) : "";
        // What came after the last end of a line was cut off, and nothing uses it
        String whole = all.substring(0, all.lastIndexOf('\n') + 1);
        List<String> lines = whole.lines().toList();
        this.salt = lines.isEmpty() ? ThreadLocalRandom.current().nextInt(1, MOST_SALT) : Long.parseLong(lines.getFirst());
        lines.stream().skip(1).forEach(this::add);
        if (whole.length() != all.length() || lines.isEmpty()) {
            Files.createDirectories(folder);
            Files.writeString(this.names, whole.isEmpty() ? this.salt + "\n" : whole);
        }
        this.noted = this.designs.size();
    }

    private void add(@NotNull String design) {
        this.numbers.put(design, this.designs.size());
        this.designs.add(design);
    }

    /** The same for good. Null when there are too many. @param patterns as in {@link BannerPattern#look} */
    @Nullable Integer numberOf(@NotNull String colour, @NotNull String patterns) {
        String design = colour + BETWEEN + patterns;
        Integer known = this.numbers.get(design);
        if (known != null) {
            return known;
        }
        synchronized (this) {
            if (this.designs.size() >= MOST) {
                return null;
            }
            add(design);
            if (this.pictures != null) {
                this.pictures.learn(BannerPattern.all(patterns));
            }
            return this.designs.size() - 1;
        }
    }

    /** Has to come before pieces with new designs: a number must never get lost once a piece uses it. */
    void noteDesigns() throws IOException {
        if (this.designs.size() > this.noted) {
            Files.writeString(this.names, String.join("\n", this.designs.subList(this.noted, this.designs.size())) + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            this.noted = this.designs.size();
        }
    }

    /** Goes by these resource packs from now on. */
    synchronized void start(@NotNull Assets assets) {
        BannerPictures next = new BannerPictures(assets);
        this.designs.forEach(design -> next.learn(BannerPattern.all(design)));
        this.pictures = next;
        this.version = this.salt << Integer.SIZE | next.sum();
    }

    /** Is another number when the same designs look different. 0 while nobody knows. */
    public synchronized long version() {
        return this.version;
    }

    /** What the banners with these numbers look like, one after the other. Null when one of them is not known. */
    public @Nullable MapFile read(@NotNull Collection<Integer> wanted, long version) throws IOException {
        List<String> looks = new ArrayList<>();
        BannerPictures from;
        boolean isFixed;
        synchronized (this) {
            from = this.pictures;
            isFixed = version == this.version;
            for (int number : wanted) {
                if (number < 0 || number >= this.designs.size() || from == null) {
                    return null;
                }
                looks.add(this.designs.get(number));
            }
        }
        byte[] all = new byte[looks.size() * BannerPictures.BYTES];
        for (int i = 0; i < looks.size(); i++) {
            String[] parts = looks.get(i).split(BETWEEN, 2);
            from.paint(parts[0], BannerPattern.all(parts.length < 2 ? "" : parts[1]), all, i * BannerPictures.BYTES);
        }
        return new MapFile(Pack.zip(all), isFixed);
    }
}
