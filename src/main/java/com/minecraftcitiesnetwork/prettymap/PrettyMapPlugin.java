package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.build.DrawnArea;
import com.minecraftcitiesnetwork.prettymap.build.Land;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.build.Props;
import com.minecraftcitiesnetwork.prettymap.command.MapOwner;
import com.minecraftcitiesnetwork.prettymap.command.PrettyMapCommand;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import com.minecraftcitiesnetwork.prettymap.marker.bukkit.MarkerService;
import com.minecraftcitiesnetwork.prettymap.memory.BlockDefaults;
import com.minecraftcitiesnetwork.prettymap.memory.ServerBiomes;
import com.minecraftcitiesnetwork.prettymap.memory.WorldWatch;
import com.minecraftcitiesnetwork.prettymap.settings.Choices;
import com.minecraftcitiesnetwork.prettymap.settings.OldFolder;
import com.minecraftcitiesnetwork.prettymap.settings.PluginFolder;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.SettingsFile;
import com.minecraftcitiesnetwork.prettymap.settings.SettingsLoader;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import com.minecraftcitiesnetwork.prettymap.shape.ClientJar;
import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import com.minecraftcitiesnetwork.prettymap.shape.PackCopies;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import com.minecraftcitiesnetwork.prettymap.web.PagePart;
import com.minecraftcitiesnetwork.prettymap.web.WorldClock;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.apache.logging.log4j.core.config.Configurator;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLinksSendEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.eclipse.jetty.util.Jetty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class PrettyMapPlugin extends JavaPlugin implements Listener, MapOwner, ItemIcons.Packs {

    /** All its packages begin like this one, wherever the jar has put them. */
    private static final String JETTY = Jetty.class.getPackageName().replaceFirst("\\.util$", "");
    private static final long SECOND = 20;
    /** So many markers that were left out are named in the chat. */
    private static final int MOST_PROBLEMS = 5;
    /** The layers that the page itself has, by their ids there. */
    private static final Map<String, String> PAGE_LAYERS = new TreeMap<>(Map.of(":colours", "Height colours", ":lines", "Contour lines",
            ":sea", "Sea level", ":maps", "Grid of in-game maps", ":globe", "Globe",
            ":time", "Day and night", ":texts", "Text displays"));

    /** So long after the first reload the second one counts as a yes. */
    private static final long SURE_WITHIN = TimeUnit.MINUTES.toNanos(5);

    /** @param name what the settings called it when it came */
    private record Shown(@NotNull String name, @NotNull WorldWatch.Watch watch) {
    }

    private record Doubt(@NotNull MapWorld next, long since) {
    }

    private final AtomicReference<PrettyMapSettings> settings = new AtomicReference<>();
    /** What the log says already of the owner's files for the page. */
    private final AtomicReference<List<String>> toldOfPage = new AtomicReference<>(List.of());
    private volatile PrettyMap map;
    private volatile boolean isBusy;
    private volatile boolean isStopped;
    /** What the owner wants, also while there is no map. */
    private volatile boolean isPaused;
    private PackCopies packCopies;
    /** The game itself, which lies below all resource packs. Null until the map starts. */
    private volatile Path game;
    /** Main thread only. */
    private boolean hasBegun;
    private boolean isStarting;
    private PluginFolder folder;
    private SettingsLoader loader;
    private Choices choices;
    private BlockDefaults defaults;
    private MarkerService markers;
    private Modules modules;
    /** The last time somebody asked for it, which may still go on. Main thread only. */
    private @Nullable CompletableFuture<Long> diskUse;
    /** The worlds that are on the map or on their way, by their ids. Main thread only. */
    private final Map<String, Shown> shown = new HashMap<>();
    /** Areas that would delete land, by the ids of their worlds, until somebody says so once more. */
    private final Map<String, Doubt> doubts = new ConcurrentHashMap<>();
    /** What modules want drawn, by the ids of worlds. Main thread only. */
    private final Map<String, Land> lands = new HashMap<>();
    private final Map<String, Props> props = new HashMap<>();
    /** What modules added to the page, by its name, and who of them hears of each world. Main thread only. */
    private final Map<String, PagePart> parts = new TreeMap<>();
    private final Map<String, BiConsumer<World, LiveFeed>> partWorlds = new TreeMap<>();
    /** The worlds that are on the map. Main thread only. */
    private final Map<World, LiveFeed> feeds = new LinkedHashMap<>();
    private final Map<World, WorldClock> clocks = new HashMap<>();
    private final SmallSteps smallSteps = new SmallSteps((work, ticks) -> getServer().getScheduler().runTaskLater(this, work, ticks));
    /** Resource packs of modules, by the names of those. Main thread only. */
    private final Map<String, Path> packs = new TreeMap<>();

    @Override
    public void onEnable() {
        this.folder = new PluginFolder(getDataFolder().toPath());
        this.loader = new SettingsLoader(this.folder, getLogger());
        try {
            OldFolder.move(this.folder, getLogger());
            World first = getServer().getWorlds().getFirst();
            Worlds.FirstArea area = Worlds.firstArea(first);
            String about = area.describe(first.getName());
            if (this.loader.writeFirst(first.getName(), area.middleX(), area.middleZ(), area.radius()) && about != null) {
                getLogger().info(about);
            }
            this.choices = new Choices(this.folder);
            this.settings.set(this.loader.loadToFollow().with(this.choices));
            this.isPaused = this.choices.isPaused();
            this.packCopies = new PackCopies(this.folder.packs(), getLogger());
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not read the settings, so PrettyMap is disabled.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        // Jetty tells about every address it opens, and so does the map
        Configurator.setLevel(JETTY, org.apache.logging.log4j.Level.WARN);
        this.markers = new MarkerService(this, this.folder.settings(), (world, x, z) -> {
            PrettyMap running = this.map;
            return running == null ? null : running.heightsAt(world, x, z);
        });
        this.markers.start();
        this.modules = new Modules(this);
        this.modules.load();
        PrettyMapCommand command = new PrettyMapCommand(this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS,
                event -> register(event.registrar(), command.root()));
        getServer().getPluginManager().registerEvents(this, this);
        if (this.settings.get().server().acceptMojangDownload()) {
            begin(isRunning -> { });
        } else {
            PrettyMapCommand.tell(getServer().getConsoleSender(), PrettyMapCommand.askToAccept(this.settings.get().web().port()));
        }
    }

    /**
     * Starts the map, once the owner has agreed to the download. After a failure it can be tried again. Main thread only.
     *
     * @param done hears whether the map runs now, on the main thread
     */
    private void begin(@NotNull Consumer<Boolean> done) {
        this.isStarting = true;
        String minecraft = getServer().getMinecraftVersion();
        if (!this.hasBegun) {
            this.hasBegun = true;
            beginOnce();
        }
        // Downloading takes seconds, which the server must not wait for
        getServer().getScheduler().runTaskAsynchronously(this, () -> start(minecraft, done));
    }

    private void beginOnce() {
        getServer().getScheduler().runTaskTimer(this, () -> {
            this.isBusy = getServer().getAverageTickTime() > this.settings.get().server().pauseAboveMspt();
            long now = System.nanoTime();
            this.feeds.forEach((world, feed) -> {
                // It may have been unloaded and loaded again since, and is another object then
                World loaded = getServer().getWorld(world.getKey());
                if (loaded != null) {
                    this.clocks.computeIfAbsent(world, any -> new WorldClock()).hear(loaded.getTime(), now, feed);
                }
            });
        }, SECOND, SECOND);
        this.defaults = BlockDefaults.ofServer();
        // Before the map, so that it knows from the beginning what modules want
        this.modules.start();
    }

    /** Where modules do what takes many steps on the main thread, so that all of them together take little of a tick. */
    public @NotNull SmallSteps smallSteps() {
        return this.smallSteps;
    }

    /** What lies where in the folder of this plugin. */
    public @NotNull PluginFolder folder() {
        return this.folder;
    }

    /** The settings of a module, which come with it as config.yml. */
    public @NotNull SettingsFile settingsOf(@NotNull String module, @NotNull Class<?> entry) {
        return SettingsFile.ofModule(this.folder, module, entry, getLogger());
    }

    @Override
    public @NotNull State state() {
        return this.map != null ? State.RUNNING : this.isStarting ? State.STARTING
                : this.settings.get().server().acceptMojangDownload() ? State.FAILED : State.NOT_ACCEPTED;
    }

    @Override
    public @Nullable PrettyMap map() {
        return this.map;
    }

    @Override
    public @NotNull PrettyMapSettings settings() {
        return this.settings.get();
    }

    @Override
    public void accept(@NotNull Consumer<Boolean> done) {
        this.isStarting = true;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            boolean isKept = keep(Choices::acceptDownload);
            onMainThread(() -> {
                this.isStarting = false;
                if (isKept) {
                    begin(done);
                } else {
                    done.accept(false);
                }
            });
        });
    }

    @Override
    public void chooseLink(@NotNull String link, @NotNull Consumer<String> answer) {
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            boolean isAddress = isAddress(link);
            boolean isKept = isAddress && keep(choices -> choices.chooseLink(link));
            String now = this.settings.get().web().link();
            onMainThread(() -> answer.accept(!isAddress ? "That is not an address. Use one like https://map.example.com."
                    : isKept && now.contains(link) ? "/prettymap now links to " + now + "."
                    : isKept ? "/prettymap still links to " + now + ", because that is the link in web.yml."
                    : "Could not save the link. See the server log."));
        });
    }

    @Override
    public void pause(boolean isPaused, @NotNull Consumer<String> answer) {
        this.isPaused = isPaused;
        PrettyMap running = this.map;
        if (running != null) {
            running.worker().pause(isPaused);
        }
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            boolean isKept = keepPause();
            onMainThread(() -> answer.accept((isPaused ? "Drawing is paused. Use /prettymap resume to continue." : "Drawing continues.")
                    + (isKept ? "" : " This could not be saved, so the next restart undoes it. See the server log.")));
        });
    }

    /** Whoever comes last writes what was said last. Reads no settings, so that a mistake in them does not matter. */
    private synchronized boolean keepPause() {
        try {
            this.choices.pause(this.isPaused);
            return true;
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not save whether drawing is paused.", ex);
            return false;
        }
    }

    @Override
    public void copyPageFile(@NotNull String name, @NotNull Consumer<String> answer) {
        PrettyMap running = this.map;
        if (running == null) {
            answer.accept("The map is not running.");
            return;
        }
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            String said;
            try {
                Path copy = running.server().copyFile(name, this.folder.settings(), getPluginMeta().getVersion());
                said = copy != null ? "Copied to " + copy + "\nEdit it, then use /prettymap reload."
                        : "The page has no file named " + name + ".";
            } catch (FileAlreadyExistsException ex) {
                said = "You already have a copy: " + ex.getFile() + "\nRename it to get a new one.";
            } catch (IOException ex) {
                getLogger().log(Level.WARNING, "Could not copy " + name + ".", ex);
                said = "Could not copy it. See the server log.";
            }
            String result = said;
            onMainThread(() -> answer.accept(result));
        });
    }

    @Override
    public void findChangedFiles(@NotNull Consumer<List<String>> answer) {
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            List<String> changed = this.loader.changedFiles();
            onMainThread(() -> answer.accept(changed));
        });
    }

    @Override
    public @NotNull Map<String, Boolean> modules() {
        return this.modules.states();
    }

    @Override
    public void measure(@NotNull Consumer<@Nullable Long> answer) {
        PrettyMap measured = this.map;
        if (measured == null) {
            answer.accept(null);
            return;
        }
        if (this.diskUse == null || this.diskUse.isDone()) {
            this.diskUse = CompletableFuture.supplyAsync(() -> {
                try {
                    return measured.diskUse();
                } catch (IOException ex) {
                    getLogger().log(Level.WARNING, "Could not find out how much room the map takes on the disk.", ex);
                    return null;
                }
            }, task -> getServer().getScheduler().runTaskAsynchronously(this, task));
        }
        // With a million files on a slow disk it takes many seconds, and everything else is known at once
        this.diskUse.copy().completeOnTimeout(null, 1, TimeUnit.SECONDS).whenComplete((bytes, problem) -> onMainThread(() -> answer.accept(bytes)));
    }

    @Override
    public @NotNull Map<String, String> layers() {
        Map<String, String> layers = new LinkedHashMap<>();
        if (this.parts.containsKey("players")) {
            layers.put(":players", "Players");
        }
        layers.putAll(this.markers.layerNames());
        layers.putAll(PAGE_LAYERS);
        return layers;
    }

    private static boolean isAddress(@NotNull String link) {
        try {
            URI address = new URI(link.matches("(?i)https?://.*") ? link : "https://" + link);
            return address.getHost() != null;
        } catch (URISyntaxException ex) {
            return false;
        }
    }

    @FunctionalInterface
    private interface Choosing {
        void in(@NotNull Choices choices) throws IOException;
    }

    /** One at a time with {@link #readSettings}. */
    private synchronized boolean keep(@NotNull Choosing choosing) {
        try {
            choosing.in(this.choices);
            // A map that runs hears only of the choice, and follows the files with the next reload
            this.settings.set((this.map == null ? this.loader.loadToFollow() : this.loader.load()).with(this.choices));
            return true;
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not save what was chosen by command.", ex);
            return false;
        }
    }

    private void onMainThread(@NotNull Runnable action) {
        if (isEnabled()) {
            getServer().getScheduler().runTask(this, action);
        }
    }

    /** Whoever can agree to the download should not have to find that in the log. */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        if (state() == State.NOT_ACCEPTED && event.getPlayer().hasPermission(PrettyMapCommand.PERMISSION)) {
            event.getPlayer().sendMessage(PrettyMapCommand.askToAccept(this.settings.get().web().port()));
        }
    }

    /** Puts the map into the game's menu. */
    @EventHandler
    public void onLinks(@NotNull PlayerLinksSendEvent event) {
        PrettyMapSettings now = this.settings.get();
        String name = now.server().gameMenu() == null ? now.page().title() : now.server().gameMenu();
        if (this.map != null && !name.isEmpty() && !now.web().link().isEmpty() && isAddress(now.web().link())) {
            event.getLinks().addLink(Component.text(name), URI.create(now.web().link()));
        }
    }

    private void register(@NotNull Commands registrar, @NotNull LiteralArgumentBuilder<CommandSourceStack> root) {
        this.modules.addCommands(registrar, root);
        PrettyMapCommand.hideFromOthers(root);
        registrar.register(root.build(), "Link to the web map and commands to manage it", this.settings.get().server().aliases());
    }

    /**
     * Adds scripts, styles and pictures of a module to the page. Main thread only.
     *
     * @param onWorld gets each world that is on the map or comes later, and where to tell pages of it something
     */
    public void addPart(@NotNull PagePart part, @NotNull BiConsumer<World, LiveFeed> onWorld) throws IOException {
        if (this.parts.putIfAbsent(part.name(), part) != null) {
            throw new IllegalStateException("The page has a part named " + part.name() + " already");
        }
        this.partWorlds.put(part.name(), onWorld);
        this.feeds.forEach(onWorld);
        showParts();
    }

    /** Main thread only. */
    public void removePart(@NotNull String name) {
        // Modules take back what they did when the server stops. Pages shall keep it until the server is back
        if (this.isStopped || this.parts.remove(name) == null) {
            return;
        }
        this.partWorlds.remove(name);
        this.feeds.values().forEach(feed -> feed.forget(name));
        showParts();
    }

    private void showParts() {
        PrettyMap running = this.map;
        if (running != null) {
            running.showParts(this.parts.values());
            logOwnFiles(running);
        }
    }

    /** Whether a file of the owner can be used also depends on the modules, so this comes after each change of either. */
    private void logOwnFiles(@NotNull PrettyMap running) {
        List<String> now = running.aboutOwnFiles();
        if (!now.equals(this.toldOfPage.getAndSet(now))) {
            List<String> problems = running.server().ownProblems();
            now.forEach(text -> getLogger().log(problems.contains(text) ? Level.WARNING : Level.INFO, text));
        }
    }

    /**
     * Draws only a part of a world from now on, for a module that knows where it should end. What lies beyond goes from
     * the map, and comes back with null. Main thread only.
     */
    public void showLand(@NotNull World world, @Nullable Land land) {
        if (this.isStopped) {
            // Modules take back what they did when the server stops, but the map has to stay as it is
            return;
        }
        String id = Worlds.idOf(world);
        if (land == null ? this.lands.remove(id) == null : land.equals(this.lands.put(id, land))) {
            return;
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.worker().showOnly(id, land);
        }
    }

    /** Whether land is drawn there, for a module that must not tell of what lies outside the map. Main thread only. */
    public boolean isOnMap(@NotNull World world, int x, int z) {
        PrettyMap running = this.map;
        String id = Worlds.idOf(world);
        Land land = this.lands.get(id);
        return running != null && running.shows(id, x, z) && (land == null || land.holds(x, z));
    }

    /**
     * Shows what stands in a world without being a block, for a module that knows of it. Nothing of that world is drawn
     * until {@link Props#isReady}. Main thread only.
     *
     * @param props null for nothing
     */
    public void showProps(@NotNull World world, @Nullable Props props) {
        if (this.isStopped) {
            return;
        }
        String id = Worlds.idOf(world);
        if (props == null) {
            this.props.remove(id);
        } else {
            this.props.put(id, props);
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.worker().showProps(id, props);
        }
    }

    /**
     * The PNG file of a texture as players see it, for a module that shows it on the page. Null when there is none, or not yet,
     * as after a start. From any thread.
     *
     * @param id such as {@code entity/equipment/wings/elytra}
     */
    public byte @Nullable [] texture(@NotNull String id) throws IOException {
        PrettyMap running = this.map;
        return running == null ? null : running.texture(id);
    }

    /**
     * Draws items as players see them in an inventory, for a module that shows them on the page. From any thread but the main
     * one, as it reads files. {@code marker.ItemIcons} makes icons of them.
     *
     * @return a number that is another one once the resource packs may be others, or -1 when nothing can be drawn yet
     */
    @Override
    public int drawItems(@NotNull Consumer<ItemPictures> use) throws IOException {
        PrettyMap running = this.map;
        if (running == null) {
            return -1;
        }
        int edition = running.packs().edition();
        running.packs().drawItems(use);
        return edition;
    }

    /** What {@link #drawItems} would return now. */
    @Override
    public int looksOfItems() {
        PrettyMap running = this.map;
        return running == null ? -1 : running.packs().edition();
    }

    /**
     * Lays the resource pack of a module before those of the settings. When its content is another one, it has to be
     * named again. The file must not change after that, so that calls for a new file. Main thread only.
     *
     * @param pack null for none
     */
    public void usePack(@NotNull String module, @Nullable Path pack) {
        if (this.isStopped) {
            return;
        }
        if (pack == null) {
            this.packs.remove(module);
        } else {
            this.packs.put(module, pack);
        }
        PrettyMap running = this.map;
        if (running != null) {
            running.usePacks(List.copyOf(this.packs.values()));
        }
    }

    private void start(@NotNull String minecraft, @NotNull Consumer<Boolean> done) {
        try {
            this.game = ClientJar.get(this.folder.cache(), minecraft);
            List<Path> packs = this.packCopies.open(this.settings.get().server().resourcePacks(),
                    problem -> getLogger().warning(problem + " Drawing without it."));
            PrettyMap started = new PrettyMap(this.settings, mapFolder(), this.folder.settings(),
                    new PrettyMap.Surroundings(aboveGame(packs), this.defaults, ServerBiomes.read(getLogger()),
                            getServer().getLevelDirectory().resolve("data/minecraft/maps"), () -> this.isBusy),
                    this.markers, getLogger());
            synchronized (this) {
                if (this.isStopped) {
                    started.close();
                    return;
                }
                this.map = started;
            }
            if (started.port() >= 0) {
                getLogger().info(this.settings.get().web().webAddress().describe(started.port()));
            }
            // The server runs this after all plugins have started, so the worlds they make are there by then
            getServer().getScheduler().runTask(this, () -> {
                started.worker().pause(this.isPaused);
                if (this.isPaused) {
                    getLogger().info("Drawing is paused. Use /prettymap resume to continue.");
                }
                this.lands.forEach(started.worker()::showOnly);
                this.props.forEach(started.worker()::showProps);
                started.start(List.copyOf(this.packs.values()));
                showParts();
                followWorlds(getLogger()::severe, true);
                this.markers.readFiles(problems -> { });
                this.isStarting = false;
                done.accept(true);
            });
        } catch (IOException | RuntimeException ex) {
            getLogger().log(Level.SEVERE, "The map could not start.", ex);
            onMainThread(() -> {
                this.isStarting = false;
                done.accept(false);
            });
        }
    }

    private @NotNull List<Path> aboveGame(@NotNull List<Path> packs) {
        List<Path> all = new ArrayList<>(packs);
        all.add(this.game);
        return all;
    }

    /** Nothing is ever moved there or deleted elsewhere, so the owner has to hear that a map lies where it is no longer used. */
    private @NotNull Path mapFolder() {
        Path usual = this.folder.map();
        Path wanted = this.folder.map(this.settings.get().server().mapFolder()).toAbsolutePath();
        if (!wanted.equals(usual.toAbsolutePath())) {
            getLogger().info("The map is stored in " + wanted + ".");
            if (Files.isDirectory(usual) && !PrettyMap.isMap(wanted)) {
                getLogger().warning("There is no map in that folder, so the whole map is drawn again. To keep your old map, stop the server and move the contents of "
                        + usual + " there.");
            }
        }
        return wanted;
    }

    /** Some plugins make their worlds late. */
    @EventHandler
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        if (this.map == null) {
            return;
        }
        followWorlds(problem -> { }, false);
        this.markers.readFiles(problems -> { });
    }

    /**
     * Makes the worlds on the map those of the settings, as far as the server has them now. Main thread only.
     *
     * @param answer  hears what is not as the settings want it
     * @param isAsked whether somebody asked for that. Otherwise worlds that are on the map keep their areas, as nobody would hear the question whether land may go
     */
    private void followWorlds(@NotNull Consumer<String> answer, boolean isAsked) {
        PrettyMap running = this.map;
        if (running == null) {
            return;
        }
        List<WorldSettings> all = this.settings.get().worlds();
        Set<String> names = new HashSet<>();
        Map<String, PrettyMap.Wish> wishes = new HashMap<>();
        Map<String, Runnable> found = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) {
            WorldSettings wanted = all.get(i);
            names.add(wanted.world());
            World world = Worlds.find(getServer(), wanted.world());
            if (world == null) {
                answer.accept("There is no world named " + wanted.world() + ". Change it in worlds.yml, unless a plugin loads that world later.");
                continue;
            }
            MapWorld next = asLargeAsPossible(running, Worlds.describe(world, wanted), i, wanted.title(), answer);
            if (next == null) {
                continue;
            }
            PrettyMap.Wish wish = new PrettyMap.Wish(i, wanted);
            if (wishes.putIfAbsent(next.id(), wish) != null) {
                answer.accept(wanted.world() + " is in worlds.yml more than once. Only the first entry is used.");
                continue;
            }
            Shown before = this.shown.get(next.id());
            if (before == null) {
                Shown now = new Shown(wanted.world(), WorldWatch.start(this, world, next, this.defaults));
                this.shown.put(next.id(), now);
                found.put(next.id(), () -> add(running, world, next, wish, now));
            } else {
                MapWorld drawn = running.world(next.id());
                if (drawn == null) {
                    answer.accept("The map of " + wanted.title() + " is still loading. If you changed its area, use /prettymap reload again in a moment.");
                } else if (isAsked && !drawn.equals(next)) {
                    getServer().getScheduler().runTaskAsynchronously(this, () -> change(running, next, wish, before, answer));
                }
            }
        }
        running.expect(found.keySet());
        running.showSettings(wishes);
        found.values().forEach(add -> getServer().getScheduler().runTaskAsynchronously(this, add));
        this.shown.entrySet().removeIf(entry -> {
            // One that the server has unloaded for a while still stands in the settings
            boolean isGone = !wishes.containsKey(entry.getKey()) && !names.contains(entry.getValue().name);
            if (isGone) {
                running.remove(entry.getKey());
                entry.getValue().watch.stop();
            }
            return isGone;
        });
    }

    /** The world as the settings want it. When the server has too little memory for that, it stays as it was drawn, such as by an older version that did not go so far. Null when nothing was. */
    private @Nullable MapWorld asLargeAsPossible(@NotNull PrettyMap running, @NotNull MapWorld next, int place, @NotNull String title, @NotNull Consumer<String> answer) {
        long memory = Runtime.getRuntime().maxMemory();
        String tooLarge = Worlds.tooLarge(title, next.area(), memory);
        if (tooLarge == null) {
            return next;
        }
        MapArea before = null;
        try {
            before = running.areaBefore(next, place);
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read the old area of the map of " + next.id() + ".", ex);
        }
        if (before == null || Worlds.tooLarge(title, before, memory) != null) {
            answer.accept(tooLarge);
            return null;
        }
        answer.accept(tooLarge + " Until then it keeps its old area.");
        return new MapWorld(next.id(), next.regions(), before, next.sight());
    }

    private void add(@NotNull PrettyMap running, @NotNull World world, @NotNull MapWorld next, @NotNull PrettyMap.Wish wish,
                     @NotNull Shown shown) {
        try {
            MapWorld kept = running.withoutLoss(next, wish.place());
            LiveFeed feed = running.add(kept, wish, shown.watch);
            this.markers.open(next.id(), feed);
            onMainThread(() -> {
                if (!kept.equals(next) && this.shown.get(next.id()) == shown) {
                    shown.watch.show(kept.area());
                }
                // One that was here before comes back with the same feed
                if (this.feeds.put(world, feed) == null) {
                    this.partWorlds.values().forEach(part -> part.accept(world, feed));
                }
            });
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not open the map of " + next.id() + ".", ex);
        }
    }

    /** Draws a world with another area, or asks first when that would delete land. Not on the main thread. */
    private void change(@NotNull PrettyMap running, @NotNull MapWorld next, @NotNull PrettyMap.Wish wish, @NotNull Shown shown,
                        @NotNull Consumer<String> answer) {
        try {
            int lost = running.lostBy(next);
            MapWorld drawn = running.world(next.id());
            String growth = drawn != null && DrawnArea.wasCut(drawn.area(), next.area()) ? PrettyMap.aboutGrowth(drawn.area(), next.area()) : null;
            long now = System.nanoTime();
            Doubt before = this.doubts.remove(next.id());
            boolean isSure = before != null && before.next.equals(next) && now - before.since < SURE_WITHIN;
            if ((lost > 0 || growth != null) && !isSure) {
                this.doubts.put(next.id(), new Doubt(next, now));
                onMainThread(() -> answer.accept(lost > 0 ? "The new area of " + wish.settings().title() + " would delete " + PrettyMap.inWords(lost)
                        + " from the map. Use /prettymap reload again within five minutes to confirm."
                        : "The map of " + wish.settings().title() + " would become larger. " + growth + " Use /prettymap reload again within five minutes to confirm."));
                return;
            }
            onMainThread(() -> {
                if (this.shown.get(next.id()) != shown) {
                    return;
                }
                shown.watch.show(next.area());
                getServer().getScheduler().runTaskAsynchronously(this, () -> {
                    try {
                        running.add(next, wish, shown.watch);
                    } catch (IOException ex) {
                        getLogger().log(Level.SEVERE, "Could not change the map of " + next.id() + ".", ex);
                    }
                });
                answer.accept("The map of " + wish.settings().title() + " now uses its new settings.");
            });
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Could not read the old area of the map of " + next.id() + ", so it stays as it is.", ex);
        }
    }

    /** @param answer hears of the settings and the address first, and of the markers when they are read */
    @Override
    public void reload(@NotNull Consumer<String> answer) {
        // Reading files and opening a port may take long, which the server must not wait for
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            List<String> said = new ArrayList<>();
            boolean isRead = readSettings(said);
            boolean isAgreed = this.settings.get().server().acceptMojangDownload();
            if (!isEnabled()) {
                return;
            }
            getServer().getScheduler().runTask(this, () -> {
                said.forEach(answer);
                if (this.map == null) {
                    if (isAgreed && !this.isStarting) {
                        begin(isRunning -> answer.accept(isRunning ? "The map is running."
                                : "The map could not start. See the server log."));
                    }
                    answer.accept(isAgreed ? "The map is starting." : "Use /prettymap accept to start the map.");
                    return;
                }
                if (isRead) {
                    followWorlds(answer, true);
                    this.markers.readFiles(problems -> answer.accept(aboutMarkers(problems)));
                    this.modules.reload(answer);
                }
            });
        });
    }

    /** One at a time, or an older address could win. */
    private synchronized boolean readSettings(@NotNull List<String> said) {
        try {
            this.settings.set(this.loader.loadToFollow().with(this.choices));
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read the settings, so the old ones stay.", ex);
            said.add(ex.getMessage() + "\nAll settings and markers stay as they were.");
            return false;
        }
        PrettyMap running = this.map;
        if (running == null) {
            said.add("Reloaded the settings.");
            return true;
        }
        said.add("Reloaded the settings.");
        readPacksAgain(running, said);
        running.readOwnFiles();
        logOwnFiles(running);
        said.addAll(running.aboutOwnFiles());
        try {
            if (running.moveToSettings()) {
                said.add(this.settings.get().web().webAddress().describe(running.port()));
            }
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not open the map at its new address.", ex);
            said.add(this.settings.get().web().webAddress().explain(ex)
                    + (running.port() < 0 ? "" : " Until then it stays on port " + running.port() + "."));
        }
        return true;
    }

    private void readPacksAgain(@NotNull PrettyMap running, @NotNull List<String> said) {
        List<Path> packs = null;
        try {
            packs = this.packCopies.renew(this.settings.get().server().resourcePacks());
            if (packs != null) {
                said.add("Reloaded the resource packs. If blocks look different, the whole map is drawn again.");
            }
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not read the resource packs, so the old ones stay.", ex);
            said.add(ex.getMessage() + " The old resource packs stay.");
        }
        running.showLooks(packs == null ? null : aboveGame(packs));
    }

    private static @NotNull String aboutMarkers(@Nullable List<String> problems) {
        if (problems == null) {
            return "Could not read markers.yml or the icons, so the old ones stay. See the server log.";
        }
        if (problems.isEmpty()) {
            return "Reloaded the markers and icons.";
        }
        return "Reloaded the markers and icons, but left out " + problems.size() + ":\n"
                + String.join("\n", problems.subList(0, Math.min(problems.size(), MOST_PROBLEMS)))
                + (problems.size() > MOST_PROBLEMS ? "\nThe others are in the server log." : "");
    }

    /**
     * Paper keeps the object of every plugin that it ever had, also when somebody loads the plugin anew while the server
     * runs. So this one must not keep anything large.
     */
    @Override
    public void onDisable() {
        PrettyMap running;
        synchronized (this) {
            this.isStopped = true;
        }
        if (this.modules != null) {
            this.modules.stop();
        }
        synchronized (this) {
            running = this.map;
            this.map = null;
        }
        if (this.markers != null) {
            this.markers.stop();
        }
        if (running != null) {
            running.close();
        }
        if (this.markers != null) {
            this.markers.close();
        }
        letGo();
    }

    private void letGo() {
        this.modules = null;
        this.smallSteps.stop();
        this.shown.values().forEach(world -> world.watch.stop());
        List.of(this.shown, this.doubts, this.lands, this.props, this.parts, this.partWorlds, this.feeds, this.clocks, this.packs)
                .forEach(Map::clear);
    }
}
