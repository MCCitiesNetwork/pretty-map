package com.minecraftcitiesnetwork.prettymap.city;

import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the air of a patch that is under the open sky although something wide floats above it. Daylight goes only so far under
 * a roof, or all caves would be drawn, so the middle below a large ship would be as dark and closed as a cave.
 *
 * <p>Only whole sections of nothing but air count, with something above and below them in their chunk. Such a section is open when
 * one gets from it to the sky beside the ship through others like it. From a hall with walls one does not, nor through a door.
 * All of that is a matter of one number for each chunk, so it can look at the whole patch and its surroundings each time.
 */
final class OpenAir {

    private static final int WIDE = PatchBuilder.WIDE / 16;
    /** The chunks along each side that the patch beside knows as well. */
    private static final int SHARED = 2 * PatchBuilder.MARGIN / 16;
    private static final Box ALL = new Box(0, 0, WIDE, WIDE);
    private static final List<Box> SIDES = List.of(new Box(0, 0, SHARED, WIDE), new Box(WIDE - SHARED, 0, SHARED, WIDE),
            new Box(0, 0, WIDE, SHARED), new Box(0, WIDE - SHARED, WIDE, SHARED));

    // Row by row, a chunk each. The lowest bit is the lowest section of the world
    /** The sections with anything but air in them. */
    private final int[] taken = new int[WIDE * WIDE];
    private int[] open = new int[WIDE * WIDE];

    /** Notes which sections of a chunk have anything but air in them. */
    void put(int chunkX, int chunkZ, int taken) {
        this.taken[chunkZ * WIDE + chunkX] = taken;
    }

    /** The sections of a chunk that are open below something else. None outside of the patch and its surroundings. */
    int at(int chunkX, int chunkZ) {
        return chunkX < 0 || chunkZ < 0 || chunkX >= WIDE || chunkZ >= WIDE ? 0 : this.open[chunkZ * WIDE + chunkX];
    }

    /** Looks again after {@link #put}. Returns the chunks in which something else is open now, which may be far away from the change. */
    @NotNull List<Box> find(@NotNull WorldKind kind) {
        int[] air = new int[this.taken.length];
        int[] sky = new int[this.taken.length];
        boolean isAny = false;
        for (int i = 0; i < air.length && kind != WorldKind.ROOFED; i++) {
            int all = this.taken[i];
            if (all == 0) {
                // The land may only not be there yet
                sky[i] = kind == WorldKind.FLOATING ? -1 : 0;
                continue;
            }
            int below = Integer.lowestOneBit(all) - 1;
            int above = -Integer.highestOneBit(all) << 1;
            air[i] = ~(all | below | above);
            sky[i] = kind == WorldKind.FLOATING ? above | below : above;
            isAny |= air[i] != 0;
        }
        int[] found = new int[air.length];
        if (isAny) {
            flood(ALL, air, sky, found);
            for (Box side : SIDES) {
                // Both patches have to say the same of what lies at their edge, or one sees through the ground there. So only what
                // both know counts
                int[] known = new int[air.length];
                flood(side, air, sky, known);
                for (int i = 0; i < side.columns(); i++) {
                    int at = (side.z() + i / side.wide()) * WIDE + side.x() + i % side.wide();
                    found[at] &= known[at];
                }
            }
        }
        List<Box> changed = new ArrayList<>();
        for (int i = 0; i < found.length; i++) {
            if (found[i] != this.open[i]) {
                changed.add(new Box(i % WIDE * 16, i / WIDE * 16, 16, 16));
            }
        }
        this.open = found;
        return changed;
    }

    /** Goes from the sky through all the air that one gets to without leaving the box. What lies beyond it counts as a wall. */
    private static void flood(@NotNull Box box, int @NotNull [] air, int @NotNull [] sky, int @NotNull [] found) {
        boolean isAny = true;
        while (isAny) {
            isAny = false;
            for (int z = box.z(); z < box.endZ(); z++) {
                for (int x = box.x(); x < box.endX(); x++) {
                    int i = z * WIDE + x;
                    if (air[i] == found[i]) {
                        continue;
                    }
                    int more = found[i];
                    more |= x > box.x() ? sky[i - 1] | found[i - 1] : 0;
                    more |= x < box.endX() - 1 ? sky[i + 1] | found[i + 1] : 0;
                    more |= z > box.z() ? sky[i - WIDE] | found[i - WIDE] : 0;
                    more |= z < box.endZ() - 1 ? sky[i + WIDE] | found[i + WIDE] : 0;
                    more &= air[i];
                    // Up and down as well
                    for (int last = 0; last != more;) {
                        last = more;
                        more |= air[i] & (more << 1 | more >>> 1);
                    }
                    isAny |= more != found[i];
                    found[i] = more;
                }
            }
        }
    }
}
