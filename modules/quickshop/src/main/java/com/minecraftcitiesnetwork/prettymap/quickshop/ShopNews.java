package com.minecraftcitiesnetwork.prettymap.quickshop;

import com.ghostchu.quickshop.api.event.AbstractQSEvent;
import com.ghostchu.quickshop.api.event.Phase;
import com.ghostchu.quickshop.api.event.PhasedEvent;
import com.ghostchu.quickshop.api.event.QSConfigurationReloadEvent;
import com.ghostchu.quickshop.api.event.inventory.ShopInventoryCalculateEvent;
import com.ghostchu.quickshop.api.event.management.ShopDeleteEvent;
import com.ghostchu.quickshop.api.event.management.ShopEvent;
import com.ghostchu.quickshop.api.event.management.ShopLoadEvent;
import com.ghostchu.quickshop.api.event.management.ShopUnloadEvent;
import com.ghostchu.quickshop.api.event.settings.ShopSettingEvent;
import com.ghostchu.quickshop.api.event.settings.type.ShopItemEvent;
import com.ghostchu.quickshop.api.shop.Shop;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Notes which shops changed, from any thread, as QuickShop calls some events elsewhere. Whoever trades once causes about ten of them. */
final class ShopNews implements Listener {

    private final Function<Shop<?, ?>, @Nullable Place> places;
    /** Empty for those that are gone. */
    private final Map<Place, Optional<Shop<?, ?>>> changed = new ConcurrentHashMap<>();
    private final Map<Place, Count> counts = new ConcurrentHashMap<>();
    /** Where shops were read since the last time that all were. */
    private volatile Set<Place> known = ConcurrentHashMap.newKeySet();
    private volatile boolean isAllChanged = true;

    ShopNews(@NotNull Function<Shop<?, ?>, @Nullable Place> places) {
        this.places = places;
    }

    /** All events of QuickShop have one list of listeners, so several methods would each hear all of them. */
    @EventHandler(priority = EventPriority.MONITOR)
    void onEvent(@NotNull AbstractQSEvent event) {
        switch (event) {
            case ShopInventoryCalculateEvent count -> {
                Place place = this.places.apply(count.getShop());
                if (place != null) {
                    this.counts.merge(place, new Count(count.getStock(), count.getSpace(), false), Count::then);
                }
            }
            case QSConfigurationReloadEvent reload -> this.isAllChanged = true;
            case ShopLoadEvent load -> load.shop().ifPresent(this::meet);
            // Its chunk went. The shop is still there
            case ShopUnloadEvent unload -> { }
            // Before POST somebody may still forbid a change, and RETRIEVE only says that somebody asked
            case PhasedEvent phased when phased.phase() == Phase.POST -> hear(phased);
            default -> { }
        }
    }

    private void hear(@NotNull PhasedEvent event) {
        Shop<?, ?> shop = event instanceof ShopSettingEvent<?> setting ? setting.shop() : event instanceof ShopEvent about ? about.shop().orElse(null) : null;
        Place place = shop == null ? null : this.places.apply(shop);
        if (place == null) {
            return;
        }
        if (event instanceof ShopDeleteEvent || event instanceof ShopItemEvent) {
            this.counts.put(place, Count.NOTHING_KNOWN);
        }
        this.changed.put(place, event instanceof ShopDeleteEvent ? Optional.empty() : Optional.of(shop));
    }

    /** This comes with each chunk that has shops. */
    private void meet(@NotNull Shop<?, ?> shop) {
        Place place = this.places.apply(shop);
        if (place != null && !this.known.contains(place)) {
            this.changed.putIfAbsent(place, Optional.of(shop));
        }
    }

    @EventHandler
    void onLoad(@NotNull WorldLoadEvent event) {
        this.isAllChanged = true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void onUnload(@NotNull WorldUnloadEvent event) {
        this.isAllChanged = true;
    }

    /** Whether all shops have to be read again, since the last time that somebody asked. */
    boolean takeAll() {
        if (!this.isAllChanged) {
            return false;
        }
        this.isAllChanged = false;
        this.known = ConcurrentHashMap.newKeySet();
        return true;
    }

    void know(@NotNull Place place) {
        this.known.add(place);
    }

    boolean hasChanged() {
        return !this.changed.isEmpty();
    }

    /** After a failure, as what was taken is lost. */
    void forget() {
        this.isAllChanged = true;
    }

    @NotNull Map<Place, Optional<Shop<?, ?>>> takeChanged() {
        Map<Place, Optional<Shop<?, ?>>> taken = take(this.changed);
        taken.forEach((place, shop) -> {
            if (shop.isEmpty()) {
                this.known.remove(place);
            }
        });
        return taken;
    }

    boolean hasCounts() {
        return !this.counts.isEmpty();
    }

    @NotNull Map<Place, Count> takeCounts() {
        return take(this.counts);
    }

    /** Whatever comes meanwhile is either in what this returns or waits for the next time. */
    private static <T> @NotNull Map<Place, T> take(@NotNull Map<Place, T> from) {
        if (from.isEmpty()) {
            return Map.of();
        }
        Map<Place, T> taken = new HashMap<>();
        for (Place place : from.keySet()) {
            T one = from.remove(place);
            if (one != null) {
                taken.put(place, one);
            }
        }
        return taken;
    }
}
