package com.minecraftcitiesnetwork.prettymap.towny;

import com.palmergames.bukkit.towny.event.DeleteNationEvent;
import com.palmergames.bukkit.towny.event.DeleteTownEvent;
import com.palmergames.bukkit.towny.event.NationAcceptAllyRequestEvent;
import com.palmergames.bukkit.towny.event.NationAddEnemyEvent;
import com.palmergames.bukkit.towny.event.NationAddTownEvent;
import com.palmergames.bukkit.towny.event.NationRemoveAllyEvent;
import com.palmergames.bukkit.towny.event.NationRemoveEnemyEvent;
import com.palmergames.bukkit.towny.event.NationRemoveTownEvent;
import com.palmergames.bukkit.towny.event.NewNationEvent;
import com.palmergames.bukkit.towny.event.NewTownEvent;
import com.palmergames.bukkit.towny.event.PlotChangeTypeEvent;
import com.palmergames.bukkit.towny.event.PlotClearEvent;
import com.palmergames.bukkit.towny.event.RenameNationEvent;
import com.palmergames.bukkit.towny.event.RenameResidentEvent;
import com.palmergames.bukkit.towny.event.RenameTownEvent;
import com.palmergames.bukkit.towny.event.TownAddResidentEvent;
import com.palmergames.bukkit.towny.event.TownAddResidentRankEvent;
import com.palmergames.bukkit.towny.event.TownBlockSettingsChangedEvent;
import com.palmergames.bukkit.towny.event.TownClaimEvent;
import com.palmergames.bukkit.towny.event.TownRemoveResidentEvent;
import com.palmergames.bukkit.towny.event.TownRemoveResidentRankEvent;
import com.palmergames.bukkit.towny.event.TownyLoadedDatabaseEvent;
import com.palmergames.bukkit.towny.event.nation.NationKingChangeEvent;
import com.palmergames.bukkit.towny.event.nation.NationMergeEvent;
import com.palmergames.bukkit.towny.event.nation.NationPreAddAllyEvent;
import com.palmergames.bukkit.towny.event.nation.NationRankAddEvent;
import com.palmergames.bukkit.towny.event.nation.NationRankRemoveEvent;
import com.palmergames.bukkit.towny.event.nation.NationSetSpawnEvent;
import com.palmergames.bukkit.towny.event.nation.NationTownLeaveEvent;
import com.palmergames.bukkit.towny.event.nation.toggle.NationToggleNeutralEvent;
import com.palmergames.bukkit.towny.event.nation.toggle.NationToggleOpenEvent;
import com.palmergames.bukkit.towny.event.nation.toggle.NationTogglePublicEvent;
import com.palmergames.bukkit.towny.event.plot.PlayerChangePlotTypeEvent;
import com.palmergames.bukkit.towny.event.plot.PlotNotForSaleEvent;
import com.palmergames.bukkit.towny.event.plot.PlotSetForSaleEvent;
import com.palmergames.bukkit.towny.event.plot.changeowner.PlotClaimEvent;
import com.palmergames.bukkit.towny.event.plot.changeowner.PlotUnclaimEvent;
import com.palmergames.bukkit.towny.event.plot.group.PlotGroupAddEvent;
import com.palmergames.bukkit.towny.event.plot.group.PlotGroupCreatedEvent;
import com.palmergames.bukkit.towny.event.plot.group.PlotGroupDeletedEvent;
import com.palmergames.bukkit.towny.event.town.TownMayorChangedEvent;
import com.palmergames.bukkit.towny.event.town.TownMergeEvent;
import com.palmergames.bukkit.towny.event.town.TownReclaimedEvent;
import com.palmergames.bukkit.towny.event.town.TownRuinedEvent;
import com.palmergames.bukkit.towny.event.town.TownSetForSaleEvent;
import com.palmergames.bukkit.towny.event.town.TownSetNotForSaleEvent;
import com.palmergames.bukkit.towny.event.town.TownSetOutpostSpawnEvent;
import com.palmergames.bukkit.towny.event.town.TownSetSpawnEvent;
import com.palmergames.bukkit.towny.event.town.TownUnclaimEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleExplosionEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleFireEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleMobsEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleNeutralEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownToggleOpenEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownTogglePVPEvent;
import com.palmergames.bukkit.towny.event.town.toggle.TownTogglePublicEvent;
import java.util.List;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/** Hears of whatever may look different on the map. Towny tells of many changes on other threads, and of some before it makes them. */
final class TownyNews implements AutoCloseable {

    private static final List<Class<? extends Event>> CHANGES = List.of(
            // Land
            TownClaimEvent.class, TownUnclaimEvent.class, NewTownEvent.class, DeleteTownEvent.class, TownMergeEvent.class,
            TownRuinedEvent.class, TownReclaimedEvent.class, TownyLoadedDatabaseEvent.class,
            // What stands on the cards of towns
            RenameTownEvent.class, RenameResidentEvent.class, TownMayorChangedEvent.class, TownAddResidentEvent.class,
            TownRemoveResidentEvent.class, TownAddResidentRankEvent.class, TownRemoveResidentRankEvent.class, TownSetSpawnEvent.class,
            TownSetOutpostSpawnEvent.class, TownSetForSaleEvent.class, TownSetNotForSaleEvent.class, TownToggleOpenEvent.class,
            TownTogglePublicEvent.class, TownToggleNeutralEvent.class, TownTogglePVPEvent.class, TownToggleFireEvent.class,
            TownToggleMobsEvent.class, TownToggleExplosionEvent.class,
            // Nations
            NewNationEvent.class, DeleteNationEvent.class, RenameNationEvent.class, NationMergeEvent.class, NationAddTownEvent.class,
            NationRemoveTownEvent.class, NationTownLeaveEvent.class, NationKingChangeEvent.class, NationSetSpawnEvent.class,
            NationPreAddAllyEvent.class, NationAcceptAllyRequestEvent.class, NationRemoveAllyEvent.class, NationAddEnemyEvent.class,
            NationRemoveEnemyEvent.class, NationRankAddEvent.class, NationRankRemoveEvent.class, NationToggleOpenEvent.class,
            NationTogglePublicEvent.class, NationToggleNeutralEvent.class,
            // Plots
            PlotSetForSaleEvent.class, PlotNotForSaleEvent.class, PlotClaimEvent.class, PlotUnclaimEvent.class, PlotChangeTypeEvent.class,
            PlayerChangePlotTypeEvent.class, PlotClearEvent.class, PlotGroupAddEvent.class, PlotGroupCreatedEvent.class,
            PlotGroupDeletedEvent.class, TownBlockSettingsChangedEvent.class);

    private final Listener listener = new Listener() {
    };

    /** @param tell runs on any thread */
    TownyNews(@NotNull Plugin plugin, @NotNull Runnable tell) {
        for (Class<? extends Event> kind : CHANGES) {
            plugin.getServer().getPluginManager().registerEvent(kind, this.listener, EventPriority.MONITOR,
                    (ignored, event) -> {
                        // A class above another one in this list hears of both
                        if (kind.isInstance(event)) {
                            tell.run();
                        }
                    }, plugin);
        }
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this.listener);
    }
}
