package com.minecraftcitiesnetwork.prettymap.griefprevention;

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
 * Shows the claims of GriefPrevention. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link ClaimMap} does.
 */
public final class GriefPreventionModule extends SimplePluginModule<PrettyMapPlugin> {

    private ClaimSettings settings;
    private ClaimMap shown;

    public GriefPreventionModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = read(plugin);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("GriefPrevention")) {
            plugin.getLogger().warning(
                    "GriefPrevention is not running, so the module griefprevention has nothing to show.");
            return;
        }
        try {
            this.shown = ClaimMap.start(plugin, this.settings);
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of GriefPrevention does not fit the module", error);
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
                        this.shown = ClaimMap.start(plugin, now);
                    }
                }, scheduler.getMainThreadExecutor(plugin));
    }

    private static @NotNull ClaimSettings read(@NotNull PrettyMapPlugin plugin) {
        try {
            ConfigurationNode file = plugin.settingsOf("griefprevention", GriefPreventionModule.class).read();
            return ClaimSettings.read(file, problem -> plugin.getLogger()
                    .warning("In settings/modules/griefprevention.yml, " + problem + "."));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the settings of the module griefprevention", ex);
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
