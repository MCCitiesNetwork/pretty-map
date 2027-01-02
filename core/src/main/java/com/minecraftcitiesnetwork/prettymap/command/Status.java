package com.minecraftcitiesnetwork.prettymap.command;

import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.build.Progress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What /prettymap status says, in as few lines as possible. */
final class Status {

    private static final String SEE_LOG = " See the server log";

    /**
     * How drawing goes.
     *
     * @param hasCounted whether it is known by now what is left
     * @param mspt       above this the server counts as busy
     */
    record Drawing(boolean hasEnded, boolean isPaused, boolean isWaiting, boolean isInTrouble, boolean hasCounted,
                   @NotNull Progress progress, double mspt) {
    }

    private Status() {
    }

    /**
     * Names only worlds that are not finished.
     *
     * @param titles what a world is called, by its id
     * @param bytes  how much the map takes on the disk, or null when that is not known
     */
    static @NotNull String map(@NotNull Drawing now, @NotNull UnaryOperator<String> titles, @Nullable Long bytes) {
        List<String> parts = new ArrayList<>();
        if (now.hasEnded) {
            parts.add("no longer updated. See the server log, then restart the server");
        } else if (!now.hasCounted) {
            parts.add("checking what is left to draw");
        } else {
            List<Progress.World> open = now.progress.worlds().stream().filter(world -> world.left() > 0).toList();
            parts.add((open.isEmpty() ? "up to date" : open.stream().map(world -> titles.apply(world.id()) + " " + world.percent() + "%, "
                    + PrettyMap.inWords(world.left()) + " left").collect(Collectors.joining("; "))) + pace(now, open.isEmpty()));
        }
        now.progress.worlds().stream().filter(world -> world.broken() > 0).forEach(world ->
                parts.add(PrettyMap.inWords(world.broken()) + " of " + titles.apply(world.id()) + " could not be drawn." + SEE_LOG));
        if (now.isInTrouble) {
            parts.add("Something keeps going wrong." + SEE_LOG);
        }
        if (bytes != null) {
            parts.add("Disk: " + size(bytes));
        }
        return String.join(". ", parts);
    }

    private static @NotNull String pace(@NotNull Drawing now, boolean isFinished) {
        if (now.isPaused) {
            return ", paused (/prettymap resume)";
        }
        if (now.isWaiting) {
            return ", waiting while the server is above " + (now.mspt == Math.rint(now.mspt) ? String.valueOf((long) now.mspt) : String.valueOf(now.mspt)) + " MSPT";
        }
        return isFinished || now.progress.millisLeft() < 0 ? "" : ", " + time(now.progress.millisLeft());
    }

    /**
     * @param port        the one that is open, or -1
     * @param fromOutside whether anybody from outside could open the page, or the owner may have to open the port
     */
    static @NotNull String web(int port, int pages, boolean fromOutside) {
        return port < 0 ? "not running." + SEE_LOG : "port " + port + ", " + String.format(Locale.ROOT, "%,d", pages) + (pages == 1 ? " open page, " : " open pages, ")
                + (fromOutside ? "opened from outside" : "not opened from outside yet");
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

    private static @NotNull String size(long bytes) {
        return bytes >= 1e9 ? String.format(Locale.ROOT, "%,.1f GB", bytes / 1e9) : Math.max(1, Math.round(bytes / 1e6)) + " MB";
    }

    private static @NotNull String time(long millis) {
        long minutes = Math.round(millis / (double) TimeUnit.MINUTES.toMillis(1));
        long hours = Math.round(millis / (double) TimeUnit.HOURS.toMillis(1));
        return minutes < 1 ? "<1 min" : minutes < 90 ? "~" + minutes + " min" : hours < 48 ? "~" + hours + " h" : "~" + Math.round(hours / 24.0) + " days";
    }
}
