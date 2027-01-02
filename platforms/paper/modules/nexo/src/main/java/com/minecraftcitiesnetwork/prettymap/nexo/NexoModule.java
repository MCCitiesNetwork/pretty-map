package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Draws with Nexo's resource pack, and shows its furniture. Names nothing of that plugin itself, as it is loaded also when
 * that is not there; {@link FurnitureMap} and {@link FurnitureLooks} do.
 */
public final class NexoModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<FurnitureSettings> settings;
    private FurnitureMap shown;

    public NexoModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("nexo", NexoModule.class), FurnitureSettings::read);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Nexo")) {
            plugin.getLogger().warning("Nexo is not running, so the module nexo has nothing to show.");
            return;
        }
        try {
            this.shown = FurnitureMap.start(plugin, dataFolder, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module nexo does not support this version of Nexo", error);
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
