package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Chooses the models that belong to a block with certain properties. */
final class BlockStates {

    private BlockStates() {
    }

    /** A resource pack may describe only some states of a block; the rest looks as in the pack below it. */
    static @Nullable JsonObject choose(@NotNull List<JsonObject> files, @NotNull Map<String, String> properties) {
        for (JsonObject file : files) {
            if (file.has("multipart") || file.has("variants") && file.getAsJsonObject("variants").keySet().stream()
                    .anyMatch(condition -> fits(condition, properties))) {
                return file;
            }
        }
        return files.isEmpty() ? null : files.getFirst();
    }

    static @NotNull List<JsonObject> variants(@NotNull JsonObject file, @NotNull Map<String, String> properties) {
        List<JsonObject> found = new ArrayList<>();
        if (file.has("variants")) {
            for (Map.Entry<String, JsonElement> variant : file.getAsJsonObject("variants").entrySet()) {
                if (fits(variant.getKey(), properties)) {
                    found.add(first(variant.getValue()));
                    break;
                }
            }
        }
        if (file.has("multipart")) {
            for (JsonElement part : file.getAsJsonArray("multipart")) {
                JsonObject rule = part.getAsJsonObject();
                if (!rule.has("when") || when(rule.getAsJsonObject("when"), properties)) {
                    found.add(first(rule.get("apply")));
                }
            }
        }
        return found;
    }

    /** The game picks one of several at random; the map always takes the first. */
    static @NotNull JsonObject first(@NotNull JsonElement variant) {
        return variant.isJsonArray() ? variant.getAsJsonArray().get(0).getAsJsonObject() : variant.getAsJsonObject();
    }

    private static boolean fits(@NotNull String condition, @NotNull Map<String, String> properties) {
        for (String pair : condition.split(",")) {
            int is = pair.indexOf('=');
            if (is > 0 && !matches(pair.substring(is + 1), properties.get(pair.substring(0, is)))) {
                return false;
            }
        }
        return true;
    }

    private static boolean when(@NotNull JsonObject rule, @NotNull Map<String, String> properties) {
        if (rule.has("OR")) {
            for (JsonElement option : rule.getAsJsonArray("OR")) {
                if (when(option.getAsJsonObject(), properties)) {
                    return true;
                }
            }
            return false;
        }
        if (rule.has("AND")) {
            for (JsonElement option : rule.getAsJsonArray("AND")) {
                if (!when(option.getAsJsonObject(), properties)) {
                    return false;
                }
            }
            return true;
        }
        return rule.entrySet().stream()
                .allMatch(entry -> matches(entry.getValue().getAsString(), properties.get(entry.getKey())));
    }

    private static boolean matches(@NotNull String options, @Nullable String value) {
        return List.of(options.split("\\|")).contains(String.valueOf(value));
    }
}
