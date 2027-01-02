package com.minecraftcitiesnetwork.prettymap.web;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.BlockingQueue;
import java.util.zip.GZIPInputStream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** All pages share what is packed, and still each has to get a stream that makes sense on its own. */
class NewsStreamTest {

    private final LiveFeed feed = new LiveFeed();

    /** One open page, which reads what comes when it likes to. */
    private final class Page {

        private final BlockingQueue<News> news = NewsStreamTest.this.feed.open(1000, () -> "hello\n\n");
        private final NewsStream stream = new NewsStream(NewsStreamTest.this.feed.packer());
        private final StringBuilder plain = new StringBuilder();
        private final ByteArrayOutputStream packed = new ByteArrayOutputStream();

        private void add(@NotNull News next) {
            this.plain.append(new String(next.text(), StandardCharsets.UTF_8));
            write(this.stream.add(next));
        }

        private void write(@NotNull ByteBuffer bytes) {
            this.packed.write(bytes.array(), bytes.arrayOffset() + bytes.position(), bytes.remaining());
        }

        private void read(int most) {
            for (int i = 0; i < most && !this.news.isEmpty(); i++) {
                add(this.news.remove());
            }
        }

        private void close() throws IOException {
            read(Integer.MAX_VALUE);
            write(this.stream.end());
            NewsStreamTest.this.feed.leave(this.news);
            // It also compares the sum and the size at the end
            try (GZIPInputStream unpacked = new GZIPInputStream(new ByteArrayInputStream(this.packed.toByteArray()))) {
                Assertions.assertEquals(this.plain.toString(), new String(unpacked.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
    }

    /** Much like the news of players: the same names again and again, with other numbers. */
    private static @NotNull String news(@NotNull Random random, int players) {
        StringBuilder news = new StringBuilder("{");
        for (int i = 0; i < players; i++) {
            news.append("\"pläyer").append(random.nextInt(40)).append("\":[").append(random.nextInt(9999)).append("],");
        }
        return news.append("}").toString();
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 4, 5, 6, 7, 8})
    void pagesThatComeAndGoReadWhatWasSaid(long seed) throws IOException {
        Random random = new Random(seed);
        List<Page> pages = new ArrayList<>();
        for (int i = 0; i < 1500; i++) {
            switch (random.nextInt(12)) {
                case 0 -> pages.add(new Page());
                case 1 -> {
                    if (!pages.isEmpty() && random.nextInt(pages.size() + 3) > 3) {
                        pages.remove(random.nextInt(pages.size())).close();
                    }
                }
                case 2 -> {
                    if (!pages.isEmpty()) {
                        Page page = pages.get(random.nextInt(pages.size()));
                        page.read(Integer.MAX_VALUE);
                        page.add(this.feed.beat());
                    }
                }
                default -> {
                    String news = news(random, random.nextInt(50) == 0 ? 3000 : random.nextInt(30));
                    this.feed.send("a", news, () -> "0");
                    // Some are a few messages behind
                    pages.forEach(page -> page.read(random.nextInt(4) == 0 ? 1 : random.nextInt(60)));
                }
            }
            if (random.nextInt(300) == 0) {
                for (Page page : pages) {
                    page.close();
                }
                pages.clear();
            }
        }
        for (Page page : pages) {
            page.close();
        }
        Assertions.assertFalse(this.feed.isWatched());
    }

    /** What it is all for: a hundred pages that have listened for a while get the very same bytes. */
    @Test
    void aMessageIsPackedOnceForPagesThatKnowAsMuch() {
        Random random = new Random(1);
        List<Page> pages = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            pages.add(new Page());
            this.feed.send("a", news(random, 20), () -> "0");
            pages.forEach(page -> page.read(9));
        }
        for (int i = 0; i < 100; i++) {
            this.feed.send("a", news(random, 20), () -> "0");
            pages.forEach(page -> page.read(9));
        }
        this.feed.send("a", news(random, 20), () -> "0");
        News last = pages.getFirst().news.peek();
        pages.forEach(page -> page.read(9));
        Assertions.assertEquals(1, last.packed().size());
        // One stream for each page alone would take as much, see docs/tried-and-left-out.md
        Assertions.assertTrue(last.packed().getFirst().bytes().length < last.text().length / 2);
    }

    @Test
    void anEndWithoutAnythingBeforeIsAWholeStream() throws IOException {
        ByteBuffer end = new NewsStream(this.feed.packer()).end();
        Assertions.assertEquals(0, new GZIPInputStream(new ByteArrayInputStream(end.array(), 0, end.remaining())).readAllBytes().length);
    }
}
