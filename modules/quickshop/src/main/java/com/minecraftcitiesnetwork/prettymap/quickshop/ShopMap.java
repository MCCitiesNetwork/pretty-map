package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.QuickShopAPI;
import com.ghostchu.quickshop.api.shop.ShopManager;
import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.marker.ItemHeads;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcons;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

/** The shops on the map, from {@link #start} until {@link #close}. Main thread only. */
final class ShopMap implements AutoCloseable {

    private final PrettyMapPlugin plugin;
    private final MarkerLayer layer;
    private final ShopNews news = new ShopNews(shop -> Place.of(shop.bukkitLocation()));
    private final ExecutorService worker;
    private final ItemIcons pictures;
    private final ItemHeads heads;
    private final ShopWork work;
    private final BukkitTask ticks;

    private ShopMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull ShopManager shops, @NotNull ShopSettings settings, @NotNull Path heads) {
        this.plugin = plugin;
        Logger logger = plugin.getLogger();
        // First of all, as this fails with a QuickShop that does not fit
        plugin.getServer().getPluginManager().registerEvents(this.news, plugin);
        this.heads = new ItemHeads(heads, () -> plugin.settings().server().skinWebsites(), this::changeLook, logger);
        this.pictures = new ItemIcons("quickshop-item-", plugin, this.heads::get, (name, png) -> map.addIcon(plugin, name, png), logger);
        this.worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("PrettyMap quickshop").factory());
        this.layer = map.layer(plugin, "quickshop.shops", "Shops");
        // Thousands of them would cover the city for everybody who is not looking for one. The search finds them anyway
        this.layer.setShownAtFirst(false);
        this.work = new ShopWork(shops, this.news, this.layer, this.pictures, plugin::looksOfItems, Goods::read, plugin.getServer(), plugin.smallSteps(), this.worker, logger);
        use(settings);
        this.ticks = plugin.getServer().getScheduler().runTaskTimer(plugin, this.work::tick, 0, 1);
    }

    private void changeLook() {
        this.work.changeLook();
    }

    static @NotNull ShopMap start(@NotNull PrettyMapPlugin plugin, @NotNull ShopSettings settings, @NotNull Path heads) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        Plugin running = Objects.requireNonNull(plugin.getServer().getPluginManager().getPlugin("QuickShop-Hikari"));
        if (running.getClass().getClassLoader() != QuickShopAPI.class.getClassLoader()) {
            // Somebody loaded it anew, and the one from before would show shops that never change again
            throw new IllegalStateException("PrettyMap still knows the QuickShop-Hikari from before");
        }
        return new ShopMap(plugin, map, Objects.requireNonNull(QuickShopAPI.getInstance().getShopManager()), settings, heads);
    }

    void use(@NotNull ShopSettings settings) {
        this.work.use(new ShopMarkers(settings, this.plugin.settings().messages(), this.pictures::of));
    }

    @Override
    public void close() {
        this.ticks.cancel();
        this.work.stop();
        HandlerList.unregisterAll(this.news);
        this.worker.shutdownNow();
        this.heads.close();
        this.layer.delete();
    }
}
