package com.minecraftcitiesnetwork.prettymap.settings;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/**
 * What the owner wants of a layer, whoever it comes from. Whatever is null stays as that one made it.
 *
 * @param show at-first, on-click or never
 */
@ConfigSerializable
public record LayerSettings(
        @Setting("name") @Nullable String name,
        @Setting("order") @Nullable Integer order,
        @Setting("show") @Nullable String show
) {

    private static final String AT_FIRST = "at-first";
    private static final String ON_CLICK = "on-click";
    private static final String NEVER = "never";
    /** For layers of which the settings say nothing. */
    public static final LayerSettings NONE = new LayerSettings(null, null, null);

    public LayerSettings {
        name = name == null || name.isBlank() ? null : name.strip();
        show = switch (Written.word(show)) {
            case AT_FIRST -> AT_FIRST;
            case ON_CLICK -> ON_CLICK;
            case NEVER -> NEVER;
            default -> null;
        };
    }

    /** Whether nobody may see it. */
    public boolean isNever() {
        return NEVER.equals(this.show);
    }

    /** @param usual what counts when the owner has not said it */
    public boolean isShownAtFirst(boolean usual) {
        return this.show == null ? usual : this.show.equals(AT_FIRST);
    }

    /** @param usual what counts when the owner has not said it */
    public @NotNull String nameOr(@NotNull String usual) {
        return this.name == null ? usual : this.name;
    }

    /** @param usual what counts when the owner has not said it */
    public int orderOr(int usual) {
        return this.order == null ? usual : this.order;
    }
}
