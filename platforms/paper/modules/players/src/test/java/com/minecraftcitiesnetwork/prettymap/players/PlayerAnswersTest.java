package com.minecraftcitiesnetwork.prettymap.players;

import com.google.gson.JsonElement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class PlayerAnswersTest {

    private static final UUID A = new UUID(0, 1);

    private final PlayerAnswers answers = new PlayerAnswers();

    @Test
    void nobodyIsLookedForUntilSomebodyAsks() throws Exception {
        Assertions.assertFalse(this.answers.isAsked());
        this.answers.tell(List.of(Spot.of(A, "Old", "", 1, 64, 0, 0, Doing.ON_FOOT)), List.of());
        CompletableFuture<JsonElement> one = this.answers.ask();
        CompletableFuture<JsonElement> other = this.answers.ask();
        Assertions.assertTrue(this.answers.isAsked());
        Assertions.assertFalse(one.isDone());
        this.answers.tell(List.of(Spot.of(A, "Ann", "0a1b", 1.25, 64, -3.2, -90, Doing.ON_FOOT)), List.of());
        String expected = "[{\"id\":\"" + A + "\",\"name\":\"Ann\",\"x\":1.3,\"y\":64.0,\"z\":-3.2,\"turn\":270,"
                + "\"doing\":\"on-foot\",\"face\":\"data/parts/players/0a1b.png\"}]";
        Assertions.assertEquals(expected, one.get(5, TimeUnit.SECONDS).toString());
        Assertions.assertEquals(expected, other.get(5, TimeUnit.SECONDS).toString());
        Assertions.assertFalse(this.answers.isAsked(), "one look is enough");
    }

    @Test
    void ofWhoWantsOnlyAPinNothingElseIsTold() throws Exception {
        CompletableFuture<JsonElement> asked = this.answers.ask();
        this.answers.tell(List.of(Spot.pin(A, "Ann", null, 1, 71, -3)), List.of());
        Assertions.assertEquals("[{\"id\":\"" + A + "\",\"name\":\"Ann\",\"x\":1.0,\"y\":71.0,\"z\":-3.0}]",
                asked.get(5, TimeUnit.SECONDS).toString());
    }

    /** What stands here once has to stay, as websites count on it. */
    @Test
    void whatSomebodyRidesIsToldWithoutHowItHoldsItself() throws Exception {
        for (String kind : List.of("camel", "sitting-camel")) {
            CompletableFuture<JsonElement> asked = this.answers.ask();
            this.answers.tell(List.of(Spot.of(A, "Ann", null, 1, 64, 0, 0, Doing.RIDING)),
                    List.of(new Mount(7, kind, "camel-camel", 10, 640, 0, 0, 0, List.of(new Mount.Rider(A, 0)))));
            Assertions.assertTrue(asked.get(5, TimeUnit.SECONDS).toString().endsWith("\"doing\":\"riding\",\"mount\":\"camel\"}]"));
        }
    }

    /** Websites know only the first words for what somebody is doing. */
    @Test
    void whoSneaksIsStillOnFoot() throws Exception {
        CompletableFuture<JsonElement> asked = this.answers.ask();
        this.answers.tell(List.of(Spot.of(A, "Ann", null, 1, 64, 0, 0, Doing.SNEAKING)), List.of());
        Assertions.assertTrue(asked.get(5, TimeUnit.SECONDS).toString().endsWith("\"doing\":\"on-foot\",\"pose\":\"sneaking\"}]"));
    }

    /** The main thread tells, and must not write anything down itself. */
    @Test
    void theAnswerIsWrittenOnAnotherThread() throws Exception {
        CompletableFuture<Thread> writer = this.answers.ask().thenApply(json -> Thread.currentThread());
        this.answers.tell(List.of(), List.of());
        Assertions.assertNotSame(Thread.currentThread(), writer.get(5, TimeUnit.SECONDS));
    }
}
