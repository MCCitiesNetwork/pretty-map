package com.minecraftcitiesnetwork.prettymap.lands;

import com.minecraftcitiesnetwork.prettymap.settings.PlainText;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.regex.Pattern;
import me.angeschossen.lands.api.flags.type.Flags;
import me.angeschossen.lands.api.flags.type.NaturalFlag;
import me.angeschossen.lands.api.land.Land;
import me.angeschossen.lands.api.memberholder.MemberHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What only some versions of Lands have, or have in another form. It is looked up by its name, so that the module runs with all of
 * them. What nobody can tell counts as hidden.
 */
final class NewerLands {

    private static final Pattern ID = Pattern.compile("[0-9A-Z]{26}");
    private static final String PUBLIC_SPAWN = "public_spawn";

    private final @Nullable Method id;
    private final @Nullable Method hasUnlock;
    private final @Nullable Method icon;
    private final @Nullable NaturalFlag listed;

    private NewerLands(@Nullable Method id, @Nullable Method hasUnlock, @Nullable Method icon, @Nullable NaturalFlag listed) {
        this.id = id;
        this.hasUnlock = hasUnlock;
        this.icon = icon;
        this.listed = listed;
    }

    static @NotNull NewerLands find() {
        return find(Flags.get("listed") instanceof NaturalFlag flag ? flag : null);
    }

    /** @param listed the flag of admin lands that players find in the list of lands */
    static @NotNull NewerLands find(@Nullable NaturalFlag listed) {
        return new NewerLands(method("getULID"), method("hasUnlock", String.class), method("getIcon"), listed);
    }

    private static @Nullable Method method(@NotNull String name, @NotNull Class<?>... of) {
        try {
            return MemberHolder.class.getMethod(name, of);
        } catch (NoSuchMethodException | LinkageError ex) {
            return null;
        }
    }

    /** The class of ids moved with a new version, so its text has to do. Without one the name counts, as no two have the same. */
    @NotNull String id(@NotNull MemberHolder of) {
        String id = String.valueOf(ask(this.id, of));
        return ID.matcher(id).matches() ? id : PlainText.of(of.getName()).toLowerCase(Locale.ROOT);
    }

    /** Whether the level of a land is high enough for visitors. */
    boolean hasPublicSpawn(@NotNull Land land) {
        return Boolean.TRUE.equals(ask(this.hasUnlock, land, PUBLIC_SPAWN));
    }

    /** The item that a land has as its icon, or null. */
    @Nullable ItemStack icon(@NotNull MemberHolder of) {
        return ask(this.icon, of) instanceof ItemStack item ? item : null;
    }

    /** Whether players find this admin land in the list of lands. */
    boolean isListed(@NotNull Land land) {
        return this.listed != null && land.getDefaultArea().hasNaturalFlag(this.listed);
    }

    private static @Nullable Object ask(@Nullable Method method, @NotNull Object of, @NotNull Object... with) {
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(of, with);
        } catch (IllegalAccessException | InvocationTargetException ex) {
            throw new IllegalStateException("Lands did not answer " + method.getName(), ex);
        }
    }
}
