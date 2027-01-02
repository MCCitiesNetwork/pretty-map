package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Models and textures out of resource packs. What comes first in the list wins, as it does in the game. Any thread may ask. */
public final class Assets implements AutoCloseable {

    private static final int MOST_STATES = 100;
    private static final List<String> ATLASES = List.of("blocks", "items");

    /** @param folder of the pack, with a folder for each namespace in it */
    private record Layer(@NotNull PackFiles pack, @NotNull String folder) {

        private @NotNull String name(@NotNull String file) {
            return this.folder + "/" + file;
        }
    }

    private final List<PackFiles> packs = new ArrayList<>();
    private final List<Layer> layers = new ArrayList<>();
    /** Those asked for last: a block has many states, and all of them are in the same file. */
    private final Map<String, List<JsonObject>> lastStates = new LinkedHashMap<>(16, .75f, true) {

        @Override
        protected boolean removeEldestEntry(@NotNull Map.Entry<String, List<JsonObject>> eldest) {
            return size() > MOST_STATES;
        }
    };
    private final Map<String, JsonObject> models = new HashMap<>();
    private final Map<String, Optional<Picture>> palettes = new HashMap<>();
    private final Logger logger;
    private @Nullable Sprites sprites;

    /** Each pack is a folder or a zip with a folder named {@code assets} in it. One of them is the game itself. They stay open until {@link #close}. */
    public Assets(@NotNull List<Path> packs, @NotNull Logger logger) throws IOException {
        this.logger = logger;
        try {
            for (Path pack : packs) {
                this.packs.add(PackFiles.open(pack));
            }
        } catch (IOException | RuntimeException ex) {
            close();
            throw ex;
        }
        JsonObject game = this.packs.stream().map(pack -> json(pack, "version.json")).filter(Objects::nonNull).findFirst().orElse(null);
        for (PackFiles pack : this.packs) {
            layers(pack, game).forEach(folder -> this.layers.add(new Layer(pack, folder)));
        }
    }

    /** Forgets what was read of the packs. Whoever asks next reads it again. */
    public synchronized void relax() {
        this.models.clear();
        this.lastStates.clear();
        this.palettes.clear();
        this.sprites = null;
    }

    private @NotNull List<String> layers(@NotNull PackFiles pack, @Nullable JsonObject game) {
        try {
            return PackLayers.of(json(pack, "pack.mcmeta"), game);
        } catch (RuntimeException ex) {
            this.logger.warning("Could not read the overlays of a resource pack, so they are left out: " + ex.getMessage());
            return List.of(PackLayers.ASSETS);
        }
    }

    /** All versions of a file, the winning one first. */
    synchronized @NotNull List<JsonObject> blockStates(@NotNull String block) {
        return this.lastStates.computeIfAbsent(block, this::readBlockStates);
    }

    private @NotNull List<JsonObject> readBlockStates(@NotNull String block) {
        List<JsonObject> found = new ArrayList<>();
        for (Layer layer : this.layers) {
            JsonObject json = json(layer, path("blockstates", block, ".json"));
            if (json != null) {
                found.add(json);
            }
        }
        return found;
    }

    synchronized @Nullable JsonObject model(@NotNull String id) {
        if (!this.models.containsKey(id)) {
            JsonObject found = null;
            for (int i = 0; i < this.layers.size() && found == null; i++) {
                found = json(this.layers.get(i), path("models", id, ".json"));
            }
            this.models.put(id, found);
        }
        return this.models.get(id);
    }

    /** How it is in a biome. Only the game's own are in here, as its file holds its data pack too. */
    synchronized @Nullable Climate climate(@NotNull String biome) {
        for (PackFiles pack : this.packs) {
            JsonObject found = json(pack, "data/" + path("worldgen/biome", biome, ".json"));
            if (found != null) {
                try {
                    return Climate.read(found);
                } catch (RuntimeException ex) {
                    this.logger.warning("Could not read the biome " + biome + ", so it looks like plains: " + ex.getMessage());
                }
            }
        }
        return null;
    }

    /** The description of an item. */
    synchronized @Nullable JsonObject item(@NotNull String id) {
        for (Layer layer : this.layers) {
            JsonObject found = json(layer, path("items", id, ".json"));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** All versions of a font, the winning one first. What the first one lacks comes from the others. */
    synchronized @NotNull List<JsonObject> fonts(@NotNull String id) {
        return this.layers.stream().map(layer -> json(layer, path("font", id, ".json"))).filter(Objects::nonNull).toList();
    }

    /** The PNG file of a texture as it is, or null when there is none. */
    synchronized byte @Nullable [] textureFile(@NotNull String id) throws IOException {
        for (Layer layer : this.layers) {
            byte[] file = layer.pack.read(layer.name(path("textures", id, ".png")));
            if (file != null) {
                return file;
            }
        }
        return null;
    }

    /** A texture in its own size. */
    synchronized @Nullable Picture picture(@NotNull String id) {
        Picture file = file("textures", id);
        if (file != null) {
            return file;
        }
        if (this.sprites == null) {
            this.sprites = readSprites();
        }
        for (Sprites.Source source : this.sprites.of(id)) {
            Picture made = make(id, source);
            if (made != null) {
                return made;
            }
        }
        return null;
    }

    private @Nullable Picture make(@NotNull String id, @NotNull Sprites.Source source) {
        Picture picture = file("textures", source.texture());
        if (picture == null || source.from() == null || source.to() == null) {
            return picture;
        }
        Picture from = palette(source.from());
        Picture to = palette(source.to());
        if (from == null || to == null) {
            return null;
        }
        try {
            return Sprites.recolour(picture, from, to);
        } catch (IllegalArgumentException ex) {
            this.logger.warning("Could not make the texture " + id + ", so it stays empty: " + ex.getMessage());
            return null;
        }
    }

    private @Nullable Picture palette(@NotNull String id) {
        return this.palettes.computeIfAbsent(id, name -> {
            Picture found = file("textures/palettes", name);
            // Where packs for older versions of the game have them
            return Optional.ofNullable(found == null ? file("textures", name) : found);
        }).orElse(null);
    }

    private @NotNull Sprites readSprites() {
        List<JsonObject> atlases = new ArrayList<>();
        for (Layer layer : this.layers.reversed()) {
            for (String name : ATLASES) {
                JsonObject atlas = json(layer, "minecraft/atlases/" + name + ".json");
                if (atlas != null) {
                    atlases.add(atlas);
                }
            }
        }
        try {
            return new Sprites(atlases);
        } catch (RuntimeException ex) {
            this.logger.warning("Could not read a list of textures (atlas), so its textures are left out: " + ex.getMessage());
            return new Sprites(List.of());
        }
    }

    private @Nullable Picture file(@NotNull String kind, @NotNull String id) {
        for (Layer layer : this.layers) {
            byte[] file = read(layer.pack, layer.name(path(kind, id, ".png")));
            if (file == null) {
                continue;
            }
            boolean moves = layer.pack.has(layer.name(path(kind, id, ".png.mcmeta")));
            try {
                return Texture.picture(file, moves);
            } catch (IOException | RuntimeException ex) {
                this.logger.warning("Could not read the texture " + id + ", so it stays empty: " + ex.getMessage());
            }
        }
        return null;
    }

    private static @NotNull String path(@NotNull String kind, @NotNull String id, @NotNull String ending) {
        int colon = id.indexOf(':');
        return (colon < 0 ? "minecraft" : id.substring(0, colon)) + "/" + kind + "/" + id.substring(colon + 1) + ending;
    }

    /** Null when there is no such file, or it cannot be read. After {@link #close} zips throw, as nobody may take that for a file that is not there. */
    private byte @Nullable [] read(@NotNull PackFiles pack, @NotNull String name) {
        try {
            return pack.read(name);
        } catch (IOException ex) {
            this.logger.warning("Could not read " + name + " in a resource pack, so it is left out: " + ex.getMessage());
            return null;
        }
    }

    private @Nullable JsonObject json(@NotNull Layer layer, @NotNull String file) {
        return json(layer.pack, layer.name(file));
    }

    private @Nullable JsonObject json(@NotNull PackFiles pack, @NotNull String name) {
        byte[] file = read(pack, name);
        if (file == null) {
            return null;
        }
        try {
            return JsonParser.parseString(new String(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException ex) {
            this.logger.warning("Could not read " + name + " in a resource pack, so it is left out: " + ex.getMessage());
            return null;
        }
    }

    @Override
    public synchronized void close() throws IOException {
        for (PackFiles pack : this.packs) {
            pack.close();
        }
    }
}
