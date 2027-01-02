package com.minecraftcitiesnetwork.prettymap.shape;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The pictures of the page, in layers of 16 x 16 dots. Most fill a layer; small parts of larger pictures share one.
 * Equal ones are kept once. Every layer has to be loaded by everybody, so there should be few.
 */
final class Pictures {

    static final int UNPAINTED = 0xffffff;
    /** Graphics chips take 2048 layers. The last ones are left for pictures that need a layer of their own. */
    private static final int MOST_WITH_PARTS = 1800;
    private static final int FULL_ROW = (1 << Texture.SIZE) - 1;

    private final Assets assets;
    private final List<Layer> layers = new ArrayList<>();
    private final List<Spot> spots = new ArrayList<>();
    private final Map<Wanted, Integer> numbers = new HashMap<>();
    private final Map<Content, Integer> known = new HashMap<>();
    private final Map<String, Size> sizes = new HashMap<>();
    /** The faces of a block come one after the other, and mostly show the same picture. */
    private @Nullable String lastName;
    private @Nullable Picture last;

    /** In dots, as it is in the resource pack. */
    record Size(int wide, int high) {
    }

    /** Where a texture lies: the first dot of it in its layer. */
    record Spot(@NotNull Texture texture, int layer, int x, int y) {
    }

    /** @param part null for all of the picture */
    private record Wanted(@NotNull String name, int paint, @Nullable Cut.Part part) {
    }

    private record Content(int wide, @NotNull ByteBuffer dots) {
    }

    /** @param taken a bit for each dot, row by row */
    private record Layer(byte @NotNull [] dots, int @NotNull [] taken) {
    }

    Pictures(@NotNull Assets assets) {
        this.assets = assets;
    }

    @NotNull Size size(@NotNull String name) {
        return this.sizes.computeIfAbsent(name, key -> {
            Picture picture = read(key);
            return picture == null ? new Size(Texture.SIZE, Texture.SIZE) : new Size(picture.wide(), picture.high());
        });
    }

    boolean hasRoomForParts() {
        return this.layers.size() < MOST_WITH_PARTS;
    }

    /** Returns the number of a texture. @param paint the colour the game gives the picture while it draws it */
    int number(@NotNull String name, int paint, @Nullable Cut.Part part) {
        Wanted wanted = new Wanted(name, paint, part);
        Integer number = this.numbers.get(wanted);
        if (number == null) {
            number = add(make(wanted));
            this.numbers.put(wanted, number);
        }
        return number;
    }

    @NotNull Spot spot(int number) {
        return this.spots.get(number);
    }

    byte @NotNull [] content() {
        ByteArrayOutputStream out = new ByteArrayOutputStream(this.layers.size() * Texture.BYTES);
        this.layers.forEach(layer -> out.writeBytes(layer.dots));
        return out.toByteArray();
    }

    private @Nullable Picture read(@NotNull String name) {
        if (!name.equals(this.lastName)) {
            this.last = this.assets.picture(name);
            this.lastName = name;
        }
        return this.last;
    }

    private @NotNull Texture make(@NotNull Wanted wanted) {
        Picture picture = read(wanted.name);
        if (picture == null) {
            return Texture.EMPTY;
        }
        Cut.Part part = wanted.part;
        return part == null ? Texture.of(picture.painted(wanted.paint), Texture.SIZE, Texture.SIZE)
                : Texture.of(picture.part(part).painted(wanted.paint), Cut.fitting(part.wide()), Cut.fitting(part.high()));
    }

    private int add(@NotNull Texture texture) {
        return this.known.computeIfAbsent(new Content(texture.wide(), ByteBuffer.wrap(texture.dots())), key -> {
            this.spots.add(place(texture));
            return this.spots.size() - 1;
        });
    }

    private @NotNull Spot place(@NotNull Texture texture) {
        int wide = texture.wide();
        int high = texture.high();
        for (int i = 0; i < this.layers.size(); i++) {
            Layer layer = this.layers.get(i);
            for (int y = 0; y <= Texture.SIZE - high; y++) {
                for (int x = 0; x <= Texture.SIZE - wide && layer.taken[y] != FULL_ROW; x++) {
                    if (isFree(layer, x, y, wide, high)) {
                        return put(texture, i, x, y);
                    }
                }
            }
        }
        this.layers.add(new Layer(texture.spread(), new int[Texture.SIZE]));
        return put(texture, this.layers.size() - 1, 0, 0);
    }

    private static boolean isFree(@NotNull Layer layer, int x, int y, int wide, int high) {
        int dots = (1 << wide) - 1 << x;
        return Arrays.stream(layer.taken, y, y + high).allMatch(row -> (row & dots) == 0);
    }

    private @NotNull Spot put(@NotNull Texture texture, int number, int x, int y) {
        Layer layer = this.layers.get(number);
        int rowBytes = texture.wide() * 4;
        for (int row = 0; row < texture.high(); row++) {
            System.arraycopy(texture.dots(), row * rowBytes, layer.dots, ((y + row) * Texture.SIZE + x) * 4, rowBytes);
            layer.taken[y + row] |= (1 << texture.wide()) - 1 << x;
        }
        return new Spot(texture, number, x, y);
    }
}
