package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the lands and nations of Lands. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link LandMap} does.
 */
public final class LandsModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<LandSettings> settings;
    private LandMap shown;

    public LandsModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("lands", LandsModule.class), LandSettings::read);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Lands")) {
            plugin.getLogger().warning("Lands is not running, so the module lands has nothing to show.");
            return;
        }
        try {
            this.shown = LandMap.start(plugin, this.settings.now(), dataFolder.resolve("heads"));
        } catch (LinkageError error) {
            throw new IllegalStateException("The module lands does not support this version of Lands", error);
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
        if (this.shown != null) {
            this.shown.close();
            this.shown = null;
        }
        super.shutdown(plugin);
    }
}
