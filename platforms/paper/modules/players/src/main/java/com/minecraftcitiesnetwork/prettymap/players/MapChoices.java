package com.minecraftcitiesnetwork.prettymap.players;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** How much each player lets the map show of them. The server keeps the choice with the player's own data. Main thread only. */
final class MapChoices {

    private final NamespacedKey hidden;
    private final NamespacedKey pinOnly;
    /** Until version 0.1.4 this was the same as no mark at all. */
    private final NamespacedKey full;

    MapChoices(@NotNull Plugin plugin) {
        this.hidden = new NamespacedKey(plugin, "hidden");
        this.pinOnly = new NamespacedKey(plugin, "pin-only");
        this.full = new NamespacedKey(plugin, "full");
    }

    /** Null for somebody who never chose. */
    @Nullable Share of(@NotNull Player player) {
        PersistentDataContainer marks = player.getPersistentDataContainer();
        return marks.has(this.hidden) ? Share.HIDDEN : marks.has(this.pinOnly) ? Share.PIN : marks.has(this.full) ? Share.FULL : null;
    }

    void choose(@NotNull Player player, @NotNull Share share) {
        PersistentDataContainer marks = player.getPersistentDataContainer();
        marks.remove(this.hidden);
        marks.remove(this.pinOnly);
        marks.remove(this.full);
        marks.set(switch (share) {
            case HIDDEN -> this.hidden;
            case PIN -> this.pinOnly;
            case FULL -> this.full;
        }, PersistentDataType.BOOLEAN, true);
    }
}
