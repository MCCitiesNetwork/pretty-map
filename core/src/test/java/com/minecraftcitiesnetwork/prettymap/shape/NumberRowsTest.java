package com.minecraftcitiesnetwork.prettymap.shape;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class NumberRowsTest {

    private final NumberRows rows = new NumberRows(2);

    @Test
    void rowsGrowAfterTheyWereWritten() {
        this.rows.add(0, 1);
        this.rows.add(1, 7);
        Assertions.assertEquals("[1]", text(0));
        this.rows.add(0, .0625);
        this.rows.add(0, -3);
        Assertions.assertEquals("[1,0.0625,-3]", text(0));
        Assertions.assertEquals("[7]", text(1));
    }

    @Test
    void anEmptyRowIsAnEmptyList() {
        Assertions.assertEquals("[]", text(0));
    }

    private String text(int row) {
        return this.rows.write(row, new StringBuilder()).toString();
    }
}
