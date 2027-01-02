package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Asks a website of its own, on this computer. */
class ItemHeadsTest {

    private static final int PATIENCE = 20;
    private static final String TEXTURES = ItemIcon.TEXTURES + Base64.getEncoder().encodeToString(
            "{\"textures\": {\"SKIN\": {\"url\": \"http://textures.minecraft.net/texture/12ab\"}}}".getBytes(StandardCharsets.UTF_8));

    @TempDir
    private Path folder;
    private final Map<String, byte[]> answers = new ConcurrentHashMap<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final Semaphore come = new Semaphore(0);
    private final Semaphore failed = new Semaphore(0);
    private final Logger logger = Logger.getAnonymousLogger();
    private HttpServer website;
    private String address;
    private volatile String players;

    @BeforeEach
    void open() throws IOException {
        this.website = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.website.createContext("/", exchange -> {
            String path = exchange.getRequestURI().toString();
            this.asked.add(path);
            byte[] answer = this.answers.get(path);
            exchange.sendResponseHeaders(answer == null ? 404 : 200, answer == null ? -1 : answer.length);
            if (answer != null) {
                exchange.getResponseBody().write(answer);
            }
            exchange.close();
        });
        this.website.start();
        this.address = "http://127.0.0.1:" + this.website.getAddress().getPort();
        this.players = this.address + "/who/" + SkinWebsites.PLAYER;
        this.answers.put("/skins/12ab", new byte[] {1, 2, 3});
        this.answers.put("/who/Steve", "{\"skin\": \"https://textures.minecraft.net/texture/12ab\"}".getBytes(StandardCharsets.UTF_8));
        this.logger.setUseParentHandlers(false);
        this.logger.setLevel(Level.ALL);
        this.logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                ItemHeadsTest.this.failed.release();
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    @AfterEach
    void shut() {
        this.website.stop(0);
    }

    private ItemHeads heads() {
        return new ItemHeads(this.folder.resolve("heads"), () -> new SkinWebsites(this.players, this.address + "/skins/" + SkinWebsites.SKIN), this.come::release, this.logger);
    }

    private static void await(Semaphore what) throws InterruptedException {
        Assertions.assertTrue(what.tryAcquire(PATIENCE, TimeUnit.SECONDS));
    }

    @Test
    void aHeadWithItsOwnSkinNeedsNobodyWhoKnowsPlayers() throws InterruptedException {
        try (ItemHeads heads = heads()) {
            Assertions.assertNull(heads.get(TEXTURES));
            await(this.come);
            Assertions.assertArrayEquals(new byte[] {1, 2, 3}, heads.get(TEXTURES));
        }
        Assertions.assertEquals(List.of("/skins/12ab"), this.asked);
        try (ItemHeads heads = heads()) {
            Assertions.assertNull(heads.get(TEXTURES));
            await(this.come);
            Assertions.assertArrayEquals(new byte[] {1, 2, 3}, heads.get(TEXTURES));
        }
        Assertions.assertEquals(1, this.asked.size(), "it lies on the disk");
        Assertions.assertTrue(Files.exists(this.folder.resolve("heads/12ab.png")));
    }

    @Test
    void aPlayerIsLookedUpWhereTheOwnerWants() throws InterruptedException {
        try (ItemHeads heads = heads()) {
            Assertions.assertNull(heads.get(ItemIcon.PLAYER + "Steve"));
            await(this.come);
            Assertions.assertArrayEquals(new byte[] {1, 2, 3}, heads.get(ItemIcon.PLAYER + "Steve"));
            Assertions.assertNull(heads.get(ItemIcon.PLAYER + "Steve"), "each is given only once");
            await(this.come);
            Assertions.assertArrayEquals(new byte[] {1, 2, 3}, heads.get(ItemIcon.PLAYER + "Steve"));
        }
        Assertions.assertEquals(List.of("/who/Steve", "/skins/12ab"), this.asked);
    }

    @Test
    void whoIsNotKnownIsNotAskedForAgainAndAgain() throws InterruptedException {
        try (ItemHeads heads = heads()) {
            String odd = ItemIcon.PLAYER + "a/../b?c";
            Assertions.assertNull(heads.get(odd));
            await(this.failed);
            Assertions.assertNull(heads.get(odd));
            Assertions.assertNull(heads.get(odd));
            Assertions.assertEquals(List.of("/who/a%2F..%2Fb%3Fc"), this.asked);
            this.players = this.address + "/others/" + SkinWebsites.PLAYER;
            Assertions.assertNull(heads.get(odd));
            await(this.failed);
            Assertions.assertEquals(2, this.asked.size(), "another website may know more");
        }
    }

    @Test
    void nobodyIsAskedWhenTheOwnerWantsNone() {
        this.players = "";
        try (ItemHeads heads = heads()) {
            Assertions.assertNull(heads.get(ItemIcon.PLAYER + "Steve"));
        }
        Assertions.assertEquals(List.of(), this.asked);
    }
}
