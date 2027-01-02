package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.build.Props;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * How a piece of furniture looks, wherever it stands.
 *
 * @param kind   its name in Nexo
 * @param item   its model, as the map names those
 * @param offset how far it was moved when it was placed, or null when nobody noted that
 * @param pose   what Nexo's settings say about it
 */
record Look(@NotNull String kind, @NotNull String item, @Nullable Vector3fc offset, @NotNull Pose pose) {

    /** Works out where the model goes, in the same way as Nexo tells it to players and the game draws it for them. */
    @NotNull Props.Placed place(@NotNull Piece piece) {
        Pose all = piece.own().or(this.pose);
        Vector3f move = this.offset == null ? new Vector3f(all.move()) : new Vector3f(this.offset).add(this.pose.move());
        Matrix3f turn = new Matrix3f().rotateY((float) Math.toRadians(-piece.yaw())).rotateX((float) Math.toRadians(piece.pitch()));
        turn.transform(move);
        turn.rotate(all.left()).scale(all.size()).rotate(all.right());
        List<Float> numbers = new ArrayList<>();
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                numbers.add(turn.get(column, row));
            }
        }
        return new Props.Placed(this.item, piece.x() + move.x, piece.y() + move.y, piece.z() + move.z, List.copyOf(numbers));
    }
}
