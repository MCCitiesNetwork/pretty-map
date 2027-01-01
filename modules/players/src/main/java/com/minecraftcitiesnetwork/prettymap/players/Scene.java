package com.minecraftcitiesnetwork.prettymap.players;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Whom the map shows in one world, and what they ride, as it was at one look. It gets old while nobody may know of some of them any more,
 * so ask {@link #askAgain} before it leaves the server. That only ever takes away. Main thread only.
 */
final class Scene {

    /** @param all also those who sit on a rider: the mount would give away each of them */
    private record Ridden(@NotNull Mount mount, @NotNull Set<UUID> all) {
    }

    /** In the order in which they were seen, as pages know them by their place in the list. */
    private final Map<UUID, Spot> spots = new LinkedHashMap<>();
    private final List<Ridden> mounts = new ArrayList<>();
    private boolean isLess;

    void add(@NotNull Spot spot) {
        this.spots.put(spot.id(), spot);
    }

    void add(@NotNull Mount mount, @NotNull Collection<Player> all) {
        this.mounts.add(new Ridden(mount, all.stream().map(Player::getUniqueId).collect(Collectors.toSet())));
    }

    boolean hasInFull(@NotNull UUID player) {
        Spot spot = this.spots.get(player);
        return spot != null && share(spot) == Share.FULL;
    }

    private static @NotNull Share share(@NotNull Spot spot) {
        return spot.doing() == Doing.UNTOLD ? Share.PIN : Share.FULL;
    }

    /**
     * Takes out whoever may not be shown any more, and makes a pin of who only wants to be one by now. All others stay where they were.
     */
    void askAgain(@NotNull Collection<Player> players, @NotNull SpotReader reader, boolean hasFaces) {
        lower(players, reader::shareOf, player -> reader.read(player, hasFaces));
    }

    /** The same for players whom a newer one has seen in this very tick, without asking the server again. */
    void follow(@NotNull Collection<Player> players, @NotNull Scene newer) {
        lower(players, player -> {
            Spot spot = newer.spots.get(player.getUniqueId());
            return spot == null ? Share.HIDDEN : share(spot);
        }, player -> newer.spots.get(player.getUniqueId()));
    }

    private void lower(@NotNull Collection<Player> players, @NotNull Function<Player, Share> shareOf,
                       @NotNull Function<Player, @Nullable Spot> pinOf) {
        Set<UUID> less = new HashSet<>();
        try {
            for (Player player : players) {
                Spot spot = this.spots.get(player.getUniqueId());
                if (spot == null) {
                    continue;
                }
                Share share = shareOf.apply(player);
                if (share.compareTo(share(spot)) < 0) {
                    less.add(spot.id());
                    Spot pin = share == Share.HIDDEN ? null : pinOf.apply(player);
                    if (pin == null) {
                        this.spots.remove(spot.id());
                    } else {
                        this.spots.put(pin.id(), pin);
                    }
                }
            }
        } finally {
            // Also when asking one of them fails: nobody asks again about those before
            forgetMounts(less);
        }
    }

    /** Takes out everybody else. */
    void keepOnly(@NotNull Collection<Player> players) {
        int known = 0;
        for (Player player : players) {
            known += this.spots.containsKey(player.getUniqueId()) ? 1 : 0;
        }
        if (known == this.spots.size()) {
            return;
        }
        Set<UUID> gone = new HashSet<>(this.spots.keySet());
        players.forEach(player -> gone.remove(player.getUniqueId()));
        this.spots.keySet().removeAll(gone);
        forgetMounts(gone);
    }

    private void forgetMounts(@NotNull Set<UUID> less) {
        if (!less.isEmpty()) {
            this.isLess = true;
            this.mounts.removeIf(ridden -> ridden.all.stream().anyMatch(less::contains));
        }
    }

    /** Whether somebody or something was taken out since this was last asked. */
    boolean takeLess() {
        boolean was = this.isLess;
        this.isLess = false;
        return was;
    }

    /** A copy for any thread. */
    @NotNull List<Spot> spots() {
        return List.copyOf(this.spots.values());
    }

    /** A copy for any thread. */
    @NotNull List<Mount> mounts() {
        return this.mounts.stream().map(Ridden::mount).toList();
    }
}
