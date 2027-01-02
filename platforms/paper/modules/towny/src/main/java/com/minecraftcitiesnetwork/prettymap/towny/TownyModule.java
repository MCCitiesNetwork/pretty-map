package com.minecraftcitiesnetwork.prettymap.towny;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the towns and nations of Towny. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link TownMap} does.
 */
public final class TownyModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<TownSettings> settings;
    private TownMap shown;

    public TownyModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("towny", TownyModule.class), TownSettings::read);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Towny")) {
            plugin.getLogger().warning("Towny is not running, so the module towny has nothing to show.");
            return;
        }
        try {
            this.shown = TownMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module towny does not support this version of Towny", error);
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
