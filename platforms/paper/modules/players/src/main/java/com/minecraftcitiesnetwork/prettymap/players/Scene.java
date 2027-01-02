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
    private @Nullable IllegalStateException problem;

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
     *
     * @return whether there was anybody like that
     */
    boolean askAgain(@NotNull Collection<Player> players, @NotNull SpotReader reader, boolean hasFaces) {
        return lower(players, reader::shareOf, player -> reader.read(player, hasFaces));
    }

    /** The same for players whom a newer one has seen in this very tick, without asking the server again. */
    boolean follow(@NotNull Collection<Player> players, @NotNull Scene newer) {
        return lower(players, player -> {
            Spot spot = newer.spots.get(player.getUniqueId());
            return spot == null ? Share.HIDDEN : share(spot);
        }, player -> newer.spots.get(player.getUniqueId()));
    }

    private boolean lower(@NotNull Collection<Player> players, @NotNull Function<Player, Share> shareOf,
                          @NotNull Function<Player, @Nullable Spot> pinOf) {
        Set<UUID> less = new HashSet<>();
        for (Player player : players) {
            Spot spot = this.spots.get(player.getUniqueId());
            if (spot == null) {
                continue;
            }
            Spot pin = null;
            try {
                Share share = shareOf.apply(player);
                if (share.compareTo(share(spot)) >= 0) {
                    continue;
                }
                pin = share == Share.HIDDEN ? null : pinOf.apply(player);
            } catch (RuntimeException | Error ex) {
                // Nobody knows now whether the map may still show them
                cannotAsk(player, ex);
            }
            less.add(spot.id());
            if (pin == null) {
                this.spots.remove(spot.id());
            } else {
                this.spots.put(pin.id(), pin);
            }
        }
        return forgetMounts(less);
    }

    /** Takes out everybody else. Returns whether there was anybody. */
    boolean keepOnly(@NotNull Collection<Player> players) {
        int known = 0;
        for (Player player : players) {
            known += this.spots.containsKey(player.getUniqueId()) ? 1 : 0;
        }
        if (known == this.spots.size()) {
            return false;
        }
        Set<UUID> gone = new HashSet<>(this.spots.keySet());
        players.forEach(player -> gone.remove(player.getUniqueId()));
        this.spots.keySet().removeAll(gone);
        return forgetMounts(gone);
    }

    private boolean forgetMounts(@NotNull Set<UUID> less) {
        if (less.isEmpty()) {
            return false;
        }
        this.mounts.removeIf(ridden -> ridden.all.stream().anyMatch(less::contains));
        return true;
    }

    /** Nobody else has to wait for that. {@link #throwProblem} tells of it later. */
    void cannotAsk(@NotNull Player player, @NotNull Throwable problem) {
        this.problem = new IllegalStateException("Could not look at the player " + player.getUniqueId(), problem);
    }

    /** Fails when asking somebody has failed, for the log. */
    void throwProblem() {
        IllegalStateException thrown = this.problem;
        this.problem = null;
        if (thrown != null) {
            throw thrown;
        }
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
