package com.minecraftcitiesnetwork.prettymap.marker.bukkit;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.minecraftcitiesnetwork.prettymap.marker.ItemIcon;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import io.papermc.paper.datacomponent.item.PotionContents;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.UUID;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out how an item looks. For modules. Main thread only. */
public final class ItemReader {

    /** Ids of real players. Others only mean something on the server that made them. */
    private static final int RANDOM = 4;

    private ItemReader() {
    }

    /**
     * Null for no item at all.
     *
     * @param hidden somebody whose head must not show, or null
     */
    public static @Nullable ItemIcon icon(@Nullable ItemStack item, @Nullable UUID hidden) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        ResolvableProfile profile = item.getData(DataComponentTypes.PROFILE);
        if (hidden != null && profile != null && mayBe(hidden, profile.uuid(), profile.name())) {
            return null;
        }
        Key own = item.getData(DataComponentTypes.ITEM_MODEL);
        CustomModelData numbers = item.getData(DataComponentTypes.CUSTOM_MODEL_DATA);
        String model = (own == null ? item.getType().getKey() : own).asString();
        return new ItemIcon(new ItemLook(model, ItemPictures.PLACE, numbers == null || numbers.floats().isEmpty() ? 0 : numbers.floats().getFirst(),
                colour(item)),
                model.equals(ItemPictures.PLAYER_HEAD) ? head(profile) : "");
    }

    private static int colour(@NotNull ItemStack item) {
        DyedItemColor dyed = item.getData(DataComponentTypes.DYED_COLOR);
        PotionContents liquid = item.getData(DataComponentTypes.POTION_CONTENTS);
        Color colour = dyed != null ? dyed.color() : liquid != null ? liquid.computeEffectiveColor() : null;
        return colour == null ? -1 : colour.asRGB() & 0xffffff;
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
                return ItemIcon.TEXTURES + property.getValue();
            }
        }
        UUID id = profile.uuid();
        if (id != null && id.version() == RANDOM) {
            return ItemIcon.PLAYER + id;
        }
        return profile.name() == null ? "" : ItemIcon.PLAYER + profile.name();
    }
}
