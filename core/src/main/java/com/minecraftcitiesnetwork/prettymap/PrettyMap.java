package com.minecraftcitiesnetwork.prettymap;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.api.Heights;
import com.minecraftcitiesnetwork.prettymap.build.BannerFiles;
import com.minecraftcitiesnetwork.prettymap.build.DisplayFiles;
import com.minecraftcitiesnetwork.prettymap.build.DrawnArea;
import com.minecraftcitiesnetwork.prettymap.build.HeadSkins;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapPictures;
import com.minecraftcitiesnetwork.prettymap.build.MapWorker;
import com.minecraftcitiesnetwork.prettymap.build.SignFiles;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.build.PropFiles;
import com.minecraftcitiesnetwork.prettymap.build.ShapeFiles;
import com.minecraftcitiesnetwork.prettymap.city.Patch;
import com.minecraftcitiesnetwork.prettymap.preview.LinkPreviews;
import com.minecraftcitiesnetwork.prettymap.settings.PageNews;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.StartSettings;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import com.minecraftcitiesnetwork.prettymap.shape.Climate;
import com.minecraftcitiesnetwork.prettymap.shape.Packs;
import com.minecraftcitiesnetwork.prettymap.store.GroundMap;
import com.minecraftcitiesnetwork.prettymap.store.LightFiles;
import com.minecraftcitiesnetwork.prettymap.store.MapFile;
import com.minecraftcitiesnetwork.prettymap.store.MapFolders;
import com.minecraftcitiesnetwork.prettymap.store.DiskUse;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import com.minecraftcitiesnetwork.prettymap.web.MapServer;
import com.minecraftcitiesnetwork.prettymap.web.PagePart;
import com.minecraftcitiesnetwork.prettymap.web.WebAddress;
import com.minecraftcitiesnetwork.prettymap.web.WebApi;
import com.minecraftcitiesnetwork.prettymap.web.WebRules;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.IntSummaryStatistics;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The map while it runs: the thread that draws it, and the server that shows it. Needs no Minecraft server. */
public final class PrettyMap implements AutoCloseable {

    /** It takes a fraction of a second. This is for a disk that does not answer. */
    private static final long STOP_WITHIN = 20_000;
    /** About the bytes on the disk for each patch full of land. */
    private static final double DISK_OF_PATCH = 135_000;
    private static final Pattern PIECE = Pattern.compile("(\\d|1[01])/(-?\\d{1,7})_(-?\\d{1,7})\\.gz");
    private static final Pattern PART_OF_LIST = Pattern.compile("list/(-?\\d{1,5})_(-?\\d{1,5})\\.gz");
    private static final Pattern TEXTS = Pattern.compile("texts/(-?\\d+)_(-?\\d+),([\\d,]+)\\.gz");
    private static final Pattern SIGNS = Pattern.compile("signs/(-?\\d+)_(-?\\d+),(\\d+)\\.gz");
    private static final Pattern TOPS = Pattern.compile("(-?\\d{1,7})_(-?\\d{1,7})");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern PICTURE_OF_MAP = Pattern.compile("[0-9a-f]{16}");
    /** The level that a page loads before all others, and the most files of it that index.html names. */
    private static final int COARSEST = 6;
    private static final int MOST_COARSE = 300;
    /** The level that tells how much of a world is there, how many blocks wide its files are, and what still is little. */
    private static final int LITTLE = 1;
    private static final int LITTLE_BLOCKS = 256;
    private static final int MOST_LITTLE = 200;
    /** index.html brings files of the first world along, but no more bytes than this. */
    private static final int MOST_BROUGHT = 40_000;
    /** So many bits of x and z tell where in its file of exact heights a block is. */
    private static final int PLACE_BITS = 9;

    /**
     * @param path   where its map lies in the folder
     * @param feed   where its news go
     * @param files  its files, once the thread that draws has opened them
     * @param wish   what the settings say of it by now
     */
    private record Shown(@NotNull String path, @NotNull LiveFeed feed,
                         @NotNull AtomicReference<Opened> files, @NotNull AtomicReference<Wish> wish) {
    }

    /**
     * What the settings say of a world.
     *
     * @param place its place in the list, from 0
     */
    public record Wish(int place, @NotNull WorldSettings settings) {
    }

    private record Opened(@NotNull MapWorld world, @NotNull PieceStore store, @NotNull GroundMap ground) {
    }

    /** What pages hear of settings under. No module can have this name for its part. */
    private static final String SETTINGS = ":settings";
    /** And under what they hear which skins of heads have come, or that any may have come before they were connected. */
    private static final String SKINS = ":skins";
    private static final String ANY_SKIN = "null";

    private final AtomicReference<PrettyMapSettings> settings;
    private final MapServer.Extras extras;
    private final Path folder;
    private final Path own;
    private final MapFolders folders;
    private final Packs packs;
    private final ShapeFiles shapes;
    private final PropFiles props;
    private final HeadSkins heads;
    private final BannerFiles banners;
    private final MapPictures mapPictures;
    private final SignFiles signs;
    private final DisplayFiles texts;
    private final MapWorker worker;
    private final Thread thread;
    private final MapServer server;
    private final LinkPreviews previews;
    /** What web.yml says about visitors, as {@link #moveToSettings} read it. */
    private volatile WebRules visitorRules;
    private final Map<String, Shown> worlds = new ConcurrentHashMap<>();
    /** Of all worlds that were ever on the map, as modules go on telling them things. */
    private final Map<String, LiveFeed> feeds = new ConcurrentHashMap<>();
    /** Those that are on their way. A page asks only once which worlds there are, so it must not hear of a few of them. */
    private final Set<String> opening = ConcurrentHashMap.newKeySet();
    private final Logger logger;

    /**
     * What the map needs from the server around it.
     *
     * @param packs    where textures come from, the winning pack first
     * @param defaults the properties of a block when nothing else is said
     * @param biomes   how it is in each biome that the server has, by their names
     * @param maps     where the server keeps the maps that players can hold, or null when there are none
     */
    public record Surroundings(@NotNull List<Path> packs, @NotNull Function<String, Map<String, String>> defaults,
                               @NotNull Map<String, Climate> biomes, @Nullable Path maps, @NotNull BooleanSupplier isServerBusy) {
    }

    /**
     * Opens the pages. {@link #start} has to follow before anything is drawn, and {@link #add} brings worlds in.
     *
     * @param folder where the map lies
     * @param own    where pictures of the owner lie
     */
    public PrettyMap(@NotNull AtomicReference<PrettyMapSettings> settings, @NotNull Path folder, @NotNull Path own,
                   @NotNull Surroundings around, @NotNull MapServer.Extras extras, @NotNull Logger logger) throws IOException {
        this.settings = settings;
        this.extras = extras;
        this.folder = folder;
        this.own = own;
        this.logger = logger;
        Files.createDirectories(folder);
        this.folders = new MapFolders(folder);
        this.packs = new Packs(around.packs(), around.defaults(), around.biomes(), logger);
        this.packs.use(null, settings.get().server().hideBlocks());
        this.visitorRules = settings.get().web().rules();
        this.shapes = new ShapeFiles(folder);
        this.props = new PropFiles(folder);
        this.heads = new HeadSkins(folder, () -> settings.get().server().placedHeadsFrom(),
                numbers -> this.worlds.values().forEach(shown -> shown.feed.send(SKINS, numbers.toString(), () -> ANY_SKIN)), logger);
        this.banners = new BannerFiles(folder);
        this.mapPictures = new MapPictures(folder, around.maps(), logger);
        this.signs = new SignFiles(logger);
        this.texts = new DisplayFiles(logger);
        this.worker = new MapWorker(this.packs, this.shapes, this.props, this.heads, this.banners, this.mapPictures, this.signs, this.texts, around.isServerBusy(), () -> settings.get().server().drawing(), this::tell, logger);
        PrettyMapSettings now = settings.get();
        extras.showLayers(now.page().layers());
        this.previews = new LinkPreviews(this::worldFor, () -> settings.get().web().linkPreviews(), around.isServerBusy());
        this.server = new MapServer(this::read, () -> settings.get().page().title(), () -> settings.get().messages().of("chats.open"), this::about, this::known, this::feedFor, extras,
                this.previews, () -> settings.get().web().link(),
                new WebApi(() -> settings.get().web().webApi(), () -> this.visitorRules, this::openWorlds, extras), () -> this.visitorRules, logger);
        this.server.readOwnFiles(own, now.longStyle());
        try {
            this.server.moveTo(now.web().webAddress());
        } catch (IOException ex) {
            // It can draw all the same, and be opened as soon as the settings are right
            logger.log(Level.SEVERE, now.web().webAddress().explain(ex), WebAddress.isInTheWay(ex) ? null : ex);
        }
        this.thread = Thread.ofPlatform().name("PrettyMap").priority(Thread.MIN_PRIORITY).daemon()
                .unstarted(this.worker);
    }

    /** Whether a map lies in this folder. */
    static boolean isMap(@NotNull Path folder) {
        return Files.exists(folder.resolve(ShapeFiles.NAMES));
    }

    /**
     * Starts drawing.
     *
     * @param packs resource packs that lie before those of the settings
     */
    public void start(@NotNull List<Path> packs) {
        this.packs.add(packs);
        this.thread.start();
    }

    /** The PNG file of a texture of the game or of the pack that wins, or null when there is none. From any thread. */
    public byte @Nullable [] texture(@NotNull String id) throws IOException {
        return this.packs.texture(id);
    }

    /** Where all looks come from. */
    public @NotNull Packs packs() {
        return this.packs;
    }

    /** From now on the page has these parts of modules. Pages that are open load anew. */
    public void showParts(@NotNull Collection<PagePart> parts) {
        tellPage(this.server.show(parts));
    }

    /** Reads what the owner has written for the page. Pages that are open load anew if any of it is different. Not on the main thread. */
    public void readOwnFiles() {
        String before = this.server.pageVersion();
        this.server.readOwnFiles(this.own, this.settings.get().longStyle());
        if (!before.equals(this.server.pageVersion())) {
            tellPage(this.server.pageVersion());
        }
    }

    /** What the owner should know of their files for the page, a sentence each. Nothing when they have none. */
    public @NotNull List<String> aboutOwnFiles() {
        List<String> said = new ArrayList<>();
        if (!this.server.ownFiles().isEmpty()) {
            said.add("The page uses your files: " + String.join(", ", this.server.ownFiles()) + ".");
        }
        said.addAll(this.server.ownProblems());
        return said;
    }

    private void tellPage(@NotNull String version) {
        this.worlds.values().forEach(shown -> shown.feed.sendPage(version));
    }

    /** What gives out the page, for what it knows of its files. */
    public @NotNull MapServer server() {
        return this.server;
    }

    /** Goes by other resource packs before those of the settings from now on, or by new content of the same ones. */
    public void usePacks(@NotNull List<Path> packs) {
        this.packs.add(packs);
    }

    /**
     * Goes by the resource packs and hidden blocks of the settings from now on. What looks different is drawn anew.
     *
     * @param packs new ones, or null when they are as they were
     */
    public void showLooks(@Nullable List<Path> packs) {
        this.packs.use(packs, this.settings.get().server().hideBlocks());
    }

    /** Says which worlds {@link #add} brings next. Until all are open, pages wait. */
    public void expect(@NotNull Collection<String> worldIds) {
        this.opening.addAll(worldIds);
    }

    /** In the order of the settings, whenever they were added. */
    private @NotNull List<Shown> inOrder() {
        return this.worlds.values().stream().sorted(Comparator.comparingInt(shown -> shown.wish.get().place)).toList();
    }

    /**
     * Shows the settings as they are now on all pages, also on those that are open.
     *
     * @param wishes what they say of each world, by its id. Those that are not there stay as they were
     */
    public void showSettings(@NotNull Map<String, Wish> wishes) {
        this.extras.showLayers(this.settings.get().page().layers());
        wishes.forEach((id, wish) -> {
            Shown shown = this.worlds.get(id);
            if (shown != null) {
                shown.wish.set(wish);
            }
        });
        tellSettings();
    }

    private void tellSettings() {
        if (this.opening.isEmpty()) {
            String about = about();
            this.worlds.values().forEach(shown -> shown.feed.send(SETTINGS, about, this::about));
        }
    }

    /** Whether the files of a world are open. */
    public boolean isOpen(@NotNull String worldId) {
        return world(worldId) != null;
    }

    /**
     * Puts a world on the map, or changes the area or the kind of one that is there. Whatever is drawn outside of the area gets
     * deleted, so ask {@link #lostBy} or {@link #withoutLoss} first.
     *
     * @param wish what the settings say of it
     * @param live what the server has of it in memory
     * @return where its news go
     */
    public @NotNull LiveFeed add(@NotNull MapWorld world, @NotNull Wish wish, @NotNull LiveChunks live) throws IOException {
        String id = world.id();
        this.opening.add(id);
        try {
            String path = this.folders.of(id, wish.place == 0);
            Shown shown = this.worlds.computeIfAbsent(id, any -> new Shown(path,
                    this.feeds.computeIfAbsent(id, name -> new LiveFeed()), new AtomicReference<>(), new AtomicReference<>(wish)));
            shown.wish.set(wish);
            shown.feed.greet(SKINS, () -> ANY_SKIN);
            // Until the new one is open, pages still get the files of the one before
            this.worker.remove(id);
            this.worker.add(world, this.folder.resolve(path), live, shown.feed::isWatched, (store, ground) -> {
                shown.feed.startAt(store.version());
                shown.files.set(new Opened(world, store, ground));
            }, () -> {
                this.opening.remove(id);
                // Pages that are open may know of other worlds
                tellSettings();
            });
            return shown.feed;
        } catch (IOException | RuntimeException ex) {
            this.opening.remove(id);
            throw ex;
        }
    }

    /**
     * The world with the area it was drawn for, if the new one would leave out land that is drawn, or is larger only because older versions cut it down. Reads files.
     *
     * @param place where it stands in the settings
     */
    public @NotNull MapWorld withoutLoss(@NotNull MapWorld world, int place) throws IOException {
        MapArea before = areaBefore(world, place);
        if (before == null || before.equals(world.area())) {
            return world;
        }
        int lost = DrawnArea.outside(this.folder.resolve(this.folders.of(world.id(), place == 0)), world.area());
        if (lost > 0) {
            this.logger.warning("The map of " + world.id() + " keeps its old area, because the one in worlds.yml would delete "
                    + inWords(lost) + " that are already drawn. To use the new area, use /prettymap reload.");
        } else if (DrawnArea.wasCut(before, world.area())) {
            this.logger.warning("The map of " + world.id() + " keeps its old area. " + aboutGrowth(before, world.area()) + " To use the new area, use /prettymap reload.");
        } else {
            return world;
        }
        return new MapWorld(world.id(), world.regions(), before, world.sight());
    }

    /** The area that a world was drawn for, or null when nothing was drawn yet. Reads a short file. */
    public @Nullable MapArea areaBefore(@NotNull MapWorld world, int place) throws IOException {
        return DrawnArea.before(this.folder.resolve(this.folders.of(world.id(), place == 0)), world.area());
    }

    /** What an owner should know before a map reaches as far as the settings have long said, when older versions did not let it. */
    public static @NotNull String aboutGrowth(@NotNull MapArea before, @NotNull MapArea next) {
        return String.format(Locale.ROOT, "It was drawn with a radius of %,d blocks, and worlds.yml says %,d. The larger map takes a long time to draw and can need up to about %,.0f GB more disk space.",
                before.reach(), next.reach(), Math.ceil((next.patches() - before.patches()) * DISK_OF_PATCH / 1e9));
    }

    /** So much land, for people. */
    public static @NotNull String inWords(int patches) {
        return String.format(Locale.ROOT, "%,d chunks", patches * (long) (Patch.SIZE / 16) * (Patch.SIZE / 16));
    }

    /** How a world is drawn now, or null when it is not on the map. */
    public @Nullable MapWorld world(@NotNull String worldId) {
        Shown shown = this.worlds.get(worldId);
        Opened files = shown == null ? null : shown.files.get();
        return files == null ? null : files.world;
    }

    /** How many patches of a world would be deleted with this area. Reads a file. */
    public int lostBy(@NotNull MapWorld next) throws IOException {
        Shown shown = this.worlds.get(next.id());
        return shown == null ? 0 : DrawnArea.outside(this.folder.resolve(shown.path), next.area());
    }

    /** Takes a world off the map. Its files stay, for when it comes back. */
    public void remove(@NotNull String worldId) {
        Shown shown = this.worlds.remove(worldId);
        if (shown != null) {
            this.worker.remove(worldId);
            // Whoever looks at it hears that it is gone
            shown.feed.send(SETTINGS, about(), this::about);
            tellSettings();
        }
    }

    /** A file of the map for a page. Most lie in memory in their latest form, and on disk as they were a while ago. */
    private @Nullable MapFile read(@NotNull String path, long wanted, long has) throws IOException {
        if (path.equals("shapes.json.gz") || path.equals("textures.gz")) {
            return this.shapes.read(path, wanted, has);
        }
        if (path.equals("props.gz")) {
            return this.props.read(wanted, has);
        }
        if (path.startsWith("heads/")) {
            return this.heads.read(numbersIn(path));
        }
        if (path.startsWith("banners/")) {
            return this.banners.read(numbersIn(path), wanted);
        }
        if (path.startsWith("maps/")) {
            return this.mapPictures.read(PICTURE_OF_MAP.matcher(path).results().map(name -> Long.parseUnsignedLong(name.group(), 16)).toList());
        }
        Path own = ownPicture(path);
        if (own != null) {
            return Files.exists(own) ? new MapFile(Files.readAllBytes(own), false) : null;
        }
        String name = path.replaceFirst("^worlds/[^/]+/", "");
        String folder = path.substring(0, path.length() - name.length());
        Opened files = this.worlds.values().stream().filter(shown -> shown.path.equals(folder))
                .map(shown -> shown.files.get()).filter(Objects::nonNull).findFirst().orElse(null);
        if (files == null) {
            return null;
        }
        Matcher piece = PIECE.matcher(name);
        if (name.startsWith("tops/")) {
            return new MapFile(files.ground.topsAt(TOPS.matcher(name).results().map(place -> new GroundMap.Place(
                    Integer.parseInt(place.group(1)), Integer.parseInt(place.group(2)))).toList()), false);
        }
        if (name.startsWith("light/")) {
            return LightFiles.read(this.folder.resolve(folder), name.substring("light/".length()), wanted);
        }
        Matcher part = PART_OF_LIST.matcher(name);
        if (part.matches()) {
            return new MapFile(files.store.partOfList(Integer.parseInt(part.group(1)), Integer.parseInt(part.group(2))), false);
        }
        Matcher signs = SIGNS.matcher(name);
        if (signs.matches()) {
            return this.signs.read(files.store, Integer.parseInt(signs.group(1)), Integer.parseInt(signs.group(2)), Integer.parseInt(signs.group(3)), wanted);
        }
        Matcher texts = TEXTS.matcher(name);
        if (texts.matches()) {
            return this.texts.read(files.store, Integer.parseInt(texts.group(1)), Integer.parseInt(texts.group(2)),
                    Arrays.stream(texts.group(3).split(",")).map(Integer::parseInt).toList(), wanted);
        }
        if (piece.matches()) {
            return files.store.read(new PieceStore.Key(Integer.parseInt(piece.group(1)),
                    Integer.parseInt(piece.group(2)), Integer.parseInt(piece.group(3))), wanted, has);
        }
        return switch (name) {
            case "list.gz" -> new MapFile(files.store.listForPages(), false);
            case "rough.gz" -> new MapFile(files.ground.rough(), false);
            default -> null;
        };
    }

    private static @NotNull List<Integer> numbersIn(@NotNull String path) {
        return NUMBER.matcher(path).results().map(number -> (int) Long.parseLong(number.group())).toList();
    }

    /** Where a picture of the server's owner lies: the icon of the server, and what chats show with a link to the map. */
    private @Nullable Path ownPicture(@NotNull String name) {
        return switch (name) {
            case MapServer.ICON_OF_SERVER -> Path.of(name);
            case MapServer.PREVIEW -> this.own.resolve(name);
            default -> null;
        };
    }

    private @NotNull MapServer.Card card() {
        PrettyMapSettings now = this.settings.get();
        return new MapServer.Card(now.page().title(), now.web().link(), Files.exists(Path.of(MapServer.ICON_OF_SERVER)),
                Files.exists(this.own.resolve(MapServer.PREVIEW)), now.shortStyle(), inOrder().stream().findFirst()
                        .map(shown -> shown.wish.get().settings.look().sky()).orElse(null));
    }

    /** Null when there is no such world. No name stands for the first one. */
    private @Nullable LiveFeed feedFor(@NotNull String worldId) {
        Shown shown = worldId.isEmpty() ? inOrder().stream().findFirst().orElse(null) : this.worlds.get(worldId);
        return shown == null ? null : shown.feed;
    }

    /** What previews need of a world. No name stands for the first one, and null for one that is not here. */
    private @Nullable LinkPreviews.World worldFor(@NotNull String worldId) {
        for (Shown shown : inOrder()) {
            Opened files = shown.files.get();
            if (files != null && (worldId.isEmpty() || files.world.id().equals(worldId))) {
                WorldSettings wanted = shown.wish.get().settings;
                return new LinkPreviews.World(files.world.id(), wanted.title(), files.world.kind(), startOf(shown, wanted),
                        new LinkPreviews.Colours(wanted.look().sky(), this.settings.get().page().look().accentColour()),
                        (level, x, z) -> files.store.read(new PieceStore.Key(level, x, z), -1, -1));
            }
        }
        return null;
    }

    /** What {@link WebApi} can tell of: worlds whose files are open. */
    private @NotNull List<WebApi.Shown> openWorlds() {
        List<WebApi.Shown> open = new ArrayList<>();
        for (Shown shown : inOrder()) {
            Opened files = shown.files.get();
            if (files != null) {
                open.add(new WebApi.Shown(files.world, shown.wish.get().settings.title(), files.ground, shown.feed));
            }
        }
        return open;
    }

    /** How high a place is, or null where nothing is drawn. From any thread, and without a look at the disk. */
    public @Nullable Heights heightsAt(@NotNull String worldId, int x, int z) {
        Shown shown = this.worlds.get(worldId);
        Opened files = shown == null ? null : shown.files.get();
        return files == null ? null : files.ground.heightsAt(x, z);
    }

    private void tell(@NotNull MapWorker.Change change) {
        LiveFeed feed = feedFor(change.world());
        if (feed != null) {
            feed.sendChange(() -> json(change), change.version());
        }
    }

    private void addVersions(@NotNull JsonObject json) {
        try {
            json.addProperty("shapes", this.shapes.version());
            json.addProperty("props", this.props.version());
            json.addProperty("banners", this.banners.version());
            json.addProperty("signs", this.signs.version());
            json.addProperty("displayTexts", this.texts.version());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** What the page has to know before anything else. */
    private @NotNull String about() {
        return about(true);
    }

    private @NotNull String about(boolean hasStyle) {
        PrettyMapSettings now = this.settings.get();
        JsonObject json = PageNews.of(now.page());
        PageNews.add(json, now.messages());
        if (!now.server().night()) {
            json.addProperty("hasNight", false);
        }
        // index.html has it in another place already
        if (hasStyle && !now.shortStyle().isEmpty()) {
            json.addProperty("style", now.shortStyle());
        }
        addVersions(json);
        JsonArray list = new JsonArray();
        for (Shown shown : this.opening.isEmpty() ? inOrder() : List.<Shown>of()) {
            Opened files = shown.files.get();
            if (files != null) {
                list.add(about(shown, files.world));
            }
        }
        json.add("worlds", list);
        return json.toString();
    }

    /** How a world looks at first. Without a wish of its owner, a world of which little is there yet shows that. */
    private static int @NotNull [] startOf(@NotNull Shown shown, @NotNull WorldSettings wanted) {
        int[] start = wanted.start().numbers(wanted);
        Opened files = shown.files.get();
        if (!wanted.start().equals(StartSettings.WHOLE_WORLD) || files == null) {
            return start;
        }
        // Counted first, as a large world has a few hundred thousand
        List<PieceStore.Key> drawn = files.store.countOf(LITTLE) > MOST_LITTLE ? List.of() : files.store.firstOf(LITTLE, MOST_LITTLE).stream().map(PieceStore.State::key).toList();
        if (drawn.isEmpty()) {
            return start;
        }
        IntSummaryStatistics x = drawn.stream().mapToInt(PieceStore.Key::x).summaryStatistics();
        IntSummaryStatistics z = drawn.stream().mapToInt(PieceStore.Key::z).summaryStatistics();
        int blocks = (Math.max(x.getMax() - x.getMin(), z.getMax() - z.getMin()) + 1) * LITTLE_BLOCKS;
        return blocks > start[2] / 2 ? start : new int[] {(x.getMin() + x.getMax() + 1) * LITTLE_BLOCKS / 2,
                (z.getMin() + z.getMax() + 1) * LITTLE_BLOCKS / 2, blocks, start[3]};
    }

    /** What index.html brings along: the same, and for each folder the files of the coarsest level. */
    private @NotNull MapServer.Known known() {
        // Asked first: a world that comes in the meantime may lack in there, but not in the files
        String about = about(false);
        JsonObject rough = new JsonObject();
        for (Shown shown : inOrder()) {
            Opened files = shown.files.get();
            if (files == null) {
                continue;
            }
            JsonArray numbers = new JsonArray();
            files.store.firstOf(COARSEST, MOST_COARSE).forEach(file ->
                    IntStream.of(file.key().x(), file.key().z(), file.version()).forEach(numbers::add));
            rough.add(shown.path, numbers);
        }
        Map<String, byte[]> brought = brought();
        return new MapServer.Known("{\"about\":" + about + ",\"rough\":" + rough + ",\"brought\":"
                + new Gson().toJson(brought.keySet()) + "}", brought, card());
    }

    /** The files that the first picture of the first world needs, by their addresses. None when they are large. */
    private @NotNull Map<String, byte[]> brought() {
        Shown shown = inOrder().stream().filter(world -> world.files.get() != null).findFirst().orElse(null);
        if (shown == null || !this.opening.isEmpty()) {
            return Map.of();
        }
        MapArea area = shown.files.get().world.area();
        int[] start = startOf(shown, shown.wish.get().settings);
        int x = Math.clamp(start[0], area.west(), area.west() + area.size() * Patch.Ground.SPOT - 1) >> PLACE_BITS;
        int z = Math.clamp(start[1], area.north(), area.north() + area.size() * Patch.Ground.SPOT - 1) >> PLACE_BITS;
        // The list first: heights that are newer than it do no harm, older ones would stay
        Map<String, byte[]> files = new LinkedHashMap<>();
        try {
            for (String name : new String[] {"list.gz", "rough.gz", "tops/" + x + "_" + z + ".gz"}) {
                MapFile file = read(shown.path + name, -1, -1);
                if (file != null) {
                    files.put("data/" + shown.path + name, file.packed());
                }
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not read the first files of the map, so the page opens a little slower.", ex);
            return Map.of();
        }
        return files.values().stream().mapToInt(file -> file.length).sum() > MOST_BROUGHT ? Map.of() : files;
    }

    private static @NotNull JsonObject about(@NotNull Shown shown, @NotNull MapWorld world) {
        WorldSettings wanted = shown.wish.get().settings;
        MapArea area = world.area();
        JsonObject json = new JsonObject();
        json.addProperty("id", world.id());
        json.addProperty("name", wanted.title());
        json.addProperty("kind", world.kind().name().toLowerCase(Locale.ROOT));
        json.addProperty("folder", shown.path);
        json.add("middle", new Gson().toJsonTree(new int[] {area.middleX(), area.middleZ()}));
        json.addProperty("radius", area.reach());
        if (!area.isRound()) {
            json.add("half", new Gson().toJsonTree(new int[] {area.radius(), area.radiusZ()}));
        }
        json.addProperty("sea", area.seaLevel());
        json.addProperty("west", area.west());
        json.addProperty("north", area.north());
        json.addProperty("size", area.size());
        if (wanted.globe() != null) {
            json.addProperty("globe", wanted.globe());
        }
        json.add("start", new Gson().toJsonTree(startOf(shown, wanted)));
        if (wanted.start().isFlying()) {
            json.addProperty("startsFlying", true);
        }
        PageNews.add(json, wanted);
        return json;
    }

    private @NotNull String json(@NotNull MapWorker.Change change) {
        JsonArray files = new JsonArray();
        for (PieceStore.State file : change.files()) {
            files.add(new Gson().toJsonTree(new int[] {file.key().level(), file.key().x(), file.key().z(),
                    file.pieces(), file.version()}));
        }
        JsonObject json = new JsonObject();
        addVersions(json);
        json.add("files", files);
        json.addProperty("version", change.version());
        // Without either of these the page loads all heights again
        if (change.tops().areFew()) {
            json.add("tops", new Gson().toJsonTree(change.tops().heights().stream().flatMapToLong(LongStream::of).toArray()));
        } else if (!change.tops().places().isEmpty()) {
            json.add("places", new Gson().toJsonTree(change.tops().places().stream().map(place -> place.x() + "_" + place.z()).toList()));
        }
        return json.toString();
    }

    public @NotNull MapWorker worker() {
        return this.worker;
    }

    /** The name of a world for people. */
    public @NotNull String titleOf(@NotNull String worldId) {
        Shown shown = this.worlds.get(worldId);
        return shown == null ? worldId : shown.wish.get().settings.title();
    }

    /** How many bytes all worlds take on the disk, roughly. Reads folders, so not for the main thread. */
    public long diskUse() throws IOException {
        return DiskUse.of(this.folder);
    }

    /** How many pages are open. */
    public int pages() {
        return this.worlds.values().stream().mapToInt(shown -> shown.feed.pages()).sum();
    }

    /** Whether anybody from outside the owner's network has opened the page since the start. */
    public boolean wasOpenedFromOutside() {
        return this.server.visits().fromOutside();
    }

    /** Whether this place of a world is on the map. */
    public boolean shows(@NotNull String worldId, int x, int z) {
        MapWorld world = world(worldId);
        return world != null && world.area().holdsBlock(x, z);
    }

    /** The port that is open, or -1. */
    public int port() {
        return this.server.port();
    }

    /**
     * Goes by what web.yml says now. When its address, port or certificate cannot be used, the old ones stay.
     *
     * @return whether the address is another one now
     */
    public boolean moveToSettings() throws IOException {
        this.visitorRules = this.settings.get().web().rules();
        return this.server.moveTo(this.settings.get().web().webAddress());
    }

    @Override
    public void close() {
        this.worker.stop();
        this.feeds.values().forEach(LiveFeed::closeAll);
        this.server.close();
        this.previews.close();
        try {
            this.thread.join(STOP_WITHIN);
            if (this.thread.isAlive()) {
                this.logger.severe("The map did not stop drawing in time.");
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        this.heads.close();
    }
}
