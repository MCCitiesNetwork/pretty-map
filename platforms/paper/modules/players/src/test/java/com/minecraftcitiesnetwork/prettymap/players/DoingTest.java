package com.minecraftcitiesnetwork.prettymap.players;

import java.util.List;
import org.bukkit.entity.Pose;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DoingTest {

    @Test
    void whoDoesNothingElseIsOnFoot() {
        Assertions.assertEquals(Doing.ON_FOOT, Doing.of(false, false, false, false, Pose.STANDING));
    }

    @Test
    void eachIsRecognised() {
        Assertions.assertEquals(Doing.RIDING, Doing.of(true, false, false, false, Pose.STANDING));
        Assertions.assertEquals(Doing.GLIDING, Doing.of(false, true, false, false, Pose.FALL_FLYING));
        Assertions.assertEquals(Doing.FLYING, Doing.of(false, false, true, false, Pose.STANDING));
    }

    @Test
    void aSeatComesFirstAsTheGameShowsItSo() {
        Assertions.assertEquals(Doing.RIDING, Doing.of(true, true, true, false, Pose.SNEAKING));
        Assertions.assertEquals(Doing.GLIDING, Doing.of(false, true, true, false, Pose.FALL_FLYING));
    }

    @Test
    void whoSneaksSwimsOrSleepsHasAPoseOfTheirOwn() {
        Assertions.assertEquals(Doing.SNEAKING, Doing.of(false, false, false, false, Pose.SNEAKING));
        Assertions.assertEquals(Doing.FLYING, Doing.of(false, false, true, false, Pose.SNEAKING), "that is only how one goes down");
        Assertions.assertEquals(Doing.SWIMMING, Doing.of(false, false, false, true, Pose.SWIMMING));
        Assertions.assertEquals(Doing.CRAWLING, Doing.of(false, false, false, false, Pose.SWIMMING));
        Assertions.assertEquals(Doing.SLEEPING, Doing.of(false, false, false, false, Pose.SLEEPING));
    }

    @Test
    void theNumbersAreThoseThatThePageKnows() {
        // poses.js has them in this order
        Assertions.assertEquals(List.of(Doing.ON_FOOT, Doing.FLYING, Doing.GLIDING, Doing.RIDING, Doing.UNTOLD,
                        Doing.SNEAKING, Doing.SWIMMING, Doing.SLEEPING, Doing.CRAWLING),
                List.of(Doing.values()));
    }
}
