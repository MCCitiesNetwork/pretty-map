package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.ClosedFileSystemException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Models and textures out of resource packs. What comes first in the list wins, as it does in the game. Any thread may ask. */
public final class Assets implements AutoCloseable {

    private static final int MOST_STATES = 100;
    private static final List<String> ATLASES = List.of("blocks", "items");

    /** Nobody asks for anything more for a while after so long. Most servers know all their blocks soon after the start. */
    private static final long KEEP = TimeUnit.SECONDS.toNanos(30);

    /** @param packs the packs themselves. @param roots their layers with what is in them */
    private record Opened(@NotNull List<Path> packs, @NotNull List<Path> roots, @NotNull List<FileSystem> zips) {
    }

    private final List<Path> files;
    /** The lists of what is in the zips take much memory, so they are open only while somebody asks. */
    private @Nullable Opened opened;
    private boolean isClosed;
    private long lastAsked;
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

    /** Each pack is a folder or a zip with a folder named {@code assets} in it. One of them is the game itself. */
    public Assets(@NotNull List<Path> packs, @NotNull Logger logger) throws IOException {
        this.logger = logger;
        this.files = List.copyOf(packs);
        this.opened = open();
    }

    private @NotNull Opened open() throws IOException {
        List<Path> folders = new ArrayList<>();
        List<FileSystem> zips = new ArrayList<>();
        try {
            for (Path pack : this.files) {
                if (Files.isDirectory(pack)) {
                    folders.add(pack);
                } else {
                    FileSystem zip = FileSystems.newFileSystem(pack);
                    zips.add(zip);
                    folders.add(zip.getPath(""));
                }
            }
        } catch (IOException | RuntimeException ex) {
            closeAll(zips);
            throw ex;
        }
        JsonObject game = folders.stream().map(folder -> json(folder.resolve("version.json"))).filter(Objects::nonNull)
                .findFirst().orElse(null);
        List<Path> roots = new ArrayList<>();
        for (Path folder : folders) {
            roots.addAll(layers(folder, game));
        }
        return new Opened(folders, roots, zips);
    }

    private @NotNull Opened opened() {
        this.lastAsked = System.nanoTime();
        if (this.opened == null) {
            if (this.isClosed) {
                // Nobody would close them again
                throw new ClosedFileSystemException();
            }
            try {
                this.opened = open();
            } catch (IOException ex) {
                throw new UncheckedIOException("Could not open the resource packs again", ex);
            }
        }
        return this.opened;
    }

    /** Lets go of the packs and of what was read of them, unless somebody has just asked for it. Whoever asks next brings them again. */
    public synchronized void relax() {
        if (this.opened != null && System.nanoTime() - this.lastAsked >= KEEP) {
            letGo();
        }
    }

    synchronized void letGo() {
        try {
            close(this.opened);
        } catch (IOException ex) {
            // They were only read, so nothing is lost
            this.logger.log(Level.FINE, "Could not close a resource pack", ex);
        }
        this.opened = null;
        this.models.clear();
        this.lastStates.clear();
        this.palettes.clear();
        this.sprites = null;
    }

    private static void close(@Nullable Opened packs) throws IOException {
        if (packs != null) {
            closeAll(packs.zips);
        }
    }

    private static void closeAll(@NotNull List<FileSystem> zips) throws IOException {
        for (FileSystem zip : zips) {
            zip.close();
        }
    }

    private @NotNull List<Path> layers(@NotNull Path pack, @Nullable JsonObject game) {
        try {
            return PackLayers.of(pack, json(pack.resolve("pack.mcmeta")), game);
        } catch (RuntimeException ex) {
            this.logger.warning("Left out the layers of a resource pack, which cannot be read: " + ex.getMessage());
            return List.of(pack.resolve("assets"));
        }
    }

    /** All versions of a file, the winning one first. */
    synchronized @NotNull List<JsonObject> blockStates(@NotNull String block) {
        return this.lastStates.computeIfAbsent(block, this::readBlockStates);
    }

    private @NotNull List<JsonObject> readBlockStates(@NotNull String block) {
        List<JsonObject> found = new ArrayList<>();
        for (Path root : opened().roots) {
            JsonObject json = json(root.resolve(path("blockstates", block, ".json")));
            if (json != null) {
                found.add(json);
            }
        }
        return found;
    }

    synchronized @Nullable JsonObject model(@NotNull String id) {
        if (!this.models.containsKey(id)) {
            JsonObject found = null;
            for (int i = 0; i < opened().roots.size() && found == null; i++) {
                found = json(opened().roots.get(i).resolve(path("models", id, ".json")));
            }
            this.models.put(id, found);
        }
        return this.models.get(id);
    }

    /** How it is in a biome. Only the game's own are in here, as its file holds its data pack too. */
    synchronized @Nullable Climate climate(@NotNull String biome) {
        for (Path pack : opened().packs) {
            JsonObject found = json(pack.resolve("data").resolve(path("worldgen/biome", biome, ".json")));
            if (found != null) {
                try {
                    return Climate.read(found);
                } catch (RuntimeException ex) {
                    this.logger.warning("The biome " + biome + " cannot be read and looks like plains: " + ex.getMessage());
                }
            }
        }
        return null;
    }

    /** The description of an item. */
    synchronized @Nullable JsonObject item(@NotNull String id) {
        for (Path root : opened().roots) {
            JsonObject found = json(root.resolve(path("items", id, ".json")));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** All versions of a font, the winning one first. What the first one lacks comes from the others. */
    synchronized @NotNull List<JsonObject> fonts(@NotNull String id) {
        return opened().roots.stream().map(root -> json(root.resolve(path("font", id, ".json")))).filter(Objects::nonNull).toList();
    }

    /** The PNG file of a texture as it is, or null when there is none. */
    synchronized byte @Nullable [] textureFile(@NotNull String id) throws IOException {
        for (Path root : opened().roots) {
            Path file = root.resolve(path("textures", id, ".png"));
            if (Files.exists(file)) {
                return Files.readAllBytes(file);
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
            this.logger.warning("The texture " + id + " cannot be made and stays empty: " + ex.getMessage());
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
        for (Path root : opened().roots.reversed()) {
            for (String name : ATLASES) {
                JsonObject atlas = json(root.resolve("minecraft/atlases/" + name + ".json"));
                if (atlas != null) {
                    atlases.add(atlas);
                }
            }
        }
        try {
            return new Sprites(atlases);
        } catch (RuntimeException ex) {
            this.logger.warning("Left out textures with other names, as a list of them cannot be read: " + ex.getMessage());
            return new Sprites(List.of());
        }
    }

    private @Nullable Picture file(@NotNull String kind, @NotNull String id) {
        for (Path root : opened().roots) {
            Path file = root.resolve(path(kind, id, ".png"));
            if (Files.exists(file)) {
                try {
                    boolean moves = Files.exists(root.resolve(path(kind, id, ".png.mcmeta")));
                    return Texture.picture(Files.readAllBytes(file), moves);
                } catch (IOException | RuntimeException ex) {
                    this.logger.warning("The texture " + id + " cannot be read and stays empty: " + ex.getMessage());
                }
            }
        }
        return null;
    }

    private static @NotNull String path(@NotNull String kind, @NotNull String id, @NotNull String ending) {
        int colon = id.indexOf(':');
        return (colon < 0 ? "minecraft" : id.substring(0, colon)) + "/" + kind + "/" + id.substring(colon + 1) + ending;
    }

    private @Nullable JsonObject json(@NotNull Path file) {
        if (Files.notExists(file)) {
            return null;
        }
        try {
            return JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException | JsonParseException | IllegalStateException ex) {
            this.logger.warning("Left out " + file + ", which cannot be read: " + ex.getMessage());
            return null;
        }
    }

    @Override
    public synchronized void close() throws IOException {
        this.isClosed = true;
        close(this.opened);
    }
}
