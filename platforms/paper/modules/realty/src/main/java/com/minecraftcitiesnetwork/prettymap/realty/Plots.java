package com.minecraftcitiesnetwork.prettymap.realty;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import io.github.md5sha256.realty.api.RealtyBackend;
import io.github.md5sha256.realty.api.RealtyBackend.RegionInfo;
import io.github.md5sha256.realty.database.entity.LeaseholdContractEntity;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Puts plots on the map, each in the layer of what is offered. A kind without a layer is not shown. It asks the database, so it is not for the main thread. */
final class Plots {

    private final RealtyBackend realty;
    private final RegionContainer regions;
    private final Map<Offer.Kind, MarkerLayer> layers;
    private final PlotMarkers markers;
    private final Logger logger;

    Plots(@NotNull RealtyBackend realty, @NotNull RegionContainer regions, @NotNull Map<Offer.Kind, MarkerLayer> layers,
          @NotNull PlotMarkers markers, @NotNull Logger logger) {
        this.realty = realty;
        this.regions = regions;
        this.layers = layers;
        this.markers = markers;
        this.logger = logger;
    }

    int secondsBetweenAll() {
        return this.markers.settings().secondsBetweenAll();
    }

    void showAll(@NotNull List<World> worlds) {
        for (World world : worlds) {
            try {
                showAll(world);
            } catch (RuntimeException ex) {
                // The other worlds are still to come
                this.logger.log(Level.WARNING, "Could not read the plots of " + world.getName()
                        + " from Realty. The old ones stay on the map.", ex);
            }
        }
    }

    private void showAll(@NotNull World world) {
        List<String> names = names(world);
        if (this.layers.isEmpty() || !this.markers.settings().filter().mayShow(names)) {
            this.layers.values().forEach(layer -> layer.replaceAll(world, Map.of()));
            return;
        }
        RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
        if (manager == null) {
            return;
        }
        Map<Offer.Kind, Map<String, Marker>> found = new EnumMap<>(Offer.Kind.class);
        this.layers.keySet().forEach(kind -> found.put(kind, new HashMap<>()));
        for (ProtectedRegion region : List.copyOf(manager.getRegions().values())) {
            Offer offer = this.markers.mayShow(names, region.getId()) ? offerOf(world, region.getId()) : null;
            Marker marker = offer == null ? null : marker(world, region, offer);
            if (marker != null) {
                found.get(offer.kind()).put(region.getId(), marker);
            }
        }
        this.layers.forEach((kind, layer) -> layer.replaceAll(world, found.get(kind)));
    }

    void show(@NotNull World world, @NotNull String id) {
        try {
            RegionManager manager = this.regions.get(BukkitAdapter.adapt(world));
            ProtectedRegion region = manager == null ? null : manager.getRegion(id);
            Offer offer = region == null || !this.markers.mayShow(names(world), id) ? null : offerOf(world, id);
            Marker marker = offer == null ? null : marker(world, region, offer);
            this.layers.forEach((kind, layer) -> put(layer, world, id, offer != null && offer.kind() == kind ? marker : null));
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not read the plot " + id + " from Realty.", ex);
        }
    }

    private static @NotNull List<String> names(@NotNull World world) {
        return List.of(world.getName(), world.getKey().toString());
    }

    private static void put(@NotNull MarkerLayer layer, @NotNull World world, @NotNull String id, @Nullable Marker marker) {
        if (marker == null) {
            layer.remove(world, id);
        } else {
            layer.put(world, id, marker);
        }
    }

    /**
     * Null when the plot is nothing for the map, or of a kind without a layer. Asks for the contracts alone: Realty's own
     * lists look up the names of all owners, which takes many times longer.
     */
    private @Nullable Offer offerOf(@NotNull World world, @NotNull String id) {
        RegionInfo plot = this.realty.getRegionInfo(id, world.getUID());
        LeaseholdContractEntity lease = plot.leasehold();
        if (plot.freehold() == null && lease == null) {
            // WorldGuard has many regions that are no plots
            return null;
        }
        Offer offer = null;
        if (plot.freehold() != null) {
            // An owner can sell a plot on, so one that is sold may be for sale as well
            offer = Offer.sale(plot.freehold().price(), plot.auction() != null);
        } else if (lease.tenantId() == null && lease.acceptingTenants()) {
            offer = Offer.rent(lease.price(), lease.durationSeconds());
        }
        Offer found = offer == null ? Offer.NONE : offer;
        return this.layers.containsKey(found.kind()) ? found : null;
    }

    private @Nullable Marker marker(@NotNull World world, @NotNull ProtectedRegion region, @NotNull Offer offer) {
        Marker.Builder shape = PlotShape.of(region, this.markers.settings().walls());
        return shape == null ? null : this.markers.of(shape, world.getName(), region.getId(), offer);
    }
}
