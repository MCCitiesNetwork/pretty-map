package com.minecraftcitiesnetwork.prettymap.playerwarps;

import com.minecraftcitiesnetwork.prettymap.steps.KeptMarkers.Found;
import com.minecraftcitiesnetwork.prettymap.steps.Where;
import com.olziedev.playerwarps.api.player.WPlayer;
import com.olziedev.playerwarps.api.warp.WLocation;
import com.olziedev.playerwarps.api.warp.WRate;
import com.olziedev.playerwarps.api.warp.Warp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.World;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Copies what is shown out of PlayerWarps. Main thread only. */
final class WarpReader {

    private WarpReader() {
    }

    /**
     * What the map needs of a warp, or null when it does not show here.
     *
     * @param open the worlds of this server whose warps show
     */
    static @Nullable Found<Place> read(@NotNull Warp warp, @Nullable UUID server, @NotNull Map<World, Where> open) {
        WLocation location = warp.getWarpLocation();
        // Warps on other servers of the network have no world here
        World world = location == null ? null : location.getBukkitWorld();
        Where where = world == null ? null : open.get(world);
        if (where == null || warp.isWarpLocked()) {
            return null;
        }
        String id = String.valueOf(warp.getID());
        return new Found<>(id, where, id, place(warp, location, server));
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
