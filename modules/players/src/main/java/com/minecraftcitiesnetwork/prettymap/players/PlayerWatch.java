package com.minecraftcitiesnetwork.prettymap.players;

import com.minecraftcitiesnetwork.prettymap.web.LiveFeed;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.jetbrains.annotations.NotNull;

/** Tells open pages and websites that ask where players are, once a second. Runs on the main thread, and only while somebody looks. */
final class PlayerWatch implements Runnable {

    /** Which places of the world are on the map. */
    @FunctionalInterface
    interface Ground {
        boolean holds(@NotNull World world, int x, int z);
    }

    private final World world;
    private final Ground ground;
    private final LiveFeed feed;
    private final MapChoices choices;
    private final PlayerFaces faces;
    private final BooleanSupplier hasFaces;
    private final PlayerNews news;
    private final PlayerAnswers answers = new PlayerAnswers();

    /** @param hasFaces whether names have a face beside them. May change at any time */
    PlayerWatch(@NotNull World world, @NotNull Ground ground, @NotNull LiveFeed feed, @NotNull MapChoices choices,
                       @NotNull PlayerFaces faces, @NotNull BooleanSupplier hasFaces) {
        this.world = world;
        this.ground = ground;
        this.feed = feed;
        this.choices = choices;
        this.faces = faces;
        this.hasFaces = hasFaces;
        this.news = new PlayerNews(feed);
        feed.answer(PlayerNews.PART, this.answers::ask);
    }

    @Override
    public void run() {
        boolean isWatched = this.feed.isWatched();
        if (!isWatched) {
            this.news.forget();
            if (!this.answers.isAsked()) {
                return;
            }
        }
        List<Spot> spots = new ArrayList<>();
        for (Player player : this.world.getPlayers()) {
            if (isShown(player)) {
                spots.add(spot(player));
            }
        }
        if (isWatched) {
            this.news.tell(spots);
        }
        this.answers.tell(spots);
    }

    private @NotNull Spot spot(@NotNull Player player) {
        Location at = player.getLocation();
        String face = this.hasFaces.getAsBoolean() ? this.faces.of(player) : null;
        if (this.choices.isPinOnly(player)) {
            return Spot.pin(player.getUniqueId(), player.getName(), face, at.getX(), top(at), at.getZ());
        }
        return Spot.of(player.getUniqueId(), player.getName(), face, at.getX(), at.getY(), at.getZ(), at.getYaw(),
                Doing.of(player.isInsideVehicle(), player.isGliding(), player.isFlying()));
    }

    /** The height of the ground or roof there, and under a ceiling that of the floor below. */
    private int top(@NotNull Location at) {
        int x = at.getBlockX();
        int z = at.getBlockZ();
        if (!this.world.hasCeiling()) {
            return this.world.getHighestBlockYAt(x, z) + 1;
        }
        int y = Math.min(at.getBlockY(), this.world.getMaxHeight());
        while (y > this.world.getMinHeight() && this.world.getBlockAt(x, y - 1, z).isPassable()) {
            y--;
        }
        return y;
    }

    private boolean isShown(@NotNull Player player) {
        // Vanish plugins mark their players this way
        return player.getGameMode() != GameMode.SPECTATOR && !player.isInvisible()
                && !this.choices.isHidden(player)
                && player.getMetadata("vanished").stream().noneMatch(MetadataValue::asBoolean)
                // The page would not draw them, but whoever reads along would know where they are
                && this.ground.holds(this.world, player.getLocation().getBlockX(), player.getLocation().getBlockZ());
    }
}
