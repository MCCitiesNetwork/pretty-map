package com.minecraftcitiesnetwork.prettymap.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Finds out which skin somebody wears, in what an item, a block or a website says of them. */
public final class SkinAddress {

    /** Whatever else somebody writes there is never asked. */
    private static final Pattern SKIN = Pattern.compile("https?://textures\\.minecraft\\.net/texture/([0-9a-f]{1,64})");

    private SkinAddress() {
    }

    /** The id of the skin, or null. @param textures what a profile has under that name */
    public static @Nullable String inProfile(@NotNull String textures) {
        try {
            JsonElement all = JsonParser.parseString(new String(Base64.getDecoder().decode(textures), StandardCharsets.UTF_8));
            return find(all.getAsJsonObject().getAsJsonObject("textures").getAsJsonObject("SKIN").get("url"));
        } catch (IllegalArgumentException | IllegalStateException | NullPointerException | ClassCastException | JsonParseException ex) {
            return null;
        }
    }

    /**
     * The same in what a website answers: PlayerDB, Mojang itself, and others that give the address of a skin under a name with
     * "skin" in it. Capes come from the same place, so not any address will do.
     */
    public static @Nullable String inAnswer(@NotNull String answer) {
        try {
            return search(JsonParser.parseString(answer), false);
        } catch (JsonParseException | StackOverflowError ex) {
            return null;
        }
    }

    private static @Nullable String search(@NotNull JsonElement at, boolean isSkin) {
        if (at.isJsonPrimitive()) {
            return isSkin ? find(at) : null;
        }
        if (at.isJsonArray()) {
            for (JsonElement one : at.getAsJsonArray()) {
                String found = search(one, isSkin);
                if (found != null) {
                    return found;
                }
            }
        }
        return at.isJsonObject() ? search(at.getAsJsonObject(), isSkin) : null;
    }

    private static @Nullable String search(@NotNull JsonObject at, boolean isSkin) {
        if (at.has("name") && at.has("value") && at.get("name").isJsonPrimitive() && at.get("value").isJsonPrimitive()
                && at.get("name").getAsString().equals("textures")) {
            return inProfile(at.get("value").getAsString());
        }
        for (Map.Entry<String, JsonElement> entry : at.entrySet()) {
            String found = search(entry.getValue(), isSkin || entry.getKey().toLowerCase(Locale.ROOT).contains("skin"));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static @Nullable String find(@Nullable JsonElement address) {
        if (address == null || !address.isJsonPrimitive()) {
            return null;
        }
        Matcher skin = SKIN.matcher(address.getAsString());
        return skin.matches() ? skin.group(1) : null;
    }
}
