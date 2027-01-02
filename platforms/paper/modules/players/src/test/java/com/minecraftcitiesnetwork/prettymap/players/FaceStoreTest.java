package com.minecraftcitiesnetwork.prettymap.players;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** Skins in here are drawn by the test and come from a server of its own. */
@Timeout(20)
class FaceStoreTest {

    private static final String TEXTURE = "0123456789abcdef0123456789abcdef";
    private static final String KEY = "0123456789abcdef0123";
    private static final int HEAD = 0xffcc8844;
    private static final int HAT = 0xff2244aa;

    @TempDir
    private Path folder;
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile byte[] answer = new byte[0];
    private volatile boolean isStuck;
    /** What every answer waits for. */
    private volatile CountDownLatch gate = new CountDownLatch(0);
    private HttpServer skins;
    private volatile String website;
    private FaceStore store;

    @BeforeEach
    void start() throws IOException {
        this.skins = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.skins.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.skins.createContext("/", this::answer);
        this.skins.start();
        this.website = "http://127.0.0.1:" + this.skins.getAddress().getPort() + "/texture/{skin}";
        this.store = open();
    }

    @AfterEach
    void stop() {
        this.store.close();
        this.skins.stop(0);
    }

    private @NotNull FaceStore open() {
        return open(Duration.ofSeconds(10));
    }

    private @NotNull FaceStore open(@NotNull Duration patience) {
        return new FaceStore(this.folder.resolve("faces"),
                () -> this.website,
                patience, Logger.getLogger("test"));
    }

    private void answer(@NotNull HttpExchange exchange) throws IOException {
        try (exchange) {
            this.asked.add(exchange.getRequestURI().getPath());
            this.gate.await();
            if (this.status == 302) {
                exchange.getResponseHeaders().set("Location", "/elsewhere");
            }
            exchange.sendResponseHeaders(this.status, this.answer.length + (this.isStuck ? 1 : 0));
            exchange.getResponseBody().write(this.answer);
            exchange.getResponseBody().flush();
            if (this.isStuck) {
                Thread.sleep(2000);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** A head in one colour, with a hat that covers its top row. */
    private static @NotNull BufferedImage skin(int height) {
        BufferedImage skin = new BufferedImage(64, height, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 8; x++) {
            for (int y = 8; y < 16; y++) {
                skin.setRGB(8 + x, y, HEAD);
            }
            skin.setRGB(40 + x, 8, HAT);
        }
        return skin;
    }

    private static byte @NotNull [] png(@NotNull BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static @NotNull BufferedImage face(@NotNull BufferedImage skin) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(Face.from(skin)));
    }

    /** Asks for the face the way the server does, again and again. A busy computer may take long. */
    private @Nullable String waitForKey() throws InterruptedException {
        return waitForKey(Duration.ofSeconds(10));
    }

    /** What must not come has a second for that. */
    private void assertNoKeyComes() throws InterruptedException {
        Assertions.assertNull(waitForKey(Duration.ofSeconds(1)));
    }

    private @Nullable String waitForKey(@NotNull Duration patience) throws InterruptedException {
        for (long end = System.nanoTime() + patience.toNanos(); System.nanoTime() < end;) {
            String key = this.store.keyOf(TEXTURE, false);
            if (key != null) {
                return key;
            }
            Thread.sleep(10);
        }
        return null;
    }

    @Test
    void aFaceIsTheHeadWithTheHatOverIt() throws IOException {
        for (int height : new int[] {64, 32}) {
            BufferedImage face = face(skin(height));
            Assertions.assertEquals(8, face.getWidth());
            Assertions.assertEquals(8, face.getHeight());
            Assertions.assertEquals(HAT, face.getRGB(7, 0));
            Assertions.assertEquals(HEAD, face.getRGB(0, 1));
        }
    }

    @Test
    void aHatThatShinesThroughIsMixed() throws IOException {
        BufferedImage skin = skin(64);
        skin.setRGB(8, 8, 0xff000000);
        skin.setRGB(40, 8, 0x80ffffff);
        Assertions.assertEquals(new Color(128, 128, 128).getRGB(), face(skin).getRGB(0, 0));
    }

    @Test
    void theHatOfAnOldSkinIsLeftOutWhenAllOfItIsPainted() throws IOException {
        BufferedImage skin = skin(32);
        for (int x = 32; x < 64; x++) {
            for (int y = 0; y < 32; y++) {
                skin.setRGB(x, y, 0xff000000);
            }
        }
        Assertions.assertEquals(HEAD, face(skin).getRGB(0, 0));
    }

    @Test
    void othersThanSkinsAreRefused() throws IOException {
        byte[] large = png(new BufferedImage(4096, 4096, BufferedImage.TYPE_BYTE_BINARY));
        byte[] broken = png(skin(64));
        broken[20] ^= 77;
        for (byte[] wrong : new byte[][] {large, broken, "<html>".getBytes(), new byte[0]}) {
            Assertions.assertThrows(IOException.class, () -> Skin.read(wrong));
        }
    }

    @Test
    void onlyMojangsAddressesCount() throws IOException {
        String mojang = "textures.minecraft.net/texture/";
        Assertions.assertEquals(TEXTURE, FaceStore.textureIn(URI.create("http://" + mojang + TEXTURE).toURL()));
        Assertions.assertEquals(TEXTURE, FaceStore.textureIn(URI.create("https://" + mojang + TEXTURE).toURL()));
        Assertions.assertNull(FaceStore.textureIn(null));
        for (String wrong : new String[] {"ftp://" + mojang + TEXTURE, "http://example.com/texture/" + TEXTURE,
                "http://textures.minecraft.net.example.com/texture/" + TEXTURE,
                "http://textures.minecraft.net:81/texture/" + TEXTURE,
                "http://me@textures.minecraft.net/texture/" + TEXTURE, "http://" + mojang + "../" + TEXTURE,
                "http://" + mojang + TEXTURE + "?a", "http://" + mojang, "http://" + mojang + "ABC", "file:/etc/passwd",
                "http://" + mojang + TEXTURE + TEXTURE + "0"}) {
            Assertions.assertNull(FaceStore.textureIn(URI.create(wrong).toURL()), wrong);
        }
    }

    @Test
    void aSkinIsFetchedOnceAndKeptOverRestarts() throws IOException, InterruptedException {
        this.answer = png(skin(64));
        Assertions.assertNull(this.store.read(KEY));
        Assertions.assertEquals(KEY, waitForKey());
        Assertions.assertArrayEquals(Face.from(Skin.read(this.answer)), this.store.read(KEY));
        this.store.close();
        this.store = open();
        Assertions.assertArrayEquals(Face.from(Skin.read(this.answer)), this.store.read(KEY));
        Assertions.assertEquals(KEY, waitForKey());
        Assertions.assertArrayEquals(Skin.whole(Skin.read(this.answer), false), this.store.read(KEY + "-skin"));
        Assertions.assertEquals(List.of("/texture/" + TEXTURE), this.asked);
    }

    /** Older versions of the map kept only faces. */
    @Test
    void aFaceWithoutItsSkinIsFetchedAgain() throws IOException, InterruptedException {
        this.answer = png(skin(64));
        Path faces = Files.createDirectories(this.folder.resolve("faces"));
        Files.write(faces.resolve(KEY + ".png"), new byte[1]);
        Assertions.assertEquals(KEY, waitForKey());
        Assertions.assertArrayEquals(Face.from(Skin.read(this.answer)), this.store.read(KEY));
        Assertions.assertNotNull(this.store.read(KEY + "-skin"));
    }

    @Test
    void onlyFourSkinsAreFetchedAtOnce() throws IOException, InterruptedException {
        this.store.close();
        this.store = open(Duration.ofSeconds(15));
        this.answer = png(skin(64));
        this.gate = new CountDownLatch(1);
        List<String> textures = IntStream.range(10, 20).mapToObj(String::valueOf).toList();
        textures.forEach(texture -> this.store.keyOf(texture, false));
        for (int i = 0; i < 500 && this.asked.size() < 4; i++) {
            Thread.sleep(10);
        }
        Thread.sleep(300);
        Assertions.assertEquals(4, this.asked.size());
        this.gate.countDown();
        for (int i = 0; i < 500 && textures.stream().anyMatch(texture -> this.store.keyOf(texture, false) == null); i++) {
            Thread.sleep(10);
        }
        Assertions.assertEquals(textures.size(), this.asked.size());
    }

    @Test
    void whatFailsIsNotAskedForAgainAtOnce() throws IOException, InterruptedException {
        this.answer = png(skin(64));
        this.status = 404;
        assertNoKeyComes();
        Assertions.assertEquals(1, this.asked.size());
        Assertions.assertNull(this.store.read(KEY));
    }

    @Test
    void anotherWebsiteIsAskedAtOnceAndNoneIsLeftAlone() throws IOException, InterruptedException {
        this.answer = png(skin(64));
        this.status = 404;
        assertNoKeyComes();
        this.status = 200;
        String before = this.website;
        this.website = "";
        assertNoKeyComes();
        Assertions.assertEquals(1, this.asked.size());
        this.website = before.replace("/texture/{skin}", "/other/{skin}.png");
        Assertions.assertEquals(KEY, waitForKey());
        Assertions.assertEquals(List.of("/texture/" + TEXTURE, "/other/" + TEXTURE + ".png"), this.asked);
    }

    @Test
    void redirectsAreNotFollowed() throws InterruptedException {
        this.status = 302;
        assertNoKeyComes();
        Assertions.assertEquals(List.of("/texture/" + TEXTURE), this.asked);
    }

    @Test
    void aLargeOrSlowAnswerIsGivenUp() throws IOException, InterruptedException {
        byte[] skin = png(skin(64));
        this.answer = new byte[100_000];
        System.arraycopy(skin, 0, this.answer, 0, skin.length);
        assertNoKeyComes();
        this.store.close();
        this.store = open(Duration.ofMillis(500));
        this.answer = skin;
        this.isStuck = true;
        assertNoKeyComes();
        try (Stream<Path> files = Files.exists(this.folder.resolve("faces"))
                ? Files.list(this.folder.resolve("faces")) : Stream.empty()) {
            Assertions.assertEquals(0, files.count());
        }
    }

    @Test
    void oldFacesAreForgotten() throws IOException, InterruptedException {
        this.store.close();
        Path faces = Files.createDirectories(this.folder.resolve("faces"));
        Path old = Files.write(faces.resolve("0a.png"), new byte[1]);
        Path young = Files.write(faces.resolve("0b.png"), new byte[1]);
        Files.setLastModifiedTime(old, FileTime.from(Instant.now().minus(Duration.ofDays(90))));
        this.store = open();
        for (int i = 0; i < 1000 && Files.exists(old); i++) {
            Thread.sleep(10);
        }
        Assertions.assertFalse(Files.exists(old));
        Assertions.assertTrue(Files.exists(young));
    }
}
