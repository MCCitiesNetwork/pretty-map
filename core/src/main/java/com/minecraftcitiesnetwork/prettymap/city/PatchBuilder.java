package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.Biomes;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * Finds out what can be seen of a patch of land, and writes it down in small. Keeps its memory between patches, so
 * use one per thread.
 */
public final class PatchBuilder {

    /** How far around the patch it looks: daylight reaches less far than this. */
    public static final int MARGIN = 32;
    static final int WIDE = Patch.SIZE + 2 * MARGIN;
    /** The patch and its surroundings. All boxes are counted from its first column. */
    static final Box ALL = new Box(0, 0, WIDE, WIDE);
    private static final Box INSIDE = new Box(MARGIN, MARGIN, Patch.SIZE, Patch.SIZE);
    static final int TALLEST = 384;
    /** Heights are counted from here. */
    public static final int BOTTOM = -64;

    /** So much air below the roof makes a hall. A smaller gap in the rock does not. */
    private static final int HALL = 4;

    /** So many blocks away a block can make a difference: daylight, and what stands next to it. */
    static final int REACH = Sight.DEEPEST + 1;
    /** So many chunks away daylight can come from. */
    private static final int CHUNKS_OF_LIGHT = Math.ceilDiv(REACH, 16);
    /** Closes the way into caves, where daylight ends. */
    static final String WALL = "minecraft:black_concrete";
    /** Beyond this share of a patch it is quicker to work it out as a whole. */
    private static final float MOST = .6f;

    /**
     * A whole patch needs over a hundred megabytes, and a change little of that. Giving them back too early costs more
     * than it helps: the garbage collector then has to find such a large piece in a row again and again.
     */
    private static final long KEEP_LARGE = 60_000_000_000L;

    private static final int LIT = 1;
    private static final int SOLID = 2;
    private static final int OUTSIDE = 4;
    private static final int SHUT = 8;
    /** Reads the marks of eight blocks at once. */
    private static final VarHandle EIGHT = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final long LIT_IN_EIGHT = 0x0101010101010101L * LIT;
    private static final long SHUT_IN_EIGHT = 0x0101010101010101L * SHUT;

    private final Looks looks;
    private final int wall;
    private final Spread spread = new Spread();
    private final PieceWriter writer = new PieceWriter();
    private final RunCutter cutter = new RunCutter();
    private final CoarseCells coarse;
    private final BiomeColours usual;
    private final int[] kinds = new int[4096];
    /** The marks of all blocks above in each column of a chunk. */
    private final int[] shut = new int[256];
    private Box box = ALL;
    // Column by column, each from the bottom up
    private char[] blocks = new char[0];
    private byte[] marks = new byte[0];
    /** When these had to be about as large as they are, in nanoseconds. */
    private long neededAt;
    private int height;
    /** The lowest block of each column that sees the sky, and the lowest that does so without glass between. */
    private final int[] litFrom = new int[ALL.columns()];
    private final int[] outsideFrom = new int[ALL.columns()];
    private final int[] lowestLit = new int[ALL.columns()];
    /** Where the lowest block of each column lies, with nothing but sky below it. 0 unless the world floats. */
    private final int[] skyBelow = new int[ALL.columns()];

    public PatchBuilder(@NotNull Looks looks) {
        this.looks = looks;
        this.wall = looks.numberOf(WALL);
        this.coarse = new CoarseCells(looks, this.spread);
        this.usual = looks.biome(Looks.USUAL_BIOME, 0, 0);
    }

    /** Where the chunks come from. */
    @FunctionalInterface
    public interface Chunks {

        /** The blocks of a chunk; empty when there is none. */
        @NotNull List<ChunkSection> at(int chunkX, int chunkZ);
    }

    /** Draws a whole patch. */
    public @NotNull Patch build(@NotNull PatchView view, @NotNull Chunks chunks) {
        return draw(view, List.of(ALL), List.of(), chunks);
    }

    /**
     * Draws only what is different after something was built in some chunks. The result is the same as if the whole
     * patch were drawn again.
     */
    public @NotNull Patch update(@NotNull PatchView view, @NotNull Collection<ChunkPlace> built, @NotNull Chunks chunks) {
        int fromX = view.patchX * Patch.SIZE - MARGIN;
        int fromZ = view.patchZ * Patch.SIZE - MARGIN;
        // Kept, as reading them again could give something else
        Map<ChunkPlace, List<ChunkSection>> read = new HashMap<>();
        List<Box> all = new ArrayList<>();
        for (ChunkPlace chunk : built) {
            Box place = new Box(chunk.x() * 16 - fromX, chunk.z() * 16 - fromZ, 16, 16);
            if (place.meets(ALL)) {
                all.add(place);
                read.put(chunk, chunks.at(chunk.x(), chunk.z()));
                noteAir(view, place, read.get(chunk));
            }
        }
        // A new wall can close a hall that begins far away from it
        List<Box> opened = view.openAir.find(view.sight.kind());
        all.addAll(opened);
        List<Box> places = Gather.together(all, 2 * REACH, ALL);
        int columns = places.stream().mapToInt(place -> place.grow(2 * REACH).in(ALL).columns()).sum();
        Chunks known = (x, z) -> {
            List<ChunkSection> sections = read.get(new ChunkPlace(x, z));
            return sections == null ? chunks.at(x, z) : sections;
        };
        return columns > MOST * ALL.columns() ? build(view, known) : draw(view, places, opened, known);
    }

    /** @param opened chunks in which other air lies in the open than before. Real blocks may look the same there, but not rough cells */
    private @NotNull Patch draw(@NotNull PatchView view, @NotNull List<Box> places, @NotNull List<Box> opened,
                                @NotNull Chunks chunks) {
        this.writer.startPatch();
        boolean isAll = places.size() == 1 && places.getFirst().equals(ALL);
        List<Box> changed = new ArrayList<>();
        if (view.biomes == null) {
            view.biomes = new BiomeMap(this.usual);
        }
        for (Box place : places) {
            this.box = place.grow(2 * REACH).in(ALL);
            Map<Box, List<ChunkSection>> sections = fill(view, chunks);
            if (view.sight.kind() == WorldKind.ROOFED) {
                liftRoof(view.sight.roof() - BOTTOM);
            }
            leaveOutTheUnseen(view.sight, view.openAir);
            Box lit = place.grow(REACH).in(ALL);
            sections.forEach((chunk, blocks) -> {
                // Which water is seen, and so its biome, also depends on daylight from the chunks around it
                if (chunk.meets(place) || chunk.meets(lit) && blocks.stream().anyMatch(this::hasWater)) {
                    readBiomes(view, chunk, blocks);
                }
            });
            if (view.leftOut != null) {
                cut(view.leftOut);
            }
            Box different = view.blocks.take(cells(), lit, this.cutter);
            if (different != null) {
                changed.add(different);
            }
        }
        Box repainted = view.biomes.takeChanged();
        if (repainted != null) {
            changed.add(repainted);
        }
        List<Piece> pieces = new ArrayList<>();
        List<Patch.Ground> ground = new ArrayList<>();
        if (isAll || !changed.isEmpty() || !opened.isEmpty()) {
            write(view.blocks, 0, isAll ? places : changed, view, pieces);
            changed.addAll(opened);
            fromAfar(view, isAll ? places : changed, isAll, pieces, ground);
        }
        return new Patch(pieces, ground);
    }

    private @NotNull Columns.Cells cells() {
        return new Columns.Cells(this.blocks, this.box, this.height, 0);
    }

    /** @param areFilledIn whether all blocks of the patch are still in memory as they are seen */
    private void fromAfar(@NotNull PatchView view, @NotNull List<Box> changed, boolean areFilledIn,
                          @NotNull List<Piece> pieces, @NotNull List<Patch.Ground> ground) {
        int lowest = view.blocks.lowest();
        int bottom = lowest == Columns.NOTHING ? lowest : lowest / 4 * 4;
        // Everything counts from the bottom of the patch, so when that moves all has to be worked out again
        boolean isAll = areFilledIn || bottom != view.bottom;
        view.bottom = bottom;
        if (bottom == Columns.NOTHING) {
            view.cells2 = new Columns(WIDE / 2);
            view.cells4 = new Columns(WIDE / 4);
            write(view.cells2, 1, List.of(ALL), view, pieces);
            write(view.cells4, 2, List.of(ALL), view, pieces);
            pieces.add(new Piece(Picture.FIRST, view.patchX, view.patchZ, null));
            ground.add(new GroundSums(INSIDE.movedBy(-MARGIN)).finish());
            return;
        }
        List<Box> changed2 = new ArrayList<>();
        List<Box> changed4 = new ArrayList<>();
        List<Box> places = isAll ? List.of(ALL) : Gather.together(changed.stream().map(place -> place.onMultiplesOf(8))
                .toList(), 2 * CoarseCells.REACH, ALL);
        for (Box place : places) {
            this.box = place.grow(2 * CoarseCells.REACH).in(ALL);
            int high = view.blocks.height(this.box);
            if (!areFilledIn) {
                this.height = Math.max(high, bottom);
                reserve(this.height * this.box.columns());
                view.blocks.unpack(cells());
            }
            GroundSums sums = new GroundSums(place.in(INSIDE).columns() == 0 ? new Box(0, 0, 0, 0)
                    : place.in(INSIDE).movedBy(-MARGIN));
            CoarseCells.Result cells = this.coarse.build(cells(), bottom, high, view.sight.kind(), sums, view.skin,
                    view.biomes, view.openAir);
            Box part = place.grow(CoarseCells.REACH).in(ALL);
            Box different2 = view.cells2.take(cells.cells2(), part.dividedBy(2), this.cutter);
            Box different4 = view.cells4.take(cells.cells4(), part.dividedBy(4), this.cutter);
            if (different2 != null) {
                changed2.add(different2);
            }
            if (different4 != null) {
                changed4.add(different4);
            }
            if (place.meets(INSIDE)) {
                ground.add(sums.finish());
            }
        }
        Box worn = view.skin.takeChanged();
        if (worn != null) {
            changed2.add(worn.movedBy(MARGIN).onMultiplesOf(2).dividedBy(2));
        }
        if (isAll || worn != null) {
            pieces.add(new Piece(Picture.FIRST, view.patchX, view.patchZ, this.writer.write(view.skin.fromAfar(worn))));
        }
        write(view.cells2, 1, isAll ? places : changed2, view, pieces);
        write(view.cells4, 2, isAll ? places : changed4, view, pieces);
    }

    /** Writes the pieces of a level that hold any of the places. */
    private void write(@NotNull Columns columns, int level, @NotNull List<Box> places, @NotNull PatchView view,
                       @NotNull List<Piece> pieces) {
        int margin = MARGIN >> level;
        int across = Patch.SIZE / Piece.CELLS >> level;
        int bottom = level == 0 || view.bottom == Columns.NOTHING ? 0 : view.bottom >> level;
        for (int i = 0; i < across * across; i++) {
            // Each has one more column around it
            Box box = new Box(margin + i % across * Piece.CELLS - 1, margin + i / across * Piece.CELLS - 1, Piece.WIDE,
                    Piece.WIDE);
            if (places.stream().anyMatch(box::meets)) {
                ByteBuffer content = this.writer.write(columns, box.x(), box.z(), bottom,
                        level == 1 ? view.skin.of(i % across, i / across) : null);
                if (level == 0 && content != null) {
                    content = this.writer.append(content, view.biomes.ofPiece(i % across, i / across));
                }
                pieces.add(new Piece(level, view.patchX * across + i % across, view.patchZ * across + i / across, content));
            }
        }
    }

    private void reserve(int length) {
        long now = System.nanoTime();
        if (length > this.blocks.length / 4) {
            this.neededAt = now;
        }
        if (this.blocks.length < length || now - this.neededAt > KEEP_LARGE) {
            this.neededAt = now;
            // With room for somewhat higher ones, and the old ones may go first: these are the largest arrays there are
            this.blocks = new char[0];
            this.marks = new byte[0];
            int room = Math.min(length + length / 4, TALLEST * ALL.columns());
            this.blocks = new char[room];
            this.marks = new byte[room];
        }
    }

    /** Returns what each chunk holds. */
    private @NotNull Map<Box, List<ChunkSection>> fill(@NotNull PatchView view, @NotNull Chunks chunks) {
        Map<Box, List<ChunkSection>> all = new LinkedHashMap<>();
        int top = 0;
        for (int z = this.box.z() / 16; z * 16 < this.box.endZ(); z++) {
            for (int x = this.box.x() / 16; x * 16 < this.box.endX(); x++) {
                List<ChunkSection> sections = chunks.at(view.patchX * (Patch.SIZE / 16) - MARGIN / 16 + x,
                        view.patchZ * (Patch.SIZE / 16) - MARGIN / 16 + z);
                all.put(new Box(x * 16, z * 16, 16, 16), sections);
                for (ChunkSection section : sections) {
                    if (!isAir(section)) {
                        top = Math.max(top, section.y() * 16 - BOTTOM + 16);
                    }
                }
            }
        }
        if (this.box.equals(ALL)) {
            all.forEach((chunk, sections) -> noteAir(view, chunk, sections));
            view.openAir.find(view.sight.kind());
        }
        this.height = Math.min(TALLEST, top + 8);
        int length = this.height * this.box.columns();
        reserve(length);
        Arrays.fill(this.blocks, 0, length, (char) 0);
        Arrays.fill(this.marks, 0, length, (byte) 0);
        if (view.sight.kind() == WorldKind.LAND) {
            placeWhatLightReaches(all, view.openAir);
        } else {
            all.forEach((chunk, sections) -> sections.forEach(section -> place(section, chunk)));
        }
        return all;
    }

    /** Hands on in which sections of a chunk there is nothing but air. */
    private void noteAir(@NotNull PatchView view, @NotNull Box chunk, @NotNull List<ChunkSection> sections) {
        int taken = 0;
        for (ChunkSection section : sections) {
            int layer = section.y() * 16 - BOTTOM;
            if (layer >= 0 && layer < TALLEST && !isAir(section)) {
                taken |= 1 << layer / 16;
            }
        }
        view.openAir.put(chunk.x() / 16, chunk.z() / 16, taken);
    }

    /** One of several kinds is hardly ever another kind of air. */
    private boolean isAir(@NotNull ChunkSection section) {
        return section.kinds().length == 1 && this.looks.numberOf(section.kinds()[0]) == Looks.AIR;
    }

    /**
     * Biomes lie above each other too. What counts is the one of the highest ground, as what stands on it is mostly in the
     * same. Water has that of its own surface, also below a bridge.
     */
    private void readBiomes(@NotNull PatchView view, @NotNull Box chunk, @NotNull List<ChunkSection> sections) {
        List<ChunkSection> wet = sections.stream().filter(this::hasWater)
                .sorted(Comparator.comparingInt(ChunkSection::y).reversed()).toList();
        for (int z = chunk.z(); z < chunk.endZ(); z += BiomeMap.CELL) {
            for (int x = chunk.x(); x < chunk.endX(); x += BiomeMap.CELL) {
                int ground = 1;
                int highest = 0;
                for (int i = 0; i < BiomeMap.CELL * BiomeMap.CELL; i++) {
                    int column = (z - this.box.z() + i / BiomeMap.CELL) * this.box.wide() + x - this.box.x() + i % BiomeMap.CELL;
                    if (this.outsideFrom[column] > ground) {
                        ground = this.outsideFrom[column];
                        highest = column;
                    }
                }
                while (ground < this.height && this.looks.isWater(this.blocks[highest * this.height + ground])) {
                    ground++;
                }
                int worldX = view.patchX * Patch.SIZE - MARGIN + x + BiomeMap.CELL / 2;
                int worldZ = view.patchZ * Patch.SIZE - MARGIN + z + BiomeMap.CELL / 2;
                String ofGround = biomeAt(sections, x, ground - 1, z);
                String ofWater = biomeOfWater(wet, x, z, ofGround);
                BiomeColours colours = this.looks.biome(ofGround, worldX, worldZ);
                if (!ofWater.equals(ofGround)) {
                    colours = new BiomeColours(colours.grass(), colours.leaves(),
                            this.looks.biome(ofWater, worldX, worldZ).water());
                }
                view.biomes.put(x / BiomeMap.CELL, z / BiomeMap.CELL, colours);
            }
        }
    }

    private boolean hasWater(@NotNull ChunkSection section) {
        for (String kind : section.kinds()) {
            if (this.looks.isWater(this.looks.numberOf(kind))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The biome of the highest water in 4 x 4 columns, or that of the ground when there is none.
     *
     * @param wet the sections with water, from the top down
     */
    private @NotNull String biomeOfWater(@NotNull List<ChunkSection> wet, int x, int z, @NotNull String ofGround) {
        int same = 0;
        while (same < wet.size() && hasOnly(wet.get(same), x, z, ofGround)) {
            same++;
        }
        if (same == wet.size()) {
            // Nearly everywhere. Looking for the water itself takes much longer
            return ofGround;
        }
        for (ChunkSection section : wet) {
            int bottom = Math.max(0, section.y() * 16 - BOTTOM);
            int highest = -1;
            for (int i = 0; i < BiomeMap.CELL * BiomeMap.CELL; i++) {
                int column = (z - this.box.z() + i / BiomeMap.CELL) * this.box.wide() + x - this.box.x() + i % BiomeMap.CELL;
                int y = Math.min(this.height, section.y() * 16 - BOTTOM + 16) - 1;
                while (y >= bottom && y > highest && !isSeenWater(this.blocks[column * this.height + y])) {
                    y--;
                }
                highest = y >= bottom ? Math.max(highest, y) : highest;
            }
            if (highest >= 0) {
                return biomeAt(wet, x, highest, z);
            }
        }
        return ofGround;
    }

    private boolean isSeenWater(int state) {
        return Columns.isSomething(state) && this.looks.isWater(state);
    }

    private static boolean hasOnly(@NotNull ChunkSection section, int x, int z, @NotNull String biome) {
        for (int y = 0; y < Biomes.WIDE; y++) {
            if (!section.biomes().at((x & 15) / BiomeMap.CELL, y, (z & 15) / BiomeMap.CELL).equals(biome)) {
                return false;
            }
        }
        return true;
    }

    private static @NotNull String biomeAt(@NotNull List<ChunkSection> sections, int x, int y, int z) {
        for (ChunkSection section : sections) {
            if (section.y() * 16 - BOTTOM == y / 16 * 16) {
                return section.biomes().at((x & 15) / BiomeMap.CELL, (y & 15) / BiomeMap.CELL, (z & 15) / BiomeMap.CELL);
            }
        }
        return Looks.USUAL_BIOME;
    }

    /**
     * Leaves out what lies so deep that no light can reach it, which is about half of all there is. All of that will be
     * hidden anyway.
     */
    private void placeWhatLightReaches(@NotNull Map<Box, List<ChunkSection>> all, @NotNull OpenAir air) {
        int wide = ALL.wide() / 16;
        int[] ground = new int[wide * wide];
        int[] lit = new int[wide * wide];
        Arrays.fill(ground, this.height);
        Arrays.fill(lit, this.height);
        all.forEach((chunk, sections) -> {
            int place = chunk.z() / 16 * wide + chunk.x() / 16;
            int open = air.at(chunk.x() / 16, chunk.z() / 16);
            ground[place] = placeDownToGround(sections, chunk);
            lit[place] = open == 0 ? ground[place] : Math.min(ground[place], Integer.numberOfTrailingZeros(open) * 16);
        });
        all.forEach((chunk, sections) -> {
            int lowest = this.height;
            for (int z = chunk.z() / 16 - CHUNKS_OF_LIGHT; z <= chunk.z() / 16 + CHUNKS_OF_LIGHT; z++) {
                for (int x = chunk.x() / 16 - CHUNKS_OF_LIGHT; x <= chunk.x() / 16 + CHUNKS_OF_LIGHT; x++) {
                    if (x >= 0 && z >= 0 && x < wide && z < wide) {
                        lowest = Math.min(lowest, lit[z * wide + x]);
                    }
                }
            }
            int done = ground[chunk.z() / 16 * wide + chunk.x() / 16] / 16 * 16;
            for (ChunkSection section : sections) {
                int from = section.y() * 16 - BOTTOM;
                if (from < done && from + 16 > lowest - REACH) {
                    place(section, chunk);
                }
            }
        });
    }

    /**
     * Places the sections of a chunk from the top down, until the sky is shut out everywhere.
     *
     * @return the layer where it is shut out from the last column. The section it is in has been placed, and all above that
     */
    private int placeDownToGround(@NotNull List<ChunkSection> sections, @NotNull Box chunk) {
        Arrays.fill(this.shut, 0);
        for (int from = (this.height - 1) / 16 * 16; from >= 0; from -= 16) {
            for (ChunkSection section : sections) {
                if (section.y() * 16 - BOTTOM == from && place(section, chunk)) {
                    int ground = shutOut();
                    if (ground >= 0) {
                        return from + ground;
                    }
                }
            }
        }
        return 0;
    }

    /** Notes which columns the section that was just unpacked shuts out the sky from. Returns the layer that does so for the last. */
    private int shutOut() {
        for (int y = 15; y >= 0; y--) {
            int all = SOLID << 16;
            for (int column = 0; column < 256; column++) {
                this.shut[column] |= this.kinds[y << 8 | column];
                all &= this.shut[column];
            }
            if (all != 0) {
                return y;
            }
        }
        return -1;
    }

    /** Returns false when there is nothing in it. */
    private boolean place(@NotNull ChunkSection section, @NotNull Box chunk) {
        int from = section.y() * 16 - BOTTOM;
        if (from < 0 || from + 16 > this.height) {
            return false;
        }
        // The number of each kind, and its marks above that
        int[] numbers = new int[section.kinds().length];
        for (int i = 0; i < numbers.length; i++) {
            int number = this.looks.numberOf(section.kinds()[i]);
            numbers[i] = number | (this.looks.isSolid(number) ? SOLID | SHUT : this.looks.isGlass(number) ? SHUT : 0) << 16;
        }
        if (numbers.length == 1 && numbers[0] == Looks.AIR) {
            return false;
        }
        section.unpack(this.kinds, numbers);
        int[] kinds = this.kinds;
        char[] blocks = this.blocks;
        byte[] marks = this.marks;
        Box part = chunk.in(this.box);
        for (int z = part.z(); z < part.endZ(); z++) {
            for (int x = part.x(); x < part.endX(); x++) {
                int column = (z & 15) << 4 | x & 15;
                int at = ((z - this.box.z()) * this.box.wide() + x - this.box.x()) * this.height + from;
                for (int y = 0; y < 16; y++) {
                    int kind = kinds[y << 8 | column];
                    blocks[at + y] = (char) kind;
                    marks[at + y] = (byte) (kind >> 16);
                }
            }
        }
        return true;
    }

    /** Takes away what hangs from the roof, down to the hall below it. Where there is no hall, the rock is cut flat. */
    private void liftRoof(int roof) {
        if (this.height <= roof) {
            return;
        }
        for (int bottom = 0; bottom < this.box.columns() * this.height; bottom += this.height) {
            int hall = roof;
            for (int y = roof, air = 0; y >= 0 && air < HALL; y--) {
                air = this.blocks[bottom + y] == Looks.AIR ? air + 1 : 0;
                hall = air == HALL ? y : hall;
            }
            Arrays.fill(this.blocks, bottom + hall, bottom + this.height, (char) Looks.AIR);
            Arrays.fill(this.marks, bottom + hall, bottom + this.height, (byte) 0);
        }
    }

    private void leaveOutTheUnseen(@NotNull Sight sight, @NotNull OpenAir air) {
        int columns = this.box.columns();
        for (int column = 0; column < columns; column++) {
            int bottom = column * this.height;
            int y = this.height;
            // Mostly air, and then the deep of the sea: eight at once
            while (y >= Long.BYTES && (eight(bottom + y - Long.BYTES) & SHUT_IN_EIGHT) == 0) {
                y -= Long.BYTES;
            }
            while (y > 0 && (this.marks[bottom + y - 1] & SHUT) == 0) {
                y--;
            }
            this.outsideFrom[column] = y;
            Arrays.fill(this.marks, bottom + y, bottom + this.height, (byte) (LIT | OUTSIDE));
            while (y > 0 && (this.marks[bottom + y - 1] & SOLID) == 0) {
                y--;
                this.marks[bottom + y] |= LIT;
            }
            this.litFrom[column] = y;
            int below = 0;
            while (sight.kind() == WorldKind.FLOATING && below < y && (this.marks[bottom + below] & SHUT) == 0) {
                this.marks[bottom + below++] |= LIT | OUTSIDE;
            }
            this.skyBelow[column] = below;
        }
        this.spread.begin(this.marks, this.box, this.height, 0, air, 16, LIT | OUTSIDE, SOLID | SHUT);
        this.spread.run(this.marks, this.box, this.height, this.litFrom, this.skyBelow, LIT, SOLID, sight.caves());
        this.spread.run(this.marks, this.box, this.height, this.outsideFrom, this.skyBelow, OUTSIDE, SHUT, sight.caves());
        for (int column = 0; column < columns; column++) {
            this.lowestLit[column] = lowestLit(column * this.height);
        }
        int wide = this.box.wide();
        for (int column = 0; column < columns; column++) {
            int x = column % wide;
            int west = x > 0 ? -1 : 0;
            int east = x < wide - 1 ? 1 : 0;
            int north = column >= wide ? -wide : 0;
            int south = column < columns - wide ? wide : 0;
            int from = column * this.height;
            // Most of the ground lies below everything that is lit
            int dark = Math.max(0, Math.min(this.lowestLit[column] - 1, Math.min(
                    Math.min(this.lowestLit[column + west], this.lowestLit[column + east]),
                    Math.min(this.lowestLit[column + north], this.lowestLit[column + south]))));
            Arrays.fill(this.blocks, from, from + dark, (char) Looks.HIDDEN);
            closeColumn(column, dark, west * this.height, east * this.height, north * this.height, south * this.height);
        }
    }

    /**
     * Takes columns away. Comes after the light, which then falls as it does in the world: otherwise it would shine into
     * every cave along the edge.
     */
    private void cut(@NotNull BitSet leftOut) {
        for (int column = 0; column < this.box.columns(); column++) {
            int x = this.box.x() + column % this.box.wide();
            int z = this.box.z() + column / this.box.wide();
            if (leftOut.get(z * WIDE + x)) {
                Arrays.fill(this.blocks, column * this.height, (column + 1) * this.height, (char) Looks.AIR);
            }
        }
    }

    /** The marks of eight places, one above the other. */
    private long eight(int from) {
        return (long) EIGHT.get(this.marks, from);
    }

    /** The lowest lit layer of a column. Its top is always lit. */
    private int lowestLit(int from) {
        int y = 0;
        while (y + Long.BYTES <= this.height && (eight(from + y) & LIT_IN_EIGHT) == 0) {
            y += Long.BYTES;
        }
        while (y < this.height && (this.marks[from + y] & LIT) == 0) {
            y++;
        }
        return y;
    }

    /**
     * Hides what no light reaches.
     *
     * @param dark so many layers at the bottom are done already
     * @param west leads to the column there, as the next three do; 0 where there is none
     */
    private void closeColumn(int column, int dark, int west, int east, int north, int south) {
        int bottom = column * this.height;
        for (int i = bottom + dark; i < bottom + this.outsideFrom[column]; i++) {
            int mark = this.marks[i];
            if ((mark & LIT) != 0) {
                if (this.blocks[i] == Looks.AIR && (mark & OUTSIDE) == 0) {
                    this.blocks[i] = (char) Looks.ROOM;
                }
                continue;
            }
            int around = this.marks[i + west] | this.marks[i + east] | this.marks[i + north] | this.marks[i + south];
            if (i > bottom + dark) {
                around |= this.marks[i - 1];
            }
            if (i + 1 < bottom + this.height) {
                around |= this.marks[i + 1];
            }
            if ((around & LIT) == 0) {
                this.blocks[i] = (char) Looks.HIDDEN;
            } else if ((mark & SOLID) == 0) {
                this.blocks[i] = (char) this.wall;
            }
        }
    }
}
