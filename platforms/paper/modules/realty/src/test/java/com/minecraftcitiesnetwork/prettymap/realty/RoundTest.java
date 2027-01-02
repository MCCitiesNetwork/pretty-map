package com.minecraftcitiesnetwork.prettymap.realty;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RoundTest {

    private final List<String> worlds = new ArrayList<>(List.of("city"));
    private final List<List<String>> shown = new ArrayList<>();
    /** What the other thread still has to do. */
    private final Queue<Runnable> later = new ArrayDeque<>();
    private final Logger logger = Logger.getLogger("test");
    private boolean isMainThread = true;

    @BeforeEach
    void beQuiet() {
        this.logger.setLevel(Level.OFF);
    }

    private @NotNull List<String> worlds() {
        Assertions.assertTrue(this.isMainThread, "only the main thread may list worlds");
        return this.worlds;
    }

    private void workLater() {
        this.isMainThread = false;
        this.later.remove().run();
        this.isMainThread = true;
    }

    @Test
    void theOtherThreadGetsTheWorldsAsTheyWere() {
        Round<String> round = new Round<>(this::worlds, this.later::add, this.shown::add, this.logger);
        round.run();
        this.worlds.add("nether");
        workLater();
        Assertions.assertEquals(List.of(List.of("city")), this.shown);
        round.run();
        workLater();
        Assertions.assertEquals(List.of("city", "nether"), this.shown.getLast());
    }

    @Test
    void aFailureDoesNotEndTheRounds() {
        Round<String> round = new Round<>(this::worlds, this.later::add, names -> {
            this.shown.add(names);
            throw new IllegalStateException("no database");
        }, this.logger);
        round.run();
        Assertions.assertDoesNotThrow(this::workLater);
        round.run();
        workLater();
        Assertions.assertEquals(2, this.shown.size());
    }
}
