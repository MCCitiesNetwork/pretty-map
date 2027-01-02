package com.minecraftcitiesnetwork.prettymap.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorldClockTest {

    private static final long SECOND = 1_000_000_000;

    private final LiveFeed feed = new LiveFeed();
    private final WorldClock clock = new WorldClock();
    private BlockingQueue<News> page;
    private long now = 5 * SECOND;

    @BeforeEach
    void openPage() {
        this.page = this.feed.open();
        heard(this.page);
    }

    private static List<String> heard(BlockingQueue<News> page) {
        List<News> heard = new ArrayList<>();
        page.drainTo(heard);
        return heard.stream().flatMap(news -> news.messages().stream()).filter(message -> message.contains(":time")).map(message -> message.replaceAll("(?s).*(\\{.*}).*", "$1")).toList();
    }

    private void hear(long time) {
        this.clock.hear(time, this.now, this.feed);
        this.now += SECOND;
    }

    @Test
    void aClockThatRunsIsToldOnce() {
        for (int second = 0; second < 2400; second++) {
            hear((23_000 + second * 20) % 24_000);
        }
        Assertions.assertEquals(List.of("{\"time\":23000,\"speed\":1.0}"), heard(this.page), "also after midnight and over days");
    }

    @Test
    void whoeverComesLaterHearsTheTimeOfThen() {
        for (int second = 0; second < 100; second++) {
            hear(second * 20);
            if (second == 40) {
                Assertions.assertEquals(List.of("{\"time\":800,\"speed\":1.0}"), heard(this.feed.open()));
            }
        }
        Assertions.assertEquals(List.of("{\"time\":1980,\"speed\":1.0}"), heard(this.feed.open()));
    }

    @Test
    void jumpsAreToldAtOnce() {
        hear(14_000);
        hear(14_020);
        hear(0);
        hear(20);
        Assertions.assertEquals(List.of("{\"time\":14000,\"speed\":1.0}", "{\"time\":0,\"speed\":1.0}"), heard(this.page));
    }

    @Test
    void aClockThatStandsStillIsToldOnce() {
        for (int second = 0; second < 60; second++) {
            hear(6000);
        }
        Assertions.assertEquals(List.of("{\"time\":6000,\"speed\":1.0}", "{\"time\":6000,\"speed\":0.0}"), heard(this.page));
        for (int second = 1; second < 60; second++) {
            hear(6000 + second * 20);
        }
        List<String> all = heard(this.page);
        Assertions.assertTrue(all.size() < 4 && all.getLast().endsWith("\"speed\":1.0}"), all.toString());
    }

    @ParameterizedTest
    @ValueSource(doubles = {.0139, .1, .5, .75, .97, 2, 5, 20})
    void anySpeedIsToldAFewTimesOnly(double speed) {
        for (int second = 0; second < 3600; second++) {
            hear((long) (second * 20 * speed) % 24_000);
        }
        List<String> all = heard(this.page);
        Assertions.assertTrue(all.size() < 6, all.toString());
        double last = Double.parseDouble(all.getLast().replaceAll(".*:(.*)}", "$1"));
        Assertions.assertEquals(speed, last, speed * .05 + .001);
    }

    @Test
    void aSecondWithoutATickIsNoStop() {
        for (int second = 0; second < 600; second++) {
            hear(1000 + (second - second / 60) * 20);
        }
        Assertions.assertTrue(heard(this.page).size() < 5);
    }
}
