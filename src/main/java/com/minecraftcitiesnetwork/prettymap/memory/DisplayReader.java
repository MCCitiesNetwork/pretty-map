package com.minecraftcitiesnetwork.prettymap.memory;

import com.minecraftcitiesnetwork.prettymap.anvil.BlockDetail;
import com.minecraftcitiesnetwork.prettymap.anvil.ChunkPlace;
import com.minecraftcitiesnetwork.prettymap.anvil.DisplayText;
import com.minecraftcitiesnetwork.prettymap.anvil.SignText;
import com.minecraftcitiesnetwork.prettymap.build.DisplayLooks;
import com.minecraftcitiesnetwork.prettymap.build.EntityLooks;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Finds out which displays belong on the map, and how they stand. Plugins put many into the world that are gone after a moment, such as the
 * numbers of hits, so a new one counts only once it has been there for a while. Main thread only.
 */
final class DisplayReader {

    /** So many ticks pass between two looks at those that are new. */
    private static final int STEP = 20;
    /** So many take about a fifth of a millisecond. A plugin can put thousands into the world at once, and the rest waits for the next tick. */
    private static final int AT_ONCE = 250;

    private record Fresh(@NotNull Display display, int due) {
    }

    private final Plugin plugin;
    private final Consumer<ChunkPlace> ask;
    /** About in the order in which they are due. */
    private final Deque<Fresh> fresh = new ArrayDeque<>();
    private boolean isScheduled;

    /** @param ask has a chunk looked at */
    DisplayReader(@NotNull Plugin plugin, @NotNull Consumer<ChunkPlace> ask) {
        this.plugin = plugin;
        this.ask = ask;
    }

    /** One is new in the world. */
    void appeared(@NotNull Display display) {
        this.fresh.add(new Fresh(display, this.plugin.getServer().getCurrentTick() + DisplayLooks.YOUNG + 1));
        if (!this.isScheduled) {
            schedule(STEP);
        }
    }

    /** Lets go of all it waits for, as each holds on to its whole world. */
    void stop() {
        this.fresh.clear();
    }

    private void schedule(int ticks) {
        try {
            this.plugin.getServer().getScheduler().runTaskLater(this.plugin, this::lookAtFresh, ticks);
            this.isScheduled = true;
        } catch (IllegalPluginAccessException ex) {
            // The server stops. The next start finds them in the files
            this.plugin.getLogger().log(Level.FINE, "Nobody waits for displays any more", ex);
        }
    }

    private void lookAtFresh() {
        this.isScheduled = false;
        int now = this.plugin.getServer().getCurrentTick();
        for (int i = 0; i < AT_ONCE && !this.fresh.isEmpty() && this.fresh.peek().due <= now; i++) {
            Display display = this.fresh.poll().display;
            if (display.isValid() && display.getTicksLived() < DisplayLooks.YOUNG) {
                // Time stands still for it while nobody is near
                this.fresh.add(new Fresh(display, now + DisplayLooks.YOUNG + 1 - display.getTicksLived()));
            } else if (display.isValid()) {
                Location at = display.getLocation();
                this.ask.accept(new ChunkPlace(at.getBlockX() >> 4, at.getBlockZ() >> 4));
            }
        }
        if (!this.fresh.isEmpty()) {
            schedule(this.fresh.peek().due <= now ? 1 : STEP);
        }
    }

    /** Whether the map may have shown it until now. One that was too young never was there. */
    static boolean isKnown(@NotNull Entity entity) {
        return !(entity instanceof Display) || entity.getTicksLived() >= DisplayLooks.YOUNG;
    }

    /** Whether each player can see it, and it stands still as far as anybody can tell. */
    private static boolean belongsOnMap(@NotNull Display display) {
        if (display.getTicksLived() < DisplayLooks.YOUNG || !display.isVisibleByDefault() || display.getViewRange() <= 0) {
            return false;
        }
        // Statues of many parts ride on one of them. Whatever sits on a mob or a boat moves with it
        for (Entity below = display.getVehicle(); below != null; below = below.getVehicle()) {
            if (!(below instanceof Display)) {
                return false;
            }
        }
        return true;
    }

    /** What to work out on another thread, or null for one that is not to be shown. */
    static @Nullable Supplier<List<BlockDetail>> looks(@NotNull Display display) {
        if (!belongsOnMap(display)) {
            return null;
        }
        Location place = display.getLocation();
        Vector3d at = new Vector3d(place.getX(), place.getY(), place.getZ());
        Transformation own = display.getTransformation();
        DisplayLooks.Pose pose = new DisplayLooks.Pose(own.getTranslation(), own.getLeftRotation(), own.getScale(), own.getRightRotation());
        return switch (display) {
            case ItemDisplay one -> {
                ItemStack item = one.getItemStack();
                String held = one.getItemDisplayTransform().name();
                yield () -> DisplayLooks.item(at, place.getYaw(), place.getPitch(), pose, EntityReader.itemOf(item, held));
            }
            case BlockDisplay one -> {
                BlockData block = one.getBlock();
                yield () -> DisplayLooks.block(at, place.getYaw(), place.getPitch(), pose, EntityLooks.state(block.getAsString()));
            }
            case TextDisplay one -> {
                Component text = one.text();
                String align = one.getAlignment().name().toLowerCase(Locale.ROOT);
                String turns = one.getBillboard().name().toLowerCase(Locale.ROOT);
                int width = one.getLineWidth();
                // Null for the usual one as well
                Color colour = one.getBackgroundColor();
                int background = one.isDefaultBackground() || colour == null ? DisplayText.USUAL_BACKGROUND : colour.asARGB();
                int opacity = one.getTextOpacity();
                boolean hasShadow = one.isShadowed();
                yield () -> DisplayLooks.text(at, place.getYaw(), place.getPitch(), pose, DisplayText.of(
                        SignText.tree(GsonComponentSerializer.gson().serializeToTree(text)), align, width, background, opacity, hasShadow, turns));
            }
            default -> null;
        };
    }
}
