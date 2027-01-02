package com.minecraftcitiesnetwork.prettymap.web;

import java.util.concurrent.TimeUnit;
import org.eclipse.jetty.http2.frames.ResetFrame;
import org.eclipse.jetty.http2.frames.WindowUpdateFrame;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TroubleTest {

    private long now;

    @Test
    void requestsThatAreTakenBackHaveALimitOfTheirOwn() {
        Trouble trouble = new Trouble(() -> this.now);
        for (int second = 0; second < 3; second++) {
            for (int i = 0; i < Trouble.MOST_LATE; i++) {
                Assertions.assertTrue(trouble.onEvent(new WindowUpdateFrame(1, 1)));
            }
            for (int i = 0; i < Trouble.MOST_OTHERS; i++) {
                Assertions.assertTrue(trouble.onEvent(new ResetFrame(1, 8)));
            }
            this.now += TimeUnit.SECONDS.toNanos(1);
        }
        for (int i = 0; i < Trouble.MOST_OTHERS; i++) {
            trouble.onEvent(new ResetFrame(1, 8));
        }
        Assertions.assertFalse(trouble.onEvent(new ResetFrame(1, 8)));
    }
}
