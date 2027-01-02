package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * Writes a square of columns by guessing: from the columns to the west and to the north it works out what the next cell will most likely be, and
 * only writes down whether that was right. The better the guess, the less room the answer takes, down to a fiftieth of a bit. Reading makes the same
 * guesses from what is there already, so both have to do exactly the same, as do {@code src/main/faces/guesses.ts} and
 * {@code web/guesses.js}: change all three together. All numbers are whole ones, so every computer comes to the same result.
 * {@code docs/map-format.md} describes it. Keeps its memory, so use one per thread.
 */
final class Guesses {

    /** Columns along each side. */
    static final int WIDE = 130;
    static final int PLACES = WIDE * WIDE;
    private static final int HIDDEN = 65535;

    // Chances are found in two lists, by places that say what is known about a question. The answer counts for both
    private static final int CHANCES = 1 << 17;
    private static final int ROWS_ALIKE = 3600;
    private static final int ROWS_ALIKE_TOO = 3700;
    private static final int GOES_ON = 4096;
    private static final int CELLS = 8192;
    private static final int KINDS = 65536;
    /** A chance: how likely a yes is in the upper 22 bits, and below how often it was asked. */
    private static final int COUNT_BITS = 10;
    private static final int COUNT = (1 << COUNT_BITS) - 1;
    private static final int EVEN = 1 << 30;
    private static final int YES = (1 << 21) - 1;
    private static final int MOST_COUNTED = 1000;
    /** How far a chance moves with an answer, by how often it was asked. */
    private static final int[] MOVES = new int[COUNT + 1];
    /** No answer is ever taken for sure. Out of 32768. */
    private static final int LEAST_CHANCE = 24;
    private static final int MOST_CHANCE = 32743;
    private static final int LEAST_RANGE = 1 << 22;

    /** Remembers what came the last time after the same neighbours: the kind, and in the lowest three bits how often. */
    private static final int MEMORY = 1 << 16;
    private static final int MOST_SURE = 7;
    /** Nobody guesses more often than this for one cell. */
    private static final int MOST_GUESSES = 6;
    /** Kinds that were there before are written as their number, up to this one. It says that the kind itself follows. */
    private static final int NEW_KIND = 255;

    /** What a cell can take at most, when all guesses were as wrong as they can be, and what a row and the end can take besides. */
    private static final int MOST_BYTES = 40;
    private static final int ROOM = 1 << 10;

    /** Only the columns of this row and of the one before are laid out. */
    private static final int SLOTS = 2 * WIDE + 8;

    static {
        for (int i = 0; i < MOVES.length; i++) {
            MOVES[i] = 655_360 / (10 * Math.min(i, 40) + 16);
        }
    }

    private final int[] chances = new int[CHANCES];
    private final int[] others = new int[CHANCES];
    private final int[] byAll = new int[MEMORY];
    private final int[] byTwo = new int[MEMORY];

    /** Which column each place has. Those that are alike share one; the first is 1, and 0 stands for what lies outside. */
    final int[] ids = new int[PLACES];
    /** Where the runs of each column begin: the kind of each, and where it ends. */
    final int[] starts = new int[PLACES + 2];
    char[] kinds = new char[1 << 15];
    char[] ends = new char[1 << 15];
    private int made;

    /** What each place is like: 1 as to the west, 2 north, 3 north-east, 4 north-west, or 0. */
    private final byte[] likes = new byte[PLACES];
    private final int[] slots = new int[PLACES + 1];
    /** The last row where a slot is needed. */
    private final int[] slotRows = new int[SLOTS];
    private int slot;
    private char[] cells = new char[0];
    private char[] cellEnds = new char[0];
    private int height;

    private final int[] metKinds = new int[NEW_KIND];
    private final int[] kindPlaces = new int[1 << 16];
    private int met;
    private final int[] tried = new int[MOST_GUESSES];

    private boolean isWriting;
    private byte[] bytes;
    private int at;
    private int range;
    private int code;
    private long low;

    /** Begins to write what {@link #ids} and the runs say, into this memory or, when that is too small, into other, see {@link #bytes}. */
    void write(byte @NotNull [] out, int from, int height) {
        begin(out, from, height);
        this.isWriting = true;
        this.low = 0;
    }

    /** Begins to read into {@link #ids} and the runs. */
    void read(byte @NotNull [] in, int from, int height) {
        begin(in, from, height);
        this.isWriting = false;
        this.code = 0;
        for (int i = 0; i < Integer.BYTES; i++) {
            this.code = this.code << Byte.SIZE | in[this.at++] & 255;
        }
        this.starts[1] = 0;
    }

    private void begin(byte @NotNull [] bytes, int from, int height) {
        this.bytes = bytes;
        this.at = from;
        this.range = EVEN - 1;
        this.height = height;
        Arrays.fill(this.chances, EVEN);
        Arrays.fill(this.others, EVEN);
        Arrays.fill(this.byAll, 0);
        Arrays.fill(this.byTwo, 0);
        Arrays.fill(this.kindPlaces, 0);
        this.met = 0;
        this.made = 0;
        int high = height + 2;
        if (this.cells.length < SLOTS * high) {
            this.cells = new char[SLOTS * high];
            this.cellEnds = new char[SLOTS * high];
        }
        Arrays.fill(this.cells, 0, high, (char) 0);
        Arrays.fill(this.cellEnds, 0, high, (char) height);
        Arrays.fill(this.slotRows, -2);
        // The first one stands for what lies outside, and is always needed
        this.slotRows[0] = WIDE;
        this.slot = 0;
    }

    /** Where it has written. */
    byte @NotNull [] bytes() {
        return this.bytes;
    }

    /** Has to come after the last row. Returns where all of it ends. */
    int finish() {
        for (int i = 0; this.isWriting && i < Integer.BYTES; i++) {
            this.bytes[this.at++] = (byte) (this.low >>> 24);
            this.low = this.low << Byte.SIZE & 0xffffffffL;
        }
        return this.at;
    }

    /** Writes or reads one row of columns, from west to east. */
    void row(int z) {
        int row = z * WIDE;
        for (int x = 0; x < WIDE; x++) {
            int place = row + x;
            int west = x > 0 ? this.ids[place - 1] : 0;
            int north = z > 0 ? this.ids[place - WIDE] : 0;
            int northWest = x > 0 && z > 0 ? this.ids[place - WIDE - 1] : 0;
            int northEast = z > 0 && x < WIDE - 1 ? this.ids[place - WIDE + 1] : 0;
            if (west != 0 && west == north && north == northWest && north == northEast) {
                int many = manyAlike(place, row);
                if (many > 1 && isStretchAlike(place, many, z)) {
                    Arrays.fill(this.ids, place, place + many, north);
                    Arrays.fill(this.likes, place, place + many, (byte) 1);
                    this.slotRows[this.slots[north]] = z;
                    x += many - 1;
                    continue;
                }
            }
            int like = like(x, z, west, north, northWest, northEast);
            this.likes[place] = (byte) like;
            if (like > 0) {
                int id = like == 1 ? west : like == 2 ? north : like == 3 ? northEast : northWest;
                this.ids[place] = id;
                this.slotRows[this.slots[id]] = z;
                continue;
            }
            int id = ++this.made;
            this.ids[place] = id;
            do {
                this.slot = this.slot + 1 == SLOTS ? 1 : this.slot + 1;
            } while (this.slotRows[this.slot] >= z - 1);
            this.slotRows[this.slot] = z;
            this.slots[id] = this.slot;
            if (this.isWriting) {
                layOut(id);
                int most = this.at + ROOM + MOST_BYTES * this.height;
                if (this.bytes.length < most) {
                    this.bytes = Arrays.copyOf(this.bytes, 2 * most);
                }
            }
            int high = this.height + 2;
            column(this.slots[west] * high + 1, this.slots[north] * high + 1, this.slots[northWest] * high + 1, this.slots[northEast] * high + 1,
                    this.slot * high + 1);
            if (!this.isWriting) {
                noteRuns(id);
            }
        }
    }

    /** How many columns from here on have the one of here to their north. */
    private int manyAlike(int place, int row) {
        int north = this.ids[place - WIDE];
        int to = place - WIDE + 1;
        while (to < row - 1 && this.ids[to + 1] == north) {
            to++;
        }
        return to + WIDE - place + (to == row - 1 ? 1 : 0);
    }

    private boolean isStretchAlike(int place, int many, int z) {
        boolean isAlike = this.isWriting;
        for (int i = place; isAlike && i < place + many; i++) {
            isAlike = this.ids[i] == this.ids[place - WIDE];
        }
        return ask(isAlike, ROWS_ALIKE + high(many), ROWS_ALIKE_TOO + (z > 1 && this.likes[place - WIDE] == 1 ? 2 : 0)
                + (this.likes[place - 1] == 1 ? 1 : 0));
    }

    /** Which of its neighbours a column is like, or 0. */
    private int like(int x, int z, int west, int north, int northWest, int northEast) {
        int place = z * WIDE + x;
        int wanted = this.isWriting ? this.ids[place] : 0;
        int likeWest = x > 0 ? this.likes[place - 1] : 0;
        int likeNorth = z > 0 ? this.likes[place - WIDE] : 0;
        int likeNorthEast = z > 0 && x < WIDE - 1 ? this.likes[place - WIDE + 1] : 0;
        int likeFarWest = x > 1 ? this.likes[place - 2] : 0;
        int likeFarNorth = z > 1 ? this.likes[place - 2 * WIDE] : 0;
        int pattern = (west == north ? 1 : 0) | (west == northWest ? 2 : 0) | (north == northWest ? 4 : 0) | (north == northEast ? 8 : 0);
        // Along a border to the east, the column to the north is the better guess
        boolean isNorthFirst = north == northWest && west != northWest;
        int first = isNorthFirst ? north : west;
        int second = isNorthFirst ? west : north;
        int about = (pattern * 25 + likeWest * 5 + likeNorth) * 4;
        int more = ((((likeNorthEast * 5 + likeFarWest) * 5 + likeFarNorth) * 5 + likeWest) * 5 + likeNorth) * 4;
        int asked = 0;
        if (first != 0 && ask(wanted == first, about, more)) {
            return isNorthFirst ? 2 : 1;
        }
        asked += first == 0 ? 0 : 1;
        if (second != 0 && second != first) {
            if (ask(wanted == second, about + asked, more + asked)) {
                return isNorthFirst ? 1 : 2;
            }
            asked++;
        }
        if (northEast != 0 && northEast != first && northEast != second) {
            if (ask(wanted == northEast, about + asked, more + asked)) {
                return 3;
            }
            asked++;
        }
        return northWest != 0 && northWest != first && northWest != second && northWest != northEast
                && ask(wanted == northWest, about + asked, more + asked) ? 4 : 0;
    }

    /** Puts the cells of a column into its slot. */
    private void layOut(int id) {
        int bottom = this.slot * (this.height + 2) + 1;
        this.cells[bottom - 1] = HIDDEN;
        this.cells[bottom + this.height] = 0;
        int y = 0;
        for (int run = this.starts[id]; run < this.starts[id + 1]; run++) {
            int end = this.ends[run];
            Arrays.fill(this.cells, bottom + y, bottom + end, this.kinds[run]);
            Arrays.fill(this.cellEnds, bottom + y, bottom + end, (char) end);
            y = end;
        }
    }

    /** Notes the runs of the column that was just read. */
    private void noteRuns(int id) {
        int bottom = this.slot * (this.height + 2) + 1;
        int run = this.starts[id];
        reserve(run + this.height);
        int since = 0;
        for (int y = 1; y <= this.height; y++) {
            if (y == this.height || this.cells[bottom + y] != this.cells[bottom + since]) {
                Arrays.fill(this.cellEnds, bottom + since, bottom + y, (char) y);
                this.kinds[run] = this.cells[bottom + since];
                this.ends[run++] = (char) y;
                since = y;
            }
        }
        this.starts[id + 1] = run;
    }

    void reserve(int runs) {
        if (this.kinds.length < runs) {
            this.kinds = Arrays.copyOf(this.kinds, Math.max(runs, 2 * this.kinds.length));
            this.ends = Arrays.copyOf(this.ends, this.kinds.length);
        }
    }

    /** Writes or reads the cells of a column from the bottom up. All numbers say where a column begins. */
    private void column(int west, int north, int northWest, int northEast, int own) {
        char[] cells = this.cells;
        if (!this.isWriting) {
            cells[own - 1] = HIDDEN;
            cells[own + this.height] = 0;
        }
        int below = HIDDEN;
        int belowWest = HIDDEN;
        int belowNorth = HIDDEN;
        // How well the last guesses went
        int luck = 3;
        for (int y = 0; y < this.height;) {
            int inWest = cells[west + y];
            int inNorth = cells[north + y];
            int inNorthWest = cells[northWest + y];
            int inNorthEast = cells[northEast + y];
            int aboveWest = cells[west + y + 1];
            int aboveNorth = cells[north + y + 1];
            if (inWest == below && inNorth == below && inNorthWest == below && inNorthEast == below && aboveWest == below && aboveNorth == below) {
                int end = Math.min(Math.min(this.cellEnds[west + y], this.cellEnds[north + y]),
                        Math.min(this.cellEnds[northWest + y], this.cellEnds[northEast + y]));
                boolean goesOn = this.isWriting && cells[own + y] == below && this.cellEnds[own + y] >= end;
                if (ask(goesOn, GOES_ON + high(end - y) * 4 + luck, GOES_ON + (mix(below, cells[west + end]) & 4095))) {
                    if (!this.isWriting) {
                        Arrays.fill(cells, own + y, own + end, (char) below);
                    }
                    y = end;
                    luck = Math.min(3, luck + 1);
                    belowWest = below;
                    belowNorth = below;
                    continue;
                }
            }
            int two = mix(mix(inWest, inNorth), below);
            int all = mix(two, mix(mix(aboveWest, aboveNorth), mix(inNorthWest, inNorthEast))) >>> 4 & MEMORY - 1;
            two = two >>> 4 & MEMORY - 1;
            int known = this.byAll[all];
            int alsoKnown = this.byTwo[two];
            int sure = Math.min(3, known & 7);
            boolean isTurned = inWest != inNorth && (inNorth == inNorthEast || belowNorth == below) && belowWest != below;
            int likely = isTurned ? inNorth : inWest;
            int lessLikely = isTurned ? inWest : inNorth;
            int guess = (known & 7) > 0 ? known >>> 3 : (alsoKnown & 7) > 0 ? alsoKnown >>> 3 : likely;
            int about = CELLS + ((sure * 4 + Math.min(3, alsoKnown & 7)) * 32
                    + ((guess == inWest ? 1 : 0) | (guess == inNorth ? 2 : 0) | (guess == below ? 4 : 0)) * 4 + luck) * 8;
            int wanted = this.isWriting ? cells[own + y] : 0;
            int cell = -1;
            int asked = 0;
            if (ask(wanted == guess, about, CELLS + (mix(mix(guess, below), sure) >>> 3 & 32767))) {
                cell = guess;
            } else {
                this.tried[0] = guess;
                asked = 1;
                for (int i = 0; i < 8 && asked < MOST_GUESSES; i++) {
                    if (i == 0 && (alsoKnown & 7) == 0) {
                        continue;
                    }
                    int next = switch (i) {
                        case 0 -> alsoKnown >>> 3;
                        case 1 -> likely;
                        case 2 -> lessLikely;
                        case 3 -> below;
                        case 4 -> aboveWest;
                        case 5 -> aboveNorth;
                        case 6 -> inNorthWest;
                        default -> inNorthEast;
                    };
                    if (wasTried(next, asked)) {
                        continue;
                    }
                    if (ask(wanted == next, about + asked, CELLS + (mix(mix(next, below), asked * 8 + sure) >>> 3 & 32767))) {
                        cell = next;
                        break;
                    }
                    this.tried[asked++] = next;
                }
            }
            if (cell < 0) {
                luck = 0;
                cell = kind(wanted, below);
            } else {
                luck = asked > 0 ? 0 : Math.min(3, luck + 1);
            }
            if (!this.isWriting) {
                cells[own + y] = (char) cell;
            }
            learn(this.byAll, all, cell);
            learn(this.byTwo, two, cell);
            below = cell;
            belowWest = inWest;
            belowNorth = inNorth;
            y++;
        }
    }

    private boolean wasTried(int kind, int count) {
        for (int i = 0; i < count; i++) {
            if (this.tried[i] == kind) {
                return true;
            }
        }
        return false;
    }

    /** A kind that nobody guessed: its number, or all of it when it has none. */
    private int kind(int wanted, int below) {
        int number = this.isWriting && this.kindPlaces[wanted] > 0 ? this.kindPlaces[wanted] - 1 : NEW_KIND;
        int about = mix(below, 77);
        int node = 1;
        for (int bit = 7; bit >= 0; bit--) {
            node = node * 2 + (ask((number >> bit & 1) == 1, KINDS + (mix(about, node) >>> 3 & 65535), KINDS + node) ? 1 : 0);
        }
        number = node & 255;
        if (number < NEW_KIND) {
            return this.metKinds[number];
        }
        int kind = 0;
        for (int bit = 15; bit >= 0; bit--) {
            kind = kind * 2 + (ask((wanted >> bit & 1) == 1, CHANCES - 1, CHANCES - 1 - bit) ? 1 : 0);
        }
        if (this.met < NEW_KIND && this.kindPlaces[kind] == 0) {
            this.metKinds[this.met++] = kind;
            this.kindPlaces[kind] = this.met;
        }
        return kind;
    }

    private static void learn(int @NotNull [] memory, int place, int cell) {
        int known = memory[place];
        int sure = known & 7;
        if (known >>> 3 == cell && sure > 0) {
            memory[place] = sure < MOST_SURE ? known + 1 : known;
        } else {
            memory[place] = sure > 1 ? known & ~7 | sure >> 1 : cell << 3 | 1;
        }
    }

    private static int mix(int a, int b) {
        int mixed = (a + 0x9e37 ^ b * 0x2f0b4c47) * 0x9e3779b1;
        return mixed ^ mixed >>> 15;
    }

    private static int high(int number) {
        return Integer.SIZE - 1 - Integer.numberOfLeadingZeros(number);
    }

    /** Writes the answer to a question, or reads it. Both places say something about how likely a yes is. */
    private boolean ask(boolean answer, int place, int other) {
        int one = this.chances[place];
        int two = this.others[other];
        int chance = Math.clamp((one >>> 17) + (two >>> 17), LEAST_CHANCE, MOST_CHANCE);
        int bound = (this.range >>> 14) * chance >>> 1;
        boolean isYes = this.isWriting ? answer : this.code < bound;
        if (isYes) {
            this.range = bound;
        } else {
            this.range -= bound;
            if (this.isWriting) {
                this.low += bound;
            } else {
                this.code -= bound;
            }
        }
        if (this.isWriting && this.low > 0xffffffffL) {
            this.low &= 0xffffffffL;
            // One more goes to the bytes before
            for (int i = this.at - 1; ++this.bytes[i] == 0;) {
                i--;
            }
        }
        while (this.range < LEAST_RANGE) {
            this.range <<= Byte.SIZE;
            if (this.isWriting) {
                this.bytes[this.at++] = (byte) (this.low >>> 24);
                this.low = this.low << Byte.SIZE & 0xffffffffL;
            } else {
                this.code = this.code << Byte.SIZE | this.bytes[this.at++] & 255;
            }
        }
        int goal = isYes ? YES : 0;
        this.chances[place] = moved(one, goal);
        this.others[other] = moved(two, goal);
        return isYes;
    }

    private static int moved(int chance, int goal) {
        int count = chance & COUNT;
        return chance + ((goal - (chance >>> COUNT_BITS) >> 6) * MOVES[count] >> COUNT_BITS << COUNT_BITS) + (count < MOST_COUNTED ? 1 : 0);
    }
}
