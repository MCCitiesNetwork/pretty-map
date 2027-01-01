package com.minecraftcitiesnetwork.prettymap;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.settings.Messages;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.steps.ShownLayer;
import com.minecraftcitiesnetwork.prettymap.steps.SmallSteps;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** PrettyMap as its modules see it, on a server that is not there. Time passes only with {@link #tick}. */
public final class PluginStandIn {

    /** For what other threads do. In nanoseconds, and far longer than it ever takes. */
    private static final long PATIENCE = 20_000_000_000L;

    private static final class Task {
        private final Runnable work;
        private final int every;
        private int ticksLeft;

        private Task(@NotNull Runnable work, int ticks, int every) {
            this.work = work;
            this.ticksLeft = ticks;
            this.every = every;
        }
    }

    private record Heard(@NotNull Class<?> kind, @NotNull EventExecutor executor) {
    }

    private final List<Task> tasks = new ArrayList<>();
    private final List<Heard> listeners = new ArrayList<>();
    private final Map<String, ShownLayer> layers = new HashMap<>();
    private final List<String> problems = new CopyOnWriteArrayList<>();
    private final PrettyMapPlugin plugin;

    /** @param worlds those that are loaded */
    public PluginStandIn(@NotNull List<World> worlds) {
        PrettyMapApi map = with(PrettyMapApi.class, (self, method, given) -> switch (method.getName()) {
            case "layer" -> this.layers.computeIfAbsent((String) given[1], id -> new ShownLayer());
            case "addIcon" -> given[1];
            case "heights" -> Optional.empty();
            default -> throw new AssertionError(method);
        });
        BukkitScheduler scheduler = with(BukkitScheduler.class, (self, method, given) -> {
            Task task = new Task((Runnable) given[1], ((Number) given[2]).intValue(), given.length > 3 ? ((Number) given[3]).intValue() : 0);
            this.tasks.add(task);
            return with(BukkitTask.class, (any, cancel, nothing) -> {
                this.tasks.remove(task);
                return null;
            });
        });
        PluginManager manager = with(PluginManager.class, (self, method, given) -> {
            this.listeners.add(new Heard((Class<?>) given[0], (EventExecutor) given[3]));
            return null;
        });
        Server server = StandIn.of(Server.class, Map.of("getWorlds", worlds, "getScheduler", scheduler, "getPluginManager", manager,
                "getServicesManager", with(ServicesManager.class, (self, method, given) -> map), "isPrimaryThread", true));
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord line) {
                PluginStandIn.this.problems.add(line.getMessage() + " " + line.getThrown());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        this.plugin = StandIn.bare(PrettyMapPlugin.class);
        StandIn.set(JavaPlugin.class, this.plugin, "server", server);
        StandIn.set(JavaPlugin.class, this.plugin, "logger", logger);
        StandIn.set(JavaPlugin.class, this.plugin, "isEnabled", true);
        for (Field field : PrettyMapPlugin.class.getDeclaredFields()) {
            if (field.getType() == Map.class && !Modifier.isStatic(field.getModifiers())) {
                StandIn.set(PrettyMapPlugin.class, this.plugin, field.getName(), new HashMap<>());
            }
        }
        StandIn.set(PrettyMapPlugin.class, this.plugin, "smallSteps", new SmallSteps((work, ticks) -> this.tasks.add(new Task(work, ticks, 0))));
        StandIn.set(PrettyMapPlugin.class, this.plugin, "settings", new AtomicReference<>(new PrettyMapSettings(List.of(), null, null, null, Messages.english(), "")));
        // Events ask which thread they are made on
        StandIn.set(Bukkit.class, null, "server", server);
    }

    private static <T> @NotNull T with(@NotNull Class<T> kind, @NotNull InvocationHandler answers) {
        return kind.cast(Proxy.newProxyInstance(PluginStandIn.class.getClassLoader(), new Class<?>[] {kind}, answers));
    }

    public @NotNull PrettyMapPlugin plugin() {
        return this.plugin;
    }

    /** What shows in a layer that a module has made. */
    public @NotNull ShownLayer layer(@NotNull String id) {
        return this.layers.get(id);
    }

    /** What the log said since somebody asked. */
    public @NotNull List<String> takeProblems() {
        List<String> taken = List.copyOf(this.problems);
        this.problems.clear();
        return taken;
    }

    /** Whoever listens hears of it. */
    public void tell(@NotNull Event event) {
        for (Heard one : this.listeners) {
            if (one.kind.isInstance(event)) {
                try {
                    one.executor.execute(null, event);
                } catch (EventException ex) {
                    throw new AssertionError(ex);
                }
            }
        }
    }

    /** As the server does it: what a task plans without a delay still runs in the same tick. */
    public void tick() {
        List<Task> due = new ArrayList<>(this.tasks.stream().filter(task -> --task.ticksLeft <= 0).toList());
        while (!due.isEmpty()) {
            this.tasks.removeAll(due);
            due.forEach(task -> {
                if (task.every > 0) {
                    task.ticksLeft = task.every;
                    this.tasks.add(task);
                }
                try {
                    task.work.run();
                } catch (RuntimeException | Error ex) {
                    // The server goes on with the next one
                    this.problems.add("A task failed: " + ex);
                }
            });
            due = new ArrayList<>(this.tasks.stream().filter(task -> task.ticksLeft <= 0).toList());
        }
    }

    public void tick(int times) {
        for (int i = 0; i < times; i++) {
            tick();
        }
    }

    /** Ticks pass until this is so, as other threads have a part in it. Fails when that never happens. */
    public void tickUntil(@NotNull String what, @NotNull BooleanSupplier isSo) {
        for (long end = System.nanoTime() + PATIENCE; !isSo.getAsBoolean(); tick()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("Never: " + what + ". The log says " + this.problems);
            }
            Thread.onSpinWait();
        }
    }
}
