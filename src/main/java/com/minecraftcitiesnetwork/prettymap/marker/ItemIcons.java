package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Makes icons for the map of items. For modules. For one thread only. */
public final class ItemIcons {

    /** What the packs of the map look like. */
    public interface Packs {

        /** Another number once they may be others, or -1 while there are none. */
        int looksOfItems();

        /** Returns what {@link #looksOfItems} was, or -1 when nothing was drawn. */
        int drawItems(@NotNull Consumer<ItemPictures> use) throws IOException;
    }

    /** Takes a picture and returns what markers call it. */
    @FunctionalInterface
    public interface Shelf {

        @NotNull String add(@NotNull String name, byte @NotNull [] png);
    }

    /** Players choose the items, and each other one takes some memory until the server stops. */
    private static final int MOST = 2000;
    private static final int NAME_LENGTH = 24;

    private final String prefix;
    private final Packs packs;
    private final Function<String, byte @Nullable []> skins;
    private final Shelf shelf;
    private final Logger logger;
    /** Empty for those that cannot be drawn. */
    private final Map<Wanted, String> known = new HashMap<>();
    private final Set<Wanted> wanted = new LinkedHashSet<>();
    private final Set<Wanted> asked = new HashSet<>();
    private final Set<String> added = new LinkedHashSet<>();
    private int edition = -1;

    private record Wanted(@NotNull ItemIcon icon, int colour, boolean hasCrown) {
    }

    /**
     * @param prefix what the names of the pictures begin with
     * @param skins  gives the file of the skin of a head, or null while it is not here
     */
    public ItemIcons(@NotNull String prefix, @NotNull Packs packs, @NotNull Function<String, byte @Nullable []> skins, @NotNull Shelf shelf, @NotNull Logger logger) {
        this.prefix = prefix;
        this.packs = packs;
        this.skins = skins;
        this.shelf = shelf;
        this.logger = logger;
    }

    /**
     * What the picture is called on the map, or null while there is none.
     *
     * @param colour   of the ring around it
     * @param hasCrown whether a crown stands on it
     */
    public @Nullable String of(@NotNull ItemIcon icon, int colour, boolean hasCrown) {
        Wanted one = new Wanted(icon, colour, hasCrown);
        this.asked.add(one);
        String name = this.known.get(one);
        if (name == null) {
            this.wanted.add(one);
        }
        return name == null || name.isEmpty() ? null : name;
    }

    /** Whether some have to be drawn, or drawn anew. */
    public boolean isBehind() {
        return !this.wanted.isEmpty() || this.edition != this.packs.looksOfItems();
    }

    /** Before all icons are asked for again. */
    public void begin() {
        this.wanted.clear();
        this.asked.clear();
        int now = this.packs.looksOfItems();
        if (this.edition != now) {
            this.known.clear();
            this.edition = now;
        }
    }

    /** Draws those that were asked for in vain. Returns whether any of them can be shown now. */
    public boolean draw() {
        // Players may change icons as often as they like
        this.known.keySet().retainAll(this.asked);
        Map<Wanted, byte[]> ready = new HashMap<>();
        for (Wanted one : this.wanted) {
            byte[] skin = one.icon.head().isEmpty() ? new byte[0] : this.skins.apply(one.icon.head());
            if (skin != null) {
                ready.put(one, skin);
            }
        }
        if (ready.isEmpty()) {
            return false;
        }
        try {
            // Packs that change just now are seen by the next look, as the edition is the one from before
            if (this.packs.drawItems(pictures -> ready.forEach((one, skin) -> this.known.put(one, draw(pictures, one, skin)))) < 0) {
                return false;
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not draw items as icons. The usual ones show instead.", ex);
            return false;
        }
        this.wanted.removeAll(ready.keySet());
        return true;
    }

    private @NotNull String draw(@NotNull ItemPictures pictures, @NotNull Wanted one, byte @NotNull [] skin) {
        try {
            int[] item = pictures.of(one.icon.look(), skin.length == 0 ? null : skin, ItemPin.ITEM);
            if (item == null) {
                return "";
            }
            byte[] png = ItemPin.png(item, one.colour, one.hasCrown);
            // Browsers keep a picture by its name, so another one needs another name
            String name = this.prefix + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)).substring(0, NAME_LENGTH);
            if (!this.added.contains(name) && this.added.size() >= MOST) {
                return "";
            }
            this.added.add(name);
            return this.shelf.add(name, png);
        } catch (IOException | RuntimeException | NoSuchAlgorithmException ex) {
            // Players and packs decide what is in there, so one of them must not stop all others
            this.logger.log(Level.FINE, "Could not draw the icon " + one.icon.look(), ex);
            return "";
        }
    }
}
