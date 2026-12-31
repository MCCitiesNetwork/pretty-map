package com.minecraftcitiesnetwork.prettymap.anvil;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * An entity as it was saved.
 *
 * @param facts  its {@link #FACTS}, those that it has: numbers, texts, lists and maps by their names
 * @param values what plugins have noted on it, as Bukkit's containers for such data read it. Empty for nothing
 */
public record SavedEntity(@NotNull Map<String, Object> facts, byte @NotNull [] values) {

    static final Set<String> FACTS = Set.of("id", "UUID", "Pos", "Rotation", "transformation", "view_range", "variant", "Facing", "Invisible", "Item", "ItemRotation",
            "item", "item_display", "block_state", "Bukkit.visibleByDefault");

    /** The name of a block with its properties, as chunks have it: {@code name[a=1,b=2]}. */
    public @NotNull String state(@NotNull String fact) {
        return ChunkNbt.stateName(this.facts.get(fact));
    }

    /** A number, or 0. */
    public double number(@NotNull String fact) {
        return this.facts.get(fact) instanceof Number number ? number.doubleValue() : 0;
    }

    /** The numbers of a list, or none. */
    public double @NotNull [] numbers(@NotNull String fact) {
        return this.facts.get(fact) instanceof int[] whole ? Arrays.stream(whole).asDoubleStream().toArray() : this.facts.get(fact) instanceof List<?> list
                ? list.stream().mapToDouble(number -> ((Number) number).doubleValue()).toArray() : new double[0];
    }
}
