package com.minecraftcitiesnetwork.prettymap.lands;

import java.util.List;
import me.angeschossen.lands.api.events.ChunkDeleteEvent;
import me.angeschossen.lands.api.events.ChunkPostClaimEvent;
import me.angeschossen.lands.api.events.LandBanPlayerEvent;
import me.angeschossen.lands.api.events.LandDeleteEvent;
import me.angeschossen.lands.api.events.LandOwnerChangeEvent;
import me.angeschossen.lands.api.events.LandRenameEvent;
import me.angeschossen.lands.api.events.LandTrustPlayerEvent;
import me.angeschossen.lands.api.events.LandUntrustPlayerEvent;
import me.angeschossen.lands.api.events.PlayerLeaveLandEvent;
import me.angeschossen.lands.api.events.land.LandConvertEvent;
import me.angeschossen.lands.api.events.land.claiming.LandMergeEvent;
import me.angeschossen.lands.api.events.land.claiming.LandUnclaimAllEvent;
import me.angeschossen.lands.api.events.land.claiming.selection.LandClaimSelectionEvent;
import me.angeschossen.lands.api.events.land.claiming.selection.LandUnclaimSelectionEvent;
import me.angeschossen.lands.api.events.land.create.LandPostCreateEvent;
import me.angeschossen.lands.api.events.land.spawn.LandSpawnRemoveEvent;
import me.angeschossen.lands.api.events.land.spawn.LandSpawnSetEvent;
import me.angeschossen.lands.api.events.memberholder.MemberHolderLevelChangedEvent;
import me.angeschossen.lands.api.events.memberholder.MemberHolderRelationChangeEvent;
import me.angeschossen.lands.api.events.nation.edit.NationCreateEvent;
import me.angeschossen.lands.api.events.nation.edit.NationDeleteEvent;
import me.angeschossen.lands.api.events.nation.edit.NationRenameEvent;
import me.angeschossen.lands.api.events.nation.member.NationTrustLandEvent;
import me.angeschossen.lands.api.events.nation.member.NationUntrustLandEvent;
import me.angeschossen.lands.api.events.player.role.PlayerToggleRoleFlagEvent;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * Hears of whatever may look different on the map. Lands tells of many changes on other threads, and of some before it makes them.
 * It tells nobody of money, categories and colours.
 */
final class LandsNews implements AutoCloseable {

    static final List<Class<? extends Event>> CHANGES = List.of(
            // Land
            ChunkPostClaimEvent.class, ChunkDeleteEvent.class, LandMergeEvent.class, LandUnclaimAllEvent.class,
            LandClaimSelectionEvent.class, LandUnclaimSelectionEvent.class, LandPostCreateEvent.class, LandDeleteEvent.class,
            LandConvertEvent.class,
            // What stands on the cards of lands
            LandRenameEvent.class, LandOwnerChangeEvent.class, LandTrustPlayerEvent.class, LandUntrustPlayerEvent.class,
            PlayerLeaveLandEvent.class, LandBanPlayerEvent.class, LandSpawnSetEvent.class, LandSpawnRemoveEvent.class,
            MemberHolderLevelChangedEvent.class, MemberHolderRelationChangeEvent.class,
            // Whether visitors may come
            PlayerToggleRoleFlagEvent.class,
            // Nations
            NationCreateEvent.class, NationDeleteEvent.class, NationRenameEvent.class, NationTrustLandEvent.class,
            NationUntrustLandEvent.class);

    private final Listener listener = new Listener() {
    };

    /** @param tell runs on any thread */
    LandsNews(@NotNull Plugin plugin, @NotNull Runnable tell) {
        for (Class<? extends Event> kind : CHANGES) {
            plugin.getServer().getPluginManager().registerEvent(kind, this.listener, EventPriority.MONITOR,
                    (ignored, event) -> tell.run(), plugin);
        }
    }

    @Override
    public void close() {
        HandlerList.unregisterAll(this.listener);
    }
}
