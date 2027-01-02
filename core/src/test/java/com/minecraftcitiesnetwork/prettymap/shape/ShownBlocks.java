package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.NotNull;

/** A small resource pack, and the blocks in it as the page is told about them. */
final class ShownBlocks {

    static final int DOTS = 16;
    private static final int CLEAR = 32;

    private final Path pack;

    /**
     * One face as the page draws it.
     *
     * @param numbers the 19 numbers of its quad
     * @param side    how it lies in its block
     */
    record Shown(double @NotNull [] numbers, int side, boolean clear, byte @NotNull [] pictures) {

        int layer() {
            return (int) this.numbers[15];
        }

        int tint() {
            return (int) this.numbers[16];
        }

        int shading() {
            return (int) this.numbers[17];
        }

        /** The colour with alpha at a place of the face, from 0 to 1: from left to right, and from the bottom up. */
        int colourAt(double along, double up) {
            double[] n = this.numbers;
            double u = n[9] + (n[11] - n[9]) * along + (n[13] - n[9]) * up;
            double v = n[10] + (n[12] - n[10]) * along + (n[14] - n[10]) * up;
            int at = ((layer() * DOTS + (int) (v * DOTS)) * DOTS + (int) (u * DOTS)) * 4;
            return (this.pictures[at + 3] & 255) << 24 | (this.pictures[at] & 255) << 16
                    | (this.pictures[at + 1] & 255) << 8 | this.pictures[at + 2] & 255;
        }

        /** The colour at a place in the block, in sixteenths of it. The place has to be on the face. */
        int colourNear(double x, double y, double z) {
            double[] n = this.numbers;
            double[] from = {x / 16 - n[0], y / 16 - n[1], z / 16 - n[2]};
            return colourAt(share(from, 3), share(from, 6));
        }

        private double share(double @NotNull [] place, int edge) {
            double length = 0;
            double sum = 0;
            for (int i = 0; i < 3; i++) {
                sum += place[i] * this.numbers[edge + i];
                length += this.numbers[edge + i] * this.numbers[edge + i];
            }
            return sum / length;
        }

        /** In sixteenths of a block. */
        double end(int axis, boolean isLast) {
            double n = this.numbers[axis];
            double along = this.numbers[3 + axis];
            double up = this.numbers[6 + axis];
            return 16 * (isLast ? n + Math.max(0, along) + Math.max(0, up) : n + Math.min(0, along) + Math.min(0, up));
        }
    }

    ShownBlocks(@NotNull Path folder) {
        this.pack = folder.resolve("assets/minecraft");
    }

    void write(@NotNull String name, @NotNull String text) throws IOException {
        Path file = this.pack.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    /** @param elements what the model of this block is made of. Its picture is {@code #a}, and has the name of the block */
    void block(@NotNull String name, @NotNull String elements) throws IOException {
        write("blockstates/" + name + ".json", "{\"variants\":{\"\":{\"model\":\"" + name + "\"}}}");
        write("models/" + name + ".json", "{\"textures\":{\"a\":\"" + name + "\"},\"elements\":[" + elements + "]}");
    }

    /** @param dot the colour with alpha for x and y */
    void picture(@NotNull String name, int wide, int high, @NotNull IntBinaryOperator dot) throws IOException {
        BufferedImage image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < wide * high; i++) {
            image.setRGB(i % wide, i / wide, dot.applyAsInt(i % wide, i / wide));
        }
        Path file = this.pack.resolve("textures/" + name + ".png");
        Files.createDirectories(file.getParent());
        ImageIO.write(image, "png", file.toFile());
    }

    @NotNull BlockShapes shapes() throws IOException {
        try (Assets assets = new Assets(List.of(this.pack.getParent().getParent()), Logger.getLogger("test"))) {
            return new BlockShapes(assets, name -> Map.of(), Map.of(), List.of());
        }
    }

    static @NotNull List<Shown> faces(@NotNull BlockShapes shapes, @NotNull String state) {
        int wanted = shapes.numberOf("minecraft:" + state);
        JsonObject json = JsonParser.parseString(shapes.json()).getAsJsonObject();
        JsonArray counts = json.getAsJsonArray("faces");
        JsonArray quads = json.getAsJsonArray("quads");
        byte[] pictures = shapes.textures();
        List<Shown> found = new ArrayList<>();
        int face = 0;
        int quad = 0;
        for (int kind = 0; kind <= wanted; kind++) {
            for (int left = counts.get(kind).getAsInt(); left > 0; left--, face++) {
                quad += json.getAsJsonArray("faceQuads").get(face).getAsInt();
                if (kind == wanted) {
                    double[] numbers = new double[quads.size()];
                    for (int i = 0; i < numbers.length; i++) {
                        numbers[i] = quads.get(i).getAsJsonArray().get(quad).getAsDouble();
                    }
                    int place = json.getAsJsonArray("facePlaces").get(face).getAsInt();
                    found.add(new Shown(numbers, place & 7, (place & CLEAR) != 0, pictures));
                }
            }
        }
        return found;
    }

    static double lowest(@NotNull List<Shown> faces, int axis) {
        return faces.stream().mapToDouble(face -> face.end(axis, false)).min().orElseThrow();
    }

    static double highest(@NotNull List<Shown> faces, int axis) {
        return faces.stream().mapToDouble(face -> face.end(axis, true)).max().orElseThrow();
    }
}
