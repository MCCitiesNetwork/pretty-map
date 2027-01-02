package com.minecraftcitiesnetwork.prettymap.griefprevention;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the claims of GriefPrevention. Names nothing of that plugin itself, as it is loaded also when that is not there;
 * {@link ClaimMap} does.
 */
public final class GriefPreventionModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<ClaimSettings> settings;
    private ClaimMap shown;

    public GriefPreventionModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("griefprevention", GriefPreventionModule.class), ClaimSettings::read);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("GriefPrevention")) {
            plugin.getLogger().warning(
                    "GriefPrevention is not running, so the module griefprevention has nothing to show.");
            return;
        }
        try {
            this.shown = ClaimMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module griefprevention does not support this version of GriefPrevention", error);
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
