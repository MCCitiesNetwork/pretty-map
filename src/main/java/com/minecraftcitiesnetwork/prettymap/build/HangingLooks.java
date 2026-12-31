package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.Standing;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3dc;
import org.joml.Vector3f;

/** Works out how paintings and item frames hang, in the way the game draws them. */
public final class HangingLooks {

    /** How items are held in frames. */
    public static final String HELD = "fixed";
    private static final String MAP = "minecraft:filled_map";
    /** The sides that something can look to, by their numbers in the game. */
    private static final int DOWN = 0;
    private static final int UP = 1;
    private static final int[] YAWS = {0, 0, 180, 0, 90, 270};
    /** How far from the middle of its block an item hangs in a frame, and in one that nobody sees. */
    private static final float IN_FRAME = .4375f;
    private static final float ON_WALL = .5f;

    private HangingLooks() {
    }

    /** How the map names a painting, for {@link LiveChunks#paintings}. @param asset the name of its picture */
    public static @NotNull String modelOf(@NotNull String asset, int wide, int high) {
        return ItemLook.painting(asset, wide, high).toString();
    }

    /** @param painting what {@link #modelOf} says, or null for one that is not known */
    public static @NotNull List<BlockDetail> painting(@NotNull Vector3dc at, float yaw, @Nullable String painting) {
        return painting == null ? List.of() : listOf(Standing.detail(BlockDetail.PAINTING, painting, at, at.x(), at.y(), at.z(),
                new Matrix3f().rotateY((float) Math.toRadians(180 - yaw))));
    }

    /**
     * A frame and what is in it.
     *
     * @param frame    the name of its block, or null when it is invisible
     * @param side     where it looks to, as the game numbers sides
     * @param eighths  how far its item is turned
     * @param item     null for none
     */
    public static @NotNull List<BlockDetail> frame(@NotNull Vector3dc at, @Nullable String frame, int side, int eighths, @Nullable ItemLook item) {
        if (side < 0 || side >= YAWS.length) {
            return List.of();
        }
        Matrix3f turn = side == DOWN || side == UP ? new Matrix3f().rotateX((float) Math.toRadians(side == UP ? -90 : 90)).rotateY((float) Math.PI)
                : new Matrix3f().rotateY((float) Math.toRadians(180 - YAWS[side]));
        double x = Math.floor(at.x()) + .5;
        double y = Math.floor(at.y()) + .5;
        double z = Math.floor(at.z()) + .5;
        boolean isMap = item != null && item.item().equals(MAP);
        // Which land a map shows is not on this one
        BlockDetail back = frame == null ? null
                : Standing.detail(BlockDetail.FRAME, ItemLook.block(frame + "[map=" + isMap + "]").toString(), at, x, y, z, turn);
        if (item == null || isMap) {
            return listOf(back);
        }
        Vector3f out = turn.transform(new Vector3f(0, 0, frame == null ? ON_WALL : IN_FRAME));
        // Whatever stands freely shows its back to the way it looks, and this does not
        turn.rotateZ((float) Math.toRadians(45 * eighths)).scale(.5f).rotateY((float) Math.PI);
        return listOf(back, Standing.detail(BlockDetail.FRAME, item.toString(), at, x + out.x, y + out.y, z + out.z, turn));
    }

    private static @NotNull List<BlockDetail> listOf(@Nullable BlockDetail... details) {
        return Stream.of(details).filter(Objects::nonNull).toList();
    }
}
