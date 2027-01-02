package com.minecraftcitiesnetwork.prettymap.web;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.Callback;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

@Timeout(20)
class WebServerTest {

    private static final String HERE = "127.0.0.1";

    @TempDir
    private Path folder;
    private WebServer server;

    private static final class Hello extends Handler.Abstract {

        @Override
        public boolean handle(@NotNull Request request, @NotNull Response response, @NotNull Callback done) {
            response.setStatus(request.isSecure() ? 200 : 201);
            done.succeeded();
            return true;
        }
    }

    @BeforeEach
    void start() throws IOException {
        this.server = new WebServer(new Hello(), Duration.ofMillis(100), Logger.getLogger("test"));
    }

    @AfterEach
    void stop() {
        this.server.close();
    }

    private static @NotNull HttpResponse<Void> get(@NotNull String url, @Nullable SSLContext trusted)
            throws IOException, InterruptedException {
        HttpClient.Builder client = HttpClient.newBuilder();
        if (trusted != null) {
            client.sslContext(trusted);
        }
        try (HttpClient made = client.build()) {
            return made.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding());
        }
    }

    private int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName(HERE))) {
            return socket.getLocalPort();
        }
    }

    @Test
    void anotherPortOpensAndTheOldOneCloses() throws IOException, InterruptedException {
        Assertions.assertEquals(-1, this.server.port());
        int first = freePort();
        Assertions.assertTrue(this.server.moveTo(new WebAddress(HERE, first, null)));
        Assertions.assertFalse(this.server.moveTo(new WebAddress(HERE, first, null)));
        int second = freePort();
        Assertions.assertTrue(this.server.moveTo(new WebAddress(HERE, second, null)));
        Assertions.assertEquals(second, this.server.port());
        Assertions.assertEquals(201, get("http://127.0.0.1:" + second + "/", null).statusCode());
        Assertions.assertThrows(IOException.class, () -> get("http://127.0.0.1:" + first + "/", null));
    }

    @Test
    void theAddressChangesOnTheSamePort() throws IOException, InterruptedException {
        int port = freePort();
        this.server.moveTo(new WebAddress(HERE, port, null));
        WebAddress everywhere = new WebAddress("0.0.0.0", port, null);
        Assertions.assertTrue(this.server.moveTo(everywhere));
        Assertions.assertEquals("Web server listening on port " + port + ".", everywhere.describe(this.server.port()));
        Assertions.assertEquals(201, get("http://127.0.0.1:" + port + "/", null).statusCode());
    }

    @Test
    void theOldAddressStaysWhenTheNewOneIsTaken() throws IOException, InterruptedException {
        int port = freePort();
        this.server.moveTo(new WebAddress(HERE, port, null));
        try (ServerSocket other = new ServerSocket(0, 1, InetAddress.getByName(HERE))) {
            WebAddress taken = new WebAddress(HERE, other.getLocalPort(), null);
            IOException problem = Assertions.assertThrows(IOException.class, () -> this.server.moveTo(taken));
            Assertions.assertEquals("The map could not be opened because something else on this computer is already using port " + other.getLocalPort()
                    + ". Choose a different port in web.yml, then use /prettymap reload.", taken.explain(problem));
        }
        // An address that this computer does not have, so the old one has to be opened again
        WebAddress elsewhere = new WebAddress("192.0.2.1", port, null);
        IOException problem = Assertions.assertThrows(IOException.class, () -> this.server.moveTo(elsewhere));
        Assertions.assertEquals("The map could not be opened because this computer does not have the address 192.0.2.1. Change address in web.yml, then use /prettymap reload.",
                elsewhere.explain(problem));
        Assertions.assertEquals(port, this.server.port());
        Assertions.assertEquals(201, get("http://127.0.0.1:" + port + "/", null).statusCode());
    }

    @Test
    void httpsComesWithHttp2AndPlainHttpIsSentThere() throws IOException, InterruptedException, GeneralSecurityException {
        for (String kind : new String[] {"EC", "RSA", "Ed25519"}) {
            TestCertificate certificate = TestCertificate.make(this.folder, kind);
            int port = freePort();
            this.server.moveTo(new WebAddress(HERE, port, certificate.write(this.folder)));
            HttpResponse<Void> answer = get("https://127.0.0.1:" + port + "/", certificate.trusted());
            Assertions.assertEquals(200, answer.statusCode(), kind);
            Assertions.assertEquals(HttpClient.Version.HTTP_2, answer.version(), kind);
            HttpResponse<Void> plain = get("http://127.0.0.1:" + port + "/a?b=1", null);
            Assertions.assertEquals(302, plain.statusCode());
            Assertions.assertEquals("https://127.0.0.1:" + port + "/a?b=1",
                    plain.headers().firstValue("Location").orElse(""));
        }
    }

    /** Many scripts and some web servers in front offer nothing but this, such as Node and Python's requests. */
    @Test
    void httpsAlsoComesForThoseWhoOfferOnlyHttp1()
            throws IOException, InterruptedException, GeneralSecurityException {
        TestCertificate certificate = TestCertificate.make(this.folder, "EC");
        this.server.moveTo(new WebAddress(HERE, freePort(), certificate.write(this.folder)));
        try (SSLSocket socket = (SSLSocket) certificate.trusted().getSocketFactory()
                .createSocket(HERE, this.server.port())) {
            SSLParameters offered = socket.getSSLParameters();
            offered.setApplicationProtocols(new String[] {"http/1.1"});
            socket.setSSLParameters(offered);
            socket.startHandshake();
            Assertions.assertEquals("http/1.1", socket.getApplicationProtocol());
            socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: map\r\nConnection: close\r\n\r\n"
                    .getBytes(StandardCharsets.US_ASCII));
            String answer = new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
            Assertions.assertTrue(answer.startsWith("HTTP/1.1 200 "), answer);
        }
    }

    @Test
    void aWebServerInFrontMayUseHttp2WithoutHttps() throws IOException, InterruptedException {
        this.server.moveTo(new WebAddress(HERE, 0, null));
        // The client asks for it with its first request, and goes on with it if the server agrees
        HttpResponse<Void> answer = get("http://127.0.0.1:" + this.server.port() + "/", null);
        Assertions.assertEquals(HttpClient.Version.HTTP_2, answer.version());
    }

    /**
     * Some browsers and web servers in front say for each file that they take more of it, often when all of it is on the way already. Jetty itself
     * cuts the connection after 128 of those within a second, and a first visit has more files.
     */
    @Test
    void manySmallFilesInASecondAreNoAttack() throws IOException {
        this.server.moveTo(new WebAddress(HERE, 0, null));
        try (Socket socket = new Socket(HERE, this.server.port())) {
            // Or Linux waits 40 ms with each small message
            socket.setTcpNoDelay(true);
            OutputStream out = socket.getOutputStream();
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out.write("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            out.write(Streams.frame(4, 0, 0));
            for (int stream = 1; stream < 800; stream += 2) {
                // GET http://a/
                out.write(Streams.frame(1, 5, stream, (byte) 0x82, (byte) 0x86, (byte) 0x84, (byte) 0x41, (byte) 1, (byte) 'a'));
                boolean isAnswered = false;
                while (!isAnswered) {
                    int length = in.readUnsignedShort() << 8 | in.readUnsignedByte();
                    int type = in.readUnsignedByte();
                    boolean isLast = (in.readUnsignedByte() & 1) == 1;
                    int about = in.readInt();
                    in.skipNBytes(length);
                    Assertions.assertNotEquals(7, type, "the server ends the connection after " + stream / 2 + " files");
                    isAnswered = type < 2 && isLast && about == stream;
                }
                out.write(Streams.frame(8, 0, stream, (byte) 0, (byte) 1, (byte) 0, (byte) 0));
            }
        }
    }

    /** Counts the threads on which requests are answered, and keeps them there. */
    private static final class Slow extends Handler.Abstract {

        private final CountDownLatch end = new CountDownLatch(1);
        private final CountDownLatch besides = new CountDownLatch(1);
        private final AtomicInteger light = new AtomicInteger();
        private final AtomicInteger mostLight = new AtomicInteger();

        @Override
        public boolean handle(@NotNull Request request, @NotNull Response response, @NotNull Callback done) throws InterruptedException {
            // Whoever brings one too many has to do it at once. That may be a light thread as well
            boolean isLight = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(frames -> frames
                    .noneMatch(frame -> frame.getDeclaringClass() == LightThreads.class && frame.getMethodName().equals("execute")));
            if (isLight) {
                this.mostLight.accumulateAndGet(this.light.incrementAndGet(), Math::max);
            } else {
                this.besides.countDown();
            }
            this.end.await();
            if (isLight) {
                this.light.decrementAndGet();
            }
            done.succeeded();
            return true;
        }
    }

    /** Or thousands of connections fill the memory before anything can count what they ask for. */
    @Test
    void onlySoManyAreAnsweredAtOnce() throws IOException, InterruptedException {
        Slow slow = new Slow();
        List<Streams> visitors = new ArrayList<>();
        try (WebServer busy = new WebServer(slow, Duration.ofHours(1), Logger.getLogger("test"))) {
            busy.moveTo(new WebAddress(HERE, 0, null));
            try {
                for (int i = 0; i < WebServer.MOST_LIGHT_THREADS / 100 + 1; i++) {
                    Streams visitor = new Streams(busy.port(), 1 << 16);
                    visitors.add(visitor);
                    for (int stream = 1; stream < 200; stream += 2) {
                        visitor.ask(stream, "/");
                    }
                }
                slow.besides.await();
                Assertions.assertTrue(slow.mostLight.get() <= WebServer.MOST_LIGHT_THREADS, () -> slow.mostLight + " at once");
            } finally {
                slow.end.countDown();
                for (Streams visitor : visitors) {
                    visitor.close();
                }
            }
        }
    }

    /** Each costs as much as a request that somebody waits for. */
    @Test
    void whoeverTakesBackAllRequestsIsCutOff() throws IOException {
        this.server.moveTo(new WebAddress(HERE, 0, null));
        try (Socket socket = new Socket(HERE, this.server.port())) {
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());
            DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out.write("PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            out.write(Streams.frame(4, 0, 0));
            // Some may come in the next second
            for (int i = 0; i < 2 * Trouble.MOST_OTHERS + 2; i++) {
                out.write(Streams.frame(1, 5, 2 * i + 1, (byte) 0x82, (byte) 0x86, (byte) 0x84, (byte) 0x41, (byte) 1, (byte) 'a'));
                out.write(Streams.frame(3, 0, 2 * i + 1, (byte) 0, (byte) 0, (byte) 0, (byte) 8));
            }
            out.flush();
            int type;
            do {
                int length = in.readUnsignedShort() << 8 | in.readUnsignedByte();
                type = in.readUnsignedByte();
                in.skipNBytes(5L + length);
            } while (type != 7);
        }
    }

    @Test
    void aRenewedCertificateIsTakenByItself() throws IOException, InterruptedException, GeneralSecurityException {
        TestCertificate old = TestCertificate.make(this.folder, "EC");
        TestCertificate renewed = TestCertificate.make(this.folder, "EC");
        this.server.moveTo(new WebAddress(HERE, freePort(), old.write(this.folder)));
        String url = "https://127.0.0.1:" + this.server.port() + "/";
        Assertions.assertEquals(200, get(url, old.trusted()).statusCode());
        // Only half of it is there yet, so the old one has to stay
        Files.writeString(this.folder.resolve("chain.pem"), renewed.chain());
        Thread.sleep(400);
        Assertions.assertEquals(200, get(url, old.trusted()).statusCode());
        renewed.write(this.folder);
        while (true) {
            try {
                Assertions.assertEquals(200, get(url, renewed.trusted()).statusCode());
                return;
            } catch (IOException ex) {
                Thread.sleep(50);
            }
        }
    }

    @Test
    void aCertificateThatCannotBeUsedChangesNothing()
            throws IOException, InterruptedException, GeneralSecurityException {
        int port = freePort();
        this.server.moveTo(new WebAddress(HERE, port, null));
        WebAddress.Certificate files = TestCertificate.make(this.folder, "EC").write(this.folder);
        Files.writeString(files.key(), TestCertificate.make(this.folder, "EC").key());
        assertFails(port, files, "is not the key of");
        Files.writeString(files.key(), "-----BEGIN EC PRIVATE KEY-----\nAAAA\n-----END EC PRIVATE KEY-----\n");
        assertFails(port, files, "openssl pkcs8");
        assertFails(port, new WebAddress.Certificate(files.chain(), this.folder.resolve("none.pem")), "no file");
        assertFails(port, new WebAddress.Certificate(files.chain(), Path.of("")), "both");
        Assertions.assertEquals(201, get("http://127.0.0.1:" + port + "/", null).statusCode());
    }

    private void assertFails(int port, @NotNull WebAddress.Certificate files, @NotNull String why) {
        IOException problem = Assertions.assertThrows(IOException.class,
                () -> this.server.moveTo(new WebAddress(HERE, port, files)));
        Assertions.assertTrue(problem.getMessage().contains(why), problem.getMessage());
    }
}
