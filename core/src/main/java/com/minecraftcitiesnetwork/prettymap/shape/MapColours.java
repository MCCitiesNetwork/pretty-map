package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/** The colours that maps can have in the game, by their numbers. */
public final class MapColours {

    /** Red, green, blue and how much covers what is behind it, for each of 256 numbers. */
    public static final int BYTES = 256 * 4;
    /** Of the first four numbers nothing is drawn. */
    private static final int CLEAR = 4;
    private static final int FULL = 255;
    /** Each colour comes in four shades: flat, higher and lower land, and one that only pictures use. */
    private static final int[] SHADES = {180, 220, 255, 135};
    private static final int[] COLOURS = {
        0x000000, 0x7fb238, 0xf7e9a3, 0xc7c7c7, 0xff0000, 0xa0a0ff, 0xa7a7a7, 0x007c00, 0xffffff, 0xa4a8b8, 0x976d4d, 0x707070, 0x4040ff, 0x8f7748, 0xfffcf5, 0xd87f33,
        0xb24cd8, 0x6699d8, 0xe5e533, 0x7fcc19, 0xf27fa5, 0x4c4c4c, 0x999999, 0x4c7f99, 0x7f3fb2, 0x334cb2, 0x664c33, 0x667f33, 0x993333, 0x191919, 0xfaee4d, 0x5cdbd5,
        0x4a80ff, 0x00d93a, 0x815631, 0x700200, 0xd1b1a1, 0x9f5224, 0x95576c, 0x706c8a, 0xba8524, 0x677535, 0xa04d4e, 0x392923, 0x876b62, 0x575c5c, 0x7a4958, 0x4c3e5c,
        0x4c3223, 0x4c522a, 0x8e3c2e, 0x251610, 0xbd3031, 0x943f61, 0x5c191d, 0x167e86, 0x3a8e8c, 0x562c3e, 0x14b485, 0x646464, 0xd8af93, 0x7fa796};

    private MapColours() {
    }

    /** All of them one after the other. Numbers that the game does not have are clear. */
    public static byte @NotNull [] all() {
        byte[] all = new byte[BYTES];
        for (int number = CLEAR; number < COLOURS.length * SHADES.length; number++) {
            int colour = COLOURS[number / SHADES.length];
            int shade = SHADES[number % SHADES.length];
            for (int part = 0; part < 3; part++) {
                all[number * 4 + part] = (byte) ((colour >> 16 - part * 8 & FULL) * shade / FULL);
            }
            all[number * 4 + 3] = (byte) FULL;
        }
        return all;
    }
}
