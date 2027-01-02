package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.build.Progress;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/** What /prettymap status says of each thing, one line for each. */
final class Status {

    private static final int ONE_CORE = 100;
    private static final String SEE_LOG = " See the server log.";

    /**
     * How drawing goes.
     *
     * @param hasCounted whether it is known by now what is left
     * @param done       patches drawn since the start
     * @param missed     changes that were only found after the server had saved them
     * @param percent    how much of one core the owner lets it use
     * @param mspt       above this the server counts as busy
     */
    record Drawing(boolean hasEnded, boolean isPaused, boolean isWaiting, boolean isInTrouble, boolean hasCounted, int done, int missed,
                   @NotNull Progress progress, int percent, double mspt) {
    }

    private Status() {
    }

    static @NotNull String drawing(@NotNull Drawing now) {
        if (now.hasEnded) {
            return "stopped. See the server log, then restart the server.";
        }
        return state(now) + (now.missed == 0 ? "" : ". " + String.format(Locale.ROOT, "%,d", now.missed) + " changes were found only in saved files")
                + (now.isInTrouble ? ". Something keeps going wrong." + SEE_LOG : "");
    }

    private static @NotNull String state(@NotNull Drawing now) {
        List<Progress.World> worlds = now.progress.worlds();
        if (now.isPaused) {
            return "paused. Use /prettymap resume to continue";
        }
        if (!now.hasCounted) {
            return "checking what is left to draw";
        }
        if (worlds.stream().allMatch(world -> world.left() == 0)) {
            return "up to date, " + PrettyMap.inWords(now.done) + " drawn since the start";
        }
        if (now.isWaiting) {
            return "new land waits while the server is above " + number(now.mspt) + " MSPT (pause-above-mspt)";
        }
        return (now.progress.millisLeft() < 0 ? "" : time(now.progress.millisLeft()) + " left, ") + "using up to "
                + (now.percent <= ONE_CORE ? now.percent + "% of one core" : number(now.percent / (double) ONE_CORE) + " cores") + " (core-percent)";
    }

    static @NotNull String world(@NotNull Progress.World world) {
        if (!world.hasCounted()) {
            return "checking what is left to draw";
        }
        return world.percent() + "% drawn" + (world.left() == 0 ? "" : ", " + PrettyMap.inWords(world.left()) + " left")
                + (world.broken() == 0 ? "" : ". " + PrettyMap.inWords(world.broken()) + " could not be drawn." + SEE_LOG);
    }

    /** @param port the one that is open, or -1 */
    static @NotNull String web(int port, int pages, @NotNull String visits) {
        return port < 0 ? "not running." + SEE_LOG : "port " + port + ", " + String.format(Locale.ROOT, "%,d", pages) + (pages == 1 ? " open page. " : " open pages. ") + visits;
    }

    /** @param modules whether each runs, by their names */
    static @NotNull String modules(@NotNull Map<String, Boolean> modules) {
        String running = names(modules, true);
        String others = names(modules, false);
        return (running.isEmpty() ? "none running" : running) + (others.isEmpty() ? "" : ". Not running: " + others + "." + SEE_LOG);
    }

    private static @NotNull String names(@NotNull Map<String, Boolean> modules, boolean isRunning) {
        return modules.entrySet().stream().filter(module -> module.getValue() == isRunning).map(Map.Entry::getKey).sorted().collect(Collectors.joining(", "));
    }

    static @NotNull String disk(long bytes) {
        return "the map takes about " + (bytes >= 1e9 ? String.format(Locale.ROOT, "%,.1f GB", bytes / 1e9) : Math.max(1, Math.round(bytes / 1e6)) + " MB");
    }

    private static @NotNull String time(long millis) {
        long minutes = Math.round(millis / (double) TimeUnit.MINUTES.toMillis(1));
        long hours = Math.round(millis / (double) TimeUnit.HOURS.toMillis(1));
        return minutes < 1 ? "less than a minute" : minutes == 1 ? "about 1 minute" : minutes < 90 ? "about " + minutes + " minutes"
                : hours < 48 ? "about " + hours + " hours" : "about " + Math.round(hours / 24.0) + " days";
    }

    private static @NotNull String number(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
