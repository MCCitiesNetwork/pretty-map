package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.build.Props;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class LookTest {

    private static final double CLOSE = 1e-5;
    private static final Piece.Values NOTHING = new Piece.Values(new byte[0]);

    @Test
    void itTurnsWithTheEntity() {
        // A yaw of 90 degrees looks west. What is moved ahead then lies in the west
        Props.Placed placed = new Look("chair", "a", new Vector3f(0, .5f, 1), Pose.NONE)
                .place(new Piece(10, 64, 20, 90, 0, Pose.NONE, NOTHING));
        Assertions.assertEquals(9, placed.x(), CLOSE);
        Assertions.assertEquals(64.5, placed.y(), CLOSE);
        Assertions.assertEquals(20, placed.z(), CLOSE);
        // Its south is the west of the world
        Assertions.assertEquals(-1, placed.turn().get(6), CLOSE);
        Assertions.assertEquals(0, placed.turn().get(8), CLOSE);
    }

    @Test
    void theEntityComesBeforeTheSettings() {
        Pose settings = new Pose(new Vector3f(0, 1, 0), new Quaternionf(), new Vector3f(2), new Quaternionf());
        Pose own = new Pose(new Vector3f(), new Quaternionf(), new Vector3f(3, 1, 1), new Quaternionf());
        Props.Placed placed = new Look("chair", "a", null, settings).place(new Piece(0, 0, 0, 0, 0, own, NOTHING));
        Assertions.assertEquals(1, placed.y(), CLOSE);
        Assertions.assertEquals(3, placed.turn().get(0), CLOSE);
        Assertions.assertEquals(1, placed.turn().get(4), CLOSE);
    }
}
