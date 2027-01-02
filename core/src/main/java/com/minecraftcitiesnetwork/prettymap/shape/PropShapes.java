package com.minecraftcitiesnetwork.prettymap.shape;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;

/**
 * The models of everything that stands in the world without being a block. Each is kept only once, however often and at
 * whatever angle it stands somewhere. Safe to use from several threads.
 */
public final class PropShapes {

    private static final int HEAD = 16;
    private static final int BYTES_PER_MODEL = 12;
    private static final int BYTES_PER_CORNER = 16;
    /** Corners are kept in such parts of a block, which leaves room for eight blocks to each side. */
    private static final int PARTS = 4096;
    /** From upper left, lower left, lower right, upper right to the order in which the page draws them. */
    private static final int[] ORDER = {1, 2, 0, 3};

    private final List<ItemLook> looks = new ArrayList<>();
    private final Map<String, Integer> numbers = new HashMap<>();
    private ItemFaces faces;
    /** For each look its faces. The same as long as the resource packs are. */
    private final List<List<ItemFaces.Quad>> models = new ArrayList<>();

    /** @param known those met before, in their old order, so that pieces written with their numbers stay right. Nobody sees those that cannot be read */
    public PropShapes(@NotNull List<String> known) {
        known.forEach(line -> note(ItemLook.readKnown(line)));
    }

    /** Reads all models from these resource packs from now on. */
    public synchronized void use(@NotNull Assets assets) {
        this.faces = new ItemFaces(assets);
        this.models.clear();
    }

    /** @param look one line, as {@link ItemLook} writes it */
    public synchronized int numberOf(@NotNull String look) {
        Integer known = this.numbers.get(look);
        return known != null ? known : note(ItemLook.read(look));
    }

    private int note(@NotNull ItemLook look) {
        this.numbers.put(look.toString(), this.looks.size());
        this.looks.add(look);
        return this.looks.size() - 1;
    }

    public synchronized int count() {
        return this.looks.size();
    }

    public synchronized @NotNull List<String> names() {
        return this.looks.stream().map(ItemLook::toString).toList();
    }

    /** All models and their pictures as the page reads them; docs/map-format.md says how. Needs resource packs. */
    public synchronized byte @NotNull [] content() {
        for (int i = this.models.size(); i < this.looks.size(); i++) {
            this.models.add(standing(this.looks.get(i)));
        }
        Atlas atlas = new Atlas(this.faces.pictures());
        int faces = this.models.stream().mapToInt(List::size).sum();
        ByteBuffer out = ByteBuffer.allocate(HEAD + (this.models.size() * BYTES_PER_MODEL + 15 & ~15)
                + faces * 4 * BYTES_PER_CORNER + atlas.bytes()).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(this.models.size()).putInt(faces).putInt(atlas.wide()).putInt(atlas.high());
        int first = 0;
        for (List<ItemFaces.Quad> model : this.models) {
            out.putInt(first).putInt(model.size()).putFloat(reach(model));
            first += model.size();
        }
        out.position(out.position() + 15 & ~15);
        for (List<ItemFaces.Quad> model : this.models) {
            model.forEach(quad -> write(quad, atlas, out));
        }
        atlas.write(out);
        return out.array();
    }

    /** How far the model goes from its middle, in blocks. */
    private static float reach(@NotNull List<ItemFaces.Quad> model) {
        double reach = 0;
        for (ItemFaces.Quad quad : model) {
            for (double[] corner : quad.corners()) {
                reach = Math.max(reach, Math.sqrt(dot(corner, corner)));
            }
        }
        return (float) reach;
    }

    private static void write(@NotNull ItemFaces.Quad quad, @NotNull Atlas atlas, @NotNull ByteBuffer out) {
        double[] across = minus(quad.corners()[2], quad.corners()[1]);
        double[] up = minus(quad.corners()[0], quad.corners()[1]);
        double[] normal = {across[1] * up[2] - across[2] * up[1], across[2] * up[0] - across[0] * up[2],
                across[0] * up[1] - across[1] * up[0]};
        double length = Math.max(1e-9, Math.sqrt(dot(normal, normal)));
        for (int i : ORDER) {
            for (double place : quad.corners()[i]) {
                out.putShort((short) Math.clamp(Math.round(place * PARTS), Short.MIN_VALUE, Short.MAX_VALUE));
            }
            for (double part : normal) {
                out.put((byte) Math.round(part / length * Byte.MAX_VALUE));
            }
            out.put((byte) (quad.tint() >> 16)).put((byte) (quad.tint() >> 8)).put((byte) quad.tint());
            atlas.writePlace(quad.picture(), quad.uv(), i, out);
        }
    }

    /** Items that stand in the world show their backs to the way they look. */
    private @NotNull List<ItemFaces.Quad> standing(@NotNull ItemLook look) {
        List<ItemFaces.Quad> quads = this.faces.of(look);
        if (!look.isItem()) {
            return quads;
        }
        quads.forEach(quad -> Geometry.rotate(quad.corners(), 1, 180, new double[3]));
        return quads;
    }

    private static double dot(double @NotNull [] a, double @NotNull [] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double @NotNull [] minus(double @NotNull [] a, double @NotNull [] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }
}
