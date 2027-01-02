package com.minecraftcitiesnetwork.prettymap.store;

import java.util.Arrays;
import org.jetbrains.annotations.NotNull;

/**
 * The codes of one part of a gzip file, and its head, which says how long each of them is. The best codes often have a long head. So
 * this also tries others that take a few more bits themselves, but with lengths that are quicker to say. Keeps its
 * memory, so use one per thread.
 */
final class PartCodes {

    /** Bytes, then the end of the part, then lengths of repeats. */
    static final int END = 256;
    static final int LENGTHS = END + 1;
    static final int NEAR = 286;
    /** After those, distances of repeats. */
    static final int FAR = 30;
    static final int ALL = NEAR + FAR;

    /** What a head is made of: lengths from 0 to 15, "the same again", "some zeros" and "many zeros". */
    private static final int AGAIN = 16;
    private static final int ZEROS = 17;
    private static final int MANY_ZEROS = 18;
    private static final int WORDS = 19;
    private static final int[] BITS_AFTER = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2, 3, 7};
    /** In this order a head says which of its own words it has. */
    private static final int[] ORDER = {16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15};
    private static final int LEAST_ORDER = 4;
    private static final int LONGEST_WORD = 7;
    private static final int LEAST_AGAIN = 3;
    private static final int MOST_AGAIN = 6;
    private static final int MOST_ZEROS = 10;
    private static final int MOST_MANY_ZEROS = 138;

    /** Lengths there can be, with 0. */
    private static final int WAYS = Huffman.LONGEST + 1;
    /** All codes together have so much room; one of n bits takes 1/2^n of it. */
    private static final int ROOM = 1 << Huffman.LONGEST;
    private static final float NEVER = 1e12f;
    /** Room may cost as much as it would for the best codes, or some more or less. */
    private static final float[] PRICES = {0.8f, 0.9f, 1, 1.1f, 1.25f};

    private final Huffman huffman = new Huffman();
    /** How often each code comes, without the last ones that never do. */
    private final int[] counts = new int[ALL];
    private int near;
    private int all;

    // The best so far
    private int bits;
    private final int[] lengths = new int[ALL];
    private final int[] words = new int[ALL];
    private int wordCount;
    private final int[] wordLengths = new int[WORDS];

    // What is tried
    private final int[] tried = new int[ALL];
    private final int[] triedWords = new int[ALL];
    private int triedWordCount;
    private final int[] triedWordCounts = new int[WORDS];
    private final int[] triedWordLengths = new int[WORDS];

    // For each place the cheapest way to get there, for shape() for each length of the code before
    private final float[] cheapest = new float[(ALL + 1) * WAYS];
    private final int[] came = new int[(ALL + 1) * WAYS];
    private final float[] costs = new float[ALL * WAYS];
    private final int[] zeros = new int[ALL + 1];
    private final float[] wordCosts = new float[WORDS];

    /** How many bits the part takes, without those that follow its codes. */
    int bits() {
        return this.bits;
    }

    /** How long a code is, or 0 when there is none. */
    int length(int code) {
        return code < NEAR ? code < this.near ? this.lengths[code] : 0
                : code - NEAR < this.all - this.near ? this.lengths[this.near + code - NEAR] : 0;
    }

    /** Finds the shortest codes. @param counts how often each comes, from a place on */
    void find(int @NotNull [] counts, int from) {
        int near = NEAR;
        while (near > LENGTHS && counts[from + near - 1] == 0) {
            near--;
        }
        int far = FAR;
        while (far > 1 && counts[from + NEAR + far - 1] == 0) {
            far--;
        }
        this.near = near;
        this.all = near + far;
        System.arraycopy(counts, from, this.counts, 0, near);
        System.arraycopy(counts, from + NEAR, this.counts, near, far);
        this.counts[END] = 1;
        this.bits = Integer.MAX_VALUE;
        this.huffman.lengths(this.counts, 0, near, Huffman.LONGEST, this.tried);
        this.huffman.lengths(this.counts, near, far, Huffman.LONGEST, this.tried);
        keepIfBetter();
    }

    /** The same, and then looks for others with a shorter head. */
    void findWithHead(int @NotNull [] counts, int from, int rounds) {
        find(counts, from);
        float nearPrice = (float) (Arrays.stream(this.counts, 0, this.near).sum() / Math.log(2));
        float farPrice = (float) (Arrays.stream(this.counts, this.near, this.all).sum() / Math.log(2));
        int before = Integer.MAX_VALUE;
        for (int round = 0; round < rounds && this.bits < before; round++) {
            before = this.bits;
            float[] costs = wordCosts(this.wordLengths).clone();
            for (float price : PRICES) {
                shape(costs, nearPrice * price, farPrice * price);
                if (fill(0, this.near) && fill(this.near, this.all)) {
                    keepIfBetter();
                }
            }
        }
    }

    /** What each word of a head costs, with the bits after it. */
    private float @NotNull [] wordCosts(int @NotNull [] lengths) {
        for (int i = 0; i < WORDS; i++) {
            this.wordCosts[i] = (lengths[i] == 0 ? LONGEST_WORD : lengths[i]) + BITS_AFTER[i];
        }
        return this.wordCosts;
    }

    private void keepIfBetter() {
        int own = 0;
        for (int i = 0; i < this.all; i++) {
            own += this.counts[i] * this.tried[i];
        }
        Arrays.fill(this.triedWordLengths, 4);
        int before = Integer.MAX_VALUE;
        for (int round = 0; round < 3; round++) {
            findWords(wordCosts(this.triedWordLengths));
            this.huffman.lengths(this.triedWordCounts, 0, WORDS, LONGEST_WORD, this.triedWordLengths);
            int head = 14 + 3 * wordsInOrder(this.triedWordLengths);
            for (int i = 0; i < WORDS; i++) {
                head += this.triedWordCounts[i] * (this.triedWordLengths[i] + BITS_AFTER[i]);
            }
            if (head >= before) {
                return;
            }
            before = head;
            if (own + head < this.bits) {
                this.bits = own + head;
                System.arraycopy(this.tried, 0, this.lengths, 0, this.all);
                System.arraycopy(this.triedWords, 0, this.words, 0, this.triedWordCount);
                System.arraycopy(this.triedWordLengths, 0, this.wordLengths, 0, WORDS);
                this.wordCount = this.triedWordCount;
            }
        }
    }

    private static int wordsInOrder(int @NotNull [] lengths) {
        int count = WORDS;
        while (count > LEAST_ORDER && lengths[ORDER[count - 1]] == 0) {
            count--;
        }
        return count;
    }

    /** Finds the cheapest words that say the lengths which are tried. */
    private void findWords(float @NotNull [] costs) {
        float[] cheapest = this.cheapest;
        Arrays.fill(cheapest, 0, this.all + 1, Float.MAX_VALUE);
        cheapest[0] = 0;
        int end = 0;
        for (int i = 0; i < this.all; i++) {
            int length = this.tried[i];
            if (i == end) {
                while (end < this.all && this.tried[end] == length) {
                    end++;
                }
            }
            reach(i, 1, length, costs);
            if (length == 0) {
                int most = Math.min(MOST_MANY_ZEROS, end - i);
                for (int count = LEAST_AGAIN; count <= Math.min(MOST_ZEROS, most); count++) {
                    reach(i, count, ZEROS, costs);
                }
                if (most > MOST_ZEROS) {
                    reach(i, most, MANY_ZEROS, costs);
                }
            }
            if (i > 0 && this.tried[i - 1] == length) {
                for (int count = LEAST_AGAIN; count <= Math.min(MOST_AGAIN, end - i); count++) {
                    reach(i, count, AGAIN, costs);
                }
            }
        }
        Arrays.fill(this.triedWordCounts, 0);
        int size = 0;
        for (int i = this.all; i > 0; i -= this.came[i] / WORDS) {
            this.triedWords[size++] = this.came[i];
            this.triedWordCounts[this.came[i] % WORDS]++;
        }
        this.triedWordCount = size;
    }

    private void reach(int from, int count, int word, float @NotNull [] costs) {
        float cost = this.cheapest[from] + costs[word];
        if (cost < this.cheapest[from + count]) {
            this.cheapest[from + count] = cost;
            this.came[from + count] = count * WORDS + word;
        }
    }

    /**
     * Finds the lengths for which codes, head and room are cheapest together. The more room costs, the longer the codes get. Together
     * they may take somewhat too much of it or too little.
     */
    private void shape(float @NotNull [] words, float nearPrice, float farPrice) {
        price(nearPrice, farPrice);
        int all = this.all;
        float[] cheapest = this.cheapest;
        float[] costs = this.costs;
        Arrays.fill(cheapest, 0, (all + 1) * WAYS, Float.MAX_VALUE);
        cheapest[0] = 0;
        for (int i = 0; i < all; i++) {
            int row = i * WAYS;
            int before = cheapestIn(row);
            float least = cheapest[row + before];
            for (int length = 0; length < WAYS; length++) {
                float cost = least + words[length] + costs[row + length];
                if (cost < cheapest[row + WAYS + length]) {
                    cheapest[row + WAYS + length] = cost;
                    this.came[row + WAYS + length] = WAYS + before;
                }
            }
            for (int length = 0; length < WAYS && i > 0 && i + LEAST_AGAIN <= all; length++) {
                float cost = cheapest[row + length] + words[AGAIN] + costs[row + length] + costs[row + WAYS + length];
                for (int count = LEAST_AGAIN; count <= Math.min(MOST_AGAIN, all - i); count++) {
                    int to = row + count * WAYS + length;
                    cost += costs[to - WAYS];
                    if (cost < cheapest[to]) {
                        cheapest[to] = cost;
                        this.came[to] = count * WAYS + length;
                    }
                }
            }
            int most = Math.min(MOST_MANY_ZEROS, this.zeros[i]);
            for (int count = LEAST_AGAIN; count <= most; count = count == MOST_ZEROS ? Math.max(most, count + 1) : count + 1) {
                float cost = least + words[count > MOST_ZEROS ? MANY_ZEROS : ZEROS];
                int to = row + count * WAYS;
                if (cost < cheapest[to]) {
                    cheapest[to] = cost;
                    this.came[to] = count * WAYS + before;
                }
            }
        }
        int length = cheapestIn(all * WAYS);
        for (int i = all; i > 0; ) {
            int step = this.came[i * WAYS + length];
            for (int count = step / WAYS; count > 0; count--) {
                this.tried[--i] = length;
            }
            length = step % WAYS;
        }
    }

    private int cheapestIn(int row) {
        int best = 0;
        for (int i = 1; i < WAYS; i++) {
            best = this.cheapest[row + i] < this.cheapest[row + best] ? i : best;
        }
        return best;
    }

    /** What each length would cost for each code, and how many codes in a row never come. */
    private void price(float nearPrice, float farPrice) {
        int used = 0;
        this.zeros[this.all] = 0;
        for (int i = this.all - 1; i >= 0; i--) {
            int count = this.counts[i];
            used += i >= this.near && count > 0 ? 1 : 0;
            this.zeros[i] = count == 0 ? this.zeros[i + 1] + 1 : 0;
            float price = i < this.near ? nearPrice : farPrice;
            for (int length = 1; length < WAYS; length++) {
                this.costs[i * WAYS + length] = count * length + price / (1 << length);
            }
            this.costs[i * WAYS] = count > 0 ? NEVER : 0;
        }
        if (used < 2) {
            // Only a single distance may leave room
            for (int i = this.near; i < this.all; i++) {
                Arrays.fill(this.costs, i * WAYS, (i + 1) * WAYS, NEVER);
                this.costs[i * WAYS + (this.counts[i] > 0 ? 1 : 0)] = 0;
            }
        }
    }

    /** Makes codes longer or shorter until all room is taken and no more, as readers want it. Returns false when that fails. */
    private boolean fill(int from, int to) {
        int left = ROOM;
        int used = 0;
        for (int i = from; i < to; i++) {
            left -= this.tried[i] == 0 ? 0 : ROOM >> this.tried[i];
            used += this.tried[i] == 0 ? 0 : 1;
        }
        if (used < 2) {
            return from > 0;
        }
        while (left != 0) {
            int best = -1;
            float least = Float.MAX_VALUE;
            for (int i = from; i < to; i++) {
                int length = this.tried[i];
                if (left < 0 && length > 0 && length < Huffman.LONGEST) {
                    float cost = (this.counts[i] + 0.5f) / Math.min(ROOM >> length + 1, -left);
                    if (cost < least) {
                        least = cost;
                        best = i;
                    }
                } else if (left > 0 && length > 1 && ROOM >> length <= left) {
                    float cost = -(this.counts[i] + 0.01f) / (ROOM >> length);
                    if (cost < least) {
                        least = cost;
                        best = i;
                    }
                }
            }
            if (best < 0) {
                return false;
            }
            if (left < 0) {
                left += ROOM >> ++this.tried[best];
            } else {
                left -= ROOM >> this.tried[best]--;
            }
        }
        return true;
    }

    void writeHead(@NotNull BitWriter out) {
        int count = wordsInOrder(this.wordLengths);
        out.put(this.near - LENGTHS, 5);
        out.put(this.all - this.near - 1, 5);
        out.put(count - LEAST_ORDER, 4);
        for (int i = 0; i < count; i++) {
            out.put(this.wordLengths[ORDER[i]], 3);
        }
        int[] codes = Huffman.codes(this.wordLengths, 0, WORDS);
        // They were found from the last to the first
        for (int i = this.wordCount - 1; i >= 0; i--) {
            int word = this.words[i] % WORDS;
            out.put(codes[word], this.wordLengths[word]);
            out.put(this.words[i] / WORDS - (word == MANY_ZEROS ? MOST_ZEROS + 1 : word < AGAIN ? 1 : LEAST_AGAIN), BITS_AFTER[word]);
        }
    }

    /** The bits of all codes, distances from {@link #NEAR} on. */
    int @NotNull [] codes() {
        int[] codes = Arrays.copyOf(Huffman.codes(this.lengths, 0, this.near), ALL);
        int[] far = Huffman.codes(this.lengths, this.near, this.all - this.near);
        System.arraycopy(far, 0, codes, NEAR, far.length);
        return codes;
    }
}
