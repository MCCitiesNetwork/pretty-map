package com.minecraftcitiesnetwork.prettymap.shape;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/**
 * How an item looks when it is shown in the world.
 *
 * @param item   which description of the resource pack it has: the item's {@code item_model}
 * @param place  how it is held, which its model may turn and size it for: one of the names in {@code display}, or
 *               {@code none}
 * @param number its custom model data, or 0
 * @param dye    its colour, also of the liquid in a bottle, or -1 when it has none of its own
 */
public record ItemLook(@NotNull String item, @NotNull String place, float number, int dye) {

    /** What no item begins with. */
    public static final String BLOCK = "#block:";
    static final String PAINTING = "#painting:";
    /** No item has this name. */
    private static final String LOST = "#lost";
    private static final String NOT_HELD = "none";

    public ItemLook(@NotNull String item, @NotNull String place, float number, int dye) {
        this.item = item;
        this.place = place.toLowerCase(Locale.ROOT);
        this.number = number;
        this.dye = dye < 0 ? -1 : dye & 0xffffff;
    }

    /** A block as a display or a frame shows it. Older versions of the map find no item of that name, and show nothing. @param state its name and properties, as chunks have them */
    public static @NotNull ItemLook block(@NotNull String state) {
        return new ItemLook(BLOCK + state, NOT_HELD, 0, -1);
    }

    /** @param asset the name of its picture. @param wide in blocks, as {@code high} */
    public static @NotNull ItemLook painting(@NotNull String asset, int wide, int high) {
        return new ItemLook(PAINTING + wide + ":" + high + ":" + asset, NOT_HELD, 0, -1);
    }

    /** Not a block or a painting. */
    boolean isItem() {
        return !this.item.startsWith(BLOCK) && !this.item.startsWith(PAINTING);
    }

    /** All of it in one line. The map keeps these on disk. */
    @Override
    public @NotNull String toString() {
        return this.item + " " + this.place + " " + this.number + " " + this.dye;
    }

    /** A line from the disk, where anything may have happened to it. One that nobody can read is of an item that nobody knows. */
    static @NotNull ItemLook readKnown(@NotNull String line) {
        try {
            return read(line);
        } catch (RuntimeException ex) {
            return new ItemLook(LOST, NOT_HELD, 0, -1);
        }
    }

    static @NotNull ItemLook read(@NotNull String line) {
        String[] parts = line.split(" ");
        return new ItemLook(parts[0], parts[1], Float.parseFloat(parts[2]), Integer.parseInt(parts[3]));
    }
}
