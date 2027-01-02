package com.minecraftcitiesnetwork.prettymap.build;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TroublesTest {

    private static final long HOUR = 3_600_000;

    /** What an admin sees in the log. */
    static final class Log extends Handler {

        final List<String> lines = new ArrayList<>();

        @Override
        public synchronized void publish(@NotNull LogRecord record) {
            if (record.getLevel().intValue() >= Level.INFO.intValue()) {
                this.lines.add(record.getMessage());
            }
        }

        synchronized int count(@NotNull String text) {
            return (int) this.lines.stream().filter(line -> line.contains(text)).count();
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        @NotNull Logger logger() {
            Logger logger = Logger.getAnonymousLogger();
            logger.setUseParentHandlers(false);
            logger.addHandler(this);
            return logger;
        }
    }

    @Test
    void theSameTroubleIsSaidOnceAnHour() {
        Log log = new Log();
        Troubles troubles = new Troubles(log.logger());
        for (int i = 0; i < 100; i++) {
            troubles.note("Could not look.", new IllegalStateException("chunk " + i), i);
        }
        Assertions.assertEquals(1, log.count("Could not look."));
        troubles.note("Could not look.", new IllegalArgumentException(), 200);
        troubles.note("Could not save.", new IllegalStateException(), 200);
        Assertions.assertEquals(3, log.count("Could not"));
        troubles.note("Could not look.", new IllegalStateException(), HOUR);
        Assertions.assertEquals(4, log.count("Could not"));
    }

    @Test
    void itIsForgottenAfterAMinute() {
        Troubles troubles = new Troubles(new Log().logger());
        Assertions.assertFalse(troubles.isRecent(5000));
        troubles.note("Could not look.", new IllegalStateException(), 5000);
        Assertions.assertTrue(troubles.isRecent(6000));
        Assertions.assertFalse(troubles.isRecent(70_000));
    }
}
