package com.minecraftcitiesnetwork.prettymap.chestshop;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.settings.ModuleSettings;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;

/**
 * Shows the shops of ChestShop, the one of hibernia-economy, which keeps them with Treasury. Names nothing of Treasury
 * itself, as it is loaded also when that is not there; {@link ShopMap} does.
 */
public final class ChestShopModule extends SimplePluginModule<PrettyMapPlugin> {

    private ModuleSettings<ShopSettings> settings;
    private ShopMap shown;

    public ChestShopModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings = new ModuleSettings<>(plugin.settingsOf("chestshop", ChestShopModule.class), ShopSettings::read);
        for (String needed : List.of("Treasury", "ChestShop")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module chestshop has nothing to show.");
                return;
            }
        }
        try {
            this.shown = ShopMap.start(plugin, this.settings.now());
        } catch (LinkageError error) {
            throw new IllegalStateException("The module chestshop does not support this version of Treasury", error);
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
