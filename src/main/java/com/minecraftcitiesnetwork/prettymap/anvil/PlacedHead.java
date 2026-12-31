package com.minecraftcitiesnetwork.prettymap.anvil;

import com.minecraftcitiesnetwork.prettymap.skin.SkinAddress;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The head of a player that stands in a world.
 *
 * @param x    where its block is, as the next two
 * @param skin what it wears: {@link #SKIN} and the id of a skin, or {@link #PLAYER} and the name or id of a player
 */
public record PlacedHead(int x, int y, int z, @NotNull String skin) {

    public static final String SKIN = "skin:";
    public static final String PLAYER = "player:";
    /** Ids of real players. Others only mean something on the server that made them. */
    private static final int RANDOM = 4;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /**
     * What a head wears, or null when it does not say.
     *
     * @param textures what its profile has under that name
     */
    public static @Nullable String skin(@Nullable String textures, @Nullable String name, @Nullable UUID id) {
        if (textures != null) {
            String skin = SkinAddress.inProfile(textures);
            return skin == null ? null : SKIN + skin;
        }
        if (id != null && id.version() == RANDOM) {
            return PLAYER + id;
        }
        return name == null || !NAME.matcher(name).matches() ? null : PLAYER + name;
    }
}
