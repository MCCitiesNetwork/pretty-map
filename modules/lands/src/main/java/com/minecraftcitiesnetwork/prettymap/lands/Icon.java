package com.minecraftcitiesnetwork.prettymap.lands;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The item that a land has as its icon.
 *
 * @param head whose head it is: {@link #TEXTURES} and what the item says of its skin, or {@link #PLAYER} and the id or name of a
 *             player. Empty for all other items
 */
record Icon(@NotNull ItemLook look, @NotNull String head) {

    static final String TEXTURES = "textures:";
    static final String PLAYER = "player:";
    /** Ids of real players. Others only mean something on the server that made them. */
    private static final int RANDOM = 4;

    /**
     * Main thread only. Null for no item at all.
     *
     * @param hidden the owner of the land when nobody is to know them, or null
     */
    static @Nullable Icon of(@Nullable ItemStack item, @Nullable UUID hidden) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        ResolvableProfile profile = item.getData(DataComponentTypes.PROFILE);
        if (hidden != null && profile != null && mayBe(hidden, profile.uuid(), profile.name())) {
            return null;
        }
        Key own = item.getData(DataComponentTypes.ITEM_MODEL);
        CustomModelData numbers = item.getData(DataComponentTypes.CUSTOM_MODEL_DATA);
        DyedItemColor dyed = item.getData(DataComponentTypes.DYED_COLOR);
        String model = (own == null ? item.getType().getKey() : own).asString();
        return new Icon(new ItemLook(model, ItemPictures.PLACE, numbers == null || numbers.floats().isEmpty() ? 0 : numbers.floats().getFirst(),
                dyed == null ? -1 : dyed.color().asRGB() & 0xffffff),
                model.equals(ItemPictures.PLAYER_HEAD) ? head(profile) : "");
    }

    /** Whether a head may be that of somebody. A name alone does not say whose it is. */
    static boolean mayBe(@NotNull UUID somebody, @Nullable UUID id, @Nullable String name) {
        return id == null ? name != null : id.equals(somebody);
    }

    private static @NotNull String head(@Nullable ResolvableProfile profile) {
        if (profile == null) {
            return "";
        }
        for (ProfileProperty property : profile.properties()) {
            if (property.getName().equals("textures")) {
                return TEXTURES + property.getValue();
            }
        }
        UUID id = profile.uuid();
        if (id != null && id.version() == RANDOM) {
            return PLAYER + id;
        }
        return profile.name() == null ? "" : PLAYER + profile.name();
    }
}
