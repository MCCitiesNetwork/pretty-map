package com.minecraftcitiesnetwork.prettymap.marker;

import com.minecraftcitiesnetwork.prettymap.shape.ItemPictures;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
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

    /** Players choose the items, and each other one takes some memory until the server stops. This is enough for all items of the game in three colours. */
    private static final int MOST = 6000;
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
    private final Map<Ring, int[]> pins = new HashMap<>();
    private int edition = -1;

    private record Ring(int colour, boolean hasCrown) {
    }

    private record Wanted(@NotNull ItemIcon icon, @NotNull Ring ring) {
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
        Wanted one = new Wanted(icon, new Ring(colour, hasCrown));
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
        Map<ItemIcon, List<Wanted>> items = this.wanted.stream().collect(Collectors.groupingBy(Wanted::icon, LinkedHashMap::new, Collectors.toList()));
        Map<ItemIcon, byte[]> skins = new HashMap<>();
        items.keySet().removeIf(icon -> {
            byte[] skin = icon.head().isEmpty() ? new byte[0] : this.skins.apply(icon.head());
            skins.put(icon, skin);
            return skin == null;
        });
        if (items.isEmpty()) {
            return false;
        }
        try {
            // Packs that change just now are seen by the next look, as the edition is the one from before
            if (this.packs.drawItems(pictures -> items.forEach((icon, wanted) -> draw(pictures, icon, skins.get(icon), wanted))) < 0) {
                return false;
            }
        } catch (IOException ex) {
            this.logger.log(Level.WARNING, "Could not draw items as icons, so the default icons are used.", ex);
            return false;
        }
        items.values().forEach(this.wanted::removeAll);
        return true;
    }

    private void draw(@NotNull ItemPictures pictures, @NotNull ItemIcon icon, byte @NotNull [] skin, @NotNull List<Wanted> wanted) {
        wanted.forEach(one -> this.known.put(one, ""));
        try {
            int[] item = pictures.of(icon.look(), skin.length == 0 ? null : skin, ItemPin.ITEM);
            for (Wanted one : item == null ? List.<Wanted>of() : wanted) {
                this.known.put(one, add(ItemPin.png(item, this.pins.computeIfAbsent(one.ring, ring -> ItemPin.empty(ring.colour, ring.hasCrown)))));
            }
        } catch (IOException | RuntimeException | NoSuchAlgorithmException ex) {
            // Players and packs decide what is in there, so one of them must not stop all others
            this.logger.log(Level.FINE, "Could not draw the icon " + icon.look(), ex);
        }
    }

    private @NotNull String add(byte @NotNull [] png) throws NoSuchAlgorithmException {
        // Browsers keep a picture by its name, so another one needs another name
        String name = this.prefix + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png)).substring(0, NAME_LENGTH);
        if (!this.added.contains(name) && this.added.size() >= MOST) {
            return "";
        }
        this.added.add(name);
        return this.shelf.add(name, png);
    }
}
