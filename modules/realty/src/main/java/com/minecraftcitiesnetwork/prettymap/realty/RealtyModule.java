package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.scheduler.BukkitScheduler;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * Shows the plots that Realty has for sale and for rent. Names nothing of Realty or WorldGuard itself, as it is loaded
 * also when they are not there; {@link RealtyMap} does.
 */
public final class RealtyModule extends SimplePluginModule<PrettyMapPlugin> {

    private final AtomicReference<RealtySettings> settings = new AtomicReference<>();
    private RealtyMap shown;

    public RealtyModule() {
    }

    @Override
    public void initialize(@NotNull PrettyMapPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        this.settings.set(read(plugin));
        // Realty stops itself when it has no database, and then its classes are gone as well
        for (String needed : List.of("WorldGuard", "Realty")) {
            if (!plugin.getServer().getPluginManager().isPluginEnabled(needed)) {
                plugin.getLogger().warning(needed + " is not running, so the module realty has nothing to show.");
                return;
            }
        }
        try {
            this.shown = RealtyMap.start(plugin, this.settings.get());
        } catch (LinkageError error) {
            throw new IllegalStateException("This version of Realty or WorldGuard does not fit the module", error);
        }
    }

    /** Reads the file elsewhere, and all plots after that, as each one says what stands in it. */
    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull PrettyMapPlugin plugin) {
        BukkitScheduler scheduler = plugin.getServer().getScheduler();
        return CompletableFuture.supplyAsync(() -> read(plugin),
                        work -> scheduler.runTaskAsynchronously(plugin, work))
                .thenAcceptAsync(now -> {
                    boolean isOther = !now.equals(this.settings.getAndSet(now));
                    if (isOther && this.shown != null) {
                        this.shown.close();
                        this.shown = RealtyMap.start(plugin, now);
                    }
                }, scheduler.getMainThreadExecutor(plugin));
    }

    private static @NotNull RealtySettings read(@NotNull PrettyMapPlugin plugin) {
        try {
            ConfigurationNode file = plugin.settingsOf("realty", RealtyModule.class).read();
            return new RealtySettings(new Listing(file.node("listing").getString("")),
                    file.node("other-plots").getBoolean(false));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read the settings of the module realty", ex);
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
