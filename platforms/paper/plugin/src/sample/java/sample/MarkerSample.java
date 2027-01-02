package sample;

import com.minecraftcitiesnetwork.prettymap.api.PrettyMapApi;
import com.minecraftcitiesnetwork.prettymap.api.Marker;
import com.minecraftcitiesnetwork.prettymap.api.MarkerLayer;
import com.minecraftcitiesnetwork.prettymap.api.Shape;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.logging.Level;
import javax.imageio.ImageIO;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

/**
 * Tries out PrettyMap's API with made-up markers. It is for testing only and not part of PrettyMap.
 *
 * <p>/markersample crowd points areas, time, worlds, city, awkward, move times, heights x z, off, clear, or world name
 */
public final class MarkerSample extends JavaPlugin {

    private static final int[] COLOURS = {0xD6336C, 0x2B8A3E, 0x1971C2, 0xE8590C, 0x7048E8, 0x0C8599};

    private final Random random = new Random(1);

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label,
                             @NotNull String @NotNull [] args) {
        PrettyMapApi map = Objects.requireNonNull(getServer().getServicesManager().load(PrettyMapApi.class));
        World world = getServer().getWorlds().getFirst();
        long start = System.nanoTime();
        switch (args.length == 0 ? "" : args[0]) {
            case "crowd" -> crowd(map, world, Integer.parseInt(args[1]), Integer.parseInt(args[2]));
            case "city" -> city(map, world);
            case "time" -> time(map, world);
            case "worlds" -> getServer().getWorlds().forEach(each -> shapes(map, each));
            case "awkward" -> awkward(map, world);
            case "move" -> move(map, world, Integer.parseInt(args[1]));
            case "heights" -> heights(map, world, Integer.parseInt(args[1]), Integer.parseInt(args[2]));
            case "off" -> getServer().getPluginManager().disablePlugin(this);
            case "clear" -> List.of("points", "areas", "places", "plots", "towns", "trains", "awkward", "moving", "timed", "shapes", "heights")
                    .forEach(id -> map.layer(this, id, id).delete());
            case "world" -> new WorldCreator(args[1]).createWorld();
            default -> {
                return false;
            }
        }
        getLogger().info(String.join(" ", args) + " took " + (System.nanoTime() - start) / 1_000 + " microseconds");
        return true;
    }

    private double around(double middle, double radius) {
        return middle + (this.random.nextDouble() * 2 - 1) * radius;
    }

    private int colour() {
        return COLOURS[this.random.nextInt(COLOURS.length)];
    }

    /** As many as asked for, all over a city of 6000 blocks. */
    private void crowd(@NotNull PrettyMapApi map, @NotNull World world, int points, int areas) {
        Map<String, Marker> all = new HashMap<>();
        for (int i = 0; i < points; i++) {
            all.put("p" + i, Marker.point(around(3000, 2800), 70, around(3000, 2800)).label("Shop " + i)
                    .detail("Number **" + i + "**").colour(colour()).importance(i % 5).build());
        }
        map.layer(this, "points", "Points").replaceAll(world, all);
        all.clear();
        for (int i = 0; i < areas; i++) {
            int x = (int) around(3000, 2800);
            int z = (int) around(3000, 2800);
            all.put("a" + i, Marker.box(x, 60, z, x + 8 + this.random.nextInt(24), 70 + this.random.nextInt(20),
                    z + 8 + this.random.nextInt(24)).label("Plot " + i).colour(colour()).build());
        }
        map.layer(this, "areas", "Areas").replaceAll(world, all);
    }

    /** One of everything a city may want: places, plots, shops, a town and a railway with stations. */
    private void city(@NotNull PrettyMapApi map, @NotNull World world) {
        String icon = map.addIcon(this, "shop", icon());
        MarkerLayer places = map.layer(this, "places", "Places");
        places.setOrder(1);
        places.put(world, "downtown", Marker.point(2814, 80, 4152).label("Downtown").icon("none").size(1.8)
                .importance(100).distance(150, 6000).build());
        MarkerLayer plots = map.layer(this, "plots", "Plots");
        plots.setOrder(2);
        for (int i = 0; i < 12; i++) {
            int x = 2760 + i % 4 * 26;
            int z = 4110 + i / 4 * 30;
            plots.put(world, "plot" + i, Marker.box(x, 64, z, x + 22, 74 + i * 2, z + 26).label("Plot " + (i + 1))
                    .detail("**Owner:** Somebody\n**Price:** 2500").colour(i % 3 == 0 ? 0x2B8A3E : 0xD6336C)
                    .distance(0, 1500).build());
            plots.put(world, "shop" + i, Marker.point(x + 11, 67, z + 13).label("Shop " + (i + 1)).icon(icon)
                    .detail("Sells *bread* and [more](https://example.com/shop)").importance(5).build());
        }
        MarkerLayer towns = map.layer(this, "towns", "Towns");
        towns.setOrder(3);
        towns.setShownAtFirst(false);
        towns.put(world, "west", Marker.area(List.of(new Shape.Corner(2500, 3900), new Shape.Corner(3100, 3900),
                        new Shape.Corner(3100, 4400), new Shape.Corner(2800, 4200), new Shape.Corner(2500, 4400)), 90)
                .hole(List.of(new Shape.Corner(2700, 4000), new Shape.Corner(2760, 4000), new Shape.Corner(2760, 4060),
                        new Shape.Corner(2700, 4060)))
                .label("West Town").colour(0x7048E8).width(3).build());
        towns.put(world, "round", Marker.circle(3000, 3800, 90, 62, 110).label("Round Town").colour(0xE8590C).build());
        MarkerLayer trains = map.layer(this, "trains", "Trains");
        trains.setOrder(4);
        List<Shape.Point> stops = List.of(new Shape.Point(2650, 90, 4100), new Shape.Point(2790, 90, 4090),
                new Shape.Point(2880, 92, 4160), new Shape.Point(3050, 75, 4200));
        trains.put(world, "red", Marker.line(stops).label("Red line").colour(0xE03131).width(6).build());
        for (int i = 0; i < stops.size(); i++) {
            Shape.Point stop = stops.get(i);
            trains.put(world, "stop" + i, Marker.point(stop.x(), stop.y(), stop.z()).label("Station " + (i + 1))
                    .colour(0xE03131).size(1.3).importance(20).build());
        }
    }

    /** How long PrettyMap itself takes to accept 15,000 markers that are ready. */
    private void time(@NotNull PrettyMapApi map, @NotNull World world) {
        Map<String, Marker> all = new HashMap<>();
        for (int i = 0; i < 15_000; i++) {
            all.put("t" + i, Marker.point(around(3000, 2800), 70, around(3000, 2800)).label("Timed " + i).build());
        }
        MarkerLayer timed = map.layer(this, "timed", "Timed");
        for (int i = 0; i < 5; i++) {
            long start = System.nanoTime();
            timed.replaceAll(world, all);
            long replaced = System.nanoTime();
            all.forEach((id, marker) -> timed.put(world, id, marker));
            getLogger().info("replaceAll of 15000: " + (replaced - start) / 1_000 + " microseconds, one put: "
                    + (System.nanoTime() - replaced) / all.size() + " nanoseconds");
        }
    }

    /** One of each kind in the middle of a world. */
    private void shapes(@NotNull PrettyMapApi map, @NotNull World world) {
        MarkerLayer shapes = map.layer(this, "shapes", "Shapes");
        shapes.put(world, "point", Marker.point(0, 80, 0).label("Point in " + world.getName()).size(1.5).build());
        shapes.put(world, "line", Marker.line(List.of(new Shape.Point(-60, 75, -40), new Shape.Point(0, 80, 0),
                new Shape.Point(60, 75, -40))).label("Line").colour(0xE8590C).width(4).build());
        shapes.put(world, "box", Marker.box(-60, 50, 10, -20, 85, 50).label("Box").colour(0x2B8A3E).build());
        shapes.put(world, "circle", Marker.circle(50, 30, 25, 70).label("Circle").colour(0xD6336C).build());
    }

    /** Says how high a place is, and puts a point onto its roof. */
    private void heights(@NotNull PrettyMapApi map, @NotNull World world, int x, int z) {
        map.heights(world, x, z).ifPresentOrElse(heights -> {
            getLogger().info("Ground at " + heights.ground() + ", roof at " + heights.roof());
            map.layer(this, "heights", "Heights").put(world, x + " " + z,
                    Marker.point(x, heights.roof(), z).label("Roof at " + heights.roof()).build());
        }, () -> getLogger().info("The map has nothing there"));
    }

    /** Text that would do harm if a page took it for HTML. */
    private void awkward(@NotNull PrettyMapApi map, @NotNull World world) {
        String html = "<img src=x onerror=\"window.hacked = true\"><b>not bold</b>";
        map.layer(this, "awkward", "<i>Awkward</i>").put(world, "html", Marker.point(2814, 100, 4152).label(html)
                .detail(html + "\n[a](javascript:window.hacked=true) " + Marker.plain("**plain** [b](https://c.d)")
                        + "\n**bold *both* and [link](https://example.com/?a=1&b=%22)**\nunclosed ** star").build());
    }

    /** Lets a point walk, one step for each tick. */
    private void move(@NotNull PrettyMapApi map, @NotNull World world, int times) {
        MarkerLayer moving = map.layer(this, "moving", "Moving");
        int[] step = {0};
        getServer().getScheduler().runTaskTimerAsynchronously(this, task -> {
            moving.put(world, "walker", Marker.point(2700 + step[0], 85, 4152).label("Walker").build());
            if (++step[0] >= times) {
                task.cancel();
            }
        }, 1, 1);
    }

    private byte @NotNull [] icon() {
        BufferedImage image = new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB);
        Graphics2D brush = image.createGraphics();
        brush.setColor(new Color(0x1971C2));
        brush.fillRoundRect(0, 0, 48, 48, 12, 12);
        brush.setColor(Color.WHITE);
        brush.fillRect(12, 20, 24, 18);
        brush.fillRect(8, 12, 32, 6);
        brush.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Could not draw the icon", ex);
        }
        return out.toByteArray();
    }
}
