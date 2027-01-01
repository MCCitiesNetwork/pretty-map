package com.minecraftcitiesnetwork.prettymap.players;

import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Knows which face belongs to a player. Runs on the main thread, so it reads a profile only now and then. */
final class PlayerFaces {

    /** Plugins can change a skin while somebody plays, so profiles are read again after this many ticks. */
    private static final int LOOK_AGAIN = 1200;

    /** So many profiles are read in one tick at most, as a full server would feel it when the first page opens. */
    private static final int AT_ONCE = 10;

    private final FaceStore store;
    private final Map<Player, Look> looks = new WeakHashMap<>();
    private int tick;
    private int readInTick;

    /** What a player's profile said, and at which tick to read it again. */
    private record Look(@Nullable String texture, boolean isSlim, int until) {
    }

    PlayerFaces(@NotNull FaceStore store) {
        this.store = store;
    }

    /** Empty while there is no face, or no skin at all. */
    synchronized @NotNull String of(@NotNull Player player) {
        // No common clock on Folia
        int now = (int) (System.nanoTime() / 50_000_000L);
        Look look = this.looks.get(player);
        if ((look == null || now >= look.until) && mayRead(now)) {
            // The first round is shorter by a different time for everybody, so not all are read in the same tick
            int wait = look == null ? Math.floorMod(player.getUniqueId().hashCode(), LOOK_AGAIN) : LOOK_AGAIN;
            PlayerTextures textures = player.getPlayerProfile().getTextures();
            look = new Look(FaceStore.textureIn(textures.getSkin()),
                    textures.getSkinModel() == PlayerTextures.SkinModel.SLIM, now + wait);
            this.looks.put(player, look);
        }
        return look == null || look.texture == null ? ""
                : Objects.requireNonNullElse(this.store.keyOf(look.texture, look.isSlim), "");
    }

    private boolean mayRead(int now) {
        if (now != this.tick) {
            this.tick = now;
            this.readInTick = 0;
        }
        return this.readInTick++ < AT_ONCE;
    }
}
