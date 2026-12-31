package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.SavedEntity;
import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * What can be seen of entities that stand still. Those in files and those in memory have to give the same to the letter, or the map draws
 * a place again each time it hears of it from the other side: so both end in the same methods, such as those of {@link HangingLooks}.
 */
public final class EntityLooks {

    /** Furniture of this plugin, which the module for it shows. */
    public static final String FURNITURE = "nexo:furniture";
    private static final String HEAD = "minecraft:player_head";

    private EntityLooks() {
    }

    /** What the file of a world says of one entity. Empty for one that the map does not show. */
    static @NotNull List<BlockDetail> of(@NotNull SavedEntity entity, @NotNull Set<BlockDetail.Kind> sought, @NotNull Map<String, String> paintings) {
        double[] place = entity.numbers("Pos");
        String id = String.valueOf(entity.facts().get("id")).replace("minecraft:", "");
        BlockDetail.Kind kind = switch (id) {
            case "painting" -> BlockDetail.Kind.PAINTING;
            case "item_frame", "glow_item_frame" -> BlockDetail.Kind.FRAME;
            case "item_display", "block_display" -> BlockDetail.Kind.DISPLAY;
            case "text_display" -> BlockDetail.Kind.TEXT;
            default -> null;
        };
        if (kind == null || !sought.contains(kind) || place.length != 3 || new String(entity.values(), StandardCharsets.UTF_8).contains(FURNITURE)
                || isForSome(entity)) {
            return List.of();
        }
        Vector3d at = new Vector3d(place);
        double[] turned = entity.numbers("Rotation");
        float yaw = turned.length > 0 ? (float) turned[0] : 0;
        if (kind == BlockDetail.Kind.DISPLAY || kind == BlockDetail.Kind.TEXT) {
            return DisplayLooks.of(entity, at, yaw, turned.length > 1 ? (float) turned[1] : 0, item(entity.facts().get("item"), DisplayLooks.placeOf(entity)), paintings);
        }
        return kind == BlockDetail.Kind.PAINTING ? HangingLooks.painting(at, yaw, paintings.get(named(String.valueOf(entity.facts().get("variant")))))
                : HangingLooks.frame(at, entity.number("Invisible") != 0 ? null : "minecraft:" + id, (int) entity.number("Facing"), (int) entity.number("ItemRotation"),
                        item(entity.facts().get("Item"), HangingLooks.HELD),
                        sought.contains(BlockDetail.Kind.MAP) && !isForSome(entity) ? map(entity.facts().get("Item"), id.startsWith("glow")) : null);
    }

    /** Whether a plugin shows it only to some players. What it says is not for everybody then. */
    private static boolean isForSome(@NotNull SavedEntity entity) {
        return entity.facts().containsKey("Bukkit.visibleByDefault") && entity.number("Bukkit.visibleByDefault") == 0;
    }

    /** Null for an item that is no map. Chunks from before Minecraft 1.20.5 have its number elsewhere. */
    private static @Nullable String map(@Nullable Object saved, boolean glows) {
        Object number = !(saved instanceof Map<?, ?> item) ? null : item.get("components") instanceof Map<?, ?> parts ? parts.get("minecraft:map_id")
                : item.get("tag") instanceof Map<?, ?> tag ? tag.get("map") : null;
        return number instanceof Number map ? HangingLooks.map(map.intValue(), glows) : null;
    }

    /** Whether a plugin shows it only to some players, so it is not for everybody who opens the map. */
    private static boolean isForSome(@NotNull SavedEntity entity) {
        return entity.facts().containsKey("Bukkit.visibleByDefault") && entity.number("Bukkit.visibleByDefault") == 0;
    }

    private static @NotNull String named(@NotNull String name) {
        return name.contains(":") ? name : "minecraft:" + name;
    }

    /** Null for none, and for one that would look like something else, such as the head of a player whose skin is not known here. */
    private static @Nullable ItemLook item(@Nullable Object saved, @NotNull String place) {
        if (!(saved instanceof Map<?, ?> item) || !(item.get("id") instanceof String id)) {
            return null;
        }
        Map<?, ?> parts = item.get("components") instanceof Map<?, ?> all ? all : Map.of();
        Object numbers = parts.get("minecraft:custom_model_data");
        List<?> floats = numbers instanceof Map<?, ?> lists && lists.get("floats") instanceof List<?> list ? list
                : numbers instanceof Number one ? List.of(one) : List.of();
        Object dye = parts.get("minecraft:dyed_color") instanceof Map<?, ?> old ? old.get("rgb") : parts.get("minecraft:dyed_color");
        return item(named(id), parts.get("minecraft:item_model") instanceof String model ? named(model) : null, parts.containsKey("minecraft:profile"), place,
                floats.isEmpty() || !(floats.getFirst() instanceof Number number) ? 0 : number.floatValue(), dye instanceof Number colour ? colour.intValue() & 0xffffff : -1);
    }

    /**
     * The same for an item in memory.
     *
     * @param model  what it says that it looks like, or null when it does not
     * @param number its custom model data, or 0
     * @param dye    its colour, or -1
     */
    public static @Nullable ItemLook item(@NotNull String item, @Nullable String model, boolean hasProfile, @NotNull String place, float number, int dye) {
        String look = model == null ? item : model;
        return item.equals("minecraft:air") || hasProfile && look.equals(HEAD) ? null : new ItemLook(look, place, number, dye);
    }

    /** A block in memory, with its properties in the order that files have them in. @param block as the server writes it */
    public static @NotNull String state(@NotNull String block) {
        int from = block.indexOf('[');
        if (from < 0) {
            return block;
        }
        List<String> properties = new ArrayList<>(List.of(block.substring(from + 1, block.length() - 1).split(",")));
        properties.sort(null);
        return block.substring(0, from) + "[" + String.join(",", properties) + "]";
    }
}
