package com.minecraftcitiesnetwork.prettymap.city;

import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Random;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

@Execution(ExecutionMode.CONCURRENT)
class PropWriterTest {

    private static final float[] TURN = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    private static final int RECORD = 56;

    private final RandomWorld world = new RandomWorld(new Random(1), new ChunkPlace(-2, -2), new ChunkPlace(17, 17));

    private @Nullable ByteBuffer first(@NotNull Prop... props) {
        RandomWorld.KnownLooks looks = new RandomWorld.KnownLooks();
        PatchView view = new PatchView(0, 0, Sight.of(WorldKind.LAND), null);
        new PatchBuilder(looks).build(view, this.world);
        List<Piece> pieces = new PropWriter(looks).write(view, List.of(props), List.of(), new long[0]);
        Assertions.assertEquals(16, pieces.size());
        return pieces.getFirst().content();
    }

    /** Leaves nothing but flat ground up to a height, counted from the bottom of the world. */
    private void flatten() {
        this.world.fill(-32, 0, -32, 287, 40, 287, 1);
        this.world.fill(-32, 41, -32, 287, 383, 287, 0);
    }

    @Test
    void onlyWhatCanBeSeenIsWrittenDown() {
        flatten();
        Prop above = new Prop(3, 10.5, -22.5, 20.25, TURN);
        ByteBuffer out = first(above, new Prop(4, 10.5, -40.5, 20.5, TURN));
        Assertions.assertNotNull(out);
        Assertions.assertEquals(8 + RECORD, out.limit());
        Assertions.assertEquals(1, out.getInt(0));
        Assertions.assertEquals(0, out.getInt(4));
        Assertions.assertEquals(10.5f, out.getFloat(8));
        Assertions.assertEquals(41.5f, out.getFloat(12));
        Assertions.assertEquals(20.25f, out.getFloat(16));
        Assertions.assertEquals(3, out.getInt(8 + 48));
        Assertions.assertEquals(1f, out.getFloat(8 + 52));
    }

    @Test
    void aRoofThrowsShade() {
        flatten();
        this.world.fill(8, 50, 8, 30, 50, 30, 1);
        ByteBuffer out = first(new Prop(3, 18.5, -22.5, 18.5, TURN));
        Assertions.assertNotNull(out);
        Assertions.assertEquals(0f, out.getFloat(8 + 52));
    }

    @Test
    void whatSinksIntoTheFloorIsSeenAllTheSame() {
        flatten();
        ByteBuffer out = first(new Prop(3, -.2, -23.1, 18.5, TURN));
        Assertions.assertNotNull(out);
        Assertions.assertEquals(1f, out.getFloat(8 + 52));
        Assertions.assertEquals(-.2f, out.getFloat(8));
    }

    @Test
    void signsComeInTheSameOrderHoweverTheyWereFound() {
        flatten();
        RandomWorld.KnownLooks looks = new RandomWorld.KnownLooks();
        PatchView view = new PatchView(0, 0, Sight.of(WorldKind.LAND), null);
        new PatchBuilder(looks).build(view, this.world);
        List<PropWriter.Sign> signs = List.of(new PropWriter.Sign(20, -22, 3, 1, 0), new PropWriter.Sign(5, -22, 4, 2, 8), new PropWriter.Sign(4, -22, 4, 3, 16), new PropWriter.Sign(5, -23, 9, 4, 24));
        ByteBuffer first = new PropWriter(looks).write(view, List.of(), signs, new long[16]).getFirst().content();
        Assertions.assertNotNull(first);
        Assertions.assertEquals(first, new PropWriter(looks).write(view, List.of(), signs.reversed(), new long[16]).getFirst().content());
        Assertions.assertEquals(List.of(4, 3, 2, 1), SeenSigns.read(first).all().stream().map(SeenSigns.Sign::stand).toList(), "those of a chunk together, from below");
    }

    @Test
    void noPropsNoPiece() {
        flatten();
        Assertions.assertNull(first());
    }
}
