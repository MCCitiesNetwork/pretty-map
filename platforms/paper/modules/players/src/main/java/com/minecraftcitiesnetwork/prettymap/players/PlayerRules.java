package com.minecraftcitiesnetwork.prettymap.players;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Puts together what a player chose, what the owner of the server set, and who never shows. Main thread only. */
record PlayerRules(@NotNull MapChoices choices, @NotNull Supplier<PlayerSettings> settings) {

    /**
     * Whoever has it set to false is never on the map. The other way round, whoever has all permissions would vanish from it.
     */
    static final String SHOWN = "prettymap.shown";

    /** How much the map shows of somebody right now. */
    @NotNull Share of(@NotNull Player player) {
        Share share = allowed(player);
        return share == Share.HIDDEN || whyHidden(player) != null ? Share.HIDDEN : share;
    }

    /** How much their choice and the settings allow, wherever they are and whatever they do. */
    @NotNull Share allowed(@NotNull Player player) {
        PlayerSettings now = this.settings.get();
        return Share.of(this.choices.of(player), now.atFirst(), now.atMost());
    }

    /** Why the map does not show somebody whatever they chose, as in the names of the texts {@code game.why-}. Null when it does. */
    @Nullable String whyHidden(@NotNull Player player) {
        if (player.getGameMode() == GameMode.SPECTATOR) {
            return "spectator";
        }
        // Vanish plugins mark their players this way. No setting shows those
        if (player.isInvisible() && !this.settings.get().showsInvisible() || isVanished(player)) {
            return "invisible";
        }
        if (!player.hasPermission(SHOWN)) {
            return "permission";
        }
        if (this.settings.get().hide().isEmpty()) {
            return null;
        }
        World world = player.getWorld();
        return this.settings.get().whyHidden(List.of(world.getName(), world.getKey().toString()),
                player.getGameMode().name().toLowerCase(Locale.ROOT), player.isSneaking(), () -> isUnderground(player));
    }

    /** Vanish plugins have no other way in common. Paper deprecates it for keeping data, and names nothing else for reading that of others. */
    @SuppressWarnings("deprecation")
    private static boolean isVanished(@NotNull Player player) {
        for (MetadataValue note : player.getMetadata("vanished")) {
            if (note.asBoolean()) {
                return true;
            }
        }
        return false;
    }

    /** Whether there is no light of the sky and natural ground above, so that cellars count and rooms without a window do not. */
    private static boolean isUnderground(@NotNull Player player) {
        Block head = player.getEyeLocation().getBlock();
        if (!player.getWorld().hasSkyLight() || head.getLightFromSky() > 0) {
            return false;
        }
        for (int y = player.getWorld().getHighestBlockYAt(head.getX(), head.getZ()); y > head.getY(); y--) {
            Material above = player.getWorld().getType(head.getX(), y, head.getZ());
            if (Tag.BASE_STONE_OVERWORLD.isTagged(above) || Tag.DIRT.isTagged(above) || Tag.SAND.isTagged(above)
                    || Tag.BADLANDS_TERRACOTTA.isTagged(above) || above == Material.GRAVEL) {
                return true;
            }
        }
        return false;
    }
}
