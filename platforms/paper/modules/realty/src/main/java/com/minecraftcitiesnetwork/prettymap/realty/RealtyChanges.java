package com.minecraftcitiesnetwork.prettymap.realty;

import io.github.md5sha256.realty.api.event.AuctionCancelledEvent;
import io.github.md5sha256.realty.api.event.AuctionCreatedEvent;
import io.github.md5sha256.realty.api.event.AuctionEndedEvent;
import io.github.md5sha256.realty.api.event.AuctionWonPurchaseEvent;
import io.github.md5sha256.realty.api.event.LandlordSetEvent;
import io.github.md5sha256.realty.api.event.LeaseExpiredEvent;
import io.github.md5sha256.realty.api.event.LeaseModificationResolvedEvent;
import io.github.md5sha256.realty.api.event.LeaseTerminatedEvent;
import io.github.md5sha256.realty.api.event.OfferPurchaseCompletedEvent;
import io.github.md5sha256.realty.api.event.PriceChangedEvent;
import io.github.md5sha256.realty.api.event.RealtyRegionEvent;
import io.github.md5sha256.realty.api.event.RegionBoughtEvent;
import io.github.md5sha256.realty.api.event.RegionCreatedEvent;
import io.github.md5sha256.realty.api.event.RegionDeletedEvent;
import io.github.md5sha256.realty.api.event.RegionRedefinedEvent;
import io.github.md5sha256.realty.api.event.RegionRenamedEvent;
import io.github.md5sha256.realty.api.event.RegionRentedEvent;
import io.github.md5sha256.realty.api.event.RegionUnrentedEvent;
import io.github.md5sha256.realty.api.event.ScheduledSubregionDeletedEvent;
import io.github.md5sha256.realty.api.event.TenantSetEvent;
import io.github.md5sha256.realty.api.event.TitleTransferredEvent;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import org.bukkit.World;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Looks at a plot again after anything has happened to it. */
final class RealtyChanges {

    /** Bukkit only tells of kinds of event that are named one by one. */
    private static final List<Class<? extends RealtyRegionEvent>> KINDS = List.of(
            AuctionCancelledEvent.class, AuctionCreatedEvent.class, AuctionEndedEvent.class,
            AuctionWonPurchaseEvent.class, LandlordSetEvent.class, LeaseExpiredEvent.class,
            LeaseModificationResolvedEvent.class, LeaseTerminatedEvent.class, OfferPurchaseCompletedEvent.class,
            PriceChangedEvent.class, RegionBoughtEvent.class, RegionCreatedEvent.class, RegionDeletedEvent.class,
            RegionRedefinedEvent.class, RegionRenamedEvent.class, RegionRentedEvent.class, RegionUnrentedEvent.class,
            ScheduledSubregionDeletedEvent.class, TenantSetEvent.class, TitleTransferredEvent.class);

    private RealtyChanges() {
    }

    /** @return what to unregister in the end */
    static @NotNull Listener follow(@NotNull Plugin plugin, @NotNull Executor worker, @NotNull Supplier<Plots> plots) {
        Listener listener = new Listener() {
        };
        for (Class<? extends RealtyRegionEvent> kind : KINDS) {
            plugin.getServer().getPluginManager().registerEvent(kind, listener, EventPriority.MONITOR, (ignored, event) -> {
                if (!(event instanceof RealtyRegionEvent change)) {
                    return;
                }
                World world = change.getRegion().world();
                String id = change.getRegionId();
                worker.execute(() -> plots.get().show(world, id));
                if (event instanceof RegionRenamedEvent renamed) {
                    worker.execute(() -> plots.get().show(world, renamed.getOldName()));
                }
            }, plugin);
        }
        return listener;
    }
}
