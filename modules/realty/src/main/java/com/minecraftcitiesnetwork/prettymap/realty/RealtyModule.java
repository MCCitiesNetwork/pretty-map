package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the plots that Realty has for sale and for rent. Names nothing of Realty or WorldGuard itself, as it is loaded
 * also when they are not there; {@link RealtyMap} does.
 */
public final class RealtyModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<RealtySettings> settings;
    private RealtyMap shown;

    public RealtyModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("realty", RealtyModule.class), RealtySettings::read);
        // Realty stops itself when it has no database, and then its classes are gone as well
        for (String needed : List.of("WorldGuard", "Realty")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module realty has nothing to show.");
                return;
            }
        }
        try {
            this.shown = RealtyMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module realty does not support this version of Realty or WorldGuard", error);
        }
    }

    /** Reads the file elsewhere, and all plots after that, as each one says what stands in it. */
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
