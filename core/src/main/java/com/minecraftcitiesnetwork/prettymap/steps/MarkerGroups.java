package com.minecraftcitiesnetwork.prettymap.steps;

import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The markers that a module has on the map, in groups that change together, such as all of one town. It knows what each group was made
 * of, so nothing has to be made or shown again for a group that is still the same. For one thread only.
 *
 * <p>Begin a round, ask {@link #isSame} for each group there is, {@link #show} those that are not, and end the round.
 *
 * @param <G> what tells one group from another
 */
public final class MarkerGroups<G> {

    /** A marker and where it goes. */
    public record Made(@NotNull MarkerLayer layer, @NotNull String id, @NotNull Marker marker) {
    }

    private record Spot(@NotNull MarkerLayer layer, @NotNull Key world, @NotNull String id) {
    }

    private static final class Group {
        private Key world;
        private Object basis;
        private Map<Spot, Marker> markers = Map.of();
        private int round;
    }

    private final Map<G, Group> groups = new HashMap<>();
    /** What groups had until this round. */
    private final Set<Spot> gone = new HashSet<>();
    private int round;
    private boolean isAnew;
    /** Whether the layers have everything that the groups say. */
    private boolean isComplete = true;

    /** @param isAnew whether no group counts as the same, such as after other settings. It has to be a round for all of them then */
    public void begin(boolean isAnew) {
        this.round++;
        this.isAnew = isAnew || !this.isComplete;
        this.isComplete = false;
    }

    /**
     * Whether what is on the map of a group was made of the same.
     *
     * @param basis everything that its markers depend on
     */
    public boolean isSame(@NotNull G id, @NotNull Object basis) {
        Group group = this.groups.get(id);
        if (this.isAnew || group == null || !basis.equals(group.basis)) {
            return false;
        }
        group.round = this.round;
        return true;
    }

    /** Puts these markers in the place of those that the group had. */
    public void show(@NotNull G id, @NotNull Key world, @NotNull Object basis, @NotNull Collection<Made> markers) {
        Map<Spot, Marker> now = HashMap.newHashMap(markers.size());
        markers.forEach(made -> now.put(new Spot(made.layer, world, made.id), made.marker));
        Group group = this.groups.computeIfAbsent(id, any -> new Group());
        now.forEach((spot, marker) -> {
            if (this.isAnew || !marker.equals(group.markers.get(spot))) {
                spot.layer.put(world, spot.id, marker);
            }
        });
        group.markers.keySet().stream().filter(spot -> !now.containsKey(spot)).forEach(this.gone::add);
        group.world = world;
        group.basis = basis;
        group.markers = now;
        group.round = this.round;
    }

    /**
     * Removes the groups that nobody asked for or showed since {@link #begin}.
     *
     * @param worlds those that are loaded. What was in another one stays, as nobody can say anything of it now
     * @param asked  the groups that this round was about, or null for all
     */
    public void end(@NotNull Set<Key> worlds, @Nullable Set<G> asked) {
        if (asked == null) {
            for (Iterator<Group> all = this.groups.values().iterator(); all.hasNext();) {
                Group group = all.next();
                if (group.round != this.round && worlds.contains(group.world)) {
                    this.gone.addAll(group.markers.keySet());
                    all.remove();
                }
            }
        } else {
            for (G id : asked) {
                Group group = this.groups.get(id);
                if (group != null && group.round != this.round && worlds.contains(group.world)) {
                    this.gone.addAll(group.markers.keySet());
                    this.groups.remove(id);
                }
            }
        }
        if (!this.gone.isEmpty()) {
            // Something may have gone from one group to another, such as a plot that a town gave away
            this.groups.values().forEach(group -> group.markers.forEach((spot, marker) -> {
                if (this.gone.remove(spot)) {
                    spot.layer.put(spot.world, spot.id, marker);
                }
            }));
            this.gone.forEach(spot -> spot.layer.remove(spot.world, spot.id));
            this.gone.clear();
        }
        this.isComplete = asked == null || !this.isAnew;
    }
}
