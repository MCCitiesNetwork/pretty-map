package com.minecraftcitiesnetwork.prettymap.skin;

import java.net.URI;
import java.util.List;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Who is asked for the skins of heads. The owner of the server can choose others. Unless they want it, nobody asks Mojang.
 *
 * @param players says which skin a player has: an address with {@link #PLAYER} in it, or an empty text for nobody
 * @param skins   has the pictures of skins: an address with {@link #SKIN} in it, or an empty text for nobody
 */
public record SkinWebsites(@NotNull String players, @NotNull String skins) {

    /** Where the id or name of a player goes. */
    public static final String PLAYER = "{player}";
    /** Where the id of a skin goes. */
    public static final String SKIN = "{skin}";
    public static final SkinWebsites USUAL = new SkinWebsites("https://playerdb.co/api/player/minecraft/" + PLAYER,
            "https://crafthead.net/skin/" + SKIN);
    public static final SkinWebsites NONE = new SkinWebsites("", "");

    /**
     * What an owner wrote. The usual one takes the place of what is missing or makes no sense.
     *
     * @param problems hears of what makes no sense
     */
    public static @NotNull SkinWebsites of(@Nullable String players, @Nullable String skins, @NotNull Consumer<String> problems) {
        return new SkinWebsites(read("heads-from", players, PLAYER, USUAL.players, problems), read("skins-from", skins, SKIN, USUAL.skins, problems));
    }

    private static @NotNull String read(@NotNull String setting, @Nullable String written, @NotNull String place, @NotNull String usual,
                                        @NotNull Consumer<String> problems) {
        if (written == null) {
            return usual;
        }
        String address = written.strip();
        if (address.isEmpty() || address.equals("none")) {
            return "";
        }
        try {
            URI example = URI.create(address.replace(place, "Steve"));
            if (address.contains(place) && example.getHost() != null && example.getScheme() != null
                    && List.of("https", "http").contains(example.getScheme())) {
                return address;
            }
        } catch (IllegalArgumentException ex) {
            // Told below
        }
        problems.accept(setting + " has to be an address with " + place + " in it, or none");
        return usual;
    }

    /** Whether anybody can be asked for the skin of a head. @param isPlayer whether it only names a player */
    public boolean canTell(boolean isPlayer) {
        return !this.skins.isEmpty() && !(isPlayer && this.players.isEmpty());
    }
}
