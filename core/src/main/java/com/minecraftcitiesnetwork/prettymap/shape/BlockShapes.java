package com.minecraftcitiesnetwork.prettymap.shape;

import com.google.gson.JsonObject;
import com.minecraftcitiesnetwork.prettymap.city.BiomeColours;
import com.minecraftcitiesnetwork.prettymap.city.Looks;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The shape, colour and other facts of every kind of block the map has met. Safe to use from several threads. */
public final class BlockShapes implements Looks {

    private static final int MOST = 65534;
    private static final Pattern FLUID = Pattern.compile("water|lava|bubble_column");
    /** Without it the sea would have holes, and rough cells would still show it. */
    private static final Pattern STAYS = Pattern.compile("water|bubble_column");
    private static final Pattern UNSEEN = Pattern.compile("(cave_|void_)?air|light|barrier|structure_void|moving_piston");
    private static final Pattern WET = Pattern.compile("kelp|kelp_plant|seagrass|tall_seagrass");
    private static final Pattern MERGES = Pattern.compile("glass|leaves|ice$|slime|honey|copper_grate");
    private static final Pattern THIN = Pattern.compile(
            "rail|torch|grass|flower|petals|button|pressure_plate|carpet|lantern|chain|rod|banner|conduit|redstone_wire");
    /** So thin that it only paints what it lies on. */
    private static final Pattern FLAT = Pattern.compile("(minecraft:)?(snow(\\[layers=[12]])?|\\w+_carpet(\\[.*)?)");
    /** Before a biome paints it: CoarseCells has the same. */
    private static final int DEEP_WATER = 166 << 16 | 166 << 8 | 166;

    private final Assets assets;
    private final Function<String, Map<String, String>> defaults;
    private final Set<String> hidden;
    private final ShapeTable table;
    private final ModelReader reader;
    private final BiomePaints biomes;
    private final List<String> names = new ArrayList<>();
    /** A number is in here only once all facts about it are, so whoever finds one needs no lock. */
    private final Map<String, Integer> numbers = new ConcurrentHashMap<>();
    /** Those that are not in the text for pages yet. Nobody else needs all their faces, which take much memory. */
    private final List<Entry> unwritten = new ArrayList<>();
    private final Map<Integer, Stand> stands = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> signs = new ConcurrentHashMap<>();
    // Read from other threads without a lock, so they are swapped whole when they grow
    private volatile Facts facts = new Facts(new byte[0], new int[0], new int[0], new int[0], new int[0], new float[0],
            new float[0], new float[0]);

    private final NumberRows shadeRows = new NumberRows(Tints.SHADES.length);
    private NumberRows quadRows = new NumberRows(ShapeTable.NUMBERS);
    private final NumberRows entryRows = new NumberRows(ENTRY_ROWS.size());
    private int writtenQuads;
    private int lastQuad;
    private int textLength;

    private record Facts(byte @NotNull [] kinds, int @NotNull [] colours, int @NotNull [] painted, int @NotNull [] sides,
                         int @NotNull [] paintedSides, float @NotNull [] fills, float @NotNull [] covers,
                         float @NotNull [] denses) {
    }

    /**
     * @param fluid  whether it is water or lava itself
     * @param wet    whether water or lava is where it is, so also what stands in water
     * @param own    how many of the faces are its own, and not those of the water around it
     * @param paint  which colour of the biome it has, or 0
     * @param painted the part of its colour that has it
     * @param hasTop whether it has a face that looks up, or is as simple as grass
     */
    private record Entry(@NotNull List<Face> faces, boolean solid, boolean merges, boolean fluid, boolean wet, int own, int colour,
                         int paint, int painted, boolean hasTop) {
    }

    private static final Entry UNSEEN_ENTRY = new Entry(List.of(), false, false, false, false, 0, 0, 0, 0, false);

    /** The colour of closed windows, and how much of it lies over all glass, as in shaders.js. */
    private static final double[] PANE = {.47 * 255, .60 * 255, .70 * 255};
    private static final double SHUT = .28;

    /** How a face lies, for the page: its side in the lowest three bits, and then these. */
    private static final int DOWN = 2;
    private static final int UP = 3;
    private static final int FLUSH = 8;
    private static final int COVERS = 16;
    private static final int CLEAR = 32;
    private static final int FLUID_FACE = 64;
    /** A side of water or lava for where there is more of it above. */
    private static final int BELOW_MORE = 128;
    /** One number for each kind of block in the first four, one for each of its faces in the others. */
    private static final List<String> ENTRY_ROWS = List.of("faces", "solid", "joins", "fluid", "faceQuads", "facePlaces");

    private static final int SOLID = 1;
    private static final int GLASS = 2;
    private static final int WATER = 4;
    /** Nothing that stands on the ground hides more of it than this. */
    private static final double MOST_COVER = .65;
    /** The map is mostly seen at an angle, where plants hide more than from straight above. */
    private static final double SLANTED = 1.5;

    /** Shows all blocks. */
    public BlockShapes(@NotNull Assets assets, @NotNull Function<String, Map<String, String>> defaults,
                       @NotNull Map<String, Climate> biomes, @NotNull List<String> known) {
        this(assets, defaults, biomes, Set.of(), known);
    }

    /**
     * @param defaults the properties a block has when nothing else is said, by its name. Worlds leave those out
     * @param biomes   those that the server has, by their names
     * @param hidden   names of blocks that are never drawn, with their namespace. Water always is
     * @param known    the kinds met before, in their old order, so that pieces written with them stay right
     */
    public BlockShapes(@NotNull Assets assets, @NotNull Function<String, Map<String, String>> defaults,
                       @NotNull Map<String, Climate> biomes, @NotNull Set<String> hidden, @NotNull List<String> known) {
        this.assets = assets;
        this.defaults = defaults;
        this.hidden = hidden;
        this.table = new ShapeTable(assets);
        this.reader = new ModelReader(assets, this.table);
        this.biomes = new BiomePaints(assets, biomes);
        BiomeColours usual = biome(USUAL_BIOME, 0, 0);
        for (int i = 0; i < Tints.SHADES.length; i++) {
            for (int k = 0; k < 3; k++) {
                this.shadeRows.add(i, Tints.isOfBiome(i) ? (usual.of(i) >> 16 - 8 * k & 255) / 255. : Tints.SHADES[i][k]);
            }
        }
        numberOf("minecraft:air");
        numberOf("minecraft:water");
        known.forEach(this::numberOf);
    }

    @Override
    public int numberOf(@NotNull String state) {
        // Several threads ask for the same few all the time
        Integer known = this.numbers.get(state);
        return known != null ? known : learn(state);
    }

    @Override
    public @Nullable Stand stand(int state) {
        return this.stands.get(state);
    }

    @Override
    public int sign(int state) {
        return this.signs.getOrDefault(state, -1);
    }

    private synchronized int learn(@NotNull String state) {
        Integer known = this.numbers.get(state);
        if (known != null) {
            return known;
        }
        String name = state.contains("[") ? state.substring(0, state.indexOf('[')) : state;
        String plain = name.replace("minecraft:", "");
        if (!plain.equals("air") && UNSEEN.matcher(plain).matches() && plain.endsWith("air")) {
            this.numbers.put(state, AIR);
            return AIR;
        }
        int number = this.names.size();
        if (number >= MOST) {
            throw new IllegalStateException("The world has more than " + MOST + " kinds of block");
        }
        boolean isHidden = this.hidden.contains(name) && !STAYS.matcher(plain).matches();
        Entry entry = isHidden ? hidden(plain, properties(name, state)) : read(name, plain, properties(name, state));
        this.names.add(state);
        this.unwritten.add(entry);
        Stand stand = isHidden ? null : DrawnBlocks.stand(plain, properties(name, state));
        if (stand != null) {
            this.stands.put(number, stand);
        }
        int sign = isHidden ? -1 : DrawnBlocks.sign(plain, properties(name, state));
        if (sign >= 0) {
            this.signs.put(number, sign);
        }
        remember(number, isHidden ? "" : name, !isHidden && FLAT.matcher(state).matches(), entry);
        this.numbers.put(state, number);
        return number;
    }

    private void remember(int number, @NotNull String name, boolean flat, @NotNull Entry entry) {
        Facts old = this.facts;
        Facts now = old;
        if (number >= old.kinds.length) {
            int size = Math.max(1024, number * 2);
            now = new Facts(Arrays.copyOf(old.kinds, size), Arrays.copyOf(old.colours, size),
                    Arrays.copyOf(old.painted, size), Arrays.copyOf(old.sides, size),
                    Arrays.copyOf(old.paintedSides, size), Arrays.copyOf(old.fills, size),
                    Arrays.copyOf(old.covers, size), Arrays.copyOf(old.denses, size));
        }
        boolean lava = name.equals("minecraft:lava");
        now.kinds[number] = (byte) ((entry.solid ? SOLID : 0) | (name.contains("glass") ? GLASS : 0)
                | (name.startsWith("minecraft:water") ? WATER : 0));
        now.colours[number] = entry.paint << 24 | entry.colour;
        now.painted[number] = entry.fluid && !lava ? DEEP_WATER : entry.painted;
        now.fills[number] = entry.fluid ? 1 : flat || !entry.hasTop ? 0 : entry.solid || entry.merges ? 1
                : entry.own > 4 && !THIN.matcher(name).find() ? .6f : 0;
        List<Face> own = entry.faces.subList(0, entry.own);
        Colour side = entry.fluid ? null : side(own);
        now.sides[number] = side == null ? now.colours[number] : side.paint << 24 | side.own;
        now.paintedSides[number] = side == null ? now.painted[number] : side.painted;
        now.covers[number] = flat ? 1 : (float) Math.min(MOST_COVER, SLANTED * this.table.hides(own));
        now.denses[number] = entry.merges && !name.contains("glass") ? dense(own) : 1;
        this.facts = now;
    }

    /**
     * @param own     red, green and blue, without what a biome paints
     * @param paint   which colour of the biome it has, or 0
     * @param painted the part of its colour that has it
     */
    private record Colour(int own, int paint, int painted) {
    }

    /** What the four sides look like, or null when there is nothing on them. Each face counts as much as it shows. */
    private @Nullable Colour side(@NotNull List<Face> faces) {
        double[] sum = new double[3];
        double[] painted = new double[3];
        int paint = 0;
        double area = 0;
        for (Face face : faces) {
            if (face.side() == UP || face.side() == DOWN) {
                continue;
            }
            // Closed windows fill their whole pane
            double filled = this.table.isGlass(face) ? 1 : this.table.picture(face.texture()).filled();
            double shown = this.table.area(face) * filled;
            boolean isOfBiome = Tints.isOfBiome(face.tint());
            paint = isOfBiome ? face.tint() : paint;
            double[] colour = colour(face);
            for (int i = 0; i < 3; i++) {
                (isOfBiome ? painted : sum)[i] += shown * colour[i];
            }
            area += shown;
        }
        return area == 0 ? null : new Colour(whole(sum, area), paint, whole(painted, area));
    }

    /** The mean colour of a face. That of glass is of closed windows, as the page draws them from afar. */
    private double @NotNull [] colour(@NotNull Face face) {
        Texture texture = this.table.picture(face.texture());
        double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            out[i] = texture.mean()[i] * Tints.SHADES[face.tint()][i];
            if (this.table.isGlass(face)) {
                // Thin parts, such as the top of a pane, show little of their texture, and that is full
                double seen = texture.clear() || !face.cube() ? 1 : texture.filled();
                out[i] = (1 - SHUT) * (seen * out[i] + (1 - seen) * PANE[i]) + SHUT * PANE[i];
            }
        }
        return out;
    }

    /** Ice, slime and honey show what lies below them. */
    private float dense(@NotNull List<Face> faces) {
        return (float) faces.stream().filter(face -> face.side() == UP).map(face -> this.table.picture(face.texture()))
                .filter(Texture::clear).mapToDouble(Texture::filled).max().orElse(1);
    }

    private @NotNull Map<String, String> properties(@NotNull String name, @NotNull String state) {
        Map<String, String> properties = new TreeMap<>(this.defaults.apply(name));
        int from = state.indexOf('[');
        if (from >= 0) {
            for (String pair : state.substring(from + 1, state.length() - 1).split(",")) {
                String[] parts = pair.split("=", 2);
                properties.put(parts[0], parts[parts.length - 1]);
            }
        }
        return properties;
    }

    private @NotNull Entry read(@NotNull String name, @NotNull String plain, @NotNull Map<String, String> properties) {
        if (UNSEEN.matcher(plain).matches()) {
            return UNSEEN_ENTRY;
        }
        if (FLUID.matcher(plain).matches()) {
            return fluid(name, plain.equals("lava"), Integer.parseInt(properties.getOrDefault("level", "0")));
        }
        List<Face> faces = new ArrayList<>();
        JsonObject file = BlockStates.choose(this.assets.blockStates(name), properties);
        if (file != null) {
            for (JsonObject variant : BlockStates.variants(file, properties)) {
                faces.addAll(this.reader.faces(layer -> Tints.of(plain, layer, properties), variant));
            }
        }
        boolean merges = MERGES.matcher(plain).find() && !plain.contains("pane");
        List<Face> drawn = DrawnBlocks.faces(plain, properties, this.table);
        faces.addAll(drawn);
        Entry dry = drawn.isEmpty() ? entry(faces, merges, false) : withDrawn(faces, plain);
        return standsInWater(plain, properties) && !dry.solid ? inWater(dry) : dry;
    }

    private static boolean standsInWater(@NotNull String plain, @NotNull Map<String, String> properties) {
        return WET.matcher(plain).matches() || "true".equals(properties.get("waterlogged"));
    }

    /** Nothing but the water around it, or there would be a hole in that. */
    private @NotNull Entry hidden(@NotNull String plain, @NotNull Map<String, String> properties) {
        return standsInWater(plain, properties) ? inWater(UNSEEN_ENTRY) : UNSEEN_ENTRY;
    }

    /** The same block with the water around it, or the water beside it would end there with a wall. From afar it stays as it is. */
    private @NotNull Entry inWater(@NotNull Entry dry) {
        List<Face> faces = new ArrayList<>(dry.faces);
        faces.addAll(fluid("minecraft:water", false, 0).faces);
        return new Entry(List.copyOf(faces), false, dry.merges, false, true, dry.own, dry.colour, dry.paint, dry.painted, dry.hasTop);
    }

    private @NotNull Entry fluid(@NotNull String name, boolean lava, int level) {
        double high = level > 0 && level < 8 ? 14 - level * 1.7 : 14.2;
        List<Face> faces = new ArrayList<>();
        for (Face face : fluidBox(name, lava, high)) {
            faces.add(new Face(face.quad(), face.side(), face.side() != UP, face.cube(), face.texture(), face.tint(), FLUID_FACE));
        }
        for (Face face : fluidBox(name, lava, 16)) {
            if (face.side() != UP && face.side() != DOWN) {
                faces.add(new Face(face.quad(), face.side(), true, false, face.texture(), face.tint(), FLUID_FACE | BELOW_MORE));
            }
        }
        return entry(faces, false, true);
    }

    private @NotNull List<Face> fluidBox(@NotNull String name, boolean lava, double high) {
        return this.reader.box(name, lava ? "block/lava_still" : "block/water_still", new double[3],
                new double[] {16, high, 16}, lava ? 0 : BiomeColours.WATER);
    }

    /**
     * Models that the game draws by code have many small boxes, so each face counts as much as it is large. What is thin
     * has no colour from afar, as hardly any of it is seen from above.
     */
    private @NotNull Entry withDrawn(@NotNull List<Face> faces, @NotNull String plain) {
        Entry entry = entry(faces, false, false);
        double[] sum = new double[3];
        double area = 0;
        for (Face face : faces) {
            if (face.side() == 3) {
                double own = this.table.area(face);
                area += own;
                for (int i = 0; i < 3; i++) {
                    sum[i] += own * colour(face)[i];
                }
            }
        }
        int colour = area == 0 || THIN.matcher(plain).find() ? 0 : whole(sum, area);
        // Lid and box of a shulker close their place only together
        return new Entry(entry.faces, entry.solid || plain.endsWith("shulker_box"), false, false, false, entry.own, colour,
                0, 0, entry.hasTop);
    }

    private @NotNull Entry entry(@NotNull List<Face> faces, boolean merges, boolean fluid) {
        int covered = 0;
        double[] sum = new double[3];
        double[] painted = new double[3];
        int paint = 0;
        int count = 0;
        // Crops have none, and are seen from the side
        boolean hasTop = faces.size() < 5 && !faces.isEmpty() || faces.stream().anyMatch(face -> face.side() == 3);
        for (Face face : faces) {
            Texture texture = this.table.picture(face.texture());
            if (face.cube() && texture.solid()) {
                covered |= 1 << face.side();
            }
            if (face.side() == 3 || faces.size() < 5 || !hasTop) {
                boolean isOfBiome = Tints.isOfBiome(face.tint());
                paint = isOfBiome ? face.tint() : paint;
                double[] colour = colour(face);
                for (int i = 0; i < 3; i++) {
                    (isOfBiome ? painted : sum)[i] += colour[i];
                }
                count++;
            }
        }
        return new Entry(List.copyOf(faces), covered == 63, merges, fluid, fluid, faces.size(), whole(sum, count), paint,
                whole(painted, count), hasTop);
    }

    private static int whole(double @NotNull [] sum, double count) {
        return count == 0 ? 0 : (int) (sum[0] / count) << 16 | (int) (sum[1] / count) << 8 | (int) (sum[2] / count);
    }

    @Override
    public boolean isSolid(int state) {
        return is(state, SOLID);
    }

    @Override
    public boolean isGlass(int state) {
        return is(state, GLASS);
    }

    @Override
    public boolean isWater(int state) {
        return is(state, WATER);
    }

    private boolean is(int state, int kind) {
        byte[] kinds = this.facts.kinds;
        return state < kinds.length && (kinds[state] & kind) != 0;
    }

    @Override
    public int colour(int state) {
        return this.facts.colours[state];
    }

    @Override
    public int painted(int state) {
        return this.facts.painted[state];
    }

    @Override
    public int side(int state) {
        return this.facts.sides[state];
    }

    @Override
    public int paintedSide(int state) {
        return this.facts.paintedSides[state];
    }

    @Override
    public @NotNull BiomeColours biome(@NotNull String name, int x, int z) {
        return this.biomes.at(name, x, z);
    }

    @Override
    public float fill(int state) {
        return this.facts.fills[state];
    }

    @Override
    public float cover(int state) {
        return this.facts.covers[state];
    }

    @Override
    public float dense(int state) {
        return this.facts.denses[state];
    }

    /** Changes when a kind of block fills its place, shines or is coloured in another way than before, or a biome. */
    public synchronized long fingerprint(int count) {
        long sum = this.biomes.fingerprint();
        for (int i = 0; i < count; i++) {
            sum = sum * 31 + this.facts.kinds[i];
            sum = sum * 31 + this.facts.colours[i];
            sum = sum * 31 + this.facts.painted[i];
            sum = sum * 31 + this.facts.sides[i];
            sum = sum * 31 + this.facts.paintedSides[i];
            sum = sum * 31 + Float.floatToIntBits(this.facts.fills[i]);
            sum = sum * 31 + Float.floatToIntBits(this.facts.covers[i]);
            sum = sum * 31 + Float.floatToIntBits(this.facts.denses[i]);
        }
        return sum;
    }

    public synchronized int count() {
        return this.names.size();
    }

    public synchronized @NotNull List<String> names() {
        return List.copyOf(this.names);
    }

    /** All textures, one after the other. */
    public synchronized byte @NotNull [] textures() {
        return this.table.pictures();
    }

    /** The shapes as the page reads them. */
    public synchronized @NotNull String json() {
        writeNew();
        StringBuilder out = new StringBuilder(this.textLength + 1024);
        out.append("{\"water\":").append(this.numbers.get("minecraft:water")).append(",\"tints\":[");
        for (int i = 0; i < Tints.SHADES.length; i++) {
            this.shadeRows.write(i, i == 0 ? out : out.append(','));
        }
        out.append("],\"quads\":[");
        for (int i = 0; i < ShapeTable.NUMBERS; i++) {
            this.quadRows.write(i, i == 0 ? out : out.append(','));
        }
        out.append(']');
        for (int i = 0; i < ENTRY_ROWS.size(); i++) {
            this.entryRows.write(i, out.append(",\"").append(ENTRY_ROWS.get(i)).append("\":"));
        }
        this.textLength = out.length();
        return out.append('}').toString();
    }

    /** Gives back the text of the faces, which takes a moment to write again once there is a new kind of block. */
    public synchronized void relax() {
        if (this.writtenQuads > 0) {
            this.quadRows = new NumberRows(ShapeTable.NUMBERS);
            this.writtenQuads = 0;
        }
    }

    private void writeNew() {
        List<double[]> quads = this.table.quads();
        for (; this.writtenQuads < quads.size(); this.writtenQuads++) {
            for (int i = 0; i < ShapeTable.NUMBERS; i++) {
                this.quadRows.add(i, quads.get(this.writtenQuads)[i]);
            }
        }
        for (Entry entry : this.unwritten) {
            int[] facts = {entry.faces.size(), entry.solid ? 1 : 0, entry.merges ? 1 : 0, entry.wet ? 1 : 0};
            for (int i = 0; i < facts.length; i++) {
                this.entryRows.add(i, facts[i]);
            }
            for (Face face : entry.faces) {
                boolean clear = this.table.picture(face.texture()).clear() || entry.wet && face.tint() == BiomeColours.WATER;
                this.entryRows.add(facts.length, face.quad() - this.lastQuad);
                this.entryRows.add(facts.length + 1,
                        face.side() | (face.flush() ? FLUSH : 0) | (face.cube() ? COVERS : 0) | (clear ? CLEAR : 0) | face.fluid());
                this.lastQuad = face.quad();
            }
        }
        this.unwritten.clear();
    }
}
