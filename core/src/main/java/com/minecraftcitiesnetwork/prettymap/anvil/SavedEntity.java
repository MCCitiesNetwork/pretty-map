package com.minecraftcitiesnetwork.prettymap.anvil;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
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
            "item", "item_display", "block_state", "Passengers", "Bukkit.visibleByDefault", "Spigot.ticksLived",
            "text", "line_width", "background", "default_background", "text_opacity", "shadow", "alignment", "billboard");

    /** One that sat on another. Its facts lie in those of that one, and what plugins have noted is among them. @param facts all that was saved of it */
    public static @NotNull SavedEntity riding(@NotNull Map<?, ?> facts) {
        Map<String, Object> own = new HashMap<>();
        facts.forEach((name, fact) -> own.put(String.valueOf(name), fact));
        // Only the names of its notes are of use here
        String notes = facts.get("BukkitValues") instanceof Map<?, ?> values ? String.join(" ", values.keySet().stream().map(String::valueOf).toList()) : "";
        return new SavedEntity(own, notes.getBytes(StandardCharsets.UTF_8));
    }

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
