package com.minecraftcitiesnetwork.prettymap.anvil;

import com.minecraftcitiesnetwork.prettymap.skin.SkinAddress;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a world knows of a block besides its kind, as far as it can be seen: what the head of a player wears, the patterns of a banner, or
 * what stands on a sign.
 *
 * @param x    where the block is, as the next two
 * @param look begins with {@link #SKIN}, {@link #PLAYER}, {@link #BANNER} or {@link #SIGN}, and what comes then depends on that
 */
public record BlockDetail(int x, int y, int z, @NotNull String look) {

    /** Then the id of the skin that a head wears. */
    public static final String SKIN = "skin:";
    /** Then the name or id of the player whose head it is. */
    public static final String PLAYER = "player:";
    /** Then the patterns, as {@link BannerPattern} writes them. */
    public static final String BANNER = "banner:";
    /** Then what stands on it, as {@link SignText} writes it. */
    public static final String SIGN = "sign:";
    /** Ids of real players. Others only mean something on the server that made them. */
    private static final int RANDOM = 4;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /** What kind of block it belongs to. */
    public enum Kind {
        HEAD, BANNER, SIGN
    }

    public @NotNull Kind kind() {
        return this.look.startsWith(BANNER) ? Kind.BANNER : this.look.startsWith(SIGN) ? Kind.SIGN : Kind.HEAD;
    }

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
