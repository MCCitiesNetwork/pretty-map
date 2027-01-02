package com.minecraftcitiesnetwork.prettymap.griefprevention;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Who may do something in a claim. Each is the UUID of a player, "public" for everybody, or a permission in brackets.
 */
record Trust(@NotNull List<String> managers, @NotNull List<String> builders, @NotNull List<String> containers,
             @NotNull List<String> accessors) {

    static final Trust NOBODY = new Trust(List.of(), List.of(), List.of(), List.of());

    boolean isEmpty() {
        return equals(NOBODY);
    }
}
