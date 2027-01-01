package com.minecraftcitiesnetwork.prettymap.players;

import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.type.Bed;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What the map tells of one player in this world, and nothing more than it may. Main thread only. */
record SpotReader(@NotNull World world, @NotNull Ground ground, @NotNull PlayerRules rules, @NotNull PlayerFaces faces) {

    /** Which places of the world are on the map. */
    @FunctionalInterface
    interface Ground {
        boolean holds(@NotNull World world, int x, int z);
    }

    /**
     * A look can go on for some ticks, and meanwhile players leave. Whoever is back by then is online, as the server goes by their id, but
     * comes as another object. This one still has the place where they left.
     */
    boolean isHere(@NotNull Player player) {
        return player.isConnected() && player.isOnline() && player.getWorld().equals(this.world);
    }

    /** Hidden is also who is not here any more. */
    @NotNull Share shareOf(@NotNull Player player) {
        return isHere(player) ? shareAt(player, player.getLocation()) : Share.HIDDEN;
    }

    private @NotNull Share shareAt(@NotNull Player player, @NotNull Location at) {
        // The page would not draw them, but whoever reads along would know where they are
        return this.ground.holds(this.world, at.getBlockX(), at.getBlockZ()) ? this.rules.of(player) : Share.HIDDEN;
    }

    /** Null when the map does not show them. */
    @Nullable Spot read(@NotNull Player player, boolean hasFaces) {
        Location at = player.getLocation();
        Share share = shareAt(player, at);
        if (share == Share.HIDDEN) {
            return null;
        }
        String face = hasFaces ? this.faces.of(player) : null;
        if (share == Share.PIN) {
            return Spot.pin(player.getUniqueId(), player.getName(), face, at.getX(), top(at), at.getZ());
        }
        Doing doing = Doing.of(player.isInsideVehicle(), player.isGliding(), player.isFlying(), player.isInWater(),
                player.getPose());
        Spot spot = Spot.of(player.getUniqueId(), player.getName(), face, at.getX(), at.getY(), at.getZ(), at.getYaw(), doing);
        return doing == Doing.SLEEPING && at.getBlock().getBlockData() instanceof Bed bed ? spot.lying(towardsFeet(bed)) : spot;
    }

    private static float towardsFeet(@NotNull Bed bed) {
        Vector way = bed.getFacing().getOppositeFace().getDirection();
        return new Location(null, 0, 0, 0).setDirection(way).getYaw();
    }

    /** The height of the ground or roof there, and under a ceiling that of the floor below. Not of trees, or whoever follows them goes up and down with each. */
    private int top(@NotNull Location at) {
        int x = at.getBlockX();
        int z = at.getBlockZ();
        if (!this.world.hasCeiling()) {
            return this.world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
        }
        int y = Math.min(at.getBlockY(), this.world.getMaxHeight());
        while (y > this.world.getMinHeight() && this.world.getBlockAt(x, y - 1, z).isPassable()) {
            y--;
        }
        return y;
    }
}
