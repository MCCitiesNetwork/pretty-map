package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Which resource packs the map goes by. Others may come while it runs. */
public final class Packs {

    private final Function<String, Map<String, String>> defaults;
    private final Map<String, Climate> biomes;
    private final Logger logger;
    // Guarded by this
    private List<Path> own;
    /** Names of blocks that are never drawn. */
    private Set<String> hidden = Set.of();
    private List<Path> added = List.of();
    private boolean isOther = true;
    private int edition;
    /** Files of textures that were asked for, empty for those that no pack has. */
    private final Map<String, Optional<byte[]>> textures = new HashMap<>();

    /**
     * @param own      those that lie below all others, the winning one first
     * @param defaults the properties a block has when nothing else is said, by its name
     * @param biomes   those that the server has, by their names
     */
    public Packs(@NotNull List<Path> own, @NotNull Function<String, Map<String, String>> defaults,
                 @NotNull Map<String, Climate> biomes, @NotNull Logger logger) {
        this.own = List.copyOf(own);
        this.defaults = defaults;
        this.biomes = biomes;
        this.logger = logger;
    }

    /** Lays these before the others. They are read again also when they have the same names as before. */
    public synchronized void add(@NotNull List<Path> packs) {
        this.added = List.copyOf(packs);
        this.isOther = true;
        this.edition++;
        this.textures.clear();
    }

    /**
     * Goes by what the owner has set.
     *
     * @param own    new ones of those that lie below all others, or null when they are as they were
     * @param hidden names of blocks that are never drawn, with their namespace
     */
    public synchronized void use(@Nullable List<Path> own, @NotNull Collection<String> hidden) {
        Set<String> names = Set.copyOf(hidden);
        if (own != null) {
            this.own = List.copyOf(own);
            this.textures.clear();
            this.edition++;
        }
        this.isOther |= own != null || !names.equals(this.hidden);
        this.hidden = names;
    }

    /** Whether nobody has opened them yet as they are now. */
    public synchronized boolean isOther() {
        return this.isOther;
    }

    /** The PNG file of a texture as it is in the pack that wins, or null when none has it. From any thread. */
    public synchronized byte @Nullable [] texture(@NotNull String id) throws IOException {
        Optional<byte[]> found = this.textures.get(id);
        if (found == null) {
            try (Assets assets = open(this.added, this.own)) {
                found = Optional.ofNullable(assets.textureFile(id));
            }
            this.textures.put(id, found);
        }
        return found.orElse(null);
    }

    /** Is another number once the packs may be others. */
    public synchronized int edition() {
        return this.edition;
    }

    /** Items as they look with these packs. From any thread, which does all the work itself. */
    public void drawItems(@NotNull Consumer<ItemPictures> use) throws IOException {
        List<Path> first;
        List<Path> last;
        synchronized (this) {
            first = this.added;
            last = this.own;
        }
        try (Assets assets = open(first, last)) {
            use.accept(new ItemPictures(assets));
        }
    }

    public @NotNull Assets open() throws IOException {
        List<Path> first;
        List<Path> last;
        synchronized (this) {
            this.isOther = false;
            first = this.added;
            last = this.own;
        }
        return open(first, last);
    }

    private @NotNull Assets open(@NotNull List<Path> added, @NotNull List<Path> own) throws IOException {
        List<Path> all = new ArrayList<>(added);
        all.addAll(own);
        try {
            return new Assets(all, this.logger);
        } catch (IOException | RuntimeException ex) {
            if (added.isEmpty()) {
                throw ex;
            }
            this.logger.log(Level.WARNING, "Could not read a resource pack of a module, so the map is drawn without those packs.", ex);
            return new Assets(own, this.logger);
        }
    }

    /** @param known the kinds of block met before, in the order of their numbers */
    public @NotNull BlockShapes shapes(@NotNull Assets assets, @NotNull List<String> known) {
        Set<String> now;
        synchronized (this) {
            now = this.hidden;
        }
        return new BlockShapes(assets, this.defaults, this.biomes, now, known);
    }
}
