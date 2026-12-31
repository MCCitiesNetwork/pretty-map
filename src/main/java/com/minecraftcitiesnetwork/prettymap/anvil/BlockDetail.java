package com.minecraftcitiesnetwork.prettymap.anvil;

import com.minecraftcitiesnetwork.prettymap.skin.SkinAddress;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a world knows of a block besides its kind, as far as it can be seen: what the head of a player wears, the patterns of a banner, or
 * what stands on a sign. Also what hangs or stands in that place without being a block, such as a painting.
 *
 * @param x    where the block is, as the next two
 * @param look begins with {@link #SKIN}, {@link #PLAYER}, {@link #BANNER}, {@link #SIGN}, {@link #PAINTING}, {@link #FRAME}, {@link #DISPLAY},
 *             {@link #TEXT} or {@link #MAP}, and what comes then depends on that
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
    /** Then its model and how that stands, as {@link Standing} writes both. So do the next three. */
    public static final String PAINTING = "painting:";
    /** An item frame, or the item in it. */
    public static final String FRAME = "frame:";
    /** An item or a block that a command or a plugin has put there. */
    public static final String DISPLAY = "display:";
    /** Text that a command or a plugin has put there, as {@link DisplayText} writes it. */
    public static final String TEXT = "text:";
    /** What the map in an item frame shows: the number of that map, then maybe {@link #GLOWS}, as {@link Standing} writes a model. */
    public static final String MAP = "map:";
    /** Behind the number of a map in a frame that glows. */
    public static final String GLOWS = " glow";
    /** Ids of real players. Others only mean something on the server that made them. */
    private static final int RANDOM = 4;
    private static final Kind[] KINDS = Kind.values();
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    /** What it belongs to. Notes on disk go by the order of these. */
    public enum Kind {
        HEAD(SKIN), BANNER(BlockDetail.BANNER), SIGN(BlockDetail.SIGN), PAINTING(BlockDetail.PAINTING), FRAME(BlockDetail.FRAME), DISPLAY(BlockDetail.DISPLAY), TEXT(BlockDetail.TEXT), MAP(BlockDetail.MAP);

        private final String start;

        Kind(@NotNull String start) {
            this.start = start;
        }

        /** Whether it is something that plugins like to have moving about. */
        public boolean mayMove() {
            return this == DISPLAY || this == TEXT;
        }

        /** Whether it is no block, so that the world keeps it in other files. */
        public boolean isEntity() {
            return compareTo(PAINTING) >= 0;
        }
    }

    public @NotNull Kind kind() {
        for (Kind kind : KINDS) {
            if (this.look.startsWith(kind.start)) {
                return kind;
            }
        }
        return Kind.HEAD;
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
