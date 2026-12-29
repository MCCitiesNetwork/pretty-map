package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.olziedev.playerwarps.api.PlayerWarpsAPI;
import com.olziedev.playerwarps.api.player.WPlayer;
import com.olziedev.playerwarps.api.warp.WLocation;
import com.olziedev.playerwarps.api.warp.WRate;
import com.olziedev.playerwarps.api.warp.Warp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Copies what is shown out of PlayerWarps. Main thread only. */
final class WarpReader {

    private WarpReader() {
    }

    /** Worlds without a warp that shows are there as well, or the last warp of a world would stay on the map. */
    static @NotNull Map<World, List<Place>> read(@NotNull PlayerWarpsAPI api, @NotNull List<World> worlds,
                                                  @NotNull Predicate<World> mayShow) {
        Map<World, List<Place>> warps = new HashMap<>();
        worlds.forEach(world -> warps.put(world, new ArrayList<>()));
        Set<World> open = worlds.stream().filter(mayShow).collect(Collectors.toSet());
        UUID server = api.getConsoleUUID();
        for (Warp warp : api.getPlayerWarps(false)) {
            WLocation location = warp.getWarpLocation();
            // Warps on other servers of the network have no world here
            World world = location == null ? null : location.getBukkitWorld();
            if (world != null && open.contains(world) && !warp.isWarpLocked()) {
                warps.get(world).add(place(warp, location, server));
            }
        }
        return warps;
    }

    private static @NotNull Place place(@NotNull Warp warp, @NotNull WLocation location, @Nullable UUID server) {
        WPlayer owner = warp.getWarpPlayer();
        WRate rate = warp.getWarpRate();
        Double price = warp.getWarpCost();
        String password = warp.getWarpPassword();
        return new Place(warp.getID(), text(warp.getWarpDisplayName()), text(warp.getWarpName()),
                warp.getUUID() == null || warp.getUUID().equals(server) ? null : warp.getUUID(),
                owner == null ? "" : text(owner.getName()), categories(warp), text(warp.getWarpDescription(false)),
                location.getX(), location.getY(), location.getZ(), warp.getWarpVisit().getWarpVisits(),
                rate.getRateAverage(), rate.getPlayersRatedAmount(), text(rate.getRateStars()), warp.getFavoriteCount(),
                price == null ? 0 : price, warp.getWarpDate(),
                warp.getSponsorWarp() == null ? null : sponsorMessage(warp),
                password != null && !password.isEmpty(), warp.isWhitelistEnabled(), location.isLocationSafe());
    }

    private static @NotNull String sponsorMessage(@NotNull Warp warp) {
        try {
            return text(warp.getSponsorMessage());
        } catch (NoSuchMethodError ex) {
            // Before PlayerWarps 7.12 there was none
            return "";
        }
    }

    private static @NotNull List<Place.Category> categories(@NotNull Warp warp) {
        return warp.getWarpCategory() == null ? List.of() : warp.getWarpCategory().stream()
                .filter(category -> category != null && !category.isAll())
                .map(category -> new Place.Category(text(category.getName()), text(category.getDisplayName()))).toList();
    }

    private static @NotNull String text(@Nullable String text) {
        return text == null ? "" : text;
    }
}
