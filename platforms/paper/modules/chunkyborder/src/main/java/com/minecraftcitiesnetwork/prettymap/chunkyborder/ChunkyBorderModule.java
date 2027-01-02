package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the borders of ChunkyBorder, and lets the map end there. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link BorderMap} does.
 */
public final class ChunkyBorderModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<BorderSettings> settings;
    private BorderMap shown;

    public ChunkyBorderModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("chunkyborder", ChunkyBorderModule.class),
                (file, problems) -> BorderSettings.read(file));
        for (String needed : List.of("Chunky", "ChunkyBorder")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module chunkyborder has nothing to show.");
                return;
            }
        }
        try {
            this.shown = BorderMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module chunkyborder does not support this version of ChunkyBorder", error);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        Executor main = scheduler.getMainThreadExecutor(plugin);
        // Also when nothing else stands in the file, as ChunkyBorder's own settings may have changed
        return this.settings.readAgain(work -> scheduler.runTaskAsynchronously(plugin, work), main, now -> { }).thenRunAsync(() -> {
            if (this.shown != null) {
                this.shown.use(this.settings.now());
            }
        }, main);
    }

    @Override
    public void shutdown(@NotNull PrettyMapPlugin plugin) {
        if (this.shown != null) {
            this.shown.close();
            this.shown = null;
        }
        super.shutdown(plugin);
    }
}
