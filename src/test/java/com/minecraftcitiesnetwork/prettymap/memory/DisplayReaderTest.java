package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.build.DisplayLooks;
import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.entity.Display;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DisplayReaderTest {

    /** By the tick in which each runs. */
    private final Map<Integer, List<Runnable>> tasks = new TreeMap<>();
    private int tick = 1000;
    private int asked;
    private final DisplayReader reader = new DisplayReader(plugin(), chunk -> this.asked++);

    private static <T> @NotNull T fake(@NotNull Class<T> type, @NotNull Map<String, Function<Object[], Object>> answers) {
        return type.cast(Proxy.newProxyInstance(DisplayReaderTest.class.getClassLoader(), new Class<?>[] {type}, (self, method, arguments) -> {
            if (!answers.containsKey(method.getName())) {
                throw new UnsupportedOperationException(method.getName());
            }
            return answers.get(method.getName()).apply(arguments);
        }));
    }

    private @NotNull Plugin plugin() {
        GlobalRegionScheduler scheduler = fake(GlobalRegionScheduler.class, Map.of("runDelayed", arguments -> later(arguments[1], arguments[2])));
        Server server = fake(Server.class, Map.of("getGlobalRegionScheduler", ignored -> scheduler));
        return fake(Plugin.class, Map.of("getServer", ignored -> server));
    }

    @SuppressWarnings("unchecked")
    private @Nullable Object later(@NotNull Object work, @NotNull Object ticks) {
        this.tasks.computeIfAbsent(this.tick + ((Number) ticks).intValue(), ignored -> new ArrayList<>()).add(() -> ((Consumer<ScheduledTask>) work).accept(null));
        return null;
    }

    /** @param isTicking whether the chunk is close enough to somebody for time to pass there */
    private @NotNull Display display(boolean isTicking, boolean isValid) {
        int born = this.tick;
        EntityScheduler scheduler = fake(EntityScheduler.class, Map.of("runDelayed", arguments -> later(arguments[1], arguments[3])));
        return fake(Display.class, Map.of("getScheduler", ignored -> scheduler, "isValid", ignored -> isValid, "getLocation", ignored -> new Location(null, 8, 70, 8),
                "getTicksLived", ignored -> isTicking || this.tick > born + 700 ? this.tick - born : 0));
    }

    /** @return how many chunks were asked for in this tick */
    private int next() {
        this.tick++;
        int before = this.asked;
        for (List<Runnable> now = this.tasks.remove(this.tick); now != null; now = this.tasks.remove(this.tick)) {
            now.forEach(Runnable::run);
        }
        return this.asked - before;
    }

    @Test
    void manyAtOnceAreLookedAtOverSeveralTicks() {
        for (int i = 0; i < 5000; i++) {
            this.reader.appeared(display(true, true));
        }
        for (int i = 0; i < DisplayLooks.YOUNG; i++) {
            Assertions.assertEquals(0, next(), "too young");
        }
        for (int i = 0; i < 60; i++) {
            Assertions.assertTrue(next() <= 250, "no tick may have to wait for all of them");
        }
        Assertions.assertEquals(5000, this.asked);
        Assertions.assertTrue(this.tasks.isEmpty(), "nothing goes on afterwards");
    }

    @Test
    void whatIsGoneSoonIsNeverLookedAt() {
        this.reader.appeared(display(true, false));
        for (int i = 0; i < 400; i++) {
            next();
        }
        Assertions.assertEquals(0, this.asked);
        Assertions.assertTrue(this.tasks.isEmpty());
    }

    @Test
    void nothingIsHeldOnceAWorldIsGone() {
        this.reader.appeared(display(false, true));
        next();
        this.reader.stop();
        for (int i = 0; i < 1000; i++) {
            next();
        }
        Assertions.assertEquals(0, this.asked);
        Assertions.assertTrue(this.tasks.isEmpty());
    }

    @Test
    void waitsForOneWhoseTimeStandsStill() {
        this.reader.appeared(display(false, true));
        for (int i = 0; i < 700; i++) {
            Assertions.assertEquals(0, next());
        }
        for (int i = 0; i < 300; i++) {
            next();
        }
        Assertions.assertEquals(1, this.asked);
    }
}
