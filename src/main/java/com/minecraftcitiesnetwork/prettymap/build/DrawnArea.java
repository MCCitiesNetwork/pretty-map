package com.minecraftcitiesnetwork.prettymap.build;

import com.minecraftcitiesnetwork.prettymap.store.Pack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Which area the map of a world was drawn for, and how. What lies outside of it is deleted, so whoever wants another one can find out
 * first how much that would be. All of it goes by the files alone, so any thread may ask.
 */
public final class DrawnArea {

    private static final String FILE = "area.txt";

    private DrawnArea() {
    }

    /** @return null when nothing was drawn yet, or only by a version that did not write it down */
    public static @Nullable MapArea of(@NotNull Path folder, int seaLevel) throws IOException {
        Path file = folder.resolve(FILE);
        if (Files.notExists(file)) {
            return null;
        }
        String[] numbers = Files.readString(file).lines().findFirst().orElse("").split(" ");
        try {
            return new MapArea(Integer.parseInt(numbers[0]), Integer.parseInt(numbers[1]), Integer.parseInt(numbers[2]),
                    Integer.parseInt(numbers[3]), seaLevel);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ex) {
            // Written in one step, so somebody has changed it
            return null;
        }
    }

    /** What {@link com.minecraftcitiesnetwork.prettymap.city.Sight} said then, or null when nobody knows. */
    static @Nullable String sightOf(@NotNull Path folder) throws IOException {
        Path file = folder.resolve(FILE);
        return Files.notExists(file) ? null : Files.readString(file).lines().skip(1).findFirst().orElse(null);
    }

    static void write(@NotNull Path folder, @NotNull MapWorld world) throws IOException {
        MapArea area = world.area();
        String text = area.middleX() + " " + area.middleZ() + " " + area.radius() + " " + area.radiusZ() + "\n" + world.sight() + "\n";
        Pack.write(folder.resolve(FILE), text.getBytes(StandardCharsets.UTF_8));
    }

    /** How many patches are drawn that would not be on the map with this area. */
    public static int outside(@NotNull Path folder, @NotNull MapArea area) throws IOException {
        ChunkLedger ledger = new ChunkLedger(folder.resolve("chunks.gz"));
        return ledger.load() ? (int) ledger.drawn().stream().filter(patch -> !area.holds(patch.x(), patch.z())).count() : 0;
    }
}
