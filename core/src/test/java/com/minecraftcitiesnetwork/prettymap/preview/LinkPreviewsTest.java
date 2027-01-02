package com.minecraftcitiesnetwork.prettymap.preview;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.prettymap.city.Picture;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LinkPreviewsTest {

    private static final int COLUMNS = 66 * 66;
    private static final int RED = 1 + (31 << 10);
    private static final int GREEN = 1 + (31 << 5);

    private long now;
    private boolean isOn = true;
    private volatile boolean isBusy;
    private volatile int files;
    private volatile LinkPreviews.Colours colours = LinkPreviews.Colours.USUAL;
    private final List<Runnable> later = new ArrayList<>();
    private final LinkPreviews previews = new LinkPreviews(this::world, () -> this.isOn, () -> this.isBusy, () -> this.now,
            this.later::add, 0);

    private LinkPreviews.World world(@NotNull String id) {
        return id.isEmpty() || id.equals("the_end") ? new LinkPreviews.World(id.isEmpty() ? "overworld" : id, "A <World>",
                WorldKind.LAND, new int[] {10, 20, 1500}, this.colours, this::file) : null;
    }

    /** Red to the west of 0, and green to the east. */
    private @NotNull MapFile file(int level, int x, int z) throws IOException {
        this.files++;
        char[] colours = new char[Picture.SIZE];
        Arrays.fill(colours, (char) (x < 0 ? RED : GREEN));
        byte[] picture = new Picture().write(colours).array();
        ByteArrayOutputStream pieces = new ByteArrayOutputStream();
        ByteBuffer lengths = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 4; i++) {
            byte[] cells = level == 1 ? i % 2 == 0 ? plain() : dense() : new byte[0];
            lengths.putInt(cells.length + picture.length);
            pieces.write(cells);
            pieces.write(picture);
        }
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(lengths.array());
        file.write(pieces.toByteArray());
        return new MapFile(Pack.zip(file.toByteArray()), false);
    }

    /** One run in each column, in the plain way. */
    private static byte @NotNull [] plain() {
        ByteBuffer out = ByteBuffer.allocate(6 + 2 + 2 * COLUMNS + 2 * COLUMNS).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0).putShort((short) 4).putShort((short) 1).putShort((short) 7);
        for (int i = 0; i < COLUMNS; i++) {
            out.put((byte) 1);
        }
        return out.array();
    }

    /** The same in the dense way, and one column whose mark leaves its floor out. */
    private static byte @NotNull [] dense() {
        ByteBuffer out = ByteBuffer.allocate(8 + 2 + COLUMNS + 2 + 2 + COLUMNS).order(ByteOrder.LITTLE_ENDIAN);
        out.putShort((short) 0).putShort((short) 4).putShort((short) -1).putShort((short) 1).put((byte) 7).put((byte) 9);
        out.put((byte) 250).put(new byte[COLUMNS - 1]).put((byte) (300 & 127 | 128)).put((byte) (300 >> 7));
        out.put((byte) (COLUMNS & 127 | 128)).put((byte) (COLUMNS >> 7)).put(new byte[COLUMNS]);
        return out.array();
    }

    private @NotNull BufferedImage draw(@NotNull String address) throws IOException, LinkPreviews.BusyException {
        LinkPreviews.Place place = this.previews.find(address);
        Assertions.assertNotNull(place);
        return ImageIO.read(new ByteArrayInputStream(this.previews.draw(place).content()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0,0,100", "0,0,200", "0,0,700,48,30", "0,0,1500", "0,0,3000", "0,0,30000", "the_end/0,0,999999"})
    void thePlaceIsInTheMiddleFromAnyDistance(@NotNull String address) throws IOException, LinkPreviews.BusyException {
        BufferedImage picture = draw(address);
        Assertions.assertEquals(1200, picture.getWidth());
        Assertions.assertEquals(630, picture.getHeight());
        for (int y : new int[] {3, 400, 626}) {
            Assertions.assertTrue((picture.getRGB(580, y) >> 16 & 255) > 200, "west is red");
            Assertions.assertTrue((picture.getRGB(620, y) >> 8 & 255) > 200, "east is green");
        }
        // The pin
        Assertions.assertTrue((picture.getRGB(600, 250) & 255) > 150);
    }

    @Test
    void thePinHasTheColourOfTheOwner() throws IOException, LinkPreviews.BusyException {
        this.colours = new LinkPreviews.Colours(null, "#ff0000");
        Assertions.assertEquals(0xFF0000, draw("0,0,100").getRGB(600, 250) & 0xFFFFFF);
    }

    @Test
    void nearPlacesArePngAndFarOnesJpeg() throws IOException, LinkPreviews.BusyException {
        Assertions.assertEquals("png", this.previews.draw(this.previews.find("0,0,150")).type());
        Assertions.assertEquals("jpeg", this.previews.draw(this.previews.find("0,0,2000")).type());
    }

    /** The list that worlds.test.js reads as well: chats have to show what the page opens. */
    @Test
    void addressesAreReadAsThePageReadsThem() throws IOException {
        for (JsonElement line : JsonParser.parseString(Files.readString(Path.of("src/test/page/addresses.json"))).getAsJsonArray()) {
            JsonObject address = line.getAsJsonObject();
            LinkPreviews.Place place = this.previews.find(address.get("at").getAsString());
            Assertions.assertNotNull(place, address::toString);
            Assertions.assertEquals(address.get("world").getAsString(), place.world().id());
            Assertions.assertEquals(address.get("place").isJsonNull(), place.isHome());
            if (!place.isHome()) {
                JsonArray where = address.getAsJsonArray("place");
                Assertions.assertEquals(where.get(0).getAsInt(), place.x());
                Assertions.assertEquals(where.get(1).getAsInt(), place.z());
            }
        }
    }

    @Test
    void withoutAPlaceItIsWhereTheWorldOpens() {
        LinkPreviews.Place home = this.previews.find("");
        Assertions.assertNotNull(home);
        Assertions.assertEquals(List.of(10, 20, 1500.0, true), List.of(home.x(), home.z(), home.blocksHigh(), home.isHome()));
        Assertions.assertTrue(this.previews.find("the_end").isHome());
        Assertions.assertTrue(this.previews.find("the_end/").isHome());
    }

    @ParameterizedTest
    @ValueSource(strings = {"nowhere", "nowhere/1,2,3", "../secret", "1,2", "1,2,3,4,5,6,7", "1,2,x", "1e9,2,3", "999999999,0,5",
        "1,2,-3", "\"><script>", "the_end/1", "/1,2,3"})
    void otherAddressesHaveNone(@NotNull String address) {
        Assertions.assertNull(this.previews.find(address));
    }

    @Test
    void switchedOffThereAreNone() {
        this.isOn = false;
        Assertions.assertNull(this.previews.find("1,2,300"));
    }

    @Test
    void theSamePictureIsDrawnOnceAMinute() throws IOException, LinkPreviews.BusyException {
        draw("0,0,150");
        int before = this.files;
        draw("0,0,150,48,90");
        Assertions.assertEquals(before, this.files);
        this.later.forEach(Runnable::run);
        draw("0,0,150");
        Assertions.assertEquals(2 * before, this.files);
    }

    @Test
    void whoAsksForTheSameWaitsForTheSamePicture() throws InterruptedException {
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger read = new AtomicInteger();
        LinkPreviews slow = new LinkPreviews(id -> new LinkPreviews.World("overworld", "World", WorldKind.LAND, new int[] {0, 0, 900},
                LinkPreviews.Colours.USUAL,
                (level, x, z) -> {
                    try {
                        gate.await();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                    read.incrementAndGet();
                    return null;
                }), () -> true, () -> false, () -> 0, this.later::add, 0);
        Set<LinkPreviews.Preview> seen = ConcurrentHashMap.newKeySet();
        List<Thread> readers = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            readers.add(Thread.ofPlatform().start(() -> {
                try {
                    seen.add(slow.draw(slow.find("0,0,150")));
                } catch (IOException | LinkPreviews.BusyException ex) {
                    throw new IllegalStateException(ex);
                }
            }));
        }
        while (readers.stream().anyMatch(reader -> reader.getState() != Thread.State.WAITING)) {
            Thread.sleep(5);
        }
        gate.countDown();
        for (Thread reader : readers) {
            reader.join();
        }
        slow.close();
        Assertions.assertEquals(1, seen.size());
        Assertions.assertTrue(read.get() < 20, "drawn once");
    }

    @Test
    void onlySoManyAreDrawnInAMinute() throws IOException, LinkPreviews.BusyException {
        for (int i = 0; i < 20; i++) {
            draw(i + ",0,150");
        }
        // One that is still here costs nothing
        draw("19,0,150");
        Assertions.assertThrows(LinkPreviews.BusyException.class, () -> draw("20,0,150"));
        this.now += 60_000_000_000L;
        draw("20,0,150");
    }

    @Test
    void whileTheServerIsBusyNothingIsDrawn() throws IOException, LinkPreviews.BusyException {
        draw("0,0,150");
        int before = this.files;
        this.isBusy = true;
        Assertions.assertThrows(LinkPreviews.BusyException.class, () -> draw("5,0,150"));
        // One that is still here costs nothing
        draw("0,0,150");
        Assertions.assertEquals(before, this.files);
        this.isBusy = false;
        draw("5,0,150");
    }

    @Test
    void aThreadThatGivesWayDrawsAndEndsWithTheMap() throws IOException, LinkPreviews.BusyException {
        AtomicReference<Thread> painter = new AtomicReference<>();
        LinkPreviews others = new LinkPreviews(id -> new LinkPreviews.World("overworld", "World", WorldKind.LAND, new int[] {0, 0, 900},
                LinkPreviews.Colours.USUAL,
                (level, x, z) -> {
                    painter.set(Thread.currentThread());
                    return null;
                }), () -> true, () -> false);
        others.draw(others.find("0,0,150"));
        Assertions.assertEquals(Thread.MIN_PRIORITY, painter.get().getPriority());
        others.close();
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> painter.get().join());
        Assertions.assertThrows(LinkPreviews.BusyException.class, () -> others.draw(others.find("9,0,150")));
    }

    @Test
    void theTextCannotEndItsTag() {
        String tags = LinkPreviews.tags(this.previews.find("1,-2,300"), "My \"Map\"", "https://map.example.com/", "1,-2,300", "Open the map");
        Assertions.assertTrue(tags.contains("content=\"My &quot;Map&quot;: A &lt;World&gt;\""), tags);
        Assertions.assertTrue(tags.contains("content=\"X 1  Z -2\""), tags);
        Assertions.assertTrue(tags.contains("og:image\" content=\"https://map.example.com/preview?at=1,-2,300\""), tags);
    }
}
