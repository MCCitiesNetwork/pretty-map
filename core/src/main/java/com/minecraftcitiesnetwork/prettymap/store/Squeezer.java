package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import java.util.BitSet;
import java.util.zip.CRC32;
import org.jetbrains.annotations.NotNull;

/**
 * Packs a file as small as gzip can be, which takes many times as long as {@link java.util.zip.Deflater}. Any reader of gzip reads
 * it, about as quickly as before. Like Zopfli it finds the cheapest way through the whole file for the codes it has, then better codes for
 * that way, and so on. Only that idea is from there, and none of the code. It works in short steps, so that whoever has something
 * better to do can stop in between. Keeps its memory, so use one per thread.
 *
 * <p>A file is a list of symbols: a byte, or a repeat of something earlier. It has several parts with codes of their own.
 */
final class Squeezer {

    /** The first guess, before there is any way. */
    private static final int GUESS = -1;
    /** So often it looks for a better way. More of them bring nearly nothing. */
    private static final int ROUNDS = 8;
    /** Parts are found anew only in some of the rounds, and only their borders move in the others. */
    private static final int ROUNDS_WITH_PARTS = 4;
    /** A round that saves less than one of so many bits is the last one with these parts. */
    private static final int WORTH_IT = 2000;
    /** Then so often with the codes that are really written, which cannot make it larger. */
    private static final int LAST_ROUNDS = 2;

    /** Parts begin at one of so many places at first, with at least so many symbols between them. */
    private static final int MOST_PARTS = 200;
    private static final int LEAST_SYMBOLS = 32;

    private static final int WITH_OWN_CODES = 2;

    /**
     * What a byte that is no repeat and what a part count on top of their bits, as both take time to read. Without that, files would be
     * 0.4 % smaller, but unpacking them would take 12 % longer than it does with those of {@link java.util.zip.Deflater}.
     */
    private static final double BYTE_TIME = 0.2;
    private static final int PART_TIME = 250;

    private static final int BYTES = 256;
    private static final int ALL = PartCodes.ALL;
    /** What each byte, each length and each distance costs, for one part after the other. */
    private static final int LENGTH_PRICES = BYTES;
    private static final int DISTANCE_PRICES = LENGTH_PRICES + Repeats.LONGEST + 1;
    private static final int PRICES = DISTANCE_PRICES + PartCodes.FAR;
    /** So many bits for a code that no symbol had yet. */
    private static final int UNKNOWN = 40;

    /** Which code each length has, and how many bits follow it. */
    private static final int[] LENGTH_CODES = new int[Repeats.LONGEST + 1];
    private static final int[] LENGTH_BITS = new int[Repeats.LONGEST + 1];
    /** The same for distances less 1. Those above 255 are found by their high bits. */
    private static final int[] DISTANCE_CODES = new int[2 * BYTES];
    private static final double[] LOGS = new double[1 << 14];

    static {
        for (int length = Repeats.SHORTEST; length < Repeats.LONGEST; length++) {
            int more = length - Repeats.SHORTEST;
            LENGTH_BITS[length] = Math.max(0, high(more) - 2);
            LENGTH_CODES[length] = PartCodes.LENGTHS + 4 * LENGTH_BITS[length] + (more >> LENGTH_BITS[length]);
        }
        // The longest has a code of its own
        LENGTH_CODES[Repeats.LONGEST] = PartCodes.NEAR - 1;
        for (int i = 0; i < BYTES; i++) {
            DISTANCE_CODES[i] = codeOf(i);
            DISTANCE_CODES[BYTES + i] = codeOf(i << Byte.SIZE - 1);
        }
        for (int i = 1; i < LOGS.length; i++) {
            LOGS[i] = Math.log(i) / Math.log(2);
        }
    }

    private final Repeats repeats = new Repeats();
    private final PartCodes codes = new PartCodes();
    private final BitWriter out = new BitWriter();
    private final CRC32 sum = new CRC32();

    private byte[] content = new byte[0];
    private int length;
    private int round;
    /** Whether the parts for this round are found already, and then whether the prices are known and only the way is missing. */
    private boolean hasParts;
    private boolean hasPrices;
    /** What a bit counts in prices: as much as fits into the numbers. */
    private int bit;

    /** What it costs from each byte to the end. */
    private int[] toEnd = new int[0];
    private Way way = new Way();
    private Way best = new Way();
    private long bestBits;

    /** Where each part begins in the file. */
    private final int[] begins = new int[MOST_PARTS + 1];
    /** How often each code comes, one part after the other. */
    private final int[] counts = new int[MOST_PARTS * ALL];
    private final int[] prices = new int[MOST_PARTS * PRICES];
    private final int[] lengthPrices = new int[Repeats.LONGEST + 1];
    /** How often each code comes in each stretch between two places where a part may begin. */
    private final int[] stretches = new int[MOST_PARTS * ALL];
    private final int[] joined = new int[ALL];
    /** Which codes each stretch has, one stretch after the other, and where those of each begin. */
    private final char[] found = new char[MOST_PARTS * ALL];
    private final int[] foundFrom = new int[MOST_PARTS + 1];
    /** The codes that are in the joined ones. */
    private final BitSet known = new BitSet(ALL);
    private final double[] differences = new double[ALL];

    /** All symbols, and where each part begins in them. A repeat is as in {@link Repeats}, and a byte is a 1. */
    private static final class Way {

        private int[] symbols = new int[0];
        private int size;
        private final int[] begins = new int[MOST_PARTS + 1];
        private int parts;

        private void copy(@NotNull Way other) {
            System.arraycopy(other.symbols, 0, this.symbols, 0, other.size);
            System.arraycopy(other.begins, 0, this.begins, 0, other.parts + 1);
            this.size = other.size;
            this.parts = other.parts;
        }
    }

    /** Begins with another file. Whoever calls this may use the array for something else afterwards. */
    void start(byte @NotNull [] content, int length) {
        if (this.toEnd.length <= length) {
            int room = length + length / 4 + 1;
            this.content = new byte[room];
            this.toEnd = new int[room];
            this.way.symbols = new int[room];
            this.best.symbols = new int[room];
        }
        System.arraycopy(content, 0, this.content, 0, length);
        this.length = length;
        this.round = GUESS;
        this.hasParts = false;
        this.hasPrices = false;
        this.bestBits = Long.MAX_VALUE;
        this.bit = Math.clamp((1 << 30) / (10L * length + 1), 1, BYTES);
        this.repeats.start(length);
    }

    /** Works on it for some milliseconds, usually about 6 of the processor and at most about 40 for the files of a map. Returns whether there is more to do. */
    boolean goOn() {
        if (this.hasPrices) {
            findWay();
            this.hasPrices = false;
            this.round++;
            if (this.round > ROUNDS) {
                count();
                keepIfBetter();
            }
            return this.round < ROUNDS + LAST_ROUNDS;
        }
        if (this.round == GUESS) {
            if (this.repeats.goOn(this.content, this.length)) {
                return true;
            }
            guessPrices();
            this.way.parts = 1;
            this.begins[1] = this.length;
        } else if (this.round < ROUNDS) {
            if (this.round % ROUNDS_WITH_PARTS == 0 && !this.hasParts) {
                findParts();
                this.hasParts = true;
                return true;
            }
            this.hasParts = false;
            count();
            moveBorders();
            long before = this.bestBits;
            keepIfBetter();
            if (before != Long.MAX_VALUE && before - this.bestBits < before / WORTH_IT) {
                this.round = Math.min(ROUNDS, (this.round / ROUNDS_WITH_PARTS + 1) * ROUNDS_WITH_PARTS);
                return true;
            }
            for (int part = 0; part < this.way.parts; part++) {
                price(part);
            }
        } else {
            if (this.round == ROUNDS) {
                this.way.copy(this.best);
            }
            count();
            for (int part = 0; part < this.way.parts; part++) {
                priceAsWritten(part);
            }
        }
        this.hasPrices = true;
        return true;
    }

    /** Returns the smallest file that was found. */
    byte @NotNull [] finish() {
        this.way.copy(this.best);
        count();
        this.out.clear();
        for (int number : Packer.head(Packer.SQUEEZED)) {
            this.out.put(number & 255, Byte.SIZE);
        }
        for (int part = 0; part < this.way.parts; part++) {
            this.out.put(part + 1 == this.way.parts ? 1 : 0, 1);
            this.out.put(WITH_OWN_CODES, 2);
            this.codes.findWithHead(this.counts, part * ALL, 3);
            this.codes.writeHead(this.out);
            write(part);
        }
        this.out.fillByte();
        this.sum.reset();
        this.sum.update(this.content, 0, this.length);
        this.out.put((int) this.sum.getValue(), Integer.SIZE);
        this.out.put(this.length, Integer.SIZE);
        return this.out.toBytes();
    }

    private void write(int part) {
        int[] codes = this.codes.codes();
        int at = this.begins[part];
        for (int i = this.way.begins[part]; i < this.way.begins[part + 1]; i++) {
            int symbol = this.way.symbols[i];
            int length = symbol & Repeats.LENGTH;
            int code = codeAt(at, length);
            this.out.put(codes[code], this.codes.length(code));
            if (length > 1) {
                int more = length - Repeats.SHORTEST;
                this.out.put(more & (1 << LENGTH_BITS[length]) - 1, LENGTH_BITS[length]);
                int distance = (symbol >> Repeats.LENGTH_BITS) - 1;
                int far = distanceCode(distance);
                this.out.put(codes[PartCodes.NEAR + far], this.codes.length(PartCodes.NEAR + far));
                this.out.put(distance & (1 << distanceBits(far)) - 1, distanceBits(far));
            }
            at += length;
        }
        this.out.put(codes[PartCodes.END], this.codes.length(PartCodes.END));
    }

    // Symbols and their codes

    private static int high(int number) {
        return Integer.SIZE - 1 - Integer.numberOfLeadingZeros(number | 1);
    }

    private static int codeOf(int distance) {
        return distance < 2 ? distance : 2 * high(distance) + (distance >> high(distance) - 1 & 1);
    }

    private static int distanceCode(int distance) {
        return DISTANCE_CODES[distance < BYTES ? distance : BYTES + (distance >> Byte.SIZE - 1)];
    }

    private static int distanceBits(int code) {
        return Math.max(0, code / 2 - 1);
    }

    private int codeAt(int at, int length) {
        return length == 1 ? this.content[at] & 255 : LENGTH_CODES[length];
    }

    /** Counts the codes of all parts, and finds out where in the file each begins. */
    private void count() {
        Way way = this.way;
        Arrays.fill(this.counts, 0, way.parts * ALL, 0);
        int at = 0;
        for (int part = 0; part < way.parts; part++) {
            this.begins[part] = at;
            at = count(way.begins[part], way.begins[part + 1], at, this.counts, part * ALL);
            this.counts[part * ALL + PartCodes.END] = 1;
        }
        this.begins[way.parts] = at;
    }

    private int count(int from, int to, int start, int @NotNull [] counts, int row) {
        int at = start;
        for (int i = from; i < to; i++) {
            int symbol = this.way.symbols[i];
            int length = symbol & Repeats.LENGTH;
            counts[row + codeAt(at, length)]++;
            if (length > 1) {
                counts[row + PartCodes.NEAR + distanceCode((symbol >> Repeats.LENGTH_BITS) - 1)]++;
            }
            at += length;
        }
        return at;
    }

    /** Remembers the way when it is the shortest so far. */
    private void keepIfBetter() {
        long bits = 0;
        for (int part = 0; part < this.way.parts; part++) {
            this.codes.find(this.counts, part * ALL);
            bits += 3 + this.codes.bits() + PART_TIME + (long) (BYTE_TIME * sum(part * ALL, part * ALL + BYTES));
            for (int length = 8; length < 28; length++) {
                bits += (long) this.counts[part * ALL + PartCodes.LENGTHS + length] * (length / 4 - 1);
            }
            for (int far = 0; far < PartCodes.FAR; far++) {
                bits += (long) this.counts[part * ALL + PartCodes.NEAR + far] * distanceBits(far);
            }
        }
        if (bits < this.bestBits) {
            this.bestBits = bits;
            this.best.copy(this.way);
        }
    }

    // Prices

    /** Before anything is known: rare bytes cost more, but less so than they would without repeats. Measured on a city and a planet. */
    private void guessPrices() {
        int[] often = new int[BYTES];
        for (int i = 0; i < this.length; i++) {
            often[this.content[i] & 255]++;
        }
        for (int i = 0; i < BYTES; i++) {
            this.prices[i] = (int) ((1 + 0.6 * (log(this.length) - log(Math.max(1, often[i])))) * this.bit);
        }
        for (int length = Repeats.SHORTEST; length <= Repeats.LONGEST; length++) {
            this.prices[LENGTH_PRICES + length] = (6 + LENGTH_BITS[length]) * this.bit;
        }
        for (int far = 0; far < PartCodes.FAR; far++) {
            this.prices[DISTANCE_PRICES + far] = (5 + distanceBits(far)) * this.bit;
        }
    }

    /** From how often each code came, as if it could have a part of a bit. */
    private void price(int part) {
        int row = part * ALL;
        int to = part * PRICES;
        double all = log(sum(row, row + PartCodes.NEAR));
        for (int i = 0; i < BYTES; i++) {
            this.prices[to + i] = price(this.counts[row + i], all + BYTE_TIME);
        }
        for (int length = Repeats.SHORTEST; length <= Repeats.LONGEST; length++) {
            this.prices[to + LENGTH_PRICES + length] = price(this.counts[row + LENGTH_CODES[length]], all) + LENGTH_BITS[length] * this.bit;
        }
        all = log(Math.max(1, sum(row + PartCodes.NEAR, row + ALL)));
        for (int far = 0; far < PartCodes.FAR; far++) {
            this.prices[to + DISTANCE_PRICES + far] = price(this.counts[row + PartCodes.NEAR + far], all) + distanceBits(far) * this.bit;
        }
    }

    private int price(int count, double all) {
        return (int) ((all - log(Math.max(1, count))) * this.bit);
    }

    private int sum(int from, int to) {
        int sum = 0;
        for (int i = from; i < to; i++) {
            sum += this.counts[i];
        }
        return sum;
    }

    private void priceAsWritten(int part) {
        int to = part * PRICES;
        this.codes.findWithHead(this.counts, part * ALL, 1);
        for (int i = 0; i < BYTES; i++) {
            this.prices[to + i] = priceOf(i, BYTE_TIME);
        }
        for (int length = Repeats.SHORTEST; length <= Repeats.LONGEST; length++) {
            this.prices[to + LENGTH_PRICES + length] = priceOf(LENGTH_CODES[length], LENGTH_BITS[length]);
        }
        for (int far = 0; far < PartCodes.FAR; far++) {
            this.prices[to + DISTANCE_PRICES + far] = priceOf(PartCodes.NEAR + far, distanceBits(far));
        }
    }

    private int priceOf(int code, double more) {
        int length = this.codes.length(code);
        return (int) (((length == 0 ? UNKNOWN : length) + more) * this.bit);
    }

    private static double log(int count) {
        return count < LOGS.length ? LOGS[count] : Math.log(count) / Math.log(2);
    }

    // The way

    /** Finds the cheapest way for the prices, with the parts where they are. */
    private void findWay() {
        this.toEnd[this.length] = 0;
        for (int part = this.way.parts - 1; part >= 0; part--) {
            priceToEnd(part);
        }
        this.way.size = 0;
        int at = 0;
        for (int part = 0; part < this.way.parts; part++) {
            this.way.begins[part] = this.way.size;
            System.arraycopy(this.prices, part * PRICES + LENGTH_PRICES, this.lengthPrices, 0, this.lengthPrices.length);
            // A repeat may lead over the border, so the next part begins where it ends
            while (at < this.begins[part + 1]) {
                int symbol = symbolAt(at, part);
                this.way.symbols[this.way.size++] = symbol;
                at += symbol & Repeats.LENGTH;
            }
        }
        this.way.begins[this.way.parts] = this.way.size;
    }

    /** Works out what it costs from each byte of a part to the end of the file, from the last to the first. */
    private void priceToEnd(int part) {
        int[] toEnd = this.toEnd;
        int[] starts = this.repeats.starts();
        int[] list = this.repeats.list();
        int row = part * PRICES;
        System.arraycopy(this.prices, row + LENGTH_PRICES, this.lengthPrices, 0, this.lengthPrices.length);
        for (int at = this.begins[part + 1] - 1; at >= this.begins[part]; at--) {
            int least = toEnd[at + 1] + this.prices[row + (this.content[at] & 255)];
            int distancePrice = Integer.MAX_VALUE;
            int end = starts[at + 1];
            for (int i = starts[at]; i < end; i++) {
                // Something farther away may still be cheaper
                distancePrice = Math.min(distancePrice, distancePrice(row, list[i]));
                int shortest = i + 1 < end ? (list[i + 1] & Repeats.LENGTH) + 1 : Repeats.SHORTEST;
                least = Math.min(least, distancePrice + cheapest(this.lengthPrices, toEnd, at, shortest, list[i] & Repeats.LENGTH));
            }
            toEnd[at] = least;
        }
    }

    private int distancePrice(int row, int repeat) {
        return this.prices[row + DISTANCE_PRICES + distanceCode((repeat >> Repeats.LENGTH_BITS) - 1)];
    }

    /** What the best of these lengths costs. So simple that Java looks at several at once, which makes all of this twice as quick. */
    private static int cheapest(int @NotNull [] prices, int @NotNull [] toEnd, int at, int shortest, int longest) {
        int least = Integer.MAX_VALUE;
        for (int length = shortest; length <= longest; length++) {
            least = Math.min(least, prices[length] + toEnd[at + length]);
        }
        return least;
    }

    /** The symbol that made a place as cheap as it is. */
    private int symbolAt(int at, int part) {
        int row = part * PRICES;
        int price = this.toEnd[at];
        if (price == this.toEnd[at + 1] + this.prices[row + (this.content[at] & 255)]) {
            return 1;
        }
        int[] list = this.repeats.list();
        int end = this.repeats.starts()[at + 1];
        int distancePrice = Integer.MAX_VALUE;
        int distance = 0;
        for (int i = this.repeats.starts()[at]; i < end; i++) {
            if (distancePrice(row, list[i]) < distancePrice) {
                distancePrice = distancePrice(row, list[i]);
                distance = list[i] & ~Repeats.LENGTH;
            }
            int shortest = i + 1 < end ? (list[i + 1] & Repeats.LENGTH) + 1 : Repeats.SHORTEST;
            for (int length = list[i] & Repeats.LENGTH; length >= shortest; length--) {
                if (price == distancePrice + this.lengthPrices[length] + this.toEnd[at + length]) {
                    return distance | length;
                }
            }
        }
        throw new IllegalStateException("No way through the file at " + at);
    }

    // Parts

    /** Finds out where new codes are worth their head. Tries all parts that begin and end at some places. */
    private void findParts() {
        Way way = this.way;
        int step = Math.max(LEAST_SYMBOLS, Math.ceilDiv(way.size, MOST_PARTS));
        int size = Math.max(1, Math.ceilDiv(way.size, step));
        Arrays.fill(this.stretches, 0, size * ALL, 0);
        int all = 0;
        for (int i = 0, at = 0; i < size; i++) {
            at = count(i * step, Math.min(way.size, (i + 1) * step), at, this.stretches, i * ALL);
            this.foundFrom[i] = all;
            for (int code = 0; code < ALL; code++) {
                if (this.stretches[i * ALL + code] > 0) {
                    this.found[all++] = (char) code;
                }
            }
        }
        this.foundFrom[size] = all;
        double[] least = new double[size + 1];
        Arrays.fill(least, 1, size + 1, Double.MAX_VALUE);
        int[] before = new int[size + 1];
        for (int from = 0; from < size; from++) {
            tryPartsFrom(from, size, least, before);
        }
        way.parts = 0;
        for (int i = size; i > 0; i = before[i]) {
            way.parts++;
        }
        for (int i = size, part = way.parts; part >= 0; i = before[i], part--) {
            way.begins[part] = Math.min(way.size, i * step);
        }
    }

    /**
     * About how many bits all parts take with codes of their own that begin at one place. Finding those codes would take far longer. Each
     * stretch only changes what the codes take that are in it, which are few of all.
     */
    private void tryPartsFrom(int from, int size, double @NotNull [] least, int @NotNull [] before) {
        Arrays.fill(this.joined, 0);
        this.known.clear();
        double bits = least[from] + 60 + PART_TIME;
        int near = 0;
        int far = 0;
        for (int to = from; to < size; to++) {
            for (int i = this.foundFrom[to]; i < this.foundFrom[to + 1]; i++) {
                int code = this.found[i];
                int more = this.stretches[to * ALL + code];
                int had = this.joined[code];
                this.joined[code] = had + more;
                near += code < PartCodes.NEAR ? more : 0;
                far += code < PartCodes.NEAR ? 0 : more;
                bits += timesLog(had) - timesLog(had + more) + (had == 0 ? headBitsOf(code) : 0);
            }
            double all = bits + timesLog(near) + timesLog(far);
            if (all < least[to + 1]) {
                least[to + 1] = all;
                before[to + 1] = from;
            }
        }
    }

    private static double timesLog(int count) {
        return count * log(Math.max(1, count));
    }

    /** Adds a code, and returns how many bits longer that makes the head: it says how long each code is, and how many in a row there are not. */
    private double headBitsOf(int code) {
        int last = this.known.previousSetBit(code);
        int next = this.known.nextSetBit(code);
        this.known.set(code);
        return 3 + gapBits(code - last - 1) + (next < 0 ? 0 : gapBits(next - code - 1) - gapBits(next - last - 1));
    }

    private static double gapBits(int codes) {
        return codes < 3 ? 2.5 * codes : codes < 11 ? 5.5 : 9;
    }

    /** Moves each border between two parts to where it is best for the codes of both. */
    private void moveBorders() {
        Way way = this.way;
        for (int part = 0; part + 1 < way.parts; part++) {
            compare(part * ALL, 0, PartCodes.NEAR);
            compare(part * ALL, PartCodes.NEAR, ALL);
            int at = this.begins[part];
            double bits = 0;
            double least = Double.MAX_VALUE;
            // At least one symbol stays on each side
            for (int i = way.begins[part]; i < way.begins[part + 2] - 1; i++) {
                int symbol = way.symbols[i];
                int length = symbol & Repeats.LENGTH;
                bits += this.differences[codeAt(at, length)];
                bits += length == 1 ? 0 : this.differences[PartCodes.NEAR + distanceCode((symbol >> Repeats.LENGTH_BITS) - 1)];
                at += length;
                if (bits < least) {
                    least = bits;
                    way.begins[part + 1] = i + 1;
                    this.begins[part + 1] = at;
                }
            }
        }
        count();
    }

    /** How many more bits each code takes in a part than in the one after it. */
    private void compare(int row, int from, int to) {
        double all = log(sum(row + from, row + to) + 1) - log(sum(row + ALL + from, row + ALL + to) + 1);
        for (int i = from; i < to; i++) {
            this.differences[i] = all - logOrLess(this.counts[row + i]) + logOrLess(this.counts[row + ALL + i]);
        }
    }

    private static double logOrLess(int count) {
        return count == 0 ? -1.7 : log(count);
    }
}
