package com.minecraftcitiesnetwork.prettymap.store;

import com.minecraftcitiesnetwork.prettymap.city.Floating;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class GroundPieceTest {

    private static final int SPOTS = GroundPiece.SPOTS;

    private final GroundPiece piece = new GroundPiece();
    /** What should float where. */
    private final Map<Integer, Long> wanted = new HashMap<>();

    private void set(int spot, long floating) {
        Long before = floating == 0 ? this.wanted.remove(spot) : this.wanted.put(spot, floating);
        boolean isOther = floating != (before == null ? 0 : before);
        Assertions.assertEquals(isOther, this.piece.set(spot, 100, 0x123456, floating));
    }

    private void compareAll() throws IOException {
        ByteBuffer content = this.piece.content();
        GroundPiece again = GroundPiece.of(content);
        Assertions.assertEquals(content, again.content());
        for (int spot = 0; spot < SPOTS; spot++) {
            for (GroundPiece each : new GroundPiece[] {this.piece, again}) {
                Assertions.assertEquals(this.wanted.getOrDefault(spot, 0L), each.floating(spot));
                Assertions.assertEquals(100, each.height(spot));
                Assertions.assertEquals(0x123456, each.colour(spot));
            }
        }
    }

    @Test
    void whatFloatsComesAndGoesInAnyOrder() throws IOException {
        Random random = new Random(7);
        for (int spot = 0; spot < SPOTS; spot++) {
            this.piece.set(spot, 100, 0x123456, 0);
        }
        compareAll();
        // More and more, then all of it full, then less and less
        for (int chance : new int[] {90, 90, 100, 50, 10}) {
            for (int i = 0; i < SPOTS; i++) {
                set(random.nextInt(SPOTS), random.nextInt(100) < chance ? Floating.of(2 + random.nextInt(500), 1 + random.nextInt(500), random.nextInt(1 << 24)) : 0);
            }
            compareAll();
        }
        for (int spot = 0; spot < SPOTS; spot++) {
            set(spot, Floating.of(300, 200, spot));
        }
        compareAll();
        for (int spot = 0; spot < SPOTS; spot++) {
            set(spot, 0);
        }
        compareAll();
    }

    @Test
    void withoutLandThereIsNothing() {
        Assertions.assertNull(this.piece.content());
        Assertions.assertFalse(this.piece.set(80, 0, 5, Floating.of(20, 10, 5)), "as before");
        // Only in the row around it
        Assertions.assertTrue(this.piece.set(5, 300, 5, 0));
        Assertions.assertNull(this.piece.content());
        Assertions.assertTrue(this.piece.set(80, 300, 5, Floating.of(20, 10, 5)));
        Assertions.assertNotNull(this.piece.content());
        Assertions.assertTrue(this.piece.set(80, 0, 5, Floating.of(20, 10, 5)));
        Assertions.assertEquals(0, this.piece.colour(80));
        Assertions.assertEquals(0, this.piece.floating(80));
        Assertions.assertNull(this.piece.content());
    }

    @Test
    void aBrokenPieceIsNoLand() {
        for (int size : new int[] {1, 5 * SPOTS - 1, 5 * SPOTS + 8}) {
            Assertions.assertThrows(IOException.class, () -> GroundPiece.of(ByteBuffer.allocate(size)));
        }
        byte[] beside = new byte[5 * SPOTS + 9];
        beside[5 * SPOTS] = (byte) 255;
        beside[5 * SPOTS + 1] = (byte) 255;
        Assertions.assertThrows(IOException.class, () -> GroundPiece.of(ByteBuffer.wrap(beside)), "something that floats beside the piece");
    }
}
