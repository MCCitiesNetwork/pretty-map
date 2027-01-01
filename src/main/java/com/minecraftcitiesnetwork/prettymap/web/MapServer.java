package com.minecraftcitiesnetwork.prettymap.web;

import com.minecraftcitiesnetwork.prettymap.preview.LinkPreviews;
import com.minecraftcitiesnetwork.prettymap.settings.LayerSettings;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.zip.CRC32C;
import org.eclipse.jetty.http.HttpField;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.HttpHeader;
import org.eclipse.jetty.http.HttpMethod;
import org.eclipse.jetty.http.HttpStatus;
import org.eclipse.jetty.io.Content;
import org.eclipse.jetty.server.Handler;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.Response;
import org.eclipse.jetty.util.Callback;
import org.eclipse.jetty.util.IteratingNestedCallback;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Serves the page, the drawn map and the live news. Gives out nothing but files whose names it knows. */
public final class MapServer implements AutoCloseable {

    private static final Pattern DATA =
            Pattern.compile("/data/(shapes\\.json\\.gz|textures\\.gz|props\\.gz|(?:heads|banners)/\\d{1,10}(?:,\\d{1,10}){0,31}\\.gz|maps/[0-9a-f]{16}(?:,[0-9a-f]{16}){0,31}\\.gz|(worlds/[a-z0-9_][a-z0-9_.-]*/)?"
                    + "(list\\.gz|rough\\.gz|(?:\\d|1[01])/-?\\d{1,7}_-?\\d{1,7}\\.gz"
                    + "|signs/-?\\d{1,7}_-?\\d{1,7},\\d{1,3}\\.gz"
                    + "|texts/-?\\d{1,7}_-?\\d{1,7}(?:,\\d{1,9}){1,32}\\.gz"
                    + "|light/(?:list|[0-3]/-?\\d{1,7}_-?\\d{1,7})\\.gz"
                    + "|tops/-?\\d{1,7}_-?\\d{1,7}(,-?\\d{1,7}_-?\\d{1,7}){0,31}\\.gz))");
    private static final Pattern PICTURE = Pattern.compile("/data/parts/([a-z0-9-]+)/([a-z0-9-]+)\\.png");
    private static final Pattern ICON = Pattern.compile("/icons/([a-z0-9_.-]{1,130})\\.png");
    private static final Pattern VERSION = Pattern.compile("v=(\\d{1,18})(?:&from=(\\d{1,18}))?");
    private static final Pattern WORLD = Pattern.compile("world=([a-z0-9_.-]*)(?:&layer=((?:[^%&]|%[0-9A-Fa-f]{2}){1,900}))?");
    /** The place that an address names, in between other things that it may say. */
    private static final Pattern AT = Pattern.compile("(?:^|.*&)at=([^&]{0,200})(?:&.*)?");
    /** Whoever asks for the page like this gets it without the owner's own files, to compare. The page itself knows it as well. */
    private static final Pattern BUILT_IN = Pattern.compile("(?:.*&)?page=built-in(?:&.*)?");
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9.-]{1,253}(:\\d{1,5})?|\\[[0-9A-Fa-f:.]{2,45}](:\\d{1,5})?");
    private static final Map<String, String> TYPES = Map.ofEntries(Map.entry("js", "text/javascript"), Map.entry("css", "text/css"),
            Map.entry("html", "text/html; charset=utf-8"), Map.entry("woff2", "font/woff2"), Map.entry("png", "image/png"),
            Map.entry("jpeg", "image/jpeg"), Map.entry("webp", "image/webp"), Map.entry("svg", "image/svg+xml"),
            Map.entry("jpg", "image/jpeg"), Map.entry("avif", "image/avif"), Map.entry("gif", "image/gif"),
            Map.entry("woff", "font/woff"), Map.entry("ttf", "font/ttf"),
            Map.entry("json", "application/json"), Map.entry("gz", "application/octet-stream"),
            Map.entry("webmanifest", "application/manifest+json"));
    /** Pictures of the server's owner, for the tab and for links in a chat. */
    public static final String ICON_OF_SERVER = "server-icon.png";
    public static final String PREVIEW = "preview.png";
    private static final String KEEP = "public, max-age=31536000, immutable";
    private static final String ASK = "no-cache";
    private static final String NEVER = "no-store";
    /** Long enough that the workers of one page share its files, too short to outlive an update. */
    private static final String SHARE = "max-age=10";
    /** The land may change, but a chat need not ask again at once. */
    private static final String MINUTES = "public, max-age=300";
    /** For what websites ask, so that a web server in front can answer many of them. */
    private static final String SECOND = "public, max-age=1";
    private static final String APP_ICON = "/app.png";
    private static final String EXPOSE = "Access-Control-Expose-Headers";
    /** What comes from the map, besides folders. */
    private static final Set<String> OF_MAP = Set.of("/map.json", "/preview", "/markers.json", "/app.webmanifest", APP_ICON, "/" + ICON_OF_SERVER, "/" + PREVIEW);
    private static final int BEAT_SECONDS = 20;
    /** About so many bytes may wait for visitors to take them, and at most half as many again. A whole first visit has about 2 MB. */
    private static final long MOST_ON_THE_WAY = Math.min(Runtime.getRuntime().maxMemory() / 8, 256L << 20);
    private static final int PART = 1 << 16;
    /** Whoever takes nothing is cut off after about as many seconds. */
    private static final String WHEN_FULL = "30";

    private static final Duration RENEWAL = Duration.ofHours(1);

    private final WebServer server;
    /** One for each open page, waiting for news. */
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final MapFiles files;
    private final Supplier<String> title;
    private final Supplier<String> open;
    private final Supplier<String> about;
    private final Supplier<Known> known;
    private final Function<String, LiveFeed> feeds;
    private final Logger logger;
    private final Extras extras;
    private final LinkPreviews previews;
    /** The address of the map that its owner has set, or an empty text. */
    private final Supplier<String> link;
    private final WebApi api;
    private final Supplier<WebRules> rules;
    private final OnTheWay onTheWay = new OnTheWay(MOST_ON_THE_WAY, System::nanoTime);
    private final PageFiles pageFiles = new PageFiles();
    private final Visits visits = new Visits();
    /** The icon of the map as an app, for owners without one of their own. */
    private final byte[] appIcon = Objects.requireNonNull(PageFiles.read(APP_ICON));

    /**
     * What index.html brings along.
     *
     * @param about JSON that the page needs before anything else
     * @param files packed files that the first picture needs, by their addresses. They have to be small
     * @param card  what others show of the page
     */
    public record Known(@NotNull String about, @NotNull Map<String, byte[]> files, @NotNull Card card) {
    }

    /**
     * What tabs and chats show of the page. Chats run no scripts, so it has to stand in index.html.
     *
     * @param link       where the page can be opened, or an empty text
     * @param hasIcon    whether there is an icon of the server
     * @param hasPreview whether there is a picture for chats
     * @param style      the owner's own CSS, or an empty text
     * @param sky        the colour behind the map, or null for the usual one
     */
    public record Card(@NotNull String title, @NotNull String link, boolean hasIcon, boolean hasPreview, @NotNull String style,
                       @Nullable String sky) {
    }

    /** What comes from the memory of the plugin and not from files. */
    public interface Extras {

        /** The markers of a world that pages need at first, or all of one layer, as packed JSON. */
        byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) throws IOException;

        /** From now on layers of markers look as the owner wants them, by their ids. */
        default void showLayers(@NotNull Map<String, LayerSettings> layers) {
        }

        /** The PNG file with this name, or null. */
        byte @Nullable [] icon(@NotNull String name);

        /** The owner's own icon for the map as an app, a square PNG file, or null. */
        byte @Nullable [] appIcon();
    }

    /**
     * Nobody can open it before {@link #moveTo}.
     *
     * @param files   the drawn map
     * @param title   the name of the map
     * @param open    what chats show below a link to the whole map
     * @param about   what the page has to know before anything else, as JSON
     * @param known   what index.html brings along of that and of the drawn map, so that a page need not ask first
     * @param previews what chats show of links to the map
     * @param link    the address of the map from outside, or an empty text when its owner did not say
     * @param api     what websites and programs may ask
     * @param rules   what visitors may do
     * @param feeds   finds the news of a world by its name, which is empty when the page did not name one
     */
    public MapServer(@NotNull MapFiles files, @NotNull Supplier<String> title, @NotNull Supplier<String> open, @NotNull Supplier<String> about,
                     @NotNull Supplier<Known> known, @NotNull Function<String, LiveFeed> feeds, @NotNull Extras extras,
                     @NotNull LinkPreviews previews, @NotNull Supplier<String> link,
                     @NotNull WebApi api, @NotNull Supplier<WebRules> rules, @NotNull Logger logger) throws IOException {
        this.files = files;
        this.title = title;
        this.open = open;
        this.about = about;
        this.known = known;
        this.feeds = feeds;
        this.extras = extras;
        this.previews = previews;
        this.link = link;
        this.api = api;
        this.rules = rules;
        this.logger = logger;
        this.server = new WebServer(new Answers(), RENEWAL, logger);
    }

    /** What visitors have not taken yet. */
    @NotNull OnTheWay onTheWay() {
        return this.onTheWay;
    }

    /** See {@link WebServer#cutOffAfter}. */
    void cutOffAfter(@NotNull Duration silence) {
        this.server.cutOffAfter(silence);
    }

    /** The port that is open, or -1. */
    public int port() {
        return this.server.port();
    }

    /** Who could open the page so far. */
    public @NotNull Visits visits() {
        return this.visits;
    }

    /**
     * Opens the map at this address and closes the one before. When that fails, the one before stays.
     *
     * @return whether anything is different now
     */
    public boolean moveTo(@NotNull WebAddress address) throws IOException {
        return this.server.moveTo(address);
    }

    /**
     * From now on the page has these parts of modules.
     *
     * @return the version of the page, for {@link LiveFeed#sendPage}
     */
    public @NotNull String show(@NotNull Collection<PagePart> parts) {
        this.pageFiles.show(parts);
        return this.pageFiles.version();
    }

    /**
     * Reads what the owner has written for the page.
     *
     * @param settings the folder of their settings
     * @param style    their CSS when it is too long for {@link Card#style}, or an empty text
     */
    public void readOwnFiles(@NotNull Path settings, @NotNull String style) {
        this.pageFiles.use(OwnFiles.read(settings, style));
    }

    /** Another one whenever the page is another one. */
    public @NotNull String pageVersion() {
        return this.pageFiles.version();
    }

    /** The names of the owner's files that the page uses. */
    public @NotNull List<String> ownFiles() {
        return this.pageFiles.used();
    }

    /** Which of the owner's files it does not use, and why, in words. */
    public @NotNull List<String> ownProblems() {
        return this.pageFiles.problems();
    }

    /** The names of all files of the page, for {@link #copyFile}. */
    public @NotNull SortedSet<String> pageFiles() {
        return this.pageFiles.originals();
    }

    /**
     * Copies a file of the page for the owner to change. Fails with {@link java.nio.file.FileAlreadyExistsException} when they have one.
     *
     * @param settings the folder of their settings
     * @param version  of the plugin
     * @return the copy, or null when the page has no such file
     */
    public @Nullable Path copyFile(@NotNull String name, @NotNull Path settings, @NotNull String version) throws IOException {
        byte[] original = this.pageFiles.original(name);
        return original == null ? null : OwnFiles.copy(settings, name, original, version);
    }

    /** One request and what goes back. */
    private final class Exchange extends OnTheWay.Turn {

        private final Request request;
        private final Response response;
        private final Callback done;
        private final String path;
        /** Whether it may wait for its turn and is answered from the beginning then. */
        private boolean mayWait;
        private boolean hasWaited;

        private Exchange(@NotNull Request request, @NotNull Response response, @NotNull Callback done, @NotNull String path) {
            super(addressOf(request, MapServer.this.rules.get().proxies()), connectionOf(request), isPageOrPicture(path));
            this.request = request;
            this.response = response;
            this.done = new Callback.Nested(done) {
                @Override
                public void succeeded() {
                    MapServer.this.onTheWay.goesOn(Exchange.this);
                    super.succeeded();
                }

                @Override
                public void completed() {
                    MapServer.this.onTheWay.leave(Exchange.this);
                }
            };
            this.path = path;
        }

        /** A web server in front that names nobody stands for many, so each of its connections counts like an address. */
        private static long addressOf(@NotNull Request request, @NotNull Proxies proxies) {
            InetAddress from = from(request);
            InetAddress visitor = proxies.visitor(from, forwarded(request));
            return Objects.equals(visitor, from) && proxies.isTrusted(from) ? Long.MIN_VALUE | connectionOf(request) : VisitorLimit.numberOf(visitor);
        }

        /** The same for all that is asked at once over HTTP/2. */
        private static long connectionOf(@NotNull Request request) {
            return System.identityHashCode(request.getConnectionMetaData().getConnection());
        }

        @Override
        void goOn() {
            begin(() -> tryTo(this, () -> ofMap(this)));
        }

        @Override
        void tooLate() {
            begin(() -> refuse(this));
        }

        private void begin(@NotNull Runnable task) {
            try {
                MapServer.this.threads.execute(task);
            } catch (RuntimeException | Error ex) {
                // Such as without memory for one more thread. Nobody else would ever end it
                this.done.failed(ex);
            }
        }

        void set(@NotNull HttpHeader name, @NotNull String value) {
            this.response.getHeaders().put(name, value);
        }

        @Nullable String asked(@NotNull HttpHeader name) {
            return this.request.getHeaders().get(name);
        }

        /** Who is at the other end of the connection, or null when nobody knows. */
        @Nullable InetAddress from() {
            return from(this.request);
        }

        private static @Nullable InetAddress from(@NotNull Request request) {
            return request.getConnectionMetaData().getRemoteSocketAddress() instanceof InetSocketAddress address
                    ? address.getAddress() : null;
        }

        /** All that web servers in front say about who asks, the nearest one last, or null. */
        @Nullable String forwarded() {
            return forwarded(this.request);
        }

        private static @Nullable String forwarded(@NotNull Request request) {
            List<HttpField> all = request.getHeaders().getFields(HttpHeader.X_FORWARDED_FOR);
            return all.isEmpty() ? null : all.stream().map(HttpField::getValue).filter(Objects::nonNull).collect(Collectors.joining(","));
        }

        @NotNull String query() {
            String query = this.request.getHttpURI().getQuery();
            return query == null ? "" : query;
        }
    }

    private final class Answers extends Handler.Abstract {

        @Override
        public boolean handle(@NotNull Request request, @NotNull Response response, @NotNull Callback done) {
            Exchange exchange = new Exchange(request, response, done, Objects.requireNonNullElse(request.getHttpURI().getDecodedPath(), ""));
            tryTo(exchange, () -> answer(exchange));
            return true;
        }
    }

    @FunctionalInterface
    private interface Work {
        void run() throws IOException;
    }

    private void tryTo(@NotNull Exchange exchange, @NotNull Work work) {
        boolean isDone = false;
        try {
            work.run();
            isDone = true;
        } catch (IOException | RuntimeException | Error ex) {
            this.logger.log(isOver(exchange, ex) ? Level.FINEST : Level.WARNING, "The map could not answer a request.", ex);
        } finally {
            // Also when even the log fails, such as without memory: whatever is not ended keeps its room for good
            if (!isDone) {
                empty(exchange, HttpStatus.INTERNAL_SERVER_ERROR_500);
            }
        }
    }

    /** Whether the web server has ended it itself, as it does when a visitor leaves before anybody began to answer. That is no fault. */
    private static boolean isOver(@NotNull Exchange exchange, @NotNull Throwable problem) {
        try {
            if (problem instanceof IllegalStateException) {
                exchange.request.addFailureListener(reason -> { });
            }
            return false;
        } catch (IllegalStateException ex) {
            return true;
        }
    }

    private void answer(@NotNull Exchange exchange) throws IOException {
        String path = exchange.path;
        String method = exchange.request.getMethod();
        exchange.response.getHeaders().put("X-Content-Type-Options", "nosniff");
        if (!this.rules.get().isFindable()) {
            exchange.response.getHeaders().put("X-Robots-Tag", "noindex");
        }
        // Whoever checks whether the map is up may ask for the headers alone. The web server leaves out the rest then
        if (!HttpMethod.GET.is(method) && (!HttpMethod.HEAD.is(method) || path.equals("/live"))) {
            empty(exchange, HttpStatus.METHOD_NOT_ALLOWED_405);
        } else if (path.equals("/live")) {
            live(exchange);
        } else if (path.startsWith(WebApi.PATH) && this.api.isOn(path.substring(WebApi.PATH.length()))) {
            api(exchange, path.substring(WebApi.PATH.length()));
        } else if (isOfMap(path)) {
            exchange.mayWait = true;
            if (hasRoom(exchange)) {
                ofMap(exchange);
            }
        } else {
            page(exchange, path.equals("/") ? PageFiles.START : path);
        }
    }

    /** Whether it is not one of the files of the page itself, which are in memory for good. */
    private static boolean isOfMap(@NotNull String path) {
        return path.startsWith("/data/") || path.startsWith("/icons/") || OF_MAP.contains(path);
    }

    /** What browsers never ask for again when it did not come: the page itself, and the pictures in it. */
    private static boolean isPageOrPicture(@NotNull String path) {
        return path.startsWith("/icons/") || path.startsWith("/data/parts/") || !isOfMap(path) && !path.startsWith(WebApi.PATH);
    }

    /** If not, somebody else answers it, now or later. */
    private boolean hasRoom(@NotNull Exchange exchange) {
        switch (this.onTheWay.enter(exchange, exchange.mayWait)) {
            case NOW -> {
                return true;
            }
            case LATER -> {
                if (!exchange.hasWaited) {
                    exchange.hasWaited = true;
                    exchange.request.addFailureListener(reason -> {
                        if (this.onTheWay.giveUp(exchange)) {
                            exchange.done.failed(reason);
                        }
                    });
                    exchange.request.addIdleTimeoutListener(reason -> {
                        if (this.onTheWay.isInVain(exchange) && this.onTheWay.giveUp(exchange)) {
                            refuse(exchange);
                        }
                        return false;
                    });
                }
            }
            case NEVER -> refuse(exchange);
        }
        return false;
    }

    /** Without any content, as whoever does not take that would only have more waiting. Pages ask again. */
    private static void refuse(@NotNull Exchange exchange) {
        HttpFields.Mutable headers = exchange.response.getHeaders();
        headers.remove(HttpHeader.ETAG);
        headers.remove(HttpHeader.CONTENT_ENCODING);
        exchange.set(HttpHeader.RETRY_AFTER, WHEN_FULL);
        if (exchange.path.startsWith(WebApi.PATH)) {
            headers.put(EXPOSE, "Retry-After");
        }
        empty(exchange, HttpStatus.SERVICE_UNAVAILABLE_503);
    }

    private void ofMap(@NotNull Exchange exchange) throws IOException {
        String path = exchange.path;
        if (path.equals("/map.json")) {
            sendUnlessKnown(exchange, this.about.get().getBytes(StandardCharsets.UTF_8), "json");
        } else if (path.equals("/preview")) {
            preview(exchange);
        } else if (path.equals("/markers.json")) {
            sendUnlessKnown(exchange, this.extras.markers(world(exchange), layer(exchange)), "gz");
        } else if (path.equals("/app.webmanifest")) {
            byte[] own = this.extras.appIcon();
            sendUnlessKnown(exchange, AppManifest.of(this.title.get(), own == null ? this.appIcon : own, own != null, this.known.get().card().sky())
                    .getBytes(StandardCharsets.UTF_8), "webmanifest");
        } else if (path.equals(APP_ICON)) {
            byte[] own = this.extras.appIcon();
            sendPicture(exchange, own == null ? this.appIcon : own);
        } else if (ICON.matcher(path).matches()) {
            sendPicture(exchange, this.extras.icon(path.substring("/icons/".length(), path.length() - ".png".length())));
        } else if (DATA.matcher(path).matches()) {
            data(exchange, path.substring("/data/".length()));
        } else if (path.equals("/" + ICON_OF_SERVER) || path.equals("/" + PREVIEW)) {
            MapFile file = this.files.read(path.substring(1), -1, -1);
            sendPicture(exchange, file == null ? null : file.packed());
        } else if (path.startsWith("/data/parts/")) {
            picture(exchange, PICTURE.matcher(path));
        } else {
            empty(exchange, 404);
        }
    }

    private void page(@NotNull Exchange exchange, @NotNull String path) throws IOException {
        PageFiles.PageFile file = path.equals(PageFiles.START) ? start(exchange) : this.pageFiles.find(path);
        if (file == null) {
            empty(exchange, 404);
            return;
        }
        byte[] content = file.packed();
        String tag = tag(content);
        if (file.name().equals(PageFiles.START)) {
            WebRules now = this.rules.get();
            this.visits.add(exchange.from(), exchange.forwarded(), now.proxies());
            if (!now.framing().isEmpty()) {
                exchange.response.getHeaders().put("Content-Security-Policy", now.framing());
                // Browsers that have the page already would go on with the websites from before
                tag = tag((tag + now.framing()).getBytes(StandardCharsets.UTF_8));
            }
        }
        if (isKnown(exchange, tag)) {
            return;
        }
        content = packedOrNot(exchange, content);
        String keep = file.isFixed() ? KEEP : file.name().equals(PageFiles.START) ? ASK : SHARE;
        send(exchange, content, ending(path), keep);
    }

    private @NotNull PageFiles.PageFile start(@NotNull Exchange exchange) throws IOException {
        Known now = this.known.get();
        String asked = place(exchange);
        // The owner's picture stands for all of the map, but not for a place on it
        boolean isOwn = asked.isEmpty() && now.card().hasPreview() && !now.card().link().isEmpty();
        return this.pageFiles.start(now, isOwn ? "" : tags(exchange, asked), BUILT_IN.matcher(exchange.query()).matches());
    }

    /** What chats show of this address. */
    private @NotNull String tags(@NotNull Exchange exchange, @NotNull String asked) {
        LinkPreviews.Place place = this.previews.find(asked);
        String address = address(exchange);
        return place == null || address == null ? "" : LinkPreviews.tags(place, this.title.get(), address, asked, this.open.get());
    }

    private static @NotNull String place(@NotNull Exchange exchange) {
        Matcher named = AT.matcher(exchange.query());
        try {
            return named.matches() ? URLDecoder.decode(named.group(1), StandardCharsets.UTF_8) : "";
        } catch (IllegalArgumentException ex) {
            // Not a text that a browser would send
            return "";
        }
    }

    /** The page as it is called from outside, as chats need the whole address of a picture. Null when nobody can know it. */
    private @Nullable String address(@NotNull Exchange exchange) {
        String set = this.link.get();
        if (!set.isEmpty()) {
            return set.replaceFirst("[?#].*", "").replaceFirst("/*$", "/");
        }
        String host = Request.getServerName(exchange.request) == null ? null : exchange.request.getHttpURI().getAuthority();
        if (host == null || !HOST.matcher(host).matches()) {
            return null;
        }
        boolean isSecure = exchange.request.isSecure() || "https".equalsIgnoreCase(exchange.asked(HttpHeader.X_FORWARDED_PROTO));
        return (isSecure ? "https://" : "http://") + host + "/";
    }

    private void preview(@NotNull Exchange exchange) throws IOException {
        LinkPreviews.Place place = this.previews.find(place(exchange));
        if (place == null) {
            empty(exchange, 404);
            return;
        }
        try {
            LinkPreviews.Preview preview = this.previews.draw(place);
            send(exchange, preview.content(), preview.type(), MINUTES);
        } catch (LinkPreviews.BusyException ex) {
            exchange.set(HttpHeader.RETRY_AFTER, "60");
            empty(exchange, HttpStatus.SERVICE_UNAVAILABLE_503);
        }
    }

    private void api(@NotNull Exchange exchange, @NotNull String path) throws IOException {
        // Every website may read the answers, also those that say what is wrong
        exchange.response.getHeaders().put(HttpHeader.ACCESS_CONTROL_ALLOW_ORIGIN, "*");
        if (!hasRoom(exchange)) {
            return;
        }
        // The answer may come from the thread of the game, which has better things to do than to send it
        this.api.answer(path, exchange.query(), exchange.from(), exchange.forwarded())
                .whenCompleteAsync((reply, problem) -> tryTo(exchange, () -> {
                    if (problem != null) {
                        throw new IOException(problem);
                    }
                    send(exchange, reply);
                }), this.threads);
    }

    private void send(@NotNull Exchange exchange, @NotNull WebApi.Reply reply) throws IOException {
        exchange.response.setStatus(reply.status());
        if (reply.retryAfter() > 0) {
            exchange.set(HttpHeader.RETRY_AFTER, String.valueOf(reply.retryAfter()));
            exchange.response.getHeaders().put(EXPOSE, "Retry-After");
        }
        byte[] content = reply.content();
        if (reply.isPacked()) {
            exchange.set(HttpHeader.VARY, "Accept-Encoding");
            if (takesPacked(exchange)) {
                exchange.set(HttpHeader.CONTENT_ENCODING, "gzip");
            } else {
                content = reply.unpacked();
            }
        }
        send(exchange, content, "json", reply.status() == HttpStatus.OK_200 ? SECOND : NEVER);
    }

    /** As it is for those who take it packed. */
    private static byte @NotNull [] packedOrNot(@NotNull Exchange exchange, byte @NotNull [] packed) throws IOException {
        exchange.set(HttpHeader.VARY, "Accept-Encoding");
        if (!takesPacked(exchange)) {
            return Pack.unzip(packed);
        }
        exchange.set(HttpHeader.CONTENT_ENCODING, "gzip");
        return packed;
    }

    private static boolean takesPacked(@NotNull Exchange exchange) {
        String accepted = exchange.asked(HttpHeader.ACCEPT_ENCODING);
        return accepted != null && accepted.contains("gzip");
    }

    private void sendPicture(@NotNull Exchange exchange, byte @Nullable [] picture) {
        if (picture == null) {
            empty(exchange, 404);
        } else {
            sendUnlessKnown(exchange, picture, "png");
        }
    }

    /** For what may change at any time under the same address: a browser that has it already gets only a short answer. */
    private void sendUnlessKnown(@NotNull Exchange exchange, byte @NotNull [] content, @NotNull String ending) {
        if (!isKnown(exchange, tag(content))) {
            send(exchange, content, ending, ASK);
        }
    }

    /** The world a page asks about, or an empty text for the first one. */
    private static @NotNull String world(@NotNull Exchange exchange) {
        Matcher named = WORLD.matcher(exchange.query());
        return named.matches() ? named.group(1) : "";
    }

    private static @Nullable String layer(@NotNull Exchange exchange) {
        Matcher named = WORLD.matcher(exchange.query());
        return named.matches() && named.group(2) != null ? URLDecoder.decode(named.group(2), StandardCharsets.UTF_8) : null;
    }

    private void data(@NotNull Exchange exchange, @NotNull String path) throws IOException {
        Matcher version = VERSION.matcher(exchange.query());
        boolean isNamed = version.matches();
        MapFile file = this.files.read(path, isNamed ? Long.parseLong(version.group(1)) : -1,
                isNamed && version.group(2) != null ? Long.parseLong(version.group(2)) : -1);
        if (file == null) {
            empty(exchange, 404);
        } else if (isNamed) {
            // A file asked for by its version never changes. If it just did, nobody may keep it under this address
            send(exchange, file.packed(), "gz", file.isFixed() ? KEEP : NEVER);
        } else {
            sendUnlessKnown(exchange, file.packed(), "gz");
        }
    }

    private void picture(@NotNull Exchange exchange, @NotNull Matcher path) throws IOException {
        byte[] picture = path.matches() ? this.pageFiles.picture(path.group(1), path.group(2)) : null;
        if (picture == null) {
            empty(exchange, 404);
        } else {
            // Another picture has another address
            send(exchange, picture, "png", KEEP);
        }
    }

    private static @NotNull String tag(byte @NotNull [] content) {
        // Unlike a hash code, it is always another one when only a few letters next to each other are different
        CRC32C sum = new CRC32C();
        sum.update(content);
        return '"' + Long.toHexString(sum.getValue()) + '"';
    }

    private static boolean isKnown(@NotNull Exchange exchange, @NotNull String tag) {
        exchange.set(HttpHeader.ETAG, tag);
        String known = exchange.asked(HttpHeader.IF_NONE_MATCH);
        // A web server in front that packs an answer writes W/ before its tag
        if (known == null || !known.contains(tag)) {
            return false;
        }
        exchange.set(HttpHeader.CACHE_CONTROL, ASK);
        empty(exchange, 304);
        return true;
    }

    private void live(@NotNull Exchange exchange) {
        LiveFeed feed = this.feeds.apply(world(exchange));
        if (feed == null) {
            empty(exchange, 404);
            return;
        }
        // A page from before an update may not be able to read the files of the map any more
        BlockingQueue<News> news = feed.open(this.rules.get().livePages(), () -> "retry: 5000\n\n" + LiveFeed.page(this.pageFiles.version()));
        if (news == null) {
            empty(exchange, 503);
            return;
        }
        boolean isTold = false;
        try {
            exchange.set(HttpHeader.CONTENT_TYPE, "text/event-stream");
            exchange.set(HttpHeader.CACHE_CONTROL, NEVER);
            exchange.response.getHeaders().put("X-Accel-Buffering", "no");
            this.threads.execute(() -> tell(exchange, feed, news));
            isTold = true;
        } finally {
            if (!isTold) {
                feed.leave(news);
            }
        }
    }

    private void tell(@NotNull Exchange exchange, @NotNull LiveFeed feed, @NotNull BlockingQueue<News> news) {
        try {
            NewsStream packed = takesPacked(exchange) ? new NewsStream(feed.packer()) : null;
            if (packed != null) {
                exchange.set(HttpHeader.CONTENT_ENCODING, "gzip");
            }
            News next = news.take();
            while (next != News.END) {
                Content.Sink.write(exchange.response, false, packed == null ? ByteBuffer.wrap(next.text()) : packed.add(next));
                next = news.poll(BEAT_SECONDS, TimeUnit.SECONDS);
                if (next == null) {
                    // Shows whether the page is still there
                    next = feed.beat();
                }
            }
            exchange.response.write(true, packed == null ? null : packed.end(), exchange.done);
        } catch (IOException ex) {
            // The visitor left, which happens all the time
            this.logger.log(Level.FINEST, "A page went away", ex);
            exchange.done.failed(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            exchange.done.failed(ex);
        } catch (RuntimeException | Error ex) {
            try {
                this.logger.log(isOver(exchange, ex) ? Level.FINEST : Level.WARNING, "The map could not go on telling a page its news.", ex);
            } finally {
                // The page comes back by itself
                exchange.done.failed(ex);
            }
        } finally {
            feed.leave(news);
        }
    }

    private static @NotNull String ending(@NotNull String path) {
        return path.substring(path.lastIndexOf('.') + 1);
    }

    private void send(@NotNull Exchange exchange, byte @NotNull [] content, @NotNull String ending,
                      @NotNull String keep) {
        if (!this.onTheWay.take(exchange, content)) {
            if (!exchange.mayWait) {
                refuse(exchange);
            } else if (hasRoom(exchange)) {
                // Some came free just now
                exchange.goOn();
            }
            return;
        }
        exchange.set(HttpHeader.CONTENT_TYPE, TYPES.get(ending));
        exchange.set(HttpHeader.CACHE_CONTROL, keep);
        exchange.response.getHeaders().put(HttpHeader.CONTENT_LENGTH, content.length);
        if (content.length <= PART) {
            exchange.response.write(true, ByteBuffer.wrap(content), exchange.done);
        } else {
            new InParts(exchange, content).iterate();
        }
    }

    /** Sends a large content bit by bit, as only that shows that somebody with a slow line takes it. */
    private final class InParts extends IteratingNestedCallback {

        private final Exchange exchange;
        private final byte[] content;
        private int sent;

        private InParts(@NotNull Exchange exchange, byte @NotNull [] content) {
            super(exchange.done);
            this.exchange = exchange;
            this.content = content;
        }

        @Override
        protected @NotNull Action process() {
            int from = this.sent;
            if (from == this.content.length) {
                return Action.SUCCEEDED;
            }
            if (from > 0) {
                MapServer.this.onTheWay.goesOn(this.exchange);
            }
            this.sent = Math.min(from + PART, this.content.length);
            this.exchange.response.write(this.sent == this.content.length, ByteBuffer.wrap(this.content, from, this.sent - from), this);
            return Action.SCHEDULED;
        }
    }

    private static void empty(@NotNull Exchange exchange, int status) {
        try {
            exchange.response.setStatus(status);
        } finally {
            exchange.done.succeeded();
        }
    }

    @Override
    public void close() {
        this.onTheWay.close();
        this.threads.shutdownNow();
        this.server.close();
    }
}
