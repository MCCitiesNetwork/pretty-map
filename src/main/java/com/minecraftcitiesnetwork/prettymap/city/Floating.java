package com.minecraftcitiesnetwork.prettymap.city;

/**
 * Something with much air below it, such as a plane, in one number: it would look like a tower if it were drawn as part of
 * the land. 0 is nothing.
 */
public final class Floating {

    private static final int HEIGHT = 12;
    private static final int COLOUR = 24;

    private Floating() {
    }

    /** @param top the height above the bottom of the world where it ends, and {@code bottom} where it begins */
    public static long of(int top, int bottom, int colour) {
        return top == 0 ? 0 : (long) top << HEIGHT + COLOUR | (long) bottom << COLOUR | colour & 0xffffff;
    }

    public static int top(long floating) {
        return (int) (floating >>> HEIGHT + COLOUR);
    }

    public static int bottom(long floating) {
        return (int) (floating >>> COLOUR) & (1 << HEIGHT) - 1;
    }

    public static int colour(long floating) {
        return (int) floating & 0xffffff;
    }

    /** Four in a square as one: there only when two of them are, as with heights. A single rope below it does not count. */
    public static long half(long a, long b, long c, long d) {
        if ((a | b | c | d) == 0) {
            // Nearly everywhere
            return 0;
        }
        int tops = 0;
        int highest = 0;
        int second = 0;
        int lowest = Integer.MAX_VALUE;
        int bottom = Integer.MAX_VALUE;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (long one : new long[] {a, b, c, d}) {
            if (one == 0) {
                continue;
            }
            tops++;
            int top = top(one);
            second = Math.max(second, Math.min(top, highest));
            highest = Math.max(highest, top);
            bottom = Math.min(bottom, Math.max(bottom(one), lowest));
            lowest = Math.min(lowest, bottom(one));
            red += colour(one) >> 16;
            green += colour(one) >> 8 & 255;
            blue += colour(one) & 255;
        }
        return tops < 2 ? 0 : of(second, Math.min(bottom, second - 1), red / tops << 16 | green / tops << 8 | blue / tops);
    }
}
