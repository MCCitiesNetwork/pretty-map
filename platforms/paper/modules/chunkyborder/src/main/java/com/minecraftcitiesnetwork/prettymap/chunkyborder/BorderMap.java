package com.minecraftcitiesnetwork.prettymap.chunkyborder;

import com.minecraftcitiesnetwork.prettymap.PrettyMapPlugin;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.jetbrains.annotations.NotNull;
import org.popcraft.chunky.shape.Shape;
import org.popcraft.chunkyborder.BorderData;
import org.popcraft.chunkyborder.ChunkyBorder;
import org.popcraft.chunkyborder.api.event.border.BorderChangeEvent;
import org.popcraft.chunkyborder.platform.Config;

/**
 * The border of each world on the map, from {@link #start} until {@link #close}. Its name, colour and width are those
 * that ChunkyBorder's own settings have for maps. Main thread only.
 */
final class BorderMap implements Listener, AutoCloseable {

    private static final String ID = "border";

    private final PrettyMapPlugin plugin;
    private final ChunkyBorder borders;
    private final MarkerLayer layer;
    /** ChunkyBorder tells of one border while it still works on others, so this waits for the next tick. */
    private final Consumer<BorderChangeEvent> changes = change -> lookSoon();
    private BorderStyle style;
    private BorderSettings settings;

    private BorderMap(@NotNull PrettyMapPlugin plugin, @NotNull PrettyMapApi map, @NotNull ChunkyBorder borders,
                      @NotNull BorderSettings settings) {
        this.plugin = plugin;
        this.borders = borders;
        this.layer = map.layer(plugin, "chunkyborder.border", "World Border");
        borders.getApi().onBorderChange(this.changes);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        use(settings);
    }

    static @NotNull BorderMap start(@NotNull PrettyMapPlugin plugin, @NotNull BorderSettings settings) {
        PrettyMapApi map = Objects.requireNonNull(plugin.getServer().getServicesManager().load(PrettyMapApi.class));
        ChunkyBorder borders = plugin.getServer().getServicesManager().load(ChunkyBorder.class);
        if (borders == null) {
            throw new IllegalStateException("ChunkyBorder is running, but does not share its borders with other plugins");
        }
        return new BorderMap(plugin, map, borders, settings);
    }

    /** Asks ChunkyBorder again as well how a border looks. */
    void use(@NotNull BorderSettings settings) {
        this.settings = settings;
        Config config = this.borders.getConfig();
        this.style = BorderStyle.of(config.label(), config.color(), config.weight());
        this.layer.setName(this.style.label());
        this.layer.setShownAtFirst(!config.hideByDefault());
        look();
    }

    @EventHandler
    public void onWorldLoad(@NotNull WorldLoadEvent event) {
        lookSoon();
    }

    private void lookSoon() {
        if (this.plugin.isEnabled()) {
            this.plugin.getServer().getScheduler().runTask(this.plugin, this::look);
        }
    }

    /** Looks at all worlds, as there are few, and borders that stayed the same cost nothing. */
    private void look() {
        for (World world : this.plugin.getServer().getWorlds()) {
            // On Paper it knows worlds by their key, elsewhere by their name
            Optional<Shape> border = this.borders.getBorder(world.key().asString())
                    .or(() -> this.borders.getBorder(world.getName())).map(BorderData::getBorder);
            this.layer.replaceAll(world, border.flatMap(this.style::marker)
                    .map(marker -> Map.of(ID, marker)).orElse(Map.of()));
            this.plugin.showLand(world, this.settings.showsBeyond(List.of(world.getName(), world.getKey().toString())) ? null : border.map(BorderLand::new).orElse(null));
        }
    }

    @Override
    public void close() {
        this.borders.getApi().removeListener(this.changes);
        HandlerList.unregisterAll(this);
        this.layer.delete();
        this.plugin.getServer().getWorlds().forEach(world -> this.plugin.showLand(world, null));
    }
}
