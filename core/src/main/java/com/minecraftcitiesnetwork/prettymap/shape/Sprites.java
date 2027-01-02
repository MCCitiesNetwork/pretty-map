package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Pictures without a file of their own: those with another name, and those made by giving a picture other colours. */
final class Sprites {

    /**
     * How to make a picture.
     *
     * @param texture its file
     * @param from    the palette with the colours to replace, or null to leave them
     * @param to      the palette with the colours to use, in the same order
     */
    record Source(@NotNull String texture, @Nullable String from, @Nullable String to) {
    }

    private record Folder(@NotNull String prefix, @NotNull String folder) {
    }

    private final Map<String, Source> byName = new HashMap<>();
    private final List<Folder> folders = new ArrayList<>();

    /** @param atlases the lists of the pictures of blocks and items, the winning one last */
    Sprites(@NotNull List<JsonObject> atlases) {
        for (JsonObject atlas : atlases) {
            for (JsonElement each : atlas.getAsJsonArray("sources")) {
                add(each.getAsJsonObject());
            }
        }
    }

    private void add(@NotNull JsonObject source) {
        switch (full(source.get("type").getAsString())) {
            case "minecraft:single" -> {
                if (source.has("sprite")) {
                    this.byName.put(full(source.get("sprite").getAsString()),
                            new Source(source.get("resource").getAsString(), null, null));
                }
            }
            case "minecraft:directory" -> {
                Folder folder = new Folder(source.get("prefix").getAsString(), source.get("source").getAsString() + "/");
                if (!folder.prefix().equals(folder.folder())) {
                    this.folders.add(folder);
                }
            }
            case "minecraft:paletted_permutations" -> {
                String separator = source.has("separator") ? source.get("separator").getAsString() : "_";
                String from = source.get("palette_key").getAsString();
                for (JsonElement texture : source.getAsJsonArray("textures")) {
                    source.getAsJsonObject("permutations").asMap().forEach((name, to) -> this.byName.put(
                            full(texture.getAsString()) + separator + name, new Source(texture.getAsString(), from, to.getAsString())));
                }
            }
            default -> {
                // Pictures cut out of others are not used on models of blocks
            }
        }
    }

    /** Where a picture without a file of its own comes from. */
    @NotNull List<Source> of(@NotNull String id) {
        String name = full(id);
        Source known = this.byName.get(name);
        if (known != null) {
            return List.of(known);
        }
        int colon = name.indexOf(':') + 1;
        return this.folders.stream().filter(folder -> name.startsWith(folder.prefix(), colon))
                .map(folder -> new Source(name.substring(0, colon) + folder.folder()
                        + name.substring(colon + folder.prefix().length()), null, null))
                .toList();
    }

    /** Dots with a colour of one palette get the colour at the same place of the other. */
    static @NotNull Picture recolour(@NotNull Picture picture, @NotNull Picture from, @NotNull Picture to) {
        int size = from.wide() * from.high();
        if (size != to.wide() * to.high()) {
            throw new IllegalArgumentException("its palettes have " + size + " and " + to.wide() * to.high() + " colours");
        }
        Map<Integer, Integer> places = new HashMap<>();
        for (int i = 0; i < size; i++) {
            if (from.dots()[3][i] > 0) {
                places.put(colour(from, i), i);
            }
        }
        int count = picture.wide() * picture.high();
        float[][] dots = new float[4][];
        for (int c = 0; c < 4; c++) {
            dots[c] = picture.dots()[c].clone();
        }
        for (int i = 0; i < count; i++) {
            Integer place = dots[3][i] > 0 ? places.get(colour(picture, i)) : null;
            if (place != null) {
                for (int c = 0; c < 3; c++) {
                    dots[c][i] = to.dots()[c][place];
                }
                dots[3][i] *= to.dots()[3][place] / 255;
            }
        }
        return new Picture(picture.wide(), picture.high(), dots);
    }

    private static int colour(@NotNull Picture picture, int dot) {
        float[][] dots = picture.dots();
        return Math.round(dots[0][dot]) << 16 | Math.round(dots[1][dot]) << 8 | Math.round(dots[2][dot]);
    }

    private static @NotNull String full(@NotNull String id) {
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }
}
