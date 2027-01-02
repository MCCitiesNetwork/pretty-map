package com.minecraftcitiesnetwork.prettymap.plotsquared;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the plots of PlotSquared, whenever that is running. Names nothing of that plugin itself, as it is loaded also when that is not
 * there; {@link PlotMap} does.
 */
public final class PlotSquaredModule extends SimplePluginModule<PrettyMapPlugin> implements Listener {

    private static final String PLOT_SQUARED = "PlotSquared";

    private PrettyMapPlugin plugin;
    private ModuleSettings<PlotSettings> settings;
    private PlotMap shown;

    public PlotSquaredModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.plugin = plugin;
        this.settings = new ModuleSettings<>(plugin.settingsOf("plotsquared", PlotSquaredModule.class), PlotSettings::read);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (plugin.getServer().getPluginManager().isPluginEnabled(PLOT_SQUARED)) {
            begin();
        } else {
            plugin.getLogger().warning("PlotSquared is not running, so the module plotsquared has nothing to show until it does.");
        }
    }

    private void begin() {
        try {
            this.shown = PlotMap.start(this.plugin, this.settings.now());
        } catch (LinkageError | RuntimeException problem) {
            // Another version, or one that came only after the start of the server, so that PrettyMap cannot see its classes
            this.plugin.getLogger().log(Level.WARNING, "The module plotsquared cannot use this version of PlotSquared. If you added PlotSquared while the"
                    + " server was running, restart the server.", problem);
        }
    }

    @EventHandler
    void onEnable(@NotNull PluginEnableEvent event) {
        if (this.shown == null && event.getPlugin().getName().equals(PLOT_SQUARED)) {
            begin();
        }
    }

    @EventHandler
    void onDisable(@NotNull PluginDisableEvent event) {
        if (event.getPlugin().getName().equals(PLOT_SQUARED)) {
            end();
        }
    }

    private void end() {
        if (this.shown != null) {
            this.shown.close();
            this.shown = null;
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return this.settings.readAgain(work -> scheduler.runTaskAsynchronously(plugin, work),
                scheduler.getMainThreadExecutor(plugin), now -> {
                    if (this.shown != null) {
                        this.shown.use(now);
                    }
                });
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        HandlerList.unregisterAll(this);
        end();
        super.shutdown(plugin);
    }
}
