package com.minecraftcitiesnetwork.prettymap.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.ToNumberPolicy;
import com.google.gson.reflect.TypeToken;
import com.minecraftcitiesnetwork.prettymap.PrettyMap;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkSection;
import com.minecraftcitiesnetwork.prettymap.anvil.TestWorld;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import com.minecraftcitiesnetwork.prettymap.build.LiveChunks;
import com.minecraftcitiesnetwork.prettymap.build.MapArea;
import com.minecraftcitiesnetwork.prettymap.build.MapWorld;
import com.minecraftcitiesnetwork.prettymap.city.RandomWorld;
import com.minecraftcitiesnetwork.prettymap.city.WorldKind;
import com.minecraftcitiesnetwork.prettymap.marker.Icons;
import com.minecraftcitiesnetwork.prettymap.marker.MarkerBook;
import com.minecraftcitiesnetwork.prettymap.marker.MarkerNews;
import com.minecraftcitiesnetwork.prettymap.settings.LayerSettings;
import com.minecraftcitiesnetwork.prettymap.settings.PrettyMapSettings;
import com.minecraftcitiesnetwork.prettymap.settings.TestSettings;
import com.minecraftcitiesnetwork.prettymap.settings.WorldSettings;
import com.minecraftcitiesnetwork.prettymap.store.PieceStore;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.imageio.ImageIO;
import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The whole map of a tiny made-up city, without a Minecraft server, for the tests in src/test/browser. They run it as a program. */
public final class SmallMap {

    /** In chunks, from the middle to each side. */
    private static final int REACH = 8;
    private static final int BLOCKS = REACH * 16;
    private static final int PIXELS = 16;
    private static final int BRICKS = RandomWorld.KINDS.indexOf("minecraft:bricks");
    private static final int TOWER = 100;
    private static final int TOWER_WIDE = 12;

    /** Leaves whole numbers whole. */
    private static final Gson READER = new GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE).create();

    private SmallMap() {
    }

    /** What the server would have in its memory. */
    private record Memory(@NotNull RandomWorld world) implements LiveChunks {

        @Override
        public @NotNull Collection<ChunkPlace> changed() {
            synchronized (this.world) {
                return List.copyOf(this.world.built());
            }
        }

        @Override
        public @Nullable List<ChunkSection> blocks(@NotNull ChunkPlace chunk) {
            synchronized (this.world) {
                return this.world.at(chunk.x(), chunk.z());
            }
        }

        @Override
        public boolean holds(@NotNull ChunkPlace chunk) {
            return true;
        }
    }

    private record OnlyMarkers(@NotNull MarkerNews news, @NotNull Icons icons) implements MapServer.Extras {

        @Override
        public byte @NotNull [] markers(@NotNull String worldId, @Nullable String layerId) throws IOException {
            return layerId == null ? this.news.all(worldId) : this.news.layer(worldId, layerId);
        }

        @Override
        public void showLayers(@NotNull Map<String, LayerSettings> layers) {
            this.news.showLayers(layers);
        }

        @Override
        public byte @Nullable [] icon(@NotNull String name) {
            return this.icons.get(name);
        }

        @Override
        public byte @Nullable [] appIcon() {
            return null;
        }
    }

    /** Every kind of block is a cube in a colour of its own, so that no file of the game is needed. */
    static void writePack(@NotNull Path pack) throws IOException {
        Path assets = pack.resolve("assets/minecraft");
        for (String folder : new String[] {"blockstates", "models/block", "textures/block"}) {
            Files.createDirectories(assets.resolve(folder));
        }
        for (String kind : RandomWorld.KINDS.subList(1, RandomWorld.KINDS.size())) {
            String name = kind.substring("minecraft:".length());
            Files.writeString(assets.resolve("blockstates/" + name + ".json"),
                    "{\"variants\":{\"\":{\"model\":\"minecraft:block/" + name + "\"}}}");
            StringBuilder faces = new StringBuilder();
            for (String side : new String[] {"up", "down", "north", "south", "west", "east"}) {
                faces.append(faces.isEmpty() ? "" : ",").append('"').append(side).append("\":{\"texture\":\"#all\"}");
            }
            Files.writeString(assets.resolve("models/block/" + name + ".json"), "{\"textures\":{\"all\":\"minecraft:block/" + name
                    + "\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{" + faces + "}}]}");
            BufferedImage picture = new BufferedImage(PIXELS, PIXELS, BufferedImage.TYPE_INT_RGB);
            int colour = new Random(name.hashCode()).nextInt() | 0x505050;
            for (int i = 0; i < PIXELS * PIXELS; i++) {
                picture.setRGB(i % PIXELS, i / PIXELS, colour);
            }
            ImageIO.write(picture, "png", assets.resolve("textures/block/" + name + ".png").toFile());
        }
    }

    /**
     * Logs "open" once pages can load the city. When there is one from before, its files are first made as small as they get. Each line that comes in as {@code x z} then builds a tower there, and one
     * such as <code>{"title": "Town"}</code> changes settings, as a reload does: those of the world stand in "world", and the
     * owner's own style in "style.css". Files of the owner lie in the folder "page". It ends when nothing can come in any more.
     *
     * @param arguments the folder for all files, and the port
     */
    public static void main(@NotNull String[] arguments) throws IOException, InterruptedException {
        Path folder = Path.of(arguments[0]);
        RandomWorld blocks = new RandomWorld(new Random(1), new ChunkPlace(-REACH, -REACH), new ChunkPlace(REACH - 1, REACH - 1));
        if (Files.notExists(folder.resolve("region"))) {
            TestWorld.write(folder.resolve("region"), 1, blocks.all(), chunk -> blocks.at(chunk.x(), chunk.z()));
        }
        if (Files.exists(folder.resolve("map"))) {
            // What the plugin does once nobody has built anything for a while
            PieceStore store = new PieceStore(folder.resolve("map"));
            while (store.tidy(Long.MAX_VALUE)) {
                // A few milliseconds each time
            }
        }
        writePack(folder.resolve("pack"));
        Logger logger = Logger.getLogger("map");
        Icons icons = new Icons(folder);
        icons.read().show().run();
        Map<String, Object> usualTown = Map.of("world", "world", "title", "Town", "radius", BLOCKS);
        WorldSettings town = TestSettings.world(usualTown);
        Map<String, Object> usual = Map.of("title", "Small map", "address", "127.0.0.1", "port", Integer.parseInt(arguments[1]), "core-percent", 200);
        AtomicReference<PrettyMapSettings> settings = new AtomicReference<>(TestSettings.with(List.of(town), usual));
        MarkerBook book = new MarkerBook();
        MarkerNews news = new MarkerNews(book, logger);
        PrettyMap map = new PrettyMap(settings, folder.resolve("map"), folder,
                new PrettyMap.Surroundings(List.of(folder.resolve("pack")), name -> Map.of(), Map.of(), null, () -> false), new OnlyMarkers(news, icons), logger);
        map.start(List.of());
        news.open("town", map.add(new MapWorld("town", folder.resolve("region"), new MapArea(0, 0, BLOCKS, -40), WorldKind.LAND),
                new PrettyMap.Wish(0, town), new Memory(blocks)));
        book.layer("test:places", "Places").put(Key.key("town"), "hall",
                Marker.point(0, 20, 0).label("Town Hall").detail("Open every day").build());
        MarkerLayer claims = book.layer("test:claims", "Claims");
        claims.setShownAtFirst(false);
        claims.put(Key.key("town"), "mill", Marker.ground(List.of(new Shape.Corner(-110, -10), new Shape.Corner(-80, -10), new Shape.Corner(-80, 20), new Shape.Corner(-110, 20)))
                .label("Old Mill").colour(0xFF0000).fill(0xFF0000, .5).build());
        ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory());
        clock.scheduleWithFixedDelay(news, 0, 200, TimeUnit.MILLISECONDS);
        while (map.heightsAt("town", 0, 0) == null || map.heightsAt("town", BLOCKS - 1, 0) == null || map.heightsAt("town", 1 - BLOCKS, 0) == null) {
            TimeUnit.MILLISECONDS.sleep(50);
        }
        logger.info("open");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            if (line.startsWith("{")) {
                Map<String, Object> others = new HashMap<>(usual);
                others.putAll(READER.fromJson(line, new TypeToken<Map<String, Object>>() { }));
                Map<String, Object> world = new HashMap<>(usualTown);
                if (others.remove("world") instanceof Map<?, ?> own) {
                    own.forEach((name, value) -> world.put(String.valueOf(name), value));
                }
                WorldSettings wanted = TestSettings.world(world);
                settings.set(TestSettings.with(List.of(wanted), others));
                map.readOwnFiles();
                map.showSettings(Map.of("town", new PrettyMap.Wish(0, wanted)));
                continue;
            }
            int x = Integer.parseInt(line.split(" ")[0]);
            int z = Integer.parseInt(line.split(" ")[1]);
            synchronized (blocks) {
                blocks.fill(x, 0, z, x + TOWER_WIDE, TOWER, z + TOWER_WIDE, BRICKS);
            }
        }
        System.exit(0);
    }
}
