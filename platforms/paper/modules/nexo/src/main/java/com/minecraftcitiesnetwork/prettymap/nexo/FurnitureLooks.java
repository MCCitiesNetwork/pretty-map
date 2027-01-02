package com.minecraftcitiesnetwork.prettymap.nexo;

import com.minecraftcitiesnetwork.prettymap.shape.ItemLook;
import com.nexomc.nexo.api.NexoFurniture;
import com.nexomc.nexo.mechanics.furniture.FurnitureMechanic;
import com.nexomc.nexo.mechanics.furniture.FurnitureProperties;
import com.nexomc.nexo.mechanics.furniture.door.FurnitureDoor;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.CustomModelData;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Asks Nexo how furniture looks, once for all pieces that are the same. Main thread only. */
final class FurnitureLooks {

    private final Map<Piece.Values, Optional<Look>> known = new HashMap<>();
    private final Notes notes;
    private final Logger logger;

    FurnitureLooks(@NotNull Notes notes, @NotNull Logger logger) {
        this.notes = notes;
        this.logger = logger;
    }

    /** Nexo has read its items again. */
    void forget() {
        this.known.clear();
    }

    /**
     * Null when Nexo has no such furniture any more.
     *
     * @param world any world, for an entity that never gets into it. Nexo answers only questions about entities, and so
     *              the pieces in chunks that are not loaded can be asked for as well
     */
    @Nullable Look of(@NotNull Piece.Values values, @NotNull World world) {
        Optional<Look> look = this.known.get(values);
        if (look == null) {
            look = Optional.ofNullable(find(values, world));
            this.known.put(values, look);
        }
        return look.orElse(null);
    }

    private @Nullable Look find(@NotNull Piece.Values values, @NotNull World world) {
        try {
            ItemDisplay stranger = world.createEntity(new Location(world, 0, 0, 0), ItemDisplay.class);
            stranger.getPersistentDataContainer().readFromBytes(values.bytes(), true);
            // Files hold all notes, also those that make no difference
            return this.known.computeIfAbsent(this.notes.of(stranger.getPersistentDataContainer()),
                    key -> Optional.ofNullable(ask(asIfInWorld(stranger)))).orElse(null);
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.WARNING, "Could not read a piece of furniture, so the map leaves it out.", ex);
            return null;
        }
    }

    private @Nullable Look ask(@NotNull ItemDisplay entity) {
        try {
            FurnitureMechanic mechanic = NexoFurniture.furnitureMechanic(entity);
            if (mechanic == null) {
                return null;
            }
            ItemStack item = mechanic.placedItem(entity).build();
            FurnitureDoor door = mechanic.getDoor();
            boolean isOpen = door != null && FurnitureDoor.Companion.isOpen(entity);
            FurnitureProperties properties = isOpen ? door.getOpenProperties() : mechanic.getProperties();
            Color own = NexoFurniture.furnitureDye(entity);
            Pose pose = new Pose(properties.getTranslation(), properties.getLeftRotation(), properties.getScale(),
                    properties.getRightRotation());
            return new Look(mechanic.getItemID(), lookOf(item, own, properties.getDisplayTransform().name()).toString(),
                    FurnitureMechanic.Companion.placedLocalOffset(entity), pose);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Nexo could not describe a kind of furniture, so the map leaves it out.", ex);
            return null;
        }
    }

    /** Has Java make the class for {@link #asIfInWorld}, which takes several milliseconds the first time. For any thread but the main one. */
    static void prepare() {
        Proxy.newProxyInstance(ItemDisplay.class.getClassLoader(), new Class<?>[] {ItemDisplay.class}, (proxy, method, arguments) -> null);
    }

    /** Nexo pays no attention to entities that are not in a world. */
    private static @NotNull ItemDisplay asIfInWorld(@NotNull ItemDisplay stranger) {
        return (ItemDisplay) Proxy.newProxyInstance(ItemDisplay.class.getClassLoader(), new Class<?>[] {ItemDisplay.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("isValid") || method.getName().equals("isInWorld")) {
                        return true;
                    }
                    try {
                        return method.invoke(stranger, arguments);
                    } catch (InvocationTargetException ex) {
                        throw ex.getCause();
                    }
                });
    }

    private static @NotNull ItemLook lookOf(@NotNull ItemStack item, @Nullable Color own, @NotNull String place) {
        Key model = item.getData(DataComponentTypes.ITEM_MODEL);
        CustomModelData numbers = item.getData(DataComponentTypes.CUSTOM_MODEL_DATA);
        DyedItemColor dyed = item.getData(DataComponentTypes.DYED_COLOR);
        Color dye = own != null ? own : dyed == null ? null : dyed.color();
        return new ItemLook((model == null ? item.getType().getKey() : model).asString(), place,
                numbers == null || numbers.floats().isEmpty() ? 0 : numbers.floats().getFirst(),
                dye == null ? -1 : dye.asRGB() & 0xffffff);
    }
}
