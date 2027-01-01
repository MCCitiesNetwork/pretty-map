package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.steps.KeptMarkers;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import com.minecraftcitiesnetwork.prettymap.steps.Sought;
import com.minecraftcitiesnetwork.prettymap.steps.ToRead;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import me.ryanhamshire.GriefPrevention.Claim;
import me.ryanhamshire.GriefPrevention.GriefPrevention;
import me.ryanhamshire.GriefPrevention.events.ClaimChangeEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimCreatedEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimDeletedEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimEvent;
import me.ryanhamshire.GriefPrevention.events.ClaimTransferEvent;
import me.ryanhamshire.GriefPrevention.events.MultiClaimEvent;
import me.ryanhamshire.GriefPrevention.events.TrustChangedEvent;
import net.kyori.adventure.key.Key;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * GriefPrevention's claims on the map, from {@link #start} until {@link #close}. Main thread only.
 *
 * <p>After a change only the claims that GriefPrevention names are read again. All of them are read now and then, a little in each
 * tick.
 */
final class ClaimMap implements AutoCloseable {

    private static final int TICKS_BETWEEN_LOOKS = 20;
    /** Whatever happens to a claim, one of these is told. A changed size is a kind of the first. */
    private static final List<Class<? extends Event>> CHANGES = List.of(ClaimChangeEvent.class, ClaimCreatedEvent.class,
            ClaimDeletedEvent.class, ClaimTransferEvent.class, TrustChangedEvent.class);

    private final PrettyMapPlugin plugin;
    private final Server server;
    private final Logger logger;
    private final ExecutorService worker;
    private final MarkerLayer layer;
    /** Only the worker asks for them. */
    private final Names names;
    private final KeptMarkers<Land> shown;
    private ClaimReader reader;
    private KeptMarkers.Look<Land> look;
    private int secondsBetweenAll;
    private final Listener changes = new Listener() {
    };
    private final BukkitTask looks;
    /** The claims that GriefPrevention has named since the last look. */
    private final Set<Claim> changed = Collections.newSetFromMap(new IdentityHashMap<>());
    private final ToRead<Long> toRead = new ToRead<>(1, TICKS_BETWEEN_LOOKS);
    private Reading reading;
    private String lastProblem = "";

    /** What is being read. What changes meanwhile is read at the next look. */
    private final class Reading implements SmallSteps.Work {

        private final ClaimReader reader = ClaimMap.this.reader;
        private final KeptMarkers.Look<Land> look = ClaimMap.this.look;
        private final ToRead.Look<Long> when;
        /** Null for all. */
        private final Set<Long> asked;
        /** Null until the first step, as copying them all takes a while. */
        private @Nullable Sought<Claim> left;
        private final Set<Key> worlds = new HashSet<>();
        private final Map<World, Where> open = new HashMap<>();
        private final List<KeptMarkers.Found<Land>> found = new ArrayList<>();

        private Reading(@NotNull ToRead.Look<Long> when) {
            this.when = when;
            this.asked = when.asked();
            for (World world : ClaimMap.this.server.getWorlds()) {
                this.worlds.add(world.getKey());
                Where where = new Where(world.getKey(), world.getName());
                if (this.reader.mayShow(where)) {
                    this.open.put(world, where);
                }
            }
        }

        @Override
        public boolean goOn() {
            if (ClaimMap.this.reading != this) {
                return false;
            }
            try {
                if (this.left == null) {
                    // GriefPrevention changes its own list
                    this.left = new Sought<>(new ArrayList<>(GriefPrevention.instance.dataStore.getClaims()),
                            claim -> this.asked == null || this.asked.contains(claim.getID()));
                    return true;
                }
                if (this.left.goOn(this::read)) {
                    return true;
                }
                ClaimMap.this.worker.execute(this::show);
                ClaimMap.this.lastProblem = "";
            } catch (RuntimeException | LinkageError ex) {
                ClaimMap.this.toRead.failed();
                tell(ex);
            }
            ClaimMap.this.reading = null;
            return false;
        }

        private void read(@NotNull Claim claim) {
            Where where = this.open.get(claim.getLesserBoundaryCorner().getWorld());
            if (where != null) {
                this.reader.read(this.found, claim, where);
            }
        }

        /** Not on the main thread. */
        private void show() {
            try {
                ClaimMap.this.shown.show(this.worlds, this.asked == null ? null
                        : this.asked.stream().map(String::valueOf).collect(Collectors.toSet()), this.found, this.look);
                ClaimMap.this.toRead.succeeded(this.when);
            } catch (RuntimeException ex) {
                ClaimMap.this.toRead.failed();
                ClaimMap.this.logger.log(Level.WARNING, "Could not show the claims of GriefPrevention. The map keeps those it has.", ex);
            }
        }
    }

    private ClaimMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull ClaimSettings settings) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.logger = plugin.getLogger();
        // One thread, so that older claims never overwrite newer ones
        this.worker = Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().name("PrettyMap griefprevention").factory());
        this.layer = map.layer(plugin, "griefprevention.claims", settings.name());
        this.shown = new KeptMarkers<>(this.layer);
        this.names = new Names(id -> this.server.getOfflinePlayer(id).getName());
        use(settings);
        for (Class<? extends Event> kind : CHANGES) {
            this.server.getPluginManager().registerEvent(kind, this.changes, EventPriority.MONITOR,
                    (ignored, event) -> hear(event), plugin);
        }
        this.looks = this.server.getScheduler().runTaskTimer(plugin, this::look, 0, TICKS_BETWEEN_LOOKS);
    }

    static @NotNull ClaimMap start(@NotNull PrettyMapPlugin plugin, @NotNull ClaimSettings settings) {
        // All that may fail comes first, as nobody would clean up after it
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Objects.requireNonNull(GriefPrevention.instance.dataStore, "GriefPrevention has not read its claims");
        return new ClaimMap(plugin, map, settings);
    }

    /** What is on the map stays there until the next look, which is within a second. */
    void use(@NotNull ClaimSettings settings) {
        this.layer.setName(settings.name());
        this.layer.setShownAtFirst(settings.isShownAtFirst());
        this.reader = new ClaimReader(settings);
        this.look = new ClaimMarkers(settings, this.names, this.plugin.settings().messages())::of;
        this.secondsBetweenAll = settings.secondsBetweenAll();
        this.reading = null;
        this.toRead.readAll();
    }

    private void hear(@NotNull Event event) {
        switch (event) {
            case ClaimEvent one -> this.changed.add(one.getClaim());
            case ClaimChangeEvent change -> {
                this.changed.add(change.getFrom());
                this.changed.add(change.getTo());
            }
            case MultiClaimEvent many -> this.changed.addAll(many.getClaims());
            default -> this.toRead.changeAnything();
        }
    }

    /** A new one has its number only some time after GriefPrevention has told of it. */
    private void numberChanged() {
        for (Claim claim : this.changed) {
            Claim whole = claim;
            while (whole != null && whole.parent != null) {
                whole = whole.parent;
            }
            if (whole == null || whole.getID() == null) {
                this.toRead.changeAnything();
            } else {
                this.toRead.change(whole.getID());
            }
        }
        this.changed.clear();
    }

    /**
     * GriefPrevention tells of most changes before it makes them, so the claims are read a little later. It does not tell
     * when a command deletes the claims of a world, or when another plugin changes the size of one.
     */
    private void look() {
        numberChanged();
        ToRead.Look<Long> next = this.toRead.next(this.reading == null, this.secondsBetweenAll);
        if (next == null) {
            return;
        }
        try {
            this.reading = new Reading(next);
            this.plugin.smallSteps().begin(this.reading);
        } catch (RuntimeException | LinkageError ex) {
            this.reading = null;
            this.toRead.failed();
            tell(ex);
        }
    }

    /** Said once, not at every look. */
    private void tell(@NotNull Throwable problem) {
        if (!this.lastProblem.equals(problem.toString())) {
            this.lastProblem = problem.toString();
            this.logger.log(Level.WARNING, "Could not read the claims of GriefPrevention. The map keeps those it has.", problem);
        }
    }

    @Override
    public void close() {
        this.looks.cancel();
        this.reading = null;
        HandlerList.unregisterAll(this.changes);
        this.worker.shutdownNow();
        this.layer.delete();
    }
}
