package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Draws items as they look in an inventory. For one thread at a time. */
public final class ItemPictures {

    /** How an item has to be held for these pictures: the name that models have for it. */
    public static final String PLACE = "gui";
    /** The item that wears the skin of a player. */
    public static final String PLAYER_HEAD = "minecraft:player_head";

    /** So many places of each dot are looked up, in a row and in a column. */
    private static final int FINE = 4;
    private static final int CHANNELS = 4;
    private static final float NOTHING = 5;
    private static final float ALL = 250;
    /** Light that comes from above and a little from the left: 1 on top of a block, .8 on its left side and .6 on its right one. */
    private static final double[] LIGHT = {-.141, .27, .269};
    private static final double LIGHT_EVERYWHERE = .631;
    /** Of a picture file: where its width and height stand. */
    private static final int SIZE_AT = 16;
    private static final int SKIN = 64;
    private static final String OWN_SKIN = "own skin";

    private final ItemFaces faces;

    /** A face with the light on it. */
    private record Lit(@NotNull ItemFaces.Quad quad, double light) {
    }

    public ItemPictures(@NotNull Assets assets) {
        this.faces = new ItemFaces(assets);
    }

    /**
     * Alpha, red, green and blue of each dot of a square picture. Null when the item is one that the map cannot draw.
     *
     * @param skin the file of the skin that a head wears, or null
     */
    public int @Nullable [] of(@NotNull ItemLook look, byte @Nullable [] skin, int size) throws IOException {
        if (skin != null) {
            this.faces.pictures().put(OWN_SKIN, skin(skin));
        }
        List<Lit> all = new ArrayList<>();
        for (ItemModels.Part part : this.faces.parts(look)) {
            List<ItemFaces.Quad> quads = part.drawn() == null ? this.faces.of(part, look.place())
                    : drawn(part.model(), part.drawn(), look.place(), skin != null);
            boolean isShaded = part.drawn() != null || this.faces.isShaded(part.model());
            quads.forEach(quad -> light(quad, isShaded, all));
        }
        return all.isEmpty() ? null : draw(all, size);
    }

    /** What the game draws by code. Empty for what is not known here. */
    private @NotNull List<ItemFaces.Quad> drawn(@NotNull String base, @NotNull JsonObject what, @NotNull String place, boolean hasSkin) {
        String kind = text(what, "type");
        String picture = text(what, "texture");
        BoxModel model = switch (kind) {
            case "player_head" -> DrawnModels.skull("player").turned(0, 180, 0).moved(8, 0, 8);
            case "head" -> DrawnModels.skull(text(what, "kind")).turned(0, 180, 0).moved(8, 0, 8);
            case "chest" -> DrawnModels.CHEST;
            case "shulker_box" -> DrawnModels.SHULKER_BOX.moved(8, 8, 8);
            default -> null;
        };
        String wanted = switch (kind) {
            case "player_head" -> hasSkin ? OWN_SKIN : DrawnBlocks.skullPicture("player");
            case "head" -> DrawnBlocks.skullPicture(text(what, "kind"));
            case "chest" -> "entity/chest/" + picture;
            default -> "entity/shulker/" + picture;
        };
        if (model == null || !hasPicture(wanted)) {
            return List.of();
        }
        List<ItemFaces.Quad> quads = model.quads(wanted);
        this.faces.hold(quads, base, place);
        return quads;
    }

    private boolean hasPicture(@Nullable String name) {
        return name != null && (this.faces.pictures().containsKey(name) || this.faces.picture(name) != null);
    }

    private static @NotNull String text(@NotNull JsonObject from, @NotNull String name) {
        return from.has(name) ? from.get(name).getAsString().replace("minecraft:", "") : "";
    }

    /** A skin as it is now, whenever it was made. */
    static @NotNull Picture skin(byte @NotNull [] file) throws IOException {
        ByteBuffer head = ByteBuffer.wrap(file);
        // Asked before the picture is unpacked: a small file can hold a huge one
        if (file.length < SIZE_AT + 8 || head.getInt(SIZE_AT) != SKIN || head.getInt(SIZE_AT + 4) != SKIN && head.getInt(SIZE_AT + 4) != SKIN / 2) {
            throw new IOException("not a skin");
        }
        Picture skin = Texture.picture(file, false);
        if (skin.high() == SKIN) {
            return skin;
        }
        // Old skins end below the head. Where nothing around their heads is clear, the game leaves out the hat
        float[][] dots = new float[CHANNELS][];
        for (int c = 0; c < CHANNELS; c++) {
            dots[c] = Arrays.copyOf(skin.dots()[c], SKIN * SKIN);
        }
        boolean hasHat = false;
        for (int y = 0; y < SKIN / 4; y++) {
            for (int x = SKIN / 2; x < SKIN; x++) {
                hasHat |= dots[3][y * SKIN + x] < NOTHING;
            }
        }
        for (int y = 0; y < SKIN / 4 && !hasHat; y++) {
            Arrays.fill(dots[3], y * SKIN + SKIN / 2, y * SKIN + SKIN, 0);
        }
        return new Picture(SKIN, SKIN, dots);
    }

    /** Leaves out what looks the other way. */
    private static void light(@NotNull ItemFaces.Quad quad, boolean isShaded, @NotNull List<Lit> into) {
        double[][] corners = quad.corners();
        double[] along = new double[3];
        double[] up = new double[3];
        for (int i = 0; i < 3; i++) {
            along[i] = corners[2][i] - corners[1][i];
            up[i] = corners[0][i] - corners[1][i];
        }
        double[] normal = {along[1] * up[2] - along[2] * up[1], along[2] * up[0] - along[0] * up[2], along[0] * up[1] - along[1] * up[0]};
        double length = Math.sqrt(normal[0] * normal[0] + normal[1] * normal[1] + normal[2] * normal[2]);
        if (normal[2] <= length * 1e-6) {
            return;
        }
        double light = LIGHT_EVERYWHERE;
        for (int i = 0; i < 3; i++) {
            light += normal[i] / length * LIGHT[i];
        }
        into.add(new Lit(quad, isShaded ? Math.clamp(light, 0, 1) : 1));
    }

    private int @NotNull [] draw(@NotNull List<Lit> all, int size) {
        int fine = size * FINE;
        float[] dots = new float[fine * fine * CHANNELS];
        double[] depth = new double[fine * fine];
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
        // First what hides others, in the order of the model, as a layer may lie right on another one
        all.forEach(face -> paint(face, true, fine, dots, depth));
        all.stream().sorted(Comparator.comparingDouble(face -> middle(face.quad))).forEach(face -> paint(face, false, fine, dots, depth));
        return shrink(dots, size);
    }

    private static double middle(@NotNull ItemFaces.Quad quad) {
        return (quad.corners()[0][2] + quad.corners()[2][2]) / 2;
    }

    /** @param isSolid whether to draw what hides others, or else what shines through half */
    private void paint(@NotNull Lit face, boolean isSolid, int fine, float @NotNull [] dots, double @NotNull [] depth) {
        double[][] corners = face.quad.corners();
        double[][] uv = face.quad.uv();
        double[] from = corners[1];
        double alongX = corners[2][0] - from[0];
        double alongY = corners[2][1] - from[1];
        double upX = corners[0][0] - from[0];
        double upY = corners[0][1] - from[1];
        double area = alongX * upY - alongY * upX;
        if (Math.abs(area) < 1e-9) {
            return;
        }
        Picture picture = this.faces.pictures().get(face.quad.picture());
        int west = Integer.MAX_VALUE;
        int east = Integer.MIN_VALUE;
        int top = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        for (double[] corner : corners) {
            west = Math.min(west, (int) Math.floor((corner[0] + .5) * fine));
            east = Math.max(east, (int) Math.ceil((corner[0] + .5) * fine));
            top = Math.min(top, (int) Math.floor((.5 - corner[1]) * fine));
            bottom = Math.max(bottom, (int) Math.ceil((.5 - corner[1]) * fine));
        }
        for (int y = Math.max(0, top); y < Math.min(fine, bottom); y++) {
            for (int x = Math.max(0, west); x < Math.min(fine, east); x++) {
                double dx = (x + .5) / fine - .5 - from[0];
                double dy = .5 - (y + .5) / fine - from[1];
                double along = (dx * upY - dy * upX) / area;
                double up = (alongX * dy - alongY * dx) / area;
                if (along < 0 || along >= 1 || up < 0 || up >= 1) {
                    continue;
                }
                double far = from[2] + along * (corners[2][2] - from[2]) + up * (corners[0][2] - from[2]);
                int at = y * fine + x;
                if (far < depth[at] - 1e-6) {
                    continue;
                }
                int dot = place(uv, 1, along, up, picture.high()) * picture.wide() + place(uv, 0, along, up, picture.wide());
                float alpha = picture.dots()[3][dot];
                if (alpha < NOTHING || alpha >= ALL != isSolid) {
                    continue;
                }
                float share = isSolid ? 1 : alpha / 255;
                for (int c = 0; c < 3; c++) {
                    double colour = picture.dots()[c][dot] * face.light * (face.quad.tint() >> 16 - 8 * c & 255) / 255;
                    dots[at * CHANNELS + c] = (float) (colour * share) + dots[at * CHANNELS + c] * (1 - share);
                }
                dots[at * CHANNELS + 3] = 255 * share + dots[at * CHANNELS + 3] * (1 - share);
                if (isSolid) {
                    depth[at] = far;
                }
            }
        }
    }

    /** Which row or column of a picture lies there. */
    private static int place(double @NotNull [] @NotNull [] uv, int axis, double along, double up, int of) {
        double place = uv[1][axis] + along * (uv[2][axis] - uv[1][axis]) + up * (uv[0][axis] - uv[1][axis]);
        return Math.clamp((int) Math.floor(place * of / 16), 0, of - 1);
    }

    /** Colours count as much as they can be seen, which they already do in {@code dots}. */
    private static int @NotNull [] shrink(float @NotNull [] dots, int size) {
        int[] out = new int[size * size];
        for (int i = 0; i < out.length; i++) {
            float[] sum = new float[CHANNELS];
            for (int k = 0; k < FINE * FINE; k++) {
                int at = (i / size * FINE + k / FINE) * size * FINE + i % size * FINE + k % FINE;
                for (int c = 0; c < CHANNELS; c++) {
                    sum[c] += dots[at * CHANNELS + c];
                }
            }
            int colour = Math.round(sum[3] / (FINE * FINE)) << 24;
            for (int c = 0; c < 3 && sum[3] > 0; c++) {
                colour |= Math.clamp(Math.round(sum[c] * 255 / sum[3]), 0, 255) << 16 - 8 * c;
            }
            out[i] = colour;
        }
        return out;
    }
}
