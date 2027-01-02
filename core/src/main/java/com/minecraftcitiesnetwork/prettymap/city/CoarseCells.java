package com.minecraftcitiesnetwork.prettymap.city;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/** The same place as seen from afar: in cells of 2 and of 4 blocks, each in its mean colour, and in ground of 8. */
final class CoarseCells {

    // Water as shaders.js draws it: so much of the colour of the biome it has with nothing below it, and in the deep
    private static final float SHALLOW = .694f;
    private static final float DEEP = .65f;
    /** What water and ice show of the sky, as the page draws them from near by. */
    private static final float[] SKY = {169, 205, 234};
    /** The light of a top that sees all of the sky, as in shaders.js. */
    private static final float[] DAY = {1.04f, 1.02f, .98f};
    /** Beyond this many cells from open air, rooms cannot be seen from afar. */
    private static final int INTO_ROOMS = 10;
    /** How many blocks away a block can make a difference here: into rooms, one cell more, and up to a multiple of 8. */
    static final int REACH = 24;

    /** A tile of 4 x 4 blocks has four columns of cells of 2, and each cell these sums. */
    private static final int QUARTERS = 4;
    private static final int SUMS = 12;
    /** Red, green, blue and how much counted, first of everything but water, then of the top of water. */
    private static final int LAND = 0;
    private static final int WATER = 4;
    private static final int COUNTED = 3;
    /** Taken places, and those of them that are hidden. */
    private static final int TAKEN = 8;
    private static final int UNSEEN = 9;
    /** How much more of the cell is the top of water than something else. */
    private static final int WET = 10;
    /** How much of its sides and of what is below can be seen. */
    private static final int BESIDE = 11;
    /** A cell shows when more than this many of its eight places are taken. A roof of one layer of slabs has 2.4. */
    private static final float ENOUGH = 2.3f;
    /** With at least this much open air below it, something floats. */
    private static final int FLOATS = 12;
    /** From afar slopes show their sides too: so many blocks below the top of a column, each counting this much, and darker. */
    private static final int SIDES = 4;
    private static final float SIDE = .35f;
    private static final float SHADE = .75f;

    /** A cell is water when the tops of water in it, each counting so many times, outweigh everything else. */
    private static final float ON_TOP = 10;
    /** What lies below the top of water hardly counts there. */
    private static final float UNDER_WATER = .01f;
    /** Few look at anything from below, so that side of a block counts less than the others. */
    private static final float BELOW = .1f;
    /** What nobody can see counts only when there is nothing else, so that every cell has a colour. */
    private static final float LEAST = .001f;

    /** Only these tiles are ever written down, with one cell around the patch. The others only say where something stands. */
    private static final int FIRST_SEEN = PatchBuilder.MARGIN / 4 - 1;
    private static final int LAST_SEEN = (PatchBuilder.MARGIN + Patch.SIZE) / 4;

    /** Outside of these, nothing can make a difference to those. */
    private static final int FIRST_NEEDED = FIRST_SEEN - Math.ceilDiv(INTO_ROOMS + 1, 2);
    private static final int LAST_NEEDED = LAST_SEEN + Math.ceilDiv(INTO_ROOMS + 1, 2);

    private static final int OPEN = 1;
    private static final int FULL = 2;
    private static final int EDGE = 4;
    /** Eight marks can be looked at as one number. This times a mark is eight of it. */
    private static final long EIGHT = 0x0101010101010101L;
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.nativeOrder());

    /** Added to the colour of a cell that is water. {@code web/mesh-cells.js} has to know, and colours have only 15 bits. */
    private static final int IS_WATER = 1 << 15;
    /** Instead of a colour that nobody sees. {@code web/mesh-cells.js} knows this too. */
    private static final char NO_COLOUR = 1;

    private final Looks looks;
    private final Spread spread;

    /** The lowest cell of 2 of each column that sees the sky. */
    private final int[] openFrom = new int[PatchBuilder.ALL.columns() / 4];
    /** Where the lowest cell of 2 of each column lies in a world that floats, and otherwise 0. */
    private final int[] openBelow = new int[PatchBuilder.ALL.columns() / 4];
    private Box box = PatchBuilder.ALL;
    /** How many blocks wide the box is. */
    private int wide;
    private char[] cells2 = new char[0];
    private char[] cells4 = new char[0];
    private byte[] marks = new byte[0];
    private float[] sums = new float[0];
    /** Where the four columns of a tile start. */
    private final int[] quarters = new int[QUARTERS];
    /** Where something other than hidden blocks begins in each column of a tile, and where only air is left. */
    private final int[] lows = new int[16];
    private final int[] highs = new int[16];

    /** The sums of a cell of 4. */
    private final float[] all = new float[SUMS];

    // One column of blocks, from the bottom up
    private float[] red = new float[0];
    private float[] green = new float[0];
    private float[] blue = new float[0];
    private float[] fill = new float[0];
    /** How much each block counts when it is found out whether its cell is water. */
    private float[] weight = new float[0];
    /** What the biome paints this column with. */
    private BiomeColours paints = Looks.WHITE;
    /** The colour of each kind of block that they paint, below the turn in which it was worked out. */
    private long[] painted = new long[1024];
    /** The same for the colour of its sides, of all blocks. */
    private long[] sides = new long[1024];
    /** How much each kind of block shows of what is behind it, plus 1; 0 when nobody asked yet. */
    private final float[] open = new float[1 << 16];
    private long turn;
    /** Where the highest deep water of the last column begins and ends: all the same block, colour and weight. Most of what lies in a sea is that. */
    private int deepFrom;
    private int deepTo;
    /** The colour of the last top, with what can be seen of its sides. */
    private float topRed;
    private float topGreen;
    private float topBlue;
    /** The lowest place of what floated last. */
    private int under;
    /** The highest place of the last column with something in it that shades others, or -1. */
    private int shading;

    CoarseCells(@NotNull Looks looks, @NotNull Spread spread) {
        this.looks = looks;
        this.spread = spread;
    }

    /** The cells of the last place, of 2 and of 4 blocks. */
    record Result(@NotNull Columns.Cells cells2, @NotNull Columns.Cells cells4) {
    }

    /**
     * @param from   what can be seen in a box that lies on multiples of 8. All of it starts at layer 0
     * @param bottom the lowest layer of the patch with something to see, on a multiple of 4
     * @param high   from this layer on there is nothing to see in the box
     * @param skin   gets the colour of the top of each column, and what shades it
     * @param biomes say how grass, leaves and water look in each column
     * @param air    lies in the open, however wide what floats above it is
     */
    @NotNull Result build(@NotNull Columns.Cells from, int bottom, int high, @NotNull WorldKind kind,
                          @NotNull GroundSums ground, @NotNull Skin skin, @NotNull BiomeMap biomes, @NotNull OpenAir air) {
        this.box = from.box();
        this.turn++;
        this.wide = this.box.wide();
        // On multiples of 4 and with room above
        int layers = ((Math.max(high, bottom + 1) - 1) / 4 + 2) * 4 - bottom;
        int high2 = layers / 2;
        int high4 = layers / 4;
        reserve(layers, high2 * this.box.columns() / 4, high4 * this.box.columns() / 16);
        for (int z = 0; z < this.box.deep() / 4; z++) {
            for (int x = 0; x < this.wide / 4; x++) {
                tile(from.cells(), from.height(), x, z, bottom, layers, ground, skin, biomes);
            }
        }
        leaveOutRooms(bottom / 2, high2, high4, kind, air);
        return new Result(new Columns.Cells(this.cells2, this.box.dividedBy(2), high2, bottom / 2),
                new Columns.Cells(this.cells4, this.box.dividedBy(4), high4, bottom / 4));
    }

    /** Fills in the cells above 4 x 4 blocks of ground. */
    private void tile(char @NotNull [] blocks, int height, int tileX, int tileZ, int bottom, int layers,
                      @NotNull GroundSums ground, @NotNull Skin skin, @NotNull BiomeMap biomes) {
        int seenX = tileX + this.box.x() / 4;
        int seenZ = tileZ + this.box.z() / 4;
        if (seenX < FIRST_NEEDED || seenX > LAST_NEEDED || seenZ < FIRST_NEEDED || seenZ > LAST_NEEDED) {
            mix(tileX, tileZ, layers, layers, layers);
            return;
        }
        int reach = Math.min(layers, height - bottom);
        int low = reach;
        int high = 0;
        for (int i = 0; i < 16; i++) {
            int from = ((tileZ * 4 + (i >> 2)) * this.wide + tileX * 4 + (i & 3)) * height + bottom;
            this.lows[i] = RunCutter.hidden(blocks, from, from + reach);
            this.highs[i] = this.lows[i] + RunCutter.withoutAir(blocks, from + this.lows[i], from + reach);
            low = Math.min(low, this.lows[i]);
            high = Math.max(high, this.highs[i]);
        }
        // Below there is nothing but hidden blocks, and above nothing but air
        low = low / 4 * 4;
        high = Math.min(layers, (high + 3) / 4 * 4);
        Arrays.fill(this.sums, low / 2 * QUARTERS * SUMS, high / 2 * QUARTERS * SUMS, 0);
        boolean isSeen = seenX >= FIRST_SEEN && seenX <= LAST_SEEN && seenZ >= FIRST_SEEN && seenZ <= LAST_SEEN;
        BiomeColours same = isSeen ? biomes.ofPlace(seenX, seenZ) : null;
        for (int i = 0; i < 16; i++) {
            int x = tileX * 4 + (i & 3);
            int z = tileZ * 4 + (i >> 2);
            int column = (z * this.wide + x) * height + bottom;
            int start = this.lows[i];
            int end = this.highs[i];
            int quarter = (i >> 3) * 2 + (i >> 1 & 1);
            for (int y = low; y < start; y++) {
                int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
                this.sums[at + TAKEN]++;
                this.sums[at + UNSEEN]++;
            }
            if (!isSeen) {
                addPlaces(blocks, column, quarter, start, end);
                continue;
            }
            paintWith(same != null ? same : biomes.ofColumn(x + this.box.x(), z + this.box.z()));
            int top = column(blocks, column, start, end, layers);
            skin.put(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                    top < 0 ? 0 : 1 + fifteen(this.red[top], this.green[top], this.blue[top]),
                    top < 0 ? 0 : litLayer(blocks[column + top], bottom + top),
                    this.shading < 0 ? 0 : shadingLayer(blocks[column + this.shading], bottom + this.shading));
            if (top >= 0) {
                showSides(blocks, column, top, start);
                int land = below(blocks, column, start, top);
                if (land >= 0) {
                    ground.addFloating(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                            bottom + top + 1, bottom + this.under, this.topRed, this.topGreen, this.topBlue);
                    top = land;
                    showSides(blocks, column, top, start);
                }
                ground.add(x + this.box.x() - PatchBuilder.MARGIN, z + this.box.z() - PatchBuilder.MARGIN,
                        bottom + top + 1, this.topRed, this.topGreen, this.topBlue);
            }
            addUp(blocks, column, quarter, start, end, x > 0 ? -height : 0, x < this.wide - 1 ? height : 0,
                    z > 0 ? -this.wide * height : 0, z < this.box.deep() - 1 ? this.wide * height : 0);
        }
        mix(tileX, tileZ, low, high, layers);
    }

    /** In which layer light falls on a top, as {@link Skin#put} wants it. Water has no shade. */
    private int litLayer(int block, int layer) {
        if (this.looks.isWater(block)) {
            return 0;
        }
        return this.looks.fill(block) == 1 ? layer + 1 | Skin.SHARP : layer;
    }

    private int shadingLayer(int block, int layer) {
        return layer + 1 | (this.looks.isSolid(block) ? Skin.SHARP : 0);
    }

    /** Mixes what can be seen below the top of a column into the colour of the top. */
    private void showSides(char @NotNull [] blocks, int from, int top, int low) {
        float weight = 1;
        float r = this.red[top];
        float g = this.green[top];
        float b = this.blue[top];
        int highest = visible(blocks[from + top]);
        if (this.looks.isWater(highest)) {
            // Just as the pictures have it, for the open sea around the map takes its colour from here
            this.topRed = five(r) * 255 / 31f;
            this.topGreen = five(g) * 255 / 31f;
            this.topBlue = five(b) * 255 / 31f;
            return;
        }
        // Ice has the colour of what lies below it already, as has water
        int end = this.looks.dense(highest) < 1 ? top : Math.max(low, top - SIDES);
        for (int y = top - 1; y >= end && this.fill[y] > 0 && !this.looks.isWater(visible(blocks[from + y])); y--) {
            weight += SIDE;
            r += SIDE * SHADE * this.red[y];
            g += SIDE * SHADE * this.green[y];
            b += SIDE * SHADE * this.blue[y];
        }
        this.topRed = r / weight;
        this.topGreen = g / weight;
        this.topBlue = b / weight;
    }

    /** Returns the highest place below what floats at the top of a column, or -1 when nothing does. Notes where that ends. */
    private int below(char @NotNull [] blocks, int from, int start, int top) {
        int land = -1;
        int air = 0;
        this.under = top;
        for (int y = top - 1; y >= start; y--) {
            if (y == this.deepTo - 1 && air < FLOATS) {
                y = this.deepFrom;
            }
            if (land >= 0 && blocks[from + y] == Looks.HIDDEN) {
                // The inside of the land. What floats has one too
                break;
            }
            // Far in under something wide the air counts as a room
            if (blocks[from + y] == Looks.AIR || blocks[from + y] == Looks.ROOM) {
                air++;
            } else {
                if (air >= FLOATS && this.fill[y] > 0) {
                    // Something else may float below it, but only the first counts, and what the land is
                    land = y;
                    air = 0;
                } else if (land < 0 && air < FLOATS) {
                    this.under = y;
                    air = 0;
                } else if (this.fill[y] > 0) {
                    air = 0;
                }
            }
        }
        return land;
    }

    /**
     * Adds the column to the sums of the quarter of the tile it stands in. The colour of a cell is that of its walls: each
     * side of a block counts as much as can be seen of it, or furniture and floors behind a wall would be in its colour.
     *
     * @param west and the others say how far away the columns beside it are; 0 where there is none
     */
    private void addUp(char @NotNull [] blocks, int from, int quarter, int start, int end, int west, int east, int north,
                       int south) {
        int last = -1;
        boolean wet = false;
        int side = 0;
        for (int y = start; y < end; y++) {
            if (y == this.deepFrom && y < this.deepTo) {
                addDeep(quarter);
                y = this.deepTo;
            }
            int i = from + y;
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            float share = this.fill[y];
            int block = blocks[i];
            if (block == Looks.HIDDEN) {
                this.sums[at + TAKEN]++;
                this.sums[at + UNSEEN]++;
                continue;
            }
            if (share == 0) {
                continue;
            }
            if (block != last) {
                last = block;
                wet = this.looks.isWater(block);
                side = sideOf(block);
            }
            this.sums[at + TAKEN] += share;
            boolean isTop = wet && this.weight[y] > UNDER_WATER;
            this.sums[at + WET] += isTop ? this.weight[y] : -this.weight[y];
            if (wet) {
                int sum = at + (isTop ? WATER : LAND);
                float counted = isTop ? share : LEAST * UNDER_WATER;
                this.sums[sum] += counted * this.red[y];
                this.sums[sum + 1] += counted * this.green[y];
                this.sums[sum + 2] += counted * this.blue[y];
                this.sums[sum + COUNTED] += counted;
                continue;
            }
            float beside = share * (open(blocks[i + west]) + open(blocks[i + east]) + open(blocks[i + north])
                    + open(blocks[i + south]) + (y > 0 ? BELOW * open(blocks[i - 1]) : 0));
            float above = share * (y + 1 < end ? open(blocks[i + 1]) : 1);
            float own = beside + LEAST * share;
            this.sums[at + BESIDE] += beside;
            this.sums[at + LAND] += above * this.red[y] + own * (side >> 16 & 255);
            this.sums[at + LAND + 1] += above * this.green[y] + own * (side >> 8 & 255);
            this.sums[at + LAND + 2] += above * this.blue[y] + own * (side & 255);
            this.sums[at + LAND + COUNTED] += above + own;
        }
    }

    /** Adds the deep water of the last column. A sum must get the same numbers in the same order as one block after the other, or it is another one in the end. */
    private void addDeep(int quarter) {
        int from = this.deepFrom;
        float share = this.fill[from];
        float counted = LEAST * UNDER_WATER;
        float r = counted * this.red[from];
        float g = counted * this.green[from];
        float b = counted * this.blue[from];
        for (int y = from; y < this.deepTo; y += 2 - (y & 1)) {
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            // Two blocks lie in each cell but the first and the last
            boolean isWhole = (y & 1) == 0 && y + 1 < this.deepTo;
            add(at + TAKEN, share, isWhole);
            add(at + WET, -UNDER_WATER, isWhole);
            add(at + LAND, r, isWhole);
            add(at + LAND + 1, g, isWhole);
            add(at + LAND + 2, b, isWhole);
            add(at + LAND + COUNTED, counted, isWhole);
        }
    }

    private void add(int sum, float number, boolean isTwice) {
        float once = this.sums[sum] + number;
        this.sums[sum] = isTwice ? once + number : once;
    }

    /** How much a block shows of what is behind it. Rooms are seen only through windows, and the page closes those from afar. */
    private float open(int block) {
        float known = this.open[block];
        if (known == 0) {
            known = 1 + (block == Looks.AIR ? 1 : block >= Looks.ROOM ? 0 : 1 - this.looks.fill(block));
            this.open[block] = known;
        }
        return known - 1;
    }

    /** The same for land that nobody sees the colour of. */
    private void addPlaces(char @NotNull [] blocks, int from, int quarter, int start, int end) {
        int last = Looks.AIR;
        float share = 0;
        for (int y = start; y < end; y++) {
            int block = blocks[from + y];
            if (block != last) {
                last = block;
                share = visible(block) == 0 ? 0 : this.looks.fill(block);
            }
            int at = ((y >> 1) * QUARTERS + quarter) * SUMS;
            if (block == Looks.HIDDEN) {
                this.sums[at + TAKEN]++;
                this.sums[at + UNSEEN]++;
            } else if (share > 0) {
                this.sums[at + COUNTED] += share;
                this.sums[at + TAKEN] += share;
            }
        }
    }

    /** Turns the sums into the four columns of cells of 2, and the one column of cells of 4. */
    private void mix(int tileX, int tileZ, int low, int high, int layers) {
        int high2 = layers / 2;
        int[] columns = this.quarters;
        for (int quarter = 0; quarter < QUARTERS; quarter++) {
            columns[quarter] = ((tileZ * 2 + (quarter >> 1)) * (this.wide / 2) + tileX * 2 + (quarter & 1)) * high2;
            Arrays.fill(this.cells2, columns[quarter], columns[quarter] + low / 2, (char) Looks.HIDDEN);
            Arrays.fill(this.cells2, columns[quarter] + high / 2, columns[quarter] + high2, (char) Looks.AIR);
        }
        int column4 = (tileZ * (this.wide / 4) + tileX) * (layers / 4);
        Arrays.fill(this.cells4, column4, column4 + low / 4, (char) Looks.HIDDEN);
        Arrays.fill(this.cells4, column4 + high / 4, column4 + layers / 4, (char) Looks.AIR);
        // From the top down, as the highest cell of each column is told apart
        int covered = 0;
        boolean isCovered = false;
        for (int y4 = high / 4 - 1; y4 >= low / 4; y4--) {
            Arrays.fill(this.all, 0);
            int taken = 0;
            int unseen = 0;
            for (int part = 7; part >= 0; part--) {
                int quarter = part & 3;
                int y2 = y4 * 2 + (part >> 2);
                int at = (y2 * QUARTERS + quarter) * SUMS;
                boolean isHidden = this.sums[at + UNSEEN] == 8;
                boolean isOn = this.sums[at + TAKEN] > ENOUGH;
                this.cells2[columns[quarter] + y2] = cell(isHidden, isOn, (covered >> quarter & 1) == 0, this.sums, at);
                if (isHidden) {
                    unseen++;
                }
                if (isOn) {
                    taken++;
                    covered |= 1 << quarter;
                    for (int i = 0; i < SUMS; i++) {
                        this.all[i] += this.sums[at + i];
                    }
                }
            }
            this.cells4[column4 + y4] = cell(unseen == 8, taken > ENOUGH, !isCovered, this.all, 0);
            isCovered |= taken > ENOUGH;
        }
    }

    /** @param isTop says that it is the highest of its column, and so wears the skin on top */
    private static char cell(boolean isHidden, boolean isOn, boolean isTop, float @NotNull [] sums, int at) {
        if (isHidden || isOn && sums[at + LAND + COUNTED] + sums[at + WATER + COUNTED] == 0) {
            return (char) Looks.HIDDEN;
        }
        if (!isOn) {
            return 0;
        }
        boolean isWater = sums[at + WET] > 0;
        if (isTop && !isWater && sums[at + BESIDE] == 0) {
            return NO_COLOUR;
        }
        int from = at + (isWater || sums[at + LAND + COUNTED] == 0 ? WATER : LAND);
        float counted = sums[from + COUNTED];
        // The highest numbers mean something else, but no water is so white
        return (char) Math.min(Looks.ROOM - 1, 1 + (isWater ? IS_WATER : 0)
                + fifteen(sums[from] / counted, sums[from + 1] / counted, sums[from + 2] / counted));
    }

    private static int fifteen(float r, float g, float b) {
        return five(r) << 10 | five(g) << 5 | five(b);
    }

    private static int five(float colour) {
        return (int) Math.min(31, Math.max(0, colour / 255 * 31 + .5f));
    }

    /**
     * Fills in the colours of one column, and returns the highest place with something to see, or -1.
     *
     * @param from    where the column starts
     * @param start   below this layer everything is hidden
     * @param end     from this layer on there is only air
     */
    private int column(char @NotNull [] blocks, int from, int start, int end, int layers) {
        int top = -1;
        this.shading = -1;
        this.deepFrom = 0;
        this.deepTo = 0;
        int floor = -1;
        int state = start < end ? visible(blocks[from + start]) : 0;
        int lowest = start == 0 ? state : 0;
        int ground = state;
        // Each block is looked up once, as what lies above the one before
        float share = state == 0 ? 0 : this.looks.fill(state);
        boolean wet = state != 0 && this.looks.isWater(state);
        int colour = state == 0 ? 0 : colourOf(state);
        float dense = this.looks.dense(state);
        for (int y = start; y < end; y++) {
            int above = y + 1 < end ? visible(blocks[from + y + 1]) : 0;
            boolean isSame = above == state;
            if (wet && isSame && share > 0) {
                // All water but the highest, which is most of what a sea has. It is seen only through the clear water of finer
                // pieces beside it, where the ground would be
                int last = y + 1;
                while (last + 1 < end && blocks[from + last + 1] == state) {
                    last++;
                }
                int under = colourOf(floor < 0 ? lowest : ground);
                Arrays.fill(this.red, y, last, under >> 16 & 255);
                Arrays.fill(this.green, y, last, under >> 8 & 255);
                Arrays.fill(this.blue, y, last, under & 255);
                Arrays.fill(this.fill, y, last, share);
                Arrays.fill(this.weight, y, last, UNDER_WATER);
                this.deepFrom = y;
                this.deepTo = last;
                y = last - 1;
                top = y;
                continue;
            }
            float shareAbove = isSame ? share : above == 0 ? 0 : this.looks.fill(above);
            boolean wetAbove = isSame ? wet : above != 0 && this.looks.isWater(above);
            int colourAbove = isSame ? colour : above == 0 ? 0 : colourOf(above);
            float denseAbove = isSame ? dense : this.looks.dense(above);
            if (state == 0) {
                this.fill[y] = 0;
                state = above;
                share = shareAbove;
                wet = wetAbove;
                colour = colourAbove;
                dense = denseAbove;
                continue;
            }
            float r = colour >> 16 & 255;
            float g = colour >> 8 & 255;
            float b = colour & 255;
            if (dense < 1 && y > start && this.fill[y - 1] > 0) {
                if (visible(blocks[from + y - 1]) == state) {
                    // The page draws no faces between two of them
                    r = this.red[y - 1];
                    g = this.green[y - 1];
                    b = this.blue[y - 1];
                } else {
                    r = Math.min(255, dense * (r + (1 - dense) * SKY[0]) + (1 - dense) * this.red[y - 1]);
                    g = Math.min(255, dense * (g + (1 - dense) * SKY[1]) + (1 - dense) * this.green[y - 1]);
                    b = Math.min(255, dense * (b + (1 - dense) * SKY[2]) + (1 - dense) * this.blue[y - 1]);
                }
            }
            if (!wet && share > 0) {
                floor = y;
                ground = state;
            } else if (wet && wetAbove) {
                // Seen only through the clear water of finer pieces beside it, where the ground would be
                int under = colourOf(floor < 0 ? lowest : ground);
                r = under >> 16 & 255;
                g = under >> 8 & 255;
                b = under & 255;
            } else if (wet && y + 1 < layers) {
                // Water takes the colour of its depth, as the page draws it from near by
                float depth = Math.min(7, (y - floor) / 3) / 7f;
                float cover = .706f + .264f * (float) Math.sqrt(depth);
                float clear = 1 - cover;
                float dark = Math.min(1, depth * 1.15f);
                int under = colourOf(floor < 0 ? lowest : ground);
                r = cover * water(this.paints.water() >> 16, dark, clear, 0) + clear * (under >> 16 & 255);
                g = cover * water(this.paints.water() >> 8 & 255, dark, clear, 1) + clear * (under >> 8 & 255);
                b = cover * water(this.paints.water() & 255, dark, clear, 2) + clear * (under & 255);
            }
            if (share > 0 && above != 0 && shareAbove == 0 && colourAbove != 0) {
                // A plant colours what it stands on, and a lily the water
                float cover = this.looks.cover(above);
                r = (1 - cover) * r + cover * (colourAbove >> 16 & 255);
                g = (1 - cover) * g + cover * (colourAbove >> 8 & 255);
                b = (1 - cover) * b + cover * (colourAbove & 255);
            }
            this.red[y] = r;
            this.green[y] = g;
            this.blue[y] = b;
            this.fill[y] = share;
            this.weight[y] = shareAbove == 0 ? ON_TOP * share : wet && wetAbove ? UNDER_WATER : share;
            if (share > 0) {
                top = y;
                if (share == 1 && !wet) {
                    this.shading = y;
                }
            }
            state = above;
            share = shareAbove;
            wet = wetAbove;
            colour = colourAbove;
            dense = denseAbove;
        }
        return top;
    }

    /** The colour of the sides of a block in this column. */
    private int sideOf(int state) {
        if (state >= this.sides.length) {
            this.sides = Arrays.copyOf(this.sides, state * 2);
        }
        long known = this.sides[state];
        if (known >> 24 == this.turn) {
            return (int) known & 0xffffff;
        }
        int own = this.looks.side(state);
        int side = own >>> 24 == 0 ? own : mixed(own, this.looks.paintedSide(state));
        this.sides[state] = this.turn << 24 | side;
        return side;
    }

    private int mixed(int own, int painted) {
        int with = this.paints.of(own >>> 24);
        int mixed = 0;
        for (int shift = 0; shift < 24; shift += 8) {
            mixed |= Math.min(255, (own >> shift & 255) + (painted >> shift & 255) * (with >> shift & 255) / 255) << shift;
        }
        return mixed;
    }

    /**
     * What the page shows of water itself. From near by the light of the day does not fall on its depth and on the sky in it,
     * but on everything that is far away, so here they are darker by as much.
     */
    private static float water(int own, float dark, float clear, int part) {
        return (1 - dark) * SHALLOW * own + (dark * DEEP * own + clear * SKY[part]) / DAY[part];
    }

    private void paintWith(@NotNull BiomeColours next) {
        if (!next.equals(this.paints)) {
            this.paints = next;
            this.turn++;
        }
    }

    /** The colour of a block in this column. */
    private int colourOf(int state) {
        int own = this.looks.colour(state);
        return own >>> 24 == 0 ? own : paint(state, own);
    }

    private int paint(int state, int own) {
        if (state >= this.painted.length) {
            this.painted = Arrays.copyOf(this.painted, state * 2);
        }
        long known = this.painted[state];
        if (known >> 24 == this.turn) {
            return (int) known & 0xffffff;
        }
        int mixed = mixed(own, this.looks.painted(state));
        this.painted[state] = this.turn << 24 | mixed;
        return mixed;
    }

    private static int visible(int block) {
        return block >= Looks.ROOM ? 0 : block;
    }

    /** Rooms behind walls and windows cannot be seen from afar: closes them, and leaves out what is in them. */
    private void leaveOutRooms(int bottom2, int high2, int high4, @NotNull WorldKind kind, @NotNull OpenAir air) {
        int columns = this.box.columns() / 4;
        int wide2 = this.wide / 2;
        for (int column = 0; column < columns; column++) {
            int bottom = column * high2;
            int y = RunCutter.withoutAir(this.cells2, bottom, bottom + high2);
            Arrays.fill(this.marks, bottom + y, bottom + high2, (byte) OPEN);
            this.openFrom[column] = y;
            while (y > 0) {
                y--;
                this.marks[bottom + y] = (byte) (this.cells2[bottom + y] != 0 ? FULL : 0);
            }
            while (kind == WorldKind.FLOATING && y < this.openFrom[column] && this.cells2[bottom + y] == 0) {
                this.marks[bottom + y++] = OPEN;
            }
            this.openBelow[column] = y;
        }
        this.spread.begin(this.marks, this.box.dividedBy(2), high2, bottom2, air, 8, OPEN, FULL);
        this.spread.run(this.marks, this.box.dividedBy(2), high2, this.openFrom, this.openBelow, OPEN, FULL, INTO_ROOMS);
        markEdges(high2);
        for (int i = 0; i < columns * high2; i++) {
            if (i + Long.BYTES <= columns * high2 && (marks(i) & EIGHT * (OPEN | EDGE)) == 0) {
                Arrays.fill(this.cells2, i, i + Long.BYTES, (char) Looks.HIDDEN);
                i += Long.BYTES - 1;
                continue;
            }
            this.cells2[i] = shut(this.cells2[i], this.marks[i]);
        }
        for (int column = 0; column < columns / 4; column++) {
            int first = (column / (wide2 / 2) * 2 * wide2 + column % (wide2 / 2) * 2) * high2;
            for (int y = 0; y < high4; y++) {
                int any = 0;
                for (int part = 0; part < 4; part++) {
                    int at = first + ((part >> 1) * wide2 + (part & 1)) * high2 + y * 2;
                    any |= this.marks[at] | this.marks[at + 1];
                }
                this.cells4[column * high4 + y] = shut(this.cells4[column * high4 + y], any);
            }
        }
    }

    /** Marks what is open or next to something open. */
    private void markEdges(int high) {
        int wide2 = this.wide / 2;
        int columns = this.box.columns() / 4;
        for (int column = 0; column < columns; column++) {
            int x = column % wide2;
            int west = x > 0 ? -high : 0;
            int east = x < wide2 - 1 ? high : 0;
            int north = column >= wide2 ? -wide2 * high : 0;
            int south = column < columns - wide2 ? wide2 * high : 0;
            for (int y = 0; y < high; y++) {
                int i = column * high + y;
                if (y > 0 && y + Long.BYTES < high) {
                    // Eight at once, and most of them are far from anything open
                    long around = marks(i) | marks(i + west) | marks(i + east) | marks(i + north) | marks(i + south)
                            | marks(i - 1) | marks(i + 1);
                    if ((around & EIGHT * OPEN) != 0) {
                        LONGS.set(this.marks, i, marks(i) | (around & EIGHT * OPEN) * EDGE);
                    }
                    y += Long.BYTES - 1;
                    continue;
                }
                int around = this.marks[i] | this.marks[i + west] | this.marks[i + east] | this.marks[i + north]
                        | this.marks[i + south] | this.marks[y > 0 ? i - 1 : i] | this.marks[y < high - 1 ? i + 1 : i];
                if ((around & OPEN) != 0) {
                    this.marks[i] |= EDGE;
                }
            }
        }
    }

    /** The marks of eight places, one above the other. */
    private long marks(int i) {
        return (long) LONGS.get(this.marks, i);
    }

    private static char shut(char cell, int marks) {
        if ((marks & EDGE) == 0) {
            return cell == 0 && (marks & OPEN) != 0 ? 0 : (char) Looks.HIDDEN;
        }
        return cell == 0 && (marks & OPEN) == 0 ? 1 : cell;
    }

    private void reserve(int layers, int length2, int length4) {
        if (this.red.length < layers) {
            this.red = new float[layers];
            this.green = new float[layers];
            this.blue = new float[layers];
            this.fill = new float[layers];
            this.weight = new float[layers];
            this.sums = new float[layers / 2 * QUARTERS * SUMS];
        }
        if (this.cells2.length < length2) {
            // With room for somewhat higher ones
            this.cells2 = new char[length2 + length2 / 4];
            this.marks = new byte[length2 + length2 / 4];
        }
        if (this.cells4.length < length4) {
            this.cells4 = new char[length4 + length4 / 4];
        }
    }
}
