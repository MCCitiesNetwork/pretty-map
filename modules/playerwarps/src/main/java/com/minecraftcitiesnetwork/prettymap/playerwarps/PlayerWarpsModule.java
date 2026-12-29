package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * Shows the warps of PlayerWarps. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link WarpMap} does.
 */
public final class PlayerWarpsModule extends SimplePluginModule<PrettyMapPlugin> {

    private WarpSettings settings;
    private WarpMap shown;

    public PlayerWarpsModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = read(plugin);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlayerWarps")) {
            plugin.getLogger().warning(
                    "PlayerWarps is not running, so the module playerwarps has nothing to show.");
            return;
        }
        try {
            this.shown = WarpMap.start(plugin, this.settings);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of PlayerWarps does not fit the module", error);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return CompletableFuture.supplyAsync(() -> read(plugin),
                        work -> scheduler.runTaskAsynchronously(plugin, work))
                .thenAcceptAsync(now -> {
                    boolean isOther = !now.equals(this.settings);
                    this.settings = now;
                    if (isOther && this.shown != null) {
                        this.shown.close();
                        this.shown = WarpMap.start(plugin, now);
                    }
                }, scheduler.getMainThreadExecutor(plugin));
    }

    private static @NotNull WarpSettings read(@NotNull PrettyMapPlugin plugin) {
        try {
            ConfigurationNode file = plugin.settingsOf("playerwarps", PlayerWarpsModule.class).read();
            return WarpSettings.read(file, problem -> plugin.getLogger()
                    .warning("In settings/modules/playerwarps.yml, " + problem + "."));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the settings of the module playerwarps", ex);
        }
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
