package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the warps of PlayerWarps. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link WarpMap} does.
 */
public final class PlayerWarpsModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<WarpSettings> settings;
    private WarpMap shown;

    public PlayerWarpsModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("playerwarps", PlayerWarpsModule.class), WarpSettings::read);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlayerWarps")) {
            plugin.getLogger().warning(
                    "PlayerWarps is not running, so the module playerwarps has nothing to show.");
            return;
        }
        try {
            this.shown = WarpMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module playerwarps does not support this version of PlayerWarps", error);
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
