package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.RegionFolder;
import com.minecraftcitiesnetwork.prettymap.store.PackedParts;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Remembers how every chunk looked when it was drawn, and which patches still have to be drawn. One thread only. Large worlds have hundreds of megabytes of that, so the
 * chunks lie in the file in small parts, and only a few of those are in memory. What was changed stays there until it is saved, as the file must never say more
 * about chunks than about patches.
 */
final class ChunkLedger {

    /** Changes when the format of the drawn pieces changes, which makes everything be drawn anew. */
    private static final int FORMAT = 3;
    /** The same pieces, but in this file both numbers of a chunk stand together. In columns they pack to three quarters. */
    private static final int ROWS = 2;
    /** Changes when the same chunks get another fingerprint than before. Nothing is drawn anew because of that. */
    private static final int FINGERPRINTS = 2;
    /** From a version that made them in another way, so it cannot be compared. */
    private static final int UNKNOWN = 0;

    /** So many groups may be in memory besides those that were changed, 32 kB each. */
    private static final int AT_ONCE = 64;
    /** Its place, and two numbers for each chunk. */
    private static final int REGION_BYTES = 2 * Integer.BYTES + RegionFolder.CHUNKS * 2 * Integer.BYTES;

    record Place(int x, int z) {
    }

    private record Region(int @NotNull [] savedAt, int @NotNull [] fingerprints) {

        private Region() {
            this(new int[RegionFolder.CHUNKS], new int[RegionFolder.CHUNKS]);
        }
    }

    /** 2 x 2 regions, which are one part of the file. Each alone would take more of the disk. */
    private static final class Group {

        /** Null while they are only in the file. */
        private Region @Nullable [] regions;
        /** How many of the four there are. */
        private int count;
        /** Null when it is not in the file yet. */
        private PackedParts.@Nullable Spot spot;
        private boolean isChanged;

        private Group(int count, PackedParts.@Nullable Spot spot) {
            this.count = count;
            this.spot = spot;
        }
    }

    private final Path file;
    /** By their place, in regions divided by two. */
    private final Map<Place, Group> groups = new LinkedHashMap<>();
    /** Those in memory, the one that came first at the front. */
    private final Deque<Group> here = new ArrayDeque<>();
    private final int atOnce;
    private boolean isOld;
    private final Set<Place> drawn = new HashSet<>();
    /** What was left out of patches when they were drawn, as {@link LandCut#number} has it. Whole ones are not in it. */
    private final Map<Place, Integer> cuts = new HashMap<>();
    /** What stood in chunks when they were drawn, as a number. Those with nothing are not in it. */
    private final Map<Place, Integer> props = new HashMap<>();
    /** Null when nobody knows, as in a map of version 0.1.5. */
    private @Nullable DrawnLooks looks;

    ChunkLedger(@NotNull Path file) {
        this(file, AT_ONCE);
    }

    /** @param atOnce so many groups may be in memory */
    ChunkLedger(@NotNull Path file, int atOnce) {
        this.file = file;
        this.atOnce = atOnce;
    }

    /** Returns false when the map on disk is of another format, and has to go. */
    boolean load() throws IOException {
        if (Files.notExists(this.file)) {
            return true;
        }
        try (PackedParts parts = new PackedParts(this.file)) {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(parts.next()));
            int format = in.readInt();
            if (format != FORMAT && format != ROWS) {
                return false;
            }
            for (int left = in.readInt(); left > 0; left--) {
                this.drawn.add(new Place(in.readInt(), in.readInt()));
            }
            int regions = in.readInt();
            if (in.available() == 0 && parts.hasNext()) {
                while (regions > 0) {
                    regions -= find(parts.next(), parts.last());
                }
                in = new DataInputStream(new ByteArrayInputStream(parts.next()));
            } else {
                // All in one part, as older versions wrote it. It stays in memory until it is saved in many
                this.isOld = true;
                for (; regions > 0; regions--) {
                    readRegion(in, format);
                }
            }
            // Older files end before one of these, and had nothing of the kind
            read(in, this.cuts);
            read(in, this.props);
            if ((in.available() > 0 ? in.readInt() : 0) != FINGERPRINTS) {
                this.isOld = true;
                for (Group group : this.groups.values()) {
                    bring(group);
                    // Before the next one comes, or this one might have to go again
                    group.isChanged = true;
                    for (Region region : group.regions) {
                        if (region != null) {
                            Arrays.fill(region.fingerprints, UNKNOWN);
                        }
                    }
                }
            }
            this.looks = in.available() > 0 ? new DrawnLooks(in.readInt(), in.readLong(), in.readInt()) : null;
        }
        return true;
    }

    /** How large the file is that each {@link #save} writes as a whole, or 0 when nobody knows. */
    long bytes() {
        return this.file.toFile().length();
    }

    /** Whether the file is as another version wrote it, and should be written anew soon. */
    boolean isOld() {
        return this.isOld;
    }

    private void readRegion(@NotNull DataInputStream in, int format) throws IOException {
        Region region = regionToChange(in.readInt(), in.readInt());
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

    /** Notes which group a part of the file holds. Returns how many regions are in it. */
    private int find(byte @NotNull [] content, @NotNull PackedParts.Spot spot) throws IOException {
        int count = content.length / REGION_BYTES;
        if (count == 0 || count * REGION_BYTES != content.length) {
            throw new ZipException("Not a list of chunks");
        }
        ByteBuffer first = ByteBuffer.wrap(content);
        this.groups.put(groupOf(first.getInt(), first.getInt()), new Group(count, spot));
        return count;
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
        List<Place> done = this.drawn.stream().filter(patch -> !open.contains(patch)).toList();
        Map<Group, PackedParts.Spot> written = new HashMap<>();
        if (Files.notExists(this.file)) {
            // Somebody has deleted it meanwhile, so there is nothing to copy from
            for (Group group : this.groups.values()) {
                if (group.regions == null) {
                    lose(group);
                    this.here.add(group);
                }
                group.isChanged = true;
            }
        }
        PackedParts.write(this.file, parts -> {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(FORMAT);
            out.writeInt(done.size());
            for (Place patch : done) {
                out.writeInt(patch.x);
                out.writeInt(patch.z);
            }
            out.writeInt(this.groups.values().stream().mapToInt(group -> group.count).sum());
            parts.add(bytes.toByteArray());
            for (Map.Entry<Place, Group> one : this.groups.entrySet()) {
                Group group = one.getValue();
                if (group.count > 0) {
                    written.put(group, group.isChanged ? parts.add(bytesOf(one.getKey(), group)) : parts.copy(group.spot));
                }
            }
            bytes.reset();
            write(out, this.cuts);
            write(out, this.props);
            out.writeInt(FINGERPRINTS);
            if (this.looks != null) {
                out.writeInt(this.looks.count());
                out.writeLong(this.looks.fingerprint());
                out.writeInt(this.looks.style());
            }
            parts.add(bytes.toByteArray());
        });
        // Only now, as until here the file from before counts
        written.forEach((group, spot) -> {
            group.spot = spot;
            group.isChanged = false;
        });
        this.isOld = false;
        makeRoom(null);
    }

    private static byte @NotNull [] bytesOf(@NotNull Place place, @NotNull Group group) {
        ByteBuffer all = ByteBuffer.allocate(group.count * REGION_BYTES);
        for (int i = 0; i < group.regions.length; i++) {
            Region region = group.regions[i];
            if (region != null) {
                all.putInt(place.x * 2 + i % 2).putInt(place.z * 2 + i / 2);
                all.asIntBuffer().put(region.savedAt).put(region.fingerprints);
                all.position(all.position() + 2 * RegionFolder.CHUNKS * Integer.BYTES);
            }
        }
        return all.array();
    }

    private static @NotNull Place groupOf(int regionX, int regionZ) {
        return new Place(regionX >> 1, regionZ >> 1);
    }

    private static int indexInGroup(int regionX, int regionZ) {
        return (regionX & 1) + (regionZ & 1) * 2;
    }

    /** Gets a group back from the file. */
    private void bring(@NotNull Group group) throws IOException {
        if (group.regions != null) {
            return;
        }
        Region[] regions = new Region[4];
        try {
            ByteBuffer all = ByteBuffer.wrap(PackedParts.read(this.file, group.spot));
            for (int i = 0; i < group.count; i++) {
                Region region = new Region();
                regions[indexInGroup(all.getInt(), all.getInt())] = region;
                all.asIntBuffer().get(region.savedAt).get(region.fingerprints);
                all.position(all.position() + 2 * RegionFolder.CHUNKS * Integer.BYTES);
            }
            group.regions = regions;
        } catch (ZipException | EOFException | NoSuchFileException ex) {
            // Broken or gone since the start. Whatever else goes wrong may work the next time
            lose(group);
        }
        this.here.add(group);
        makeRoom(group);
    }

    /** As if nobody had ever looked at its chunks, so they are drawn again when somebody does. */
    private static void lose(@NotNull Group group) {
        group.regions = new Region[4];
        group.count = 0;
        group.isChanged = true;
    }

    private void makeRoom(@Nullable Group except) {
        for (int left = this.here.size(); left > 0 && this.here.size() > this.atOnce; left--) {
            Group group = this.here.poll();
            if (group == except || group.isChanged) {
                this.here.add(group);
            } else {
                group.regions = null;
            }
        }
    }

    /** How many groups take memory. */
    int groupsHere() {
        return this.here.size();
    }

    private @Nullable Region region(int regionX, int regionZ) throws IOException {
        Group group = this.groups.get(groupOf(regionX, regionZ));
        if (group == null) {
            return null;
        }
        bring(group);
        return group.regions[indexInGroup(regionX, regionZ)];
    }

    private @NotNull Region regionToChange(int regionX, int regionZ) throws IOException {
        Group group = this.groups.get(groupOf(regionX, regionZ));
        if (group == null) {
            group = new Group(0, null);
            group.regions = new Region[4];
            this.groups.put(groupOf(regionX, regionZ), group);
            this.here.add(group);
        }
        bring(group);
        group.isChanged = true;
        int i = indexInGroup(regionX, regionZ);
        if (group.regions[i] == null) {
            group.regions[i] = new Region();
            group.count++;
        }
        return group.regions[i];
    }

    /**
     * When the chunk was saved as it was last looked at, in seconds. Zero: never looked at. Below zero: it came from the
     * server's memory, that many seconds after the beginning of time.
     */
    int savedAt(int chunkX, int chunkZ) throws IOException {
        Region region = region(chunkX >> 5, chunkZ >> 5);
        return region == null ? 0 : region.savedAt[index(chunkX, chunkZ)];
    }

    /** Returns whether the blocks are others than when the chunk was last looked at, or whether it was not there then. */
    boolean look(int chunkX, int chunkZ, int savedAt, int fingerprint) throws IOException {
        if (savedAt == 0 && !this.groups.containsKey(groupOf(chunkX >> 5, chunkZ >> 5))) {
            // Nobody has ever been there, and that needs no note
            return false;
        }
        Region region = regionToChange(chunkX >> 5, chunkZ >> 5);
        int i = index(chunkX, chunkZ);
        boolean isChanged = region.savedAt[i] == 0 ? savedAt != 0 : region.fingerprints[i] != fingerprint
                // Not saved since then, so it is the same whatever its fingerprint was
                && (region.fingerprints[i] != UNKNOWN || region.savedAt[i] != savedAt);
        region.savedAt[i] = savedAt;
        region.fingerprints[i] = fingerprint;
        return isChanged;
    }

    /** Whether any chunk of the region was there when somebody last looked. */
    boolean hasChunks(int regionX, int regionZ) throws IOException {
        Region region = region(regionX, regionZ);
        return region != null && Arrays.stream(region.savedAt).anyMatch(savedAt -> savedAt != 0);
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

    boolean hasProps(@NotNull Place chunk) {
        return this.props.containsKey(chunk);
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

    int fingerprint(int chunkX, int chunkZ) throws IOException {
        Region region = region(chunkX >> 5, chunkZ >> 5);
        return region == null ? 0 : region.fingerprints[index(chunkX, chunkZ)];
    }
}
