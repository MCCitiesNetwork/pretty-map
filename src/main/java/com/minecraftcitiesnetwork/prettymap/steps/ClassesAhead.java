package com.minecraftcitiesnetwork.prettymap.steps;

import org.jetbrains.annotations.NotNull;

/**
 * Has Java load classes before the main thread needs them. Each takes up to a millisecond the first time, as it comes out of a jar,
 * and what somebody does for the first time often needs ten.
 */
public final class ClassesAhead {

    private ClassesAhead() {
    }

    /** @param types they and all that is declared inside them. None may ask the server for something when it loads */
    public static void load(@NotNull Class<?> @NotNull ... types) {
        for (Class<?> type : types) {
            try {
                Class.forName(type.getName(), true, type.getClassLoader());
                load(type.getDeclaredClasses());
            } catch (ClassNotFoundException | LinkageError ex) {
                // Whoever needs it hears of it then. Nothing here is worth more than a little time
            }
        }
    }
}
