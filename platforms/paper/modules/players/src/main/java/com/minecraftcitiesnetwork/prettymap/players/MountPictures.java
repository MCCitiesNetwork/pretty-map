package com.minecraftcitiesnetwork.prettymap.players;

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The names under which pages ask for the pictures of mounts. The first word also says which boxes wear it, see mount-models.js.
 * Nothing else of the game can be had this way.
 */
final class MountPictures {

    private static final String WORN = "equipment/";
    private static final String SADDLE = "_saddle/saddle";
    /** With a star where the rest of the name goes. */
    private static final Map<String, String> TEXTURES = Map.ofEntries(Map.entry("ghast", "ghast/happy_ghast"),
            Map.entry("harness", WORN + "happy_ghast_body/*_harness"), Map.entry("boat", "boat/*"), Map.entry("raft", "boat/*"),
            Map.entry("chestboat", "chest_boat/*"), Map.entry("chestraft", "chest_boat/*"), Map.entry("cushion", "cushion/*_cushion"),
            Map.entry("minecart", "minecart/minecart"), Map.entry("pig", "pig/pig_*"), Map.entry("strider", "strider/*"),
            Map.entry("llama", "llama/llama_*"), Map.entry("llamachests", "llama/llama_*"), Map.entry("carpet", WORN + "llama_body/*"),
            Map.entry("horse", "horse/horse_*"), Map.entry("marks", "horse/horse_markings_*"), Map.entry("armor", WORN + "horse_body/*"),
            Map.entry("donkey", "horse/*"), Map.entry("chests", "horse/*"), Map.entry("camel", "camel/*"),
            Map.entry("horsesaddle", WORN + "*" + SADDLE), Map.entry("pigsaddle", WORN + "pig" + SADDLE),
            Map.entry("stridersaddle", WORN + "strider" + SADDLE), Map.entry("camelsaddle", WORN + "*" + SADDLE));

    private MountPictures() {
    }

    /** The texture of the game behind such a name, such as {@code harness-light-blue}. Null when there is none. */
    static @Nullable String texture(@NotNull String name) {
        int end = name.indexOf('-');
        String texture = TEXTURES.get(end < 0 ? name : name.substring(0, end));
        if (texture == null || texture.contains("*") == end < 0) {
            return null;
        }
        return "entity/" + (end < 0 ? texture : texture.replace("*", name.substring(end + 1).replace('-', '_')));
    }
}
