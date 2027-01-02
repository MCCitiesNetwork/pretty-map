package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/** Rows of numbers as JSON. Rows only grow, so a number becomes text once, however often they are written. */
final class NumberRows {

    private final StringBuilder[] rows;

    NumberRows(int count) {
        this.rows = new StringBuilder[count];
        for (int i = 0; i < count; i++) {
            this.rows[i] = new StringBuilder();
        }
    }

    void add(int row, double number) {
        StringBuilder text = this.rows[row];
        if (!text.isEmpty()) {
            text.append(',');
        }
        if (number == Math.rint(number)) {
            text.append((int) number);
        } else {
            text.append(number);
        }
    }

    @NotNull StringBuilder write(int row, @NotNull StringBuilder out) {
        return out.append('[').append(this.rows[row]).append(']');
    }
}
