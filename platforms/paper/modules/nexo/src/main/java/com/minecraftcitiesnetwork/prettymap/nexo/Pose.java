package com.minecraftcitiesnetwork.prettymap.nexo;

import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** How something is moved, turned, sized and turned once more, as Minecraft has it for displays. */
record Pose(@NotNull Vector3fc move, @NotNull Quaternionfc left, @NotNull Vector3fc size, @NotNull Quaternionfc right) {

    static final Pose NONE = new Pose(new Vector3f(), new Quaternionf(), new Vector3f(1), new Quaternionf());

    /** Takes each part from the other pose where this one has nothing of its own. */
    @NotNull Pose or(@NotNull Pose other) {
        return new Pose(this.move.equals(NONE.move) ? other.move : this.move,
                this.left.equals(NONE.left) ? other.left : this.left,
                this.size.equals(NONE.size) ? other.size : this.size,
                this.right.equals(NONE.right) ? other.right : this.right);
    }
}
