package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import org.jetbrains.annotations.NotNull;

/**
 * An item that becomes an icon. {@code marker.bukkit.ItemReader} makes these.
 *
 * @param head whose head it is: {@link #TEXTURES} and what the item says of its skin, or {@link #PLAYER} and the id or name of a
 *             player. Empty for all other items
 */
public record ItemIcon(@NotNull ItemLook look, @NotNull String head) {

    public static final String TEXTURES = "textures:";
    public static final String PLAYER = "player:";
}
