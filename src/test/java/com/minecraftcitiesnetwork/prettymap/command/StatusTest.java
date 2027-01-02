package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.build.Progress;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StatusTest {

    private static @NotNull Progress.World world(int all, int left, int broken) {
        return new Progress.World("a", all, left, broken, true);
    }

    private static @NotNull String drawing(int left, long millisLeft, int percent, boolean isPaused, boolean isWaiting, boolean isInTrouble) {
        return Status.drawing(new Status.Drawing(false, isPaused, isWaiting, isInTrouble, true, 2, 0,
                new Progress(List.of(world(1000, left, 0), world(10, 0, 0)), millisLeft), percent, 45));
    }

    @Test
    void itSaysHowLongTheRestTakesAndWhatLimitsIt() {
        Assertions.assertEquals("about 25 minutes left, using up to 50% of one core (core-percent)", drawing(400, 1_500_000, 50, false, false, false));
        Assertions.assertEquals("less than a minute left, using up to 10 cores (core-percent)", drawing(400, 20_000, 1000, false, false, false));
        Assertions.assertEquals("about 3 hours left, using up to 2.5 cores (core-percent)", drawing(400, 10_000_000, 250, false, false, false));
        Assertions.assertEquals("about 5 days left, using up to 1% of one core (core-percent)", drawing(400, 432_000_000, 1, false, false, false));
        Assertions.assertEquals("using up to 100% of one core (core-percent)", drawing(400, -1, 100, false, false, false));
    }

    @Test
    void itSaysWhyNothingIsDrawn() {
        Assertions.assertEquals("paused. Use /prettymap resume to continue", drawing(400, -1, 50, true, true, false));
        Assertions.assertEquals("new land waits while the server is above 45 MSPT (pause-above-mspt)", drawing(400, 1000, 50, false, true, false));
        Assertions.assertTrue(drawing(0, 0, 50, false, false, false).startsWith("up to date, "));
        Assertions.assertTrue(drawing(0, 0, 50, false, false, true).endsWith(" drawn since the start. Something keeps going wrong. See the server log."));
        Assertions.assertEquals("checking what is left to draw", Status.drawing(new Status.Drawing(false, false, false, false, false, 0, 0,
                new Progress(List.of(), -1), 50, 45)));
        Assertions.assertEquals("stopped. See the server log, then restart the server.", Status.drawing(new Status.Drawing(true, false, false, false, true, 0, 0,
                new Progress(List.of(), -1), 50, 45)));
    }

    @Test
    void aWorldIsFinishedOnlyWhenNothingIsLeft() {
        Assertions.assertEquals("100% drawn", Status.world(world(1000, 0, 0)));
        Assertions.assertTrue(Status.world(world(1_000_000, 1, 0)).startsWith("99% drawn, "));
        Assertions.assertTrue(Status.world(world(1000, 1000, 0)).startsWith("0% drawn, "));
        Assertions.assertTrue(Status.world(world(1000, 0, 3)).matches("100% drawn\\. [\\d,]+ chunks could not be drawn\\. See the server log\\."));
        Assertions.assertEquals("checking what is left to draw", Status.world(new Progress.World("a", 9, 0, 0, false)));
    }

    @Test
    void theOtherLinesSayWhatRuns() {
        Assertions.assertEquals("port 8110, 1 open page. Nobody has opened it since the start.", Status.web(8110, 1, "Nobody has opened it since the start."));
        Assertions.assertEquals("not running. See the server log.", Status.web(-1, 0, ""));
        Assertions.assertEquals("lands, players", Status.modules(Map.of("players", true, "lands", true)));
        Assertions.assertEquals("players. Not running: lands. See the server log.", Status.modules(Map.of("players", true, "lands", false)));
        Assertions.assertEquals("the map takes about 1.2 GB", Status.disk(1_230_000_000));
        Assertions.assertEquals("the map takes about 340 MB", Status.disk(340_400_000));
    }
}
