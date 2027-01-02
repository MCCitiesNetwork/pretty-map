package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.skin.SkinWebsites;
import com.minecraftcitiesnetwork.prettymap.store.HeadBook;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeadSkinsTest {

    @TempDir
    private Path folder;
    private final BlockingQueue<String> asked = new LinkedBlockingQueue<>();
    private final BlockingQueue<Collection<Integer>> news = new LinkedBlockingQueue<>();
    /** One for each answer of the website. */
    private final Semaphore answers = new Semaphore(0);
    private HttpServer website;
    private volatile SkinWebsites websites;
    private HeadSkins skins;

    @BeforeEach
    void open() throws IOException {
        ByteArrayOutputStream picture = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", picture);
        this.website = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.website.setExecutor(Thread::startVirtualThread);
        this.website.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            this.asked.add(path);
            this.answers.acquireUninterruptibly();
            exchange.sendResponseHeaders(path.startsWith("/none/") ? 404 : 200, path.startsWith("/none/") ? -1 : picture.size());
            if (path.startsWith("/some/")) {
                exchange.getResponseBody().write(picture.toByteArray());
            }
            exchange.close();
        });
        this.website.start();
        this.websites = website("some");
        this.skins = new HeadSkins(this.folder, () -> this.websites, this.news::add, Logger.getLogger("test"));
    }

    private @NotNull SkinWebsites website(@NotNull String name) {
        return new SkinWebsites("", "http://127.0.0.1:" + this.website.getAddress().getPort() + "/" + name + "/" + SkinWebsites.SKIN);
    }

    @AfterEach
    void close() {
        this.skins.close();
        this.website.stop(0);
    }

    private static @NotNull String skin(int number) {
        return BlockDetail.SKIN + "a" + number;
    }

    private static int numberOf(int number) {
        return HeadBook.numberOf(skin(number));
    }

    @Test
    void whatSomebodyLooksAtComesNext() throws InterruptedException, IOException {
        for (int i = 0; i < 9; i++) {
            this.skins.want(skin(i));
        }
        Assertions.assertEquals(Set.of("/some/a0", "/some/a1"), Set.of(this.asked.take(), this.asked.take()), "two at once");
        this.skins.read(List.of(numberOf(7), numberOf(0), numberOf(5)));
        for (int next : new int[] {7, 5, 2}) {
            this.answers.release();
            Assertions.assertEquals("/some/a" + next, this.asked.take());
        }
        Assertions.assertFalse(this.skins.isComing(skin(0)) && this.skins.isComing(skin(1)));
    }

    @Test
    void pagesHearOfAllThatCome() throws InterruptedException, IOException {
        for (int i = 0; i < 5; i++) {
            this.skins.want(skin(i));
        }
        this.answers.release();
        Assertions.assertEquals(1, this.news.take().size(), "of the first at once");
        this.answers.release(4);
        Set<Integer> heard = new TreeSet<>();
        while (heard.size() < 4) {
            heard.addAll(this.news.take());
        }
        Assertions.assertTrue(this.skins.read(List.of(numberOf(0), numberOf(4))).isFixed());
    }

    @Test
    void whatOneWebsiteDoesNotKnowAnotherMay() throws InterruptedException {
        this.answers.release(9);
        this.websites = website("none");
        this.skins.want(skin(1));
        Assertions.assertEquals("/none/a1", this.asked.take());
        while (this.skins.isComing(skin(1))) {
            Thread.sleep(5);
        }
        this.skins.lookAgain(100_000);
        Assertions.assertFalse(this.skins.isComing(skin(1)), "not again so soon");
        this.websites = SkinWebsites.NONE;
        this.skins.want(skin(2));
        Assertions.assertFalse(this.skins.isComing(skin(2)));
        this.websites = website("some");
        this.skins.lookAgain(200_000);
        Set<Integer> heard = new TreeSet<>();
        while (heard.size() < 2) {
            heard.addAll(this.news.take());
        }
        Assertions.assertEquals(Set.of(numberOf(1), numberOf(2)), heard);
    }
}
