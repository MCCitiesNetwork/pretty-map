package com.minecraftcitiesnetwork.prettymap.city;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PropTest {

    @Test
    void theNameOfAPictureFitsIntoNumbersThatStayExact() {
        // As maps.test.js has it
        Prop map = Prop.map(0x1fffffffL << 35 | 0x2cdefL << 17 | 0x10001, 1, 2, 3, new float[] {0, -1, 0, 1, 0, 0, 0, 0, 1}, true);
        Assertions.assertEquals(-1 >>> 1, map.model());
        Assertions.assertArrayEquals(new float[] {3, 0, 1, 0x2cdef, 0x10001, 0, 0, 0, 0}, map.turn());
        Assertions.assertFalse(map.isPartOfBlock());
        Assertions.assertTrue(new Prop(Prop.banner(5), 1, 2, 3, new float[Prop.TURN]).isPartOfBlock());
        Assertions.assertTrue(new Prop(Prop.head(5), 1, 2, 3, new float[Prop.TURN]).isPartOfBlock());
        Assertions.assertEquals(3 << 29, Prop.map(1, 1, 2, 3, new float[] {1, 0, 0, 0, 1, 0, 0, 0, 1}, false).model());
    }
}
