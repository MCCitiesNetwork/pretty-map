package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Remembers how every chunk looked when it was drawn, and which patches still have to be drawn. One thread only. */
final class ChunkLedger {

    /** Changes when the format of the drawn pieces changes, which makes everything be drawn anew. */
    private static final int FORMAT = 3;
    /** The same pieces, but in this file both numbers of a chunk stand together. In columns they pack to three quarters. */
    private static final int ROWS = 2;
    /** Changes when the same chunks get another fingerprint than before. Nothing is drawn anew because of that. */
    private static final int FINGERPRINTS = 2;
    /** From a version that made them in another way, so it cannot be compared. */
    private static final int UNKNOWN = 0;

    record Place(int x, int z) {
    }

    private record Region(int @NotNull [] savedAt, int @NotNull [] fingerprints) {
    }

    private final Path file;
    private final Map<Place, Region> regions = new HashMap<>();
    private final Set<Place> drawn = new HashSet<>();
    /** What was left out of patches when they were drawn, as {@link LandCut#number} has it. Whole ones are not in it. */
    private final Map<Place, Integer> cuts = new HashMap<>();
    /** What stood in chunks when they were drawn, as a number. Those with nothing are not in it. */
    private final Map<Place, Integer> props = new HashMap<>();
    /** Null when nobody knows, as in a map of version 0.1.5. */
    private @Nullable DrawnLooks looks;

    ChunkLedger(@NotNull Path file) {
        this.file = file;
    }

    /** Returns false when the map on disk is of another format, and has to go. */
    boolean load() throws IOException {
        if (Files.notExists(this.file)) {
            return true;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(
                Pack.unzip(Files.readAllBytes(this.file))))) {
            int format = in.readInt();
            if (format != FORMAT && format != ROWS) {
                return false;
            }
            for (int left = in.readInt(); left > 0; left--) {
                this.drawn.add(new Place(in.readInt(), in.readInt()));
            }
            for (int left = in.readInt(); left > 0; left--) {
                Region region = region(new Place(in.readInt(), in.readInt()));
                if (format == ROWS) {
                    for (int i = 0; i < RegionFolder.CHUNKS; i++) {
                        region.savedAt[i] = in.readInt();
                        region.fingerprints[i] = in.readInt();
                    }
                } else {
                    read(in, region.savedAt);
                    read(in, region.fingerprints);
                }
            }
            // Older files end before one of these, and had nothing of the kind
            read(in, this.cuts);
            read(in, this.props);
            if ((in.available() > 0 ? in.readInt() : 0) != FINGERPRINTS) {
                this.regions.values().forEach(region -> Arrays.fill(region.fingerprints, UNKNOWN));
            }
            this.looks = in.available() > 0 ? new DrawnLooks(in.readInt(), in.readLong(), in.readInt()) : null;
        }
        return true;
    }

    private static void read(@NotNull DataInputStream in, int @NotNull [] into) throws IOException {
        for (int i = 0; i < into.length; i++) {
            into[i] = in.readInt();
        }
    }

    private static void write(@NotNull DataOutputStream out, int @NotNull [] numbers) throws IOException {
        for (int number : numbers) {
            out.writeInt(number);
        }
    }

    private static void read(@NotNull DataInputStream in, @NotNull Map<Place, Integer> into) throws IOException {
        for (int left = in.available() > 0 ? in.readInt() : 0; left > 0; left--) {
            into.put(new Place(in.readInt(), in.readInt()), in.readInt());
        }
    }

    private static void write(@NotNull DataOutputStream out, @NotNull Map<Place, Integer> from) throws IOException {
        out.writeInt(from.size());
        for (Map.Entry<Place, Integer> one : from.entrySet()) {
            out.writeInt(one.getKey().x);
            out.writeInt(one.getKey().z);
            out.writeInt(one.getValue());
        }
    }

    /** @param open patches that are drawn, but not with the latest blocks */
    void save(@NotNull Set<Place> open) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeInt(FORMAT);
            List<Place> done = this.drawn.stream().filter(patch -> !open.contains(patch)).toList();
            out.writeInt(done.size());
            for (Place patch : done) {
                out.writeInt(patch.x);
                out.writeInt(patch.z);
            }
            out.writeInt(this.regions.size());
            for (Map.Entry<Place, Region> region : this.regions.entrySet()) {
                out.writeInt(region.getKey().x);
                out.writeInt(region.getKey().z);
                write(out, region.getValue().savedAt);
                write(out, region.getValue().fingerprints);
            }
            write(out, this.cuts);
            write(out, this.props);
            out.writeInt(FINGERPRINTS);
            if (this.looks != null) {
                out.writeInt(this.looks.count());
                out.writeLong(this.looks.fingerprint());
                out.writeInt(this.looks.style());
            }
        }
        Pack.write(this.file, Pack.zip(bytes.toByteArray()));
    }

    private @NotNull Region region(@NotNull Place place) {
        return this.regions.computeIfAbsent(place,
                key -> new Region(new int[RegionFolder.CHUNKS], new int[RegionFolder.CHUNKS]));
    }

    /**
     * When the chunk was saved as it was last looked at, in seconds. Zero: never looked at. Below zero: it came from the
     * server's memory, that many seconds after the beginning of time.
     */
    int savedAt(int chunkX, int chunkZ) {
        Region region = this.regions.get(new Place(chunkX >> 5, chunkZ >> 5));
        return region == null ? 0 : region.savedAt[index(chunkX, chunkZ)];
    }

    /** Returns whether the blocks are others than when the chunk was last looked at, or whether it was not there then. */
    boolean look(int chunkX, int chunkZ, int savedAt, int fingerprint) {
        Region region = region(new Place(chunkX >> 5, chunkZ >> 5));
        int i = index(chunkX, chunkZ);
        boolean isChanged = region.savedAt[i] == 0 ? savedAt != 0 : region.fingerprints[i] != fingerprint
                // Not saved since then, so it is the same whatever its fingerprint was
                && (region.fingerprints[i] != UNKNOWN || region.savedAt[i] != savedAt);
        region.savedAt[i] = savedAt;
        region.fingerprints[i] = fingerprint;
        return isChanged;
    }

    private static int index(int chunkX, int chunkZ) {
        return (chunkX & 31) + (chunkZ & 31) * 32;
    }

    int cut(@NotNull Place patch) {
        return this.cuts.getOrDefault(patch, LandCut.WHOLE);
    }

    void setCut(@NotNull Place patch, int number) {
        if (number == LandCut.WHOLE) {
            this.cuts.remove(patch);
        } else {
            this.cuts.put(patch, number);
        }
    }

    /** The chunks that had something standing in them. */
    @NotNull Set<Place> withProps() {
        return Set.copyOf(this.props.keySet());
    }

    /** Returns whether something else stands there than before. @param number 0 for nothing */
    boolean noteProps(@NotNull Place chunk, int number) {
        Integer before = number == 0 ? this.props.remove(chunk) : this.props.put(chunk, number);
        return (before == null ? 0 : before) != number;
    }

    /** How blocks looked in the patches that are drawn. */
    @Nullable DrawnLooks looks() {
        return this.looks;
    }

    void noteLooks(@NotNull DrawnLooks looks) {
        this.looks = looks;
    }

    @NotNull Set<Place> drawn() {
        return this.drawn;
    }

    int fingerprint(int chunkX, int chunkZ) {
        Region region = this.regions.get(new Place(chunkX >> 5, chunkZ >> 5));
        return region == null ? 0 : region.fingerprints[index(chunkX, chunkZ)];
    }
}
