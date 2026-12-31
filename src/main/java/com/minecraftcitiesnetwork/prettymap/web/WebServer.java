package com.minecraftcitiesnetwork.prettymap.web;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.eclipse.jetty.alpn.server.ALPNServerConnectionFactory;
import org.eclipse.jetty.http2.server.AbstractHTTP2ServerConnectionFactory;
import org.eclipse.jetty.http2.server.HTTP2CServerConnectionFactory;
import org.eclipse.jetty.http2.server.HTTP2ServerConnectionFactory;
import org.eclipse.jetty.http2.server.internal.HTTP2ServerConnection;
import org.eclipse.jetty.io.ArrayByteBufferPool;
import org.eclipse.jetty.io.Connection;
import org.eclipse.jetty.io.WindowRateControl;
import org.eclipse.jetty.server.DetectorConnectionFactory;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.NetworkConnectionLimit;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.server.SecureRequestCustomizer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.server.handler.SecuredRedirectHandler;
import org.eclipse.jetty.util.Callback;
import org.eclipse.jetty.util.VirtualThreads;
import org.eclipse.jetty.util.ssl.SslContextFactory;
import org.eclipse.jetty.util.thread.QueuedThreadPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Everything about connections: the address, https and HTTP/2. What is said over them is up to the handler. */
final class WebServer implements AutoCloseable {

    private static final int MOST_THREADS = 16;
    private static final int LEAST_THREADS = 4;
    /** The game needs files and connections too, so visitors may not take all that the system allows. */
    private static final int MOST_CONNECTIONS = 4000;
    private static final int WAITING_CONNECTIONS = 256;
    /** So many bytes in buffers are kept for the next requests, on the heap and outside. Jetty itself would keep up to an eighth of all memory for good. */
    private static final long MOST_BUFFERS = 2 << 20;
    /** A connection with HTTP/2 that makes more trouble than this in a second is an attack. */
    private static final int MOST_TROUBLE = 2000;
    /** So many visitors over https are remembered, with about 1 kB each. Java itself would take 20,480 and keep them for a day. */
    private static final int MOST_SESSIONS = 1000;
    /** Also ends requests that never get finished. Open pages hear something more often than that. */
    private static final Duration SILENCE = Duration.ofSeconds(30);
    private static final int DEFAULT_HTTPS_PORT = 443;
    /** For how long a port that was just closed may still be taken. */
    private static final Duration PATIENCE = Duration.ofSeconds(1);

    private record Door(@NotNull WebAddress address, @NotNull ServerConnector connector,
                        @Nullable SslContextFactory.Server https) {
    }

    /** Sends whoever comes with plain http to https, if there is any. */
    private static final class ToHttps extends Handler.Wrapper {

        private final Handler redirect = new SecuredRedirectHandler();

        private ToHttps(@NotNull Handler handler) {
            super(handler);
        }

        @Override
        public boolean handle(@NotNull Request request, @NotNull Response response, @NotNull Callback done)
                throws Exception {
            boolean hasHttps = request.getConnectionMetaData().getHttpConfiguration().getSecurePort() > 0;
            return hasHttps && !request.isSecure() ? this.redirect.handle(request, response, done)
                    : super.handle(request, response, done);
        }
    }

    private final Server server;
    private final Logger logger;
    private final Duration renewal;
    /** Null while the map cannot be opened. Guarded by this. */
    private Door door;

    /** @param renewal how often to look for a renewed certificate */
    WebServer(@NotNull Handler handler, @NotNull Duration renewal, @NotNull Logger logger) throws IOException {
        this.logger = logger;
        this.renewal = renewal;
        this.server = withOwnClasses(() -> start(handler));
        lookAgain();
    }

    private static @NotNull Server start(@NotNull Handler handler) throws IOException {
        QueuedThreadPool threads = new QueuedThreadPool(MOST_THREADS, LEAST_THREADS);
        threads.setName("PrettyMap web");
        threads.setDaemon(true);
        threads.setReservedThreads(0);
        threads.setVirtualThreadsExecutor(VirtualThreads.getDefaultVirtualThreadsExecutor());
        Server made = new Server(threads, null, new ArrayByteBufferPool(-1, -1, -1, Integer.MAX_VALUE, MOST_BUFFERS, MOST_BUFFERS));
        made.setStopTimeout(0);
        made.setHandler(new ToHttps(handler));
        made.addBean(new NetworkConnectionLimit(MOST_CONNECTIONS, made));
        run(made::start);
        return made;
    }

    /** The port that is open, or -1. */
    synchronized int port() {
        return this.door == null ? -1 : this.door.connector.getLocalPort();
    }

    /**
     * Opens the map at this address and closes the one before. When that fails, the one before stays.
     *
     * @return whether anything is different now
     */
    synchronized boolean moveTo(@NotNull WebAddress wanted) throws IOException {
        Door before = this.door;
        if (before != null && before.address.equals(wanted)) {
            return renew(before);
        }
        Door next = withOwnClasses(() -> build(wanted));
        // Two cannot listen on one port, not even at different addresses
        boolean isSamePort = before != null && before.address.port() == wanted.port();
        if (isSamePort) {
            shut(before);
            waitUntilFree(before.address);
        }
        try {
            open(next);
        } catch (IOException ex) {
            if (isSamePort) {
                open(withOwnClasses(() -> build(before.address)));
            }
            throw ex;
        }
        if (before != null && !isSamePort) {
            shut(before);
        }
        return true;
    }

    private void open(@NotNull Door next) throws IOException {
        try {
            next.connector.open();
            this.server.addConnector(next.connector);
            run(next.connector::start);
        } catch (IOException ex) {
            shut(next);
            throw ex;
        }
        this.door = next;
    }

    /** Linux keeps a port for some milliseconds after it was closed, until the thread that waited there has noticed. */
    private static void waitUntilFree(@NotNull WebAddress address) {
        long end = System.nanoTime() + PATIENCE.toNanos();
        while (System.nanoTime() < end) {
            try (ServerSocket trial = new ServerSocket()) {
                trial.setReuseAddress(true);
                trial.bind(new InetSocketAddress(address.host(), address.port()));
                return;
            } catch (IOException ex) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
            }
        }
    }

    private void shut(@NotNull Door old) {
        if (this.door == old) {
            this.door = null;
        }
        try {
            old.connector.stop();
        } catch (Exception ex) {
            this.logger.log(Level.WARNING, "Could not close the map's old address properly.", ex);
        }
        old.connector.close();
        this.server.removeConnector(old.connector);
    }

    private @NotNull Door build(@NotNull WebAddress address) throws IOException {
        HttpConfiguration http = new HttpConfiguration();
        http.setSendServerVersion(false);
        // It would take 98 kB for each connection over HTTP/1.1, to save about a microsecond with each request
        http.setHeaderCacheSize(0);
        SslContextFactory.Server https = null;
        ServerConnector connector;
        if (address.certificate() == null) {
            connector = new ServerConnector(this.server, 1, 2, new HttpConnectionFactory(http),
                    // Browsers never use it like this, but a web server in front may
                    patient(new HTTP2CServerConnectionFactory(http)));
        } else {
            http.setSecurePort(address.port() == 0 ? DEFAULT_HTTPS_PORT : address.port());
            SecureRequestCustomizer secure = new SecureRequestCustomizer();
            // The certificate of a web server in front may have another name than the map is asked for by
            secure.setSniHostCheck(false);
            http.addCustomizer(secure);
            https = new SslContextFactory.Server();
            https.setKeyStore(CertificateReader.read(address.certificate()));
            https.setKeyStorePassword(CertificateReader.PASSWORD);
            https.setSslSessionCacheSize(MOST_SESSIONS);
            HttpConnectionFactory older = new HttpConnectionFactory(http);
            HTTP2ServerConnectionFactory newer = patient(new HTTP2ServerConnectionFactory(http));
            // The first one that the browser knows is taken. It has to be written in the same letters, and Jetty itself says HTTP/1.1
            ALPNServerConnectionFactory choice =
                    new ALPNServerConnectionFactory(newer.getProtocol(), older.getProtocol().toLowerCase(Locale.ROOT));
            choice.setDefaultProtocol(older.getProtocol());
            // Plain http on this port gets as far as being sent to https
            connector = new ServerConnector(this.server, 1, 2,
                    new DetectorConnectionFactory(new SslConnectionFactory(https, choice.getProtocol())), older,
                    choice, newer);
        }
        connector.setHost(address.host());
        connector.setPort(address.port());
        connector.setAcceptQueueSize(WAITING_CONNECTIONS);
        connector.setIdleTimeout(SILENCE.toMillis());
        return new Door(address, connector, https);
    }

    /**
     * Some browsers say for each file that they take more of it, and what comes after the end of a small file counts as trouble. Jetty itself allows
     * 128 of those in a second, but a first visit has more files, and all visitors of a web server in front may share one connection.
     */
    private static <F extends AbstractHTTP2ServerConnectionFactory> @NotNull F patient(@NotNull F factory) {
        factory.setRateControlFactory(new WindowRateControl.Factory(MOST_TROUBLE));
        factory.addEventListener(new Forgetful());
        return factory;
    }

    /**
     * Jetty would keep what it needs for a request for the next one on the same connection, as many as there ever were at once. After a first
     * visit that is up to 90 kB for as long as the page is open.
     */
    private static final class Forgetful implements Connection.Listener {

        @Override
        public void onOpened(@NotNull Connection connection) {
            if (connection instanceof HTTP2ServerConnection visitor) {
                visitor.setRecycleHttpChannels(false);
            }
        }
    }

    /** Certificates last weeks, and the tools that renew them write over the old files. */
    private void lookAgain() {
        this.server.getScheduler().schedule(() -> {
            try {
                synchronized (this) {
                    if (this.door != null && renew(this.door)) {
                        this.logger.info("The map uses the renewed certificate now.");
                    }
                }
            } catch (IOException ex) {
                this.logger.log(Level.WARNING, "Could not read the map's certificate again. The old one stays.", ex);
            }
            if (this.server.isRunning()) {
                lookAgain();
            }
        }, this.renewal.toMillis(), TimeUnit.MILLISECONDS);
    }

    /** @return whether there was another certificate. Connections that are open keep the old one */
    private static boolean renew(@NotNull Door door) throws IOException {
        if (door.https == null || door.address.certificate() == null) {
            return false;
        }
        KeyStore now = CertificateReader.read(door.address.certificate());
        try {
            if (Arrays.equals(now.getCertificateChain("map"), door.https.getKeyStore().getCertificateChain("map"))) {
                return false;
            }
        } catch (KeyStoreException ex) {
            throw new IOException("Could not compare the certificates", ex);
        }
        run(() -> door.https.reload(https -> https.setKeyStore(now)));
        return true;
    }

    @FunctionalInterface
    private interface Making<T> {
        @NotNull T make() throws IOException;
    }

    /**
     * Jetty finds its parts through the thread, and the server's threads do not know the classes of plugins. What it
     * did not find it never looks for again, and HTTP/2 fails with every answer.
     */
    private static <T> @NotNull T withOwnClasses(@NotNull Making<T> making) throws IOException {
        Thread thread = Thread.currentThread();
        ClassLoader before = thread.getContextClassLoader();
        thread.setContextClassLoader(WebServer.class.getClassLoader());
        try {
            return making.make();
        } finally {
            thread.setContextClassLoader(before);
        }
    }

    @FunctionalInterface
    private interface Step {
        void run() throws Exception;
    }

    private static void run(@NotNull Step step) throws IOException {
        try {
            step.run();
        } catch (IOException | RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException("The web server could not start", ex);
        }
    }

    @Override
    public synchronized void close() {
        this.door = null;
        try {
            this.server.stop();
        } catch (Exception ex) {
            this.logger.log(Level.WARNING, "The web server did not stop properly.", ex);
        }
    }
}
