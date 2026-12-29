package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.web.FeedPage;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlayerNewsTest {

    private static final String ALL = "part [\"players\",{\"all\":[";
    private static final UUID A = new UUID(0, 1);
    private static final UUID B = new UUID(0, 2);

    private final LiveFeed feed = new LiveFeed();
    private final PlayerNews news = new PlayerNews(this.feed);
    private final FeedPage page = new FeedPage(this.feed);

    private static @NotNull Spot spot(@NotNull UUID id, double x) {
        return Spot.of(id, id.equals(A) ? "Ann" : "Ben", "", x, 64, -3.25, -90, Doing.ON_FOOT);
    }

    private static @NotNull String entry(@NotNull UUID id, int x) {
        return "[\"" + id + "\",\"" + (id.equals(A) ? "Ann" : "Ben") + "\"," + x + ",640,-32,270,0,\"\"]";
    }

    @BeforeEach
    void open() {
        this.page.heard();
    }

    @Test
    void onlyThoseWhoMovedAreSentAgain() {
        this.news.tell(List.of(spot(A, 1), spot(B, 2)));
        Assertions.assertEquals(List.of(ALL + entry(A, 10) + "," + entry(B, 20) + "]}]"), this.page.heard());
        this.news.tell(List.of(spot(A, 1), spot(B, 2.5)));
        Assertions.assertEquals(List.of("part [\"players\",{\"movedBy\":[1,5,0,0,0,0]}]"), this.page.heard());
        this.news.tell(List.of(spot(A, 1), spot(B, 2.5)));
        Assertions.assertEquals(List.of(), this.page.heard());
    }

    @Test
    void everybodyWhoMovedCountsFromTheOneBefore() {
        UUID c = new UUID(0, 3);
        UUID d = new UUID(0, 4);
        this.news.tell(List.of(spot(A, 1), spot(B, 2), spot(c, 3), spot(d, 4)));
        this.page.heard();
        this.news.tell(List.of(spot(A, 1), spot(B, 1), spot(c, 3), spot(d, 4.5)));
        Assertions.assertEquals(List.of("part [\"players\",{\"movedBy\":[1,-10,0,0,0,0,2,5,0,0,0,0]}]"), this.page.heard());
    }

    @Test
    void aFaceIsToldWhenItIsThere() {
        this.news.tell(List.of(Spot.of(A, "Ann", "", 1, 64, 0, 0, Doing.ON_FOOT)));
        this.page.heard();
        this.news.tell(List.of(Spot.of(A, "Ann", "0a1b", 1, 64, 0, 0, Doing.ON_FOOT)));
        Assertions.assertEquals(List.of(ALL + "[\"" + A + "\",\"Ann\",10,640,0,0,0,\"0a1b\"]]}]"), this.page.heard());
        this.news.tell(List.of(Spot.of(A, "Ann", "0a1b", 2, 64, 0, 0, Doing.ON_FOOT)));
        Assertions.assertEquals(List.of("part [\"players\",{\"movedBy\":[0,10,0,0,0,0]}]"), this.page.heard());
    }

    @Test
    void withoutFacesNoneAreTold() {
        this.news.tell(List.of(Spot.of(A, "Ann", null, 1, 64, 0, 0, Doing.ON_FOOT)));
        Assertions.assertEquals(List.of(ALL + "[\"" + A + "\",\"Ann\",10,640,0,0,0]]}]"), this.page.heard());
    }

    @Test
    void whoComesOrLeavesIsTold() {
        this.news.tell(List.of(spot(A, 1), spot(B, 2)));
        this.page.heard();
        this.news.tell(List.of(spot(B, 2)));
        Assertions.assertEquals(List.of(ALL + entry(B, 20) + "]}]"), this.page.heard());
        this.news.tell(List.of());
        Assertions.assertEquals(List.of(ALL + "]}]"), this.page.heard());
    }

    @Test
    void aNewPageHearsWhereEverybodyIsNow() {
        this.news.tell(List.of(spot(A, 1)));
        this.news.tell(List.of(spot(A, 7)));
        Assertions.assertEquals(List.of(ALL + entry(A, 70) + "]}]"), new FeedPage(this.feed).heard());
    }

    @Test
    void oldPlacesAreForgottenWhenNobodyLooked() {
        this.news.tell(List.of(spot(A, 1)));
        this.news.forget();
        FeedPage late = new FeedPage(this.feed);
        Assertions.assertEquals(List.of(ALL + "]}]"), late.heard());
        this.news.tell(List.of(spot(A, 1)));
        Assertions.assertEquals(List.of(ALL + entry(A, 10) + "]}]"), late.heard());
    }

    @Test
    void whoOnlyBeginsToGlideIsSentAgain() {
        this.news.tell(List.of(spot(A, 1)));
        this.page.heard();
        this.news.tell(List.of(Spot.of(A, "Ann", "", 1, 64, -3.25, -90, Doing.GLIDING)));
        Assertions.assertEquals(List.of("part [\"players\",{\"movedBy\":[0,0,0,0,0,2]}]"), this.page.heard());
    }

    @Test
    void ofWhoWantsOnlyAPinNothingElseIsTold() {
        this.news.tell(List.of(Spot.pin(A, "Ann", "", 1, 71, -3.25)));
        Assertions.assertEquals(List.of(ALL + "[\"" + A + "\",\"Ann\",10,710,-32,0,4,\"\"]]}]"), this.page.heard());
    }
}
