package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.build.Progress;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StatusTest {

    private static @NotNull Progress.World world(@NotNull String id, int left, int broken) {
        return new Progress.World(id, 1000, left, broken, true);
    }

    private static @NotNull String map(long millisLeft, boolean isPaused, boolean isWaiting, @NotNull Progress.World... worlds) {
        return Status.map(new Status.Drawing(false, isPaused, isWaiting, false, true, new Progress(List.of(worlds), millisLeft), 45),
                id -> id.toUpperCase(Locale.ROOT), 1_230_000_000L).replaceAll("[\\d,]+ chunks", "N chunks");
    }

    @Test
    void itNamesTheWorldsThatAreNotFinishedAndTheTimeLeft() {
        Progress.World half = world("a", 400, 0);
        Assertions.assertEquals("A 60%, N chunks left, ~25 min. Disk: 1.2 GB", map(1_500_000, false, false, half, world("b", 0, 0)));
        Assertions.assertEquals("A 60%, N chunks left; B 99%, N chunks left, <1 min. Disk: 1.2 GB", map(20_000, false, false, half, world("b", 1, 0)));
        Assertions.assertEquals("A 60%, N chunks left, ~3 h. Disk: 1.2 GB", map(10_000_000, false, false, half));
        Assertions.assertEquals("A 60%, N chunks left, ~5 days. Disk: 1.2 GB", map(432_000_000, false, false, half));
        Assertions.assertEquals("A 60%, N chunks left. Disk: 1.2 GB", map(-1, false, false, half));
    }

    @Test
    void itSaysWhyNothingIsDrawn() {
        Progress.World done = world("a", 0, 0);
        Assertions.assertEquals("up to date. Disk: 1.2 GB", map(0, false, false, done));
        Assertions.assertEquals("up to date, paused (/prettymap resume). Disk: 1.2 GB", map(-1, true, false, done));
        Assertions.assertEquals("A 0%, N chunks left, waiting while the server is above 45 MSPT. Disk: 1.2 GB", map(1000, false, true, world("a", 1000, 0)));
        Assertions.assertEquals("up to date. N chunks of A could not be drawn. See the server log. Disk: 1.2 GB", map(0, false, false, world("a", 0, 3)));
    }

    @Test
    void itSaysWhatIsWrong() {
        Progress none = new Progress(List.of(), -1);
        Assertions.assertEquals("checking what is left to draw", Status.map(new Status.Drawing(false, false, false, false, false, none, 45), id -> id, null));
        Assertions.assertEquals("no longer updated. See the server log, then restart the server",
                Status.map(new Status.Drawing(true, false, false, false, true, none, 45), id -> id, null));
        Assertions.assertEquals("up to date. Something keeps going wrong. See the server log. Disk: 340 MB",
                Status.map(new Status.Drawing(false, false, false, true, true, none, 45), id -> id, 340_400_000L));
    }

    @Test
    void theOtherLinesSayWhatRuns() {
        Assertions.assertEquals("port 8110, 1 open page, not opened from outside yet", Status.web(8110, 1, false));
        Assertions.assertEquals("port 8110, 1,200 open pages, opened from outside", Status.web(8110, 1200, true));
        Assertions.assertEquals("not running. See the server log", Status.web(-1, 0, false));
        Assertions.assertEquals("lands, players", Status.modules(Map.of("players", true, "lands", true)));
        Assertions.assertEquals("players. Not running: lands. See the server log", Status.modules(Map.of("players", true, "lands", false)));
    }
}
