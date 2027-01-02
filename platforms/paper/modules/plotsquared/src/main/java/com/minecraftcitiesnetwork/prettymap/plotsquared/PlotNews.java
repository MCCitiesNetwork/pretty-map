package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.google.common.eventbus.Subscribe;
import com.plotsquared.core.PlotSquared;
import com.plotsquared.core.events.PlayerEnterPlotEvent;
import com.plotsquared.core.events.PlayerLeavePlotEvent;
import com.plotsquared.core.events.PlayerTeleportToPlotEvent;
import com.plotsquared.core.events.PlotEvent;
import com.plotsquared.core.util.EventDispatcher;
import java.util.Locale;
import java.util.regex.Pattern;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Hears of whatever may look different on the map. PlotSquared tells of many changes before it makes them, and of some never. */
final class PlotNews implements AutoCloseable {

    /** Commands that change plots without any event. After some of them somebody has to type "/plot confirm". */
    private static final Pattern SILENT = Pattern.compile(
            "/?(plotsquared:)?(plots|p|plot|ps|plotsquared|p2|2|plotme) .*\\b(alias|copy|area|cluster|purge|debugexec|database|reload|confirm)\\b.*");

    private final OfPlots plots;
    private final Commands commands;
    /** The one that knows the listener, as a new PlotSquared has a new one. */
    private final EventDispatcher dispatcher;

    /** Holds nothing but what it calls, as the library behind these events remembers classes of listeners for long. */
    private record OfPlots(@NotNull Runnable tell) {

        /** Runs on any thread. */
        @Subscribe
        public void onChange(@NotNull PlotEvent event) {
            if (!(event instanceof PlayerEnterPlotEvent || event instanceof PlayerLeavePlotEvent || event instanceof PlayerTeleportToPlotEvent)) {
                this.tell.run();
            }
        }
    }

    private record Commands(@NotNull Runnable tell) implements Listener {

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        void onCommand(@NotNull PlayerCommandPreprocessEvent event) {
            hear(event.getMessage());
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        void onCommand(@NotNull ServerCommandEvent event) {
            hear(event.getCommand());
        }

        private void hear(@NotNull String command) {
            if (isSilent(command)) {
                this.tell.run();
            }
        }
    }

    /**
     * @param change  runs on any thread when something changes about now
     * @param command runs when something may change within some seconds
     */
    PlotNews(@NotNull Plugin plugin, @NotNull Runnable change, @NotNull Runnable command) {
        this.plots = new OfPlots(change);
        this.commands = new Commands(command);
        this.dispatcher = PlotSquared.get().getEventDispatcher();
        this.dispatcher.registerListener(this.plots);
        plugin.getServer().getPluginManager().registerEvents(this.commands, plugin);
    }

    /** Whether a command may change plots without any event. */
    static boolean isSilent(@NotNull String command) {
        return SILENT.matcher(command.toLowerCase(Locale.ROOT)).matches();
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this.commands);
        this.dispatcher.unregisterListener(this.plots);
    }
}
